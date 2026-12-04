package com.arflix.tv.data.model

/**
 * The user's own channel layout, local to the device and profile: [placement] moves a
 * channel (by id) into another playlist group (`grp:*`) or auto-sort group (`auto:*`);
 * [order] is the manual order of an auto-sort group. Playlist group orders stay in the
 * cloud-synced channel order. Nothing here changes the provider's data: turning the auto
 * sort off shows the provider groups again with only their own `grp:*` placements.
 */
data class ChannelLayout(
    val placement: Map<String, String> = emptyMap(),
    val order: Map<String, List<String>> = emptyMap(),
) {
    fun isEmpty(): Boolean = placement.isEmpty() && order.isEmpty()

    /** [ids] placed into [target], or back in their own category when [target] is null. */
    fun withPlacement(ids: Collection<String>, target: String?): ChannelLayout =
        copy(placement = placement.toMutableMap().apply {
            ids.forEach { id -> if (target == null) remove(id) else put(id, target) }
        })

    fun withOrder(categoryId: String, ids: List<String>): ChannelLayout =
        copy(order = order.toMutableMap().apply { if (ids.isEmpty()) remove(categoryId) else put(categoryId, ids) })

    companion object {
        val Empty = ChannelLayout()
    }
}
