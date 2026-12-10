package com.example.musicplayer

import android.content.Intent
import android.media.MediaPlayer
import android.os.Build
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.ImageView
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject

fun extractVideos(node: Any?, results: ArrayList<Song>) {
    if (node == null || results.size >= 25) return
    if (node is JSONObject) {
        if (node.has("videoRenderer")) {
            val vr = node.optJSONObject("videoRenderer") ?: return
            val id = vr.optString("videoId", "")
            val title = vr.optJSONObject("title")?.optJSONArray("runs")?.optJSONObject(0)?.optString("text") ?: "Unknown"
            val artist = vr.optJSONObject("ownerText")?.optJSONArray("runs")?.optJSONObject(0)?.optString("text") ?: "YouTube"
            val thumb = vr.optJSONObject("thumbnail")?.optJSONArray("thumbnails")?.optJSONObject(0)?.optString("url") ?: ""
            if (id.isNotEmpty() && results.none { it.pathOrId == id }) {
                results.add(Song(title, artist, id, 0L, true, thumb))
            }
        } else {
            val keys = node.keys()
            while (keys.hasNext()) extractVideos(node.opt(keys.next()), results)
        }
    } else if (node is JSONArray) {
        for (i in 0 until node.length()) extractVideos(node.opt(i), results)
    }
}
