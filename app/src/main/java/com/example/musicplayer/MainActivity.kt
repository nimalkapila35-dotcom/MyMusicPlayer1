package com.example.musicplayer

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioAttributes
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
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

    private var songList = ArrayList<Song>()
    private var mediaPlayer: MediaPlayer? = null
    private var currentIndex = 0
    private val localArtCache = HashMap<Long, Bitmap?>()
    private val onlineArtCache = HashMap<String, Bitmap?>()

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
            if (mediaPlayer == null && songList.isNotEmpty()) {
                playSong(currentIndex)
            } else if (mediaPlayer?.isPlaying == true) {
                mediaPlayer?.pause()
                btnPlayPause.setImageResource(android.R.drawable.ic_media_play)
            } else {
                mediaPlayer?.start()
                btnPlayPause.setImageResource(android.R.drawable.ic_media_pause)
            }
        }

        btnNext.setOnClickListener {
            if (songList.isNotEmpty()) {
                currentIndex = (currentIndex + 1) % songList.size
                playSong(currentIndex)
            }
        }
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
                songList.add(Song(title, artist, path, albumId, isOnline = false))
            }
        }
        updateListView()
    }

    // Direct YouTube InnerTube Search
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

                val payload = JSONObject().apply {
                    put("context", JSONObject().apply {
                        put("client", JSONObject().apply {
                            put("clientName", "WEB")
                            put("clientVersion", "2.20250101.00.00")
                        })
                    })
                    put("query", "$query song")
                }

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
                    if (results.isEmpty()) {
                        Toast.makeText(this, "No songs found", Toast.LENGTH_SHORT).show()
                    }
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
        if (results.size >= 25) return
        when (node) {
            is JSONObject -> {
                if (node.has("videoRenderer")) {
                    val vr = node.getJSONObject("videoRenderer")
                    val videoId = vr.optString("videoId", "")
                    val title = vr.optJSONObject("title")?.optJSONArray("runs")?.optJSONObject(0)?.optString("text") ?: "Unknown"
                    val artist = vr.optJSONObject("ownerText")?.optJSONArray("runs")?.optJSONObject(0)?.optString("text") ?: "YouTube"
                    val thumbs = vr.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
                    val thumbUrl = if (thumbs != null && thumbs.length() > 0) thumbs.getJSONObject(0).optString("url", "") else ""

                    if (videoId.isNotEmpty() && results.none { it.pathOrId == videoId }) {
                        results.add(Song(title, artist, videoId, 0L, isOnline = true, thumbUrl = thumbUrl))
                    }
                } else {
                    val keys = node.keys()
                    while (keys.hasNext()) {
                        extractVideos(node.get(keys.next()), results)
                    }
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    extractVideos(node.get(i), results)
                }
            }
        }
    }

    private fun fetchDirectAudioStream(videoId: String): Pair<String, String>? {
        val clients = listOf(
            Triple("ANDROID_VR", "1.60.19", "com.google.android.apps.youtube.vr.oculus/1.60.19 (Linux; U; Android 12L; Quest 3 Build/SQ3A.220605.009.A1) gzip"),
            Triple("IOS", "19.45.4", "com.google.ios.youtube/19.45.4 (iPhone16,2; U; CPU iOS 18_1_0 like Mac OS X;)")
        )

        for ((clientName, clientVersion, userAgent) in clients) {
            try {
                val url = URL("https://www.youtube.com/youtubei/v1/player?prettyPrint=false")
                val conn = url.openConnection() as HttpURLConnection
                conn.requestMethod = "POST"
                conn.setRequestProperty("Content-Type", "application/json")
                conn.setRequestProperty("User-Agent", userAgent)
                conn.doOutput = true
                conn.connectTimeout = 10000

                val clientObj = JSONObject().apply {
                    put("clientName", clientName)
                    put("clientVersion", clientVersion)
                    if (clientName == "ANDROID_VR") {
                        put("deviceMake", "Oculus")
                        put("deviceModel", "Quest 3")
                        put("osName", "Android")
                        put("osVersion", "12L")
                    }
                }

                val payload = JSONObject().apply {
                    put("context", JSONObject().apply { put("client", clientObj) })
                    put("videoId", videoId)
                }

                OutputStreamWriter(conn.outputStream).use { it.write(payload.toString()) }
                val json = JSONObject(conn.inputStream.bufferedReader().readText())
                val adaptive = json.optJSONObject("streamingData")?.optJSONArray("adaptiveFormats") ?: continue

                for (i in 0 until adaptive.length()) {
                    val fmt = adaptive.getJSONObject(i)
                    val mime = fmt.optString("mimeType", "")
                    val streamUrl = fmt.optString("url", "")
                    if (mime.startsWith("audio/mp4") && streamUrl.isNotEmpty()) {
                        return Pair(streamUrl, userAgent)
                    }
                }
            } catch (_: Exception) {}
        }
        return null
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
        currentSongArtist.text = if (song.isOnline) "Connecting to YouTube..." else song.artist

        if (!song.isOnline) {
            mediaPlayer?.release()
            mediaPlayer = MediaPlayer().apply {
                setDataSource(song.pathOrId)
                prepare()
                start()
                setOnCompletionListener { btnNext.performClick() }
            }
            btnPlayPause.setImageResource(android.R.drawable.ic_media_pause)
            getLocalAlbumArt(song)?.let { imgMiniArt.setImageBitmap(it) }
        } else {
            loadOnlineThumb(song.thumbUrl, imgMiniArt)
            thread {
                val streamData = fetchDirectAudioStream(song.pathOrId)
                runOnUiThread {
                    if (streamData != null) {
                        val (streamUrl, userAgent) = streamData
                        try {
                            mediaPlayer?.release()
                            mediaPlayer = MediaPlayer().apply {
                                setAudioAttributes(
                                    AudioAttributes.Builder()
                                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                                        .setUsage(AudioAttributes.USAGE_MEDIA)
                                        .build()
                                )
                                setDataSource(this@MainActivity, Uri.parse(streamUrl), mapOf("User-Agent" to userAgent))
                                prepareAsync()
                                setOnPreparedListener {
                                    start()
                                    currentSongArtist.text = song.artist
                                    btnPlayPause.setImageResource(android.R.drawable.ic_media_pause)
                                }
                                setOnCompletionListener { btnNext.performClick() }
                            }
                        } catch (e: Exception) {
                            currentSongArtist.text = "Playback error"
                        }
                    } else {
                        currentSongArtist.text = "Stream unavailable"
                        Toast.makeText(this, "Could not load this song. Try another.", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    private fun getLocalAlbumArt(song: Song): Bitmap? {
        if (localArtCache.containsKey(song.albumId)) return localArtCache[song.albumId]
        var bitmap: Bitmap? = null
        try {
            val retriever = MediaMetadataRetriever()
            retriever.setDataSource(song.pathOrId)
            val bytes = retriever.embeddedPicture
            if (bytes != null) bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            retriever.release()
        } catch (_: Exception) {}
        localArtCache[song.albumId] = bitmap
        return bitmap
    }

    private fun loadOnlineThumb(urlStr: String, imageView: ImageView) {
        if (urlStr.isEmpty()) return
        if (onlineArtCache.containsKey(urlStr)) {
            imageView.setImageBitmap(onlineArtCache[urlStr])
            return
        }
        thread {
            try {
                val bmp = BitmapFactory.decodeStream(URL(urlStr).openStream())
                onlineArtCache[urlStr] = bmp
                runOnUiThread { imageView.setImageBitmap(bmp) }
            } catch (_: Exception) {}
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        mediaPlayer?.release()
    }
}
)
                prepare()
                start()
                setOnCompletionListener { btnNext.performClick() }
            }
            btnPlayPause.setImageResource(android.R.drawable.ic_media_pause)
            getLocalAlbumArt(song)?.let { imgMiniArt.setImageBitmap(it) }
        } else {
            loadOnlineThumb(song.thumbUrl, imgMiniArt)
            thread {
                var streamUrl: String? = null
                for (baseUrl in apiInstances) {
                    try {
                        val url = URL("$baseUrl/streams/${song.pathOrId}")
                        val conn = url.openConnection() as HttpURLConnection
                        conn.connectTimeout = 8000
                        val json = JSONObject(conn.inputStream.bufferedReader().readText())
                        val audioStreams = json.getJSONArray("audioStreams")
                        if (audioStreams.length() > 0) {
                            streamUrl = audioStreams.getJSONObject(0).getString("url")
                            break
                        }
                    } catch (_: Exception) {}
                }

                runOnUiThread {
                    if (streamUrl != null) {
                        try {
                            mediaPlayer?.release()
                            mediaPlayer = MediaPlayer().apply {
                                setAudioAttributes(
                                    AudioAttributes.Builder()
                                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                                        .setUsage(AudioAttributes.USAGE_MEDIA)
                                        .build()
                                )
                                setDataSource(streamUrl)
                                prepareAsync()
                                setOnPreparedListener {
                                    start()
                                    currentSongArtist.text = song.artist
                                    btnPlayPause.setImageResource(android.R.drawable.ic_media_pause)
                                }
                                setOnCompletionListener { btnNext.performClick() }
                            }
                        } catch (e: Exception) {
                            currentSongArtist.text = "Playback error"
                        }
                    } else {
                        currentSongArtist.text = "Stream unavailable"
                        Toast.makeText(this, "Failed to load audio stream", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    private fun getLocalAlbumArt(song: Song): Bitmap? {
        if (localArtCache.containsKey(song.albumId)) return localArtCache[song.albumId]
        var bitmap: Bitmap? = null
        try {
            val retriever = MediaMetadataRetriever()
            retriever.setDataSource(song.pathOrId)
            val bytes = retriever.embeddedPicture
            if (bytes != null) bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            retriever.release()
        } catch (_: Exception) {}
        localArtCache[song.albumId] = bitmap
        return bitmap
    }

    private fun loadOnlineThumb(urlStr: String, imageView: ImageView) {
        if (urlStr.isEmpty()) return
        if (onlineArtCache.containsKey(urlStr)) {
            imageView.setImageBitmap(onlineArtCache[urlStr])
            return
        }
        thread {
            try {
                val bmp = BitmapFactory.decodeStream(URL(urlStr).openStream())
                onlineArtCache[urlStr] = bmp
                runOnUiThread { imageView.setImageBitmap(bmp) }
            } catch (_: Exception) {}
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        mediaPlayer?.release()
    }
}
