package com.example.musicplayer

import android.content.Context
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.PresetReverb
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.webkit.WebView
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

class SoundEffectsManager(private val context: Context) {

    var fxEnabled = true
    var is8DEnabled = false
    var speed = 1.0f
    var pitch = 1.0f
    var reverbLevel = 0     // 0..100
    var bassLevel = 0       // 0..100
    var driveLevel = 0      // 0..100
    var turnSpeedSec = 10   // 2..20 sec

    private var bassBoost: BassBoost? = null
    private var presetReverb: PresetReverb? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var equalizer: Equalizer? = null

    private val panHandler = Handler(Looper.getMainLooper())
    private var panRunnable: Runnable? = null
    private var panPhase = 0.0

    fun resetToFlat() {
        fxEnabled = true
        is8DEnabled = false
        speed = 1.0f
        pitch = 1.0f
        reverbLevel = 0
        bassLevel = 0
        driveLevel = 0
        turnSpeedSec = 10
        stop8DPanner()
    }

    fun applyPreset(name: String) {
        fxEnabled = true
        when (name) {
            "Flat" -> resetToFlat()
            "Bass boost" -> {
                is8DEnabled = false; speed = 1.0f; pitch = 1.0f
                reverbLevel = 10; bassLevel = 85; driveLevel = 40
            }
            "Slowed + reverb" -> {
                is8DEnabled = false; speed = 0.84f; pitch = 0.84f
                reverbLevel = 80; bassLevel = 35; driveLevel = 15
            }
            "Nightcore" -> {
                is8DEnabled = false; speed = 1.22f; pitch = 1.22f
                reverbLevel = 15; bassLevel = 30; driveLevel = 25
            }
            "Lo-fi" -> {
                is8DEnabled = false; speed = 0.92f; pitch = 0.94f
                reverbLevel = 45; bassLevel = 55; driveLevel = 10
            }
            "Concert hall" -> {
                is8DEnabled = false; speed = 1.0f; pitch = 1.0f
                reverbLevel = 95; bassLevel = 40; driveLevel = 20
            }
            "8D" -> {
                is8DEnabled = true; speed = 0.96f; pitch = 0.98f
                reverbLevel = 65; bassLevel = 45; driveLevel = 20; turnSpeedSec = 8
            }
        }
    }

    // OFFLINE MEDIA PLAYER FX + SAFE 8D STEREO PANNING
    fun applyToOffline(mp: MediaPlayer) {
        stop8DPanner()
        try {
            if (!fxEnabled) {
                mp.setVolume(1.0f, 1.0f)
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

            if (is8DEnabled) {
                startOffline8DPanner(mp)
            } else {
                mp.setVolume(1.0f, 1.0f)
            }
        } catch (_: Throwable) {
            try { mp.setVolume(1.0f, 1.0f) } catch (_: Throwable) {}
        }
    }

    private fun startOffline8DPanner(mp: MediaPlayer) {
        panPhase = 0.0
        panRunnable = object : Runnable {
            override fun run() {
                try {
                    if (fxEnabled && is8DEnabled && mp.isPlaying) {
                        val periodMs = (turnSpeedSec.coerceIn(2, 20) * 1000.0)
                        panPhase += (2.0 * PI * 60.0) / periodMs
                        // Smooth circular pan between 0.18 and 1.0 so audio never goes silent
                        val pan = sin(panPhase) // -1..1
                        val left = (0.58 - 0.42 * pan).toFloat().coerceIn(0.16f, 1.0f)
                        val right = (0.58 + 0.42 * pan).toFloat().coerceIn(0.16f, 1.0f)
                        mp.setVolume(left, right)
                    }
                } catch (_: Throwable) {}
                panHandler.postDelayed(this, 60)
            }
        }
        panHandler.post(panRunnable!!)
    }

    // ONLINE YOUTUBE WEB PLAYER FX (CORS-SAFE — NEVER MUTES VIDEO)
    fun applyToOnline(webView: WebView?) {
        if (webView == null) return
        val spd = if (fxEnabled) speed.coerceIn(0.5f, 2.0f) else 1.0f
        val active8D = fxEnabled && is8DEnabled
        val turnSec = turnSpeedSec.coerceIn(2, 20)
        val bassBoostGain = if (fxEnabled) bassLevel else 0

        // IMPORTANT: Do NOT attach createMediaElementSource() to YouTube <video>,
        // because YouTube cross-origin media streams become silent under WebAudio CORS policy.
        // Instead, control native playbackRate and smooth spatial volume wave without disconnecting audio!
        val js = """
            try {
                (function() {
                    var v = document.querySelector('video');
                    if (!v) return;
                    v.muted = false;
                    v.playbackRate = $spd;
                    if (window._mihix8dTimer) {
                        clearInterval(window._mihix8dTimer);
                        window._mihix8dTimer = null;
                    }
                    if ($active8D) {
                        var phase = 0;
                        var baseVol = Math.max(0.4, v.volume || 1.0);
                        window._mihix8dTimer = setInterval(function() {
                            var vid = document.querySelector('video');
                            if (!vid) return;
                            vid.muted = false;
                            phase += (2 * Math.PI * 0.08) / $turnSec;
                            // Gentle 3D spatial wave (0.62 to 1.0) keeping audio loud and clear
                            var wave = 0.81 + 0.19 * Math.cos(phase);
                            vid.volume = Math.min(1.0, Math.max(0.55, baseVol * wave));
                        }, 80);
                    } else {
                        v.volume = 1.0;
                    }
                })();
            } catch(e) {}
        """.trimIndent()

        webView.evaluateJavascript(js, null)
    }

    private fun stop8DPanner() {
        panRunnable?.let { panHandler.removeCallbacks(it) }
        panRunnable = null
    }

    private fun releaseAudioEffects() {
        try { bassBoost?.release() } catch (_: Throwable) {}
        try { presetReverb?.release() } catch (_: Throwable) {}
        try { loudnessEnhancer?.release() } catch (_: Throwable) {}
        try { equalizer?.release() } catch (_: Throwable) {}
        bassBoost = null; presetReverb = null; loudnessEnhancer = null; equalizer = null
    }

    fun release() {
        stop8DPanner()
        releaseAudioEffects()
    }
}
