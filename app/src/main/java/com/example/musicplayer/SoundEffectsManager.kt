package com.example.musicplayer

import android.content.Context
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.media.audiofx.BassBoost
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.PresetReverb
import android.os.Build
import android.webkit.WebView

class SoundEffectsManager(private val context: Context) {

    var fxEnabled = true
    var speed = 1.0f
    var pitch = 1.0f
    var reverbLevel = 0     // 0..100
    var bassLevel = 0       // 0..100
    var driveLevel = 0      // 0..100

    private var bassBoost: BassBoost? = null
    private var presetReverb: PresetReverb? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null

    fun resetToFlat() {
        fxEnabled = true
        speed = 1.0f
        pitch = 1.0f
        reverbLevel = 0
        bassLevel = 0
        driveLevel = 0
    }

    fun applyPreset(name: String) {
        fxEnabled = true
        when (name) {
            "Flat" -> resetToFlat()
            "Bass boost" -> {
                speed = 1.0f; pitch = 1.0f
                reverbLevel = 10; bassLevel = 85; driveLevel = 40
            }
            "Slowed + reverb" -> {
                speed = 0.84f; pitch = 0.84f
                reverbLevel = 80; bassLevel = 35; driveLevel = 15
            }
            "Nightcore" -> {
                speed = 1.22f; pitch = 1.22f
                reverbLevel = 15; bassLevel = 30; driveLevel = 25
            }
            "Lo-fi" -> {
                speed = 0.92f; pitch = 0.94f
                reverbLevel = 45; bassLevel = 55; driveLevel = 10
            }
            "Concert hall" -> {
                speed = 1.0f; pitch = 1.0f
                reverbLevel = 95; bassLevel = 40; driveLevel = 20
            }
        }
    }

    fun applyToOffline(mp: MediaPlayer) {
        try {
            mp.setVolume(1.0f, 1.0f)
            if (!fxEnabled) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    mp.playbackParams = PlaybackParams().setSpeed(1.0f).setPitch(1.0f)
                }
                releaseAudioEffects()
                return
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                mp.playbackParams = PlaybackParams()
                    .setSpeed(speed.coerceIn(0.5f, 2.0f))
                    .setPitch(pitch.coerceIn(0.5f, 2.0f))
            }

            val sessionId = mp.audioSessionId
            releaseAudioEffects()

            if (bassLevel > 0) {
                bassBoost = BassBoost(0, sessionId).apply {
                    enabled = true
                    setStrength((bassLevel * 10).coerceIn(0, 1000).toShort())
                }
            }

            if (reverbLevel > 0) {
                presetReverb = PresetReverb(0, sessionId).apply {
                    preset = when {
                        reverbLevel > 75 -> PresetReverb.PRESET_LARGEHALL
                        reverbLevel > 45 -> PresetReverb.PRESET_MEDIUMHALL
                        reverbLevel > 20 -> PresetReverb.PRESET_MEDIUMROOM
                        else -> PresetReverb.PRESET_SMALLROOM
                    }
                    enabled = true
                }
            }

            if (driveLevel > 0 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT) {
                loudnessEnhancer = LoudnessEnhancer(sessionId).apply {
                    setTargetGain(driveLevel * 18)
                    enabled = true
                }
            }
        } catch (_: Throwable) {}
    }

    fun applyToOnline(webView: WebView?) {
        if (webView == null) return
        val spd = if (fxEnabled) speed.coerceIn(0.5f, 2.0f) else 1.0f
        val js = """
            try {
                var v = document.querySelector('video');
                if (v) { v.muted = false; v.volume = 1.0; v.playbackRate = $spd; }
            } catch(e) {}
        """.trimIndent()
        webView.evaluateJavascript(js, null)
    }

    private fun releaseAudioEffects() {
        try { bassBoost?.release() } catch (_: Throwable) {}
        try { presetReverb?.release() } catch (_: Throwable) {}
        try { loudnessEnhancer?.release() } catch (_: Throwable) {}
        bassBoost = null; presetReverb = null; loudnessEnhancer = null
    }

    fun release() { releaseAudioEffects() }
}
