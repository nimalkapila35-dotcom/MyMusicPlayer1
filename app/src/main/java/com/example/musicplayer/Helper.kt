package com.example.musicplayer

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.media.MediaMetadataRetriever
import android.view.View
import android.widget.ImageView
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

private val localArtCache = ConcurrentHashMap<Long, Bitmap>()
private val onlineArtCache = ConcurrentHashMap<String, Bitmap>()
private val imageExecutor = Executors.newFixedThreadPool(4)

fun getLocalAlbumArt(song: Song): Bitmap? {
    localArtCache[song.albumId]?.let { return it }
    var bitmap: Bitmap? = null
    try {
        val retriever = MediaMetadataRetriever()
        retriever.setDataSource(song.pathOrId)
        val bytes = retriever.embeddedPicture
        if (bytes != null) bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        retriever.release()
    } catch (_: Exception) {}
    if (bitmap != null) localArtCache[song.albumId] = bitmap
    return bitmap
}

fun Activity.loadOnlineThumb(urlStr: String, imageView: ImageView, highRes: Boolean = false, onBitmapLoaded: ((Bitmap) -> Unit)? = null) {
    if (urlStr.isEmpty()) return
    val videoId = Regex("/vi/([a-zA-Z0-9_-]{11})/").find(urlStr)?.groupValues?.get(1)
    val cacheKey = (videoId ?: urlStr) + if (highRes) "_hd" else "_hq"

    onlineArtCache[cacheKey]?.let { cached ->
        imageView.setImageBitmap(cached)
        onBitmapLoaded?.invoke(cached)
        return
    }

    imageView.tag = cacheKey
    imageExecutor.execute {
        var bmp: Bitmap? = null
        if (videoId != null) {
            val primaryUrl = if (highRes) "https://i.ytimg.com/vi/$videoId/maxresdefault.jpg" else "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"
            bmp = downloadBitmapFast(primaryUrl)
            if (bmp == null && highRes) bmp = downloadBitmapFast("https://i.ytimg.com/vi/$videoId/hqdefault.jpg")
        }
        if (bmp == null) bmp = downloadBitmapFast(urlStr)

        if (bmp != null) {
            onlineArtCache[cacheKey] = bmp
            runOnUiThread {
                if (imageView.tag == cacheKey) imageView.setImageBitmap(bmp)
                onBitmapLoaded?.invoke(bmp)
            }
        }
    }
}

private fun downloadBitmapFast(url: String): Bitmap? {
    return try {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply { connectTimeout = 4000; readTimeout = 4000; useCaches = true }
        conn.inputStream.use { BitmapFactory.decodeStream(it) }
    } catch (_: Exception) { null }
}

fun animateAmbientBackground(view: View, bitmap: Bitmap?) {
    var targetColor = Color.parseColor("#261815")
    if (bitmap != null) {
        try {
            val scaled = Bitmap.createScaledBitmap(bitmap, 8, 8, true)
            var r = 0; var g = 0; var b = 0; var count = 0
            for (x in 0 until 8) {
                for (y in 0 until 8) {
                    val px = scaled.getPixel(x, y)
                    r += Color.red(px); g += Color.green(px); b += Color.blue(px); count++
                }
            }
            targetColor = Color.rgb(((r / count) * 0.45).toInt(), ((g / count) * 0.45).toInt(), ((b / count) * 0.45).toInt())
        } catch (_: Exception) {}
    }

    val startColor = (view.tag as? Int) ?: Color.parseColor("#121212")
    view.tag = targetColor
    ValueAnimator.ofObject(ArgbEvaluator(), startColor, targetColor).apply {
        duration = 550
        addUpdateListener { anim ->
            val c = anim.animatedValue as Int
            view.background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(c, Color.parseColor("#0D0D0D")))
        }
        start()
    }
}

fun Context.saveSongListCache(key: String, songs: List<Song>) {
    val arr = JSONArray()
    songs.forEach { s ->
        arr.put(JSONObject().apply {
            put("t", s.title); put("a", s.artist); put("id", s.pathOrId)
            put("al", s.albumId); put("on", s.isOnline); put("u", s.thumbUrl)
        })
    }
    getSharedPreferences("MIHIX_PREFS", Context.MODE_PRIVATE).edit().putString(key, arr.toString()).apply()
}

fun Context.getCachedSongList(key: String): ArrayList<Song> {
    val result = ArrayList<Song>()
    val raw = getSharedPreferences("MIHIX_PREFS", Context.MODE_PRIVATE).getString(key, "[]") ?: "[]"
    try {
        val arr = JSONArray(raw)
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            result.add(Song(
                o.getString("t"), o.getString("a"), o.getString("id"),
                o.optLong("al", 0L), o.optBoolean("on", true), o.optString("u", "")
            ))
        }
    } catch (_: Exception) {}
    return result
}

fun Context.saveRecentSong(song: Song) {
    if (!song.isOnline) return
    val prefs = getSharedPreferences("MIHIX_PREFS", Context.MODE_PRIVATE)
    val list = getRecentSongs().filter { it.pathOrId != song.pathOrId }.toMutableList()
    list.add(0, song)
    if (list.size > 12) list.subList(12, list.size).clear()
    saveSongListCache("RECENT_SONGS", list)
    prefs.edit().putString("LAST_TASTE", song.title).apply()
}

fun Context.getRecentSongs(): ArrayList<Song> = getCachedSongList("RECENT_SONGS")

// ❤️ LIKED SONGS (FAVOURITES)
fun Context.isSongLiked(song: Song): Boolean = getLikedSongs().any { it.pathOrId == song.pathOrId }

fun Context.toggleLikeSong(song: Song): Boolean {
    val list = getLikedSongs().toMutableList()
    val exists = list.any { it.pathOrId == song.pathOrId }
    if (exists) list.removeAll { it.pathOrId == song.pathOrId } else list.add(0, song)
    saveSongListCache("LIKED_SONGS", list)
    return !exists
}

fun Context.getLikedSongs(): ArrayList<Song> = getCachedSongList("LIKED_SONGS")

// 📂 CUSTOM PLAYLISTS
fun Context.getAllPlaylistNames(): ArrayList<String> {
    val names = ArrayList<String>()
    val raw = getSharedPreferences("MIHIX_PREFS", Context.MODE_PRIVATE).getString("PLAYLIST_NAMES", "[]") ?: "[]"
    try {
        val arr = JSONArray(raw)
        for (i in 0 until arr.length()) names.add(arr.getString(i))
    } catch (_: Exception) {}
    return names
}

fun Context.createCustomPlaylist(name: String) {
    val clean = name.trim()
    if (clean.isEmpty()) return
    val names = getAllPlaylistNames()
    if (names.none { it.equals(clean, ignoreCase = true) }) {
        names.add(0, clean)
        val arr = JSONArray().apply { names.forEach { put(it) } }
        getSharedPreferences("MIHIX_PREFS", Context.MODE_PRIVATE).edit().putString("PLAYLIST_NAMES", arr.toString()).apply()
    }
}

fun Context.getPlaylistSongs(playlistName: String): ArrayList<Song> = getCachedSongList("PL_$playlistName")

fun Context.addSongToPlaylist(playlistName: String, song: Song) {
    createCustomPlaylist(playlistName)
    val list = getPlaylistSongs(playlistName).filter { it.pathOrId != song.pathOrId }.toMutableList()
    list.add(0, song)
    saveSongListCache("PL_$playlistName", list)
}

fun Context.deleteCustomPlaylist(playlistName: String) {
    val names = getAllPlaylistNames().filter { it != playlistName }
    val arr = JSONArray().apply { names.forEach { put(it) } }
    getSharedPreferences("MIHIX_PREFS", Context.MODE_PRIVATE).edit()
        .putString("PLAYLIST_NAMES", arr.toString())
        .remove("PL_$playlistName")
        .apply()
}
