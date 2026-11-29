package com.arflix.tv.util

import android.app.ActivityManager
import android.content.Context
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.GLES20
import androidx.compose.runtime.mutableStateOf
import com.arflix.tv.R

/** Hardware tier and what each one allows. One APK; the tier only changes limits. */
enum class PerformanceTier(
    /** Smart sections: 0 = removed, 1 = "Now" only, 2 = "Now" + "Next". */
    val liveNowRows: Int,
    val liveNowCardsPerRow: Int,
    val externalArtwork: Boolean,
    val artworkDebounceMs: Long,
    val artworkConcurrency: Int,
    /** Ceiling for Coil's memory cache as a share of physical RAM. */
    val imageMemoryShare: Float,
    val imageDiskBytes: Long,
    val epgPastRetentionDays: Int,
    val searchRowLimit: Int,
    val searchDebounceMs: Long,
    val focusZoom: Boolean,
) {
    LITE(0, 0, false, 0L, 1, 0.10f, 30L * MB, 2, 15, 450L, false),
    BALANCED(1, 20, true, 250L, 2, 0.15f, 60L * MB, 4, 25, 300L, true),
    FULL(2, 40, true, 180L, 3, 0.20f, 100L * MB, 7, 30, 350L, true),
}

private const val MB = 1024L * 1024L

/**
 * The stored choice: AUTO picks the tier from RAM, CPU cores and GPU; the others force it.
 * Runtime limits follow a change immediately; sizes fixed at startup (Coil caches, network
 * concurrency, EPG retention) follow on the next launch.
 */
enum class PerformanceMode(val labelRes: Int, private val forced: PerformanceTier?) {
    AUTO(R.string.performance_mode_auto, null),
    LITE(R.string.performance_mode_lite, PerformanceTier.LITE),
    BALANCED(R.string.performance_mode_balanced, PerformanceTier.BALANCED),
    FULL(R.string.performance_mode_full, PerformanceTier.FULL);

    companion object {
        private const val PREFS = "arvio_performance"
        private const val KEY = "mode"
        private const val KEY_GPU = "gpu_renderer"
        internal const val LITE_TOTAL_MEM_BYTES = 1_900_000_000L
        internal const val WEAK_HW_TOTAL_MEM_BYTES = 2_100_000_000L
        internal const val FULL_TOTAL_MEM_BYTES = 2_700_000_000L
        private val weakGpu = Regex("mali-4[05]0", RegexOption.IGNORE_CASE)

        /** The stored choice, observable by Settings and by screens that depend on the tier. */
        val selected = mutableStateOf(AUTO)

        @Volatile private var hardwareTier: PerformanceTier = PerformanceTier.FULL
        @Volatile private var appContext: Context? = null

        /** Tier in force now. FULL until [init] runs (tests, other processes). */
        val tier: PerformanceTier get() = selected.value.forced ?: hardwareTier

        val isLite: Boolean get() = tier == PerformanceTier.LITE

        fun tier(context: Context): PerformanceTier {
            init(context)
            return tier
        }

        fun init(context: Context) {
            if (appContext != null) return
            val app = context.applicationContext ?: context
            appContext = app
            val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            selected.value = runCatching { valueOf(prefs.getString(KEY, AUTO.name)!!) }.getOrDefault(AUTO)
            val manager = app.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            val totalMem = ActivityManager.MemoryInfo().also { manager?.getMemoryInfo(it) }.totalMem
            hardwareTier = tierForHardware(
                totalMemBytes = totalMem,
                lowRamDevice = manager?.isLowRamDevice == true,
                cores = Runtime.getRuntime().availableProcessors(),
                gpuRenderer = {
                    // Only borderline 2 GB devices reach this; the result is kept so it runs once.
                    prefs.getString(KEY_GPU, null) ?: (queryGlRenderer().orEmpty()).also {
                        prefs.edit().putString(KEY_GPU, it).apply()
                    }
                },
            )
        }

        internal fun tierForHardware(
            totalMemBytes: Long,
            lowRamDevice: Boolean,
            cores: Int,
            gpuRenderer: () -> String?,
        ): PerformanceTier = when {
            lowRamDevice -> PerformanceTier.LITE
            totalMemBytes <= 0L -> PerformanceTier.FULL // unknown: never throttle by guess
            totalMemBytes < LITE_TOTAL_MEM_BYTES -> PerformanceTier.LITE
            totalMemBytes < WEAK_HW_TOTAL_MEM_BYTES &&
                (cores <= 2 || weakGpu.containsMatchIn(gpuRenderer().orEmpty())) -> PerformanceTier.LITE
            totalMemBytes < FULL_TOTAL_MEM_BYTES -> PerformanceTier.BALANCED
            else -> PerformanceTier.FULL
        }

        /** AUTO -> LITE -> BALANCED -> FULL -> AUTO, saved on the device. */
        fun cycle(context: Context): PerformanceMode {
            init(context)
            val next = entries[(selected.value.ordinal + 1) % entries.size]
            selected.value = next
            appContext?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.edit()?.putString(KEY, next.name)?.apply()
            return next
        }

        /**
         * GL_RENDERER needs a current context: a throwaway 1x1 pbuffer one. The display is
         * not terminated, since HWUI shares the process-wide default display.
         */
        private fun queryGlRenderer(): String? = runCatching {
            val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            val version = IntArray(2)
            if (!EGL14.eglInitialize(display, version, 0, version, 1)) return null
            val configs = arrayOfNulls<EGLConfig>(1)
            val count = IntArray(1)
            val attributes = intArrayOf(EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT, EGL14.EGL_NONE)
            if (!EGL14.eglChooseConfig(display, attributes, 0, configs, 0, 1, count, 0) || count[0] == 0) return null
            val config = configs[0] ?: return null
            val glContext = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT,
                intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
            val surface = EGL14.eglCreatePbufferSurface(display, config,
                intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0)
            try {
                if (!EGL14.eglMakeCurrent(display, surface, surface, glContext)) return null
                GLES20.glGetString(GLES20.GL_RENDERER)
            } finally {
                EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                EGL14.eglDestroySurface(display, surface)
                EGL14.eglDestroyContext(display, glContext)
            }
        }.getOrNull()
    }
}
