package com.example.musicplayer

import android.annotation.SuppressLint
import android.app.Activity
import android.content.pm.ActivityInfo
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.*
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

data class TvChannel(
    val name: String,
    val tag: String,
    val colorHex: String,
    val searchQuery: String
)

class LiveTvManager(
    private val activity: Activity,
    private val onPauseMusic: () -> Unit
) {
    private val channels = listOf(
        TvChannel("TV Derana", "Entertainment • HD", "#E53935", "TV Derana live stream Sri Lanka"),
        TvChannel("Hiru TV", "Entertainment • HD", "#FB8C00", "Hiru TV live stream Sri Lanka"),
        TvChannel("Sirasa TV", "Entertainment • HD", "#8E24AA", "Sirasa TV live stream Sri Lanka"),
        TvChannel("Ada Derana 24x7", "Breaking News • LIVE", "#D32F2F", "Ada Derana 24x7 live"),
        TvChannel("ITN Sri Lanka", "National • HD", "#1E88E5", "ITN Sri Lanka live stream"),
        TvChannel("Rupavahini", "National • HD", "#00897B", "Rupavahini live stream Sri Lanka"),
        TvChannel("Swarnavahini", "Entertainment • HD", "#F4511E", "Swarnavahini live stream Sri Lanka"),
        TvChannel("Shakthi TV", "Tamil • HD", "#3949AB", "Shakthi TV live stream Sri Lanka"),
        TvChannel("Siyatha TV", "Entertainment", "#43A047", "Siyatha TV live stream Sri Lanka"),
        TvChannel("Newsfirst", "24x7 News • LIVE", "#C62828", "Newsfirst Sri Lanka live")
    )

    private var tvWebView: WebView? = null
    private var isFullscreen = false
    private var activeChannel: TvChannel? = null

    private val tvPageContainer: LinearLayout = activity.findViewById(R.id.tvPageContainer)
    private val tvGridContainer: LinearLayout = activity.findViewById(R.id.tvGridContainer)
    private val tvPlayerOverlay: LinearLayout = activity.findViewById(R.id.tvPlayerOverlay)
    private val tvVideoHolder: FrameLayout = activity.findViewById(R.id.tvVideoHolder)
    private val txtTvNowTitle: TextView = activity.findViewById(R.id.txtTvNowTitle)
    private val txtTvNowTag: TextView = activity.findViewById(R.id.txtTvNowTag)
    private val tvLoader: ProgressBar = activity.findViewById(R.id.tvLoader)
    private val tvQuickSwitchRow: LinearLayout = activity.findViewById(R.id.tvQuickSwitchRow)
    private val btnTvFullscreen: TextView = activity.findViewById(R.id.btnTvFullscreen)

    @SuppressLint("SetJavaScriptEnabled")
    fun init() {
        setupSmoothWebView()
        renderChannelGrid(animate = false)
        renderQuickSwitchChips()

        activity.findViewById<TextView>(R.id.btnCloseTvPlayer).setOnClickListener {
            closePlayer()
        }

        btnTvFullscreen.setOnClickListener {
            toggleFullscreen()
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupSmoothWebView() {
        tvWebView = WebView(activity).apply {
            setLayerType(View.LAYER_TYPE_HARDWARE, null)
            setBackgroundColor(Color.BLACK)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.cacheMode = WebSettings.LOAD_DEFAULT
            settings.useWideViewPort = true
            settings.loadWithOverviewMode = true
            settings.userAgentString = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
            webChromeClient = WebChromeClient()
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    tvLoader.visibility = View.GONE
                    // Auto-play and expand video cleanly inside frame without lag
                    view?.evaluateJavascript(
                        "try{(function(){" +
                        "var style=document.createElement('style');" +
                        "style.innerHTML='header,ytm-pivot-bar-renderer,ytm-item-section-renderer,ytm-comments-entry-point-header-renderer,.related-chips-slot-renderer{display:none!important;}body{background:#000!important;overflow:hidden!important;}';" +
                        "document.head.appendChild(style);" +
                        "var t=0,iv=setInterval(function(){t++;" +
                        "var v=document.querySelector('video');" +
                        "if(v){v.muted=false;if(v.paused)v.play();}" +
                        "var u=document.querySelector('.ytp-unmute');" +
                        "if(u)u.click();" +
                        "if(t>12)clearInterval(iv);},400);" +
                        "})();}catch(e){}", null
                    )
                }
            }
        }
        tvVideoHolder.addView(tvWebView, FrameLayout.LayoutParams(-1, -1))
    }

    fun onTabOpened() {
        renderChannelGrid(animate = true)
    }

    private fun renderChannelGrid(animate: Boolean) {
        tvGridContainer.removeAllViews()
        val dp = activity.resources.displayMetrics.density

        for (i in channels.indices step 2) {
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = (12 * dp).toInt() }
            }

            row.addView(createChannelCard(channels[i], i, animate))
            if (i + 1 < channels.size) {
                row.addView(createChannelCard(channels[i + 1], i + 1, animate))
            } else {
                row.addView(View(activity).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) })
            }
            tvGridContainer.addView(row)
        }
    }

    private fun createChannelCard(ch: TvChannel, index: Int, animate: Boolean): View {
        val dp = activity.resources.displayMetrics.density
        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply {
                if (index % 2 == 0) marginEnd = (6 * dp).toInt() else marginStart = (6 * dp).toInt()
            }
            setPadding((14 * dp).toInt(), (14 * dp).toInt(), (14 * dp).toInt(), (14 * dp).toInt())
            background = GradientDrawable().apply {
                cornerRadius = 16 * dp
                setColor(Color.parseColor("#181818"))
                setStroke((1 * dp).toInt(), Color.parseColor("#2A2A2A"))
            }

            // Top row: Colored TV Logo Avatar + LIVE Pill
            val topRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val avatar = TextView(context).apply {
                text = ch.name.take(2).uppercase()
                setTextColor(Color.WHITE)
                textSize = 15f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams((42 * dp).toInt(), (42 * dp).toInt())
                background = GradientDrawable().apply {
                    cornerRadius = 12 * dp
                    setColor(Color.parseColor(ch.colorHex))
                }
            }
            val livePill = TextView(context).apply {
                text = "● LIVE"
                setTextColor(Color.parseColor("#FF5252"))
                textSize = 10f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setPadding((8 * dp).toInt(), (3 * dp).toInt(), (8 * dp).toInt(), (3 * dp).toInt())
                background = GradientDrawable().apply {
                    cornerRadius = 20 * dp
                    setColor(Color.parseColor("#26FF5252"))
                }
            }
            topRow.addView(avatar)
            topRow.addView(View(context).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) })
            topRow.addView(livePill)

            val tvName = TextView(context).apply {
                text = ch.name
                setTextColor(Color.WHITE)
                textSize = 15f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setPadding(0, (12 * dp).toInt(), 0, (2 * dp).toInt())
            }
            val tvTag = TextView(context).apply {
                text = ch.tag
                setTextColor(Color.parseColor("#9E9E9E"))
                textSize = 11f
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }

            addView(topRow); addView(tvName); addView(tvTag)

            setOnClickListener {
                scaleX = 0.92f; scaleY = 0.92f
                animate().scaleX(1f).scaleY(1f).setDuration(200).setInterpolator(OvershootInterpolator(2f)).start()
                openChannel(ch)
            }
        }

        if (animate) {
            card.alpha = 0f
            card.translationY = 28 * dp
            card.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay((index * 35L).coerceAtMost(280L))
                .setDuration(260)
                .setInterpolator(DecelerateInterpolator())
                .start()
        }
        return card
    }

    private fun renderQuickSwitchChips() {
        tvQuickSwitchRow.removeAllViews()
        val dp = activity.resources.displayMetrics.density
        channels.forEach { ch ->
            val chip = TextView(activity).apply {
                text = "📺 ${ch.name}"
                setTextColor(Color.WHITE)
                textSize = 12f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setPadding((12 * dp).toInt(), (8 * dp).toInt(), (12 * dp).toInt(), (8 * dp).toInt())
                layoutParams = LinearLayout.LayoutParams(-2, -2).apply { marginEnd = (8 * dp).toInt() }
                background = GradientDrawable().apply {
                    cornerRadius = 12 * dp
                    setColor(Color.parseColor("#242424"))
                }
                setOnClickListener { openChannel(ch) }
            }
            tvQuickSwitchRow.addView(chip)
        }
    }

    fun openChannel(channel: TvChannel) {
        activeChannel = channel
        onPauseMusic()

        txtTvNowTitle.text = channel.name
        txtTvNowTag.text = "🔴 LIVE • ${channel.tag}"
        tvLoader.visibility = View.VISIBLE

        if (tvPlayerOverlay.visibility != View.VISIBLE) {
            tvPlayerOverlay.translationY = activity.resources.displayMetrics.heightPixels.toFloat()
            tvPlayerOverlay.visibility = View.VISIBLE
            tvPlayerOverlay.animate().translationY(0f).setDuration(280).setInterpolator(DecelerateInterpolator()).start()
        }

        fetchLiveStreamVideoId(channel.searchQuery) { videoId ->
            if (activeChannel?.name != channel.name) return@fetchLiveStreamVideoId
            if (videoId != null) {
                tvWebView?.loadUrl("https://m.youtube.com/watch?v=$videoId")
            } else {
                val encoded = java.net.URLEncoder.encode(channel.searchQuery, "UTF-8")
                tvWebView?.loadUrl("https://m.youtube.com/results?search_query=$encoded")
            }
        }
    }

    private fun fetchLiveStreamVideoId(query: String, callback: (String?) -> Unit) {
        thread {
            try {
                val conn = (URL("https://www.youtube.com/youtubei/v1/search?prettyPrint=false").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 3500
                    readTimeout = 3500
                    setRequestProperty("Content-Type", "application/json")
                    setRequestProperty("User-Agent", "Mozilla/5.0")
                    doOutput = true
                }
                // Filter for LIVE streams (EgJAAQ%3D%3D is YouTube's Live filter param)
                val payload = JSONObject()
                    .put("context", JSONObject().put("client", JSONObject().put("clientName", "WEB").put("clientVersion", "2.20250101.00.00")))
                    .put("query", query)
                    .put("params", "EgJAAQ%3D%3D")
                OutputStreamWriter(conn.outputStream).use { it.write(payload.toString()) }
                val raw = conn.inputStream.bufferedReader().readText()
                val match = Regex("\"videoId\":\"([a-zA-Z0-9_-]{11})\"").find(raw)
                val vidId = match?.groupValues?.get(1)
                activity.runOnUiThread { callback(vidId) }
            } catch (_: Exception) {
                activity.runOnUiThread { callback(null) }
            }
        }
    }

    private fun toggleFullscreen() {
        isFullscreen = !isFullscreen
        val header = activity.findViewById<LinearLayout>(R.id.tvPlayerTopBar)
        val bottomStrip = activity.findViewById<LinearLayout>(R.id.tvPlayerBottomBar)
        if (isFullscreen) {
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            header.visibility = View.GONE
            bottomStrip.visibility = View.GONE
        } else {
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            header.visibility = View.VISIBLE
            bottomStrip.visibility = View.VISIBLE
        }
    }

    fun isPlayerVisible(): Boolean = tvPlayerOverlay.visibility == View.VISIBLE

    fun closePlayer() {
        if (isFullscreen) toggleFullscreen()
        activeChannel = null
        tvWebView?.loadUrl("about:blank")
        tvPlayerOverlay.animate()
            .translationY(activity.resources.displayMetrics.heightPixels.toFloat())
            .setDuration(240)
            .setInterpolator(DecelerateInterpolator())
            .withEndAction { tvPlayerOverlay.visibility = View.GONE }
            .start()
    }

    fun release() {
        try {
            tvWebView?.loadUrl("about:blank")
            tvWebView?.destroy()
        } catch (_: Throwable) {}
    }
}
