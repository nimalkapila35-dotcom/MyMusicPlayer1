package com.example.musicplayer

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.CountDownTimer
import android.view.View
import android.widget.*

class UiOverlays(
    private val activity: Activity,
    private val fxManager: SoundEffectsManager,
    private val onReapplyFx: () -> Unit,
    private val onSleepFinished: () -> Unit
) {
    private var sleepTimer: CountDownTimer? = null

    fun initAll() {
        initFxStudio()
        initSettingsAndSleep()
    }

    private fun initFxStudio() {
        val fxSheet = activity.findViewById<LinearLayout>(R.id.fxSheetLayout)
        val btnOpenFx = activity.findViewById<TextView>(R.id.btnOpenFx)
        val btnCloseFx = activity.findViewById<LinearLayout>(R.id.btnCloseFx)
        val switchMaster = activity.findViewById<TextView>(R.id.switchMasterFx)
        val btnToggle8D = activity.findViewById<TextView>(R.id.btnToggle8D)
        val btnReset = activity.findViewById<TextView>(R.id.btnResetFx)
        val txtSub = activity.findViewById<TextView>(R.id.txtFxSubtitle)

        val sbSlowed = activity.findViewById<SeekBar>(R.id.sbSlowed)
        val sbSpeed = activity.findViewById<SeekBar>(R.id.sbSpeed)
        val sbPitch = activity.findViewById<SeekBar>(R.id.sbPitch)
        val sbReverb = activity.findViewById<SeekBar>(R.id.sbReverb)
        val sbBass = activity.findViewById<SeekBar>(R.id.sbBass)
        val sbDrive = activity.findViewById<SeekBar>(R.id.sbDrive)
        val sb8DSpeed = activity.findViewById<SeekBar>(R.id.sb8DSpeed)

        val valSlowed = activity.findViewById<TextView>(R.id.valSlowed)
        val valSpeed = activity.findViewById<TextView>(R.id.valSpeed)
        val valPitch = activity.findViewById<TextView>(R.id.valPitch)
        val valReverb = activity.findViewById<TextView>(R.id.valReverb)
        val valBass = activity.findViewById<TextView>(R.id.valBass)
        val valDrive = activity.findViewById<TextView>(R.id.valDrive)
        val val8DSpeed = activity.findViewById<TextView>(R.id.val8DSpeed)

        fun syncUi() {
            switchMaster.text = if (fxManager.fxEnabled) "ON" else "OFF"
            switchMaster.setTextColor(Color.parseColor(if (fxManager.fxEnabled) "#FF7043" else "#888888"))
            btnToggle8D.text = if (fxManager.is8DEnabled) "ON" else "OFF"
            btnToggle8D.setTextColor(Color.parseColor(if (fxManager.is8DEnabled) "#FF7043" else "#888888"))
            sbSlowed.progress = ((fxManager.speed * 100).toInt() - 50).coerceIn(0, 100); valSlowed.text = String.format("%.2fx", fxManager.speed)
            sbSpeed.progress = ((fxManager.speed * 100).toInt() - 60).coerceIn(0, 80); valSpeed.text = String.format("%.2fx", fxManager.speed)
            sbPitch.progress = ((fxManager.pitch * 100).toInt() - 60).coerceIn(0, 80); valPitch.text = "${((fxManager.pitch * 100).toInt() - 100) / 5} semitones"
            sbReverb.progress = fxManager.reverbLevel.coerceIn(0, 100); valReverb.text = "${fxManager.reverbLevel}%"
            sbBass.progress = fxManager.bassLevel.coerceIn(0, 100); valBass.text = "+${fxManager.bassLevel / 8} dB"
            sbDrive.progress = fxManager.driveLevel.coerceIn(0, 100); valDrive.text = "${fxManager.driveLevel}%"
            sb8DSpeed.progress = (fxManager.turnSpeedSec - 2).coerceIn(0, 18); val8DSpeed.text = "${fxManager.turnSpeedSec} s"
        }

        syncUi()
        btnOpenFx.setOnClickListener { syncUi(); fxSheet.visibility = View.VISIBLE }
        btnCloseFx.setOnClickListener { fxSheet.visibility = View.GONE }
        switchMaster.setOnClickListener { fxManager.fxEnabled = !fxManager.fxEnabled; syncUi(); onReapplyFx() }
        btnToggle8D.setOnClickListener { fxManager.is8DEnabled = !fxManager.is8DEnabled; syncUi(); onReapplyFx() }
        btnReset.setOnClickListener { fxManager.resetToFlat(); txtSub.text = "Flat"; syncUi(); onReapplyFx() }

        mapOf(
            R.id.presetFlat to "Flat", R.id.presetBass to "Bass boost", R.id.presetSlowed to "Slowed + reverb",
            R.id.presetNightcore to "Nightcore", R.id.presetLofi to "Lo-fi", R.id.presetHall to "Concert hall", R.id.preset8D to "8D"
        ).forEach { (id, name) ->
            activity.findViewById<TextView>(id).setOnClickListener {
                fxManager.applyPreset(name); txtSub.text = name; syncUi(); onReapplyFx()
            }
        }

        fun bind(sb: SeekBar, fn: (Int) -> Unit) {
            sb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, f: Boolean) { if (f) { txtSub.text = "Custom"; fn(p) } }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) { onReapplyFx() }
            })
        }
        bind(sbSlowed) { p -> val v = (p + 50) / 100f; fxManager.speed = v; fxManager.pitch = v; valSlowed.text = String.format("%.2fx", v); valSpeed.text = String.format("%.2fx", v) }
        bind(sbSpeed) { p -> val v = (p + 60) / 100f; fxManager.speed = v; valSpeed.text = String.format("%.2fx", v) }
        bind(sbPitch) { p -> val v = (p + 60) / 100f; fxManager.pitch = v; valPitch.text = "${(p - 40) / 5} semitones" }
        bind(sbReverb) { p -> fxManager.reverbLevel = p; valReverb.text = "$p%" }
        bind(sbBass) { p -> fxManager.bassLevel = p; valBass.text = "+${p / 8} dB" }
        bind(sbDrive) { p -> fxManager.driveLevel = p; valDrive.text = "$p%" }
        bind(sb8DSpeed) { p -> fxManager.turnSpeedSec = p + 2; val8DSpeed.text = "${p + 2} s" }
    }

    private fun initSettingsAndSleep() {
        val overlay = activity.findViewById<LinearLayout>(R.id.settingsOverlay)
        val badge = activity.findViewById<TextView>(R.id.txtSleepBadge)
        val tabSleep = activity.findViewById<TextView>(R.id.tabSleepMode)
        val tabCopy = activity.findViewById<TextView>(R.id.tabCopyrights)
        val sleepBox = activity.findViewById<LinearLayout>(R.id.sleepModeContent)
        val copyBox = activity.findViewById<LinearLayout>(R.id.copyrightsContent)
        val sbMin = activity.findViewById<SeekBar>(R.id.sbSleepMin)
        val sbSec = activity.findViewById<SeekBar>(R.id.sbSleepSec)
        val valMin = activity.findViewById<TextView>(R.id.valSleepMin)
        val valSec = activity.findViewById<TextView>(R.id.valSleepSec)
        val txtCount = activity.findViewById<TextView>(R.id.txtSleepCountdown)

        activity.findViewById<TextView>(R.id.btnOpenSettings).setOnClickListener { overlay.visibility = View.VISIBLE }
        activity.findViewById<TextView>(R.id.btnCloseSettings).setOnClickListener { overlay.visibility = View.GONE }

        tabSleep.setOnClickListener {
            tabSleep.setBackgroundColor(Color.parseColor("#383838")); tabSleep.setTextColor(Color.WHITE)
            tabCopy.setBackgroundColor(Color.TRANSPARENT); tabCopy.setTextColor(Color.parseColor("#AAAAAA"))
            sleepBox.visibility = View.VISIBLE; copyBox.visibility = View.GONE
        }
        tabCopy.setOnClickListener {
            tabCopy.setBackgroundColor(Color.parseColor("#383838")); tabCopy.setTextColor(Color.WHITE)
            tabSleep.setBackgroundColor(Color.TRANSPARENT); tabSleep.setTextColor(Color.parseColor("#AAAAAA"))
            copyBox.visibility = View.VISIBLE; sleepBox.visibility = View.GONE
        }

        sbMin.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, f: Boolean) { valMin.text = "$p min" }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        sbSec.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, f: Boolean) { valSec.text = "$p sec" }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })

        activity.findViewById<TextView>(R.id.btnStartSleep).setOnClickListener {
            val ms = ((sbMin.progress * 60) + sbSec.progress) * 1000L
            if (ms <= 0L) { Toast.makeText(activity, "Select minutes or seconds!", Toast.LENGTH_SHORT).show(); return@setOnClickListener }
            sleepTimer?.cancel(); badge.visibility = View.VISIBLE
            Toast.makeText(activity, "Sleep timer started", Toast.LENGTH_SHORT).show()
            sleepTimer = object : CountDownTimer(ms, 1000) {
                override fun onTick(left: Long) {
                    val sec = (left / 1000).toInt()
                    val fmt = String.format("%02d:%02d", sec / 60, sec % 60)
                    txtCount.text = fmt; badge.text = "⏱ $fmt"
                }
                override fun onFinish() {
                    txtCount.text = "00:00"; badge.visibility = View.GONE
                    onSleepFinished()
                }
            }.start()
        }

        activity.findViewById<TextView>(R.id.btnStopSleep).setOnClickListener {
            sleepTimer?.cancel(); txtCount.text = "00:00"; badge.visibility = View.GONE
            Toast.makeText(activity, "Sleep timer cancelled", Toast.LENGTH_SHORT).show()
        }
    }

    fun release() { sleepTimer?.cancel() }
}
