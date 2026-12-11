package com.example.musicplayer

import android.content.Context
import android.media.AudioManager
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
import kotlin.math.sin

class SoundEffectsManager(private val context: Context) {
    private val prefs = context.getSharedPreferences("MIHIX_FX", Context.MODE_PRIVATE)
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val handler = Handler(Looper.getMainLooper())

    var fxEnabled: Boolean
        get() = prefs.getBoolean("fx_on", true)
        set(v) = prefs.edit().putBoolean("fx_on", v).apply()

    var speed: Float
        get() = prefs.getFloat("fx_speed", 1.0f)
        set(v) = prefs.edit().putFloat("fx_speed", v).apply()

    var pitch: Float
        get() = prefs.getFloat("fx_pitch", 1.0f)
        set(v) = prefs.edit().putFloat("fx_pitch", v).apply()

    var reverbLevel: Int
        get() = prefs.getInt("fx_reverb", 0)
        set(v) = prefs.edit().putInt("fx_reverb", v).apply()

    var bassLevel: Int
        get() = prefs.getInt("fx_bass", 0)
        set(v) = prefs.edit().putInt("fx_bass", v).apply()

    var driveLevel: Int
        get() = prefs.getInt("fx_drive", 0)
        set(v) = prefs.edit().putInt("fx_drive", v).apply()

    var stereoWidth: Int
        get() = prefs.getInt("fx_stereo", 0)
        set(v) = prefs.edit().putInt("fx_stereo", v).apply()

    var is8DEnabled: Boolean
        get() = prefs.getBoolean("fx_8d", false)
        set(v) = prefs.edit().putBoolean("fx_8d", v).apply()

    var turnSpeedSec: Int
        get() = prefs.getInt("fx_8d_sec", 10)
        set(v) = prefs.edit().putInt("fx_8d_sec", v).apply()

    var eqBands: IntArray
        get() {
            val raw = prefs.getString("fx_eq", "0,0,0,0,0") ?: "0,0,0,0,0"
            return raw.split(",").map { it.toIntOrNull() ?: 0 }.toIntArray()
        }
        set(v) = prefs.edit().putString("fx_eq", v.joinToString(",")).apply()

    private var bassBoost: BassBoost? = null
    private var presetReverb: PresetReverb? = null
    private var equalizer: Equalizer? = null
    private var loudness: LoudnessEnhancer? = null

    private var angle8D = 0.0
    private var activeMediaPlayer: MediaPlayer? = null
    private var activeWebView: WebView? = null
    private var isOnline = false

    init {
        start8DLoop()
    }

    private fun start8DLoop() {
        handler.postDelayed(object : Runnable {
            override fun run() {
                if (fxEnabled && is8DEnabled) {
                    val step = (2.0 * Math.PI) / (turnSpeedSec.coerceAtLeast(2) * 10.0)
                    angle8D = (angle8D + step) % (2.0 * Math.PI)
                    val pan = sin(angle8D).toFloat() // -1.0 to +1.0
                    val left = ((1.0f - pan) / 2.0f).coerceIn(0.10f, 1.0f)
                    val right = ((1.0f + pan) / 2.0f).coerceIn(0.10f, 1.0f)

                    if (!isOnline) {
                        try { activeMediaPlayer?.setVolume(left, right) } catch (_: Exception) {}
                    } else {
                        // Modulate YouTube player volume smoothly for 8D spatial wave feel
                        val waveVol = (75 + (pan * 25)).toInt().coerceIn(45, 100)
                        activeWebView?.evaluateJavascript(
                            "var p=document.getElementById('movie_player');if(p&&p.setVolume)p.setVolume($waveVol);",
                            null
                        )
                    }
                }
                handler.postDelayed(this, 100)
            }
        }, 100)
    }

    fun applyPreset(name: String) {
        fxEnabled = true
        when (name) {
            "Flat" -> resetToFlat()
            "Bass boost" -> { speed = 1.0f; pitch = 1.0f; reverbLevel = 15; bassLevel = 100; driveLevel = 40; is8DEnabled = false; eqBands = intArrayOf(8, 5, 0, 2, 3) }
            "Slowed + reverb" -> { speed = 0.84f; pitch = 0.85f; reverbLevel = 80; bassLevel = 60; driveLevel = 10; is8DEnabled = false; eqBands = intArrayOf(5, 3, 0, -2, -3) }
            "Nightcore" -> { speed = 1.24f; pitch = 1.22f; reverbLevel = 20; bassLevel = 45; driveLevel = 25; is8DEnabled = false; eqBands = intArrayOf(3, 1, 1, 4, 6) }
            "Lo-fi" -> { speed = 0.90f; pitch = 0.92f; reverbLevel = 65; bassLevel = 55; driveLevel = 20; is8DEnabled = false; eqBands = intArrayOf(4, 2, -2, -5, -8) }
            "Concert hall" -> { speed = 1.0f; pitch = 1.0f; reverbLevel = 100; bassLevel = 50; driveLevel = 15; is8DEnabled = false; eqBands = intArrayOf(3, 2, 0, 3, 4) }
            "8D" -> { speed = 1.0f; pitch = 1.0f; reverbLevel = 70; bassLevel = 55; driveLevel = 15; is8DEnabled = true; eqBands = intArrayOf(4, 2, 0, 2, 3) }
        }
    }

    fun resetToFlat() {
        speed = 1.0f; pitch = 1.0f; reverbLevel = 0; bassLevel = 0; driveLevel = 0; stereoWidth = 0; is8DEnabled = false
        eqBands = intArrayOf(0, 0, 0, 0, 0)
    }

    private fun applyHardwareAudioEffects(sessionId: Int, mp: MediaPlayer?) {
        try {
            bassBoost?.release(); presetReverb?.release(); equalizer?.release(); loudness?.release()

            // 1. Real Hardware Bass Boost (0 to 1000 strength)
            bassBoost = BassBoost(0, sessionId).apply {
                setStrength(if (fxEnabled) (bassLevel * 10).coerceIn(0, 1000).toShort() else 0)
                enabled = fxEnabled && bassLevel > 0
            }

            // 2. Real Hardware Reverb (Attached properly to MediaPlayer Aux Send!)
            presetReverb = PresetReverb(0, sessionId).apply {
                preset = when {
                    !fxEnabled || reverbLevel == 0 -> PresetReverb.PRESET_NONE
                    reverbLevel < 35 -> PresetReverb.PRESET_SMALLROOM
                    reverbLevel < 65 -> PresetReverb.PRESET_MEDIUMHALL
                    reverbLevel < 85 -> PresetReverb.PRESET_LARGEHALL
                    else -> PresetReverb.PRESET_PLATE
                }
                enabled = fxEnabled && reverbLevel > 0
            }
            if (mp != null && fxEnabled && reverbLevel > 0) {
                mp.attachAuxEffect(presetReverb!!.id)
                mp.setAuxEffectSendLevel((reverbLevel / 100.0f).coerceIn(0.2f, 1.0f))
            } else {
                mp?.setAuxEffectSendLevel(0f)
            }

            // 3. Real 5-Band Hardware Equalizer
            equalizer = Equalizer(0, sessionId).apply {
                val bands = eqBands
                val count = numberOfBands.toInt().coerceAtMost(bands.size)
                val minL = bandLevelRange[0].toInt()
                val maxL = bandLevelRange[1].toInt()
                for (i in 0 until count) {
                    val mb = (bands[i] * 180).coerceIn(minL, maxL).toShort()
                    setBandLevel(i.toShort(), if (fxEnabled) mb else 0)
                }
                enabled = fxEnabled
            }

            // 4. Drive / Loudness Enhancer
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT) {
                loudness = LoudnessEnhancer(sessionId).apply {
                    val gainMb = (driveLevel * 8) + (bassLevel * 3)
                    setTargetGain(if (fxEnabled) gainMb else 0)
                    enabled = fxEnabled && gainMb > 0
                }
            }
        } catch (_: Exception) {}
    }

    fun applyToOffline(mp: MediaPlayer) {
        activeMediaPlayer = mp
        isOnline = false
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val params = PlaybackParams()
                params.speed = if (fxEnabled) speed.coerceIn(0.5f, 1.6f) else 1.0f
                params.pitch = if (fxEnabled) pitch.coerceIn(0.5f, 1.6f) else 1.0f
                mp.playbackParams = params
            }
        } catch (_: Exception) {}
        applyHardwareAudioEffects(mp.audioSessionId, mp)
    }

    fun applyToOnline(webView: WebView?) {
        activeWebView = webView
        isOnline = true

        // Apply Hardware Bass, EQ & Drive to Global Output Mix (Session 0) so YouTube audio gets boosted too!
        applyHardwareAudioEffects(0, null)

        // Apply Slowed / Nightcore Speed & Pitch directly to YouTube Video Element
        val effSpeed = if (fxEnabled) speed.coerceIn(0.5f, 1.6f) else 1.0f
        val preservePitch = if (fxEnabled && (pitch != 1.0f || speed != 1.0f)) "false" else "true"

        val js = """
            (function(){
                var v = document.querySelector('video');
                if(v) {
                    v.preservesPitch = $preservePitch;
                    v.mozPreservesPitch = $preservePitch;
                    v.webkitPreservesPitch = $preservePitch;
                    v.playbackRate = $effSpeed;
                }
                var p = document.getElementById('movie_player');
                if(p && p.setPlaybackRate) {
                    try { p.setPlaybackRate($effSpeed); } catch(e) {}
                }
            })();
        """.trimIndent()
        webView?.evaluateJavascript(js, null)
    }

    fun release() {
        handler.removeCallbacksAndMessages(null)
        bassBoost?.release(); presetReverb?.release(); equalizer?.release(); loudness?.release()
    }
}
