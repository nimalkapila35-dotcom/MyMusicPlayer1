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
    if (onlineArtCache.containsKey(urlStr)) {
        imageView.setImageBitmap(onlineArtCache[urlStr])
        return
    }
    thread {
        try {
            val bmp = BitmapFactory.decodeStream(URL(urlStr).openStream())
            onlineArtCache[urlStr] = bmp
            runOnUiThread { imageView.setImageBitmap(bmp) }
        } catch (_: Exception) {
        }
    }
}
