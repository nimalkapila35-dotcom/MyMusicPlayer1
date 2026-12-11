package com.example.musicplayer

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.*
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.view.inputmethod.InputMethodManager
import android.webkit.*
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread
import kotlin.math.*
import kotlin.random.Random

data class WorldCountry(
    val name: String,
    val code: String,
    val flag: String,
    val lat: Double,
    val lon: Double
)

data class TvChannelItem(
    val name: String,
    val category: String,
    val colorHex: String,
    val streamUrl: String = "",       // Direct .m3u8 / web stream URL
    val ytChannelId: String = "",     // Exact YouTube Channel ID (UC...) for live_stream embed
    val ytSearchHandle: String = ""   // Channel handle/name to resolve UC... ID
)

class Globe3DView(
    context: Context,
    private val countries: List<WorldCountry>,
    private val onCountryTapped: (WorldCountry) -> Unit
) : View(context) {

    private var rotLon = 80.77
    private var rotLat = 7.87
    private var targetLon = 80.77
    private var targetLat = 7.87
    private var isAutoSpinning = false
    private var selectedCode = "LK"

    private var lastTouchX = 0f
    private var lastTouchY = 0f
    private var downX = 0f
    private var downY = 0f

    private val spacePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val oceanPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#2244AAFF"); strokeWidth = 1.2f; style = Paint.Style.STROKE
    }
    private val landPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#1E6B52"); style = Paint.Style.FILL
    }
    private val landBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#38D399"); strokeWidth = 1.6f; style = Paint.Style.STROKE
    }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; textSize = 26f; typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
    }

    private val stars = Array(70) { floatArrayOf(Random.nextFloat(), Random.nextFloat(), 1f + Random.nextFloat() * 2.2f) }
    private val screenPins = ArrayList<Triple<WorldCountry, Float, Float>>()

    private val continents = listOf(
        listOf(70.0 to -160.0, 72.0 to -95.0, 60.0 to -65.0, 45.0 to -65.0, 25.0 to -80.0, 15.0 to -88.0, 20.0 to -105.0, 35.0 to -120.0, 55.0 to -135.0),
        listOf(10.0 to -75.0, 5.0 to -52.0, -8.0 to -35.0, -23.0 to -42.0, -54.0 to -68.0, -40.0 to -73.0, -15.0 to -75.0, 0.0 to -80.0),
        listOf(36.0 to -9.0, 48.0 to -4.0, 58.0 to 5.0, 70.0 to 25.0, 60.0 to 50.0, 45.0 to 40.0, 38.0 to 24.0, 40.0 to 15.0, 42.0 to 3.0),
        listOf(35.0 to -6.0, 37.0 to 10.0, 31.0 to 32.0, 12.0 to 51.0, -10.0 to 40.0, -34.0 to 20.0, -22.0 to 14.0, 4.0 to 9.0, 5.0 to -8.0, 15.0 to -17.0),
        listOf(42.0 to 30.0, 72.0 to 70.0, 70.0 to 140.0, 60.0 to 165.0, 40.0 to 140.0, 22.0 to 114.0, 1.0 to 104.0, 8.0 to 77.0, 22.0 to 68.0, 25.0 to 55.0, 32.0 to 35.0),
        listOf(9.8 to 80.1, 8.5 to 81.2, 6.0 to 80.6, 6.8 to 79.8, 8.8 to 79.9),
        listOf(-12.0 to 130.0, -18.0 to 146.0, -37.0 to 150.0, -35.0 to 116.0, -22.0 to 114.0),
        listOf(60.0 to -44.0, 76.0 to -20.0, 82.0 to -35.0, 72.0 to -55.0)
    )

    private val animHandler = Handler(Looper.getMainLooper())
    private val frameRunnable = object : Runnable {
        override fun run() {
            var needsRedraw = false
            val dLon = normalizeAngle(targetLon - rotLon)
            val dLat = targetLat - rotLat
            if (abs(dLon) > 0.15 || abs(dLat) > 0.15) {
                rotLon = normalizeAngle(rotLon + dLon * 0.14)
                rotLat += dLat * 0.14
                needsRedraw = true
            } else if (isAutoSpinning) {
                rotLon = normalizeAngle(rotLon + 0.25)
                targetLon = rotLon
                needsRedraw = true
            }
            if (needsRedraw || visibility == VISIBLE) invalidate()
            animHandler.postDelayed(this, 16)
        }
    }

    init {
        setLayerType(LAYER_TYPE_HARDWARE, null)
        animHandler.post(frameRunnable)
    }

    private fun normalizeAngle(deg: Double): Double {
        var a = deg % 360.0
        if (a > 180.0) a -= 360.0
        if (a < -180.0) a += 360.0
        return a
    }

    fun focusCountry(country: WorldCountry) {
        selectedCode = country.code
        isAutoSpinning = false
        targetLon = country.lon
        targetLat = country.lat.coerceIn(-55.0, 55.0)
        invalidate()
    }

    private fun project(latDeg: Double, lonDeg: Double, cx: Float, cy: Float, r: Float): FloatArray? {
        val lat = Math.toRadians(latDeg)
        val lon = Math.toRadians(lonDeg - rotLon)
        val cLat = Math.toRadians(rotLat)

        val x = cos(lat) * sin(lon)
        val y0 = sin(lat)
        val z0 = cos(lat) * cos(lon)

        val y = y0 * cos(cLat) - z0 * sin(cLat)
        val z = y0 * sin(cLat) + z0 * cos(cLat)

        if (z < -0.05) return null
        return floatArrayOf(cx + (x * r).toFloat(), cy - (y * r).toFloat(), z.toFloat())
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat(); val h = height.toFloat()
        if (w <= 0 || h <= 0) return
        val cx = w / 2f; val cy = h / 2f
        val r = min(w, h) * 0.41f

        canvas.drawColor(Color.parseColor("#060A14"))
        spacePaint.color = Color.parseColor("#88FFFFFF")
        stars.forEach { s -> canvas.drawCircle(s[0] * w, s[1] * h, s[2], spacePaint) }

        glowPaint.shader = RadialGradient(cx, cy, r * 1.26f,
            intArrayOf(Color.parseColor("#4400B4D8"), Color.parseColor("#180077B6"), Color.TRANSPARENT),
            floatArrayOf(0.72f, 0.9f, 1.0f), Shader.TileMode.CLAMP)
        canvas.drawCircle(cx, cy, r * 1.26f, glowPaint)

        oceanPaint.shader = RadialGradient(cx - r * 0.3f, cy - r * 0.3f, r * 1.35f,
            intArrayOf(Color.parseColor("#0D3B66"), Color.parseColor("#08203E"), Color.parseColor("#030B1A")),
            floatArrayOf(0.0f, 0.65f, 1.0f), Shader.TileMode.CLAMP)
        canvas.drawCircle(cx, cy, r, oceanPaint)

        canvas.save()
        val spherePath = Path().apply { addCircle(cx, cy, r, Path.Direction.CW) }
        canvas.clipPath(spherePath)

        for (lat in -60..60 step 30) {
            val p = Path(); var started = false
            for (lon in -180..180 step 10) {
                val pt = project(lat.toDouble(), lon.toDouble(), cx, cy, r)
                if (pt != null) { if (!started) { p.moveTo(pt[0], pt[1]); started = true } else p.lineTo(pt[0], pt[1]) }
                else started = false
            }
            canvas.drawPath(p, gridPaint)
        }
        for (lon in -180 until 180 step 30) {
            val p = Path(); var started = false
            for (lat in -80..80 step 10) {
                val pt = project(lat.toDouble(), lon.toDouble(), cx, cy, r)
                if (pt != null) { if (!started) { p.moveTo(pt[0], pt[1]); started = true } else p.lineTo(pt[0], pt[1]) }
                else started = false
            }
            canvas.drawPath(p, gridPaint)
        }

        continents.forEach { poly ->
            val path = Path(); var count = 0
            poly.forEach { (la, lo) ->
                val pt = project(la, lo, cx, cy, r)
                if (pt != null) {
                    if (count == 0) path.moveTo(pt[0], pt[1]) else path.lineTo(pt[0], pt[1])
                    count++
                }
            }
            if (count >= 3) {
                path.close()
                canvas.drawPath(path, landPaint)
                canvas.drawPath(path, landBorderPaint)
            }
        }
        canvas.restore()

        screenPins.clear()
        val pulse = (sin(System.currentTimeMillis() / 220.0) * 4.0).toFloat()
        countries.forEach { c ->
            val pt = project(c.lat, c.lon, cx, cy, r) ?: return@forEach
            if (pt[2] < 0.08f) return@forEach
            screenPins.add(Triple(c, pt[0], pt[1]))
            val isSel = c.code == selectedCode
            if (isSel) {
                dotPaint.color = Color.parseColor("#55FF7043")
                canvas.drawCircle(pt[0], pt[1], 18f + pulse, dotPaint)
                dotPaint.color = Color.parseColor("#FF7043")
                canvas.drawCircle(pt[0], pt[1], 9f, dotPaint)
                canvas.drawText("${c.flag} ${c.name}", pt[0] + 14f, pt[1] + 8f, labelPaint)
            } else {
                dotPaint.color = Color.parseColor("#AA38BDF8")
                canvas.drawCircle(pt[0], pt[1], 5.5f, dotPaint)
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        parent?.requestDisallowInterceptTouchEvent(true)
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x; downY = event.y
                lastTouchX = event.x; lastTouchY = event.y
                isAutoSpinning = false
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = event.x - lastTouchX
                val dy = event.y - lastTouchY
                rotLon = normalizeAngle(rotLon - dx * 0.45)
                rotLat = (rotLat + dy * 0.35).coerceIn(-65.0, 65.0)
                targetLon = rotLon; targetLat = rotLat
                lastTouchX = event.x; lastTouchY = event.y
                invalidate()
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (hypot(event.x - downX, event.y - downY) < 25f) {
                    val tapped = screenPins.minByOrNull { hypot(event.x - it.second, event.y - it.third) }
                    if (tapped != null && hypot(event.x - tapped.second, event.y - tapped.third) < 55f) {
                        focusCountry(tapped.first)
                        onCountryTapped(tapped.first)
                    }
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    fun release() { animHandler.removeCallbacks(frameRunnable) }
}

class LiveTvManager(
    private val activity: Activity,
    private val onPauseMusic: () -> Unit
) {
    private val worldCountries = listOf(
        WorldCountry("Sri Lanka", "LK", "🇱🇰", 7.87, 80.77),
        WorldCountry("India", "IN", "🇮🇳", 20.59, 78.96),
        WorldCountry("United States", "US", "🇺🇸", 37.09, -95.71),
        WorldCountry("United Kingdom", "GB", "🇬🇧", 55.37, -3.43),
        WorldCountry("United Arab Emirates", "AE", "🇦🇪", 23.42, 53.84),
        WorldCountry("Japan", "JP", "🇯🇵", 36.20, 138.25),
        WorldCountry("South Korea", "KR", "🇰🇷", 35.90, 127.76),
        WorldCountry("Australia", "AU", "🇦🇺", -25.27, 133.77),
        WorldCountry("Canada", "CA", "🇨🇦", 56.13, -106.34),
        WorldCountry("Germany", "DE", "🇩🇪", 51.16, 10.45),
        WorldCountry("France", "FR", "🇫🇷", 46.22, 2.21),
        WorldCountry("Italy", "IT", "🇮🇹", 41.87, 12.56),
        WorldCountry("Spain", "ES", "🇪🇸", 40.46, -3.74),
        WorldCountry("Russia", "RU", "🇷🇺", 61.52, 105.31),
        WorldCountry("China", "CN", "🇨🇳", 35.86, 104.19),
        WorldCountry("Singapore", "SG", "🇸🇬", 1.35, 103.81),
        WorldCountry("Malaysia", "MY", "🇲🇾", 4.21, 101.97),
        WorldCountry("Thailand", "TH", "🇹🇭", 15.87, 100.99),
        WorldCountry("Saudi Arabia", "SA", "🇸🇦", 23.88, 45.07),
        WorldCountry("Qatar", "QA", "🇶🇦", 25.35, 51.18),
        WorldCountry("Turkey", "TR", "🇹🇷", 38.96, 35.24),
        WorldCountry("Brazil", "BR", "🇧🇷", -14.23, -51.92),
        WorldCountry("South Africa", "ZA", "🇿🇦", -30.55, 22.93),
        WorldCountry("Pakistan", "PK", "🇵🇰", 30.37, 69.34),
        WorldCountry("Bangladesh", "BD", "🇧🇩", 23.68, 90.35),
        WorldCountry("Maldives", "MV", "🇲🇻", 3.20, 73.22)
    )

    // Exact TV Garden Sri Lanka Channels (Verified Official Channel IDs + Direct Live Streams)
    private val sriLankaTvGardenChannels = listOf(
        TvChannelItem("Ada Derana 24x7", "SIN • 24/7 Live News", "#D32F2F", ytChannelId = "UCCK3OZi788Ok44K97WAhLKQ", ytSearchHandle = "Ada Derana"),
        TvChannelItem("TV Derana", "SIN • Live Stream", "#E53935", ytChannelId = "UCRDDfbYPHX_GUJ4lcQYTc8A", ytSearchHandle = "TV Derana"),
        TvChannelItem("Hiru TV", "SIN • Web Live", "#FB8C00", ytChannelId = "UCckltLEhFLv8Xz_lQhYfwmg", ytSearchHandle = "Hiru TV"),
        TvChannelItem("Sirasa TV", "SIN • Live Stream", "#8E24AA", ytChannelId = "UC-049M5-t3b018o51u2Q93Q", ytSearchHandle = "Sirasa TV"),
        TvChannelItem("Newsfirst Sri Lanka", "SIN • Live News", "#C62828", ytChannelId = "UCgnFSj7jQffD5V5m05j4dPw", ytSearchHandle = "Newsfirst Sri Lanka"),
        TvChannelItem("Rupavahini", "SIN • National Live", "#00897B", ytSearchHandle = "Sri Lanka Rupavahini Corporation"),
        TvChannelItem("ITN Sri Lanka", "SIN • National Live", "#1E88E5", ytSearchHandle = "ITN Sri Lanka"),
        TvChannelItem("Swarnavahini", "SIN • Live Stream", "#F4511E", ytSearchHandle = "Swarnavahini TV"),
        TvChannelItem("Shraddha TV", "SIN • Live Stream", "#FFB300", ytSearchHandle = "Shraddha TV"),
        TvChannelItem("The Buddhist TV", "SIN • Live Stream", "#FFA000", ytSearchHandle = "The Buddhist TV"),
        TvChannelItem("Pragna TV", "SIN • Live Stream", "#43A047", ytSearchHandle = "Pragna TV"),
        TvChannelItem("Sathi TV", "SIN • Live Stream", "#00ACC1", ytSearchHandle = "Sathi TV"),
        TvChannelItem("Shakthi TV", "TAM • Live Stream", "#3949AB", ytSearchHandle = "Shakthi TV"),
        TvChannelItem("Siyatha TV", "SIN • Live Stream", "#2E7D32", ytSearchHandle = "Siyatha TV"),
        TvChannelItem("Jaya Tv Live", "SIN • Live Stream", "#6D4C41", ytSearchHandle = "Jaya TV Sri Lanka"),
        TvChannelItem("Karma", "SIN • Live Stream", "#546E7A", ytSearchHandle = "Karma TV Sri Lanka"),
        TvChannelItem("LiveFM Sri Lanka", "SIN • Live Radio/TV", "#8D6E63", ytSearchHandle = "LiveFM Sri Lanka"),
        TvChannelItem("Methmaga TV", "SIN • Live Stream", "#7CB342", ytSearchHandle = "Methmaga TV"),
        TvChannelItem("Talent TV", "ENG • Live Stream", "#039BE5", ytSearchHandle = "Talent TV Sri Lanka"),
        TvChannelItem("Verbum TV", "TAM • Live Stream", "#5E35B1", ytSearchHandle = "Verbum TV")
    )

    private var globeView: Globe3DView? = null
    private var tvWebView: WebView? = null
    private var isFullscreen = false
    private var selectedCountry = worldCountries[0]
    private var currentCountryChannels = ArrayList<TvChannelItem>()
    private var activeChannel: TvChannelItem? = null

    private val globeHolder: FrameLayout = activity.findViewById(R.id.globeHolder)
    private val edtTvCountrySearch: EditText = activity.findViewById(R.id.edtTvCountrySearch)
    private val tvCountrySuggestionList: ListView = activity.findViewById(R.id.tvCountrySuggestionList)
    private val txtSelectedCountryTitle: TextView = activity.findViewById(R.id.txtSelectedCountryTitle)
    private val tvChannelsLoading: ProgressBar = activity.findViewById(R.id.tvChannelsLoading)
    private val tvGridContainer: LinearLayout = activity.findViewById(R.id.tvGridContainer)
    private val tvPlayerOverlay: LinearLayout = activity.findViewById(R.id.tvPlayerOverlay)
    private val tvVideoHolder: FrameLayout = activity.findViewById(R.id.tvVideoHolder)
    private val txtTvNowTitle: TextView = activity.findViewById(R.id.txtTvNowTitle)
    private val txtTvNowTag: TextView = activity.findViewById(R.id.txtTvNowTag)
    private val tvLoader: ProgressBar = activity.findViewById(R.id.tvLoader)
    private val tvQuickSwitchRow: LinearLayout = activity.findViewById(R.id.tvQuickSwitchRow)
    private val btnExitFullscreenFloat: TextView = activity.findViewById(R.id.btnExitFullscreenFloat)

    @SuppressLint("SetJavaScriptEnabled")
    fun init() {
        globeView = Globe3DView(activity, worldCountries) { tappedCountry ->
            selectCountry(tappedCountry)
        }
        globeHolder.addView(globeView, FrameLayout.LayoutParams(-1, -1))

        setupCleanVideoPlayer()
        setupCountrySearch()

        activity.findViewById<TextView>(R.id.btnCloseTvPlayer).setOnClickListener { closePlayer() }
        activity.findViewById<TextView>(R.id.btnTvFullscreen).setOnClickListener { toggleFullscreen() }
        btnExitFullscreenFloat.setOnClickListener { toggleFullscreen() }

        selectCountry(worldCountries[0])
    }

    private fun setupCountrySearch() {
        val imm = activity.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        activity.findViewById<TextView>(R.id.btnClearTvCountry).setOnClickListener {
            edtTvCountrySearch.setText("")
            tvCountrySuggestionList.visibility = View.GONE
            imm.hideSoftInputFromWindow(edtTvCountrySearch.windowToken, 0)
        }

        edtTvCountrySearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {
                val q = s?.toString()?.trim() ?: ""
                if (q.isEmpty()) { tvCountrySuggestionList.visibility = View.GONE; return }
                val matches = worldCountries.filter { it.name.contains(q, ignoreCase = true) || it.code.equals(q, ignoreCase = true) }
                if (matches.isEmpty()) { tvCountrySuggestionList.visibility = View.GONE; return }

                tvCountrySuggestionList.adapter = object : BaseAdapter() {
                    override fun getCount() = matches.size
                    override fun getItem(p: Int) = matches[p]
                    override fun getItemId(p: Int) = p.toLong()
                    override fun getView(p: Int, cv: View?, pr: ViewGroup): View {
                        val c = matches[p]
                        return TextView(activity).apply {
                            text = "${c.flag}  ${c.name}"
                            setTextColor(Color.WHITE)
                            textSize = 14f
                            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                            setPadding(32, 24, 32, 24)
                        }
                    }
                }
                tvCountrySuggestionList.setOnItemClickListener { _, _, pos, _ ->
                    val chosen = matches[pos]
                    edtTvCountrySearch.setText(chosen.name)
                    tvCountrySuggestionList.visibility = View.GONE
                    imm.hideSoftInputFromWindow(edtTvCountrySearch.windowToken, 0)
                    selectCountry(chosen)
                }
                tvCountrySuggestionList.visibility = View.VISIBLE
            }
            override fun afterTextChanged(s: Editable?) {}
        })
    }

    fun onTabOpened() {
        globeView?.focusCountry(selectedCountry)
    }

    private fun selectCountry(country: WorldCountry) {
        selectedCountry = country
        globeView?.focusCountry(country)
        txtSelectedCountryTitle.text = "${country.flag} ${country.name} Live TV"
        tvChannelsLoading.visibility = View.VISIBLE

        if (country.code == "LK") {
            currentCountryChannels.clear()
            currentCountryChannels.addAll(sriLankaTvGardenChannels)
            renderChannelsGrid(animate = true)
            renderQuickSwitchChips()
            fetchTvGardenCountryStreams("lk") { extra ->
                tvChannelsLoading.visibility = View.GONE
                val existingNames = currentCountryChannels.map { it.name.lowercase() }.toHashSet()
                extra.forEach { if (!existingNames.contains(it.name.lowercase())) currentCountryChannels.add(it) }
                renderChannelsGrid(animate = false)
                renderQuickSwitchChips()
            }
        } else {
            currentCountryChannels.clear()
            renderChannelsGrid(animate = false)
            fetchTvGardenCountryStreams(country.code.lowercase()) { fetched ->
                tvChannelsLoading.visibility = View.GONE
                if (fetched.isNotEmpty()) {
                    currentCountryChannels.addAll(fetched)
                } else {
                    currentCountryChannels.add(
                        TvChannelItem("${country.name} Live News", "24/7 Live Stream", "#1E88E5", ytSearchHandle = "${country.name} live news TV")
                    )
                }
                renderChannelsGrid(animate = true)
                renderQuickSwitchChips()
            }
        }
    }

    // Fetch exact TV Garden & IPTV-org country streams (.m3u8 + YouTube Channel Live IDs)
    private fun fetchTvGardenCountryStreams(countryCode: String, cb: (List<TvChannelItem>) -> Unit) {
        thread {
            val list = ArrayList<TvChannelItem>()
            val palette = listOf("#E53935", "#FB8C00", "#8E24AA", "#1E88E5", "#00897B", "#F4511E", "#3949AB", "#43A047")
            try {
                // 1. Fetch TV Garden country JSON/streams if exposed
                val gardenUrl = URL("https://tvgarden.world/tv/$countryCode")
                val gConn = (gardenUrl.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 3500; readTimeout = 3500
                    setRequestProperty("User-Agent", "Mozilla/5.0")
                }
                val html = gConn.inputStream.bufferedReader().readText()
                // Extract embedded JSON channel objects from TV Garden page if present
                val ytMatch = Regex("\"name\"\\s*:\\s*\"([^\"]+)\"[^}]*?\"(?:youtube|channelId)\"\\s*:\\s*\"(UC[a-zA-Z0-9_-]{22})\"").findAll(html)
                ytMatch.forEach { m ->
                    val chName = m.groupValues[1]
                    val ucId = m.groupValues[2]
                    if (list.none { it.name.equals(chName, ignoreCase = true) }) {
                        list.add(TvChannelItem(chName, "TV Garden • LIVE", palette[list.size % palette.size], ytChannelId = ucId))
                    }
                }
                val m3uMatch = Regex("\"name\"\\s*:\\s*\"([^\"]+)\"[^}]*?\"(?:url|iptv|stream)\"\\s*:\\s*\"(https?://[^\"]+\\.m3u8[^\"]*)\"").findAll(html)
                m3uMatch.forEach { m ->
                    val chName = m.groupValues[1]
                    val sUrl = m.groupValues[2]
                    if (list.none { it.name.equals(chName, ignoreCase = true) }) {
                        list.add(TvChannelItem(chName, "TV Garden • HD", palette[list.size % palette.size], streamUrl = sUrl))
                    }
                }
            } catch (_: Exception) {}

            try {
                // 2. Also fetch full IPTV-org country M3U playlist
                val url = URL("https://iptv-org.github.io/iptv/countries/$countryCode.m3u")
                val conn = (url.openConnection() as HttpURLConnection).apply { connectTimeout = 4000; readTimeout = 4000 }
                val lines = conn.inputStream.bufferedReader().readLines()
                var pendingName = ""
                var pendingGroup = "Live TV • HD"
                for (line in lines) {
                    val trimmed = line.trim()
                    if (trimmed.startsWith("#EXTINF:")) {
                        pendingName = trimmed.substringAfterLast(",").trim()
                        val grp = Regex("group-title=\"([^\"]+)\"").find(trimmed)?.groupValues?.get(1)
                        if (!grp.isNullOrEmpty()) pendingGroup = "$grp • LIVE"
                    } else if (trimmed.startsWith("http") && pendingName.isNotEmpty()) {
                        if (list.none { it.name.equals(pendingName, ignoreCase = true) }) {
                            list.add(TvChannelItem(pendingName, pendingGroup, palette[list.size % palette.size], streamUrl = trimmed))
                        }
                        pendingName = ""
                    }
                }
            } catch (_: Exception) {}

            activity.runOnUiThread { cb(list) }
        }
    }

    private fun renderChannelsGrid(animate: Boolean) {
        tvGridContainer.removeAllViews()
        val dp = activity.resources.displayMetrics.density
        for (i in currentCountryChannels.indices step 2) {
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = (10 * dp).toInt() }
            }
            row.addView(createChannelCard(currentCountryChannels[i], i, animate))
            if (i + 1 < currentCountryChannels.size) {
                row.addView(createChannelCard(currentCountryChannels[i + 1], i + 1, animate))
            } else {
                row.addView(View(activity).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) })
            }
            tvGridContainer.addView(row)
        }
    }

    private fun createChannelCard(ch: TvChannelItem, index: Int, animate: Boolean): View {
        val dp = activity.resources.displayMetrics.density
        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply {
                if (index % 2 == 0) marginEnd = (5 * dp).toInt() else marginStart = (5 * dp).toInt()
            }
            setPadding((12 * dp).toInt(), (12 * dp).toInt(), (12 * dp).toInt(), (12 * dp).toInt())
            background = GradientDrawable().apply {
                cornerRadius = 14 * dp
                setColor(Color.parseColor("#181818"))
                setStroke((1 * dp).toInt(), Color.parseColor("#2A2A2A"))
            }

            val topRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            val avatar = TextView(context).apply {
                text = ch.name.take(2).uppercase()
                setTextColor(Color.WHITE); textSize = 14f; typeface = Typeface.create("sans-serif-medium", Typeface.BOLD); gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams((38 * dp).toInt(), (38 * dp).toInt())
                background = GradientDrawable().apply { cornerRadius = 10 * dp; setColor(Color.parseColor(ch.colorHex)) }
            }
            val livePill = TextView(context).apply {
                text = "● LIVE"; setTextColor(Color.parseColor("#FF5252")); textSize = 9.5f; typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setPadding((7 * dp).toInt(), (2 * dp).toInt(), (7 * dp).toInt(), (2 * dp).toInt())
                background = GradientDrawable().apply { cornerRadius = 20 * dp; setColor(Color.parseColor("#26FF5252")) }
            }
            topRow.addView(avatar); topRow.addView(View(context).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) }); topRow.addView(livePill)

            val tvName = TextView(context).apply {
                text = ch.name; setTextColor(Color.WHITE); textSize = 14f; typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                maxLines = 1; ellipsize = TextUtils.TruncateAt.END; setPadding(0, (10 * dp).toInt(), 0, (2 * dp).toInt())
            }
            val tvTag = TextView(context).apply {
                text = ch.category; setTextColor(Color.parseColor("#9E9E9E")); textSize = 10.5f; maxLines = 1; ellipsize = TextUtils.TruncateAt.END
            }
            addView(topRow); addView(tvName); addView(tvTag)

            setOnClickListener {
                scaleX = 0.92f; scaleY = 0.92f
                animate().scaleX(1f).scaleY(1f).setDuration(180).setInterpolator(OvershootInterpolator(2f)).start()
                playExactChannel(ch)
            }
        }

        if (animate) {
            card.alpha = 0f; card.translationY = 24 * dp
            card.animate().alpha(1f).translationY(0f).setStartDelay((index * 30L).coerceAtMost(240L)).setDuration(240).setInterpolator(DecelerateInterpolator()).start()
        }
        return card
    }

    private fun renderQuickSwitchChips() {
        tvQuickSwitchRow.removeAllViews()
        val dp = activity.resources.displayMetrics.density
        currentCountryChannels.forEach { ch ->
            val chip = TextView(activity).apply {
                text = "📺 ${ch.name}"; setTextColor(Color.WHITE); textSize = 11.5f; typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setPadding((11 * dp).toInt(), (7 * dp).toInt(), (11 * dp).toInt(), (7 * dp).toInt())
                layoutParams = LinearLayout.LayoutParams(-2, -2).apply { marginEnd = (7 * dp).toInt() }
                background = GradientDrawable().apply { cornerRadius = 10 * dp; setColor(Color.parseColor("#242424")) }
                setOnClickListener { playExactChannel(ch) }
            }
            tvQuickSwitchRow.addView(chip)
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupCleanVideoPlayer() {
        tvWebView = WebView(activity).apply {
            setLayerType(View.LAYER_TYPE_HARDWARE, null)
            setBackgroundColor(Color.BLACK)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.useWideViewPort = true
            settings.loadWithOverviewMode = true
            settings.userAgentString = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
            webChromeClient = WebChromeClient()
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    tvLoader.visibility = View.GONE
                    view?.evaluateJavascript(
                        "try{(function(){" +
                        "var s=document.createElement('style');" +
                        "s.innerHTML='.ytp-chrome-top,.ytp-show-cards-title,.ytp-watermark,.ytp-youtube-button,.ytp-share-button,.ytp-watch-later-button,.ytp-pause-overlay,header,ytm-pivot-bar-renderer{display:none!important;opacity:0!important;pointer-events:none!important;}body,html{margin:0!important;padding:0!important;background:#000!important;overflow:hidden!important;}';" +
                        "document.head.appendChild(s);" +
                        "var t=0,iv=setInterval(function(){t++;var v=document.querySelector('video');if(v){v.muted=false;if(v.paused)v.play();}if(t>15)clearInterval(iv);},350);" +
                        "})();}catch(e){}", null
                    )
                }
            }
        }
        tvVideoHolder.addView(tvWebView, FrameLayout.LayoutParams(-1, -1))
    }

    private fun playExactChannel(ch: TvChannelItem) {
        activeChannel = ch
        onPauseMusic()
        txtTvNowTitle.text = ch.name
        txtTvNowTag.text = "🔴 LIVE • ${selectedCountry.flag} ${selectedCountry.name}"
        tvLoader.visibility = View.VISIBLE
        tvWebView?.loadUrl("about:blank")

        if (tvPlayerOverlay.visibility != View.VISIBLE) {
            tvPlayerOverlay.translationY = activity.resources.displayMetrics.heightPixels.toFloat()
            tvPlayerOverlay.visibility = View.VISIBLE
            tvPlayerOverlay.animate().translationY(0f).setDuration(260).setInterpolator(DecelerateInterpolator()).start()
        }

        if (ch.streamUrl.isNotEmpty()) {
            // Direct .m3u8 HLS live stream
            val html = """
                <!DOCTYPE html><html><head><meta name="viewport" content="width=device-width,initial-scale=1">
                <script src="https://cdn.jsdelivr.net/npm/hls.js@latest"></script>
                <style>html,body{margin:0;padding:0;width:100%;height:100%;background:#000;overflow:hidden;}video{width:100%;height:100%;object-fit:contain;background:#000;}</style>
                </head><body><video id="v" autoplay playsinline controls></video>
                <script>
                var v=document.getElementById('v'),src="${ch.streamUrl}";
                if(Hls.isSupported()){var h=new Hls();h.loadSource(src);h.attachMedia(v);h.on(Hls.Events.MANIFEST_PARSED,function(){v.play();});}
                else if(v.canPlayType('application/vnd.apple.mpegurl')){v.src=src;v.play();}
                </script></body></html>
            """.trimIndent()
            tvWebView?.loadDataWithBaseURL("https://localhost", html, "text/html", "UTF-8", null)
        } else if (ch.ytChannelId.isNotEmpty()) {
            // Exact TV Garden method: official YouTube Live Stream by Channel ID (UC...) — NEVER past recordings!
            loadCleanYoutubeLiveChannel(ch.ytChannelId)
        } else {
            // Resolve the official YouTube Channel ID (UC...) first, then load its 24/7 live stream
            resolveOfficialChannelId(ch.ytSearchHandle.ifEmpty { ch.name }) { ucId ->
                if (activeChannel?.name != ch.name) return@resolveOfficialChannelId
                if (ucId != null) {
                    loadCleanYoutubeLiveChannel(ucId)
                } else {
                    tvLoader.visibility = View.GONE
                    Toast.makeText(activity, "${ch.name} live stream unavailable right now", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun loadCleanYoutubeLiveChannel(channelId: String) {
        val cleanEmbedHtml = """
            <!DOCTYPE html><html><head><meta name="viewport" content="width=device-width,initial-scale=1">
            <style>html,body{margin:0;padding:0;width:100%;height:100%;background:#000;overflow:hidden;}
            .wrap{position:relative;width:100%;height:100%;overflow:hidden;}
            iframe{position:absolute;top:-62px;left:0;width:100%;height:calc(100% + 124px);border:0;}</style>
            </head><body><div class="wrap">
            <iframe src="https://www.youtube-nocookie.com/embed/live_stream?channel=$channelId&autoplay=1&controls=1&modestbranding=1&rel=0&showinfo=0&iv_load_policy=3&fs=0&playsinline=1" allow="autoplay; encrypted-media" allowfullscreen></iframe>
            </div></body></html>
        """.trimIndent()
        tvWebView?.loadDataWithBaseURL("https://www.youtube-nocookie.com", cleanEmbedHtml, "text/html", "UTF-8", null)
    }

    private fun resolveOfficialChannelId(channelName: String, cb: (String?) -> Unit) {
        thread {
            try {
                val conn = (URL("https://www.youtube.com/youtubei/v1/search?prettyPrint=false").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"; connectTimeout = 4000; readTimeout = 4000
                    setRequestProperty("Content-Type", "application/json"); setRequestProperty("User-Agent", "Mozilla/5.0"); doOutput = true
                }
                // Filter for Channels ("EgIQAg%3D%3D") or Live ("EgJAAQ%3D%3D") to get exact UC... channelId
                val payload = JSONObject()
                    .put("context", JSONObject().put("client", JSONObject().put("clientName", "WEB").put("clientVersion", "2.20250101.00.00")))
                    .put("query", "$channelName live")
                    .put("params", "EgJAAQ%3D%3D")
                OutputStreamWriter(conn.outputStream).use { it.write(payload.toString()) }

                val raw = conn.inputStream.bufferedReader().readText()
                val ucMatch = Regex("\"channelId\":\"(UC[a-zA-Z0-9_-]{22})\"").find(raw)
                val ucId = ucMatch?.groupValues?.get(1)
                activity.runOnUiThread { cb(ucId) }
            } catch (_: Exception) {
                activity.runOnUiThread { cb(null) }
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
            btnExitFullscreenFloat.visibility = View.VISIBLE
        } else {
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            header.visibility = View.VISIBLE
            bottomStrip.visibility = View.VISIBLE
            btnExitFullscreenFloat.visibility = View.GONE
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
            globeView?.release()
            tvWebView?.loadUrl("about:blank")
            tvWebView?.destroy()
        } catch (_: Throwable) {}
    }
}
