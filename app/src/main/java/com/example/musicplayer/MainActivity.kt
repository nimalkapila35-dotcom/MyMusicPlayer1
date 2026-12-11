package com.example.musicplayer

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.*
import android.provider.MediaStore
import android.text.*
import android.view.*
import android.view.animation.*
import android.view.inputmethod.*
import android.webkit.*
import android.widget.*
import org.json.*
import java.io.OutputStreamWriter
import java.net.*
import java.util.Calendar
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlin.concurrent.thread
import kotlin.random.Random

data class Song(val title: String, val artist: String, val pathOrId: String, val albumId: Long, val isOnline: Boolean = false, val thumbUrl: String = "")

class BackgroundWebView(context: Context) : WebView(context) {
    override fun onWindowVisibilityChanged(visibility: Int) { if (visibility != View.GONE) super.onWindowVisibilityChanged(View.VISIBLE) }
}

class MainActivity : Activity() {

    private lateinit var homeScrollView: ScrollView
    private lateinit var listPageContainer: LinearLayout
    private lateinit var tvPageContainer: LinearLayout
    private lateinit var recentSection: LinearLayout
    private lateinit var recentContainer: LinearLayout
    private lateinit var mixesContainer: LinearLayout
    private lateinit var vibePlaylistsContainer: LinearLayout
    private lateinit var txtVibePlaylistsHeader: TextView
    private lateinit var trendingContainer: LinearLayout
    private lateinit var infiniteFeedContainer: LinearLayout
    private lateinit var infiniteLoadingBar: ProgressBar
    private lateinit var playlistsStripContainer: LinearLayout
    private lateinit var btnDeletePlaylist: TextView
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
    private lateinit var navLiveTv: TextView
    private lateinit var fullPlayerLayout: LinearLayout
    private lateinit var imgFullArt: ImageView
    private lateinit var txtFullTitle: TextView
    private lateinit var txtFullArtist: TextView
    private lateinit var btnHeartSong: TextView
    private lateinit var btnAddToPlaylist: TextView
    private lateinit var btnAutoPlayToggle: TextView
    private lateinit var seekBarTime: SeekBar
    private lateinit var txtCurrentTime: TextView
    private lateinit var txtRemainingTime: TextView
    private lateinit var btnFullPlayPause: ImageButton
    private lateinit var seekBarVolume: SeekBar

    private var songList = ArrayList<Song>()
    private var suggestionSongs = ArrayList<Song>()
    private var knownSongsPool = ArrayList<Song>()
    private val suggestionCache = ConcurrentHashMap<String, List<Song>>()
    private val searchExecutor = Executors.newSingleThreadExecutor()
    @Volatile private var latestSearchToken = 0L

    private var mediaPlayer: MediaPlayer? = null
    private var webPlayer: BackgroundWebView? = null
    private lateinit var audioManager: AudioManager
    private lateinit var fxManager: SoundEffectsManager
    private lateinit var uiOverlays: UiOverlays
    private lateinit var liveTvManager: LiveTvManager

    private var isHighQuality = true
    private var isAutoPlayEnabled = true
    private var isOnlinePlaying = false
    private var isPlayingNow = false
    private var isUserSeeking = false
    private var isLoadingMoreFeed = false
    private var isPlayingFromPlaylist = false
    private var isFetchingAutoQueue = false
    private var isTriggeringNext = false
    private var songStartTimeMs = 0L
    private var infinitePageIndex = 0
    private var currentIndex = 0
    private var currentActiveSong: Song? = null
    private var activePlaylistName: String? = null
    private var touchStartY = 0f
    private val uiHandler = Handler(Looper.getMainLooper())
    private var suggestRunnable: Runnable? = null
    private val eqBars = ArrayList<View>()

    private val feedCategories = listOf(
        "Sinhala Love Songs" to "Sinhala love songs hits",
        "English Top Hits" to "English top pop hits 2026",
        "Acoustic & Unplugged" to "Sinhala acoustic cover songs",
        "Bollywood Romantic" to "Bollywood romantic hits",
        "Chill & Lo-fi Beats" to "Chill lo-fi beats music",
        "Sinhala Rap & Hip Hop" to "Sinhala rap & hip hop hits",
        "Party & Dance Mix" to "Sinhala nonstop party remix",
        "Classic Throwbacks" to "Classic Sinhala old hits"
    )

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        fxManager = SoundEffectsManager(this)
        uiOverlays = UiOverlays(this, fxManager, {
            try { if (!isOnlinePlaying && mediaPlayer != null) fxManager.applyToOffline(mediaPlayer!!) else if (isOnlinePlaying) fxManager.applyToOnline(webPlayer) } catch (_: Throwable) {}
        }, {
            pauseAllMusic()
            try { stopService(Intent(this, MusicService::class.java)) } catch (_: Throwable) {}
            moveTaskToBack(true)
        })

        liveTvManager = LiveTvManager(this) { pauseAllMusic() }

        homeScrollView = findViewById(R.id.homeScrollView); listPageContainer = findViewById(R.id.listPageContainer)
        tvPageContainer = findViewById(R.id.tvPageContainer)
        recentSection = findViewById(R.id.recentSection); recentContainer = findViewById(R.id.recentContainer)
        mixesContainer = findViewById(R.id.mixesContainer)
        vibePlaylistsContainer = findViewById(R.id.vibePlaylistsContainer); txtVibePlaylistsHeader = findViewById(R.id.txtVibePlaylistsHeader)
        trendingContainer = findViewById(R.id.trendingContainer)
        infiniteFeedContainer = findViewById(R.id.infiniteFeedContainer); infiniteLoadingBar = findViewById(R.id.infiniteLoadingBar)
        playlistsStripContainer = findViewById(R.id.playlistsStripContainer); btnDeletePlaylist = findViewById(R.id.btnDeletePlaylist)
        songListView = findViewById(R.id.songListView); suggestionListView = findViewById(R.id.suggestionListView)
        searchBarContainer = findViewById(R.id.searchBarContainer); currentSongTitle = findViewById(R.id.currentSongTitle)
        currentSongArtist = findViewById(R.id.currentSongArtist); txtSectionTitle = findViewById(R.id.txtSectionTitle)
        imgMiniArt = findViewById(R.id.imgMiniArt); btnPlayPause = findViewById(R.id.btnPlayPause)
        edtSearch = findViewById(R.id.edtSearch); loadingBar = findViewById(R.id.loadingBar)
        txtHqDot = findViewById(R.id.txtHqDot); txtHqLabel = findViewById(R.id.txtHqLabel)
        navHome = findViewById(R.id.navHome); navLibrary = findViewById(R.id.navLibrary); navLiveTv = findViewById(R.id.navLiveTv)
        fullPlayerLayout = findViewById(R.id.fullPlayerLayout); imgFullArt = findViewById(R.id.imgFullArt)
        txtFullTitle = findViewById(R.id.txtFullTitle); txtFullArtist = findViewById(R.id.txtFullArtist)
        btnHeartSong = findViewById(R.id.btnHeartSong); btnAddToPlaylist = findViewById(R.id.btnAddToPlaylist)
        btnAutoPlayToggle = findViewById(R.id.btnAutoPlayToggle)
        seekBarTime = findViewById(R.id.seekBarTime); txtCurrentTime = findViewById(R.id.txtCurrentTime)
        txtRemainingTime = findViewById(R.id.txtRemainingTime); btnFullPlayPause = findViewById(R.id.btnFullPlayPause)
        seekBarVolume = findViewById(R.id.seekBarVolume)

        currentSongTitle.ellipsize = TextUtils.TruncateAt.MARQUEE; currentSongTitle.isSelected = true
        txtFullTitle.ellipsize = TextUtils.TruncateAt.MARQUEE; txtFullTitle.isSelected = true
        setupEqBars(); uiOverlays.initAll(); liveTvManager.init()

        val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        findViewById<TextView>(R.id.txtGreeting).text = when { h < 12 -> "Good morning"; h < 17 -> "Good afternoon"; else -> "Good evening" }

        val prefs = getSharedPreferences("MIHIX_PREFS", Context.MODE_PRIVATE)
        isHighQuality = prefs.getBoolean("HQ_AUDIO", true); updateHqUi()
        isAutoPlayEnabled = prefs.getBoolean("AUTO_PLAY", true); updateAutoPlayUi()

        btnAutoPlayToggle.setOnClickListener {
            bounce(it)
            isAutoPlayEnabled = !isAutoPlayEnabled
            prefs.edit().putBoolean("AUTO_PLAY", isAutoPlayEnabled).apply()
            updateAutoPlayUi()
            if (isAutoPlayEnabled) currentActiveSong?.let { s -> if (!isPlayingFromPlaylist) fillSmartVibeQueue(s, resetTail = true) }
            Toast.makeText(this, if (isAutoPlayEnabled) "Autoplay Next ON 🔁" else "Autoplay Next OFF", Toast.LENGTH_SHORT).show()
        }

        setupSearch(); setupPlayerControls(); setupFavoritesAndPlaylists(); setupInfiniteScroll()
        findViewById<LinearLayout>(R.id.btnHqToggle).setOnClickListener { v ->
            bounce(v); isHighQuality = !isHighQuality; prefs.edit().putBoolean("HQ_AUDIO", isHighQuality).apply(); updateHqUi()
            if (isOnlinePlaying) {
                val q = if (isHighQuality) "'hd720', 'hd1080'" else "'small', 'medium'"
                webPlayer?.evaluateJavascript("try{var p=document.getElementById('movie_player');if(p&&p.setPlaybackQualityRange)p.setPlaybackQualityRange($q);}catch(e){}", null)
            }
        }

        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 102)
        }

        setupWebPlayer(); loadDashboard(); startProgressLoop()
        navHome.setOnClickListener { bounce(it); showHome() }
        navLibrary.setOnClickListener { bounce(it); showLibrary() }
        navLiveTv.setOnClickListener { bounce(it); showLiveTv() }
        songListView.setOnItemClickListener { _, _, pos, _ ->
            isPlayingFromPlaylist = (activePlaylistName != null)
            currentIndex = pos
            playSong(currentIndex, userPicked = true)
        }
        btnPlayPause.setOnClickListener { bounce(it); togglePlay() }
        btnFullPlayPause.setOnClickListener { bounce(it); togglePlay() }
        findViewById<ImageButton>(R.id.btnNext).setOnClickListener { bounce(it); playNext(manual = true) }
        findViewById<ImageButton>(R.id.btnFullNext).setOnClickListener { bounce(it); playNext(manual = true) }
        findViewById<ImageButton>(R.id.btnFullPrev).setOnClickListener {
            bounce(it); if (songList.isNotEmpty()) { currentIndex = if (currentIndex - 1 < 0) songList.size - 1 else currentIndex - 1; playSong(currentIndex, userPicked = false) }
        }
    }

    private fun pauseAllMusic() {
        try { mediaPlayer?.pause() } catch (_: Throwable) {}
        webPlayer?.evaluateJavascript("try{var p=document.getElementById('movie_player');if(p&&p.pauseVideo)p.pauseVideo();document.querySelectorAll('video').forEach(v=>v.pause());}catch(e){}", null)
        isPlayingNow = false
        setPlayIcons(false)
    }

    private fun setActiveNavTab(active: TextView) {
        listOf(navHome, navLibrary, navLiveTv).forEach { tab ->
            if (tab == active) {
                tab.setTextColor(Color.parseColor("#FF7043"))
                tab.setTypeface(null, Typeface.BOLD)
            } else {
                tab.setTextColor(Color.parseColor("#CCCCCC"))
                tab.setTypeface(null, Typeface.NORMAL)
            }
        }
    }

    private fun showHome() {
        homeScrollView.alpha = 0f; homeScrollView.visibility = View.VISIBLE; homeScrollView.animate().alpha(1f).setDuration(200).start()
        listPageContainer.visibility = View.GONE
        tvPageContainer.visibility = View.GONE
        setActiveNavTab(navHome)
        refreshRecent()
    }

    private fun showLibrary() {
        homeScrollView.visibility = View.GONE
        tvPageContainer.visibility = View.GONE
        listPageContainer.alpha = 0f; listPageContainer.visibility = View.VISIBLE; listPageContainer.animate().alpha(1f).setDuration(200).start()
        setActiveNavTab(navLibrary)
        activePlaylistName = null; btnDeletePlaylist.visibility = View.GONE
        txtSectionTitle.text = "My Local Library"
        renderLibraryPlaylistsStrip()
        val perm = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE
        if (checkSelfPermission(perm) != PackageManager.PERMISSION_GRANTED) requestPermissions(arrayOf(perm), 101) else loadOffline()
    }

    private fun showLiveTv() {
        homeScrollView.visibility = View.GONE
        listPageContainer.visibility = View.GONE
        tvPageContainer.alpha = 0f; tvPageContainer.visibility = View.VISIBLE; tvPageContainer.animate().alpha(1f).setDuration(220).start()
        setActiveNavTab(navLiveTv)
        liveTvManager.onTabOpened()
    }

    private fun addToKnownPool(songs: List<Song>) {
        songs.forEach { s -> if (knownSongsPool.none { it.pathOrId == s.pathOrId }) knownSongsPool.add(s) }
    }

    private fun updateAutoPlayUi() {
        btnAutoPlayToggle.text = if (isAutoPlayEnabled) "🔁 Auto ON" else "🔁 Auto OFF"
        btnAutoPlayToggle.setTextColor(Color.parseColor(if (isAutoPlayEnabled) "#FF7043" else "#888888"))
    }

    private fun updateVibePlaylistsRow(seedSong: Song?) {
        val labelAndQuery = if (seedSong == null) {
            "YouTube Playlists for you" to "Sinhala & English hit songs playlist mix"
        } else {
            val text = "${seedSong.title} ${seedSong.artist}".lowercase()
            when {
                text.contains("slowed") || text.contains("reverb") || text.contains("lofi") ->
                    "Slowed & Reverb Playlists" to "Slowed and reverb songs playlist mix"
                text.contains("nonstop") || text.contains("mashup") || text.contains("dj") || text.contains("remix") ->
                    "Nonstop & DJ Playlists" to "Sinhala nonstop dj mashup playlist"
                text.contains("hindi") || text.contains("bollywood") || text.contains("arijit") || text.contains("jubin") ->
                    "Hindi & Bollywood Playlists" to "Bollywood romantic hits playlist jukebox"
                text.contains("tamil") || text.contains("anirudh") || text.contains("sid sriram") ->
                    "Tamil Hit Playlists" to "Tamil hit songs playlist jukebox"
                listOf("sitha", "mage", "oba", "adare", "nethu", "hitha", "mal", "kawda", "pera", "sandawathi", "sinhala", "hiru", "derana").any { text.contains(it) } ->
                    "Sinhala Playlists for you" to "${seedSong.artist} Sinhala songs playlist mix"
                seedSong.title.matches(Regex("^[a-zA-Z0-9\\s\\-()&'.,!|]+$")) &&
                    !listOf("sinhala", "lanka", "colombo", "cover", "mashup").any { text.contains(it) } ->
                    "English Playlists for you" to "${seedSong.artist} English pop playlist mix"
                else ->
                    "Playlists matching your vibe" to "${seedSong.artist} songs playlist jukebox"
            }
        }

        txtVibePlaylistsHeader.text = "${labelAndQuery.first}  ›"
        fetchSongs(labelAndQuery.second, 10) { playlists ->
            if (playlists.isNotEmpty()) {
                addToKnownPool(playlists)
                saveSongListCache("CACHE_VIBE_PLAYLISTS", playlists)
                renderVibePlaylists(playlists)
            }
        }
    }

    private fun renderVibePlaylists(list: List<Song>) {
        vibePlaylistsContainer.removeAllViews()
        list.forEach { pl -> vibePlaylistsContainer.addView(createPlaylistCard(pl, list)) }
    }

    private fun createPlaylistCard(s: Song, q: List<Song>): View {
        val dp = resources.displayMetrics.density
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams((148 * dp).toInt(), -2).apply { marginEnd = (12 * dp).toInt() }
            val img = ImageView(context).apply {
                layoutParams = LinearLayout.LayoutParams((148 * dp).toInt(), (148 * dp).toInt())
                scaleType = ImageView.ScaleType.CENTER_CROP; setBackgroundColor(Color.parseColor("#222222"))
            }
            loadOnlineThumb(s.thumbUrl, img, false)
            val t = TextView(context).apply {
                text = s.title; setTextColor(Color.WHITE); textSize = 13f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                maxLines = 1; ellipsize = TextUtils.TruncateAt.END; setPadding(0, (6 * dp).toInt(), 0, 0)
            }
            val a = TextView(context).apply {
                text = "Playlist • ${s.artist}"; setTextColor(Color.parseColor("#FF7043")); textSize = 11f
                maxLines = 1; ellipsize = TextUtils.TruncateAt.END
            }
            addView(img); addView(t); addView(a)
            setOnClickListener {
                bounce(it); isPlayingFromPlaylist = false; songList = ArrayList(q)
                currentIndex = q.indexOf(s).coerceAtLeast(0); playSong(currentIndex, userPicked = true)
            }
        }
    }

    private fun detectVibeQuery(song: Song): String {
        val text = "${song.title} ${song.artist}".lowercase()
        return when {
            text.contains("slowed") || text.contains("reverb") || text.contains("lofi") || text.contains("lo-fi") ->
                "best slowed and reverb songs playlist"
            text.contains("nonstop") || text.contains("mashup") || text.contains("dj") || text.contains("remix") ->
                "sinhala nonstop dj mashup mix"
            text.contains("hindi") || text.contains("bollywood") || text.contains("arijit") || text.contains("jubin") || text.contains("atif") ->
                "latest hindi bollywood romantic songs hits"
            text.contains("tamil") || text.contains("anirudh") || text.contains("sid sriram") || text.contains("vijay") ->
                "latest tamil hit songs playlist"
            text.contains("rap") || text.contains("hip hop") || text.contains("drill") ->
                "sinhala rap hip hop hit songs"
            listOf("sitha", "mage", "oba", "adare", "nethu", "hitha", "mal", "kawda", "pera", "sandawathi", "sinhala", "hiru", "derana").any { text.contains(it) } ->
                "popular sinhala love songs hits 2026"
            song.title.matches(Regex("^[a-zA-Z0-9\\s\\-()&'.,!|]+$")) &&
                !listOf("sinhala", "lanka", "colombo", "cover", "mashup").any { text.contains(it) } ->
                "english top pop love songs hits"
            else ->
                "trending sinhala hit songs 2026"
        }
    }

    private fun isDifferentSong(candidate: Song, reference: Song): Boolean {
        if (candidate.pathOrId == reference.pathOrId) return false
        val refWords = reference.title.lowercase().replace(Regex("[^a-z0-9\\s]"), " ")
            .split(" ").filter { it.length > 3 && it !in setOf("official", "video", "audio", "song", "songs", "slowed", "reverb", "cover", "remix", "nonstop", "music", "lyrics") }
        val candTitle = candidate.title.lowercase()
        return refWords.count { candTitle.contains(it) } < 2
    }

    private fun fillSmartVibeQueue(seedSong: Song, resetTail: Boolean = false) {
        if (!isAutoPlayEnabled || isPlayingFromPlaylist || !seedSong.isOnline) return
        if (!resetTail && currentIndex < songList.size - 2) return

        if (resetTail && currentIndex < songList.size - 1) {
            songList.subList(currentIndex + 1, songList.size).clear()
        }

        val existingIds = songList.map { it.pathOrId }.toHashSet()
        val vibeQuery = detectVibeQuery(seedSong)

        if (isFetchingAutoQueue) return
        isFetchingAutoQueue = true

        fetchSongs(vibeQuery, 14) { fetched ->
            isFetchingAutoQueue = false
            val filtered = fetched.filter { !existingIds.contains(it.pathOrId) && isDifferentSong(it, seedSong) }.shuffled().take(8)
            if (filtered.isNotEmpty()) {
                addToKnownPool(filtered)
                filtered.forEach { songList.add(it); existingIds.add(it.pathOrId) }
            } else {
                knownSongsPool.filter { !existingIds.contains(it.pathOrId) && isDifferentSong(it, seedSong) }
                    .shuffled().take(5).forEach { songList.add(it) }
            }
        }
    }

    private fun setupFavoritesAndPlaylists() {
        btnHeartSong.setOnClickListener {
            bounce(it)
            val s = currentActiveSong ?: return@setOnClickListener
            val liked = toggleLikeSong(s)
            btnHeartSong.text = if (liked) "❤️" else "🤍"
            Toast.makeText(this, if (liked) "Added to Liked Songs ❤️" else "Removed from Liked Songs", Toast.LENGTH_SHORT).show()
            if (listPageContainer.visibility == View.VISIBLE) renderLibraryPlaylistsStrip()
        }

        btnAddToPlaylist.setOnClickListener {
            bounce(it)
            val s = currentActiveSong ?: return@setOnClickListener
            val existing = getAllPlaylistNames()
            val options = arrayOf("+ Create New Playlist") + existing.toTypedArray()

            AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Add to Playlist")
                .setItems(options) { _, which ->
                    if (which == 0) showCreatePlaylistDialog(s)
                    else {
                        val plName = existing[which - 1]
                        addSongToPlaylist(plName, s)
                        Toast.makeText(this, "Added to '$plName'", Toast.LENGTH_SHORT).show()
                        if (listPageContainer.visibility == View.VISIBLE) renderLibraryPlaylistsStrip()
                    }
                }.show()
        }

        btnDeletePlaylist.setOnClickListener {
            val pl = activePlaylistName ?: return@setOnClickListener
            deleteCustomPlaylist(pl)
            activePlaylistName = null
            btnDeletePlaylist.visibility = View.GONE
            Toast.makeText(this, "Deleted playlist '$pl'", Toast.LENGTH_SHORT).show()
            renderLibraryPlaylistsStrip()
            showLibrary()
        }
    }

    private fun showCreatePlaylistDialog(songToAdd: Song?) {
        val input = EditText(this).apply { hint = "Enter playlist name..."; setTextColor(Color.WHITE); setHintTextColor(Color.GRAY); setPadding(40, 30, 40, 30) }
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Create New Playlist")
            .setView(input)
            .setPositiveButton("Create") { _, _ ->
                val name = input.text.toString().trim()
                if (name.isNotEmpty()) {
                    if (songToAdd != null) addSongToPlaylist(name, songToAdd) else createCustomPlaylist(name)
                    Toast.makeText(this, "Playlist '$name' saved!", Toast.LENGTH_SHORT).show()
                    if (listPageContainer.visibility == View.VISIBLE) renderLibraryPlaylistsStrip()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun renderLibraryPlaylistsStrip() {
        playlistsStripContainer.removeAllViews()
        val dp = resources.displayMetrics.density

        fun addChip(label: String, isSelected: Boolean, onClick: () -> Unit) {
            val tv = TextView(this).apply {
                text = label
                setTextColor(if (isSelected) Color.WHITE else Color.parseColor("#CCCCCC"))
                textSize = 13f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setPadding((14 * dp).toInt(), (8 * dp).toInt(), (14 * dp).toInt(), (8 * dp).toInt())
                setBackgroundColor(Color.parseColor(if (isSelected) "#FF7043" else "#242424"))
                layoutParams = LinearLayout.LayoutParams(-2, -2).apply { marginEnd = (8 * dp).toInt() }
                setOnClickListener { bounce(this); onClick() }
            }
            playlistsStripContainer.addView(tv)
        }

        val likedCount = getLikedSongs().size
        addChip("📱 Local Files", activePlaylistName == null && txtSectionTitle.text == "My Local Library") {
            activePlaylistName = null; isPlayingFromPlaylist = false; btnDeletePlaylist.visibility = View.GONE
            showLibrary()
        }

        addChip("❤️ Liked ($likedCount)", activePlaylistName == "__LIKED__") {
            activePlaylistName = "__LIKED__"; isPlayingFromPlaylist = true; btnDeletePlaylist.visibility = View.GONE
            txtSectionTitle.text = "❤️ Liked Songs ($likedCount)"
            songList = getLikedSongs(); updateList(); renderLibraryPlaylistsStrip()
        }

        getAllPlaylistNames().forEach { plName ->
            val count = getPlaylistSongs(plName).size
            addChip("🎵 $plName ($count)", activePlaylistName == plName) {
                activePlaylistName = plName; isPlayingFromPlaylist = true; btnDeletePlaylist.visibility = View.VISIBLE
                txtSectionTitle.text = "📂 $plName ($count)"
                songList = getPlaylistSongs(plName); updateList(); renderLibraryPlaylistsStrip()
            }
        }

        addChip("+ New Playlist", false) { showCreatePlaylistDialog(null) }
    }

    private fun setupInfiniteScroll() {
        homeScrollView.viewTreeObserver.addOnScrollChangedListener {
            val v = homeScrollView.getChildAt(homeScrollView.childCount - 1) ?: return@addOnScrollChangedListener
            if (v.bottom - (homeScrollView.height + homeScrollView.scrollY) <= 450 && !isLoadingMoreFeed && homeScrollView.visibility == View.VISIBLE) {
                loadMoreHorizontalRows()
            }
        }
    }

    private fun loadMoreHorizontalRows() {
        isLoadingMoreFeed = true; infiniteLoadingBar.visibility = View.VISIBLE
        val idx1 = infinitePageIndex % feedCategories.size
        val idx2 = (infinitePageIndex + 1) % feedCategories.size
        infinitePageIndex += 2
        val (t1, q1) = feedCategories[idx1]; val (t2, q2) = feedCategories[idx2]

        fetchSongs(q1, 12) { l1 ->
            if (l1.isNotEmpty()) { addToKnownPool(l1); addHorizontalShelf(t1, l1) }
            fetchSongs(q2, 12) { l2 ->
                isLoadingMoreFeed = false; infiniteLoadingBar.visibility = View.GONE
                if (l2.isNotEmpty()) { addToKnownPool(l2); addHorizontalShelf(t2, l2) }
            }
        }
    }

    private fun addHorizontalShelf(sectionTitle: String, songs: List<Song>) {
        val dp = resources.displayMetrics.density
        val header = TextView(this).apply {
            text = "$sectionTitle  ›"; setTextColor(Color.WHITE); textSize = 20f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setPadding(0, (6 * dp).toInt(), 0, (10 * dp).toInt())
        }
        val hScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = (20 * dp).toInt() } }
        val rowContainer = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        songs.forEach { rowContainer.addView(createCard(it, songs)) }
        hScroll.addView(rowContainer)
        infiniteFeedContainer.addView(header); infiniteFeedContainer.addView(hScroll)
    }

    private fun loadDashboard() {
        refreshRecent()
        val recents = getRecentSongs()
        addToKnownPool(recents + getLikedSongs())
        getCachedSongList("CACHE_MIXES").let { if (it.isNotEmpty()) { addToKnownPool(it); renderMixes(it) } }
        getCachedSongList("CACHE_VIBE_PLAYLISTS").let { if (it.isNotEmpty()) { addToKnownPool(it); renderVibePlaylists(it) } }
        getCachedSongList("CACHE_TRENDING").let { if (it.isNotEmpty()) { addToKnownPool(it); renderTrending(it) } }

        val taste = getSharedPreferences("MIHIX_PREFS", Context.MODE_PRIVATE).getString("LAST_TASTE", "") ?: ""
        fetchSongs(if (taste.isNotEmpty()) "$taste mix" else "Sinhala hit songs", 5) { if (it.isNotEmpty()) { addToKnownPool(it); saveSongListCache("CACHE_MIXES", it); renderMixes(it) } }
        updateVibePlaylistsRow(recents.firstOrNull())
        fetchSongs("Trending Sinhala & English songs 2026", 12) { if (it.isNotEmpty()) { addToKnownPool(it); saveSongListCache("CACHE_TRENDING", it); renderTrending(it) } }
        loadMoreHorizontalRows()
    }

    private fun renderMixes(list: List<Song>) {
        mixesContainer.removeAllViews()
        list.forEach { s ->
            val r = LayoutInflater.from(this).inflate(R.layout.item_song, mixesContainer, false)
            r.findViewById<TextView>(R.id.txtSongTitle).text = s.title; r.findViewById<TextView>(R.id.txtSongArtist).text = s.artist
            loadOnlineThumb(s.thumbUrl, r.findViewById(R.id.imgSongArt), false)
            r.setOnClickListener { bounce(it); isPlayingFromPlaylist = false; songList = ArrayList(list); currentIndex = list.indexOf(s); playSong(currentIndex, userPicked = true) }
            mixesContainer.addView(r)
        }
    }

    private fun renderTrending(list: List<Song>) { trendingContainer.removeAllViews(); list.forEach { trendingContainer.addView(createCard(it, list)) } }

    private fun refreshRecent() {
        val list = getRecentSongs(); if (list.isEmpty()) { recentSection.visibility = View.GONE; return }
        recentSection.visibility = View.VISIBLE; recentContainer.removeAllViews()
        list.forEach { recentContainer.addView(createCard(it, list)) }
    }

    private fun createCard(s: Song, q: List<Song>): View {
        val dp = resources.displayMetrics.density
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams((148 * dp).toInt(), -2).apply { marginEnd = (12 * dp).toInt() }
            val img = ImageView(context).apply { layoutParams = LinearLayout.LayoutParams((148 * dp).toInt(), (148 * dp).toInt()); scaleType = ImageView.ScaleType.CENTER_CROP; setBackgroundColor(Color.parseColor("#222222")) }
            loadOnlineThumb(s.thumbUrl, img, false)
            val t = TextView(context).apply { text = s.title; setTextColor(Color.WHITE); textSize = 13f; typeface = Typeface.create("sans-serif-medium", Typeface.BOLD); maxLines = 1; ellipsize = TextUtils.TruncateAt.END; setPadding(0, (6 * dp).toInt(), 0, 0) }
            val a = TextView(context).apply { text = s.artist; setTextColor(Color.parseColor("#AAAAAA")); textSize = 11f; maxLines = 1; ellipsize = TextUtils.TruncateAt.END }
            addView(img); addView(t); addView(a)
            setOnClickListener { bounce(it); isPlayingFromPlaylist = false; songList = ArrayList(q); currentIndex = q.indexOf(s).coerceAtLeast(0); playSong(currentIndex, userPicked = true) }
        }
    }

    private fun fetchSongs(query: String, limit: Int, cb: (List<Song>) -> Unit) {
        thread {
            try {
                val c = (URL("https://www.youtube.com/youtubei/v1/search?prettyPrint=false").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"; connectTimeout = 3500; readTimeout = 3500
                    setRequestProperty("Content-Type", "application/json"); setRequestProperty("User-Agent", "Mozilla/5.0"); doOutput = true
                }
                val body = JSONObject().put("context", JSONObject().put("client", JSONObject().put("clientName", "WEB").put("clientVersion", "2.20250101.00.00"))).put("query", query)
                OutputStreamWriter(c.outputStream).use { it.write(body.toString()) }
                val res = ArrayList<Song>(); extractVideos(JSONObject(c.inputStream.bufferedReader().readText()), res)
                runOnUiThread { cb(res.take(limit)) }
            } catch (_: Exception) { runOnUiThread { cb(emptyList()) } }
        }
    }

    private fun setupEqBars() {
        val barContainer = findViewById<LinearLayout>(R.id.miniPlayerBar); val dp = resources.displayMetrics.density
        val box = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.BOTTOM; layoutParams = LinearLayout.LayoutParams(-2, (20 * dp).toInt()).apply { marginEnd = (8 * dp).toInt() } }
        for (i in 0..2) {
            val b = View(this).apply { setBackgroundColor(Color.parseColor("#FF7043")); layoutParams = LinearLayout.LayoutParams((3 * dp).toInt(), (18 * dp).toInt()).apply { marginEnd = (2.5f * dp).toInt() }; pivotY = 18 * dp; scaleY = 0.2f }
            eqBars.add(b); box.addView(b)
        }
        barContainer.addView(box, 2)
    }

    private fun bounce(v: View) { v.scaleX = 0.88f; v.scaleY = 0.88f; v.animate().scaleX(1f).scaleY(1f).setDuration(200).setInterpolator(OvershootInterpolator(2f)).start() }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupPlayerControls() {
        seekBarVolume.max = 100
        seekBarVolume.progress = (audioManager.getStreamVolume(AudioManager.STREAM_MUSIC) * 100) / audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        findViewById<LinearLayout>(R.id.miniPlayerBar).setOnClickListener {
            if (songList.isNotEmpty()) { fullPlayerLayout.translationY = resources.displayMetrics.heightPixels.toFloat(); fullPlayerLayout.visibility = View.VISIBLE; fullPlayerLayout.animate().translationY(0f).setDuration(300).start() }
        }
        findViewById<LinearLayout>(R.id.btnMinimizePlayer).setOnClickListener { fullPlayerLayout.animate().translationY(resources.displayMetrics.heightPixels.toFloat()).setDuration(250).withEndAction { fullPlayerLayout.visibility = View.GONE }.start() }
        imgFullArt.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { touchStartY = e.rawY; true }
                MotionEvent.ACTION_MOVE -> { fullPlayerLayout.translationY = (e.rawY - touchStartY).coerceAtLeast(0f); true }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (e.rawY - touchStartY > 220f) fullPlayerLayout.animate().translationY(resources.displayMetrics.heightPixels.toFloat()).setDuration(250).withEndAction { fullPlayerLayout.visibility = View.GONE }.start()
                    else fullPlayerLayout.animate().translationY(0f).setDuration(200).start(); true
                }
                else -> false
            }
        }
        seekBarVolume.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, p: Int, u: Boolean) {
                if (u) {
                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, (p * audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)) / 100, 0)
                    val vf = p / 100f
                    if (isOnlinePlaying) webPlayer?.evaluateJavascript("try{var v=document.querySelector('video');if(v){v.muted=false;v.volume=$vf;}}catch(e){}", null) else mediaPlayer?.setVolume(vf, vf)
                }
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}; override fun onStopTrackingTouch(sb: SeekBar?) {}
        })
        seekBarTime.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, sec: Int, u: Boolean) {
                if (u && sb != null) { txtCurrentTime.text = String.format("%d:%02d", sec / 60, sec % 60); val r = (sb.max - sec).coerceAtLeast(0); txtRemainingTime.text = String.format("-%d:%02d", r / 60, r % 60) }
            }
            override fun onStartTrackingTouch(sb: SeekBar?) { isUserSeeking = true }
            override fun onStopTrackingTouch(sb: SeekBar?) {
                val sec = sb?.progress ?: 0
                if (isOnlinePlaying) webPlayer?.evaluateJavascript("try{var p=document.getElementById('movie_player');if(p&&p.seekTo)p.seekTo($sec,true);var v=document.querySelector('video');if(v){v.currentTime=$sec;v.play();}}catch(e){}", null) else mediaPlayer?.seekTo(sec * 1000)
                uiHandler.postDelayed({ isUserSeeking = false }, 1200)
            }
        })
    }

    private fun setupSearch() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        findViewById<ImageButton>(R.id.btnOpenSearch).setOnClickListener { bounce(it); searchBarContainer.visibility = View.VISIBLE; edtSearch.requestFocus(); imm.showSoftInput(edtSearch, InputMethodManager.SHOW_IMPLICIT) }
        findViewById<TextView>(R.id.btnCloseSearch).setOnClickListener { latestSearchToken++; searchBarContainer.visibility = View.GONE; suggestionListView.visibility = View.GONE; imm.hideSoftInputFromWindow(edtSearch.windowToken, 0) }
        findViewById<TextView>(R.id.btnSearch).setOnClickListener { val q = edtSearch.text.toString().trim(); if (q.isNotEmpty()) { suggestionListView.visibility = View.GONE; imm.hideSoftInputFromWindow(edtSearch.windowToken, 0); doSearch(q) } }
        edtSearch.setOnEditorActionListener { _, id, _ -> if (id == EditorInfo.IME_ACTION_SEARCH) { val q = edtSearch.text.toString().trim(); if (q.isNotEmpty()) { suggestionListView.visibility = View.GONE; imm.hideSoftInputFromWindow(edtSearch.windowToken, 0); doSearch(q) }; true } else false }
        edtSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {
                suggestRunnable?.let { uiHandler.removeCallbacks(it) }
                val t = s?.toString()?.trim() ?: ""
                if (t.isEmpty()) { latestSearchToken++; suggestionListView.visibility = View.GONE; return }

                val key = t.lowercase()
                suggestionCache[key]?.let { cached -> renderSuggestionsList(cached); return }

                val localMatches = knownSongsPool.filter {
                    it.title.contains(t, ignoreCase = true) || it.artist.contains(t, ignoreCase = true)
                }.take(4)
                if (localMatches.isNotEmpty()) renderSuggestionsList(localMatches)

                val token = ++latestSearchToken
                suggestRunnable = Runnable { fetchFastSuggestions(t, token, localMatches) }
                uiHandler.postDelayed(suggestRunnable!!, 110)
            }
            override fun afterTextChanged(s: Editable?) {}
        })
        suggestionListView.setOnItemClickListener { _, _, pos, _ ->
            latestSearchToken++
            suggestionListView.visibility = View.GONE
            imm.hideSoftInputFromWindow(edtSearch.windowToken, 0)
            isPlayingFromPlaylist = false
            songList = ArrayList(suggestionSongs)
            currentIndex = pos
            playSong(currentIndex, userPicked = true)
        }
    }

    private fun fetchFastSuggestions(query: String, token: Long, instantMatches: List<Song>) {
        searchExecutor.execute {
            if (token != latestSearchToken) return@execute
            try {
                val c = (URL("https://www.youtube.com/youtubei/v1/search?prettyPrint=false").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"; connectTimeout = 2500; readTimeout = 2500
                    setRequestProperty("Content-Type", "application/json"); setRequestProperty("User-Agent", "Mozilla/5.0"); doOutput = true
                }
                val body = JSONObject().put("context", JSONObject().put("client", JSONObject().put("clientName", "WEB").put("clientVersion", "2.20250101.00.00"))).put("query", "$query song")
                OutputStreamWriter(c.outputStream).use { it.write(body.toString()) }
                if (token != latestSearchToken) return@execute

                val res = ArrayList<Song>()
                extractVideos(JSONObject(c.inputStream.bufferedReader().readText()), res)
                val merged = (instantMatches + res).distinctBy { it.pathOrId }.take(6)
                if (merged.isNotEmpty()) { suggestionCache[query.lowercase()] = merged; addToKnownPool(merged) }

                runOnUiThread {
                    if (token == latestSearchToken && searchBarContainer.visibility == View.VISIBLE && merged.isNotEmpty()) {
                        renderSuggestionsList(merged)
                    }
                }
            } catch (_: Exception) {}
        }
    }

    private fun renderSuggestionsList(songs: List<Song>) {
        if (songs.isEmpty()) { suggestionListView.visibility = View.GONE; return }
        suggestionSongs.clear(); suggestionSongs.addAll(songs)
        val dp = resources.displayMetrics.density
        suggestionListView.adapter = object : BaseAdapter() {
            override fun getCount() = suggestionSongs.size
            override fun getItem(p: Int) = suggestionSongs[p]
            override fun getItemId(p: Int) = p.toLong()
            override fun getView(p: Int, cv: View?, pr: ViewGroup): View {
                val s = suggestionSongs[p]
                val row = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                    setPadding((12 * dp).toInt(), (8 * dp).toInt(), (12 * dp).toInt(), (8 * dp).toInt())
                }
                val thumb = ImageView(this@MainActivity).apply {
                    layoutParams = LinearLayout.LayoutParams((42 * dp).toInt(), (42 * dp).toInt())
                    scaleType = ImageView.ScaleType.CENTER_CROP; setBackgroundColor(Color.parseColor("#2A2A2A"))
                }
                if (!s.isOnline) getLocalAlbumArt(s)?.let { thumb.setImageBitmap(it) } else loadOnlineThumb(s.thumbUrl, thumb, false)

                val textCol = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = (12 * dp).toInt() }
                }
                val tvTitle = TextView(this@MainActivity).apply {
                    text = s.title; setTextColor(Color.WHITE); textSize = 14f; maxLines = 1; ellipsize = TextUtils.TruncateAt.END
                    typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                }
                val tvArtist = TextView(this@MainActivity).apply {
                    text = s.artist; setTextColor(Color.parseColor("#9E9E9E")); textSize = 12f; maxLines = 1; ellipsize = TextUtils.TruncateAt.END
                    typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
                }
                val playBadge = TextView(this@MainActivity).apply {
                    text = "▶"; setTextColor(Color.parseColor("#FF7043")); textSize = 13f; setPadding((8 * dp).toInt(), 0, 0, 0)
                }
                textCol.addView(tvTitle); textCol.addView(tvArtist)
                row.addView(thumb); row.addView(textCol); row.addView(playBadge)
                return row
            }
        }
        suggestionListView.visibility = View.VISIBLE
    }

    private fun startProgressLoop() {
        uiHandler.postDelayed(object : Runnable {
            override fun run() {
                val active = (!isOnlinePlaying && mediaPlayer?.isPlaying == true) || (isOnlinePlaying && isPlayingNow)
                eqBars.forEach { it.animate().scaleY(if (active) (0.25f + Random.nextFloat() * 0.75f) else 0.15f).setDuration(350).start() }
                if (!isUserSeeking) {
                    if (!isOnlinePlaying && mediaPlayer?.isPlaying == true) {
                        val c = (mediaPlayer?.currentPosition ?: 0) / 1000; val d = (mediaPlayer?.duration ?: 0) / 1000
                        if (d > 0) { seekBarTime.max = d; seekBarTime.progress = c; txtCurrentTime.text = String.format("%d:%02d", c / 60, c % 60); val r = (d - c).coerceAtLeast(0); txtRemainingTime.text = String.format("-%d:%02d", r / 60, r % 60) }
                    } else if (isOnlinePlaying && isPlayingNow) {
                        val elapsedSinceLoad = System.currentTimeMillis() - songStartTimeMs
                        webPlayer?.evaluateJavascript(
                            "try{(function(){" +
                            "var v=document.querySelector('video');" +
                            "var p=document.getElementById('movie_player');" +
                            "var ct=v&&!isNaN(v.currentTime)?v.currentTime:(p&&p.getCurrentTime?p.getCurrentTime():0);" +
                            "var du=v&&!isNaN(v.duration)&&v.duration>0?v.duration:(p&&p.getDuration?p.getDuration():0);" +
                            "var st=p&&p.getPlayerState?p.getPlayerState():1;" +
                            "var ended=(v&&v.ended)||st===0||(du>5 && ct>=du-1.5);" +
                            "return Math.floor(ct)+':'+Math.floor(du)+':'+(ended?'END':'PLAY');" +
                            "})();}catch(e){'';}"
                        ) { res ->
                            val clean = res?.replace("\"", "") ?: ""
                            if (clean.contains(":")) {
                                val p = clean.split(":"); val c = p[0].toIntOrNull() ?: 0; val d = p[1].toIntOrNull() ?: 0
                                val state = p.getOrElse(2) { "PLAY" }
                                if (d > 0) { seekBarTime.max = d; seekBarTime.progress = c; txtCurrentTime.text = String.format("%d:%02d", c / 60, c % 60); val r = (d - c).coerceAtLeast(0); txtRemainingTime.text = String.format("-%d:%02d", r / 60, r % 60) }
                                if (state == "END" && elapsedSinceLoad > 4000L && !isTriggeringNext) {
                                    isTriggeringNext = true
                                    playNext(manual = false)
                                }
                            }
                        }
                    }
                }
                uiHandler.postDelayed(this, 450)
            }
        }, 450)
    }

    private fun togglePlay() {
        if (songList.isEmpty()) return
        if (isOnlinePlaying) {
            if (isPlayingNow) { webPlayer?.evaluateJavascript("try{var p=document.getElementById('movie_player');if(p&&p.pauseVideo)p.pauseVideo();document.querySelectorAll('video').forEach(v=>v.pause());}catch(e){}", null); isPlayingNow = false; setPlayIcons(false) }
            else { webPlayer?.evaluateJavascript("try{var p=document.getElementById('movie_player');if(p&&p.playVideo)p.playVideo();document.querySelectorAll('video').forEach(v=>{v.muted=false;v.play();});}catch(e){}", null); isPlayingNow = true; setPlayIcons(true) }
        } else {
            if (mediaPlayer == null) playSong(currentIndex) else if (mediaPlayer?.isPlaying == true) { mediaPlayer?.pause(); setPlayIcons(false) } else { mediaPlayer?.start(); setPlayIcons(true) }
        }
    }

    private fun setPlayIcons(p: Boolean) {
        val ic = if (p) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
        btnPlayPause.setImageResource(ic); btnFullPlayPause.setImageResource(ic)
        imgFullArt.animate().scaleX(if (p) 1f else 0.9f).scaleY(if (p) 1f else 0.9f).setDuration(250).start()
    }

    private fun playNext(manual: Boolean = true) {
        if (songList.isEmpty()) return
        if (!manual && !isAutoPlayEnabled) {
            isPlayingNow = false; isTriggeringNext = false; setPlayIcons(false); return
        }
        if (currentIndex + 1 < songList.size) {
            currentIndex++; playSong(currentIndex, userPicked = false)
        } else if (isPlayingFromPlaylist) {
            currentIndex = 0; playSong(currentIndex, userPicked = false)
        } else {
            val seed = currentActiveSong
            val extra = knownSongsPool.filter { k -> songList.none { it.pathOrId == k.pathOrId } && (seed == null || isDifferentSong(k, seed)) }.shuffled().take(5)
            if (extra.isNotEmpty()) {
                songList.addAll(extra)
                currentIndex++
                playSong(currentIndex, userPicked = false)
            } else {
                currentIndex = 0
                playSong(currentIndex, userPicked = false)
            }
        }
    }

    override fun onRequestPermissionsResult(rc: Int, p: Array<out String>, gr: IntArray) { super.onRequestPermissionsResult(rc, p, gr); if (rc == 101 && gr.isNotEmpty() && gr[0] == PackageManager.PERMISSION_GRANTED) loadOffline() }

    private fun loadOffline() {
        songList.clear()
        contentResolver.query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, null, "${MediaStore.Audio.Media.IS_MUSIC} != 0", null, "${MediaStore.Audio.Media.DATE_ADDED} DESC")?.use {
            val t = it.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE); val a = it.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val d = it.getColumnIndexOrThrow(MediaStore.Audio.Media.DATA); val al = it.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
            while (it.moveToNext()) songList.add(Song(it.getString(t) ?: "Unknown", it.getString(a) ?: "Unknown", it.getString(d), it.getLong(al)))
        }
        addToKnownPool(songList)
        updateList()
    }

    private fun doSearch(q: String) {
        homeScrollView.visibility = View.GONE; tvPageContainer.visibility = View.GONE; listPageContainer.visibility = View.VISIBLE; txtSectionTitle.text = "Results: $q"
        activePlaylistName = null; isPlayingFromPlaylist = false; btnDeletePlaylist.visibility = View.GONE
        loadingBar.visibility = View.VISIBLE; songList.clear(); updateList()
        fetchSongs("$q song", 25) { loadingBar.visibility = View.GONE; songList.clear(); songList.addAll(it); addToKnownPool(it); updateList() }
    }

    private fun updateList() {
        songListView.adapter = object : BaseAdapter() {
            override fun getCount() = songList.size; override fun getItem(p: Int) = songList[p]; override fun getItemId(p: Int) = p.toLong()
            override fun getView(p: Int, cv: View?, pr: ViewGroup): View {
                val v = cv ?: LayoutInflater.from(this@MainActivity).inflate(R.layout.item_song, pr, false); val s = songList[p]
                v.findViewById<TextView>(R.id.txtSongTitle).text = s.title; v.findViewById<TextView>(R.id.txtSongArtist).text = s.artist
                val img = v.findViewById<ImageView>(R.id.imgSongArt); img.setImageResource(android.R.drawable.ic_media_play)
                if (!s.isOnline) getLocalAlbumArt(s)?.let { img.setImageBitmap(it) } else loadOnlineThumb(s.thumbUrl, img, false)
                return v
            }
        }
    }

    private fun updateHqUi() { val c = Color.parseColor(if (isHighQuality) "#FF7043" else "#888888"); txtHqDot.setTextColor(c); txtHqLabel.setTextColor(c); txtHqLabel.text = if (isHighQuality) "HQ ON" else "HQ OFF" }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebPlayer() {
        webPlayer = BackgroundWebView(this).apply {
            alpha = 0.01f; settings.javaScriptEnabled = true; settings.mediaPlaybackRequiresUserGesture = false; settings.domStorageEnabled = true
            settings.userAgentString = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
            webChromeClient = WebChromeClient()
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(v: WebView?, url: String?) {
                    if (url != null && url.contains("watch?v=")) {
                        val qr = if (isHighQuality) "'hd720', 'hd1080'" else "'small', 'medium'"
                        v?.evaluateJavascript("try{(function(){Object.defineProperty(document,'hidden',{get:function(){return false;}});Object.defineProperty(document,'visibilityState',{get:function(){return 'visible';}});var a=0,t=setInterval(function(){a++;var p=document.getElementById('movie_player');if(p&&p.setPlaybackQualityRange)p.setPlaybackQualityRange($qr);var vd=document.querySelector('video');if(vd){vd.muted=false;if(vd.paused&&!vd.ended)vd.play();}if(a>15)clearInterval(t);},400);})();}catch(e){}", null)
                        uiHandler.postDelayed({ fxManager.applyToOnline(v) }, 1800)
                    }
                }
            }
        }
        addContentView(webPlayer, ViewGroup.LayoutParams(320, 180))
    }

    private fun playSong(idx: Int, userPicked: Boolean = false) {
        isTriggeringNext = false
        songStartTimeMs = System.currentTimeMillis()
        val s = songList[idx]; currentActiveSong = s
        currentSongTitle.text = s.title; currentSongArtist.text = s.artist; txtFullTitle.text = s.title; txtFullArtist.text = s.artist
        btnHeartSong.text = if (isSongLiked(s)) "❤️" else "🤍"
        seekBarTime.progress = 0; txtCurrentTime.text = "0:00"; txtRemainingTime.text = "-0:00"
        try { val i = Intent(this, MusicService::class.java).putExtra("TITLE", s.title).putExtra("ARTIST", s.artist); if (Build.VERSION.SDK_INT >= 26) startForegroundService(i) else startService(i) } catch (_: Throwable) {}

        if (isAutoPlayEnabled && !isPlayingFromPlaylist) fillSmartVibeQueue(s, resetTail = userPicked)

        if (!s.isOnline) {
            isOnlinePlaying = false; webPlayer?.loadUrl("about:blank"); mediaPlayer?.release()
            mediaPlayer = MediaPlayer().apply { setDataSource(s.pathOrId); prepare(); start(); fxManager.applyToOffline(this); setOnCompletionListener { playNext(manual = false) } }
            setPlayIcons(true); val art = getLocalAlbumArt(s); imgMiniArt.setImageBitmap(art); imgFullArt.setImageBitmap(art); animateAmbientBackground(fullPlayerLayout, art)
        } else {
            saveRecentSong(s); addToKnownPool(listOf(s))
            if (homeScrollView.visibility == View.VISIBLE) refreshRecent()
            if (userPicked) updateVibePlaylistsRow(s)
            isOnlinePlaying = true; isPlayingNow = true; mediaPlayer?.release(); mediaPlayer = null
            loadOnlineThumb(s.thumbUrl, imgMiniArt, false); loadOnlineThumb(s.thumbUrl, imgFullArt, true) { animateAmbientBackground(fullPlayerLayout, it) }
            setPlayIcons(true); webPlayer?.loadUrl("https://m.youtube.com/watch?v=${s.pathOrId}")
        }
    }

    override fun onBackPressed() {
        val st = findViewById<LinearLayout>(R.id.settingsOverlay); val fx = findViewById<LinearLayout>(R.id.fxSheetLayout)
        when {
            liveTvManager.isPlayerVisible() -> liveTvManager.closePlayer()
            st.visibility == View.VISIBLE -> st.visibility = View.GONE
            fx.visibility == View.VISIBLE -> fx.visibility = View.GONE
            fullPlayerLayout.visibility == View.VISIBLE -> fullPlayerLayout.animate().translationY(resources.displayMetrics.heightPixels.toFloat()).setDuration(250).withEndAction { fullPlayerLayout.visibility = View.GONE }.start()
            searchBarContainer.visibility == View.VISIBLE -> { latestSearchToken++; searchBarContainer.visibility = View.GONE; suggestionListView.visibility = View.GONE }
            tvPageContainer.visibility == View.VISIBLE || listPageContainer.visibility == View.VISIBLE -> showHome()
            else -> super.onBackPressed()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        liveTvManager.release()
        searchExecutor.shutdownNow()
        uiOverlays.release()
        uiHandler.removeCallbacksAndMessages(null)
        fxManager.release()
        mediaPlayer?.release()
        webPlayer?.destroy()
    }
}
