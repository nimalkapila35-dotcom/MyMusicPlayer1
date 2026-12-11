package com.example.musicplayer

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.widget.ImageView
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
    } catch (_: Exception) {
    }
    localArtCache[song.albumId] = bitmap
    return bitmap
}

fun Activity.loadOnlineThumb(urlStr: String, imageView: ImageView) {
    if (urlStr.isEmpty()) return

    // Extract Video ID to load HD / MaxRes Cover Art instead of tiny thumbnail
    val videoId = Regex("/vi/([a-zA-Z0-9_-]{11})/").find(urlStr)?.groupValues?.get(1)
    val cacheKey = videoId ?: urlStr

    if (onlineArtCache.containsKey(cacheKey)) {
        imageView.setImageBitmap(onlineArtCache[cacheKey])
        return
    }

    thread {
        var bmp: Bitmap? = null
        if (videoId != null) {
            // 1. Try 1280x720 Full HD Cover first
            try {
                bmp = BitmapFactory.decodeStream(URL("https://i.ytimg.com/vi/$videoId/maxresdefault.jpg").openStream())
            } catch (_: Exception) {}

            // 2. Fallback to 480x360 HQ Cover if maxres not available
            if (bmp == null) {
                try {
                    bmp = BitmapFactory.decodeStream(URL("https://i.ytimg.com/vi/$videoId/hqdefault.jpg").openStream())
                } catch (_: Exception) {}
            }
        }

        // 3. Fallback to original URL
        if (bmp == null) {
            try {
                bmp = BitmapFactory.decodeStream(URL(urlStr).openStream())
            } catch (_: Exception) {}
        }

        if (bmp != null) {
            onlineArtCache[cacheKey] = bmp
            runOnUiThread { imageView.setImageBitmap(bmp) }
        }
    }
}
