package com.arflix.tv.util

import com.arflix.tv.data.repository.FreeEpgFallback

/**
 * Typo-tolerant local search (channels, provider VOD, Sports events).
 * Keys are normalized once ([key]); [score] then only compares plain strings, so a whole
 * catalogue can be ranked on every keystroke off the main thread.
 */
object FuzzySearch {

    /** Lowercase, no accents, no country prefix (|FR|) nor quality tag (FHD, HD, 4K), "+" → "plus". */
    fun key(text: String): String = FreeEpgFallback.normalize(text)

    /**
     * How well [target] matches [query] (both from [key]); 0 = no match. Tiers, best first:
     * exact, prefix, word start, substring, then every query word found in the title exactly,
     * by prefix, or within 1-2 edits keeping the first letter (none under 5 letters), or a French spelling fold.
     */
    fun score(query: String, target: String): Int {
        if (query.isEmpty() || target.isEmpty()) return 0
        if (target == query) return 1000
        val lengthPenalty = (target.length - query.length).coerceIn(0, 99)
        if (target.startsWith(query)) return 900 - lengthPenalty
        val at = target.indexOf(query)
        if (at > 0) return (if (target[at - 1] == ' ') 800 else 700) - lengthPenalty
        val words = target.split(' ')
        var total = 0
        val queryWords = query.split(' ').filter { it.isNotEmpty() }
        for (word in queryWords) {
            val folded = fold(word)
            val best = words.maxOf { wordScore(word, folded, it) }
            if (best == 0) return 0
            total += best
        }
        // 100..600: always below any direct substring match.
        return 100 + total * 5 / queryWords.size - lengthPenalty / 10
    }

    /**
     * Indices of [keys] matching [query] (raw text), best first; ties keep catalogue order.
     * [checkCancelled] runs every 1024 keys: pass the coroutine's `ensureActive` so a new keystroke
     * stops a 100k-title ranking at once instead of letting it finish.
     */
    fun rank(query: String, keys: List<String>, limit: Int = Int.MAX_VALUE, checkCancelled: () -> Unit = {}): List<Int> {
        val q = key(query)
        if (q.isEmpty()) return emptyList()
        val hits = ArrayList<Long>()
        keys.forEachIndexed { index, k ->
            if (index and 1023 == 0) checkCancelled()
            val s = score(q, k)
            // Score high bits, index low bits: one primitive sort, stable on the catalogue order.
            if (s > 0) hits += ((1000L - s) shl 32) or index.toLong()
        }
        hits.sort()
        return hits.asSequence().take(limit).map { (it and 0xFFFFFFFFL).toInt() }.toList()
    }

    /** 0..100 for one query word against one title word. */
    private fun wordScore(q: String, fq: String, w: String): Int {
        if (w == q) return 100
        if (w.startsWith(q)) return 95
        // Short words and numbers ("tf1", "m6", "2") must be typed right: tf1 is never tf2.
        if (q.length < 3 || q.any { it.isDigit() }) return 0
        // Short words must be typed right ("dune" is never "une"), and a typo keeps the first letter.
        val allowed = when {
            q.length >= 8 -> 2
            q.length >= 5 -> 1
            else -> 0
        }
        // A full word, or the start of one still being typed ("brekain" → "breaking").
        val d = if (allowed == 0 || w.isEmpty() || w[0] != q[0]) allowed + 1 else minOf(
            distance(q, w, allowed),
            if (w.length > q.length) distance(q, w.substring(0, q.length), allowed) else allowed + 1,
        )
        if (d <= allowed) return 90 - 15 * d
        if (q.length >= 4 && w.contains(q)) return 70
        // Sound fold only for words that start alike (c/k/q/s, f/p…): it is the costly step.
        // Same sound only, no extra typo on top: "dun" / "duk" / "dan" are different words.
        if (fq.length < 4 || soundClass(q[0]) != soundClass(w[0])) return 0
        val fw = fold(w)
        return if (fw == fq || fw.startsWith(fq)) 55 else 0
    }

    /**
     * Optimal string alignment distance (Levenshtein + adjacent swap), stopped as soon as it
     * exceeds [max] (returns max + 1): most catalogue words are rejected after one or two rows.
     */
    internal fun distance(a: String, b: String, max: Int): Int {
        if (kotlin.math.abs(a.length - b.length) > max) return max + 1
        var prev2 = IntArray(b.length + 1)
        var prev = IntArray(b.length + 1) { it }
        var cur = IntArray(b.length + 1)
        for (i in 1..a.length) {
            cur[0] = i
            var rowMin = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                var v = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + cost)
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) v = minOf(v, prev2[j - 2] + 1)
                cur[j] = v
                if (v < rowMin) rowMin = v
            }
            if (rowMin > max) return max + 1
            val t = prev2; prev2 = prev; prev = cur; cur = t
        }
        return prev[b.length]
    }

    /** Rough French sound fold: "filosofe" and "philosophe", "kanal" and "canal" meet here. */
    internal fun fold(word: String): String {
        var s = word
        for ((from, to) in FOLDS) s = s.replace(from, to)
        val out = StringBuilder(s.length)
        for (c in s) if (c != 'h' && (out.isEmpty() || out.last() != c)) out.append(c)
        // Silent endings: "grands" / "grand", "chats" / "chat".
        while (out.length > 3 && out.last() in "estxd") out.setLength(out.length - 1)
        return out.toString()
    }

    private fun soundClass(c: Char): Char = when (c) {
        'c', 'k', 'q', 's', 'z' -> 'k'
        'f', 'p' -> 'f'
        'y', 'i' -> 'i'
        'w', 'v' -> 'v'
        else -> c
    }

    private val FOLDS = listOf(
        "ph" to "f", "qu" to "k", "ck" to "k", "ch" to "s", "sh" to "s", "ce" to "se", "ci" to "si",
        "c" to "k", "eau" to "o", "au" to "o", "ai" to "e", "ei" to "e", "y" to "i", "w" to "v", "z" to "s",
    )
}
