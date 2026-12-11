package com.example.musicplayer

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Calendar
import kotlin.concurrent.thread
import kotlin.random.Random

data class Song(val title: String, val artist: String, val pathOrId: String, val albumId: Long, val isOnline: Boolean = false, val thumbUrl: String = "")

class BackgroundWebView(context: Context) : WebView(context) {
    override fun onWindowVisibilityChanged(visibility: Int) {
        if (visibility != View.GONE) super.onWindowVisibilityChanged(View.VISIBLE)
    }
}

class MainActivity : Activity() {

    private lateinit var homeScrollView: ScrollView
    private lateinit var listPageContainer: LinearLayout
    private lateinit var recentSection: LinearLayout
    private lateinit var recentContainer: LinearLayout
    private lateinit var mixesContainer: LinearLayout
    private lateinit var trendingContainer: LinearLayout
    private lateinit var songListView: ListView
    private lateinit var suggestionListView: ListView
    private lateinit var searchBarContainer: LinearLayout
    private lateinit var currentSongTitle: TextView
    private lateinit var currentSongArtist: TextView
    private lateinit var txtSectionTitle: TextView
    private lateinit var imgMiniArt: ImageView
    private lateinit var btnPlayPause: ImageButton
    private lateinit var edtSearch: EditText
    private lateinit var loadingBar: ProgressBar
    private lateinit var txtHqDot: TextView
    private lateinit var txtHqLabel: TextView
    private lateinit var navHome: TextView
    private lateinit var navLibrary: TextView
    private lateinit var fullPlayerLayout: LinearLayout
    private lateinit var imgFullArt: ImageView
    private lateinit var txtFullTitle: TextView
    private lateinit var txtFullArtist: TextView
    private lateinit var seekBarTime: SeekBar
    private lateinit var txtCurrentTime: TextView
    private lateinit var txtRemainingTime: TextView
    private lateinit var btnFullPlayPause: ImageButton
    private lateinit var seekBarVolume: SeekBar
    private lateinit var fxSheetLayout: LinearLayout
    private lateinit var fxDynamicContainer: LinearLayout

    private var songList = ArrayList<Song>()
    private var suggestionList = ArrayList<String>()
    private var mediaPlayer: MediaPlayer? = null
    private var webPlayer: BackgroundWebView? = null
    private lateinit var audioManager: AudioManager
    private lateinit var fxManager: SoundEffectsManager

    private var isHighQuality = true
    private var isOnlinePlaying = false
    private var isPlayingNow = false
    private var isUserSeeking = false
    private var currentIndex = 0
    private var touchStartY = 0f
    private var activeFxTab = "Tune"
    private val uiHandler = Handler(Looper.getMainLooper())
    private var suggestRunnable: Runnable? = null
    private val eqBars = ArrayList<View>()

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        fxManager = SoundEffectsManager(this)

        homeScrollView = findViewById(R.id.homeScrollView)
        listPageContainer = findViewById(R.id.listPageContainer)
        recentSection = findViewById(R.id.recentSection)
        recentContainer = findViewById(R.id.recentContainer)
        mixesContainer = findViewById(R.id.mixesContainer)
        trendingContainer = findViewById(R.id.trendingContainer)
        songListView = findViewById(R.id.songListView)
        suggestionListView = findViewById(R.id.suggestionListView)
        searchBarContainer = findViewById(R.id.searchBarContainer)
        currentSongTitle = findViewById(R.id.currentSongTitle)
        currentSongArtist = findViewById(R.id.currentSongArtist)
        txtSectionTitle = findViewById(R.id.txtSectionTitle)
        imgMiniArt = findViewById(R.id.imgMiniArt)
        btnPlayPause = findViewById(R.id.btnPlayPause)
        edtSearch = findViewById(R.id.edtSearch)
        loadingBar = findViewById(R.id.loadingBar)
        txtHqDot = findViewById(R.id.txtHqDot)
        txtHqLabel = findViewById(R.id.txtHqLabel)
        navHome = findViewById(R.id.navHome)
        navLibrary = findViewById(R.id.navLibrary)
        fullPlayerLayout = findViewById(R.id.fullPlayerLayout)
        imgFullArt = findViewById(R.id.imgFullArt)
        txtFullTitle = findViewById(R.id.txtFullTitle)
        txtFullArtist = findViewById(R.id.txtFullArtist)
        seekBarTime = findViewById(R.id.seekBarTime)
        txtCurrentTime = findViewById(R.id.txtCurrentTime)
        txtRemainingTime = findViewById(R.id.txtRemainingTime)
        btnFullPlayPause = findViewById(R.id.btnFullPlayPause)
        seekBarVolume = findViewById(R.id.seekBarVolume)
        fxSheetLayout = findViewById(R.id.fxSheetLayout)
        fxDynamicContainer = findViewById(R.id.fxDynamicContainer)

        currentSongTitle.ellipsize = TextUtils.TruncateAt.MARQUEE; currentSongTitle.isSelected = true
        txtFullTitle.ellipsize = TextUtils.TruncateAt.MARQUEE; txtFullTitle.isSelected = true
        setupMiniEqualizerBars()

        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        findViewById<TextView>(R.id.txtGreeting).text = when { hour < 12 -> "Good morning"; hour < 17 -> "Good afternoon"; else -> "Good evening" }

        val prefs = getSharedPreferences("MIHIX_PREFS", Context.MODE_PRIVATE)
        isHighQuality = prefs.getBoolean("HQ_AUDIO", true)
        updateHqUi()

        setupSearchAndSuggestions()
        setupFullPlayerControls()
        setupSoundEffectsStudio()

        findViewById<LinearLayout>(R.id.btnHqToggle).setOnClickListener { v ->
            animateBounce(v)
            isHighQuality = !isHighQuality
            prefs.edit().putBoolean("HQ_AUDIO", isHighQuality).apply()
            updateHqUi()
            if (isOnlinePlaying) {
                val q = if (isHighQuality) "'hd720', 'hd1080'" else "'small', 'medium'"
                webPlayer?.evaluateJavascript("var p=document.getElementById('movie_player');if(p&&p.setPlaybackQualityRange)p.setPlaybackQualityRange($q);", null)
            }
            Toast.makeText(this, if (isHighQuality) "HQ Audio ON" else "HQ Audio OFF", Toast.LENGTH_SHORT).show()
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 102)
        }

        setupMobileWebPlayer()
        loadHomeDashboard()
        startProgressUpdater()

        navHome.setOnClickListener { animateBounce(it); showHomeTab() }
        navLibrary.setOnClickListener { animateBounce(it); showLibraryTab() }
        songListView.setOnItemClickListener { _, _, pos, _ -> currentIndex = pos; playSong(currentIndex) }
        btnPlayPause.setOnClickListener { animateBounce(it); togglePlayPause() }
        btnFullPlayPause.setOnClickListener { animateBounce(it); togglePlayPause() }
        findViewById<ImageButton>(R.id.btnNext).setOnClickListener { animateBounce(it); playNextSong() }
        findViewById<ImageButton>(R.id.btnFullNext).setOnClickListener { animateBounce(it); playNextSong() }
        findViewById<ImageButton>(R.id.btnFullPrev).setOnClickListener {
            animateBounce(it)
            if (songList.isNotEmpty()) { currentIndex = if (currentIndex - 1 < 0) songList.size - 1 else currentIndex - 1; playSong(currentIndex) }
        }
    }

    private fun setupSoundEffectsStudio() {
        val btnOpenFx = findViewById<TextView>(R.id.btnOpenFx)
        val btnCloseFx = findViewById<LinearLayout>(R.id.btnCloseFx)
        val switchMaster = findViewById<Switch>(R.id.switchMasterFx)
        val btnReset = findViewById<TextView>(R.id.btnResetFx)
        val presetsContainer = findViewById<LinearLayout>(R.id.fxPresetsContainer)
        val tab8D = findViewById<TextView>(R.id.tab8D)
        val tabTune = findViewById<TextView>(R.id.tabTune)
        val tabEq = findViewById<TextView>(R.id.tabEq)

        switchMaster.isChecked = fxManager.fxEnabled
        switchMaster.setOnCheckedChangeListener { _, checked ->
            fxManager.fxEnabled = checked
            reapplyCurrentFx()
        }

        btnReset.setOnClickListener {
            fxManager.resetToFlat()
            findViewById<TextView>(R.id.txtFxSubtitle).text = "Flat"
            renderFxTab()
            reapplyCurrentFx()
        }

        btnOpenFx.setOnClickListener {
            animateBounce(it)
            fxSheetLayout.translationY = resources.displayMetrics.heightPixels.toFloat()
            fxSheetLayout.visibility = View.VISIBLE
            fxSheetLayout.animate().translationY(0f).setDuration(300).setInterpolator(DecelerateInterpolator()).start()
            renderFxTab()
        }

        btnCloseFx.setOnClickListener {
            fxSheetLayout.animate().translationY(resources.displayMetrics.heightPixels.toFloat()).setDuration(250)
                .withEndAction { fxSheetLayout.visibility = View.GONE }.start()
        }

        val presets = listOf("Flat", "Bass boost", "Slowed + reverb", "Nightcore", "Lo-fi", "Concert hall", "8D")
        val dp = resources.displayMetrics.density
        presets.forEach { name ->
            val pill = TextView(this).apply {
                text = name; setTextColor(Color.WHITE); textSize = 13f
                setPadding((14 * dp).toInt(), (8 * dp).toInt(), (14 * dp).toInt(), (8 * dp).toInt())
                background = GradientDrawable().apply { setColor(Color.parseColor("#2A2A2A")); cornerRadius = 20 * dp }
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = (8 * dp).toInt() }
                setOnClickListener {
                    animateBounce(this)
                    fxManager.applyPreset(name)
                    switchMaster.isChecked = true
                    findViewById<TextView>(R.id.txtFxSubtitle).text = name
                    if (name == "8D") activeFxTab = "8D"
                    updateFxTabsUi(tab8D, tabTune, tabEq)
                    renderFxTab()
                    reapplyCurrentFx()
                }
            }
            presetsContainer.addView(pill)
        }

        tab8D.setOnClickListener { activeFxTab = "8D"; updateFxTabsUi(tab8D, tabTune, tabEq); renderFxTab() }
        tabTune.setOnClickListener { activeFxTab = "Tune"; updateFxTabsUi(tab8D, tabTune, tabEq); renderFxTab() }
        tabEq.setOnClickListener { activeFxTab = "Equalizer"; updateFxTabsUi(tab8D, tabTune, tabEq); renderFxTab() }
    }

    private fun updateFxTabsUi(t8d: TextView, tTune: TextView, tEq: TextView) {
        listOf(t8d to "8D", tTune to "Tune", tEq to "Equalizer").forEach { (tv, name) ->
            if (activeFxTab == name) {
                tv.setBackgroundColor(Color.parseColor("#3A3A3A")); tv.setTextColor(Color.WHITE)
            } else {
                tv.setBackgroundColor(Color.TRANSPARENT); tv.setTextColor(Color.parseColor("#AAAAAA"))
            }
        }
    }

    private fun renderFxTab() {
        fxDynamicContainer.removeAllViews()
        val dp = resources.displayMetrics.density
        when (activeFxTab) {
            "Tune" -> {
                addFxSlider("Slowed / sped up", 50, 150, (fxManager.speed * 100).toInt(), { "${it / 100f}x" }) {
                    fxManager.speed = it / 100f; fxManager.pitch = it / 100f; reapplyCurrentFx()
                }
                addFxSlider("Speed (same pitch)", 60, 140, (fxManager.speed * 100).toInt(), { "${it / 100f}x" }) {
                    fxManager.speed = it / 100f; reapplyCurrentFx()
                }
                addFxSlider("Pitch", 60, 140, (fxManager.pitch * 100).toInt(), { "${((it - 100) / 5)} semitones" }) {
                    fxManager.pitch = it / 100f; reapplyCurrentFx()
                }
                addFxSlider("Reverb", 0, 100, fxManager.reverbLevel, { "$it%" }) {
                    fxManager.reverbLevel = it; reapplyCurrentFx()
                }
                addFxSlider("Bass boost", 0, 100, fxManager.bassLevel, { "+${it / 8} dB" }) {
                    fxManager.bassLevel = it; reapplyCurrentFx()
                }
                addFxSlider("Drive", 0, 100, fxManager.driveLevel, { "$it%" }) {
                    fxManager.driveLevel = it; reapplyCurrentFx()
                }
                addFxSlider("Stereo width", 0, 100, fxManager.stereoWidth, { "$it%" }) {
                    fxManager.stereoWidth = it; reapplyCurrentFx()
                }
            }
            "8D" -> {
                val info = TextView(this).apply {
                    text = "🎧 Made for headphones. Toggle 8D Surround rotation below:"
                    setTextColor(Color.parseColor("#CCCCCC")); textSize = 13f; gravity = Gravity.CENTER
                    setPadding(0, (12 * dp).toInt(), 0, (16 * dp).toInt())
                }
                val toggle8D = Switch(this).apply {
                    text = "8D Surround Audio   "; setTextColor(Color.WHITE); textSize = 15f
                    isChecked = fxManager.is8DEnabled
                    setOnCheckedChangeListener { _, checked -> fxManager.is8DEnabled = checked; reapplyCurrentFx() }
                }
                fxDynamicContainer.addView(info); fxDynamicContainer.addView(toggle8D)
                addFxSlider("Speed of the turn", 2, 20, fxManager.turnSpeedSec, { "$it s a turn" }) {
                    fxManager.turnSpeedSec = it
                }
            }
            "Equalizer" -> {
                val freqs = listOf("60Hz", "230Hz", "910Hz", "3.6kHz", "14kHz")
                val bands = fxManager.eqBands
                freqs.forEachIndexed { idx, label ->
                    val cur = bands.getOrElse(idx) { 0 } + 10
                    addFxSlider("Band $label", 0, 20, cur, { "${it - 10} dB" }) { v ->
                        val arr = fxManager.eqBands.copyOf(5)
                        arr[idx] = v - 10
                        fxManager.eqBands = arr
                        reapplyCurrentFx()
                    }
                }
            }
        }
    }

    private fun addFxSlider(label: String, min: Int, max: Int, current: Int, formatVal: (Int) -> String, onChange: (Int) -> Unit) {
        val dp = resources.displayMetrics.density
        val row = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, (6 * dp).toInt(), 0, (10 * dp).toInt()) }
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val tvTitle = TextView(this).apply { text = label; setTextColor(Color.WHITE); textSize = 14f; layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) }
        val tvVal = TextView(this).apply { text = formatVal(current); setTextColor(Color.parseColor("#FF7043")); textSize = 13f }
        top.addView(tvTitle); top.addView(tvVal)

        val sb = SeekBar(this).apply {
            this.max = max - min
            progress = (current - min).coerceIn(0, max - min)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                    val actual = p + min
                    tvVal.text = formatVal(actual)
                    if (fromUser) {
                        findViewById<TextView>(R.id.txtFxSubtitle).text = "Custom"
                        onChange(actual)
                    }
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }
        row.addView(top); row.addView(sb)
        fxDynamicContainer.addView(row)
    }

    private fun reapplyCurrentFx() {
        if (!isOnlinePlaying && mediaPlayer != null) {
            fxManager.applyToOffline(mediaPlayer!!)
        } else if (isOnlinePlaying) {
            fxManager.applyToOnline(webPlayer)
        }
    }

    private fun setupMiniEqualizerBars() {
        val miniBar = findViewById<LinearLayout>(R.id.miniPlayerBar)
        val dp = resources.displayMetrics.density
        val eqContainer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.BOTTOM
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, (20 * dp).toInt()).apply { marginEnd = (8 * dp).toInt() }
        }
        for (i in 0 until 3) {
            val bar = View(this).apply {
                setBackgroundColor(Color.parseColor("#FF7043"))
                layoutParams = LinearLayout.LayoutParams((3 * dp).toInt(), (18 * dp).toInt()).apply { marginEnd = (2.5f * dp).toInt() }
                pivotY = 18 * dp; scaleY = 0.2f
            }
            eqBars.add(bar); eqContainer.addView(bar)
        }
        miniBar.addView(eqContainer, 2)
    }

    private fun animateBounce(view: View) {
        view.scaleX = 0.88f; view.scaleY = 0.88f
        view.animate().scaleX(1f).scaleY(1f).setDuration(220).setInterpolator(OvershootInterpolator(2f)).start()
    }

    private fun animateAlbumArtState(isPlaying: Boolean) {
        val targetScale = if (isPlaying) 1.0f else 0.90f
        imgFullArt.animate().scaleX(targetScale).scaleY(targetScale).setDuration(300).setInterpolator(DecelerateInterpolator()).start()
    }

    private fun animateArtworkTransition() {
        imgFullArt.alpha = 0.4f; imgFullArt.translationX = 60f
        imgFullArt.animate().alpha(1f).translationX(0f).setDuration(280).setInterpolator(DecelerateInterpolator()).start()
    }

    private fun showFullPlayerAnimated() {
        val m = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        seekBarVolume.max = 100; seekBarVolume.progress = (audioManager.getStreamVolume(AudioManager.STREAM_MUSIC) * 100) / m
        fullPlayerLayout.translationY = resources.displayMetrics.heightPixels.toFloat()
        fullPlayerLayout.visibility = View.VISIBLE
        fullPlayerLayout.animate().translationY(0f).setDuration(320).setInterpolator(DecelerateInterpolator()).start()
    }

    private fun hideFullPlayerAnimated() {
        fullPlayerLayout.animate().translationY(resources.displayMetrics.heightPixels.toFloat()).setDuration(260)
            .setInterpolator(DecelerateInterpolator()).withEndAction { fullPlayerLayout.visibility = View.GONE }.start()
    }

    private fun showHomeTab() {
        if (homeScrollView.visibility != View.VISIBLE) {
            homeScrollView.alpha = 0f; homeScrollView.visibility = View.VISIBLE; homeScrollView.animate().alpha(1f).setDuration(220).start()
        }
        listPageContainer.visibility = View.GONE
        navHome.setTextColor(Color.parseColor("#FF7043")); navHome.setTypeface(null, Typeface.BOLD)
        navLibrary.setTextColor(Color.parseColor("#CCCCCC")); navLibrary.setTypeface(null, Typeface.NORMAL)
        refreshRecentRow()
    }

    private fun showLibraryTab() {
        homeScrollView.visibility = View.GONE
        listPageContainer.alpha = 0f; listPageContainer.visibility = View.VISIBLE; listPageContainer.animate().alpha(1f).setDuration(220).start()
        navLibrary.setTextColor(Color.parseColor("#FF7043")); navLibrary.setTypeface(null, Typeface.BOLD)
        navHome.setTextColor(Color.parseColor("#CCCCCC")); navHome.setTypeface(null, Typeface.NORMAL)
        checkPermissionAndLoadOffline()
    }

    private fun loadHomeDashboard() {
        refreshRecentRow()
        val lastTaste = getSharedPreferences("MIHIX_PREFS", Context.MODE_PRIVATE).getString("LAST_TASTE", "") ?: ""
        val mixQuery = if (lastTaste.isNotEmpty()) "$lastTaste mix" else "Sinhala hit songs"

        fetchYouTubeList(mixQuery, 5) { mixes ->
            mixesContainer.removeAllViews()
            mixes.forEach { song ->
                val row = LayoutInflater.from(this).inflate(R.layout.item_song, mixesContainer, false)
                row.findViewById<TextView>(R.id.txtSongTitle).text = song.title
                row.findViewById<TextView>(R.id.txtSongArtist).text = song.artist
                loadOnlineThumb(song.thumbUrl, row.findViewById(R.id.imgSongArt))
                row.setOnClickListener { animateBounce(it); songList = ArrayList(mixes); currentIndex = mixes.indexOf(song); playSong(currentIndex) }
                mixesContainer.addView(row)
            }
        }
        fetchYouTubeList("Trending Sinhala & English songs 2026", 10) { trending ->
            trendingContainer.removeAllViews()
            trending.forEach { song -> trendingContainer.addView(createHorizontalCard(song, trending)) }
        }
    }

    private fun refreshRecentRow() {
        val recents = getRecentSongs()
        if (recents.isEmpty()) { recentSection.visibility = View.GONE; return }
        recentSection.visibility = View.VISIBLE; recentContainer.removeAllViews()
        recents.forEach { song -> recentContainer.addView(createHorizontalCard(song, recents)) }
    }

    private fun createHorizontalCard(song: Song, queue: List<Song>): View {
        val dp = resources.displayMetrics.density
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams((145 * dp).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = (12 * dp).toInt() }
        }
        val img = ImageView(this).apply {
            layoutParams = LinearLayout.LayoutParams((145 * dp).toInt(), (145 * dp).toInt())
            scaleType = ImageView.ScaleType.CENTER_CROP; setBackgroundColor(Color.parseColor("#222222"))
        }
        loadOnlineThumb(song.thumbUrl, img)
        val title = TextView(this).apply { text = song.title; setTextColor(Color.WHITE); textSize = 13f; setTypeface(null, Typeface.BOLD); maxLines = 1; ellipsize = TextUtils.TruncateAt.END; setPadding(0, (6 * dp).toInt(), 0, 0) }
        val artist = TextView(this).apply { text = song.artist; setTextColor(Color.parseColor("#AAAAAA")); textSize = 11f; maxLines = 1; ellipsize = TextUtils.TruncateAt.END }
        card.addView(img); card.addView(title); card.addView(artist)
        card.setOnClickListener { animateBounce(it); songList = ArrayList(queue); currentIndex = queue.indexOf(song).coerceAtLeast(0); playSong(currentIndex) }
        return card
    }

    private fun fetchYouTubeList(query: String, limit: Int, onResult: (List<Song>) -> Unit) {
        thread {
            try {
                val conn = (URL("https://www.youtube.com/youtubei/v1/search?prettyPrint=false").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"; setRequestProperty("Content-Type", "application/json"); setRequestProperty("User-Agent", "Mozilla/5.0"); doOutput = true
                }
                val payload = JSONObject().put("context", JSONObject().put("client", JSONObject().put("clientName", "WEB").put("clientVersion", "2.20250101.00.00"))).put("query", query)
                OutputStreamWriter(conn.outputStream).use { it.write(payload.toString()) }
                val results = ArrayList<Song>()
                extractVideos(JSONObject(conn.inputStream.bufferedReader().readText()), results)
                runOnUiThread { onResult(results.take(limit)) }
            } catch (_: Exception) {}
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupFullPlayerControls() {
        seekBarVolume.max = 100
        val initMax = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        seekBarVolume.progress = (audioManager.getStreamVolume(AudioManager.STREAM_MUSIC) * 100) / initMax

        findViewById<LinearLayout>(R.id.miniPlayerBar).setOnClickListener { if (songList.isNotEmpty()) showFullPlayerAnimated() }
        findViewById<LinearLayout>(R.id.btnMinimizePlayer).setOnClickListener { hideFullPlayerAnimated() }

        imgFullArt.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> { touchStartY = event.rawY; true }
                MotionEvent.ACTION_MOVE -> { fullPlayerLayout.translationY = (event.rawY - touchStartY).coerceAtLeast(0f); true }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (event.rawY - touchStartY > 220f) hideFullPlayerAnimated()
                    else fullPlayerLayout.animate().translationY(0f).setDuration(200).start()
                    true
                }
                else -> false
            }
        }

        seekBarVolume.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, percent: Int, fromUser: Boolean) {
                if (fromUser) {
                    val maxSys = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, (percent * maxSys) / 100, 0)
                    val volFloat = percent / 100.0f
                    if (isOnlinePlaying) webPlayer?.evaluateJavascript("var v=document.querySelector('video');if(v){v.muted=false;v.volume=$volFloat;}", null)
                    else mediaPlayer?.setVolume(volFloat, volFloat)
                }
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })

        seekBarTime.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, sec: Int, fromUser: Boolean) {
                if (fromUser && sb != null) {
                    txtCurrentTime.text = String.format("%d:%02d", sec / 60, sec % 60)
                    val rem = (sb.max - sec).coerceAtLeast(0)
                    txtRemainingTime.text = String.format("-%d:%02d", rem / 60, rem % 60)
                }
            }
            override fun onStartTrackingTouch(sb: SeekBar?) { isUserSeeking = true }
            override fun onStopTrackingTouch(sb: SeekBar?) {
                val sec = sb?.progress ?: 0
                if (isOnlinePlaying) webPlayer?.evaluateJavascript("(function(){var p=document.getElementById('movie_player');if(p&&p.seekTo)p.seekTo($sec,true);var v=document.querySelector('video');if(v){v.currentTime=$sec;v.play();}})();", null)
                else mediaPlayer?.seekTo(sec * 1000)
                uiHandler.postDelayed({ isUserSeeking = false }, 1200)
            }
        })
    }

    private fun setupSearchAndSuggestions() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        findViewById<TextView>(R.id.btnOpenSearch).setOnClickListener {
            animateBounce(it); searchBarContainer.alpha = 0f; searchBarContainer.visibility = View.VISIBLE; searchBarContainer.animate().alpha(1f).setDuration(220).start()
            edtSearch.requestFocus(); imm.showSoftInput(edtSearch, InputMethodManager.SHOW_IMPLICIT)
        }
        findViewById<TextView>(R.id.btnCloseSearch).setOnClickListener {
            searchBarContainer.visibility = View.GONE; suggestionListView.visibility = View.GONE; imm.hideSoftInputFromWindow(edtSearch.windowToken, 0)
        }
        findViewById<TextView>(R.id.btnSearch).setOnClickListener {
            val q = edtSearch.text.toString().trim()
            if (q.isNotEmpty()) { suggestionListView.visibility = View.GONE; imm.hideSoftInputFromWindow(edtSearch.windowToken, 0); searchYouTubeDirect(q) }
        }
        edtSearch.setOnEditorActionListener { _, id, _ ->
            if (id == EditorInfo.IME_ACTION_SEARCH) {
                val q = edtSearch.text.toString().trim()
                if (q.isNotEmpty()) { suggestionListView.visibility = View.GONE; imm.hideSoftInputFromWindow(edtSearch.windowToken, 0); searchYouTubeDirect(q) }
                true
                 } else false
        }
        edtSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                suggestRunnable?.let { uiHandler.removeCallbacks(it) }
                val text = s?.toString()?.trim() ?: ""
                if (text.length < 2) { suggestionListView.visibility = View.GONE; return }
                suggestRunnable = Runnable { fetchSuggestions(text) }
                uiHandler.postDelayed(suggestRunnable!!, 250)
            }
            override fun afterTextChanged(s: Editable?) {}
        })
        suggestionListView.setOnItemClickListener { _, _, pos, _ ->
            val picked = suggestionList[pos]; edtSearch.setText(picked); suggestionListView.visibility = View.GONE
            imm.hideSoftInputFromWindow(edtSearch.windowToken, 0); searchYouTubeDirect(picked)
        }
    }

    private fun fetchSuggestions(query: String) {
        thread {
            try {
                val encoded = URLEncoder.encode(query, "UTF-8")
                val conn = (URL("https://suggestqueries.google.com/complete/search?client=firefox&ds=yt&q=$encoded").openConnection() as HttpURLConnection).apply { setRequestProperty("User-Agent", "Mozilla/5.0") }
                val arr = JSONArray(conn.inputStream.bufferedReader().readText()).getJSONArray(1)
                val items = ArrayList<String>()
                for (i in 0 until arr.length().coerceAtMost(6)) items.add(arr.getString(i))
                runOnUiThread {
                    if (items.isNotEmpty() && searchBarContainer.visibility == View.VISIBLE) {
                        suggestionList.clear(); suggestionList.addAll(items)
                        suggestionListView.adapter = object : BaseAdapter() {
                            override fun getCount() = suggestionList.size
                            override fun getItem(p: Int) = suggestionList[p]
                            override fun getItemId(p: Int) = p.toLong()
                            override fun getView(p: Int, cv: View?, parent: ViewGroup): View = TextView(this@MainActivity).apply { text = "🔍  ${suggestionList[p]}"; setTextColor(Color.WHITE); textSize = 14f; setPadding(36, 24, 36, 24) }
                        }
                        suggestionListView.visibility = View.VISIBLE
                    } else suggestionListView.visibility = View.GONE
                }
            } catch (_: Exception) {}
        }
    }

    private fun startProgressUpdater() {
        uiHandler.postDelayed(object : Runnable {
            override fun run() {
                val activePlaying = (!isOnlinePlaying && mediaPlayer?.isPlaying == true) || (isOnlinePlaying && isPlayingNow)
                eqBars.forEach { bar -> bar.animate().scaleY(if (activePlaying) (0.25f + Random.nextFloat() * 0.75f) else 0.15f).setDuration(350).start() }

                if (!isUserSeeking) {
                    if (!isOnlinePlaying && mediaPlayer?.isPlaying == true) {
                        val cur = (mediaPlayer?.currentPosition ?: 0) / 1000; val dur = (mediaPlayer?.duration ?: 0) / 1000
                        if (dur > 0) updateTimeUi(cur, dur)
                    } else if (isOnlinePlaying && isPlayingNow) {
                        webPlayer?.evaluateJavascript("(function(){var p=document.getElementById('movie_player');if(p&&p.getCurrentTime&&p.getDuration){return Math.floor(p.getCurrentTime())+':'+Math.floor(p.getDuration());}var v=document.querySelector('video');return v&&v.duration?Math.floor(v.currentTime)+':'+Math.floor(v.duration):'';})();") { res ->
                            val clean = res?.replace("\"", "") ?: ""
                            if (clean.contains(":")) {
                                val p = clean.split(":"); val cur = p[0].toIntOrNull() ?: 0; val dur = p[1].toIntOrNull() ?: 0
                                if (dur > 0) updateTimeUi(cur, dur)
                            }
                        }
                    }
                }
                uiHandler.postDelayed(this, 450)
            }
        }, 450)
    }

    private fun updateTimeUi(cur: Int, dur: Int) {
        seekBarTime.max = dur; seekBarTime.progress = cur
        txtCurrentTime.text = String.format("%d:%02d", cur / 60, cur % 60)
        val rem = (dur - cur).coerceAtLeast(0)
        txtRemainingTime.text = String.format("-%d:%02d", rem / 60, rem % 60)
    }

    private fun togglePlayPause() {
        if (songList.isEmpty()) return
        if (isOnlinePlaying) {
            if (isPlayingNow) {
                webPlayer?.evaluateJavascript("var p=document.getElementById('movie_player');if(p&&p.pauseVideo)p.pauseVideo();document.querySelectorAll('video').forEach(v => v.pause());", null)
                isPlayingNow = false; setPlayIcons(false)
            } else {
                webPlayer?.evaluateJavascript("var p=document.getElementById('movie_player');if(p&&p.playVideo)p.playVideo();document.querySelectorAll('video').forEach(v => { v.muted=false; v.play(); });", null)
                isPlayingNow = true; setPlayIcons(true)
            }
        } else {
            if (mediaPlayer == null) playSong(currentIndex)
            else if (mediaPlayer?.isPlaying == true) { mediaPlayer?.pause(); setPlayIcons(false) }
            else { mediaPlayer?.start(); setPlayIcons(true) }
        }
    }

    private fun setPlayIcons(playing: Boolean) {
        val icon = if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
        btnPlayPause.setImageResource(icon); btnFullPlayPause.setImageResource(icon)
        animateAlbumArtState(playing)
    }

    private fun playNextSong() {
        if (songList.isNotEmpty()) { currentIndex = (currentIndex + 1) % songList.size; playSong(currentIndex) }
    }

    override fun onBackPressed() {
        if (fxSheetLayout.visibility == View.VISIBLE) fxSheetLayout.visibility = View.GONE
        else if (fullPlayerLayout.visibility == View.VISIBLE) hideFullPlayerAnimated()
        else if (searchBarContainer.visibility == View.VISIBLE) { searchBarContainer.visibility = View.GONE; suggestionListView.visibility = View.GONE }
        else if (listPageContainer.visibility == View.VISIBLE) showHomeTab()
        else super.onBackPressed()
    }

    private fun updateHqUi() {
        val color = Color.parseColor(if (isHighQuality) "#FF7043" else "#888888")
        txtHqDot.setTextColor(color); txtHqLabel.setTextColor(color)
        txtHqLabel.text = if (isHighQuality) "HQ ON" else "HQ OFF"
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupMobileWebPlayer() {
        webPlayer = BackgroundWebView(this).apply {
            alpha = 0.01f; settings.javaScriptEnabled = true; settings.mediaPlaybackRequiresUserGesture = false
            settings.domStorageEnabled = true; settings.cacheMode = WebSettings.LOAD_DEFAULT
            settings.userAgentString = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
            webChromeClient = WebChromeClient()
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    if (url != null && url.contains("watch?v=")) {
                        val qRange = if (isHighQuality) "'hd720', 'hd1080'" else "'small', 'medium'"
                        view?.evaluateJavascript("(function(){Object.defineProperty(document,'hidden',{get:function(){return false;}});Object.defineProperty(document,'visibilityState',{get:function(){return 'visible';}});document.addEventListener('visibilitychange',function(e){e.stopImmediatePropagation();},true);var a=0,t=setInterval(function(){a++;var p=document.getElementById('movie_player');if(p&&p.setPlaybackQualityRange)p.setPlaybackQualityRange($qRange);var v=document.querySelector('video');if(v){v.muted=false;if(v.paused)v.play();}var u=document.querySelector('.ytp-unmute');if(u)u.click();if(a>15)clearInterval(t);},400);})();", null)
                        // Automatically apply saved Sound Effects to every new online song
                        uiHandler.postDelayed({ fxManager.applyToOnline(view) }, 1800)
                        uiHandler.postDelayed({ fxManager.applyToOnline(view) }, 3500)
                    }
                }
            }
        }
        addContentView(webPlayer, ViewGroup.LayoutParams(320, 180))
    }

    private fun checkPermissionAndLoadOffline() {
        txtSectionTitle.text = "My Local Library"
        val perm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE
        if (checkSelfPermission(perm) != PackageManager.PERMISSION_GRANTED) requestPermissions(arrayOf(perm), 101) else loadSongsFromStorage()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 101 && grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) loadSongsFromStorage()
    }

    private fun loadSongsFromStorage() {
        songList.clear()
        val cursor = contentResolver.query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, null, "${MediaStore.Audio.Media.IS_MUSIC} != 0", null, "${MediaStore.Audio.Media.DATE_ADDED} DESC")
        cursor?.use {
            val tCol = it.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE); val aCol = it.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val dCol = it.getColumnIndexOrThrow(MediaStore.Audio.Media.DATA); val alCol = it.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
            while (it.moveToNext()) songList.add(Song(it.getString(tCol) ?: "Unknown", it.getString(aCol) ?: "Unknown", it.getString(dCol), it.getLong(alCol)))
        }
        updateListView()
    }

    private fun searchYouTubeDirect(query: String) {
        homeScrollView.visibility = View.GONE; listPageContainer.visibility = View.VISIBLE; txtSectionTitle.text = "Results: $query"
        loadingBar.visibility = View.VISIBLE; songList.clear(); updateListView()
        fetchYouTubeList("$query song", 25) { results -> loadingBar.visibility = View.GONE; songList.clear(); songList.addAll(results); updateListView() }
    }

    private fun updateListView() {
        songListView.adapter = object : BaseAdapter() {
            override fun getCount(): Int = songList.size
            override fun getItem(p: Int): Any = songList[p]
            override fun getItemId(p: Int): Long = p.toLong()
            override fun getView(p: Int, cv: View?, parent: ViewGroup): View {
                val v = cv ?: LayoutInflater.from(this@MainActivity).inflate(R.layout.item_song, parent, false)
                val s = songList[p]
                v.findViewById<TextView>(R.id.txtSongTitle).text = s.title; v.findViewById<TextView>(R.id.txtSongArtist).text = s.artist
                val img = v.findViewById<ImageView>(R.id.imgSongArt); img.setImageResource(android.R.drawable.ic_media_play)
                if (!s.isOnline) getLocalAlbumArt(s)?.let { img.setImageBitmap(it) } else loadOnlineThumb(s.thumbUrl, img)
                return v
            }
        }
    }

    private fun playSong(index: Int) {
        val song = songList[index]
        currentSongTitle.text = song.title; currentSongArtist.text = song.artist
        txtFullTitle.text = song.title; txtFullArtist.text = song.artist
        seekBarTime.progress = 0; txtCurrentTime.text = "0:00"; txtRemainingTime.text = "-0:00"
        animateArtworkTransition()

        val intent = Intent(this, MusicService::class.java).putExtra("TITLE", song.title).putExtra("ARTIST", song.artist)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(intent) else startService(intent)

        if (!song.isOnline) {
            isOnlinePlaying = false; webPlayer?.loadUrl("about:blank"); mediaPlayer?.release()
            mediaPlayer = MediaPlayer().apply {
                setDataSource(song.pathOrId); prepare(); start()
                // Auto-apply saved Sound Effects (Slowed, Speed, Pitch, Bass, Reverb, 8D, EQ)
                fxManager.applyToOffline(this)
                setOnCompletionListener { playNextSong() }
            }
            setPlayIcons(true)
            val art = getLocalAlbumArt(song)
            imgMiniArt.setImageBitmap(art); imgFullArt.setImageBitmap(art); animateAmbientBackground(fullPlayerLayout, art)
            if (art == null) { imgMiniArt.setImageResource(android.R.drawable.ic_media_play); imgFullArt.setImageResource(android.R.drawable.ic_media_play) }
        } else {
            saveRecentSong(song)
            if (homeScrollView.visibility == View.VISIBLE) refreshRecentRow()
            isOnlinePlaying = true; isPlayingNow = true; mediaPlayer?.release(); mediaPlayer = null
            loadOnlineThumb(song.thumbUrl, imgMiniArt)
            loadOnlineThumb(song.thumbUrl, imgFullArt) { bmp -> animateAmbientBackground(fullPlayerLayout, bmp) }
            setPlayIcons(true); webPlayer?.loadUrl("https://m.youtube.com/watch?v=${song.pathOrId}")
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        uiHandler.removeCallbacksAndMessages(null)
        stopService(Intent(this, MusicService::class.java))
        fxManager.release(); mediaPlayer?.release(); webPlayer?.destroy()
    }
}
