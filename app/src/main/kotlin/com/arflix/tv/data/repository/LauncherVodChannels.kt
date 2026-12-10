package com.arflix.tv.data.repository

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.provider.BaseColumns
import androidx.tvprovider.media.tv.Channel
import androidx.tvprovider.media.tv.ChannelLogoUtils
import androidx.tvprovider.media.tv.PreviewProgram
import androidx.tvprovider.media.tv.TvContractCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.arflix.tv.MainActivity
import com.arflix.tv.R
import com.arflix.tv.data.model.MediaItem
import com.arflix.tv.data.model.MediaType
import com.arflix.tv.util.AppLogger
import com.arflix.tv.util.PerformanceMode
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/**
 * "Nouveautés Films" / "Nouveautés Séries" rows on the Android TV launcher, fed only from the
 * IPTV VOD rows the app already loaded. No service: published on each VOD refresh, plus a
 * 12 h network-bound worker. Images are URLs the launcher fetches itself (nothing downloaded here).
 */
object LauncherVodChannels {
    private const val TAG = "LauncherVod"
    private const val PREFS = "launcher_vod_channels"
    private const val KEY_ENABLED = "enabled"
    private const val WORK_NAME = "launcher_vod_channels"
    private const val WORK_NAME_NOW = "launcher_vod_channels_now"
    private const val MAX_ITEMS = 15
    private const val MOVIES_CHANNEL_ID = "otvo_vod_new_movies"
    private const val SERIES_CHANNEL_ID = "otvo_vod_new_series"

    private val _enabled = MutableStateFlow(true)
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()
    @Volatile private var loaded = false

    fun isEnabled(context: Context): Boolean {
        if (!loaded) {
            _enabled.value = context.applicationContext
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ENABLED, true)
            loaded = true
        }
        return _enabled.value
    }

    fun supported(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        val pm = context.packageManager
        if (!pm.hasSystemFeature(android.content.pm.PackageManager.FEATURE_LEANBACK)) return false
        return runCatching { pm.resolveContentProvider("android.media.tv", 0) != null }.getOrDefault(false)
    }

    /** Settings switch; [context] should be the Activity so the browsable request can show its dialog. */
    suspend fun setEnabled(context: Context, value: Boolean) {
        val app = context.applicationContext
        isEnabled(app)
        _enabled.value = value
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_ENABLED, value).apply()
        if (!supported(app)) return
        val work = WorkManager.getInstance(app)
        if (!value) {
            work.cancelUniqueWork(WORK_NAME)
            withContext(Dispatchers.IO) { deleteChannels(app) }
            return
        }
        schedule(app)
        work.enqueueUniqueWork(WORK_NAME_NOW, ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<LauncherVodChannelsWorker>().setConstraints(networkConstraint()).build())
        val hidden = withContext(Dispatchers.IO) {
            listOf(MOVIES_CHANNEL_ID to MediaType.MOVIE, SERIES_CHANNEL_ID to MediaType.TV).mapNotNull { (id, type) ->
                val (channelId, browsable) = findChannel(app, id) ?: (ensureChannel(app, id, type) to false)
                channelId?.takeUnless { browsable }
            }
        }
        hidden.forEach { channelId ->
            runCatching {
                context.startActivity(Intent(TvContractCompat.ACTION_REQUEST_CHANNEL_BROWSABLE)
                    .putExtra(TvContractCompat.EXTRA_CHANNEL_ID, channelId)
                    .apply { if (context !is android.app.Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
            }.onFailure { AppLogger.w(TAG, "Browsable request refused", it) }
        }
    }

    /** Called after the app's own VOD refresh; cheap no-op when off or not on a TV launcher. */
    suspend fun publish(context: Context, movies: List<MediaItem>, series: List<MediaItem>) {
        val app = context.applicationContext
        if (!isEnabled(app) || !supported(app)) return
        schedule(app)
        withContext(Dispatchers.IO) {
            runCatching {
                // An empty list (provider down) keeps the previous cards rather than blanking the row.
                if (movies.isNotEmpty()) publishChannel(app, MOVIES_CHANNEL_ID, MediaType.MOVIE, movies)
                if (series.isNotEmpty()) publishChannel(app, SERIES_CHANNEL_ID, MediaType.TV, series)
            }.onFailure { AppLogger.w(TAG, "Launcher VOD publish skipped", it) }
        }
    }

    private fun schedule(app: Context) {
        WorkManager.getInstance(app).enqueueUniquePeriodicWork(
            WORK_NAME, ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<LauncherVodChannelsWorker>(12, TimeUnit.HOURS)
                .setConstraints(networkConstraint()).build()
        )
    }

    private fun networkConstraint() = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    private fun publishChannel(app: Context, internalId: String, type: MediaType, items: List<MediaItem>) {
        val channelId = findChannel(app, internalId)?.first ?: ensureChannel(app, internalId, type) ?: return
        deletePrograms(app, channelId)
        val shown = items.filter { it.id > 0 && it.title.isNotBlank() }.take(MAX_ITEMS)
        shown.forEachIndexed { index, item ->
            val program = PreviewProgram.Builder()
                .setChannelId(channelId)
                .setType(if (type == MediaType.TV) TvContractCompat.PreviewPrograms.TYPE_TV_SERIES
                    else TvContractCompat.PreviewPrograms.TYPE_MOVIE)
                .setTitle(item.title)
                .setDescription(item.overview.take(200))
                .setInternalProviderId("$internalId:${item.id}")
                .apply {
                    item.image.takeIf { it.isNotBlank() }?.let {
                        setPosterArtUri(Uri.parse(it))
                        setPosterArtAspectRatio(TvContractCompat.PreviewPrograms.ASPECT_RATIO_2_3)
                    }
                }
                .setIntentUri(detailsIntentUri(app, type, item.id))
                .setWeight(shown.size - index)
                .build()
            app.contentResolver.insert(TvContractCompat.PreviewPrograms.CONTENT_URI, program.toContentValues())
        }
    }

    // Same arvio://continue link as the Continue Watching row: MainActivity opens the detail page.
    private fun detailsIntentUri(app: Context, type: MediaType, id: Int): Uri =
        Intent(Intent.ACTION_VIEW, LauncherContinueWatchingRequest(type, id).toUri())
            .setClass(app, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .toUri(Intent.URI_INTENT_SCHEME).let(Uri::parse)

    private fun ensureChannel(app: Context, internalId: String, type: MediaType): Long? {
        val channel = Channel.Builder()
            .setType(TvContractCompat.Channels.TYPE_PREVIEW)
            .setDisplayName(app.getString(if (type == MediaType.TV) R.string.home_iptv_new_series else R.string.home_iptv_new_movies))
            .setInternalProviderId(internalId)
            .setAppLinkIntentUri(Uri.parse(Intent(app, MainActivity::class.java).toUri(Intent.URI_INTENT_SCHEME)))
            .build()
        val uri = app.contentResolver.insert(TvContractCompat.Channels.CONTENT_URI, channel.toContentValues()) ?: return null
        val channelId = ContentUris.parseId(uri)
        BitmapFactory.decodeResource(app.resources, R.mipmap.ic_launcher)?.let { bitmap ->
            runCatching { ChannelLogoUtils.storeChannelLogo(app, channelId, bitmap) }
        }
        return channelId
    }

    /** Channel row id and whether the user already shows it on the launcher. */
    private fun findChannel(app: Context, internalId: String): Pair<Long, Boolean>? {
        val projection = arrayOf(BaseColumns._ID, TvContractCompat.Channels.COLUMN_INTERNAL_PROVIDER_ID,
            TvContractCompat.Channels.COLUMN_BROWSABLE)
        return runCatching {
            app.contentResolver.query(TvContractCompat.Channels.CONTENT_URI, projection, null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    if (c.getString(1) == internalId) return@runCatching c.getLong(0) to (c.getInt(2) == 1)
                }
                null
            }
        }.getOrNull()
    }

    private fun deletePrograms(app: Context, channelId: Long) {
        app.contentResolver.delete(TvContractCompat.buildPreviewProgramsUriForChannel(channelId), null, null)
    }

    private fun deleteChannels(app: Context) {
        listOf(MOVIES_CHANNEL_ID, SERIES_CHANNEL_ID).forEach { id ->
            findChannel(app, id)?.let { (channelId, _) ->
                runCatching { app.contentResolver.delete(TvContractCompat.buildChannelUri(channelId), null, null) }
            }
        }
    }

    internal suspend fun refreshFromWorker(app: Context, media: MediaRepository) {
        if (!isEnabled(app) || !supported(app) || PerformanceMode.tier(app) == com.arflix.tv.util.PerformanceTier.LITE) return
        val movies = media.loadIptvVodHomeRow(MediaType.MOVIE, MAX_ITEMS)
        val series = media.loadIptvVodHomeRow(MediaType.TV, MAX_ITEMS)
        publish(app, movies, series)
    }
}

/** Runs at most every 12 h with network, refreshes both rows, then stops. Skipped in LITE. */
class LauncherVodChannelsWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {
    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Deps { fun mediaRepository(): MediaRepository }

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            val deps = EntryPointAccessors.fromApplication(applicationContext, Deps::class.java)
            LauncherVodChannels.refreshFromWorker(applicationContext, deps.mediaRepository())
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLogger.w("LauncherVod", "Worker refresh failed", e)
        }
        Result.success()
    }
}
