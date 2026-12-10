package com.example.musicplayer

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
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
import kotlin.concurrent.thread

data class Song(
    val title: String,
    val artist: String,
    val pathOrId: String,
    val albumId: Long,
    val isOnline: Boolean = false,
    val thumbUrl: String = ""
)

class BackgroundWebView(context: Context) : WebView(context) {
    override fun onWindowVisibilityChanged(visibility: Int) {
        if (visibility != View.GONE) {
            super.onWindowVisibilityChanged(View.VISIBLE)
        }
    }
}

class MainActivity : Activity() {

    private lateinit var songListView: ListView
    private lateinit var currentSongTitle: TextView
    private lateinit var currentSongArtist: TextView
    private lateinit var txtSectionTitle: TextView
    private lateinit var imgMiniArt: ImageView
    private lateinit var btnPlayPause: ImageButton
    private lateinit var btnNext: ImageButton
    private lateinit var edtSearch: EditText
    private lateinit var loadingBar: ProgressBar
    private lateinit var btnHqToggle: LinearLayout
    private lateinit var txtHqDot: TextView
    private lateinit var txtHqLabel: TextView

    private var songList = ArrayList<Song>()
    private var mediaPlayer: MediaPlayer? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var equalizer: Equalizer? = null
    private var webPlayer: BackgroundWebView? = null

    private var isHighQuality = true
    private var isOnlinePlaying = false
    private var isPlayingNow = false
    private var currentIndex = 0
    private val localArtCache = HashMap<Long, Bitmap?>()
    private val onlineArtCache = HashMap<String, Bitmap?>()

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        songListView = findViewById(R.id.songListView)
        currentSongTitle = findViewById(R.id.currentSongTitle)
        currentSongArtist = findViewById(R.id.currentSongArtist)
        txtSectionTitle = findViewById(R.id.txtSectionTitle)
        imgMiniArt = findViewById(R.id.imgMiniArt)
        btnPlayPause = findViewById(R.id.btnPlayPause)
        btnNext = findViewById(R.id.btnNext)
        edtSearch = findViewById(R.id.edtSearch)
        loadingBar = findViewById(R.id.loadingBar)
        btnHqToggle = findViewById(R.id.btnHqToggle)
        txtHqDot = findViewById(R.id.txtHqDot)
        txtHqLabel = findViewById(R.id.txtHqLabel)

        val prefs = getSharedPreferences("MIHIX_PREFS", Context.MODE_PRIVATE)
        isHighQuality = prefs.getBoolean("HQ_AUDIO", true)
        updateHqUi()

        btnHqToggle.setOnClickListener {
            isHighQuality = !isHighQuality
            prefs.edit().putBoolean("HQ_AUDIO", isHighQuality).apply()
            updateHqUi()
            applyHqModeLive()
            val msg = if (isHighQuality) "HQ Audio Enabled" else "HQ Audio Off"
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
        }

        requestNotificationPermission()
        setupMobileWebPlayer()
        checkPermissionAndLoadOffline()

        findViewById<TextView>(R.id.btnSearch).setOnClickListener {
            val query = edtSearch.text.toString().trim()
            if (query.isNotEmpty()) searchYouTubeDirect(query)
        }

        edtSearch.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                val query = edtSearch.text.toString().trim()
                if (query.isNotEmpty()) searchYouTubeDirect(query)
                true
            } else {
                false
            }
        }

        findViewById<TextView>(R.id.btnShowOffline).setOnClickListener { checkPermissionAndLoadOffline() }
        findViewById<TextView>(R.id.navOffline).setOnClickListener { checkPermissionAndLoadOffline() }
        findViewById<TextView>(R.id.navTrending).setOnClickListener { searchYouTubeDirect("Sinhala new songs") }

        songListView.setOnItemClickListener { _, _, position, _ ->
            currentIndex = position
            playSong(currentIndex)
        }

        btnPlayPause.setOnClickListener {
            if (songList.isEmpty()) return@setOnClickListener

            if (isOnlinePlaying) {
                if (isPlayingNow) {
                    webPlayer?.evaluateJavascript("document.querySelectorAll('video').forEach(v => v.pause());", null)
                    isPlayingNow = false
                    btnPlayPause.setImageResource(android.R.drawable.ic_media_play)
                } else {
                    webPlayer?.evaluateJavascript("document.querySelectorAll('video').forEach(v => { v.muted = false; v.volume = 1.0; v.play(); });", null)
                    isPlayingNow = true
                    btnPlayPause.setImageResource(android.R.drawable.ic_media_pause)
                }
            } else {
                if (mediaPlayer == null) {
                    playSong(currentIndex)
                } else if (mediaPlayer?.isPlaying == true) {
                    mediaPlayer?.pause()
                    btnPlayPause.setImageResource(android.R.drawable.ic_media_play)
                } else {
                    mediaPlayer?.start()
                    btnPlayPause.setImageResource(android.R.drawable.ic_media_pause)
                }
            }
        }

        btnNext.setOnClickListener {
            if (songList.isNotEmpty()) {
                currentIndex = (currentIndex + 1) % songList.size
                playSong(currentIndex)
            }
        }
    }

    private fun updateHqUi() {
        if (isHighQuality) {
            txtHqDot.setTextColor(Color.parseColor("#FF7043"))
            txtHqLabel.setTextColor(Color.parseColor("#FF7043"))
            txtHqLabel.text = "HQ ON"
        } else {
            txtHqDot.setTextColor(Color.parseColor("#888888"))
            txtHqLabel.setTextColor(Color.parseColor("#888888"))
            txtHqLabel.text = "HQ OFF"
        }
    }

    private fun applyHqModeLive() {
        if (isOnlinePlaying) {
            val quality = if (isHighQuality) "'hd720', 'hd1080'" else "'small', 'medium'"
            webPlayer?.evaluateJavascript(
                "var p = document.getElementById('movie_player'); if(p && p.setPlaybackQualityRange){ p.setPlaybackQualityRange($quality); }",
                null
            )
        } else {
            loudnessEnhancer?.enabled = isHighQuality
            equalizer?.enabled = isHighQuality
        }
    }

    private fun setupAudioEffects(sessionId: Int) {
        try {
            loudnessEnhancer?.release()
            equalizer?.release()

            loudnessEnhancer = LoudnessEnhancer(sessionId).apply {
                setTargetGain(400)
                enabled = isHighQuality
            }

            equalizer = Equalizer(0, sessionId).apply {
                val bands = numberOfBands
                val minLevel = bandLevelRange[0]
                val maxLevel = bandLevelRange[1]
                for (i in 0 until bands) {
                    val freq = getCenterFreq(i.toShort()) / 1000
                    val boost = when {
                        freq <= 150 -> (maxLevel * 0.65).toInt()
                        freq >= 4000 -> (maxLevel * 0.55).toInt()
                        else -> (maxLevel * 0.15).toInt()
                    }
                    setBandLevel(i.toShort(), boost.coerceIn(minLevel.toInt(), maxLevel.toInt()).toShort())
                }
                enabled = isHighQuality
            }
        } catch (_: Exception) {
        }
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 102)
            }
        }
    }

    private fun startBackgroundService(title: String, artist: String) {
        val intent = Intent(this, MusicService::class.java).apply {
            putExtra("TITLE", title)
            putExtra("ARTIST", artist)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent)
        } else {
            startService(intent)
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupMobileWebPlayer() {
        webPlayer = BackgroundWebView(this).apply {
            alpha = 0.01f
            settings.javaScriptEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.domStorageEnabled = true
            settings.databaseEnabled = true
            settings.cacheMode = WebSettings.LOAD_DEFAULT
            settings.userAgentString = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
            webChromeClient = WebChromeClient()
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    if (url != null && url.contains("watch?v=")) {
                        val qualityRange = if (isHighQuality) "'hd720', 'hd1080'" else "'small', 'medium'"
                        val jsEnhanceAndBackground = """
                            (function() {
                                Object.defineProperty(document, 'hidden', { get: function() { return false; } });
                                Object.defineProperty(document, 'visibilityState', { get: function() { return 'visible'; } });
                                document.addEventListener('visibilitychange', function(e) {
                                    e.stopImmediatePropagation();
                                }, true);

                                var attempts = 0;
                                var timer = setInterval(function() {
                                    attempts++;
                                    var player = document.getElementById('movie_player');
                                    if (player && player.setPlaybackQualityRange) {
                                        player.setPlaybackQualityRange($qualityRange);
                                    }
                                    var v = document.querySelector('video');
                                    if (v) {
                                        v.muted = false;
                                        v.volume = 1.0;
                                        if (v.paused) v.play();
                                    }
                                    var unmuteBtn = document.querySelector('.ytp-unmute');
                                    if (unmuteBtn) unmuteBtn.click();
                                    if (attempts > 30) clearInterval(timer);
                                }, 400);
                            })();
                        """.trimIndent()
                        view?.evaluateJavascript(jsEnhanceAndBackground, null)
                    }
                }
            }
        }
        addContentView(webPlayer, ViewGroup.LayoutParams(320, 180))
    }

    private fun checkPermissionAndLoadOffline() {
        txtSectionTitle.text = "Your Offline Library"
        val permission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }

        if (checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(permission), 101)
        } else {
            loadSongsFromStorage()
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 101 && grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            loadSongsFromStorage()
        }
    }

    private fun loadSongsFromStorage() {
        songList.clear()
        val uri: Uri = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0"
        val cursor = contentResolver.query(uri, null, selection, null, "${MediaStore.Audio.Media.DATE_ADDED} DESC")

        cursor?.use {
            val titleCol = it.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val artistCol = it.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val dataCol = it.getColumnIndexOrThrow(MediaStore.Audio.Media.DATA)
            val albumCol = it.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)

            while (it.moveToNext()) {
                val title = it.getString(titleCol) ?: "Unknown"
                val artist = it.getString(artistCol) ?: "Unknown Artist"
                val path = it.getString(dataCol)
                val albumId = it.getLong(albumCol)
                songList.add(Song(title, artist, path, albumId, false, ""))
            }
        }
        updateListView()
    }

    private fun searchYouTubeDirect(query: String) {
        txtSectionTitle.text = "Searching: $query"
        loadingBar.visibility = View.VISIBLE
        songList.clear()
        updateListView()

        thread {
            try {
                val url = URL("https://www.youtube.com/youtubei/v1/search?prettyPrint=false")
                val conn = url.openConnection() as HttpURLConnection
                conn.requestMethod = "POST"
                conn.setRequestProperty("Content-Type", "application/json")
                conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                conn.doOutput = true
                conn.connectTimeout = 10000
                conn.readTimeout = 10000

                val clientJson = JSONObject()
                clientJson.put("clientName", "WEB")
                clientJson.put("clientVersion", "2.20250101.00.00")

                val contextJson = JSONObject()
                contextJson.put("client", clientJson)

                val payload = JSONObject()
                payload.put("context", contextJson)
                payload.put("query", "$query song")

                OutputStreamWriter(conn.outputStream).use { it.write(payload.toString()) }
                val response = conn.inputStream.bufferedReader().readText()
                val root = JSONObject(response)

                val results = ArrayList<Song>()
                extractVideos(root, results)

                runOnUiThread {
                    loadingBar.visibility = View.GONE
                    txtSectionTitle.text = "Online Results: $query"
                    songList.clear()
                    songList.addAll(results)
                    updateListView()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    loadingBar.visibility = View.GONE
                    Toast.makeText(this, "Search error: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun extractVideos(node: Any?, results: ArrayList<Song>) {
        if (node == null || results.size >= 25) return
        if (node is JSONObject) {
            if (node.has("videoRenderer")) {
                val vr = node.optJSONObject("videoRenderer") ?: return
                val videoId = vr.optString("videoId", "")
                val titleRuns = vr.optJSONObject("title")?.optJSONArray("runs")
                val title = if (titleRuns != null && titleRuns.length() > 0) {
                    titleRuns.optJSONObject(0)?.optString("text", "Unknown") ?: "Unknown"
                } else {
                    "Unknown"
                }
                val ownerRuns = vr.optJSONObject("ownerText")?.optJSONArray("runs")
                val artist = if (ownerRuns != null && ownerRuns.length() > 0) {
                    ownerRuns.optJSONObject(0)?.optString("text", "YouTube") ?: "YouTube"
                } else {
                    "YouTube"
                }
                val thumbs = vr.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
                val thumbUrl = if (thumbs != null && thumbs.length() > 0) {
                    thumbs.optJSONObject(0)?.optString("url", "") ?: ""
                } else {
                    ""
                }

                if (videoId.isNotEmpty() && results.none { it.pathOrId == videoId }) {
                    results.add(Song(title, artist, videoId, 0L, true, thumbUrl))
                }
            } else {
                val keys = node.keys()
                while (keys.hasNext()) {
                    extractVideos(node.opt(keys.next()), results)
                }
            }
        } else if (node is JSONArray) {
            for (i in 0 until node.length()) {
                extractVideos(node.opt(i), results)
            }
        }
    }

    private fun updateListView() {
        songListView.adapter = object : BaseAdapter() {
            override fun getCount(): Int = songList.size
            override fun getItem(position: Int): Any = songList[position]
            override fun getItemId(position: Int): Long = position.toLong()

            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val view = convertView ?: LayoutInflater.from(this@MainActivity).inflate(R.layout.item_song, parent, false)
                val song = songList[position]

                view.findViewById<TextView>(R.id.txtSongTitle).text = song.title
                view.findViewById<TextView>(R.id.txtSongArtist).text = song.artist

                val imgView = view.findViewById<ImageView>(R.id.imgSongArt)
                imgView.setImageResource(android.R.drawable.ic_media_play)

                if (!song.isOnline) {
                    getLocalAlbumArt(song)?.let { imgView.setImageBitmap(it) }
                } else if (song.thumbUrl.isNotEmpty()) {
                    loadOnlineThumb(song.thumbUrl, imgView)
                }
                return view
            }
        }
    }

    private fun playSong(index: Int) {
        val song = songList[index]
        currentSongTitle.text = song.title
        currentSongArtist.text = song.artist
        startBackgroundService(song.title, song.artist)

        if (!song.isOnline) {
            isOnlinePlaying = false
            webPlayer?.loadUrl("about:blank")
            mediaPlayer?.release()
            mediaPlayer = MediaPlayer().apply {
                setDataSource(song.pathOrId)
                prepare()
                start()
                setupAudioEffects(audioSessionId)
                setOnCompletionListener { btnNext.performClick() }
            }
            btnPlayPause.setImageResource(android.R.drawable.ic_media_pause)
            
