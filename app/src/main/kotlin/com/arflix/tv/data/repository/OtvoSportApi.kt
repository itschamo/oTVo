package com.arflix.tv.data.repository

import android.content.Context
import com.arflix.tv.data.model.SportsBroadcaster
import com.arflix.tv.data.model.SportsEventArtwork
import com.arflix.tv.data.model.SportsFixture
import com.arflix.tv.data.model.safeSportsImage
import com.arflix.tv.data.model.sportsEventIdentity
import com.arflix.tv.ui.screens.tv.live.SportsDbArtwork
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * oTVo's French TV sports listings (otvo-sport-api): live broadcasts, matches and event replays, never magazines.
 * Channels become broadcasters, matched to the user's IPTV channels like Arvio's own feed.
 */
@Singleton
class OtvoSportApi @Inject constructor(client: OkHttpClient, @ApplicationContext private val context: Context) {
    // The free host sleeps when idle: 15 s covers most wake-ups, the disk copy covers the rest.
    private val http = client.newBuilder().callTimeout(15, TimeUnit.SECONDS).build()
    private val mutex = Mutex()
    private val disk = File(context.cacheDir, "otvo_sport_matchs.json")
    /** ETag of the listing in [disk]: an unchanged listing answers 304, nothing downloaded or parsed. */
    private val etagFile = File(context.cacheDir, "otvo_sport_matchs.etag")
    @Volatile private var matches: List<JsonObject>? = null
    /** Sports missing from [matches] because the disk copy keeps only the checked ones (empty = full listing). */
    private var matchesHidden: Set<String> = emptySet()
    private var nextFetch = 0L

    /** Memory or disk copy, no request. */
    suspend fun peek(): List<SportsEventArtwork> = withContext(Dispatchers.IO) {
        mutex.withLock { readDisk() }
        select(matches.orEmpty())
    }

    suspend fun load(): List<SportsEventArtwork> = withContext(Dispatchers.IO) {
        val hidden = SportsSelection.hidden(context)
        if (SportsSelection.allHidden(hidden)) return@withContext emptyList()
        mutex.withLock {
            readDisk()
            // A sport checked again is absent from the trimmed copy: fetch now, without the ETag of that copy.
            val covers = hidden.containsAll(matchesHidden)
            val now = android.os.SystemClock.elapsedRealtime()
            if (now >= nextFetch || !covers) {
                val known = matches?.takeIf { it.isNotEmpty() && covers }
                // Only with a copy to fall back on: a 304 without one would leave the screen empty.
                val tag = known?.let { runCatching { etagFile.readLines().firstOrNull()?.trim() }.getOrNull()?.takeIf { it.isNotEmpty() } }
                var newTag: String? = null
                val fetched = runCatching {
                    val request = Request.Builder().url(ENDPOINT).get().apply { tag?.let { header("If-None-Match", it) } }.build()
                    http.newCall(request).execute().use { response ->
                        if (response.code == 304 && known != null) return@use known
                        check(response.isSuccessful)
                        val body = response.body ?: error("Empty oTVo sports listing")
                        // Chunked responses have an unknown length: bound the actual read.
                        check(!body.source().request(MAX_BYTES + 1))
                        parse(body.source().readUtf8()).also { newTag = response.header("ETag") }
                    }
                }.getOrNull()
                if (fetched != null) {
                    if (fetched !== known) matchesHidden = emptySet() // a 304 keeps the trimmed copy as it is
                    matches = fetched
                    // Disk: checked sports only, until their end + 1 h (expired ones purged at each write).
                    runCatching {
                        disk.writeText(JsonArray().apply { retained(fetched, hidden, System.currentTimeMillis()).forEach(::add) }.toString())
                        // ETag, then the sports left out of the disk copy.
                        etagFile.writeText("${(if (fetched === known) tag else newTag).orEmpty()}\n${(hidden + matchesHidden).sorted().joinToString(",")}")
                    }
                }
                // A failure keeps the copy: each event leaves it on its own at end + 1 h.
                nextFetch = now + if (fetched == null) 60_000L else 10 * 60_000L
            }
        }
        select(matches.orEmpty())
    }

    private fun readDisk() {
        if (matches != null) return
        matches = runCatching {
            if (disk.exists() && disk.length() <= MAX_BYTES) {
                // Sports unchecked when the copy was written are not in it (second line of the ETag file).
                matchesHidden = runCatching { etagFile.readLines().getOrNull(1) }.getOrNull()
                    ?.split(',')?.filter { it.isNotBlank() }?.toSet() ?: SportsSelection.hidden(context)
                retained(JsonParser.parseString(disk.readText()).asJsonArray.mapNotNull { it as? JsonObject }, emptySet(), System.currentTimeMillis())
            } else null
        }.getOrNull()
    }

    private fun select(raw: List<JsonObject>): List<SportsEventArtwork> {
        val hidden = SportsSelection.hidden(context)
        val now = System.currentTimeMillis()
        return toArtwork(raw, now).filter { SportsSelection.keeps(it, hidden, now) }
    }

    companion object {
        const val ENDPOINT = "https://otvo-sport-api.onrender.com/api/matchs"
        const val SOURCE = "oTVo"
        const val FIXTURE_PREFIX = "otvo:"
        private const val MAX_BYTES = 6_000_000L
        // shortcut: the listing has no end time, a broadcast counts as live for 3 h; use an API end time if one is added.
        const val LIVE_MS = 3 * 3600_000L
        /** A cached event stays one hour past its (estimated) end. */
        const val KEEP_AFTER_END_MS = 3600_000L
        private val PARIS: ZoneId = ZoneId.of("Europe/Paris")

        // French listing labels to the English terms GuideSport recognises; others stay as they are (Other sports).
        private val SPORTS = mapOf(
            "foot" to "Football", "basket" to "Basketball", "football americain" to "American football",
            "hockey sur glace" to "Ice hockey", "formule 1" to "Formula 1", "boxe" to "Boxing", "kick-boxing" to "Kickboxing",
            "flechettes" to "Darts", "volley-ball" to "Volleyball", "athletisme" to "Athletics", "cyclo-cross" to "Cycling",
            "velo" to "Cycling", "cyclisme" to "Cycling", "sports mecaniques" to "Motorsport", "automobilisme" to "Motorsport",
            "rallye" to "Motorsport", "endurance" to "Motorsport", "motocyclisme" to "Motorsport", "billard" to "Snooker",
            "vtt" to "Cycling", "ju jitsu" to "MMA", "jiu-jitsu" to "MMA", "jiu jitsu" to "MMA", "grappling" to "MMA",
            "sports de combat" to "MMA", "arts martiaux" to "MMA", "football australien" to "Australian football",
            // "tennis" alone would file it under Tennis.
            "tennis de table" to "Ping-pong", "beach-volley" to "Beach volleyball",
        )

        /** Every event the server keeps (it already drops magazines): many sports only air as replays (jiu-jitsu, biathlon…). */
        fun parse(body: String): List<JsonObject> =
            JsonParser.parseString(body).asJsonObject.getAsJsonArray("matchs").take(5000).mapNotNull { raw ->
                (raw as? JsonObject)?.takeIf { it.text("type") != "emission" }
            }

        /**
         * What the disk copy keeps: events of checked sports whose last airing has not ended an hour ago
         * (end = start + [LIVE_MS]); unreadable entries are dropped.
         */
        fun retained(raw: List<JsonObject>, hidden: Set<String>, now: Long): List<JsonObject> = raw.filter { item ->
            runCatching {
                val last = (item.get("diffusions") as? JsonArray)?.mapNotNull { (it as? JsonObject)?.let { d -> airing(d, false).start } }
                    ?.maxOrNull() ?: airing(item, true).start
                now < last + LIVE_MS + KEEP_AFTER_END_MS &&
                    (hidden.isEmpty() || SportsSelection.sportOf(sportLabel(item.text("sport").orEmpty()), item.text("competition")) !in hidden)
            }.getOrDefault(false)
        }

        fun sportLabel(sport: String): String {
            val key = java.text.Normalizer.normalize(sport, java.text.Normalizer.Form.NFD)
                .replace(Regex("\\p{M}+"), "").lowercase(java.util.Locale.ROOT).trim()
            return SPORTS[key] ?: sport
        }

        private class Airing(val start: Long, val channels: List<String>, val direct: Boolean, val replay: Boolean)
        private class Row(val item: JsonObject, val title: String, val sport: String, val start: Long, val channels: List<String>,
            val direct: Boolean, val replay: Boolean, val others: List<Airing>)

        private fun airing(o: JsonObject, withMainChannel: Boolean) = Airing(
            LocalDate.parse(o.text("date")).atTime(LocalTime.parse(o.text("heure_debut"))).atZone(PARIS).toInstant().toEpochMilli(),
            ((o.get("chaines") as? JsonArray)?.mapNotNull { c -> c.takeUnless { it.isJsonNull }?.asString }.orEmpty() +
                listOfNotNull(o.text("chaine_tv").takeIf { withMainChannel })).map { it.trim() }.filter { it.isNotEmpty() }.distinct(),
            o.flag("est_direct"), o.text("type") == "rediffusion")

        /**
         * One event per match and start time; a match on several channels keeps all of them. An entry with `diffusions`
         * (the live broadcast and its replays, grouped by the server) shows its airing on now, else the next one, else the last.
         */
        fun toArtwork(raw: List<JsonObject>, now: Long): List<SportsEventArtwork> = raw.mapNotNull { item ->
            runCatching {
                val airings = (item.get("diffusions") as? JsonArray)?.mapNotNull { d -> (d as? JsonObject)?.let { airing(it, false) } }
                    ?.sortedBy { it.start }?.takeIf { it.isNotEmpty() } ?: listOf(airing(item, true))
                val shown = airings.firstOrNull { now < it.start + LIVE_MS } ?: airings.last()
                Row(item, item.text("titre")?.takeIf { it.isNotBlank() } ?: return@runCatching null,
                    sportLabel(item.text("sport")?.takeIf { it.isNotBlank() } ?: return@runCatching null),
                    shown.start, shown.channels, shown.direct, shown.replay, airings.filter { it !== shown && now < it.start + LIVE_MS })
            }.getOrNull()
        }.groupBy { "${it.start}|${sportsEventIdentity(it.title)}" }.values.map { group ->
            val first = group.first()
            val item = first.item; val title = first.title; val sport = first.sport; val start = first.start
            val direct = group.any { it.direct }
            val status = when {
                now < start -> "scheduled"
                now >= start + LIVE_MS -> "finished"
                direct -> "live"
                else -> "scheduled"
            }
            val logos = item.get("logos") as? JsonObject
            val home = safeSportsImage(logos?.text("domicile"))
            val away = safeSportsImage(logos?.text("exterieur"))
            val teams = SportsDbArtwork.splitTeams(SportsDbArtwork.cleanQuery(title))
            SportsEventArtwork(title, safeSportsImage(item.text("thumb_url")).orEmpty(), listOf(sport), start,
                homeBadge = home.takeIf { away != null }, awayBadge = away.takeIf { home != null },
                homeTeam = teams?.first, awayTeam = teams?.second, source = SOURCE,
                fixture = SportsFixture(id = "$FIXTURE_PREFIX$start:${sportsEventIdentity(title)}", league = item.text("competition"),
                    qualifier = null, venue = null, round = null, status = status, observedAt = now, homeScore = null, awayScore = null,
                    broadcasters = group.flatMap { it.channels }.distinct().map { SportsBroadcaster(it, "France", start) },
                    airings = group.flatMap { it.others }.distinctBy { it.start to it.channels }
                        .map { SportsBroadcaster(it.channels.joinToString(", "), "France", it.start) }.takeIf { it.isNotEmpty() },
                    // A live airing at the same start wins over a replay of it.
                    replay = !direct && group.all { it.replay }))
        }

        private fun JsonObject.text(key: String): String? = get(key)?.takeUnless { it.isJsonNull }?.asString
        private fun JsonObject.flag(key: String): Boolean = runCatching { get(key)?.asBoolean == true }.getOrDefault(false)
    }
}
