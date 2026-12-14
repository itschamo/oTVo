package com.arflix.tv.ui.screens.search

import android.content.Context

/**
 * The user's arrangement of the Films / Series categories panel: a custom order and hidden entries.
 * Keys: a row's [com.arflix.tv.data.model.Category.id], or "iptvcat:<provider category id>".
 */
internal data class BrowseCategoryLayout(
    val order: List<String> = emptyList(),
    val hidden: Set<String> = emptySet(),
) {
    /** [items] without the hidden ones, in the saved order; entries never moved keep their place after the moved ones. */
    fun <T> arrange(items: List<T>, key: (T) -> String): List<T> {
        if (order.isEmpty() && hidden.isEmpty()) return items
        val rank = order.withIndex().associate { it.value to it.index }
        // sortedBy is stable: unknown keys keep the catalogue order.
        return items.filterNot { key(it) in hidden }.sortedBy { rank[key(it)] ?: Int.MAX_VALUE }
    }

    /** Swaps [key] with its neighbour in [visible] (one group of the panel, as shown); unchanged at an edge. */
    fun moved(visible: List<String>, key: String, delta: Int): BrowseCategoryLayout {
        val from = visible.indexOf(key)
        val to = from + delta
        if (from < 0 || to !in visible.indices) return this
        val swapped = visible.toMutableList().apply { this[from] = this[to]; this[to] = key }
        // The other group and the hidden entries keep their saved positions, after this group.
        return copy(order = swapped + order.filterNot { it in swapped })
    }

    fun hiding(key: String) = copy(hidden = hidden + key)

    fun showingAll() = copy(hidden = emptySet())
}

/** One layout per profile and per type (Films, Series), kept on the device. */
internal object BrowseCategoryLayoutStore {
    private const val PREFS = "otvo_browse_category_layout"
    // Category ids never contain this control character.
    private const val SEP = '\u001F'

    private fun prefix(profileId: String?, type: DiscoverType) = "${profileId ?: "default"}_${type.name}"

    fun load(context: Context, profileId: String?, type: DiscoverType): BrowseCategoryLayout {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val p = prefix(profileId, type)
        fun list(name: String) = prefs.getString("${p}_$name", null)?.split(SEP)?.filter { it.isNotEmpty() }.orEmpty()
        return BrowseCategoryLayout(list("order"), list("hidden").toSet())
    }

    fun save(context: Context, profileId: String?, type: DiscoverType, layout: BrowseCategoryLayout) {
        val p = prefix(profileId, type)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("${p}_order", layout.order.joinToString(SEP.toString()))
            .putString("${p}_hidden", layout.hidden.joinToString(SEP.toString()))
            .apply()
    }
}
