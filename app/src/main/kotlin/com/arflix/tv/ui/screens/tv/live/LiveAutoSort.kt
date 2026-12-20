package com.arflix.tv.ui.screens.tv.live

import androidx.compose.runtime.Immutable
import com.arflix.tv.data.model.IptvNowNext
import com.arflix.tv.data.model.PlaylistGroupKey
import com.arflix.tv.data.repository.FreeEpgFallback
import com.arflix.tv.data.repository.IptvOrgCatalog
import com.arflix.tv.data.repository.IptvRepository
import com.arflix.tv.data.repository.isVodPlaylistEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * "Tri automatique" for Live TV: live channels of the device language, one entry per
 * channel (FHD > HD > SD variants merged, 4K+ kept apart), in fixed groups. The
 * provider's own groups are only hidden from the sidebar while it is on, never changed.
 */
enum class AutoSortGroup(val id: String, val icon: CategoryIcon) {
    General("auto:general", CategoryIcon.Grid),
    Cinema("auto:cinema", CategoryIcon.Movie),
    Series("auto:series", CategoryIcon.Grid),
    Discovery("auto:discovery", CategoryIcon.Docs),
    Anime("auto:anime", CategoryIcon.Kids),
    News("auto:news", CategoryIcon.News),
    Sports("auto:sports", CategoryIcon.Sport),
    Music("auto:music", CategoryIcon.Music),
    UltraHd("auto:uhd", CategoryIcon.Grid),
    Other("auto:other", CategoryIcon.Grid),
}

internal const val AUTO_SORT_CATEGORY_PREFIX = "auto:"

internal fun isAutoSortCategoryId(id: String): Boolean = id.startsWith(AUTO_SORT_CATEGORY_PREFIX)

// ── Signal 1: explicit rules on the clean channel name / tvg-id ─────────
// Names go through FreeEpgFallback.normalize: no country prefix or quality tag, "+" → "plus".

private val SPORTS_NAMES = words(
    "canal plus sport", "canal plus foot", "canal plus sport 360", "bein sports", "bein sport", "bein", "rmc sport",
    "eurosport", "l equipe", "lequipe", "equipe", "automoto", "golf plus", "infosport plus", "infosport", "dazn",
    "sport en france", "ligue 1", "multisports", "equidia", "trace sport stars", "olympia", "ol tv", "om tv",
    "f1", "formula 1", "formule 1", "moto", "motogp", "canal plus live", "canal live", "prime video", "euroleague",
    "hockey", "rugby", "foot", "football", "ligue 2", "champions league", "golf", "tennis", "nba", "ufc", "boxe",
    "boxing", "wrc", "nascar", "indycar", "cyclisme", "tour de france",
)
private val NEWS_NAMES = words(
    "bfmtv", "bfm tv", "bfm business", "bfm", "cnews", "lci", "franceinfo", "france info", "france 24", "euronews",
    "lcp", "public senat", "i24news", "i24 news", "tv5monde info", "rt france", "cnn", "bbc news", "sky news",
    "al jazeera", "bloomberg", "cnbc",
)
private val ANIME_NAMES = words(
    "gulli", "canal j", "tiji", "boomerang", "cartoon network", "cartoonito", "nickelodeon", "nickelodeon junior",
    "nick jr", "nick", "disney channel", "disney junior", "disney jr", "teletoon", "teletoon plus", "mangas", "j one",
    "game one", "piwi", "piwi plus", "tfou", "okoo", "boing", "baby tv", "canal plus kids", "toonami", "duck tv",
)
private val MUSIC_NAMES = words(
    "m6 music", "w9 hits", "trace", "trace urban", "nrj hits", "cstar hits", "cstar hits france", "mtv", "mtv hits",
    "mezzo", "melody", "mcm", "mcm top", "rfm tv", "clubbing tv", "djazz", "stingray", "bblack",
)
private val DISCOVERY_NAMES = words(
    "national geographic", "nat geo", "natgeo", "nat geo wild", "discovery", "discovery channel", "discovery science",
    "investigation discovery", "planete", "planete plus", "ushuaia", "histoire tv", "histoire", "toute l histoire",
    "science and vie", "science et vie", "science vie", "animaux", "chasse and peche", "chasse et peche", "chasse peche",
    "trek", "museum", "rmc decouverte", "seasons", "voyage", "crime district", "canal plus docs", "love nature", "history",
    "geo", "nature", "science", "sciences", "decouverte", "animal", "rmc story", "arte", "doc", "documentaire",
)
private val SERIES_NAMES = words(
    "canal plus series", "13eme rue", "13e rue", "13 rue", "13th street", "syfy", "serie club", "serieclub",
    "warner tv", "tf1 series films", "tf1 series", "paramount network", "comedy central",
)
// After Series, so "TF1 Séries Films" stays out of Cinéma.
private val CINEMA_NAMES = words(
    "canal plus cinema", "canal plus cinemas", "canal plus box office", "canal plus grand ecran", "cine plus", "cine",
    "ocs", "tcm", "tcm cinema", "paramount channel", "action", "polar plus", "polar", "cinestar", "sky cinema",
    "movie", "movies", "cinema", "film", "films", "box office", "thriller", "horreur", "horror", "sci fi", "western",
    "comedie", "drame",
)
// Free DTT plus the francophone pay/general bouquet; Canal+ only as the main channel (exact name).
private val GENERAL_NAMES = words(
    "tf1", "france 2", "france 3", "france 4", "france 5", "m6", "arte", "c8", "w9", "tmc", "tfx", "nrj 12", "cstar",
    "6ter", "rmc story", "cherie 25", "france o", "paris premiere", "teva", "rtl9", "rtl 9", "ab1", "ab 1", "ab3", "ab 3",
    "tv5 monde", "tv5monde", "tv5", "comedie plus", "comedie", "novelas tv", "novelas", "tv breizh", "t18", "novo19",
)
// Exact names only: Canal+ (its spin-offs go elsewhere) and Comédie+ (otherwise caught by Cinéma's "comedie").
private val GENERAL_EXACT = Regex("^(?:canal plus(?: france)?|comedie(?: plus)?)$")

private val NAME_RULES = listOf(
    AutoSortGroup.Sports to SPORTS_NAMES,
    AutoSortGroup.News to NEWS_NAMES,
    AutoSortGroup.Anime to ANIME_NAMES,
    AutoSortGroup.Music to MUSIC_NAMES,
    AutoSortGroup.Discovery to DISCOVERY_NAMES,
    AutoSortGroup.Series to SERIES_NAMES,
    AutoSortGroup.Cinema to CINEMA_NAMES,
    AutoSortGroup.General to GENERAL_NAMES,
)

private fun explicitRule(clean: String): AutoSortGroup? {
    if (clean.isEmpty()) return null
    if (GENERAL_EXACT.matches(clean)) return AutoSortGroup.General
    return NAME_RULES.firstOrNull { (_, regex) -> regex.containsMatchIn(clean) }?.first
}

/** Signal 1: the channel's own name, then its tvg-id ("TF1.fr"). */
internal fun classifyAutoSortExplicit(name: String, tvgId: String?): AutoSortGroup? =
    explicitRule(FreeEpgFallback.normalize(name))
        ?: tvgId?.lowercase(Locale.ROOT)?.replace(FreeEpgFallback.XML_ID_SUFFIX, "")?.let { explicitRule(FreeEpgFallback.normalize(it)) }

// ── Signal 2: provider group name and XMLTV <category> keywords ──────────

private val SPORT_WORDS = words(
    "sport", "sports", "sportif", "football", "foot", "tennis", "rugby", "basket", "golf", "cyclisme", "f1",
    "formule 1", "moto", "ufc", "boxe", "racing", "formula 1", "motogp", "hockey", "nba", "boxing", "wrc", "nascar",
    "indycar", "ligue 1", "ligue 2", "champions league", "euroleague", "tour de france", "dazn", "eurosport", "bein",
)
private val NEWS_WORDS = words(
    "news", "info", "infos", "information", "informations", "journal", "actualite", "actualites", "politique",
    "debat", "talk", "talk show", "magazine d information",
)
private val ANIME_WORDS = words(
    "kids", "kid", "enfant", "enfants", "jeunesse", "junior", "cartoon", "cartoons", "manga", "mangas", "anime",
    "animation", "dessin anime", "dessins animes", "children",
)
private val MUSIC_WORDS = words("music", "musique", "musiques", "musical", "clip", "clips", "concert", "concerts", "hits")
private val DISCOVERY_WORDS = words(
    "documentaire", "documentaires", "documentary", "docu", "doc", "docs", "decouverte", "histoire", "history",
    "science", "sciences", "nature", "animaux", "voyage", "travel", "geo", "animal", "planete", "discovery",
    "national geographic", "nat geo", "ushuaia", "museum",
)
private val SERIES_WORDS = words(
    "serie", "series", "feuilleton", "divertissement", "entertainment", "comedie", "comedy", "telerealite",
    "jeu", "jeux", "show", "shows", "variete", "varietes",
)
private val CINEMA_WORDS = words(
    "cinema", "cinemas", "cine", "film", "films", "movie", "movies", "telefilm", "box office", "action", "thriller",
    "horreur", "horror", "sci fi", "western", "drame",
)
private val GENERAL_WORDS = words("tnt", "generaliste", "generalistes", "general", "nationale", "nationales")

private val THEMED = listOf(
    AutoSortGroup.Sports to SPORT_WORDS,
    AutoSortGroup.News to NEWS_WORDS,
    AutoSortGroup.Anime to ANIME_WORDS,
    AutoSortGroup.Music to MUSIC_WORDS,
    AutoSortGroup.Discovery to DISCOVERY_WORDS,
    AutoSortGroup.Series to SERIES_WORDS,
    AutoSortGroup.Cinema to CINEMA_WORDS,
    AutoSortGroup.General to GENERAL_WORDS,
)

/** Signal 2 on one text (provider group or EPG category). */
internal fun classifyAutoSortText(text: String?): AutoSortGroup? {
    val clean = text?.let(::normalizeLiveNowText)?.takeIf { it.isNotEmpty() } ?: return null
    return THEMED.firstOrNull { (_, regex) -> regex.containsMatchIn(clean) }?.first
}

// ── Signal 3: iptv-org categories ────────────────────────────────────────

internal fun autoSortGroupForIptvOrg(category: String?): AutoSortGroup? = when (category?.lowercase(Locale.ROOT)) {
    "general" -> AutoSortGroup.General
    "movies" -> AutoSortGroup.Cinema
    "series", "entertainment", "comedy" -> AutoSortGroup.Series
    "documentary", "science", "outdoor", "travel", "culture", "animals" -> AutoSortGroup.Discovery
    "kids", "animation", "family" -> AutoSortGroup.Anime
    "news", "business", "legislative", "weather" -> AutoSortGroup.News
    "sports" -> AutoSortGroup.Sports
    "music" -> AutoSortGroup.Music
    else -> null
}

/**
 * Strict priority: 4K+ quality, then signal 1 (name / tvg-id rules), signal 2 (provider
 * group, then EPG category), signal 3 (iptv-org category); nothing left → Autres.
 */
internal fun classifyAutoSort(
    name: String,
    group: String,
    quality: Quality,
    tvgId: String? = null,
    epgCategory: String? = null,
    iptvOrgCategory: String? = null,
): AutoSortGroup = classifyAutoSortFirst(name, group, quality, tvgId)
    ?: classifyAutoSortLater(epgCategory, iptvOrgCategory)

/** 4K+ and signal 1, then the provider group; null = needs the EPG / iptv-org lookups. */
internal fun classifyAutoSortFirst(
    name: String,
    group: String,
    quality: Quality,
    tvgId: String?,
    groupText: (String) -> AutoSortGroup? = ::classifyAutoSortText,
): AutoSortGroup? =
    if (quality == Quality.K4) AutoSortGroup.UltraHd else classifyAutoSortExplicit(name, tvgId) ?: groupText(group)

internal fun classifyAutoSortLater(epgCategory: String?, iptvOrgCategory: String?): AutoSortGroup =
    classifyAutoSortText(epgCategory) ?: autoSortGroupForIptvOrg(iptvOrgCategory) ?: AutoSortGroup.Other

/** Playlist prefixes ("FR|", "[UK]", …) that mean the device [language]. */
internal fun autoSortLanguageCodes(language: String): Set<String> = when (val lang = language.lowercase(Locale.ROOT)) {
    "fr" -> setOf("FR")
    "en" -> setOf("EN", "UK", "US", "CA", "AU", "IE", "NZ")
    "de" -> setOf("DE", "AT", "CH")
    "es" -> setOf("ES", "MX")
    "pt" -> setOf("PT", "BR")
    "nl" -> setOf("NL", "BE")
    "sv" -> setOf("SE", "SV")
    "da" -> setOf("DK", "DA")
    "el" -> setOf("GR", "EL")
    "cs" -> setOf("CZ", "CS")
    "ja" -> setOf("JP", "JA")
    "ko" -> setOf("KR", "KO")
    "zh" -> setOf("CN", "ZH", "TW", "HK")
    "iw", "he" -> setOf("IL", "HE")
    else -> setOf(lang.uppercase(Locale.ROOT))
}

/** iptv-org countries for the device [language] (signal 3 cache key). */
internal fun autoSortIptvOrgCountries(language: String): Set<String> =
    IptvOrgCatalog.isoCountries(autoSortLanguageCodes(language))

// shortcut: language read from the playlist's country prefix only; channels without one are hidden. Upgrade if the store keeps tvg-language.
internal fun autoSortMatchesLanguage(
    name: String,
    group: String,
    codes: Set<String>,
    groupCountry: (String) -> String? = ::countryFromPrefix,
): Boolean = (groupCountry(group) ?: countryFromPrefix(name)) in codes

internal data class AutoSortCandidate(
    val id: String,
    val name: String,
    val group: String,
    val quality: Quality,
    val tvgId: String? = null,
)

private fun Quality.autoSortRank(): Int = when (this) {
    Quality.K4 -> 4
    Quality.FHD -> 3
    Quality.HD -> 2
    Quality.UNKNOWN -> 1
    Quality.SD -> 0
}

internal data class AutoSortGrouping(
    /** Group -> best variant id of each channel, playlist order, groups in [AutoSortGroup] order. */
    val groups: Map<AutoSortGroup, List<String>>,
    /** Every variant id -> its channel's ids best first (FHD, HD, SD): the playback fallback chain. */
    val variants: Map<String, List<String>>,
)

/** One entry per channel: variants share [liveNowChannelKey]; 4K+ never merges with FHD/HD/SD. */
internal fun groupAutoSortCandidates(
    candidates: List<AutoSortCandidate>,
    classify: (AutoSortCandidate) -> AutoSortGroup = { classifyAutoSort(it.name, it.group, it.quality, it.tvgId) },
): AutoSortGrouping {
    val byKey = LinkedHashMap<String, MutableList<AutoSortCandidate>>()
    candidates.forEach { candidate ->
        val base = liveNowChannelKey(candidate.name)
        byKey.getOrPut(if (candidate.quality == Quality.K4) "$base#uhd" else base) { ArrayList(2) }.add(candidate)
    }
    val groups = HashMap<AutoSortGroup, MutableList<String>>()
    val variants = HashMap<String, List<String>>()
    byKey.values.forEach { list ->
        val chain = list.sortedByDescending { it.quality.autoSortRank() }
        val best = chain.first()
        groups.getOrPut(classify(best)) { ArrayList() }.add(best.id)
        if (chain.size > 1) chain.map { it.id }.let { ids -> ids.forEach { variants[it] = ids } }
    }
    return AutoSortGrouping(
        groups = AutoSortGroup.entries.mapNotNull { g -> groups[g]?.let { g to it.toList() } }.toMap(),
        variants = variants,
    )
}

@Immutable
data class AutoSortRows(
    val scopeKey: String,
    /** Group id -> channel ids, playlist order. Only ids: the group on screen is loaded on demand. */
    val ids: Map<String, List<String>>,
    val variants: Map<String, List<String>>,
    /** Grouped channels already in memory (small playlists), never read again from the store. */
    val inMemory: Map<String, EnrichedChannel> = emptyMap(),
    /** Inputs of the pass (scope, filters, catalogue, channel count): the same inputs never scan again. */
    val inputKey: String = "",
) {
    /** The merged entry of [channelId] (its FHD variant when known), so favourites show each channel once. */
    fun representativeId(channelId: String): String = variants[channelId]?.firstOrNull() ?: channelId

    /** Next stream to try after [channelId] failed: FHD → HD → SD. */
    fun nextVariant(channelId: String?): String? {
        val chain = variants[channelId ?: return null] ?: return null
        return chain.getOrNull(chain.indexOf(channelId) + 1)
    }

    companion object {
        val Empty = AutoSortRows("", emptyMap(), emptyMap())
    }
}

/** Sidebar rows, fixed order; empty groups are left out. */
internal fun autoSortCategories(ids: Map<String, List<String>>): List<LiveCategory> =
    AutoSortGroup.entries.mapNotNull { group ->
        val count = ids[group.id]?.size ?: 0
        if (count == 0) null else LiveCategory(id = group.id, label = group.id, count = count, iconToken = group.icon)
    }

/** Channels of [ids] in that order (IO): in-memory ones as they are, the rest from the store in one query. */
/**
 * The auto sort frozen on disk (`filesDir/auto_sort_<scope>.json`, group -> ids and variants only, never channels or EPG):
 * read as is at launch; computed again only on "Actualiser EPG", without a file, or when the playlist/filters change ([AutoSortRows.inputKey]).
 */
internal object AutoSortFrozen {
    private fun file(dir: java.io.File, scopeKey: String) = java.io.File(dir, "auto_sort_${Integer.toHexString(scopeKey.hashCode())}.json")

    fun encode(rows: AutoSortRows): String = com.google.gson.JsonObject().apply {
        addProperty("scopeKey", rows.scopeKey)
        addProperty("inputKey", rows.inputKey)
        add("ids", encodeMap(rows.ids))
        add("variants", encodeMap(rows.variants))
    }.toString()

    fun decode(text: String, scopeKey: String): AutoSortRows? = runCatching {
        val o = com.google.gson.JsonParser.parseString(text).asJsonObject
        if (o.get("scopeKey")?.asString != scopeKey) return@runCatching null
        AutoSortRows(scopeKey, decodeMap(o.getAsJsonObject("ids")), decodeMap(o.getAsJsonObject("variants")),
            inputKey = o.get("inputKey")?.asString.orEmpty())
    }.getOrNull()

    fun read(dir: java.io.File, scopeKey: String): AutoSortRows? =
        runCatching { file(dir, scopeKey).takeIf { it.exists() }?.readText() }.getOrNull()?.let { decode(it, scopeKey) }

    fun write(dir: java.io.File, rows: AutoSortRows) {
        runCatching {
            val target = file(dir, rows.scopeKey)
            val tmp = java.io.File(dir, target.name + ".tmp")
            tmp.writeText(encode(rows))
            if (!tmp.renameTo(target)) { target.delete(); tmp.renameTo(target) }
        }
    }

    private fun encodeMap(map: Map<String, List<String>>) = com.google.gson.JsonObject().apply {
        map.forEach { (key, ids) -> add(key, com.google.gson.JsonArray().apply { ids.forEach(::add) }) }
    }

    private fun decodeMap(o: com.google.gson.JsonObject?): Map<String, List<String>> =
        o?.entrySet()?.associate { (key, value) -> key to value.asJsonArray.map { it.asString } }.orEmpty()
}

/**
 * Whether the auto sort runs a pass: always on "Actualiser EPG" ([manual]) or without a frozen sort for [scopeKey];
 * changed inputs (channel count, filters) only once the playlist load has finished ([playlistSettled]),
 * never on the provisional count of a load in progress.
 */
internal fun autoSortNeedsPass(frozen: AutoSortRows, scopeKey: String, inputKey: String, manual: Boolean, playlistSettled: Boolean): Boolean = when {
    manual -> true
    frozen.scopeKey != scopeKey || frozen.inputKey.isEmpty() -> true
    frozen.inputKey == inputKey -> false
    else -> playlistSettled
}

/** Rows read from disk, with the grouped channels already in memory (small playlists the store does not hold). */
internal fun AutoSortRows.withMemory(channels: List<EnrichedChannel>): AutoSortRows {
    if (inMemory.isNotEmpty() || channels.isEmpty()) return this
    val grouped = ids.values.flatMapTo(HashSet()) { it }
    return copy(inMemory = channels.filter { it.id in grouped }.associateBy { it.id }).takeIf { it.inMemory.isNotEmpty() } ?: this
}

internal fun loadAutoSortChannels(repository: IptvRepository, rows: AutoSortRows, ids: List<String>): List<EnrichedChannel> {
    val missing = ids.filterNot { it in rows.inMemory }
    val loaded = if (missing.isEmpty()) emptyMap() else {
        repository.pagedChannelsByIds(missing)
            .mapIndexed { index, channel -> channel.enrichForFastStartup(index + 1) }
            .associateBy { it.id }
    }
    return ids.mapNotNull { id -> rows.inMemory[id] ?: loaded[id] }
        .filterNot { it.isAdult || isVodPlaylistEntry(it.streamUrl, null) }
}

/** [channels] (favourites) with each one replaced by its best variant, once per channel (IO). */
internal fun autoSortRepresentatives(
    repository: IptvRepository,
    rows: AutoSortRows,
    channels: List<EnrichedChannel>,
): List<EnrichedChannel> {
    val byId = channels.associateBy { it.id }
    val missing = channels.map { rows.representativeId(it.id) }.filterNot { it in byId }.distinct()
    val loaded = if (missing.isEmpty()) emptyMap() else loadAutoSortChannels(repository, rows, missing).associateBy { it.id }
    return channels.map { channel -> rows.representativeId(channel.id).let { byId[it] ?: loaded[it] } ?: channel }
        .distinctBy { it.id }
}

/** Shows the auto groups in place of the provider's groups (which stay in the channel tree). */
internal fun LiveCategoryTree.withAutoSortSection(categories: List<LiveCategory>): LiveCategoryTree =
    // No label: the sidebar shows these under the "Tri automatique" title, not a section header.
    copy(global = LiveSection("auto", "", categories))

/**
 * Streams the channel store (big playlists are never materialised) plus the in-memory
 * channels it does not hold. Live channels only: the store never keeps VOD and
 * in-memory entries are checked with [isVodPlaylistEntry].
 */
internal suspend fun loadAutoSortRows(
    repository: IptvRepository,
    scopeKey: String,
    providerId: String,
    inMemory: List<EnrichedChannel>,
    inMemoryMatches: (EnrichedChannel) -> Boolean,
    excludedGroups: Set<String>,
    hiddenGroups: Set<String>,
    restrictedGroups: Set<String>,
    hiddenChannels: Set<String>,
    language: String,
    /** In-memory now/next, for channels the EPG index does not hold (signal 2). */
    guide: Map<String, IptvNowNext>,
    nowMs: Long,
    inputKey: String = "",
): AutoSortRows {
    val context = currentCoroutineContext()
    val codes = autoSortLanguageCodes(language)
    val all = ArrayList<AutoSortCandidate>()
    val storedIds = HashSet<String>()
    val targetProviderId = providerId.removePrefix("source:").takeUnless { it == "all" }
    // Per-scan memos: a few hundred provider groups for tens of thousands of channels (nulls are cached too).
    val groupCountries = HashMap<String, String?>()
    val groupCountry = { g: String -> if (groupCountries.containsKey(g)) groupCountries[g] else countryFromPrefix(g).also { groupCountries[g] = it } }
    val groupThemes = HashMap<String, AutoSortGroup?>()
    val groupTheme = { g: String -> if (groupThemes.containsKey(g)) groupThemes[g] else classifyAutoSortText(g).also { groupThemes[g] = it } }
    runCatching {
        withContext(Dispatchers.IO) {
            repository.visitStoredChannelLabelsWithEpgId(targetProviderId) { id, name, group, tvgId ->
                context.ensureActive()
                storedIds.add(id)
                if (id in hiddenChannels || !autoSortMatchesLanguage(name, group, codes, groupCountry)) return@visitStoredChannelLabelsWithEpgId
                val key = PlaylistGroupKey.build(channelPlaylistId(id), group.trim())
                if (key in excludedGroups || group in excludedGroups || isAdultGroup(group, name)) return@visitStoredChannelLabelsWithEpgId
                all.add(AutoSortCandidate(id, name, group, liveNowQuality(name, group), tvgId))
            }
        }
    }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
    val memoryById = HashMap<String, EnrichedChannel>()
    inMemory.forEach { channel ->
        if (channel.id in storedIds) return@forEach
        memoryById[channel.id] = channel
        if (channel.isAdult || channel.id in hiddenChannels || !inMemoryMatches(channel) ||
            isVodPlaylistEntry(channel.streamUrl, null) ||
            !autoSortMatchesLanguage(channel.name, channel.source.group, codes, groupCountry) ||
            isHiddenPlaylistGroup(channel, hiddenGroups) || isRestrictedPlaylistGroup(channel, restrictedGroups)) return@forEach
        all.add(AutoSortCandidate(channel.id, channel.name, channel.source.group, channel.quality, channel.source.epgId))
    }
    context.ensureActive()

    // Signals 2 (EPG category) and 3 (iptv-org) are only looked up for what signal 1 and the group left in Autres.
    // Classified once here; only the pending ones are classified again below.
    val firstPass = HashMap<String, AutoSortGroup>(all.size * 2)
    val pending = HashSet<String>()
    all.forEach { c ->
        val group = classifyAutoSortFirst(c.name, c.group, c.quality, c.tvgId, groupTheme)
        if (group == null) pending.add(c.id) else firstPass[c.id] = group
    }
    val epgCategories = HashMap<String, String>()
    if (pending.isNotEmpty()) {
        runCatching {
            withContext(Dispatchers.IO) {
                val indexed = repository.cachedGuideChannelIds(nowMs, nowMs + 1).filterTo(HashSet()) { it in pending }
                if (indexed.isNotEmpty()) {
                    repository.visitCachedGuideWindow(indexed, nowMs, nowMs + 1) { id, programme ->
                        programme.category?.takeIf { it.isNotBlank() }?.let { epgCategories.putIfAbsent(id, it) }
                    }
                }
            }
        }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
        pending.forEach { id ->
            if (id !in epgCategories) guide[id]?.now?.takeIf { it.isLive(nowMs) }?.category
                ?.takeIf { it.isNotBlank() }?.let { epgCategories[id] = it }
        }
    }
    context.ensureActive()
    // Disk cache only; the download runs apart (LiveTvScreen) and triggers a new pass.
    val iptvOrg = if (pending.isEmpty()) emptyMap() else {
        runCatching {
            withContext(Dispatchers.IO) { repository.cachedIptvOrgCategories(IptvOrgCatalog.isoCountries(codes)) }
        }.getOrElse { if (it is kotlinx.coroutines.CancellationException) throw it; emptyMap() }
    }
    val grouping = groupAutoSortCandidates(all) { c ->
        firstPass[c.id]?.let { return@groupAutoSortCandidates it }
        val orgCategory = if (c.id !in pending || iptvOrg.isEmpty()) null else {
            c.tvgId?.let { iptvOrg[IptvOrgCatalog.idKey(it)] } ?: iptvOrg[IptvOrgCatalog.nameKey(c.name)]
        }
        classifyAutoSortLater(epgCategories[c.id], orgCategory)
    }
    // Ids only: the channels of a group are read from the store when it is opened (loadAutoSortChannels).
    val grouped = grouping.groups.values.flatMapTo(HashSet()) { it }
    return AutoSortRows(
        scopeKey = scopeKey,
        ids = grouping.groups.entries.associate { (group, ids) -> group.id to ids },
        variants = grouping.variants,
        inMemory = memoryById.filterKeys { it in grouped },
        inputKey = inputKey,
    )
}
