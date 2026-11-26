package com.arflix.tv.data.repository

/** Explicit menu actions are idempotent, even if a stale popup is activated twice. */
internal fun favoriteChannelsWithMembership(existing: List<String>, channelId: String, favorite: Boolean): List<String> {
    if (channelId.isBlank() || (channelId in existing) == favorite) return existing
    return if (favorite) listOf(channelId) + existing else existing.filterNot { it == channelId }
}

/**
 * Bulk form of [favoriteChannelsWithMembership]. Added channels go to the top of the
 * favourites in the order given (the on-screen order of a multi-selection).
 */
internal fun favoriteChannelsWithMemberships(
    existing: List<String>,
    channelIds: List<String>,
    favorite: Boolean,
): List<String> = channelIds.asReversed().fold(existing) { acc, id ->
    favoriteChannelsWithMembership(acc, id, favorite)
}

/** Hidden channel ids after hiding (appended) or showing (removed) [channelIds]. */
internal fun hiddenChannelsWithMembership(
    existing: List<String>,
    channelIds: Collection<String>,
    hidden: Boolean,
): List<String> {
    val ids = channelIds.filter { it.isNotBlank() }.toSet()
    if (ids.isEmpty()) return existing
    return if (hidden) {
        existing + ids.filterNot { it in existing }
    } else {
        existing.filterNot { it in ids }
    }
}

/**
 * [existing] with [id] moved to [toIndex] (clamped). Unchanged when [id] is absent or
 * already there, so a no-op move never writes or marks the cloud dirty.
 */
internal fun idListWithItemMovedTo(existing: List<String>, id: String, toIndex: Int): List<String> {
    val from = existing.indexOf(id)
    if (from < 0) return existing
    val to = toIndex.coerceIn(0, existing.lastIndex)
    if (to == from) return existing
    return existing.toMutableList().apply {
        removeAt(from)
        add(to, id)
    }
}

/** Trims, drops blanks and duplicates; tolerates Gson nulls from older payloads. */
internal fun normalizeIptvIdList(raw: List<String>?): List<String> {
    if (raw.isNullOrEmpty()) return emptyList()
    return raw.mapNotNull { value ->
        @Suppress("UNNECESSARY_SAFE_CALL")
        val trimmed = value?.trim()
        trimmed?.takeIf(String::isNotBlank)
    }.distinct()
}
