package com.example.musicplayer

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.media.MediaMetadataRetriever
import android.view.View
import android.widget.ImageView
import org.json.JSONArray
import org.json.JSONObject
import java.net.URL
import kotlin.concurrent.thread

private val localArtCache = HashMap<Long, Bitmap?>()
private val onlineArtCache = HashMap<String, Bitmap?>()

fun getLocalAlbumArt(song: Song): Bitmap? {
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

fun Activity.loadOnlineThumb(urlStr: String, imageView: ImageView, onBitmapLoaded: ((Bitmap) -> Unit)? = null) {
    if (urlStr.isEmpty()) return
    val videoId = Regex("/vi/([a-zA-Z0-9_-]{11})/").find(urlStr)?.groupValues?.get(1)
    val cacheKey = videoId ?: urlStr

    if (onlineArtCache.containsKey(cacheKey)) {
        val cached = onlineArtCache[cacheKey]
        if (cached != null) {
            imageView.setImageBitmap(cached)
            onBitmapLoaded?.invoke(cached)
        }
        return
    }

    thread {
        var bmp: Bitmap? = null
        if (videoId != null) {
            try { bmp = BitmapFactory.decodeStream(URL("https://i.ytimg.com/vi/$videoId/maxresdefault.jpg").openStream()) } catch (_: Exception) {}
            if (bmp == null) {
                try { bmp = BitmapFactory.decodeStream(URL("https://i.ytimg.com/vi/$videoId/hqdefault.jpg").openStream()) } catch (_: Exception) {}
            }
        }
        if (bmp == null) {
            try { bmp = BitmapFactory.decodeStream(URL(urlStr).openStream()) } catch (_: Exception) {}
        }
        if (bmp != null) {
            onlineArtCache[cacheKey] = bmp
            runOnUiThread {
                imageView.setImageBitmap(bmp)
                onBitmapLoaded?.invoke(bmp)
            }
        }
    }
}

// Extract dominant color from album art and smoothly animate gradient background
fun animateAmbientBackground(view: View, bitmap: Bitmap?) {
    var targetColor = Color.parseColor("#261815")
    if (bitmap != null) {
        try {
            val scaled = Bitmap.createScaledBitmap(bitmap, 10, 10, true)
            var r = 0; var g = 0; var b = 0; var count = 0
            for (x in 0 until 10) {
                for (y in 0 until 10) {
                    val px = scaled.getPixel(x, y)
                    r += Color.red(px); g += Color.green(px); b += Color.blue(px); count++
                }
            }
            // Darken slightly so white text stays crisp and readable
            targetColor = Color.rgb(((r / count) * 0.45).toInt(), ((g / count) * 0.45).toInt(), ((b / count) * 0.45).toInt())
        } catch (_: Exception) {}
    }

    val startColor = (view.tag as? Int) ?: Color.parseColor("#121212")
    view.tag = targetColor

    ValueAnimator.ofObject(ArgbEvaluator(), startColor, targetColor).apply {
        duration = 650
        addUpdateListener { anim ->
            val c = anim.animatedValue as Int
            val grad = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(c, Color.parseColor("#0D0D0D"))
            )
            view.background = grad
        }
        start()
    }
}

fun Context.saveRecentSong(song: Song) {
    if (!song.isOnline) return
    val prefs = getSharedPreferences("MIHIX_PREFS", Context.MODE_PRIVATE)
    val list = getRecentSongs().filter { it.pathOrId != song.pathOrId }.toMutableList()
    list.add(0, song)
    if (list.size > 12) list.subList(12, list.size).clear()

    val arr = JSONArray()
    list.forEach { s ->
        arr.put(JSONObject().apply {
            put("t", s.title); put("a", s.artist); put("id", s.pathOrId); put("u", s.thumbUrl)
        })
    }
    prefs.edit().putString("RECENT_SONGS", arr.toString()).putString("LAST_TASTE", song.title).apply()
}

fun Context.getRecentSongs(): ArrayList<Song> {
    val result = ArrayList<Song>()
    val raw = getSharedPreferences("MIHIX_PREFS", Context.MODE_PRIVATE).getString("RECENT_SONGS", "[]") ?: "[]"
    try {
        val arr = JSONArray(raw)
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            result.add(Song(o.getString("t"), o.getString("a"), o.getString("id"), 0L, true, o.getString("u")))
        }
    } catch (_: Exception) {}
    return result
}
