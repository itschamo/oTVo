package com.arflix.tv.ui.screens.tv.live

import android.content.Context
import android.util.LruCache
import com.arflix.tv.network.OkHttpProvider
import com.arflix.tv.util.PerformanceMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import org.json.JSONObject
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.Locale
import java.util.concurrent.TimeUnit

/** What TheSportsDB knows about a match: a picture (thumb/fanart) and/or both team badges. */
internal data class SportsDbArt(val image: String? = null, val homeBadge: String? = null, val awayBadge: String? = null,
    /** [image] is a competition badge: shown whole (Fit), never cropped. */
    val logo: Boolean = false) {
    val hasBadges: Boolean get() = homeBadge != null && awayBadge != null
}

/** A TheSportsDB league the free key lists by id: next/past events and the competition's art. */
internal data class TsdbLeague(val id: String, val sport: GuideSport, val name: String, val terms: Regex) {
    /** Same key as the Sports picker's championships (`SportsLeague.key`). */
    val key: String get() = "${sport.name}|$name"
}

/** One fixture of a league feed; [title] is "Home vs Away" or the event's own name (Grand Prix, tournament). */
internal data class TsdbEvent(val id: String, val title: String, val startMs: Long, val image: String?,
    val home: String?, val away: String?, val homeBadge: String?, val awayBadge: String?, val status: String,
    /** Round number and season ("14", "2026-2027"): the key to the whole round's fixtures. */
    val round: String? = null, val season: String? = null)

private fun tsdbLeague(id: String, sport: GuideSport, name: String, pattern: String) =
    TsdbLeague(id, sport, name, Regex("(?<![\\p{L}\\p{N}])(?:$pattern)(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE))

/**
 * Sports card artwork from TheSportsDB (free key "123", ~30 requests/min).
 * Event search first (strThumb/strFanart + team badges), then each team's badge; without two
 * teams, the competition's art ([competitionArt]).
 * Memory LRU + bounded disk map with TTL, one shared request per key, and a pause after HTTP 429.
 * Never called in Lite, nor for sports the viewer unchecked (their cards are never built).
 */
internal object SportsDbArtwork {
    private const val BASE = "https://www.thesportsdb.com/api/v1/json/123"
    private const val PREFS = "otvo_sportsdb_artwork"
    private const val MAX_DISK_ENTRIES = 800
    private const val POSITIVE_TTL_MS = 7 * 24 * 60 * 60_000L
    private const val NEGATIVE_TTL_MS = 24 * 60 * 60_000L
    private const val RATE_LIMIT_PAUSE_MS = 60_000L
    private const val SEP = '\u0001'
    private const val FEEDS = "otvo_sportsdb_feeds"
    // Fixture times rarely move: 6 h keeps the free quota for artwork lookups.
    private const val FEED_TTL_MS = 6 * 60 * 60_000L
    // Feeds are stored compact (no descriptions); bounded by count, size and age so a small TV stick never fills up.
    private const val MAX_FEEDS = 80
    private const val MAX_FEED_CHARS = 200_000
    private const val FEED_MAX_AGE_MS = 48 * 60 * 60_000L
    private val roundRegex = Regex("[1-9]\\d{0,2}")
    private val seasonRegex = Regex("\\d{4}(?:-\\d{4})?")
    // A generic programme ("Rugby : Champions Cup") is the league fixture starting within 2 h of its slot.
    private const val SLOT_MS = 2 * 60 * 60_000L

    /** Popular leagues by TheSportsDB id; names match the Sports picker's championships where it has them. */
    val LEAGUES = listOf(
        tsdbLeague("4550", GuideSport.RUGBY, "Champions Cup", "champions cup|investec champions|coupe des champions"),
        tsdbLeague("4430", GuideSport.RUGBY, "Top 14", "top ?14"),
        tsdbLeague("4714", GuideSport.RUGBY, "Six Nations", "six nations|6 nations|tournoi des (?:6|six) nations"),
        tsdbLeague("4407", GuideSport.MOTOGP, "MotoGP", "moto ?gp"),
        tsdbLeague("4370", GuideSport.F1, "Formula 1", "f1|formula 1|formula one|formule 1"),
        tsdbLeague("4387", GuideSport.BASKETBALL, "NBA", "nba"),
        tsdbLeague("4546", GuideSport.BASKETBALL, "EuroLeague", "euroleague|euroligue"),
        tsdbLeague("4464", GuideSport.TENNIS, "ATP", "atp"),
        tsdbLeague("4517", GuideSport.TENNIS, "WTA", "wta"),
        tsdbLeague("4480", GuideSport.FOOTBALL, "Ligue des champions", "champions league|ligue des champions|uefa champions"),
        tsdbLeague("4334", GuideSport.FOOTBALL, "Ligue 1", "ligue 1|ligue1"),
        tsdbLeague("4328", GuideSport.FOOTBALL, "Premier League", "premier league|epl"),
        tsdbLeague("4335", GuideSport.FOOTBALL, "La Liga", "la ?liga|laliga"),
        tsdbLeague("4332", GuideSport.FOOTBALL, "Serie A", "serie a"),
        tsdbLeague("4331", GuideSport.FOOTBALL, "Bundesliga", "bundesliga"),
    )

    private class Entry(val art: SportsDbArt?, val at: Long)

    private val memory = LruCache<String, Entry>(300)
    private val inFlight = HashMap<String, Deferred<SportsDbArt?>>()
    private val feedsInFlight = HashMap<String, Deferred<List<TsdbEvent>>>()
    // Requests outlive the card that asked: scrolling away must not waste a finished lookup.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val permits by lazy { Semaphore(PerformanceMode.tier.artworkConcurrency) }
    private val http by lazy { OkHttpProvider.client.newBuilder().callTimeout(4, TimeUnit.SECONDS).build() }
    @Volatile private var pausedUntil = 0L

    /**
     * Null when nothing was found (now or within the last 24 h), in Lite, or while rate-limited.
     * [startMs] (programme slot) and [hint] (competition) let a generic title of a known league
     * resolve to the fixture on at that time, else to the competition's own art.
     */
    suspend fun find(context: Context, title: String, startMs: Long? = null, hint: String? = null): SportsDbArt? {
        if (!PerformanceMode.tier(context).externalArtwork) return null
        val query = cleanQuery(title)
        if (query.length < 3) return null
        val teams = splitTeams(query)
        if (teams == null) leagueFor("$title ${hint.orEmpty()}")?.let { return slotArt(context, it, startMs) }
        // "v2": misses cached before the competition fallback must not hide it for 24 h.
        val key = "event|v2|" + (teams?.let { "${it.first} vs ${it.second}" } ?: query).lowercase(Locale.ROOT)
        return cached(context, key) {
            val json = searchEventJson(teams?.let { "${it.first} vs ${it.second}" } ?: query)
            val event = json?.let(::eventArt)
            when {
                event?.image != null || event?.hasBadges == true -> event
                teams == null -> competitionArt(context, query, json) ?: event
                else -> {
                    val home = event?.homeBadge ?: teamBadge(context, teams.first)
                    val away = event?.awayBadge ?: home?.let { teamBadge(context, teams.second) }
                    SportsDbArt(homeBadge = home, awayBadge = away).takeIf { it.hasBadges }
                }
            }
        }
    }

    private suspend fun teamBadge(context: Context, team: String): String? =
        cached(context, "team|" + team.lowercase(Locale.ROOT)) {
            get("$BASE/searchteams.php".toHttpUrl().newBuilder().addQueryParameter("t", team).build())
                ?.optJSONArray("teams")?.optJSONObject(0)
                ?.image("strBadge", "strTeamBadge", "strLogo")?.let { SportsDbArt(homeBadge = it) }
        }?.homeBadge

    private suspend fun searchEventJson(query: String): JSONObject? =
        get("$BASE/searchevents.php".toHttpUrl().newBuilder().addQueryParameter("e", query.replace(' ', '_')).build())
            ?.optJSONArray("event")?.optJSONObject(0)

    private fun eventArt(event: JSONObject): SportsDbArt? = SportsDbArt(
        image = event.image("strThumb", "strFanart", "strBanner", "strSquare"),
        homeBadge = event.image("strHomeTeamBadge"),
        awayBadge = event.image("strAwayTeamBadge"),
    ).takeIf { it.image != null || it.homeBadge != null || it.awayBadge != null }

    /**
     * No two teams ("Rugby : Champions Cup", a Grand Prix, a tournament): the event without its sport
     * prefix, then its competition's own art (fanart, banner, badge) via the event's league or a
     * league of that sport whose name matches. Colourful art instead of the grey sport icon.
     */
    private suspend fun competitionArt(context: Context, query: String, found: JSONObject?): SportsDbArt? {
        val prefix = query.substringBefore(':', "").trim()
        val sport = GuideSport.fromText(prefix.ifEmpty { query })
        val label = if (prefix.isNotEmpty() && sport != null) query.substringAfter(':').trim() else query
        val event = found ?: label.takeIf { it != query && it.length >= 3 }?.let { searchEventJson(it) }
        event?.let(::eventArt)?.takeIf { it.image != null }?.let { return it }
        event?.optString("idLeague")?.takeIf { it.all(Char::isDigit) && it.isNotEmpty() }?.let { id ->
            leagueArtById(context, id)?.let { return it }
        }
        event?.image("strLeagueBadge")?.let { return SportsDbArt(image = it) }
        val sportName = sport?.let { TSDB_SPORT[it] ?: it.title } ?: return null
        val wanted = label.lowercase(Locale.ROOT)
        if (wanted.length < 3) return null
        return cached(context, "league|$sportName|$wanted") {
            // shortcut: the free key returns only a few leagues per sport; a paid key would list them all.
            val leagues = get("$BASE/search_all_leagues.php".toHttpUrl().newBuilder().addQueryParameter("s", sportName).build())
                ?.optJSONArray("countries") ?: return@cached null
            (0 until leagues.length()).mapNotNull { leagues.optJSONObject(it) }.firstOrNull { league ->
                listOf(league.optString("strLeague"), league.optString("strLeagueAlternate")).any { names ->
                    names.split(',').any { name -> name.trim().lowercase(Locale.ROOT).let { it.length >= 3 && (wanted.contains(it) || it.contains(wanted)) } }
                }
            }?.let(::leagueArt)
        }
    }

    private fun leagueArt(league: JSONObject): SportsDbArt? =
        league.image("strFanart1", "strFanart2", "strBanner", "strPoster")?.let { SportsDbArt(image = it) }
            ?: league.image("strBadge")?.let { SportsDbArt(image = it, logo = true) }

    private suspend fun leagueArtById(context: Context, id: String): SportsDbArt? = cached(context, "league|$id") {
        get("$BASE/lookupleague.php".toHttpUrl().newBuilder().addQueryParameter("id", id).build())
            ?.optJSONArray("leagues")?.optJSONObject(0)?.let(::leagueArt)
    }

    /** The known league a programme or card label names, never one of another sport. */
    internal fun leagueFor(text: String): TsdbLeague? {
        val sport = GuideSport.fromText(text)
        return LEAGUES.firstOrNull { (sport == null || it.sport == sport) && it.terms.containsMatchIn(text) }
    }

    /** The single fixture of [league] starting within 2 h of [startMs] (picture or both badges), else the competition's art. */
    private suspend fun slotArt(context: Context, league: TsdbLeague, startMs: Long?): SportsDbArt? {
        if (startMs != null) {
            leagueEvents(context, league).filter { kotlin.math.abs(it.startMs - startMs) <= SLOT_MS }.singleOrNull()?.let { match ->
                val art = match.image?.let { SportsDbArt(image = it) }
                    ?: SportsDbArt(homeBadge = match.homeBadge, awayBadge = match.awayBadge).takeIf { it.hasBadges }
                if (art != null) return art
            }
        }
        // Multiplex, generic title or no fixture at that time: the competition's own badge/banner.
        return leagueArtById(context, league.id)
    }

    /**
     * Fixtures of [league], disk-cached 6 h; empty in Lite. The free key gives one next and one past
     * event, but `eventsround.php` returns a whole round (9-12 matches): the rounds of those two
     * events are fetched too (at most 2 more calls). Leagues without rounds (tennis) keep the two.
     * `eventsseason.php` (first 15 of the season) and `eventsday.php` (3 a day) are capped too low to help.
     */
    suspend fun leagueEvents(context: Context, league: TsdbLeague): List<TsdbEvent> {
        if (!PerformanceMode.tier(context).externalArtwork) return emptyList()
        val base = (leagueFeed(context, "eventsnextleague.php", mapOf("id" to league.id)) +
            leagueFeed(context, "eventspastleague.php", mapOf("id" to league.id))).distinctBy { it.id }
        val rounds = base.mapNotNull { event ->
            val round = event.round?.takeIf { it.matches(roundRegex) } ?: return@mapNotNull null
            event.season?.takeIf { it.matches(seasonRegex) }?.let { round to it }
        }.distinct().take(2)
        return (base + rounds.flatMap { (round, season) ->
            leagueFeed(context, "eventsround.php", mapOf("id" to league.id, "r" to round, "s" to season))
        }).distinctBy { it.id }
    }

    private suspend fun leagueFeed(context: Context, endpoint: String, params: Map<String, String>): List<TsdbEvent> {
        // "v2": the compact form; raw JSON feeds saved before are never read back (and age out).
        val key = "v2:" + endpoint + params.entries.joinToString("&", "?") { "${it.key}=${it.value}" }
        val prefs = context.applicationContext.getSharedPreferences(FEEDS, Context.MODE_PRIVATE)
        val request = synchronized(feedsInFlight) { feedsInFlight.getOrPut(key) {
            scope.async(start = CoroutineStart.LAZY) {
                try {
                    val now = System.currentTimeMillis()
                    val saved = prefs.getString(key, null)
                    val savedAt = saved?.substringBefore(SEP)?.toLongOrNull() ?: 0L
                    val stale = saved?.substringAfter(SEP)?.let(::decodeEvents)
                    if (stale != null && now - savedAt < FEED_TTL_MS || now < pausedUntil) return@async stale.orEmpty()
                    val url = "$BASE/$endpoint".toHttpUrl().newBuilder().apply { params.forEach { (k, v) -> addQueryParameter(k, v) } }.build()
                    // A failed call keeps the last feed rather than emptying the calendar.
                    val fresh = get(url)?.toString()?.let(::parseLeagueEvents) ?: return@async stale.orEmpty()
                    storeFeed(prefs, key, "$now$SEP${encodeEvents(fresh)}", now)
                    fresh
                } finally {
                    synchronized(feedsInFlight) { feedsInFlight.remove(key) }
                }
            }
        } }
        request.start()
        return request.await()
    }

    private fun storeFeed(prefs: android.content.SharedPreferences, key: String, value: String, now: Long) {
        val editor = prefs.edit().putString(key, value)
        // Oldest first: expired feeds go, then the oldest until under the count and size caps.
        val others = prefs.all.filterKeys { it != key }.mapNotNull { (k, v) -> (v as? String)?.let { Triple(k, it.substringBefore(SEP).toLongOrNull() ?: 0L, it.length) } }
            .sortedBy { it.second }
        var count = others.size + 1
        var chars = others.sumOf { it.third } + value.length
        others.forEach { (k, at, length) ->
            if (now - at > FEED_MAX_AGE_MS || count > MAX_FEEDS || chars > MAX_FEED_CHARS) {
                editor.remove(k); count--; chars -= length
            }
        }
        editor.apply()
    }

    private const val FIELD = '\u0002'
    private const val RECORD = '\u0003'

    /** Compact disk form: only the fields a card or the calendar uses. */
    internal fun encodeEvents(events: List<TsdbEvent>): String = events.joinToString("$RECORD") { e ->
        listOf(e.id, e.title, e.startMs.toString(), e.image, e.home, e.away, e.homeBadge, e.awayBadge, e.status, e.round, e.season)
            .joinToString("$FIELD") { it.orEmpty().filter { c -> c != FIELD && c != RECORD && c != SEP } }
    }

    internal fun decodeEvents(raw: String): List<TsdbEvent> = if (raw.isEmpty()) emptyList() else raw.split(RECORD).mapNotNull { record ->
        val f = record.split(FIELD).map { it.ifEmpty { null } }
        if (f.size < 11) return@mapNotNull null
        TsdbEvent(f[0] ?: return@mapNotNull null, f[1] ?: return@mapNotNull null, f[2]?.toLongOrNull() ?: return@mapNotNull null,
            f[3], f[4], f[5], f[6], f[7], f[8] ?: "scheduled", f[9], f[10])
    }

    /** One `eventsnextleague` / `eventspastleague` / `eventsround` body; events without a start time are left out. */
    internal fun parseLeagueEvents(body: String): List<TsdbEvent> {
        val events = runCatching { JSONObject(body).optJSONArray("events") }.getOrNull() ?: return emptyList()
        return (0 until events.length()).mapNotNull { index ->
            val event = events.optJSONObject(index) ?: return@mapNotNull null
            fun text(name: String) = event.optString(name).takeIf { it.isNotBlank() && it != "null" }
            val id = text("idEvent")?.takeIf { it.all(Char::isDigit) } ?: return@mapNotNull null
            // strTimestamp and dateEvent/strTime are UTC; a date alone has no usable slot.
            val stamp = text("strTimestamp") ?: text("strTime")?.let { time -> text("dateEvent")?.let { "${it}T$time" } }
            val start = stamp?.let { runCatching { LocalDateTime.parse(it.take(19)).toInstant(ZoneOffset.UTC).toEpochMilli() }.getOrNull() }
                ?: return@mapNotNull null
            val home = text("strHomeTeam")
            val away = text("strAwayTeam")
            val title = if (home != null && away != null) "$home vs $away" else text("strEvent") ?: return@mapNotNull null
            val status = text("strStatus").orEmpty().lowercase(Locale.ROOT)
            TsdbEvent(id, title, start, event.image("strThumb", "strFanart", "strBanner", "strSquare"),
                home, away, event.image("strHomeTeamBadge"), event.image("strAwayTeamBadge"),
                when {
                    status.contains("postp") || status == "pst" -> "postponed"
                    status.contains("finish") || status in setOf("ft", "aet", "pen", "aot") -> "finished"
                    else -> "scheduled"
                }, text("intRound"), text("strSeason"))
        }
    }

    // TheSportsDB's sport names where they differ from GuideSport titles.
    private val TSDB_SPORT = mapOf(
        GuideSport.FOOTBALL to "Soccer", GuideSport.F1 to "Motorsport", GuideSport.MOTOGP to "Motorsport",
        GuideSport.MOTORSPORT to "Motorsport", GuideSport.AMERICAN_FOOTBALL to "American Football",
        GuideSport.MMA to "Fighting", GuideSport.BOXING to "Fighting",
    )

    private suspend fun cached(context: Context, key: String, fetch: suspend () -> SportsDbArt?): SportsDbArt? {
        val now = System.currentTimeMillis()
        memory.get(key)?.takeIf { it.fresh(now) }?.let { return it.art }
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        // Lazy start: the job is in the map before it can finish and remove itself.
        val request = synchronized(inFlight) { inFlight.getOrPut(key) {
            scope.async(start = CoroutineStart.LAZY) {
                try {
                    readDisk(prefs.getString(key, null))?.takeIf { it.fresh(now) }?.let {
                        memory.put(key, it)
                        return@async it.art
                    }
                    if (System.currentTimeMillis() < pausedUntil) return@async null
                    val art = fetch()
                    // A 429 during the lookup is not "nothing found": retry after the pause.
                    if (art == null && System.currentTimeMillis() < pausedUntil) return@async null
                    store(prefs, key, Entry(art, System.currentTimeMillis()))
                    art
                } finally {
                    synchronized(inFlight) { inFlight.remove(key) }
                }
            }
        } }
        request.start()
        return request.await()
    }

    private fun store(prefs: android.content.SharedPreferences, key: String, entry: Entry) {
        memory.put(key, entry)
        val art = entry.art
        val editor = prefs.edit().putString(key, listOf(entry.at, art?.image.orEmpty(), art?.homeBadge.orEmpty(), art?.awayBadge.orEmpty(),
            if (art?.logo == true) "1" else "").joinToString("$SEP"))
        val all = prefs.all
        // Bounded: drop the oldest half once the map grows past its cap.
        if (all.size > MAX_DISK_ENTRIES) {
            all.entries.sortedBy { (it.value as? String)?.substringBefore(SEP)?.toLongOrNull() ?: 0L }
                .take(all.size / 2).forEach { editor.remove(it.key) }
        }
        editor.apply()
    }

    private fun Entry.fresh(now: Long) = now - at < if (art == null) NEGATIVE_TTL_MS else POSITIVE_TTL_MS

    private fun readDisk(raw: String?): Entry? {
        val parts = raw?.split(SEP) ?: return null
        val at = parts.getOrNull(0)?.toLongOrNull() ?: return null
        val art = SportsDbArt(parts.getOrNull(1)?.ifBlank { null }, parts.getOrNull(2)?.ifBlank { null }, parts.getOrNull(3)?.ifBlank { null },
            logo = parts.getOrNull(4) == "1")
        return Entry(art.takeIf { it.image != null || it.homeBadge != null }, at)
    }

    // The permit wraps one HTTP call only: a lookup nested in another (team badges) can never deadlock.
    private suspend fun get(url: okhttp3.HttpUrl): JSONObject? = permits.withPermit { getNow(url) }

    private fun getNow(url: okhttp3.HttpUrl): JSONObject? = runCatching {
        http.newCall(Request.Builder().url(url).header("Accept", "application/json").build()).execute().use { response ->
            if (response.code == 429) pausedUntil = System.currentTimeMillis() + RATE_LIMIT_PAUSE_MS
            if (!response.isSuccessful) return null
            JSONObject(response.body?.string() ?: return null)
        }
    }.getOrNull()

    private fun JSONObject.image(vararg names: String): String? =
        names.firstNotNullOfOrNull { name -> optString(name).takeIf { it.startsWith("http") } }

    // "|FR| ", "FR: ", "[FR]", "LIVE:", "Football:" style prefixes and quality/language tags.
    private val leadingTag = Regex("^(?:\\s*(?:[|\\[(][A-Za-z]{2,3}[|\\])]|[A-Za-z]{2}\\s*[:|]|live\\s*[:|\\-]|direct\\s*[:|\\-]|en direct\\s*[:|\\-]))+", RegexOption.IGNORE_CASE)
    private val bracketed = Regex("\\s*[\\[(][^\\])]*[\\])]")
    private val qualityTag = Regex("\\b(?:vostfr|multi|sd|hd|fhd|uhd|4k|8k|hevc|h265|1080p|720p|50fps|60fps|live|direct|replay)\\b", RegexOption.IGNORE_CASE)
    // Language codes only at either end, upper case: "US Open" or "En Avant Guingamp" stay intact.
    private val edgeLanguage = Regex("^(?:FR|EN|UK|DE|ES|IT|PT|NL|BE|CH)\\b|\\b(?:FR|EN|UK|US|DE|ES|IT|PT|NL|BE|CH|VF|VO)$")
    private val clock = Regex("\\b\\d{1,2}[:h]\\d{2}\\b")
    private val separators = Regex("\\s+(?:vs?\\.?|versus|[-–—])\\s+|\\s*[/@]\\s*", RegexOption.IGNORE_CASE)

    /** Match label without provider tags, competition prefix, times or quality/language marks. */
    internal fun cleanQuery(title: String): String {
        val plain = title.replace(leadingTag, "").replace(bracketed, " ").replace(clock, " ")
        // "Ligue 1: PSG vs OM" -> the matchup; a colon without a matchup after it keeps the whole label.
        val afterColon = plain.substringAfterLast(':')
        val body = if (plain.contains(':') && separators.containsMatchIn(afterColon)) afterColon else plain
        fun tidy(text: String) = text.replace(Regex("\\s+"), " ").trim(' ', '-', '|', ',', '.')
        return tidy(tidy(body.replace(qualityTag, " ")).replace(edgeLanguage, ""))
    }

    /** Home and away teams; "Away @ Home" (US style) is swapped. */
    internal fun splitTeams(query: String): Pair<String, String>? {
        val sides = query.split(separators).map { it.trim() }.filter { it.isNotEmpty() }
        if (sides.size != 2 || sides.any { it.length < 2 }) return null
        return if (Regex("\\s*@\\s*").containsMatchIn(query)) sides[1] to sides[0] else sides[0] to sides[1]
    }
}
