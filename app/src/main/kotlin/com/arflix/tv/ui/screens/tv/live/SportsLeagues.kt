package com.arflix.tv.ui.screens.tv.live

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * A championship the viewer can pick for its sport. [terms] find it in an event's title,
 * competition, fixture league and programme description.
 */
internal data class SportsLeague(val sport: GuideSport, val name: String, val terms: Regex) {
    val key: String get() = "${sport.name}|$name"
}

private fun league(sport: GuideSport, name: String, pattern: String) =
    SportsLeague(sport, name, Regex("(?<![\\p{L}\\p{N}])(?:$pattern)(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE))

/** The championships offered per sport, in the order the picker shows them. */
internal val sportsLeagues: List<SportsLeague> = listOf(
    league(GuideSport.FOOTBALL, "Ligue 1", "ligue 1|ligue1"),
    league(GuideSport.FOOTBALL, "Ligue 2", "ligue 2|ligue2"),
    league(GuideSport.FOOTBALL, "Premier League", "premier league|epl"),
    league(GuideSport.FOOTBALL, "La Liga", "la ?liga|laliga"),
    league(GuideSport.FOOTBALL, "Serie A", "serie a"),
    league(GuideSport.FOOTBALL, "Bundesliga", "bundesliga"),
    league(GuideSport.FOOTBALL, "Ligue des champions", "champions league|ligue des champions|uefa champions"),
    league(GuideSport.FOOTBALL, "Ligue Europa", "europa league|ligue europa"),
    league(GuideSport.FOOTBALL, "Coupe de France", "coupe de france"),
    league(GuideSport.RUGBY, "Top 14", "top ?14"),
    league(GuideSport.RUGBY, "Pro D2", "pro ?d2"),
    league(GuideSport.RUGBY, "Championship", "rfu championship|championship"),
    league(GuideSport.RUGBY, "Premiership", "premiership|gallagher"),
    league(GuideSport.RUGBY, "Champions Cup", "champions cup|investec champions"),
    league(GuideSport.RUGBY, "Six Nations", "six nations|6 nations|tournoi des (?:6|six) nations"),
    league(GuideSport.RUGBY, "URC", "urc|united rugby championship"),
    league(GuideSport.BASKETBALL, "NBA", "nba"),
    league(GuideSport.BASKETBALL, "EuroLeague", "euroleague|euroligue"),
    league(GuideSport.BASKETBALL, "Betclic Élite", "betclic [ée]lite|pro a"),
    league(GuideSport.TENNIS, "ATP", "atp"),
    league(GuideSport.TENNIS, "WTA", "wta"),
    league(GuideSport.TENNIS, "Grand Chelem", "roland[- ]garros|wimbledon|us open|open d'australie|australian open"),
    league(GuideSport.AMERICAN_FOOTBALL, "NFL", "nfl"),
    league(GuideSport.HOCKEY, "NHL", "nhl"),
    league(GuideSport.BASEBALL, "MLB", "mlb"),
    league(GuideSport.MMA, "UFC", "ufc"),
)

internal fun sportsLeaguesFor(sport: GuideSport): List<SportsLeague> = sportsLeagues.filter { it.sport == sport }

/**
 * With championships picked for its sport, an event shows only when it belongs to one of them
 * (all of them together, in the sport's own section). A sport with none picked shows everything.
 */
internal fun sportsLeagueAllowed(event: SportsGuideEvent, selected: Set<String>): Boolean {
    if (selected.isEmpty()) return true
    val picked = sportsLeagues.filter { it.sport == event.sport && it.key in selected }
    if (picked.isEmpty()) return true
    val text = listOfNotNull(event.title, event.competition, event.fixture?.league, event.programme.description)
        .joinToString(" ")
    return picked.any { it.terms.containsMatchIn(text) }
}

/** The Sports screen's view choices, also the presentation cache's key. */
internal data class SportsViewOptions(
    val hidden: Set<GuideSport> = emptySet(),
    val leagues: Set<String> = emptySet(),
    val calendar: Boolean = false,
)

/** Picked championships and the calendar view, kept on this device next to the hidden sports. */
internal object SportsViewPrefs {
    private const val FILE = "arvio_sports_prefs"
    private const val LEAGUES = "selected_leagues"
    private const val CALENDAR = "calendar_view"

    private fun prefs(context: android.content.Context) =
        context.getSharedPreferences(FILE, android.content.Context.MODE_PRIVATE)

    fun leagues(context: android.content.Context): Set<String> {
        val known = sportsLeagues.mapTo(HashSet()) { it.key }
        return prefs(context).getStringSet(LEAGUES, emptySet()).orEmpty().filterTo(HashSet()) { it in known }
    }

    fun saveLeagues(context: android.content.Context, keys: Set<String>) {
        prefs(context).edit().putStringSet(LEAGUES, HashSet(keys)).apply()
    }

    fun calendar(context: android.content.Context): Boolean = prefs(context).getBoolean(CALENDAR, false)

    fun saveCalendar(context: android.content.Context, calendar: Boolean) {
        prefs(context).edit().putBoolean(CALENDAR, calendar).apply()
    }
}

/** Words of the calendar rows, resolved by the screen in the app's language. */
internal data class SportsCalendarLabels(val live: String, val today: String, val tomorrow: String)

/**
 * The calendar view: what is on now, then one row per day for the coming week, each in start
 * order. Sports and championships are filtered by the caller.
 */
internal fun sportsCalendarRows(
    events: List<SportsGuideEvent>,
    now: Long,
    hidden: Set<GuideSport>,
    labels: SportsCalendarLabels,
    zone: ZoneId = ZoneId.systemDefault(),
    days: Int = 7,
): List<SportsGuideRow> {
    val visible = events.filter { it.hasChannels(now) && it.sport !in hidden }
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val dayFormat = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.getDefault())
    val (live, later) = visible.partition { it.isOnAir(now) }
    return buildList {
        if (live.isNotEmpty()) add(SportsGuideRow("calendar-live", labels.live, live.sortedBy { it.programme.startUtcMillis }))
        later.filter { it.programme.startUtcMillis > now }
            .groupBy { Instant.ofEpochMilli(it.programme.startUtcMillis).atZone(zone).toLocalDate() }
            .filterKeys { !it.isBefore(today) && it.isBefore(today.plusDays(days.toLong())) }
            .toSortedMap()
            .forEach { (date, dayEvents) ->
                val title = when (date) {
                    today -> labels.today
                    today.plusDays(1) -> labels.tomorrow
                    else -> date.format(dayFormat).replaceFirstChar { it.titlecase(Locale.getDefault()) }
                }
                add(SportsGuideRow("calendar-$date", title,
                    dayEvents.sortedWith(compareBy<SportsGuideEvent> { it.programme.startUtcMillis }.thenBy { it.id })))
            }
    }
}
