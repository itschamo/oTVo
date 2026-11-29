package com.arflix.tv.ui.screens.tv.live

import androidx.compose.runtime.Immutable
import com.arflix.tv.data.model.IptvNowNext
import com.arflix.tv.data.model.IptvProgram
import com.arflix.tv.data.model.PlaylistGroupKey
import com.arflix.tv.data.repository.IptvRepository
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.text.Normalizer
import java.util.Locale

/**
 * Smart Live TV sections built from the programmes that are on air right now.
 *
 * The sidebar sections are fixed; their content is a live scan of the EPG on
 * FHD/4K channels only (falling back to the best variant of each channel when
 * a playlist carries no quality tags at all). Classification mixes the EPG
 * `<category>` with keyword detection on the programme title and description,
 * and finally the channel's own group/name as a weak signal.
 */
enum class LiveNowSection(val id: String, val label: String, val icon: CategoryIcon) {
    Sport("live:sport", "Sport", CategoryIcon.Sport),
    Cinema("live:cinema", "Cinema", CategoryIcon.Movie),
    Anime("live:anime", "Anime", CategoryIcon.Kids),
    Documentary("live:documentary", "Documentary", CategoryIcon.Docs),
    News("live:news", "News", CategoryIcon.News),
    Entertainment("live:entertainment", "Entertainment", CategoryIcon.Grid);

    companion object {
        private val byId = entries.associateBy { it.id }
        /**
         * Sections offered in the sidebar and Settings. Sport stays a classifier (sport
         * programmes must not land in Entertainment) but the native Sports view replaces its row.
         */
        val selectable: List<LiveNowSection> = entries.filterNot { it == Sport }
        fun fromId(id: String): LiveNowSection? = byId[id]
    }
}

internal const val LIVE_NOW_CATEGORY_PREFIX = "live:"

internal fun isLiveNowCategoryId(id: String): Boolean = id.startsWith(LIVE_NOW_CATEGORY_PREFIX)

// ─────────────────────────────────────────────────────────────────────────
// Classification
// ─────────────────────────────────────────────────────────────────────────

private val DIACRITICS = Regex("\\p{Mn}+")
private val NON_WORD = Regex("[^a-z0-9]+")

/** Lowercase, accent-free, single-spaced text so FR and EN keywords share one table. */
internal fun normalizeLiveNowText(text: String): String {
    if (text.isEmpty()) return text
    val decomposed = Normalizer.normalize(text.lowercase(Locale.ROOT), Normalizer.Form.NFD)
    return DIACRITICS.replace(decomposed, "").replace(NON_WORD, " ").trim()
}

private fun words(vararg terms: String): Regex =
    Regex("\\b(?:" + terms.joinToString("|") { Regex.escape(it).replace(" ", "\\E\\s+\\Q") } + ")\\b")

/**
 * EPG genre tables, checked in this order. Order matters: an "animation film"
 * belongs to Anime, a "sports news" magazine to Sport, a "documentary series"
 * to Documentary.
 */
private val EPG_GENRES: List<Pair<LiveNowSection, Regex>> = listOf(
    LiveNowSection.Anime to words(
        "anime", "animes", "animation", "animations", "dessin anime", "dessins animes", "cartoon", "cartoons",
        "manga", "mangas", "animated", "animacion", "animazione", "zeichentrick", "anime series",
        "jeunesse", "enfants", "kids", "children", "youth", "programme jeunesse",
    ),
    LiveNowSection.Sport to words(
        "sport", "sports", "sportif", "sportive", "football", "soccer", "rugby", "tennis", "basket", "basketball",
        "cyclisme", "cycling", "golf", "handball", "volley", "volleyball", "athletisme", "athletics", "boxe", "boxing",
        "mma", "ufc", "catch", "wrestling", "formule 1", "formula 1", "f1", "motogp", "moteurs", "motorsport",
        "sports mecaniques", "hockey", "ski", "natation", "swimming", "equitation", "hippisme", "nfl", "nba",
        "baseball", "cricket", "snooker", "darts", "flechettes", "deportes", "fussball", "calcio",
    ),
    LiveNowSection.Documentary to words(
        "documentaire", "documentaires", "documentary", "documentaries", "docu", "docuserie", "doc",
        "reportage", "reportages", "nature", "animalier", "wildlife", "decouverte", "voyage", "travel",
        "documental", "dokumentation",
    ),
    LiveNowSection.News to words(
        "news", "info", "infos", "information", "informations", "journal", "journal televise", "jt",
        "actualite", "actualites", "actualidad", "nachrichten", "notizie", "telegiornale", "meteo", "weather",
        "politique", "politics", "debat", "current affairs", "breaking news", "edition speciale",
    ),
    LiveNowSection.Cinema to words(
        "film", "films", "movie", "movies", "cinema", "telefilm", "feature film", "pelicula", "spielfilm",
        "long metrage", "court metrage",
    ),
    LiveNowSection.Entertainment to words(
        "divertissement", "entertainment", "serie", "series", "sitcom", "soap", "feuilleton", "telenovela",
        "jeu", "jeux", "game show", "quiz", "talk show", "talk", "variete", "varietes", "humour", "comedy",
        "telerealite", "reality", "realite", "magazine", "emission", "show", "spectacle", "musique", "music",
        "concert", "clips", "lifestyle", "cuisine", "cooking", "unterhaltung", "intrattenimento",
    ),
)

/** Title keywords: stricter than EPG genres, since a title rarely names its own genre. */
private val TITLE_KEYWORDS: List<Pair<LiveNowSection, Regex>> = listOf(
    LiveNowSection.Anime to words(
        "dessin anime", "dessins animes", "anime", "cartoon", "cartoons", "manga", "dragon ball", "one piece",
        "naruto", "pokemon", "boruto", "my hero academia", "demon slayer", "bleach", "looney tunes", "simpsons",
        "bob l eponge", "spongebob", "tom et jerry", "tom and jerry", "scooby doo",
    ),
    LiveNowSection.Sport to words(
        "ligue 1", "ligue 2", "ligue des champions", "champions league", "europa league", "premier league",
        "liga", "serie a", "bundesliga", "top 14", "pro d2", "six nations", "roland garros", "wimbledon",
        "us open", "grand prix", "gp", "tour de france", "nba", "nfl", "nhl", "mlb", "ufc", "boxe", "match",
        "coupe du monde", "world cup", "euro 2024", "euro 2028", "jeux olympiques", "olympics", "masters",
        "atp", "wta", "moto gp", "motogp", "f1", "formule 1", "formula 1", "football", "rugby", "tennis",
        "handball", "basket", "multiplex", "jour de foot", "canal football club", "telefoot", "sport", "sports", "foot",
    ),
    LiveNowSection.Documentary to words("documentaire", "documentary", "reportage", "enquete exclusive", "zone interdite"),
    LiveNowSection.News to words(
        "journal", "le 13h", "le 20h", "le 19 20", "jt", "info", "infos", "news", "actualites", "flash",
        "edition", "meteo", "weather", "telematin", "bfm", "midi en france", "soir 3", "le grand journal",
    ),
    LiveNowSection.Cinema to words("film", "le film", "cinema", "movie"),
    LiveNowSection.Entertainment to words(
        "saison", "season", "episode", "ep", "show", "quiz", "jeu", "talk", "late show", "tonight show",
        "koh lanta", "the voice", "star academy", "n oubliez pas les paroles", "questions pour un champion",
        "des chiffres et des lettres", "masterchef", "top chef", "pekin express", "danse avec les stars",
    ),
)

/** A season/episode code ("S02E05", "S2 E5") or a release year in brackets ("Heat (1995)"). */
private val EPISODE_CODE = Regex("\\bs\\d{1,2}\\s?e\\d{1,3}\\b")
private val MATCHUP = Regex("\\s(?:vs?|versus|contre|-)\\s", RegexOption.IGNORE_CASE)
private val RELEASE_YEAR = Regex("\\((?:19|20)\\d{2}\\)")
private val DESCRIPTION_LEAD = 140

/** Programmes that should never fill a section: off-air slates, shopping, filler. */
private val FILLER = words(
    "fin des programmes", "programme termine", "off air", "no signal", "pas de programme", "no programme",
    "no information", "aucune information", "teleshopping", "infomercial", "sendepause", "to be announced", "tba",
    "programme a venir", "a suivre",
)

/** Channel names that reliably broadcast one kind of content, used as a last resort. */
private val CHANNEL_HINTS: List<Pair<LiveNowSection, Regex>> = listOf(
    LiveNowSection.Anime to words(
        "cartoon network", "cartoonito", "boomerang", "nickelodeon", "nick jr", "nicktoons", "disney junior",
        "disney channel", "disney xd", "gulli", "canal j", "tiji", "piwi", "teletoon", "toonami", "mangas",
        "j one", "game one", "adn", "crunchyroll", "baby tv", "kids", "jeunesse", "enfants", "cartoons", "anime",
    ),
    LiveNowSection.Sport to words(
        "sport", "sports", "espn", "eurosport", "dazn", "bein", "rmc sport", "canal sport", "foot", "golf", "l equipe", "infosport", "sky sport", "tnt sports", "supersport", "eleven", "arena sport",
    ),
    LiveNowSection.News to words(
        "news", "info", "infos", "bfm", "bfmtv", "cnews", "lci", "franceinfo", "france info", "euronews",
        "cnn", "bbc news", "sky news", "al jazeera", "france 24", "i24", "nachrichten", "tagesschau",
    ),
    LiveNowSection.Documentary to words(
        "discovery", "national geographic", "nat geo", "planete", "ushuaia", "histoire tv",
        "toute l histoire", "science et vie", "animaux", "animal planet", "history", "rmc decouverte",
        "rmc story", "doc", "docu", "documentaire", "arte",
    ),
    LiveNowSection.Cinema to words(
        "cinema", "cine", "ocs", "tcm", "paramount", "action", "movies", "movie", "film", "films",
        "hbo", "warner tv", "sky cinema",
    ),
    LiveNowSection.Entertainment to words(
        "series", "serie", "comedie", "comedy", "rtl9", "ab1", "w9", "tmc", "tfx", "6ter", "cherie 25",
        "paris premiere", "teva", "nrj 12", "c8", "cstar", "mtv", "music", "musique", "entertainment",
    ),
)

/** Classifies one live programme. Returns null when nothing is confident enough. */
internal fun classifyLiveNowProgramme(
    title: String,
    description: String?,
    category: String?,
    channelName: String = "",
    channelGroup: String = "",
): LiveNowSection? {
    val normalizedTitle = normalizeLiveNowText(title)
    if (normalizedTitle.isBlank() || FILLER.containsMatchIn(normalizedTitle)) return null

    // 1. EPG genre (the provider's own classification) wins.
    val normalizedCategory = category?.let(::normalizeLiveNowText).orEmpty()
    if (normalizedCategory.isNotEmpty()) {
        EPG_GENRES.firstOrNull { (_, terms) -> terms.containsMatchIn(normalizedCategory) }?.let { return it.first }
    }

    // 2. Keywords in the title, then in the start of the description (FR EPGs
    //    commonly open with "Film. Comedie." / "Serie. Policier." / "Documentaire.").
    TITLE_KEYWORDS.firstOrNull { (_, terms) -> terms.containsMatchIn(normalizedTitle) }?.let { return it.first }
    GuideSport.fromText(normalizedTitle)?.let { return LiveNowSection.Sport }
    val normalizedLead = description?.take(DESCRIPTION_LEAD)?.let(::normalizeLiveNowText).orEmpty()
    if (normalizedLead.isNotEmpty()) {
        EPG_GENRES.firstOrNull { (_, terms) -> terms.containsMatchIn(normalizedLead) }?.let { return it.first }
    }
    if (EPISODE_CODE.containsMatchIn(normalizedTitle) || EPISODE_CODE.containsMatchIn(title.lowercase(Locale.ROOT))) {
        return LiveNowSection.Entertainment
    }

    // 3. Weak signals: the channel itself.
    val channelText = normalizeLiveNowText("$channelName $channelGroup")
    val hint = CHANNEL_HINTS.firstOrNull { (_, terms) -> terms.containsMatchIn(channelText) }?.first
    if (hint == LiveNowSection.Sport) {
        // A sports channel airing "A vs B" or any sport name is a live event; studio filler is not.
        return if (MATCHUP.containsMatchIn(title) || !nonEvent.containsMatchIn(title)) LiveNowSection.Sport else null
    }
    if (hint == null && RELEASE_YEAR.containsMatchIn(title)) return LiveNowSection.Cinema
    return hint
}

// ─────────────────────────────────────────────────────────────────────────
// Channel selection: FHD/4K only, one entry per channel
// ─────────────────────────────────────────────────────────────────────────

internal data class LiveNowCandidate(
    val id: String,
    val name: String,
    val group: String,
    val quality: Quality,
)

private val VARIANT_NOISE = Regex(
    "\\b(?:fhd|uhd|4k|8k|hd|sd|hq|lq|hdr|hdr10|dolby|vision|hevc|h265|h 265|h264|x265|1080[pi]?|720[pi]?|2160[pi]?|" +
        "50 ?fps|60 ?fps|fps|backup|bkp|raw|multi|vip|ott|sat|alt|test|\\d{1,2} ?bit)\\b"
)
private val COUNTRY_PREFIX = Regex("^\\s*(?:\\[[^\\]]{1,6}]|\\([^)]{1,6}\\)|[a-z]{2,3}\\s*[|:\\-]|[a-z]{2,3}\\s+(?=\\S))")
private val BRACKETED = Regex("[\\[(][^\\])]*[\\])]")
private val SPACES = Regex("\\s+")

/**
 * The name two variants of one channel share: "FR| TF1 FHD", "TF1 HEVC (backup)"
 * and "[FR] TF1 4K" all become "tf1".
 */
internal fun liveNowChannelKey(name: String): String {
    val lower = name.lowercase(Locale.ROOT)
    val withoutPrefix = if (COUNTRY_PREFIX.find(lower)?.let { m ->
            val token = m.value.trim().trim('[', ']', '(', ')', '|', ':', '-').trim().uppercase(Locale.ROOT)
            token.length in 2..3 && (token in LIVE_NOW_COUNTRY_TOKENS)
        } == true) lower.replaceFirst(COUNTRY_PREFIX, "") else lower
    val stripped = BRACKETED.replace(withoutPrefix, " ")
    val normalized = normalizeLiveNowText(stripped)
    return VARIANT_NOISE.replace(normalized, " ").replace(SPACES, " ").trim().ifEmpty { normalized }
}

private val LIVE_NOW_COUNTRY_TOKENS = setOf(
    "FR", "FRA", "UK", "GB", "US", "USA", "DE", "GER", "ES", "ESP", "IT", "ITA", "NL", "BE", "CH", "PT", "BR",
    "CA", "AR", "TR", "PL", "RO", "MA", "DZ", "TN", "AF", "IN", "PK", "SE", "NO", "DK", "FI", "GR", "RU",
    "IL", "IR", "MX", "AU", "IE", "AT", "HU", "CZ", "SK", "HR", "RS", "BG", "AL", "EX", "VIP",
)

private fun Quality.liveNowRank(): Int = when (this) {
    Quality.K4 -> 4
    Quality.FHD -> 3
    Quality.HD -> 2
    Quality.SD -> 1
    Quality.UNKNOWN -> 0
}

internal fun Quality.isLiveNowPremium(): Boolean = this == Quality.FHD || this == Quality.K4

/**
 * Keeps one candidate per channel, FHD/4K only. When the scope has no FHD/4K
 * channel at all (playlists without quality tags), falls back to the best
 * variant of every channel so the sections are not empty. Input order is kept.
 */
internal fun selectLiveNowCandidates(candidates: List<LiveNowCandidate>): List<LiveNowCandidate> {
    if (candidates.isEmpty()) return emptyList()
    val hasPremium = candidates.any { it.quality.isLiveNowPremium() }
    val pool = if (hasPremium) candidates.filter { it.quality.isLiveNowPremium() } else candidates
    val best = LinkedHashMap<String, LiveNowCandidate>(pool.size)
    pool.forEach { candidate ->
        val key = liveNowChannelKey(candidate.name)
        val current = best[key]
        if (current == null || candidate.quality.liveNowRank() > current.quality.liveNowRank()) {
            // Replacing keeps the first-seen insertion slot, so playlist order survives.
            best[key] = candidate
        }
    }
    return best.values.toList()
}

// ─────────────────────────────────────────────────────────────────────────
// Scan of the programmes on air
// ─────────────────────────────────────────────────────────────────────────

internal data class LiveNowScanOutcome(
    /** Channel ids per section, in candidate (playlist) order. */
    val sections: Map<LiveNowSection, List<String>>,
    /** When the first of the scanned programmes ends; the next scan is due then. */
    val nextChangeAtMs: Long,
    val scannedChannels: Int,
)

internal const val LIVE_NOW_MIN_RESCAN_MS = 60_000L
internal const val LIVE_NOW_MAX_RESCAN_MS = 10 * 60_000L

/**
 * Classifies what [candidates] are airing at [nowMs]. [visitLive] streams each
 * candidate's programmes overlapping now (from the EPG index or the in-memory
 * guide); programmes that are not live at [nowMs] are ignored. A programme
 * airing on two remaining channels (simulcasts, unnamed duplicates) is listed once.
 */
internal fun scanLiveNowSections(
    candidates: List<LiveNowCandidate>,
    nowMs: Long,
    hiddenSections: Set<LiveNowSection>,
    visitLive: (ids: Set<String>, visitor: (String, IptvProgram) -> Unit) -> Unit,
    batchSize: Int = 900,
    checkActive: () -> Unit = {},
): LiveNowScanOutcome {
    val wanted = LiveNowSection.entries.filterNot { it in hiddenSections }.toSet()
    if (candidates.isEmpty() || wanted.isEmpty()) {
        return LiveNowScanOutcome(emptyMap(), nowMs + LIVE_NOW_MAX_RESCAN_MS, 0)
    }
    val byId = candidates.associateBy { it.id }
    val liveProgramme = HashMap<String, IptvProgram>(candidates.size)
    var nextChange = Long.MAX_VALUE
    candidates.chunked(batchSize.coerceAtLeast(1)).forEach { batch ->
        checkActive()
        visitLive(batch.mapTo(LinkedHashSet()) { it.id }) { id, programme ->
            if (programme.isLive(nowMs) && programme.title.isNotBlank() && id in byId && id !in liveProgramme) {
                liveProgramme[id] = programme
                if (programme.endUtcMillis < nextChange) nextChange = programme.endUtcMillis
            }
        }
    }
    val sections = LinkedHashMap<LiveNowSection, MutableList<String>>()
    val seenProgrammes = HashMap<LiveNowSection, HashSet<String>>()
    candidates.forEach { candidate ->
        val programme = liveProgramme[candidate.id] ?: return@forEach
        val section = classifyLiveNowProgramme(
            title = programme.title,
            description = programme.description,
            category = programme.category,
            channelName = candidate.name,
            channelGroup = candidate.group,
        ) ?: return@forEach
        if (section !in wanted) return@forEach
        val programmeKey = "${normalizeLiveNowText(programme.title)}|${programme.startUtcMillis}|${programme.endUtcMillis}"
        if (!seenProgrammes.getOrPut(section) { HashSet() }.add(programmeKey)) return@forEach
        sections.getOrPut(section) { ArrayList() }.add(candidate.id)
    }
    val nextChangeAt = if (nextChange == Long.MAX_VALUE) nowMs + LIVE_NOW_MAX_RESCAN_MS
        else nextChange.coerceIn(nowMs + LIVE_NOW_MIN_RESCAN_MS, nowMs + LIVE_NOW_MAX_RESCAN_MS)
    return LiveNowScanOutcome(
        sections = LiveNowSection.entries.mapNotNull { section -> sections[section]?.let { section to it.toList() } }.toMap(),
        nextChangeAtMs = nextChangeAt,
        scannedChannels = liveProgramme.size,
    )
}

/** Sidebar rows for the sections, fixed order; hidden and empty ones are left out. */
internal fun liveNowCategories(
    rows: Map<String, List<EnrichedChannel>>,
    hiddenSections: Set<LiveNowSection>,
    selectedId: String? = null,
): List<LiveCategory> = LiveNowSection.selectable
    .filterNot { it in hiddenSections }
    .mapNotNull { section ->
        val count = rows[section.id]?.size ?: 0
        if (count == 0 && section.id != selectedId) null
        else LiveCategory(id = section.id, label = section.label, count = count, iconToken = section.icon)
    }


/**
 * A smart section's channels as card events for the Sports-style rows: the programme
 * on air now and the next one, with the channel name as the subtitle.
 */
internal fun liveNowSectionEvents(
    channels: List<EnrichedChannel>,
    guide: (String) -> IptvNowNext?,
    now: Long,
    sectionId: String? = null,
): List<SportsGuideEvent> = channels.flatMap { channel ->
    val slice = guide(channel.id) ?: return@flatMap emptyList()
    listOfNotNull(slice.now?.takeIf { it.isLive(now) }, slice.next?.takeIf { it.startUtcMillis > now })
        .filter { it.title.isNotBlank() }
        .map { programme ->
            SportsGuideEvent(
                id = "${channel.id}@${programme.startUtcMillis}",
                title = programme.title,
                sport = GuideSport.OTHER,
                programme = programme,
                channels = listOf(channel.source),
                artwork = programme.artworkUrl?.takeIf { it.isNotBlank() },
                competition = channel.name,
                lookupSection = sectionId,
            )
        }
}

/** "Now" then "Next" rows: both at 40 cards (full), "Now" only at 20 (balanced), none (lite). */
internal fun liveNowSectionRows(
    events: List<SportsGuideEvent>, now: Long, nowTitle: String, nextTitle: String,
    tier: com.arflix.tv.util.PerformanceTier = com.arflix.tv.util.PerformanceMode.tier,
): List<SportsGuideRow> {
    if (tier.liveNowRows == 0) return emptyList()
    val (live, later) = events.partition { it.programme.isLive(now) }
    val nowRow = live.take(tier.liveNowCardsPerRow).takeIf { it.isNotEmpty() }?.let { SportsGuideRow("live-now", nowTitle, it) }
    if (tier.liveNowRows == 1) return listOfNotNull(nowRow)
    return listOfNotNull(
        nowRow,
        later.filter { it.programme.startUtcMillis > now }.sortedBy { it.programme.startUtcMillis }
            .take(tier.liveNowCardsPerRow).takeIf { it.isNotEmpty() }?.let { SportsGuideRow("live-next", nextTitle, it) },
    )
}

/** Inserts the live sections after Favorites/Recents and before All Channels. */
internal fun LiveCategoryTree.withLiveNowSections(categories: List<LiveCategory>): LiveCategoryTree {
    val base = top.filterNot { isLiveNowCategoryId(it.id) }
    if (categories.isEmpty()) return if (base.size == top.size) this else copy(top = base)
    val insertAt = base.indexOfFirst { it.id == "all" }.takeIf { it >= 0 } ?: base.size
    return copy(top = base.take(insertAt) + categories + base.drop(insertAt))
}

// ─────────────────────────────────────────────────────────────────────────
// Repository-backed scan
// ─────────────────────────────────────────────────────────────────────────

/** Section rows ("live:sport" -> channels airing sport now) for one profile/provider scope. */
@Immutable
data class LiveNowRows(
    val scopeKey: String,
    val rows: Map<String, List<EnrichedChannel>>,
    val scannedAtMs: Long,
) {
    companion object {
        val Empty = LiveNowRows("", emptyMap(), 0L)
    }
}

internal data class LiveNowLoad(
    val rows: Map<String, List<EnrichedChannel>>,
    val nextChangeAtMs: Long,
    val candidates: Int,
    val scannedChannels: Int,
)

/** Quality from the labels the channel store keeps (name, then group). */
internal fun liveNowQuality(name: String, group: String): Quality =
    qualityFromText(name).takeUnless { it == Quality.UNKNOWN } ?: qualityFromText(group)

/**
 * Scans the programmes on air at [nowMs]. Runs on a background dispatcher; it streams
 * channel labels and EPG rows from SQLite, so a 100k-channel playlist is never
 * materialised. [inMemory] covers channels that only live in memory (small playlists);
 * [guide] is the in-memory now/next used for channels the EPG index does not know.
 */
internal suspend fun loadLiveNowRows(
    repository: IptvRepository,
    providerId: String,
    inMemory: List<EnrichedChannel>,
    inMemoryMatches: (EnrichedChannel) -> Boolean,
    guide: Map<String, IptvNowNext>,
    excludedGroups: Set<String>,
    hiddenGroups: Set<String>,
    restrictedGroups: Set<String>,
    hiddenChannels: Set<String>,
    hiddenSections: Set<LiveNowSection>,
    nowMs: Long,
): LiveNowLoad {
    val context = currentCoroutineContext()
    if (hiddenSections.size == LiveNowSection.entries.size) {
        return LiveNowLoad(emptyMap(), nowMs + LIVE_NOW_MAX_RESCAN_MS, 0, 0)
    }
    // Only channels with a guide entry right now can fill a section.
    val indexedIds = runCatching { repository.cachedGuideChannelIds(nowMs, nowMs + 1) }.getOrDefault(emptySet())
    fun hasGuide(id: String): Boolean = id in indexedIds || guide[id]?.now?.isLive(nowMs) == true

    val all = ArrayList<LiveNowCandidate>()
    val storedIds = HashSet<String>()
    val targetProviderId = providerId.removePrefix("source:").takeUnless { it == "all" }
    runCatching {
        repository.visitStoredChannelLabels(targetProviderId) { id, name, group ->
            context.ensureActive()
            storedIds.add(id)
            if (id in hiddenChannels || !hasGuide(id)) return@visitStoredChannelLabels
            val trimmedGroup = group.trim()
            val key = PlaylistGroupKey.build(channelPlaylistId(id), trimmedGroup)
            if (key in excludedGroups || group in excludedGroups || isAdultGroup(group, name)) return@visitStoredChannelLabels
            all.add(LiveNowCandidate(id, name, group, liveNowQuality(name, group)))
        }
    }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
    val memoryById = HashMap<String, EnrichedChannel>()
    inMemory.forEach { channel ->
        if (channel.id in storedIds) return@forEach
        memoryById[channel.id] = channel
        if (channel.isAdult || channel.id in hiddenChannels || !inMemoryMatches(channel) ||
            isHiddenPlaylistGroup(channel, hiddenGroups) || isRestrictedPlaylistGroup(channel, restrictedGroups) ||
            !hasGuide(channel.id)) return@forEach
        all.add(LiveNowCandidate(channel.id, channel.name, channel.source.group, channel.quality))
    }
    val candidates = selectLiveNowCandidates(all)
    context.ensureActive()

    val outcome = scanLiveNowSections(
        candidates = candidates,
        nowMs = nowMs,
        hiddenSections = hiddenSections,
        visitLive = { ids, visitor ->
            val seen = HashSet<String>()
            val indexed = ids.filterTo(LinkedHashSet()) { it in indexedIds }
            if (indexed.isNotEmpty()) {
                repository.visitCachedGuideWindow(indexed, nowMs, nowMs + 1) { id, programme ->
                    seen.add(id)
                    visitor(id, programme)
                }
            }
            ids.forEach { id ->
                if (id !in seen) guide[id]?.now?.let { visitor(id, it) }
            }
        },
        checkActive = { context.ensureActive() },
    )

    val selectedIds = outcome.sections.values.flatten().toCollection(LinkedHashSet())
    val storedToLoad = selectedIds.filterNot { it in memoryById }
    val loaded = if (storedToLoad.isEmpty()) emptyMap() else {
        repository.pagedChannelsByIds(storedToLoad)
            .mapIndexed { index, channel -> channel.enrichForFastStartup(index + 1) }
            .associateBy { it.id }
    }
    val rows = outcome.sections.entries.associate { (section, ids) ->
        section.id to ids.mapNotNull { id -> memoryById[id] ?: loaded[id] }.filterNot { it.isAdult }
    }.filterValues { it.isNotEmpty() }
    return LiveNowLoad(rows, outcome.nextChangeAtMs, candidates.size, outcome.scannedChannels)
}
