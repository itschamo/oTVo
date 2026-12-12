package com.arflix.tv.util

import android.content.Context
import android.media.audiofx.AudioEffect
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.util.Log
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.arflix.tv.R

/** Global audio treatment applied to every ExoPlayer session (live TV, replay, movies, series, sports). */
enum class AudioProfile(val id: String, @StringRes val labelRes: Int) {
    BALANCED("balanced", R.string.audio_profile_balanced),
    VOICE("voice", R.string.audio_profile_voice),
    OFF("off", R.string.audio_profile_off),
}

object AudioProcessing {
    private const val TAG = "AudioProcessing"
    private const val PREFS = "otvo_audio_processing"
    private const val KEY = "profile"

    // null = never chosen: the default follows the performance tier (Off in LITE).
    private val stored = mutableStateOf<String?>(null)
    @Volatile private var loaded = false

    /** Device-wide choice; reads Compose state, so a Settings change re-attaches the effects live. */
    fun profile(context: Context): AudioProfile {
        if (!loaded) {
            stored.value = prefs(context).getString(KEY, null)
            loaded = true
        }
        return AudioProfile.values().firstOrNull { it.id == stored.value }
            ?: if (PerformanceMode.tier(context) == PerformanceTier.LITE) AudioProfile.OFF else AudioProfile.BALANCED
    }

    /** Settings row: Balanced → Clear voices → Off → Balanced. */
    fun cycle(context: Context) {
        val values = AudioProfile.values()
        val next = values[(profile(context).ordinal + 1) % values.size]
        stored.value = next.id
        prefs(context).edit().putString(KEY, next.id).apply()
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /**
     * Attaches the effects for [profile] to [sessionId]. Never throws: a device or a passthrough
     * output without effect support simply plays untouched. Close the result to release them.
     */
    fun attach(sessionId: Int, profile: AudioProfile, boostMb: Int = 0): AutoCloseable? {
        if (sessionId == C.AUDIO_SESSION_ID_UNSET || sessionId == 0) return null
        // One LoudnessEnhancer per session: a second one would share (and on release disable) the same engine.
        val gainMb = if (profile == AudioProfile.OFF) boostMb else maxOf(LEVELLING_GAIN_MB, boostMb)
        if (gainMb <= 0) return null
        val effects = mutableListOf<AudioEffect>()
        try {
            // Not DynamicsProcessing: it declares EFFECT_FLAG_VOLUME_CTRL, so the mixer hands it the stream
            // volume and the remote's Volume +/- stopped changing the level (seen on Shield).
            // LoudnessEnhancer gains quiet passages and its built-in compressor/limiter holds the peaks.
            effects += LoudnessEnhancer(sessionId).apply { setTargetGain(gainMb); enabled = true }
            if (profile == AudioProfile.VOICE) runCatching { effects += voiceEqualizer(sessionId) }
        } catch (e: Throwable) {
            Log.w(TAG, "Audio effect unavailable for session $sessionId: ${e.message}")
            release(effects)
            return null
        }
        return AutoCloseable { release(effects) }
    }

    private fun release(effects: List<AudioEffect>) {
        effects.forEach { runCatching { it.enabled = false; it.release() } }
    }

    // +5 dB, the player's former "normalisation" level: lifts dialogue without pumping.
    private const val LEVELLING_GAIN_MB = 500

    private fun voiceEqualizer(sessionId: Int): Equalizer = Equalizer(0, sessionId).apply {
        val maxLevel = bandLevelRange[1].coerceAtMost(400.toShort())
        for (band in 0 until numberOfBands) {
            val centerHz = getCenterFreq(band.toShort()) / 1000
            if (centerHz in 1_000..4_000) setBandLevel(band.toShort(), maxLevel)
        }
        enabled = true
    }
}

/**
 * Keeps the chosen [AudioProfile] attached to [player]'s audio session, following session changes.
 * [boostMb]: the player's volume boost / normalisation, applied by the same LoudnessEnhancer.
 */
@Composable
fun AudioProcessingEffect(player: ExoPlayer, boostMb: Int = 0) {
    val context = LocalContext.current
    val profile = AudioProcessing.profile(context)
    var sessionId by remember(player) { mutableIntStateOf(player.audioSessionId) }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) { sessionId = audioSessionId }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }
    DisposableEffect(sessionId, profile, boostMb) {
        val effects = AudioProcessing.attach(sessionId, profile, boostMb)
        onDispose { runCatching { effects?.close() } }
    }
}
