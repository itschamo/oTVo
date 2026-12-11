package com.arflix.tv.data.repository

import android.content.Context
import com.arflix.tv.data.model.SportsEventArtwork
import com.arflix.tv.data.model.SportsFixture
import com.arflix.tv.data.model.safeSportsImage
import com.arflix.tv.data.model.sportsEventIdentity
import com.arflix.tv.ui.screens.tv.live.SportsDbArtwork
import com.arflix.tv.ui.screens.tv.live.TsdbEvent
import com.arflix.tv.ui.screens.tv.live.TsdbLeague
import com.arflix.tv.util.PerformanceMode
import com.arflix.tv.util.PerformanceTier
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * ESPN's public scoreboards for the week, as sports metadata: teams, badges, start times, live
 * status and scores. They join Arvio's own sports metadata and match the provider's EPG like it.
 * Hardware tiers bound the cost: none on LITE; each checked sport loads its picked championships (all of them when none is picked),
 * concurrency by tier; never the leagues of unchecked sports.
 */
@Singleton
class EspnScoreboardSource @Inject constructor(client: OkHttpClient, @ApplicationContext private val context: Context) {
    internal data class League(val path: String, val genre: String, val name: String, val pick: String)

    private val http = client.newBuilder().callTimeout(6, TimeUnit.SECONDS).retryOnConnectionFailure(false).build()
    private val mutex = Mutex()
    // One entry per league path: checking a sport fetches only its leagues, unchecking one drops them.
    private val leagueCache = HashMap<String, Pair<Long, List<SportsEventArtwork>>>()

    suspend fun load(): List<SportsEventArtwork> = withContext(Dispatchers.IO) {
        val tier = PerformanceMode.tier
        if (tier == PerformanceTier.LITE) {
            mutex.withLock { leagueCache.clear() }
            return@withContext emptyList()
        }
        val hidden = SportsSelection.hidden(context)
        // Every checked sport: its picked championships, or all of them when none is picked
        // (same rule as sportsLeagueAllowed). Championships of one sport never hide another sport.
        val picked = pickedLeagueKeys()
        fun wanted(sport: String, pick: String) = sport !in hidden && (picked.none { it.startsWith("$sport|") } || "$sport|$pick" in picked)
        val leagues = LEAGUES.filter { wanted(SportsSelection.sportOf(it.genre, it.name), it.pick) }
        // TheSportsDB by league id for championships ESPN has no scoreboard for (MotoGP, tennis, EuroLeague…).
        val espnKeys = LEAGUES.mapTo(HashSet()) { "${SportsSelection.sportOf(it.genre, it.name)}|${it.pick}" }
        val sportsDb = SportsDbArtwork.LEAGUES.filter { it.key !in espnKeys && wanted(it.sport.name, it.name) }
        val espn = mutex.withLock {
            val wanted = leagues.mapTo(HashSet()) { it.path }
            leagueCache.keys.retainAll(wanted)
            val now = android.os.SystemClock.elapsedRealtime()
            val missing = leagues.filter { (leagueCache[it.path]?.first ?: 0L) <= now }
            if (missing.isNotEmpty()) {
                // J-1..J+7: yesterday's late results through next week, nothing older or further.
                val today = LocalDate.now()
                val dates = "${today.minusDays(1).format(DAY)}-${today.plusDays(7).format(DAY)}"
                val permits = Semaphore(tier.artworkConcurrency.coerceAtLeast(1))
                coroutineScope {
                    missing.map { league ->
                        async { league to permits.withPermit { runCatching { fetch(league, dates) }.getOrDefault(emptyList()) } }
                    }.awaitAll()
                }.forEach { (league, events) ->
                    leagueCache[league.path] = (now + if (events.isEmpty()) 2 * 60_000L else 10 * 60_000L) to events
                }
            }
            val wall = System.currentTimeMillis()
            leagues.flatMap { league -> leagueCache[league.path]?.second.orEmpty() }
                .filter { SportsSelection.inWindow(it.startsAt, wall) }
        }
        val wall = System.currentTimeMillis()
        espn + sportsDb.flatMap { league ->
            runCatching { SportsDbArtwork.leagueEvents(context, league) }.getOrDefault(emptyList())
                .map { sportsDbFixture(it, league, wall) }
        }.filter { SportsSelection.inWindow(it.startsAt, wall) }
    }

    /** The championships picked in the Sports screen (see SportsViewPrefs), as "SPORT|name" keys. */
    private fun pickedLeagueKeys(): Set<String> =
        context.getSharedPreferences("arvio_sports_prefs", Context.MODE_PRIVATE)
            .getStringSet("selected_leagues", emptySet()).orEmpty()

    private fun fetch(league: League, dates: String): List<SportsEventArtwork> {
        val url = "https://site.api.espn.com/apis/site/v2/sports/${league.path}/scoreboard?dates=$dates&limit=200"
        val body = http.newCall(Request.Builder().url(url).get().build()).execute().use { response ->
            if (!response.isSuccessful) return emptyList()
            val source = response.body?.source() ?: return emptyList()
            // Bounded read: a scoreboard is small, anything bigger is not one.
            if (source.request(MAX_BYTES + 1)) return emptyList()
            source.readUtf8()
        }
        return parseEspnScoreboard(body, league, System.currentTimeMillis())
    }

    internal companion object {
        private const val MAX_BYTES = 3_000_000L
        private val DAY: DateTimeFormatter = DateTimeFormatter.BASIC_ISO_DATE

        val LEAGUES = listOf(
            League("soccer/fra.1", "Soccer", "Ligue 1", "Ligue 1"),
            League("soccer/fra.2", "Soccer", "Ligue 2", "Ligue 2"),
            League("soccer/eng.1", "Soccer", "Premier League", "Premier League"),
            League("soccer/esp.1", "Soccer", "La Liga", "La Liga"),
            League("soccer/ita.1", "Soccer", "Serie A", "Serie A"),
            League("soccer/ger.1", "Soccer", "Bundesliga", "Bundesliga"),
            League("soccer/uefa.champions", "Soccer", "UEFA Champions League", "Ligue des champions"),
            League("soccer/uefa.europa", "Soccer", "UEFA Europa League", "Ligue Europa"),
            League("rugby/270559", "Rugby", "Top 14", "Top 14"),
            League("rugby/267979", "Rugby", "Premiership", "Premiership"),
            League("rugby/271937", "Rugby", "Champions Cup", "Champions Cup"),
            League("rugby/180659", "Rugby", "Six Nations", "Six Nations"),
            League("basketball/nba", "Basketball", "NBA", "NBA"),
            League("football/nfl", "American football", "NFL", "NFL"),
            League("hockey/nhl", "Ice hockey", "NHL", "NHL"),
            League("baseball/mlb", "Baseball", "MLB", "MLB"),
            League("racing/f1", "Formula 1", "Formula 1", "Formula 1"),
        )

        /** One scoreboard as sports metadata; without home/away teams (Grand Prix, tournament) the event's own name is the title. */
        fun parseEspnScoreboard(body: String, league: League, observedAt: Long): List<SportsEventArtwork> {
            val root = runCatching { JsonParser.parseString(body).asJsonObject }.getOrNull() ?: return emptyList()
            val events = runCatching { root.getAsJsonArray("events") }.getOrNull() ?: return emptyList()
            val idSport = league.path.substringBefore('/').filter { it in 'a'..'z' }
            return events.take(300).mapNotNull { raw ->
                runCatching {
                    val event = raw.asJsonObject
                    val id = event.get("id").asString.takeIf { it.all(Char::isDigit) } ?: return@runCatching null
                    val start = OffsetDateTime.parse(event.get("date").asString).toInstant().toEpochMilli()
                    val competition = event.getAsJsonArray("competitions")?.firstOrNull()?.asJsonObject ?: return@runCatching null
                    val teams = competition.getAsJsonArray("competitors")?.map { it.asJsonObject }.orEmpty()
                    val home = teams.firstOrNull { it.text("homeAway") == "home" }
                    val away = teams.firstOrNull { it.text("homeAway") == "away" }
                    val homeName = home?.team("displayName")
                    val awayName = away?.team("displayName")
                    val statusType = event.getAsJsonObject("status")?.getAsJsonObject("type")
                    val status = when {
                        statusType?.text("name").orEmpty().contains("POSTPONED") -> "postponed"
                        statusType?.text("state") == "in" -> "live"
                        statusType?.text("state") == "post" -> "finished"
                        else -> "scheduled"
                    }
                    val title = if (homeName != null && awayName != null) "$homeName vs $awayName"
                        else event.text("name")?.takeIf { it.isNotBlank() } ?: return@runCatching null
                    SportsEventArtwork(
                        title = title, background = "", genres = listOf(league.genre), startsAt = start,
                        homeBadge = safeSportsImage(home?.team("logo")).takeIf { awayName != null },
                        awayBadge = safeSportsImage(away?.team("logo")).takeIf { homeName != null },
                        homeTeam = homeName?.takeIf { awayName != null }, awayTeam = awayName?.takeIf { homeName != null }, source = "ESPN",
                        fixture = SportsFixture(
                            id = "espn:$idSport:$id", league = league.name, qualifier = null,
                            venue = competition.getAsJsonObject("venue")?.text("fullName"), round = null,
                            status = status, observedAt = observedAt,
                            homeScore = home?.text("score")?.toIntOrNull().takeIf { status != "scheduled" },
                            awayScore = away?.text("score")?.toIntOrNull().takeIf { status != "scheduled" },
                            // ESPN's broadcasters are mostly US ones: matching them to the provider's
                            // channels would pair the wrong country's feeds, so only the EPG decides.
                            broadcasters = emptyList(),
                        ),
                    )
                }.getOrNull()
            }
        }

        /** Arvio's metadata first; an ESPN fixture it already has (same teams, within 3 h) is left out. */
        fun merge(metadata: List<SportsEventArtwork>, espn: List<SportsEventArtwork>): List<SportsEventArtwork> {
            if (espn.isEmpty()) return metadata
            val known = metadata.filter { it.startsAt != null }.groupBy { sportsEventIdentity(it.title) }
            return metadata + espn.filter { item ->
                known[sportsEventIdentity(item.title)].orEmpty()
                    .none { kotlin.math.abs(it.startsAt!! - item.startsAt!!) < 3 * 3600_000L }
            }
        }

        /** A TheSportsDB league fixture as sports metadata; its numeric id is the one Arvio's own feed uses. */
        fun sportsDbFixture(event: TsdbEvent, league: TsdbLeague, observedAt: Long) = SportsEventArtwork(
            title = event.title, background = safeSportsImage(event.image).orEmpty(), genres = listOf(league.sport.title),
            startsAt = event.startMs, homeBadge = safeSportsImage(event.homeBadge), awayBadge = safeSportsImage(event.awayBadge),
            homeTeam = event.home, awayTeam = event.away, source = "TheSportsDB",
            fixture = SportsFixture(id = event.id, league = league.name, qualifier = null, venue = null, round = null,
                status = event.status, observedAt = observedAt, homeScore = null, awayScore = null, broadcasters = emptyList()),
        )

        private fun JsonObject.text(key: String): String? = get(key)?.takeUnless { it.isJsonNull }?.asString
        private fun JsonObject.team(key: String): String? = getAsJsonObject("team")?.text(key)?.takeIf { it.isNotBlank() }
    }
}
