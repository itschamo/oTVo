package com.arflix.tv.data.repository

import android.content.Context
import androidx.datastore.preferences.core.edit
import com.arflix.tv.data.model.MediaItem
import com.arflix.tv.data.model.MediaType
import com.arflix.tv.util.traktDataStore
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/** One title the profile played; a series is one entry, whatever episode was watched. */
data class ViewingHistoryEntry(
    val id: Int,
    val mediaType: MediaType,
    val title: String,
    val poster: String? = null,
    val backdrop: String? = null,
    val year: String? = null,
    val watchedAt: Long = 0L,
)

/**
 * The Films/Series "Historique": a local, per-profile list of played titles, newest first.
 * Independent of Trakt/Simkl/cloud, so removing an entry here never touches watched marks.
 */
@Singleton
class ViewingHistoryRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val profileManager: ProfileManager,
) {
    private val gson = Gson()
    private val mutex = Mutex()
    private val listType = object : TypeToken<List<ViewingHistoryEntry>>() {}.type

    private fun key() = profileManager.profileStringKey("viewing_history_v1")

    private suspend fun load(): List<ViewingHistoryEntry> {
        val json = context.traktDataStore.data.first()[key()] ?: return emptyList()
        // A damaged value costs the history, never the screen.
        return runCatching { gson.fromJson<List<ViewingHistoryEntry>>(json, listType) }.getOrNull()
            .orEmpty().filter { it.id > 0 && it.mediaType != null }
    }

    private suspend fun save(entries: List<ViewingHistoryEntry>) {
        context.traktDataStore.edit { it[key()] = gson.toJson(entries) }
    }

    suspend fun entries(type: MediaType): List<ViewingHistoryEntry> = load().filter { it.mediaType == type }

    suspend fun items(type: MediaType): List<MediaItem> = entries(type).map {
        MediaItem(id = it.id, title = it.title, mediaType = it.mediaType, image = it.poster.orEmpty(),
            backdrop = it.backdrop, year = it.year.orEmpty())
    }

    suspend fun record(entry: ViewingHistoryEntry) = mutex.withLock {
        if (entry.id <= 0) return@withLock
        val rest = load().filterNot { it.id == entry.id && it.mediaType == entry.mediaType }
        save((listOf(entry) + rest).take(MAX_ENTRIES))
    }

    suspend fun remove(type: MediaType, ids: Set<Int>) = mutex.withLock {
        if (ids.isEmpty()) return@withLock
        save(load().filterNot { it.mediaType == type && it.id in ids })
    }

    companion object {
        const val MAX_ENTRIES = 300
    }
}
