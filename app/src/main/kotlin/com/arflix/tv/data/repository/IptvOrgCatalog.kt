package com.arflix.tv.data.repository

import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import java.io.InputStream
import java.io.InputStreamReader

/**
 * iptv-org channel categories (third signal of the Live TV auto sort). The JSON
 * is streamed and only the device-language countries are kept, so the on-disk
 * cache stays a few hundred KB.
 */
internal object IptvOrgCatalog {

    const val URL = "https://iptv-org.github.io/api/channels.json"
    /** The cache is not downloaded again within this time. */
    const val TTL_MS = 7L * 24 * 60 * 60_000L

    /** Key of a tvg-id ("TF1.fr" → "id:tf1.fr"). */
    fun idKey(tvgId: String): String = "id:" + tvgId.trim().lowercase()

    /** Key of a channel name, same cleaning as the free-epg.de fallback. */
    fun nameKey(name: String): String = FreeEpgFallback.normalize(name)

    /** iptv-org uses ISO countries: GB, never UK or a language code. */
    fun isoCountries(codes: Set<String>): Set<String> = codes.mapTo(HashSet()) { if (it == "UK") "GB" else it }

    /**
     * Streams channels.json: [idKey] and [nameKey] (name + alt names) → first category,
     * for open channels of [countries] only.
     */
    fun parse(input: InputStream, countries: Set<String>, checkActive: () -> Unit = {}): Map<String, String> {
        val out = HashMap<String, String>()
        JsonReader(InputStreamReader(input, Charsets.UTF_8)).use { reader ->
            reader.beginArray()
            while (reader.hasNext()) {
                checkActive()
                var id: String? = null
                var name: String? = null
                var country: String? = null
                var category: String? = null
                var closed = false
                val names = ArrayList<String>(2)
                reader.beginObject()
                while (reader.hasNext()) {
                    when (reader.nextName()) {
                        "id" -> id = reader.stringOrNull()
                        "name" -> name = reader.stringOrNull()
                        "country" -> country = reader.stringOrNull()
                        "alt_names" -> reader.strings(names)
                        "categories" -> category = ArrayList<String>(1).also { reader.strings(it) }.firstOrNull()
                        "closed" -> closed = reader.stringOrNull() != null
                        else -> reader.skipValue()
                    }
                }
                reader.endObject()
                if (closed || category == null || country?.uppercase() !in countries) continue
                id?.let { out.putIfAbsent(idKey(it), category) }
                (listOfNotNull(name) + names).forEach { n ->
                    nameKey(n).takeIf { it.length >= 2 }?.let { out.putIfAbsent(it, category) }
                }
            }
            reader.endArray()
        }
        return out
    }

    private fun JsonReader.stringOrNull(): String? = when (peek()) {
        JsonToken.NULL -> { nextNull(); null }
        JsonToken.STRING, JsonToken.NUMBER -> nextString()
        JsonToken.BOOLEAN -> if (nextBoolean()) "true" else null
        else -> { skipValue(); "" }
    }

    private fun JsonReader.strings(into: MutableList<String>) {
        if (peek() != JsonToken.BEGIN_ARRAY) { skipValue(); return }
        beginArray()
        while (hasNext()) stringOrNull()?.let(into::add)
        endArray()
    }
}
