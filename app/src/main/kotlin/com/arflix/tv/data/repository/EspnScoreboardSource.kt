package com.arflix.tv.data.repository

import android.content.Context
import com.arflix.tv.data.model.SportsEventArtwork
import com.arflix.tv.data.model.SportsFixture
import com.arflix.tv.data.model.safeSportsImage
import com.arflix.tv.data.model.sportsEventIdentity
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
 * Hardware tiers bound the cost: none on LITE, the picked championships (or a short default list)
 * with limited concurrency on BALANCED, every league on FULL.
 */
@Singleton
class EspnScoreboardSource @Inject constructor(client: OkHttpClient, @ApplicationContext private val context: Context) {
    internal data class League(val path: String, val genre: String, val name: String, val pick: String)

    private val http = client.newBuilder().callTimeout(6, TimeUnit.SECONDS).retryOnConnectionFailure(false).build()
    private val mutex = Mutex()
    private var cache = emptyList<SportsEventArtwork>()
    private var cacheKey = ""
    private var cacheUntil = 0L

    suspend fun load(): List<SportsEventArtwork> = withContext(Dispatchers.IO) {
        val tier = PerformanceMode.tier
        if (tier == PerformanceTier.LITE) return@withContext emptyList()
        val leagues = if (tier == PerformanceTier.FULL) LEAGUES else {
            val picked = pickedLeagueNames()
            LEAGUES.filter { if (picked.isEmpty()) it.pick in BALANCED_DEFAULT else it.pick in picked }
        }
        val key = leagues.joinToString { it.path }
        mutex.withLock {
            val now = android.os.SystemClock.elapsedRealtime()
            if (key == cacheKey && now < cacheUntil) return@withLock cache
            val today = LocalDate.now()
            val dates = "${today.format(DAY)}-${today.plusDays(6).format(DAY)}"
            val permits = Semaphore(tier.artworkConcurrency.coerceAtLeast(1))
            val result = coroutineScope {
                leagues.map { league ->
                    async { permits.withPermit { runCatching { fetch(league, dates) }.getOrDefault(emptyList()) } }
                }.awaitAll().flatten()
            }
            cache = result
            cacheKey = key
            cacheUntil = now + if (result.isEmpty()) 2 * 60_000L else 10 * 60_000L
            result
        }
    }

    /** The championships picked in the Sports screen (see SportsViewPrefs), by their name. */
    private fun pickedLeagueNames(): Set<String> =
        context.getSharedPreferences("arvio_sports_prefs", Context.MODE_PRIVATE)
            .getStringSet("selected_leagues", emptySet()).orEmpty()
            .mapTo(HashSet()) { it.substringAfter('|') }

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
        )
        private val BALANCED_DEFAULT = setOf("Ligue 1", "Top 14", "Ligue des champions", "NBA")

        /** One scoreboard as sports metadata; events without both teams are left out. */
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
                    val home = teams.firstOrNull { it.text("homeAway") == "home" } ?: return@runCatching null
                    val away = teams.firstOrNull { it.text("homeAway") == "away" } ?: return@runCatching null
                    val homeName = home.team("displayName") ?: return@runCatching null
                    val awayName = away.team("displayName") ?: return@runCatching null
                    val statusType = event.getAsJsonObject("status")?.getAsJsonObject("type")
                    val status = when {
                        statusType?.text("name").orEmpty().contains("POSTPONED") -> "postponed"
                        statusType?.text("state") == "in" -> "live"
                        statusType?.text("state") == "post" -> "finished"
                        else -> "scheduled"
                    }
                    val title = "$homeName vs $awayName"
                    SportsEventArtwork(
                        title = title, background = "", genres = listOf(league.genre), startsAt = start,
                        homeBadge = safeSportsImage(home.team("logo")), awayBadge = safeSportsImage(away.team("logo")),
                        homeTeam = homeName, awayTeam = awayName, source = "ESPN",
                        fixture = SportsFixture(
                            id = "espn:$idSport:$id", league = league.name, qualifier = null,
                            venue = competition.getAsJsonObject("venue")?.text("fullName"), round = null,
                            status = status, observedAt = observedAt,
                            homeScore = home.text("score")?.toIntOrNull().takeIf { status != "scheduled" },
                            awayScore = away.text("score")?.toIntOrNull().takeIf { status != "scheduled" },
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

        private fun JsonObject.text(key: String): String? = get(key)?.takeUnless { it.isJsonNull }?.asString
        private fun JsonObject.team(key: String): String? = getAsJsonObject("team")?.text(key)?.takeIf { it.isNotBlank() }
    }
}
