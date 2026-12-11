package com.arflix.tv.data.repository

import com.arflix.tv.BuildConfig
import com.arflix.tv.data.model.SportsEventArtwork
import com.arflix.tv.data.model.parseSportsMetadata
import com.arflix.tv.data.model.trimSportsMetadata
import com.arflix.tv.util.Constants
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File

/**
 * Arvio's sports calendar (one server document). Memory and disk keep only the checked sports and
 * J-1..J+7 ([SportsSelection]); every sport unchecked means no request at all.
 */
@Singleton
class SportsMetadataRepository @Inject constructor(client: OkHttpClient, @ApplicationContext private val context: Context) {
    private val http = client.newBuilder().callTimeout(8, TimeUnit.SECONDS).retryOnConnectionFailure(false).build()
    private val mutex = Mutex()
    private val diskMutex = Mutex()
    @Volatile private var cached = emptyList<SportsEventArtwork>()
    private var retryAfter = 0L
    @Volatile private var lastSuccess = 0L
    private val disk = File(context.cacheDir, "sports-fixtures.json")
    /** Unchecked sports the memory/disk copies were trimmed for; null = unknown (fresh process). */
    @Volatile private var trimmedFor: Set<String>? = null

    private fun keep(hidden: Set<String>, now: Long) = { sport: String, league: String?, startsAt: Long ->
        SportsSelection.inWindow(startsAt, now) && SportsSelection.sportOf(sport, league) !in hidden
    }

    suspend fun peek(): List<SportsEventArtwork> = withContext(Dispatchers.IO) {
        val hidden = SportsSelection.hidden(context)
        val now = System.currentTimeMillis()
        diskMutex.withLock {
            if (cached.isNotEmpty()) cached else runCatching {
                if (disk.exists() && System.currentTimeMillis() - disk.lastModified() < 86_400_000 && disk.length() <= 6_000_000)
                    parseSportsMetadata(disk.readText()).also { cached = it; lastSuccess = disk.lastModified() } else emptyList()
            }.getOrDefault(emptyList())
        }.filter { SportsSelection.keeps(it, hidden, now) }
    }

    /** Drops unchecked sports and stale fixtures from memory and disk, without any request. */
    private suspend fun purge(hidden: Set<String>, now: Long) {
        cached = cached.filter { SportsSelection.keeps(it, hidden, now) }
        diskMutex.withLock {
            runCatching {
                if (cached.isEmpty()) disk.delete()
                else if (disk.exists() && disk.length() <= 6_000_000) disk.writeText(trimSportsMetadata(disk.readText(), keep(hidden, now)))
            }
        }
        trimmedFor = hidden
    }

    suspend fun load(): List<SportsEventArtwork> = withContext(Dispatchers.IO) {
        mutex.withLock {
            val hidden = SportsSelection.hidden(context)
            val wall = System.currentTimeMillis()
            if (SportsSelection.allHidden(hidden)) {
                purge(hidden, wall)
                return@withLock emptyList()
            }
            val now = android.os.SystemClock.elapsedRealtime()
            // A sport checked again was trimmed away locally: only the server has its fixtures.
            val newlyChecked = trimmedFor?.let { (it - hidden).isNotEmpty() } == true
            if (now < retryAfter && !newlyChecked) {
                if (trimmedFor != hidden) purge(hidden, wall)
                return@withLock cached.filter { SportsSelection.inWindow(it.startsAt, wall) }
            }
            val endpoint = BuildConfig.SPORTS_METADATA_URL.ifBlank {
                "${Constants.NETLIFY_BACKEND_URL.ifBlank { "https://auth.arvio.tv/.netlify/functions" }}/sports-metadata"
            }
            val result = runCatching {
                http.newCall(Request.Builder().url(endpoint).get().build()).execute().use { response ->
                    check(response.isSuccessful)
                    val body = response.body ?: error("Empty sports metadata")
                    check(body.contentLength() <= 6_000_000)
                    // Chunked responses have an unknown length. Bound the actual read too.
                    check(!body.source().request(6_000_001L))
                    val json = trimSportsMetadata(body.source().readUtf8(), keep(hidden, wall))
                    val parsed = parseSportsMetadata(json)
                    diskMutex.withLock { runCatching { if (parsed.isNotEmpty()) disk.writeText(json) else disk.delete() } }
                    parsed
                }
            }.getOrNull()
            if (result != null) { cached = result; lastSuccess = System.currentTimeMillis(); trimmedFor = hidden }
            else if (System.currentTimeMillis() - lastSuccess > 86_400_000) cached = emptyList()
            retryAfter = now + if (result.isNullOrEmpty()) 60_000 else 120_000
            cached.filter { SportsSelection.inWindow(it.startsAt, wall) }
        }
    }
}
