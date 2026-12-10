package com.example.musicplayer

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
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
        if (visibility != View.GONE) super.onWindowVisibilityChanged(View.VISIBLE)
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
            Toast.makeText(this, if (isHighQuality) "HQ Audio ON" else "HQ Audio OFF", Toast.LENGTH_SHORT).show()
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 102)
        }

        setupMobileWebPlayer()
        checkPermissionAndLoadOffline()

        findViewById<TextView>(R.id.btnSearch).setOnClickListener {
            val q = edtSearch.text.toString().trim()
            if (q.isNotEmpty()) searchYouTubeDirect(q)
        }

        edtSearch.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                val q = edtSearch.text.toString().trim()
                if (q.isNotEmpty()) searchYouTubeDirect(q)
                true
            } else false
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
                if (mediaPlayer == null) playSong(currentIndex)
                else if (mediaPlayer?.isPlaying == true) {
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
        val color = Color.parseColor(if (isHighQuality) "#FF7043" else "#888888")
        txtHqDot.setTextColor(color)
        txtHqLabel.setTextColor(color)
        txtHqLabel.text = if (isHighQuality) "HQ ON" else "HQ OFF"
    }

    private fun applyHqModeLive() {
        if (isOnlinePlaying) {
            val q = if (isHighQuality) "'hd720', 'hd1080'" else "'small', 'medium'"
            webPlayer?.evaluateJavascript("var p=document.getElementById('movie_player');if(p&&p.setPlaybackQualityRange)p.setPlaybackQualityRange($q);", null)
        } else {
            loudnessEnhancer?.enabled = isHighQuality
            equalizer?.enabled = isHighQuality
        }
    }

    private fun setupAudioEffects(sessionId: Int) {
        try {
            loudnessEnhancer?.release()
            equalizer?.release()
            loudnessEnhancer = LoudnessEnhancer(sessionId).apply { setTargetGain(400); enabled = isHighQuality }
            equalizer = Equalizer(0, sessionId).apply {
                val minL = bandLevelRange[0].toInt()
                val maxL = bandLevelRange[1].toInt()
                for (i in 0 until numberOfBands) {
                    val freq = getCenterFreq(i.toShort()) / 1000
                    val boost = when {
                        freq <= 150 -> (maxL * 0.65).toInt()
                        freq >= 4000 -> (maxL * 0.55).toInt()
                        else -> (maxL * 0.15).toInt()
                    }
                    setBandLevel(i.toShort(), boost.coerceIn(minL, maxL).toShort())
                }
                enabled = isHighQuality
            }
        } catch (_: Exception) {}
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupMobileWebPlayer() {
        webPlayer = BackgroundWebView(this).apply {
            alpha = 0.01f
            settings.javaScriptEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.domStorageEnabled = true
            settings.cacheMode = WebSettings.LOAD_DEFAULT
            settings.userAgentString = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
            webChromeClient = WebChromeClient()
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    if (url != null && url.contains("watch?v=")) {
                        val qRange = if (isHighQuality) "'hd720', 'hd1080'" else "'small', 'medium'"
                        val js = """
                            (function(){
                                Object.defineProperty(document,'hidden',{get:function(){return false;}});
                                Object.defineProperty(document,'visibilityState',{get:function(){return 'visible';}});
                                document.addEventListener('visibilitychange',function(e){e.stopImmediatePropagation();},true);
                                var a=0,t=setInterval(function(){
                                    a++;
                                    var p=document.getElementById('movie_player');
                                    if(p&&p.setPlaybackQualityRange)p.setPlaybackQualityRange($qRange);
                                    var v=document.querySelector('video');
                                    if(v){v.muted=false;v.volume=1.0;if(v.paused)v.play();}
                                    var u=document.querySelector('.ytp-unmute');if(u)u.click();
                                    if(a>30)clearInterval(t);
                                },400);
                            })();
                        """.trimIndent()
                        view?.evaluateJavascript(js, null)
                    }
                }
            }
        }
        addContentView(webPlayer, ViewGroup.LayoutParams(320, 180))
    }

    private fun checkPermissionAndLoadOffline() {
        txtSectionTitle.text = "Your Offline Library"
        val perm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE
        if (checkSelfPermission(perm) != PackageManager.PERMISSION_GRANTED) requestPermissions(arrayOf(perm), 101)
        else loadSongsFromStorage()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 101 && grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) loadSongsFromStorage()
    }

    private fun loadSongsFromStorage() {
        songList.clear()
        val cursor = contentResolver.query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, null, "${MediaStore.Audio.Media.IS_MUSIC} != 0", null, "${MediaStore.Audio.Media.DATE_ADDED} DESC")
        cursor?.use {
            val tCol = it.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val aCol = it.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val dCol = it.getColumnIndexOrThrow(MediaStore.Audio.Media.DATA)
            val alCol = it.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
            while (it.moveToNext()) songList.add(Song(it.getString(tCol) ?: "Unknown", it.getString(aCol) ?: "Unknown", it.getString(dCol), it.getLong(alCol)))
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
                val conn = (URL("https://www.youtube.com/youtubei/v1/search?prettyPrint=false").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    setRequestProperty("Content-Type", "application/json")
                    setRequestProperty("User-Agent", "Mozilla/5.0")
                    doOutput = true
                }
                val payload = JSONObject().put("context", JSONObject().put("client", JSONObject().put("clientName", "WEB").put("clientVersion", "2.20250101.00.00"))).put("query", "$query song")
                OutputStreamWriter(conn.outputStream).use { it.write(payload.toString()) }
                val results = ArrayList<Song>()
                extractVideos(JSONObject(conn.inputStream.bufferedReader().readText()), results)
                runOnUiThread {
                    loadingBar.visibility = View.GONE
                    txtSectionTitle.text = "Online Results: $query"
                    songList.clear()
                    songList.addAll(results)
                    updateListView()
                }
            } catch (e: Exception) {
                runOnUiThread { loadingBar.visibility = View.GONE; Toast.makeText(this, "Error: ${e.message}", Toast.LENGTH_SHORT).show() }
            }
        }
    }

    private fun extractVideos(node: Any?, results: ArrayList<Song>) {
        if (node == null || results.size >= 25) return
        if (node is JSONObject) {
            if (node.has("videoRenderer")) {
                val vr = node.optJSONObject("videoRenderer") ?: return
                val id = vr.optString("videoId", "")
                val title = vr.optJSONObject("title")?.optJSONArray("runs")?.optJSONObject(0)?.optString("text") ?: "Unknown"
                val artist = vr.optJSONObject("ownerText")?.optJSONArray("runs")?.optJSONObject(0)?.optString("text") ?: "YouTube"
                val thumb = vr.optJSONObject("thumbnail")?.optJSONArray("thumbnails")?.optJSONObject(0)?.optString("url") ?: ""
                if (id.isNotEmpty() && results.none { it.pathOrId == id }) results.add(Song(title, artist, id, 0L, true, thumb))
            } else {
                val keys = node.keys()
                while (keys.hasNext()) extractVideos(node.opt(keys.next()), results)
            }
        } else if (node is JSONArray) {
            for (i in 0 until node.length()) extractVideos(node.opt(i), results)
        }
    }

    private fun updateListView() {
        songListView.adapter = object : BaseAdapter() {
            override fun getCount(): Int = songList.size
            override fun getItem(p: Int): Any = songList[p]
            override fun getItemId(p: Int): Long = p.toLong()
            override fun getView(p: Int, cv: View?, parent: ViewGroup): View {
                val v = cv ?: LayoutInflater.from(this@MainActivity).inflate(R.layout.item_song, parent, false)
                val s = songList[p]
                v.findViewById<TextView>(R.id.txtSongTitle).text = s.title
                v.findViewById<TextView>(R.id.txtSongArtist).text = s.artist
                val img = v.findViewById<ImageView>(R.id.imgSongArt)
                img.setImageResource(android.R.drawable.ic_media_play)
                if (!s.isOnline) getLocalAlbumArt(s)?.let { img.setImageBitmap(it) }
                else loadOnlineThumb(s.thumbUrl, img)
                return v
            }
        }
    }

    private fun playSong(index: Int) {
        val song = songList[index]
        currentSongTitle.text = song.title
        currentSongArtist.text = song.artist
        val intent = Intent(this, MusicService::class.java).putExtra("TITLE", song.title).putExtra("ARTIST", song.artist)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(intent) else startService(intent)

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
            getLocalAlbumArt(song)?.let { imgMiniArt.setImageBitmap(it) }
        } else {
            isOnlinePlaying = true
            isPlayingNow = true
            loudnessEnhancer?.release()
            equalizer?.release()
            mediaPlayer?.release()
            mediaPlayer = null
            loadOnlineThumb(song.thumbUrl, imgMiniArt)
            btnPlayPause.setImageResource(android.R.drawable.ic_media_pause)
            webPlayer?.loadUrl("https://m.youtube.com/watch?v=${song.pathOrId}")
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        stopService(Intent(this, MusicService::class.java))
        loudnessEnhancer?.release()
        equalizer?.release()
        mediaPlayer?.release()
        webPlayer?.destroy()
    }
}
