package com.example.musicplayer

import android.content.Context
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.PresetReverb
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.webkit.WebView
import kotlin.math.cos
import kotlin.math.sin

class SoundEffectsManager(private val context: Context) {
    private val prefs = context.getSharedPreferences("MIHIX_FX", Context.MODE_PRIVATE)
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
                    val pan = sin(angle8D).toFloat() // -1.0 (left) to +1.0 (right)
                    val left = ((1.0f - pan) / 2.0f).coerceIn(0.15f, 1.0f)
                    val right = ((1.0f + pan) / 2.0f).coerceIn(0.15f, 1.0f)
                    if (!isOnline) {
                        try { activeMediaPlayer?.setVolume(left, right) } catch (_: Exception) {}
                    } else {
                        val js = "if(window._mihixPan){window._mihixPan.pan.value=$pan;}"
                        activeWebView?.evaluateJavascript(js, null)
                    }
                } else if (!isOnline) {
                    try { activeMediaPlayer?.setVolume(1f, 1f) } catch (_: Exception) {}
                } else {
                    activeWebView?.evaluateJavascript("if(window._mihixPan){window._mihixPan.pan.value=0;}", null)
                }
                handler.postDelayed(this, 100)
            }
        }, 100)
    }

    fun applyPreset(name: String) {
        fxEnabled = true
        when (name) {
            "Flat" -> resetToFlat()
            "Bass boost" -> { speed = 1.0f; pitch = 1.0f; reverbLevel = 10; bassLevel = 85; driveLevel = 20; is8DEnabled = false; eqBands = intArrayOf(6, 4, 0, 1, 2) }
            "Slowed + reverb" -> { speed = 0.85f; pitch = 0.88f; reverbLevel = 65; bassLevel = 45; driveLevel = 0; is8DEnabled = false; eqBands = intArrayOf(3, 2, 0, -1, -2) }
            "Nightcore" -> { speed = 1.22f; pitch = 1.20f; reverbLevel = 15; bassLevel = 30; driveLevel = 10; is8DEnabled = false; eqBands = intArrayOf(2, 0, 1, 3, 4) }
            "Lo-fi" -> { speed = 0.92f; pitch = 0.94f; reverbLevel = 50; bassLevel = 40; driveLevel = 15; is8DEnabled = false; eqBands = intArrayOf(3, 2, -2, -4, -6) }
            "Concert hall" -> { speed = 1.0f; pitch = 1.0f; reverbLevel = 85; bassLevel = 35; driveLevel = 0; is8DEnabled = false; eqBands = intArrayOf(2, 1, 0, 2, 3) }
            "8D" -> { speed = 1.0f; pitch = 1.0f; reverbLevel = 55; bassLevel = 40; driveLevel = 0; is8DEnabled = true; eqBands = intArrayOf(3, 1, 0, 1, 2) }
        }
    }

    fun resetToFlat() {
        speed = 1.0f; pitch = 1.0f; reverbLevel = 0; bassLevel = 0; driveLevel = 0; stereoWidth = 0; is8DEnabled = false
        eqBands = intArrayOf(0, 0, 0, 0, 0)
    }

    fun applyToOffline(mp: MediaPlayer) {
        activeMediaPlayer = mp
        isOnline = false
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val params = PlaybackParams()
                params.speed = if (fxEnabled) speed else 1.0f
                params.pitch = if (fxEnabled) pitch else 1.0f
                mp.playbackParams = params
            }
            bassBoost?.release(); presetReverb?.release(); equalizer?.release()
            val sid = mp.audioSessionId

            bassBoost = BassBoost(0, sid).apply {
                setStrength(if (fxEnabled) (bassLevel * 10).toShort() else 0)
                enabled = fxEnabled && bassLevel > 0
            }
            presetReverb = PresetReverb(0, sid).apply {
                preset = when {
                    !fxEnabled || reverbLevel == 0 -> PresetReverb.PRESET_NONE
                    reverbLevel < 35 -> PresetReverb.PRESET_SMALLROOM
                    reverbLevel < 70 -> PresetReverb.PRESET_MEDIUMHALL
                    else -> PresetReverb.PRESET_LARGEHALL
                }
                enabled = fxEnabled && reverbLevel > 0
            }
            equalizer = Equalizer(0, sid).apply {
                val bands = eqBands
                val count = numberOfBands.toInt().coerceAtMost(bands.size)
                for (i in 0 until count) {
                    val mb = (bands[i] * 150).coerceIn(bandLevelRange[0].toInt(), bandLevelRange[1].toInt()).toShort()
                    setBandLevel(i.toShort(), if (fxEnabled) mb else 0)
                }
                enabled = fxEnabled
            }
        } catch (_: Exception) {}
    }

    fun applyToOnline(webView: WebView?) {
        activeWebView = webView
        isOnline = true
        val effSpeed = if (fxEnabled) speed else 1.0f
        val preservePitch = if (fxEnabled && pitch != 1.0f) "false" else "true"
        val bassGain = if (fxEnabled) (bassLevel * 0.12f) else 0f
        val eq = if (fxEnabled) eqBands else intArrayOf(0, 0, 0, 0, 0)

        val js = """
            (function(){
                var v = document.querySelector('video');
                if(!v) return;
                v.playbackRate = $effSpeed;
                v.preservesPitch = $preservePitch;
                v.mozPreservesPitch = $preservePitch;
                v.webkitPreservesPitch = $preservePitch;
                try {
                    if(!window._mihixCtx && v.captureStream) {
                        var AudioCtx = window.AudioContext || window.webkitAudioContext;
                        var ctx = new AudioCtx();
                        var src = ctx.createMediaElementSource(v);
                        var bass = ctx.createBiquadFilter();
                        bass.type = 'lowshelf'; bass.frequency.value = 120;
                        var mid = ctx.createBiquadFilter();
                        mid.type = 'peaking'; mid.frequency.value = 1000;
                        var treble = ctx.createBiquadFilter();
                        treble.type = 'highshelf'; treble.frequency.value = 4000;
                        var panner = ctx.createStereoPanner();
                        src.connect(bass); bass.connect(mid); mid.connect(treble); treble.connect(panner); panner.connect(ctx.destination);
                        window._mihixCtx = ctx; window._mihixBass = bass; window._mihixMid = mid; window._mihixTreble = treble; window._mihixPan = panner;
                    }
                    if(window._mihixBass) window._mihixBass.gain.value = $bassGain + (${eq.getOrElse(0){0}} * 1.5);
                    if(window._mihixMid) window._mihixMid.gain.value = ${eq.getOrElse(2){0}} * 1.5;
                    if(window._mihixTreble) window._mihixTreble.gain.value = ${eq.getOrElse(4){0}} * 1.5;
                } catch(e) {}
            })();
        """.trimIndent()
        webView?.evaluateJavascript(js, null)
    }

    fun release() {
        handler.removeCallbacksAndMessages(null)
        bassBoost?.release(); presetReverb?.release(); equalizer?.release()
    }
}
