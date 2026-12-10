package com.example.musicplayer

import android.Manifest
import android.app.Activity
import android.content.ContentUris
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.*
import java.util.Calendar

data class Song(val title: String, val artist: String, val path: String, val albumId: Long)

class MainActivity : Activity() {

    private lateinit var songListView: ListView
    private lateinit var currentSongTitle: TextView
    private lateinit var currentSongArtist: TextView
    private lateinit var imgMiniArt: ImageView
    private lateinit var imgMixCover: ImageView
    private lateinit var txtMixArtists: TextView
    private lateinit var txtGreeting: TextView
    private lateinit var btnPlayPause: ImageButton
    private lateinit var btnNext: ImageButton

    private var songList = ArrayList<Song>()
    private var mediaPlayer: MediaPlayer? = null
    private var currentIndex = 0
    private val artCache = HashMap<Long, Bitmap?>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        songListView = findViewById(R.id.songListView)
        currentSongTitle = findViewById(R.id.currentSongTitle)
        currentSongArtist = findViewById(R.id.currentSongArtist)
        imgMiniArt = findViewById(R.id.imgMiniArt)
        imgMixCover = findViewById(R.id.imgMixCover)
        txtMixArtists = findViewById(R.id.txtMixArtists)
        txtGreeting = findViewById(R.id.txtGreeting)
        btnPlayPause = findViewById(R.id.btnPlayPause)
        btnNext = findViewById(R.id.btnNext)

        setGreetingText()
        checkPermissionAndLoadSongs()

        songListView.setOnItemClickListener { _, _, position, _ ->
            currentIndex = position
            playSong(currentIndex)
        }

        findViewById<LinearLayout>(R.id.cardDailyMix).setOnClickListener {
            if (songList.isNotEmpty()) {
                currentIndex = (0 until songList.size).random()
                playSong(currentIndex)
            }
        }

        findViewById<TextView>(R.id.navShuffle).setOnClickListener {
            if (songList.isNotEmpty()) {
                currentIndex = (0 until songList.size).random()
                playSong(currentIndex)
                Toast.makeText(this, "Shuffling library", Toast.LENGTH_SHORT).show()
            }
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

    private fun setGreetingText() {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        txtGreeting.text = when (hour) {
            in 5..11 -> "Good morning"
            in 12..16 -> "Good afternoon"
            in 17..21 -> "Good evening"
            else -> "Late night"
        }
    }

    private fun checkPermissionAndLoadSongs() {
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
        } else {
            Toast.makeText(this, "Permission denied", Toast.LENGTH_SHORT).show()
        }
    }

    private fun loadSongsFromStorage() {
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
                songList.add(Song(title, artist, path, albumId))
            }
        }

        if (songList.isNotEmpty()) {
            val artists = songList.map { it.artist }.distinct().take(3).joinToString(", ")
            txtMixArtists.text = "$artists and more"
            getAlbumArt(songList[0])?.let { imgMixCover.setImageBitmap(it) }
        }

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
                val art = getAlbumArt(song)
                if (art != null) {
                    imgView.setImageBitmap(art)
                } else {
                    imgView.setImageResource(android.R.drawable.ic_media_play)
                }
                return view
            }
        }
    }

    private fun getAlbumArt(song: Song): Bitmap? {
        if (artCache.containsKey(song.albumId)) return artCache[song.albumId]
        var bitmap: Bitmap? = null
        try {
            val retriever = MediaMetadataRetriever()
            retriever.setDataSource(song.path)
            val bytes = retriever.embeddedPicture
            if (bytes != null) {
                bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            }
            retriever.release()
        } catch (_: Exception) {}
        artCache[song.albumId] = bitmap
        return bitmap
    }

    private fun playSong(index: Int) {
        mediaPlayer?.release()
        val song = songList[index]
        mediaPlayer = MediaPlayer().apply {
            setDataSource(song.path)
            prepare()
            start()
            setOnCompletionListener {
                btnNext.performClick()
            }
        }
        currentSongTitle.text = song.title
        currentSongArtist.text = song.artist
        btnPlayPause.setImageResource(android.R.drawable.ic_media_pause)

        val art = getAlbumArt(song)
        if (art != null) {
            imgMiniArt.setImageBitmap(art)
        } else {
            imgMiniArt.setImageResource(android.R.drawable.ic_media_play)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        mediaPlayer?.release()
    }
}
