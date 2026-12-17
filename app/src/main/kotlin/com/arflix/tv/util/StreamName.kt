package com.arflix.tv.util

/** Provider stream names as shown to people: "|FR| CANAL+ [P.TV]" → "CANAL+". Search keys use [FuzzySearch.key] instead. */
object StreamName {
    // Leading country/language tag: |FR|, [FR], (FR), FR:, FR|.
    private val COUNTRY_HEAD = Regex("""^\s*(?:\|[A-Za-z]{2,3}\||\[[A-Za-z]{2,3}]|\([A-Za-z]{2,3}\)|[A-Za-z]{2,3}\s*[:|])\s*""")
    // Short bracketed provider tags ([P.TV], (FHD), [VIP]); a year such as (2021) stays.
    private val TAGS = Regex("""\s*[\[(](?!\d{4}[\])])[^\])]{1,10}[\])]""")
    private val SPACES = Regex("""\s{2,}""")

    fun display(raw: String): String {
        val cleaned = SPACES.replace(TAGS.replace(COUNTRY_HEAD.replace(raw, ""), ""), " ").trim().trim('-', '|', ':', '•').trim()
        return cleaned.ifEmpty { raw.trim() }
    }
}
