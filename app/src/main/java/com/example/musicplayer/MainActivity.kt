package com.example.musicplayer

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Build
import android.os.Bundle
import android.os.CountDownTimer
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
    private lateinit var infiniteFeedContainer: LinearLayout
    private lateinit var infiniteLoadingBar: ProgressBar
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
    private lateinit var settingsOverlay: LinearLayout
    private lateinit var txtSleepBadge: TextView

    private var songList = ArrayList<Song>()
    private var infiniteFeedSongs = ArrayList<Song>()
    private var suggestionList = ArrayList<String>()
    private var mediaPlayer: MediaPlayer? = null
    private var webPlayer: BackgroundWebView? = null
    private lateinit var audioManager: AudioManager
    private lateinit var fxManager: SoundEffectsManager

    private var isHighQuality = true
    private var isOnlinePlaying = false
    private var isPlayingNow = false
    private var isUserSeeking = false
    private var isLoadingMoreFeed = false
    private var infinitePageIndex = 0
    private var currentIndex = 0
    private var touchStartY = 0f
    private var sleepTimer: CountDownTimer? = null
    private val uiHandler = Handler(Looper.getMainLooper())
    private var suggestRunnable: Runnable? = null
    private val eqBars = ArrayList<View>()

    private val infiniteTopics = listOf(
        "Sinhala love songs hits", "English top pop hits 2026", "Sinhala acoustic cover songs",
        "Bollywood romantic hits", "Chill lo-fi beats music", "Sinhala rap & hip hop", "Classic English hits"
    )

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
        infiniteFeedContainer = findViewById(R.id.infiniteFeedContainer)
        infiniteLoadingBar = findViewById(R.id.infiniteLoadingBar)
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
        settingsOverlay = findViewById(R.id.settingsOverlay)
        txtSleepBadge = findViewById(R.id.txtSleepBadge)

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
        setupSettingsAndSleepMode()
        setupInfiniteScrollListener()

        findViewById<LinearLayout>(R.id.btnHqToggle).setOnClickListener { v ->
            animateBounce(v)
            isHighQuality = !isHighQuality
            prefs.edit().putBoolean("HQ_AUDIO", isHighQuality).apply()
            updateHqUi()
            if (isOnlinePlaying) {
                val q = if (isHighQuality) "'hd720', 'hd1080'" else "'small', 'medium'"
                webPlayer?.evaluateJavascript("try{var p=document.getElementById('movie_player');if(p&&p.setPlaybackQualityRange)p.setPlaybackQualityRange($q);}catch(e){}", null)
            }
            Toast.makeText(this, if (isHighQuality) "HQ Audio ON" else "HQ Audio OFF", Toast.LENGTH_SHORT).show()
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 102)
        }

        setupMobileWebPlayer()
        loadHomeDashboardInstant()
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

    // SETTINGS OVERLAY: SLEEP MODE TIMER & COPYRIGHTS
    private fun setupSettingsAndSleepMode() {
        val btnOpenSettings = findViewById<TextView>(R.id.btnOpenSettings)
        val btnCloseSettings = findViewById<TextView>(R.id.btnCloseSettings)
        val tabSleep = findViewById<TextView>(R.id.tabSleepMode)
        val tabCopy = findViewById<TextView>(R.id.tabCopyrights)
        val sleepContent = findViewById<LinearLayout>(R.id.sleepModeContent)
        val copyContent = findViewById<LinearLayout>(R.id.copyrightsContent)

        val sbMin = findViewById<SeekBar>(R.id.sbSleepMin)
        val sbSec = findViewById<SeekBar>(R.id.sbSleepSec)
        val valMin = findViewById<TextView>(R.id.valSleepMin)
        val valSec = findViewById<TextView>(R.id.valSleepSec)
        val txtCountdown = findViewById<TextView>(R.id.txtSleepCountdown)

        btnOpenSettings.setOnClickListener {
            animateBounce(it)
            settingsOverlay.alpha = 0f
            settingsOverlay.visibility = View.VISIBLE
            settingsOverlay.animate().alpha(1f).setDuration(220).start()
        }
        btnCloseSettings.setOnClickListener { settingsOverlay.visibility = View.GONE }

        tabSleep.setOnClickListener {
            tabSleep.setBackgroundColor(Color.parseColor("#383838")); tabSleep.setTextColor(Color.WHITE)
            tabCopy.setBackgroundColor(Color.TRANSPARENT); tabCopy.setTextColor(Color.parseColor("#AAAAAA"))
            sleepContent.visibility = View.VISIBLE; copyContent.visibility = View.GONE
        }

        tabCopy.setOnClickListener {
            tabCopy.setBackgroundColor(Color.parseColor("#383838")); tabCopy.setTextColor(Color.WHITE)
            tabSleep.setBackgroundColor(Color.TRANSPARENT); tabSleep.setTextColor(Color.parseColor("#AAAAAA"))
            copyContent.visibility = View.VISIBLE; sleepContent.visibility = View.GONE
        }

        sbMin.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) { valMin.text = "$p min" }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })

        sbSec.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) { valSec.text = "$p sec" }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })

        findViewById<TextView>(R.id.btnStartSleep).setOnClickListener {
            animateBounce(it)
            val totalMillis = ((sbMin.progress * 60) + sbSec.progress) * 1000L
            if (totalMillis <= 0L) {
                Toast.makeText(this, "Please select minutes or seconds!", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            sleepTimer?.cancel()
            txtSleepBadge.visibility = View.VISIBLE
            Toast.makeText(this, "Sleep timer started!", Toast.LENGTH_SHORT).show()

            sleepTimer = object : CountDownTimer(totalMillis, 1000) {
                override fun onTick(millisUntilFinished: Long) {
                    val secLeft = (millisUntilFinished / 1000).toInt()
                    val formatted = String.format("%02d : %02d", secLeft / 60, secLeft % 60)
                    txtCountdown.text = formatted
                    txtSleepBadge.text = "⏱ ${String.format("%02d:%02d", secLeft / 60, secLeft % 60)}"
                }
                override fun onFinish() {
                    txtCountdown.text = "00 : 00"
                    txtSleepBadge.visibility = View.GONE
                    // Stop all online & offline music and put app to sleep
                    try { mediaPlayer?.pause() } catch (_: Throwable) {}
                    try {
                        webPlayer?.evaluateJavascript("try{var p=document.getElementById('movie_player');if(p&&p.pauseVideo)p.pauseVideo();document.querySelectorAll('video').forEach(v=>v.pause());}catch(e){}", null)
                    } catch (_: Throwable) {}
                    isPlayingNow = false
                    setPlayIcons(false)
                    try { stopService(Intent(this@MainActivity, MusicService::class.java)) } catch (_: Throwable) {}
                    Toast.makeText(this@MainActivity, "Sleep timer ended. Music stopped.", Toast.LENGTH_LONG).show()
                    moveTaskToBack(true)
                }
            }.start()
        }

        findViewById<TextView>(R.id.btnStopSleep).setOnClickListener {
            sleepTimer?.cancel()
            txtCountdown.text = "00 : 00"
            txtSleepBadge.visibility = View.GONE
            Toast.makeText(this, "Sleep timer cancelled", Toast.LENGTH_SHORT).show()
        }
    }

    // INFINITE VERTICAL SCROLLING BELOW TRENDING
    private fun setupInfiniteScrollListener() {
        homeScrollView.viewTreeObserver.addOnScrollChangedListener {
            val view = homeScrollView.getChildAt(homeScrollView.childCount - 1) ?: return@addOnScrollChangedListener
            val diff = view.bottom - (homeScrollView.height + homeScrollView.scrollY)
            if (diff <= 350 && !isLoadingMoreFeed && homeScrollView.visibility == View.VISIBLE) {
                loadMoreInfiniteSongs()
            }
        }
    }

    private fun loadMoreInfiniteSongs() {
        isLoadingMoreFeed = true
        infiniteLoadingBar.visibility = View.VISIBLE
        val topic = infiniteTopics[infinitePageIndex % infiniteTopics.size]
        infinitePageIndex++

        fetchYouTubeList(topic, 12) { newSongs ->
            isLoadingMoreFeed = false
            infiniteLoadingBar.visibility = View.GONE
            newSongs.forEach { song ->
                if (infiniteFeedSongs.none { it.pathOrId == song.pathOrId }) {
                    infiniteFeedSongs.add(song)
                    val row = LayoutInflater.from(this).inflate(R.layout.item_song, infiniteFeedContainer, false)
                    row.findViewById<TextView>(R.id.txtSongTitle).text = song.title
                    row.findViewById<TextView>(R.id.txtSongArtist).text = song.artist
                    loadOnlineThumb(song.thumbUrl, row.findViewById(R.id.imgSongArt), highRes = false)
                    row.setOnClickListener {
                        animateBounce(it)
                        songList = ArrayList(infiniteFeedSongs)
                        currentIndex = infiniteFeedSongs.indexOf(song).coerceAtLeast(0)
                        playSong(currentIndex)
                    }
                    infiniteFeedContainer.addView(row)
                }
            }
        }
    }

    // INSTANT CACHE + LIVE REFRESH FOR FAST THUMBNAIL & TEXT LOADING
    private fun loadHomeDashboardInstant() {
        refreshRecentRow()

        // 1. Render Cached Mixes & Trending immediately (0ms delay)
        val cachedMixes = getCachedSongList("CACHE_MIXES")
        if (cachedMixes.isNotEmpty()) renderMixesList(cachedMixes)

        val cachedTrending = getCachedSongList("CACHE_TRENDING")
        if (cachedTrending.isNotEmpty()) renderTrendingList(cachedTrending)

        // 2. Fetch fresh songs in background and update cache
        val lastTaste = getSharedPreferences("MIHIX_PREFS", Context.MODE_PRIVATE).getString("LAST_TASTE", "") ?: ""
        val mixQuery = if (lastTaste.isNotEmpty()) "$lastTaste mix" else "Sinhala hit songs"

        fetchYouTubeList(mixQuery, 5) { mixes ->
            if (mixes.isNotEmpty()) {
                saveSongListCache("CACHE_MIXES", mixes)
                renderMixesList(mixes)
            }
        }
        fetchYouTubeList("Trending Sinhala & English songs 2026", 10) { trending ->
            if (trending.isNotEmpty()) {
                saveSongListCache("CACHE_TRENDING", trending)
                renderTrendingList(trending)
            }
        }
        loadMoreInfiniteSongs()
    }

    private fun renderMixesList(mixes: List<Song>) {
        mixesContainer.removeAllViews()
        mixes.forEach { song ->
            val row = LayoutInflater.from(this).inflate(R.layout.item_song, mixesContainer, false)
            row.findViewById<TextView>(R.id.txtSongTitle).text = song.title
            row.findViewById<TextView>(R.id.txtSongArtist).text = song.artist
            loadOnlineThumb(song.thumbUrl, row.findViewById(R.id.imgSongArt), highRes = false)
            row.setOnClickListener { animateBounce(it); songList = ArrayList(mixes); currentIndex = mixes.indexOf(song); playSong(currentIndex) }
            mixesContainer.addView(row)
        }
    }

    private fun renderTrendingList(trending: List<Song>) {
        trendingContainer.removeAllViews()
        trending.forEach { song -> trendingContainer.addView(createHorizontalCard(song, trending)) }
    }

    private fun setupSoundEffectsStudio() {
        val btnOpenFx = findViewById<TextView>(R.id.btnOpenFx)
        val btnCloseFx = findViewById<LinearLayout>(R.id.btnCloseFx)
        val switchMaster = findViewById<TextView>(R.id.switchMasterFx)
        val btnToggle8D = findViewById<TextView>(R.id.btnToggle8D)
        val btnReset = findViewById<TextView>(R.id.btnResetFx)
        val txtSub = findViewById<TextView>(R.id.txtFxSubtitle)

                val sbSlowed = findViewById<SeekBar>(R.id.sbSlowed)
        val sbSpeed = findViewById<SeekBar>(R.id.sbSpeed)
        val sbPitch = findViewById<SeekBar>(R.id.sbPitch)
        val sbReverb = findViewById<SeekBar>(R.id.sbReverb)
        val sbBass = findViewById<SeekBar>(R.id.sbBass)
        val sbDrive = findViewById<SeekBar>(R.id.sbDrive)
        val sb8DSpeed = findViewById<SeekBar>(R.id.sb8DSpeed)

        val valSlowed = findViewById<TextView>(R.id.valSlowed)
        val valSpeed = findViewById<TextView>(R.id.valSpeed)
        val valPitch = findViewById<TextView>(R.id.valPitch)
        val valReverb = findViewById<TextView>(R.id.valReverb)
        val valBass = findViewById<TextView>(R.id.valBass)
        val valDrive = findViewById<TextView>(R.id.valDrive)
        val val8DSpeed = findViewById<TextView>(R.id.val8DSpeed)


        fun syncFxUi() {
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

        syncFxUi()
        btnOpenFx.setOnClickListener { animateBounce(it); syncFxUi(); fxSheetLayout.visibility = View.VISIBLE }
        btnCloseFx.setOnClickListener { fxSheetLayout.visibility = View.GONE }
        switchMaster.setOnClickListener { fxManager.fxEnabled = !fxManager.fxEnabled; syncFxUi(); reapplyCurrentFx() }
        btnToggle8D.setOnClickListener { fxManager.is8DEnabled = !fxManager.is8DEnabled; syncFxUi(); reapplyCurrentFx() }
        btnReset.setOnClickListener { fxManager.resetToFlat(); txtSub.text = "Flat"; syncFxUi(); reapplyCurrentFx() }

        mapOf(
            R.id.presetFlat to "Flat", R.id.presetBass to "Bass boost", R.id.presetSlowed to "Slowed + reverb",
            R.id.presetNightcore to "Nightcore", R.id.presetLofi to "Lo-fi", R.id.presetHall to "Concert hall", R.id.preset8D to "8D"
        ).forEach { (id, name) ->
            findViewById<TextView>(id).setOnClickListener {
                animateBounce(it); fxManager.applyPreset(name); txtSub.text = name; syncFxUi(); reapplyCurrentFx()
            }
        }

        fun bindSlider(sb: SeekBar, onUserChange: (Int) -> Unit) {
            sb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) { if (fromUser) { txtSub.text = "Custom"; onUserChange(p) } }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) { reapplyCurrentFx() }
            })
        }
        bindSlider(sbSlowed) { p -> val v = (p + 50) / 100f; fxManager.speed = v; fxManager.pitch = v; valSlowed.text = String.format("%.2fx", v); valSpeed.text = String.format("%.2fx", v) }
        bindSlider(sbSpeed) { p -> val v = (p + 60) / 100f; fxManager.speed = v; valSpeed.text = String.format("%.2fx", v) }
        bindSlider(sbPitch) { p -> val v = (p + 60) / 100f; fxManager.pitch = v; valPitch.text = "${(p - 40) / 5} semitones" }
        bindSlider(sbReverb) { p -> fxManager.reverbLevel = p; valReverb.text = "$p%" }
        bindSlider(sbBass) { p -> fxManager.bassLevel = p; valBass.text = "+${p / 8} dB" }
        bindSlider(sbDrive) { p -> fxManager.driveLevel = p; valDrive.text = "$p%" }
        bindSlider(sb8DSpeed) { p -> fxManager.turnSpeedSec = p + 2; val8DSpeed.text = "${p + 2} s" }
    }

    private fun reapplyCurrentFx() {
        try {
            if (!isOnlinePlaying && mediaPlayer != null) fxManager.applyToOffline(mediaPlayer!!)
            else if (isOnlinePlaying) fxManager.applyToOnline(webPlayer)
        } catch (_: Throwable) {}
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
        loadOnlineThumb(song.thumbUrl, img, highRes = false)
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
            } catch (_: Exception) {
                runOnUiThread { onResult(emptyList()) }
            }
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
                    if (isOnlinePlaying) webPlayer?.evaluateJavascript("try{var v=document.querySelector('video');if(v){v.muted=false;v.volume=$volFloat;}}catch(e){}", null)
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
                if (isOnlinePlaying) webPlayer?.evaluateJavascript("try{var p=document.getElementById('movie_player');if(p&&p.seekTo)p.seekTo($sec,true);var v=document.querySelector('video');if(v){v.currentTime=$sec;v.play();}}catch(e){}", null)
                else mediaPlayer?.seekTo(sec * 1000)
                uiHandler.postDelayed({ isUserSeeking = false }, 1200)
            }
        })
    }

    private fun setupSearchAndSuggestions() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        findViewById<ImageButton>(R.id.btnOpenSearch).setOnClickListener {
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
                        webPlayer?.evaluateJavascript("try{(function(){var p=document.getElementById('movie_player');if(p&&p.getCurrentTime&&p.getDuration){return Math.floor(p.getCurrentTime())+':'+Math.floor(p.getDuration());}var v=document.querySelector('video');return v&&v.duration?Math.floor(v.currentTime)+':'+Math.floor(v.duration):'';})();}catch(e){'';}") { res ->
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
                webPlayer?.evaluateJavascript("try{var p=document.getElementById('movie_player');if(p&&p.pauseVideo)p.pauseVideo();document.querySelectorAll('video').forEach(v => v.pause());}catch(e){}", null)
                isPlayingNow = false; setPlayIcons(false)
            } else {
                webPlayer?.evaluateJavascript("try{var p=document.getElementById('movie_player');if(p&&p.playVideo)p.playVideo();document.querySelectorAll('video').forEach(v => { v.muted=false; v.play(); });}catch(e){}", null)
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
        if (settingsOverlay.visibility == View.VISIBLE) settingsOverlay.visibility = View.GONE
        else if (fxSheetLayout.visibility == View.VISIBLE) fxSheetLayout.visibility = View.GONE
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
                        view?.evaluateJavascript("try{(function(){Object.defineProperty(document,'hidden',{get:function(){return false;}});Object.defineProperty(document,'visibilityState',{get:function(){return 'visible';}});document.addEventListener('visibilitychange',function(e){e.stopImmediatePropagation();},true);var a=0,t=setInterval(function(){a++;var p=document.getElementById('movie_player');if(p&&p.setPlaybackQualityRange)p.setPlaybackQualityRange($qRange);var v=document.querySelector('video');if(v){v.muted=false;if(v.paused)v.play();}var u=document.querySelector('.ytp-unmute');if(u)u.click();if(a>15)clearInterval(t);},400);})();}catch(e){}", null)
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
                if (!s.isOnline) getLocalAlbumArt(s)?.let { img.setImageBitmap(it) } else loadOnlineThumb(s.thumbUrl, img, highRes = false)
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

        try {
            val intent = Intent(this, MusicService::class.java).putExtra("TITLE", song.title).putExtra("ARTIST", song.artist)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(intent) else startService(intent)
        } catch (_: Throwable) {}

        if (!song.isOnline) {
            isOnlinePlaying = false; webPlayer?.loadUrl("about:blank"); mediaPlayer?.release()
            mediaPlayer = MediaPlayer().apply {
                setDataSource(song.pathOrId); prepare(); start()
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
            loadOnlineThumb(song.thumbUrl, imgMiniArt, highRes = false)
            loadOnlineThumb(song.thumbUrl, imgFullArt, highRes = true) { bmp -> animateAmbientBackground(fullPlayerLayout, bmp) }
            setPlayIcons(true); webPlayer?.loadUrl("https://m.youtube.com/watch?v=${song.pathOrId}")
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        sleepTimer?.cancel()
        uiHandler.removeCallbacksAndMessages(null)
        try { stopService(Intent(this, MusicService::class.java)) } catch (_: Throwable) {}
        fxManager.release(); mediaPlayer?.release(); webPlayer?.destroy()
    }
}
