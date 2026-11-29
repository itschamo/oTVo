package com.arflix.tv.ui.screens.tv.live

import android.content.Context
import android.util.LruCache
import com.arflix.tv.di.RepositoryAccessEntryPoint
import com.arflix.tv.network.OkHttpProvider
import com.arflix.tv.util.PerformanceMode
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Finds a picture for a card that has none, one card at a time, only when the card is on screen.
 *
 * Sports: TheSportsDB (public key "3"). Anime: Jikan, then TMDB. Other smart sections: TMDB
 * (ARVIO's own catalogue), then TVmaze. Every request has a 2 s budget; results, including
 * "nothing found" (kept 24 h), live in a small memory LRU and a bounded on-disk map.
 */
internal object CardArtworkLookup {
    enum class Kind { SPORT, ANIME, SHOW }

    private const val PREFS = "arvio_card_artwork"
    private const val MAX_DISK_ENTRIES = 600
    private const val NEGATIVE_TTL_MS = 24 * 60 * 60_000L
    private const val POSITIVE_TTL_MS = 7 * 24 * 60 * 60_000L
    private const val REQUEST_TIMEOUT_MS = 2_000L

    private class Entry(val url: String?, val at: Long)

    private val memory by lazy { LruCache<String, Entry>(200) }
    // A row of 5 visible cards must not open 5+ sockets at once: 2 (balanced) or 3 (full).
    private val permits by lazy { Semaphore(PerformanceMode.tier.artworkConcurrency) }
    private val http by lazy {
        OkHttpProvider.client.newBuilder().callTimeout(REQUEST_TIMEOUT_MS, TimeUnit.MILLISECONDS).build()
    }

    fun kindFor(event: SportsGuideEvent): Kind = when (event.lookupSection) {
        null -> Kind.SPORT
        LiveNowSection.Anime.id -> Kind.ANIME
        else -> Kind.SHOW
    }

    /** Null when nothing was found (now or within the last 24 h). */
    suspend fun find(context: Context, kind: Kind, title: String): String? {
        // Lite: provider/EPG images and the generated card only, no third-party requests.
        if (!PerformanceMode.tier(context).externalArtwork) return null
        val query = cleanTitle(title)
        if (query.length < 2) return null
        val key = "${kind.name}|${query.lowercase(Locale.ROOT)}"
        val now = System.currentTimeMillis()
        memory.get(key)?.takeIf { it.fresh(now) }?.let { return it.url }
        return withContext(Dispatchers.IO) {
            val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            readDisk(prefs.getString(key, null))?.takeIf { it.fresh(now) }?.let {
                memory.put(key, it)
                return@withContext it.url
            }
            val url = permits.withPermit {
                when (kind) {
                    Kind.SPORT -> sportsDb(query)
                    Kind.ANIME -> jikan(query) ?: tmdb(context, query)
                    Kind.SHOW -> tmdb(context, query) ?: tvmaze(query)
                }
            }
            val entry = Entry(url, System.currentTimeMillis())
            memory.put(key, entry)
            val editor = prefs.edit().putString(key, "${entry.at}\t${url.orEmpty()}")
            // Bounded: drop the oldest half once the map grows past its cap.
            val all = prefs.all
            if (all.size > MAX_DISK_ENTRIES) {
                all.entries.sortedBy { (it.value as? String)?.substringBefore('\t')?.toLongOrNull() ?: 0L }
                    .take(all.size / 2).forEach { editor.remove(it.key) }
            }
            editor.apply()
            url
        }
    }

    private fun Entry.fresh(now: Long) = now - at < if (url == null) NEGATIVE_TTL_MS else POSITIVE_TTL_MS

    private fun readDisk(value: String?): Entry? {
        val raw = value ?: return null
        val at = raw.substringBefore('\t').toLongOrNull() ?: return null
        return Entry(raw.substringAfter('\t', "").ifBlank { null }, at)
    }

    private val prefix = Regex("^(?:live|direct|en direct|replay|new|nouveau)\\s*[:\\-–|]\\s*", RegexOption.IGNORE_CASE)
    private val brackets = Regex("\\s*[\\[(][^\\])]*[\\])]")
    private val episode = Regex("\\s*[-–:]?\\s*\\b(?:s\\d{1,2}\\s*e\\d{1,3}|saison \\d+|season \\d+|ep(?:isode)?\\.? ?\\d+).*$", RegexOption.IGNORE_CASE)

    internal fun cleanTitle(title: String): String =
        title.replace(prefix, "").replace(brackets, "").replace(episode, "").replace(Regex("\\s+"), " ").trim()

    private val matchup = Regex("\\s+(?:vs?\\.?|versus|-|–)\\s+", RegexOption.IGNORE_CASE)

    private fun get(url: okhttp3.HttpUrl): JSONObject? = runCatching {
        http.newCall(Request.Builder().url(url).header("Accept", "application/json").build()).execute().use { response ->
            if (!response.isSuccessful) return null
            JSONObject(response.body?.string() ?: return null)
        }
    }.getOrNull()

    private fun JSONObject.firstImage(vararg names: String): String? =
        names.firstNotNullOfOrNull { name -> optString(name).takeIf { it.startsWith("http") } }

    private suspend fun sportsDb(query: String): String? = withTimeoutOrNull(REQUEST_TIMEOUT_MS * 2) {
        val base = "https://www.thesportsdb.com/api/v1/json/3"
        get("$base/searchevents.php".toHttpUrl().newBuilder().addQueryParameter("e", query.replace(matchup, " vs ")).build())
            ?.optJSONArray("event")?.optJSONObject(0)
            ?.firstImage("strThumb", "strPoster", "strBanner", "strSquare")
            ?: get("$base/searchteams.php".toHttpUrl().newBuilder()
                .addQueryParameter("t", query.split(matchup).first().trim()).build())
                ?.optJSONArray("teams")?.optJSONObject(0)
                ?.firstImage("strBadge", "strTeamBadge", "strLogo")
    }

    private fun jikan(query: String): String? =
        get("https://api.jikan.moe/v4/anime".toHttpUrl().newBuilder()
            .addQueryParameter("q", query).addQueryParameter("limit", "1").build())
            ?.optJSONArray("data")?.optJSONObject(0)?.optJSONObject("images")?.optJSONObject("jpg")
            ?.firstImage("large_image_url", "image_url")

    private fun tvmaze(query: String): String? =
        get("https://api.tvmaze.com/singlesearch/shows".toHttpUrl().newBuilder().addQueryParameter("q", query).build())
            ?.optJSONObject("image")?.firstImage("original", "medium")

    private suspend fun tmdb(context: Context, query: String): String? = withTimeoutOrNull(REQUEST_TIMEOUT_MS) {
        runCatching {
            EntryPointAccessors.fromApplication(context.applicationContext, RepositoryAccessEntryPoint::class.java)
                .mediaRepository().search(query).firstOrNull()
                ?.let { item -> item.backdrop?.takeIf { it.isNotBlank() } ?: item.image.takeIf { it.isNotBlank() } }
        }.getOrNull()
    }
}
