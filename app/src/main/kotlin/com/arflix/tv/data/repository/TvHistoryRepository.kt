package com.arflix.tv.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import com.arflix.tv.data.model.IptvChannel
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

// Own file: the entry is rewritten every 30 s of playback, so it stays out of the shared prefs files.
private val Context.tvHistoryDataStore: DataStore<Preferences> by preferencesDataStore(name = "tv_history")

/** One channel/programme watched in the TV player, live or replay, with where playback stood. */
data class TvHistoryEntry(
    val channel: IptvChannel,
    val programTitle: String? = null,
    val programDescription: String? = null,
    val programStartMs: Long = 0L,
    val programEndMs: Long = 0L,
    val isReplay: Boolean = false,
    val watchedAt: Long = 0L,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
) {
    /** One entry per channel and programme: watching it again moves it to the top. */
    val key: String get() = "${channel.id}|$programStartMs"
}

internal fun mergeTvHistory(entries: List<TvHistoryEntry>, entry: TvHistoryEntry, max: Int): List<TvHistoryEntry> =
    (listOf(entry) + entries.filterNot { it.key == entry.key }).take(max)

/** Local, per-profile TV history (newest first), independent of the cloud. */
@Singleton
class TvHistoryRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val profileManager: ProfileManager,
) {
    private val gson = Gson()
    private val listType = object : TypeToken<List<TvHistoryEntry>>() {}.type

    private fun key() = profileManager.profileStringKey("tv_history_v1")

    @Suppress("SENSELESS_COMPARISON")
    private fun decode(json: String?): List<TvHistoryEntry> {
        if (json.isNullOrBlank()) return emptyList()
        // A damaged value costs the history, never the player. Gson can leave non-null fields null.
        return runCatching { gson.fromJson<List<TvHistoryEntry>>(json, listType) }.getOrNull().orEmpty()
            .filter { it != null && it.channel != null && it.channel.id != null && it.channel.streamUrl != null }
    }

    fun observe(): Flow<List<TvHistoryEntry>> = context.tvHistoryDataStore.data
        .map { it[key()] }
        .distinctUntilChanged()
        .map(::decode)
        .flowOn(Dispatchers.Default)

    suspend fun record(entry: TvHistoryEntry) {
        context.tvHistoryDataStore.edit {
            it[key()] = gson.toJson(mergeTvHistory(decode(it[key()]), entry, MAX_ENTRIES))
        }
    }

    suspend fun clear() {
        context.tvHistoryDataStore.edit { it.remove(key()) }
    }

    companion object {
        const val MAX_ENTRIES = 100
    }
}
