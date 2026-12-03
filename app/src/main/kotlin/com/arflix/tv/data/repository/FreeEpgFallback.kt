package com.arflix.tv.data.repository

import com.arflix.tv.data.model.IptvProgram
import com.arflix.tv.util.PerformanceTier
import org.xmlpull.v1.XmlPullParser
import java.io.BufferedInputStream
import java.io.InputStream
import java.text.Normalizer
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import java.util.zip.GZIPInputStream

/**
 * Fallback guide from https://free-epg.de for channels the provider's EPG leaves empty.
 *
 * Pure helpers only (names, countries, XMLTV streaming); IptvRepository owns the network
 * call and the cache. Matching is deliberately strict: after cleaning, names must be equal
 * (or equal once spaces and generic words are dropped), so "Canal+" never takes
 * "Canal+ Sport" and "TF1" never takes "TF1 Séries Films".
 */
internal object FreeEpgFallback {

    const val BASE_URL = "https://free-epg.de/api/epg/"
    /** A country feed is not downloaded again within this time. */
    const val FEED_TTL_MS = 6 * 60 * 60_000L

    /** What a hardware tier may spend on the fallback. */
    data class Budget(val maxChannels: Int, val maxCountries: Int, val maxProgrammesPerChannel: Int, val horizonMs: Long)

    fun budget(tier: PerformanceTier): Budget = when (tier) {
        PerformanceTier.LITE -> Budget(200, 1, 24, 24 * 60 * 60_000L)
        PerformanceTier.BALANCED -> Budget(800, 2, 48, 24 * 60 * 60_000L)
        PerformanceTier.FULL -> Budget(3_000, 3, 96, 48 * 60 * 60_000L)
    }

    private val COUNTRIES = setOf(
        "fr", "be", "ch", "de", "at", "it", "es", "pt", "nl", "uk", "gb", "us", "ca", "br", "ar", "mx", "pl", "ro",
        "tr", "gr", "se", "no", "dk", "fi", "ie", "hu", "cz", "sk", "hr", "rs", "bg", "al", "ma", "tn", "dz", "in", "pk", "au", "ru",
    )
    private val PREFIX = Regex("^\\s*[\\[(|]?\\s*([a-z]{2,3})\\s*[\\])|:\\-]+\\s*")
    private val BRACKETED = Regex("[\\[(][^\\])]*[\\])]")
    private val DIACRITICS = Regex("\\p{Mn}+")
    private val NON_WORD = Regex("[^a-z0-9]+")
    private val QUALITY = Regex(
        "\\b(?:sd|hd|fhd|uhd|qhd|4k|8k|hevc|h 26[45]|h26[45]|x26[45]|vip|hdr|hdr10|1080[pi]?|720p?|2160p?|" +
            "50 ?fps|60 ?fps|backup|bkp|raw|multi|low|hq|lq)\\b"
    )
    private val GENERIC = Regex("\\b(?:tv|channel|chaine|television|tele)\\b")
    private val SPACES = Regex("\\s+")
    /** Country / feed suffix of an XMLTV or tvg-id ("TF1.fr", "TF1@SD"); also used by the Live TV auto sort. */
    val XML_ID_SUFFIX = Regex("\\.[a-z]{2,3}$|@.*$")

    private fun countryToken(name: String): String? =
        PREFIX.find(name.lowercase(Locale.ROOT))?.groupValues?.get(1)?.takeIf { it in COUNTRIES }

    /** free-epg.de country code for a channel ("FR| TF1", group "FR - Général"), or null. */
    fun countryOf(name: String, group: String): String? =
        (countryToken(name) ?: countryToken(group))?.let { if (it == "uk") "gb" else it }

    /** Clean name: no country prefix, no quality tag, no accents, "+" kept as "plus". */
    fun normalize(raw: String): String {
        var text = raw.lowercase(Locale.ROOT)
        if (countryToken(text) != null) text = text.replaceFirst(PREFIX, "")
        text = BRACKETED.replace(text, " ").replace("+", " plus ").replace("&", " and ")
        text = DIACRITICS.replace(Normalizer.normalize(text, Normalizer.Form.NFD), "")
        text = NON_WORD.replace(text, " ")
        return SPACES.replace(QUALITY.replace(text, " "), " ").trim()
    }

    /** Looser key: spaces and generic words ("TV", "Channel") dropped. "TF 1 HD" and "TF1" meet here. */
    fun compact(normalized: String): String = GENERIC.replace(normalized, " ").replace(" ", "")

    /**
     * Wanted channels indexed by clean name, then by compact name. A compact key shared by two
     * different clean names is ambiguous and dropped: no guess is better than a wrong guide.
     */
    class Matcher(wanted: Map<String, List<String>>) {
        private val exact = wanted
        private val loose: Map<String, List<String>> = buildMap {
            val owners = HashMap<String, MutableSet<String>>()
            wanted.keys.forEach { key -> compact(key).takeIf { it.length >= 2 }?.let { owners.getOrPut(it) { HashSet() }.add(key) } }
            owners.forEach { (loose, keys) -> if (keys.size == 1) put(loose, wanted.getValue(keys.single())) }
        }

        fun match(names: Collection<String>): List<String>? {
            val cleaned = names.map(::normalize).filter { it.isNotEmpty() }
            cleaned.firstNotNullOfOrNull { exact[it] }?.let { return it }
            return cleaned.firstNotNullOfOrNull { loose[compact(it)] }
        }
    }

    /** Opens .xml or .xml.gz alike (gzip magic bytes), buffered. */
    fun open(input: InputStream): InputStream {
        val buffered = BufferedInputStream(input, 64 * 1024)
        buffered.mark(2)
        val gz = buffered.read() == 0x1f && buffered.read() == 0x8b
        buffered.reset()
        return if (gz) BufferedInputStream(GZIPInputStream(buffered, 64 * 1024), 64 * 1024) else buffered
    }

    /**
     * Streams an XMLTV feed and keeps only the programmes of matched channels inside
     * [windowStart, windowEnd). Nothing else is materialised. Returns channel id -> programmes.
     */
    fun parse(
        input: InputStream,
        matcher: Matcher,
        windowStart: Long,
        windowEnd: Long,
        maxProgrammesPerChannel: Int,
        checkActive: () -> Unit,
        unknownTitle: String,
    ): Map<String, List<IptvProgram>> {
        val parser = android.util.Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(input, null)
        val targets = HashMap<String, List<String>>()   // xml channel id -> our channel ids
        val byXmlId = HashMap<String, MutableList<IptvProgram>>()
        var channelId: String? = null
        val displayNames = ArrayList<String>(4)
        var programmeChannel: String? = null
        var start = 0L
        var stop = 0L
        var title: String? = null
        var desc: String? = null
        var category: String? = null
        var events = 0
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if ((events++ and 0x3FF) == 0) checkActive()
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "channel" -> { channelId = parser.getAttributeValue(null, "id"); displayNames.clear() }
                    "display-name" -> if (channelId != null) displayNames.add(parser.nextText())
                    "programme" -> {
                        val id = parser.getAttributeValue(null, "channel")
                        programmeChannel = null
                        if (id != null && id in targets && (byXmlId[id]?.size ?: 0) < maxProgrammesPerChannel) {
                            start = parseTime(parser.getAttributeValue(null, "start"))
                            stop = parseTime(parser.getAttributeValue(null, "stop"))
                            if (stop > start && stop > windowStart && start < windowEnd) {
                                programmeChannel = id
                                title = null; desc = null; category = null
                            }
                        }
                    }
                    "title" -> if (programmeChannel != null && title == null) title = parser.nextText().trim().ifEmpty { null }
                    "desc" -> if (programmeChannel != null && desc == null) desc = parser.nextText().trim().take(600).ifEmpty { null }
                    "category" -> if (programmeChannel != null && category == null) category = parser.nextText().trim().take(120).ifEmpty { null }
                }
                XmlPullParser.END_TAG -> when (parser.name) {
                    "channel" -> {
                        val id = channelId
                        if (id != null) {
                            val names = displayNames + XML_ID_SUFFIX.replace(id.lowercase(Locale.ROOT), "")
                            matcher.match(names)?.let { targets[id] = it }
                        }
                        channelId = null
                    }
                    "programme" -> {
                        val id = programmeChannel
                        if (id != null) byXmlId.getOrPut(id) { ArrayList() }.add(
                            IptvProgram(title = title ?: unknownTitle, description = desc, startUtcMillis = start,
                                endUtcMillis = stop, category = category)
                        )
                        programmeChannel = null
                    }
                }
            }
            event = parser.next()
        }
        val result = HashMap<String, List<IptvProgram>>()
        byXmlId.forEach { (xmlId, programmes) ->
            val sorted = programmes.sortedBy { it.startUtcMillis }
            targets[xmlId].orEmpty().forEach { result.putIfAbsent(it, sorted) }
        }
        return result
    }

    /** XMLTV time "20261203063000 +0100" -> epoch ms; 0 when unreadable. */
    fun parseTime(value: String?): Long {
        val text = value?.trim() ?: return 0L
        if (text.length < 14 || !text.substring(0, 14).all(Char::isDigit)) return 0L
        val calendar = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(text.substring(0, 4).toInt(), text.substring(4, 6).toInt() - 1, text.substring(6, 8).toInt(),
                text.substring(8, 10).toInt(), text.substring(10, 12).toInt(), text.substring(12, 14).toInt())
        }
        val zone = text.substring(14).trim()
        val offsetMs = if (zone.length == 5 && (zone[0] == '+' || zone[0] == '-') && zone.substring(1).all(Char::isDigit)) {
            val minutes = zone.substring(1, 3).toInt() * 60 + zone.substring(3, 5).toInt()
            (if (zone[0] == '-') -1 else 1) * minutes * 60_000L
        } else 0L
        return calendar.timeInMillis - offsetMs
    }
}
