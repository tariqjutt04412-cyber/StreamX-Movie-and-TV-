package com.lagradost.cloudstream3.streamx
import kotlinx.coroutines.launch

import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.MediaController
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import android.widget.VideoView
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

data class LiveChannel(
    val id: String,
    val name: String,
    val country: String,
    val category: String,
    val streamUrl: String,
    val logoUrl: String = ""
)

class StreamXLiveTvActivity : Activity() {
    private val auth by lazy { FirebaseAuth.getInstance() }
    private val bg = Color.rgb(5, 5, 7)
    private val cardBg = Color.rgb(16, 16, 19)
    private val inputBg = Color.rgb(13, 19, 34)
    private val borderCol = Color.rgb(44, 62, 95)
    private val redAccent = Color.rgb(34, 34, 40)
    private val blueAccent = Color.rgb(34, 34, 40)
    private val greenAccent = Color.rgb(36, 36, 42)
    private val goldCol = Color.WHITE

    private val baseCountries = linkedMapOf(
        "Pakistan" to "🇵🇰 Pakistan",
        "India" to "🇮🇳 India",
        "UK" to "🇬🇧 UK",
        "USA" to "🇺🇸 USA",
        "Bangladesh" to "🇧🇩 Bangladesh",
        "UAE" to "🇦🇪 UAE",
        "Saudi Arabia" to "🇸🇦 Saudi Arabia",
        "All" to "🌍 All Countries"
    )
    private val categories = listOf("All", "News", "Sports", "Entertainment", "Movies", "Kids", "Music", "Religious", "Documentary")

    private var selectedCountry = "Pakistan"
    private var selectedCategory = "All"
    private var specialFilter = "NONE" // NONE, FAVORITES, RECENT
    private var searchQuery = ""
    private val allChannels = mutableListOf<LiveChannel>()
    private val dynamicCountries = linkedMapOf<String, String>()

    private lateinit var countryRow: LinearLayout
    private lateinit var categoryRow: LinearLayout
    private lateinit var channelListBox: LinearLayout
    private lateinit var statusLabel: TextView
    private lateinit var playerContainer: FrameLayout
    private lateinit var videoView: VideoView
    private lateinit var playerTitle: TextView
    private lateinit var playerErrorBox: LinearLayout
    private lateinit var playerErrorText: TextView
    private var currentPlaying: LiveChannel? = null
    private var isFullScreen = false

    private fun getProjectId(): String {
        return try {
            FirebaseApp.getInstance().options.projectId ?: "cloud-movie-and-tv"
        } catch (_: Throwable) { "cloud-movie-and-tv" }
    }

    private fun fsUrl(path: String) =
        "https://firestore.googleapis.com/v1/projects/${getProjectId()}/databases/(default)/documents/app_settings/public"

    private fun withToken(cb: (String?) -> Unit) {
        val u = auth.currentUser
        if (u == null) { cb(null); return }
        u.getIdToken(false).addOnSuccessListener { cb(it.token) }.addOnFailureListener { cb(null) }
    }

    private fun isKidsMode(): Boolean =
        getSharedPreferences("streamx_prefs", Context.MODE_PRIVATE).getBoolean("kids_mode", false)

    private fun getFavorites(): MutableSet<String> =
        getSharedPreferences("streamx_iptv", Context.MODE_PRIVATE).getStringSet("fav_ids", emptySet())?.toMutableSet() ?: mutableSetOf()

    private fun toggleFavorite(ch: LiveChannel) {
        val prefs = getSharedPreferences("streamx_iptv", Context.MODE_PRIVATE)
        val set = getFavorites()
        if (set.contains(ch.id)) {
            set.remove(ch.id)
            toast("Removed from Favorites")
        } else {
            set.add(ch.id)
            toast("Added to Favorites")
        }
        prefs.edit().putStringSet("fav_ids", set).apply()
        renderChannels()
    }

    private fun getRecentIds(): List<String> {
        val raw = getSharedPreferences("streamx_iptv", Context.MODE_PRIVATE).getString("recent_ids", "") ?: ""
        return raw.split("|").filter { it.isNotBlank() }
    }

    private fun markRecent(ch: LiveChannel) {
        val list = getRecentIds().toMutableList()
        list.remove(ch.id)
        list.add(0, ch.id)
        val trimmed = list.take(25)
        getSharedPreferences("streamx_iptv", Context.MODE_PRIVATE).edit().putString("recent_ids", trimmed.joinToString("|")).apply()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = bg
        window.navigationBarColor = bg
        dynamicCountries.putAll(baseCountries)
        buildUi()
        loadAllIptvSources()
    }

    private fun roundBox(fill: Int, stroke: Int, rad: Int) = GradientDrawable().apply {
        setColor(fill)
        setStroke(dp(1), stroke)
        cornerRadius = dp(rad).toFloat()
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg)
            setPadding(dp(12), dp(14), dp(12), dp(10))
        }

        // Top Header
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val title = TextView(this).apply {
            text = if (isKidsMode()) "📺 STREAMX KIDS LIVE TV" else "📺 STREAMX LIVE TV"
            textSize = 18f
            setTextColor(goldCol)
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        val favTab = pillBtn("⭐ Fav", cardBg) {
            specialFilter = if (specialFilter == "FAVORITES") "NONE" else "FAVORITES"
            renderChannels()
        }
        val recTab = pillBtn("🕒 Recent", cardBg) {
            specialFilter = if (specialFilter == "RECENT") "NONE" else "RECENT"
            renderChannels()
        }
        val backBtn = pillBtn("✕ Close", redAccent) { finish() }
        header.addView(title)
        header.addView(favTab)
        header.addView(recTab)
        header.addView(backBtn)
        root.addView(header, matchWrap())

        // Built-in Live Player Area (Hidden until channel selected)
        playerContainer = FrameLayout(this).apply {
            visibility = View.GONE
            background = roundBox(Color.BLACK, borderCol, 12)
            layoutParams = LinearLayout.LayoutParams(-1, dp(215)).apply { bottomMargin = dp(10) }
        }
        videoView = VideoView(this).apply {
            layoutParams = FrameLayout.LayoutParams(-1, -1, Gravity.CENTER)
        }
        val mc = MediaController(this)
        mc.setAnchorView(videoView)
        videoView.setMediaController(mc)

        val playerTopOverlay = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.argb(170, 7, 11, 20))
            setPadding(dp(10), dp(6), dp(10), dp(6))
            layoutParams = FrameLayout.LayoutParams(-1, -2, Gravity.TOP)
        }
        playerTitle = TextView(this).apply {
            text = "Live Channel"
            textSize = 13f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        val fullBtn = pillBtn("⛶ Full", blueAccent) { toggleFullscreen() }
        val stopBtn = pillBtn("■ Stop", redAccent) {
            try { videoView.stopPlayback() } catch (_: Throwable) {}
            playerContainer.visibility = View.GONE
            if (isFullScreen) toggleFullscreen()
        }
        playerTopOverlay.addView(playerTitle)
        playerTopOverlay.addView(fullBtn)
        playerTopOverlay.addView(stopBtn)

        playerErrorBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            visibility = View.GONE
            setBackgroundColor(Color.argb(230, 15, 20, 35))
            setPadding(dp(16), dp(16), dp(16), dp(16))
            layoutParams = FrameLayout.LayoutParams(-1, -1)
        }
        playerErrorText = TextView(this).apply {
            text = "Stream unavailable or offline."
            textSize = 14f
            setTextColor(Color.rgb(255, 160, 160))
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(10))
        }
        val retryBtn = pillBtn("🔄 Retry Stream (دوبارہ کوشش کریں)", redAccent) {
            currentPlaying?.let { playChannel(it) }
        }
        playerErrorBox.addView(playerErrorText)
        playerErrorBox.addView(retryBtn)

        playerContainer.addView(videoView)
        playerContainer.addView(playerTopOverlay)
        playerContainer.addView(playerErrorBox)
        root.addView(playerContainer)

        // Country Selector Bar (Step 1: Select Country)
        val cScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        countryRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        cScroll.addView(countryRow)
        root.addView(cScroll, matchWrap())

        // Category Filter Bar (Step 2: Select Category)
        val catScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        categoryRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        catScroll.addView(categoryRow)
        root.addView(catScroll, matchWrap())

        // Search Box
        val searchBox = EditText(this).apply {
            hint = "🔍 Search channel name (e.g. Geo, ARY, PTV, Sports)..."
            setHintTextColor(Color.GRAY)
            setTextColor(Color.WHITE)
            textSize = 13f
            setSingleLine(true)
            setPadding(dp(12), dp(9), dp(12), dp(9))
            background = roundBox(inputBg, borderCol, 12)
            addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    searchQuery = s?.toString()?.trim() ?: ""
                    renderChannels()
                }
                override fun afterTextChanged(s: android.text.Editable?) {}
            })
        }
        root.addView(searchBox, matchWrap())

        statusLabel = TextView(this).apply {
            text = "Loading Live TV channels & playlists..."
            textSize = 12f
            setTextColor(Color.LTGRAY)
            setPadding(dp(4), 0, dp(4), dp(6))
        }
        root.addView(statusLabel)

        val listScroll = ScrollView(this).apply { isFillViewport = true }
        channelListBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        listScroll.addView(channelListBox)
        root.addView(listScroll, LinearLayout.LayoutParams(-1, 0, 1f))

        setContentView(root)
        renderCountryPills()
        renderCategoryPills()
    }

    private fun toggleFullscreen() {
        isFullScreen = !isFullScreen
        val vis = if (isFullScreen) View.GONE else View.VISIBLE
        try {
            val parentGroup = playerContainer.parent as? android.view.ViewGroup
            if (parentGroup != null) {
                for (idx in 0 until parentGroup.childCount) {
                    val child = parentGroup.getChildAt(idx)
                    if (child !== playerContainer) {
                        child.visibility = vis
                    }
                }
            }
        } catch (_: Throwable) {}

        val topBar = (0 until playerContainer.childCount)
            .map { playerContainer.getChildAt(it) }
            .firstOrNull { it is LinearLayout && it.orientation == LinearLayout.HORIZONTAL }

        if (isFullScreen) {
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            playerContainer.layoutParams = LinearLayout.LayoutParams(-1, -1)
            topBar?.visibility = View.GONE
            playerContainer.setOnClickListener {
                topBar?.visibility = if (topBar?.visibility == View.VISIBLE) View.GONE else View.VISIBLE
            }
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = (
                View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            )
        } else {
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            playerContainer.layoutParams = LinearLayout.LayoutParams(-1, dp(215))
            topBar?.visibility = View.VISIBLE
            playerContainer.setOnClickListener(null)
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_VISIBLE
        }
    }

    private fun renderCountryPills() {
        countryRow.removeAllViews()
        for ((key, label) in dynamicCountries) {
            val active = (selectedCountry.equals(key, ignoreCase = true) && specialFilter == "NONE")
            val btn = pillBtn(label, if (active) redAccent else cardBg) {
                specialFilter = "NONE"
                selectedCountry = key
                renderCountryPills()
                renderChannels()
            }
            countryRow.addView(btn)
        }
    }

    private fun renderCategoryPills() {
        categoryRow.removeAllViews()
        val allowed = if (isKidsMode()) listOf("Kids", "Religious") else categories
        if (isKidsMode() && selectedCategory !in allowed) selectedCategory = "Kids"
        for (cat in allowed) {
            val active = (selectedCategory.equals(cat, ignoreCase = true) && specialFilter == "NONE")
            val btn = pillBtn(cat, if (active) blueAccent else inputBg) {
                specialFilter = "NONE"
                selectedCategory = cat
                renderCategoryPills()
                renderChannels()
            }
            categoryRow.addView(btn)
        }
    }

    private var lastIptvError: String = ""
    private var renderLimit: Int = 120
    private var lastPublishMs: Long = 0L

        private fun loadCachedChannelsNow() {
        try {
            val prefs = getSharedPreferences("streamx_prefs", android.content.Context.MODE_PRIVATE)
            val raw = prefs.getString("iptv_cached_channels_v1", null) ?: return
            val arr = org.json.JSONArray(raw)
            val restored = ArrayList<LiveChannel>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                restored.add(LiveChannel(
                    o.optString("id"),
                    o.optString("name"),
                    o.optString("country", "Pakistan"),
                    o.optString("category", "Entertainment"),
                    o.optString("streamUrl"),
                    o.optString("logoUrl")
                ))
            }
            if (restored.isNotEmpty()) {
                allChannels.clear()
                allChannels.addAll(restored)
                for (ch in allChannels) {
                    if (ch.country.isNotBlank() && dynamicCountries.keys.none { it.equals(ch.country, true) }) {
                        dynamicCountries[ch.country] = "🌐 ${ch.country}"
                    }
                }
                renderCountryPills()
                renderChannels()
            }
        } catch (_: Throwable) {}
    }

    private fun saveChannelsToCache(list: List<LiveChannel>) {
        try {
            val arr = org.json.JSONArray()
            for (ch in list.take(1500)) {
                arr.put(org.json.JSONObject().apply {
                    put("id", ch.id)
                    put("name", ch.name)
                    put("country", ch.country)
                    put("category", ch.category)
                    put("streamUrl", ch.streamUrl)
                    put("logoUrl", ch.logoUrl)
                })
            }
            getSharedPreferences("streamx_prefs", android.content.Context.MODE_PRIVATE)
                .edit().putString("iptv_cached_channels_v1", arr.toString()).apply()
        } catch (_: Throwable) {}
    }

private fun loadAllIptvSources() {
        if (allChannels.isEmpty()) loadCachedChannelsNow()
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO).launch {
            val loaded = java.util.Collections.synchronizedList(mutableListOf<LiveChannel>())
            fun publishChannels(force: Boolean = false) {
                val snapshot = synchronized(loaded) { loaded.distinctBy { it.streamUrl } }
                if (snapshot.isEmpty()) return
                saveChannelsToCache(snapshot)
                val now = System.currentTimeMillis()
                if (!force && allChannels.isNotEmpty() && (now - lastPublishMs) < 3500L) return
                lastPublishMs = now
                runOnUiThread {
                    allChannels.clear()
                    allChannels.addAll(snapshot)
                    for (ch in allChannels) {
                        if (ch.country.isNotBlank() && dynamicCountries.keys.none { it.equals(ch.country, true) }) {
                            dynamicCountries[ch.country] = "🌐 ${ch.country}"
                        }
                    }
                    renderCountryPills()
                    renderChannels()
                }
            }

            val priorityPlaylists = listOf(
                "https://cdn.jsdelivr.net/gh/iptv-org/iptv@master/countries/pk.m3u" to "Pakistan",
                "https://raw.githubusercontent.com/iptv-org/iptv/master/streams/pk.m3u" to "Pakistan",
                "https://cdn.jsdelivr.net/gh/iptv-org/iptv@master/languages/urd.m3u" to "Pakistan"
            )
            for ((url, country) in priorityPlaylists) {
                loaded.addAll(parseM3uPlaylistSuspend(url, country))
                publishChannels()
            }

            if (loaded.isEmpty()) {
                runOnUiThread {
                    android.widget.Toast.makeText(
                        this@StreamXLiveTvActivity,
                        "Live TV Error: ${lastIptvError.ifBlank { "No channels returned" }}",
                        android.widget.Toast.LENGTH_LONG
                    ).show()
                    renderChannels()
                }
            }

            val otherPlaylists = listOf(
                "https://cdn.jsdelivr.net/gh/iptv-org/iptv@master/countries/in.m3u" to "India",
                "https://cdn.jsdelivr.net/gh/iptv-org/iptv@master/countries/uk.m3u" to "UK",
                "https://cdn.jsdelivr.net/gh/iptv-org/iptv@master/countries/us.m3u" to "USA",
                "https://cdn.jsdelivr.net/gh/iptv-org/iptv@master/countries/ae.m3u" to "UAE",
                "https://cdn.jsdelivr.net/gh/iptv-org/iptv@master/countries/sa.m3u" to "Saudi Arabia",
                "https://cdn.jsdelivr.net/gh/iptv-org/iptv@master/categories/sports.m3u" to "All"
            )
            for ((url, country) in otherPlaylists) {
                loaded.addAll(parseM3uPlaylistSuspend(url, country))
                publishChannels()
            }

            try {
                withToken { token ->
                    val chJson = httpGetJson(fsUrl("iptv_channels?pageSize=200"), token)
                    val chDocs = chJson?.optJSONArray("documents")
                    if (chDocs != null) {
                        for (i in 0 until chDocs.length()) {
                            val doc = chDocs.getJSONObject(i)
                            val id = doc.optString("name").substringAfterLast("/")
                            val fields = doc.optJSONObject("fields") ?: continue
                            val name = fields.optJSONObject("name")?.optString("stringValue") ?: continue
                            val url = fields.optJSONObject("streamUrl")?.optString("stringValue") ?: continue
                            val country = fields.optJSONObject("country")?.optString("stringValue")?.ifBlank { "Pakistan" } ?: "Pakistan"
                            val cat = fields.optJSONObject("category")?.optString("stringValue")?.ifBlank { "Entertainment" } ?: "Entertainment"
                            val logo = fields.optJSONObject("logoUrl")?.optString("stringValue") ?: ""
                            if (url.isNotBlank()) loaded.add(LiveChannel(id, name, country, cat, url, logo))
                        }
                    }
                    val plJson = httpGetJson(fsUrl("iptv_playlists?pageSize=50"), token)
                    val plDocs = plJson?.optJSONArray("documents")
                    if (plDocs != null) {
                        for (i in 0 until plDocs.length()) {
                            val fields = plDocs.getJSONObject(i).optJSONObject("fields") ?: continue
                            val m3uUrl = (fields.optJSONObject("url")?.optString("stringValue")
                                ?: fields.optJSONObject("m3uUrl")?.optString("stringValue")
                                ?: fields.optJSONObject("link")?.optString("stringValue") ?: "").trim()
                            val defCountry = fields.optJSONObject("country")?.optString("stringValue")?.ifBlank { "Pakistan" } ?: "Pakistan"
                            if (m3uUrl.isNotBlank()) loaded.addAll(parseM3uPlaylist(m3uUrl, defCountry))
                        }
                    }
                    publishChannels()
                }
            } catch (_: Throwable) {}
        }
    }

    private fun httpGetJson(urlStr: String, token: String?): org.json.JSONObject? {
        return try {
            val conn = (java.net.URL(urlStr).openConnection() as java.net.HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10000
                readTimeout = 10000
                if (!token.isNullOrBlank()) setRequestProperty("Authorization", "Bearer $token")
            }
            if (conn.responseCode in 200..299) {
                val txt = conn.inputStream.bufferedReader().use { it.readText() }
                org.json.JSONObject(txt)
            } else null
        } catch (_: Throwable) { null }
    }

    private suspend fun parseM3uPlaylistSuspend(m3uUrl: String, defaultCountry: String): List<LiveChannel> {
        return try {
            val resp = com.lagradost.cloudstream3.app.get(
                m3uUrl,
                headers = mapOf("User-Agent" to "Mozilla/5.0 (Linux; Android 13) StreamX-IPTV/1.0"),
                timeout = 20L
            )
            if (resp.code !in 200..299 || resp.text.isBlank()) {
                lastIptvError = "HTTP ${resp.code} on ${m3uUrl.substringAfterLast("/")}"
                return parseM3uPlaylist(m3uUrl, defaultCountry)
            }
            parseM3uText(resp.text, defaultCountry)
        } catch (e: Throwable) {
            lastIptvError = "${e.javaClass.simpleName}: ${e.message}"
            parseM3uPlaylist(m3uUrl, defaultCountry)
        }
    }

    private fun parseM3uPlaylist(m3uUrl: String, defaultCountry: String): List<LiveChannel> {
        return try {
            val conn = (java.net.URL(m3uUrl).openConnection() as java.net.HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = true
                connectTimeout = 15000
                readTimeout = 20000
                setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 13) StreamX-IPTV/1.0")
            }
            if (conn.responseCode !in 200..299) {
                lastIptvError = "HTTP ${conn.responseCode} on ${m3uUrl.substringAfterLast("/")}"
                return emptyList()
            }
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            parseM3uText(body, defaultCountry)
        } catch (e: Throwable) {
            lastIptvError = "${e.javaClass.simpleName}: ${e.message}"
            emptyList()
        }
    }

    private fun extractM3uAttr(line: String, attr: String): String {
        val marker = "$attr="
        val idx = line.indexOf(marker, ignoreCase = true)
        if (idx == -1) return ""
        val after = line.substring(idx + marker.length).trimStart()
        return when {
            after.startsWith('"') -> after.drop(1).substringBefore('"')
            after.startsWith('\'') -> after.drop(1).substringBefore('\'')
            else -> after.substringBefore(' ').substringBefore(',')
        }
    }

    private fun parseM3uText(body: String, defaultCountry: String): List<LiveChannel> {
        val result = mutableListOf<LiveChannel>()
        var pendingName = ""
        var pendingCountry = defaultCountry
        var pendingCategory = "Entertainment"
        var pendingLogo = ""
        for (rawLine in body.lineSequence()) {
            val line = rawLine.trim().removePrefix("\ufeff")
            if (line.startsWith("#EXTINF")) {
                pendingName = line.substringAfterLast(",").trim().ifBlank { "Live Channel" }
                pendingLogo = extractM3uAttr(line, "tvg-logo")
                val rawCountry = extractM3uAttr(line, "tvg-country")
                val rawGroup = extractM3uAttr(line, "group-title")
                pendingCountry = detectCountry(rawCountry, rawGroup, pendingName, defaultCountry)
                pendingCategory = detectCategory(rawGroup, pendingName)
            } else if (line.startsWith("http://") || line.startsWith("https://")) {
                val id = "m3u_${line.hashCode()}"
                result.add(LiveChannel(id, pendingName.ifBlank { "Channel" }, pendingCountry, pendingCategory, line, pendingLogo))
                pendingName = ""
            }
        }
        return result
    }

    private fun detectCountry(tvgCountry: String, group: String, name: String, fallback: String): String {
        val hay = "$tvgCountry $group $name".lowercase()
        return when {
            hay.contains("pk") || hay.contains("pakistan") || hay.contains("geo") || hay.contains("ary") || hay.contains("ptv") || hay.contains("hum ") || hay.contains("samaa") || hay.contains("bol ") || hay.contains("dunya") || hay.contains("express") || hay.contains("ary ") || hay.contains("ptv") || hay.contains("hum ") || hay.contains("samaa") || hay.contains("dunyanews") -> "Pakistan"
            hay.contains("in") && tvgCountry.equals("IN", true) || hay.contains("india") || hay.contains("hindi") || hay.contains("star plus") || hay.contains("zee ") || hay.contains("sony ") || hay.contains("aaj tak") -> "India"
            hay.contains("uk") || hay.contains("united kingdom") || hay.contains("bbc") || hay.contains("sky ") -> "UK"
            hay.contains("us") && tvgCountry.equals("US", true) || hay.contains("usa") || hay.contains("united states") || hay.contains("cnn") || hay.contains("fox") -> "USA"
            hay.contains("bd") || hay.contains("bangladesh") || hay.contains("somoy") || hay.contains("jamuna") -> "Bangladesh"
            hay.contains("uae") || hay.contains("dubai") || hay.contains("abu dhabi") -> "UAE"
            hay.contains("saudi") || hay.contains("makkah") || hay.contains("madinah") || hay.contains("al arabiya") -> "Saudi Arabia"
            tvgCountry.equals("GB", true) -> "UK"
            tvgCountry.equals("AE", true) -> "UAE"
            tvgCountry.equals("SA", true) -> "Saudi Arabia"
            tvgCountry.isNotBlank() -> tvgCountry
            fallback.equals("All", true) -> "Pakistan"
            else -> fallback
        }
    }

    private fun detectCategory(group: String, name: String): String {
        val hay = "$group $name".lowercase()
        return when {
            hay.contains("news") -> "News"
            hay.contains("sport") || hay.contains("cricket") || hay.contains("football") || hay.contains("ten ") || hay.contains("ptv sports") -> "Sports"
            hay.contains("kid") || hay.contains("cartoon") || hay.contains("nick") || hay.contains("disney") -> "Kids"
            hay.contains("movie") || hay.contains("cinema") || hay.contains("film") -> "Movies"
            hay.contains("music") || hay.contains("mtv") || hay.contains("9xm") -> "Music"
            hay.contains("relig") || hay.contains("islam") || hay.contains("quran") || hay.contains("madani") || hay.contains("makkah") -> "Religious"
            hay.contains("doc") || hay.contains("discovery") || hay.contains("nat geo") -> "Documentary"
            else -> "Entertainment"
        }
    }

    private fun renderChannels() {
        channelListBox.removeAllViews()
        val favs = getFavorites()
        val recents = getRecentIds()
        val kids = isKidsMode()

        val filtered = allChannels.filter { ch ->
            val kidsOk = !kids || ch.category.equals("Kids", true) || ch.category.equals("Religious", true)
            val searchOk = searchQuery.isBlank() || ch.name.contains(searchQuery, ignoreCase = true)
            val filterOk = when (specialFilter) {
                "FAVORITES" -> favs.contains(ch.id)
                "RECENT" -> recents.contains(ch.id)
                else -> {
                    val countryOk = selectedCountry.equals("All", true) || ch.country.equals(selectedCountry, true)
                    val catOk = selectedCategory.equals("All", true) || ch.category.equals(selectedCategory, true)
                    countryOk && catOk
                }
            }
            kidsOk && searchOk && filterOk
        }

        statusLabel.text = if (allChannels.isEmpty()) {
            "Loading Live TV channels... (${lastIptvError.ifBlank { "Connecting to Pakistan & World TV..." }})"
        } else {
            "Showing ${filtered.size} channels  (${selectedCountry} • ${selectedCategory})"
        }

        if (filtered.isEmpty()) {
            val empty = TextView(this).apply {
                text = if (allChannels.isEmpty())
                    "Admin Panel > IPTV & Playlists میں جا کر اپنا All-Country M3U لنک یا چینل شامل کریں۔"
                else
                    "اس ملک یا کیٹیگری میں کوئی چینل نہیں ملا۔ اوپر سے 'All Countries' یا 'All' منتخب کر کے دیکھیں۔"
                textSize = 14f
                setTextColor(Color.LTGRAY)
                gravity = Gravity.CENTER
                setPadding(dp(16), dp(30), dp(16), dp(30))
            }
            channelListBox.addView(empty)
            return
        }

        val visibleList = filtered.take(renderLimit)
            for (ch in visibleList) {
            val isFav = favs.contains(ch.id)
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = roundBox(cardBg, borderCol, 14)
                setPadding(dp(12), dp(10), dp(12), dp(10))
                isFocusable = true
                setOnClickListener { playChannel(ch) }
            }

            // Channel Logo Badge (Initials + Accent Color)
            val badgeText = ch.name.take(3).uppercase()
            val logoBadge = TextView(this).apply {
                text = badgeText
                textSize = 13f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                background = roundBox(blueAccent, goldCol, 12)
                layoutParams = LinearLayout.LayoutParams(dp(48), dp(48)).apply { rightMargin = dp(12) }
            }

            val infoCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            }
            val chName = TextView(this).apply {
                text = ch.name
                textSize = 15f
                setTextColor(Color.WHITE)
                typeface = Typeface.DEFAULT_BOLD
            }
            val chMeta = TextView(this).apply {
                text = "${ch.country}  •  ${ch.category}"
                textSize = 12f
                setTextColor(goldCol)
            }
            infoCol.addView(chName)
            infoCol.addView(chMeta)

            val favBtn = pillBtn(if (isFav) "★" else "☆", if (isFav) goldCol else inputBg) {
                toggleFavorite(ch)
            }
            if (isFav) favBtn.setTextColor(Color.BLACK)

            val playBtn = pillBtn("▶ Play", redAccent) { playChannel(ch) }

            row.addView(logoBadge)
            row.addView(infoCol)
            row.addView(favBtn)
            row.addView(playBtn)
            channelListBox.addView(row, matchWrap())
        }
            if (filtered.size > renderLimit) {
                val moreBtn = android.widget.Button(this).apply {
                    text = "Load More Channels (+${filtered.size - renderLimit})"
                    setTextColor(android.graphics.Color.WHITE)
                    background = roundBox(android.graphics.Color.parseColor("#D32F2F"), android.graphics.Color.parseColor("#FFD54F"), 14)
                    setOnClickListener {
                        renderLimit += 120
                        renderChannels()
                    }
                }
                channelListBox.addView(moreBtn)
            }
    }

    private fun playChannel(ch: LiveChannel) {
        currentPlaying = ch
        markRecent(ch)
        playerContainer.visibility = View.VISIBLE
        playerErrorBox.visibility = View.GONE
        playerTitle.text = "🔴 LIVE: ${ch.name} (${ch.country})"
        try {
            videoView.stopPlayback()
            videoView.setVideoURI(Uri.parse(ch.streamUrl))
            videoView.setOnPreparedListener { mp ->
                playerErrorBox.visibility = View.GONE
                mp.start()
            }
            videoView.setOnErrorListener { _, what, extra ->
                playerErrorText.text = "Stream unavailable or failed to load (Code: $what/$extra).\nچینل اس وقت دستیاب نہیں ہے یا لنک بند ہے۔"
                playerErrorBox.visibility = View.VISIBLE
                true
            }
            videoView.start()
        } catch (e: Throwable) {
            playerErrorText.text = "Playback error: ${e.localizedMessage ?: "Unsupported stream"}"
            playerErrorBox.visibility = View.VISIBLE
        }
    }

    private fun pillBtn(label: String, col: Int, onClick: () -> Unit) = Button(this).apply {
        text = label
        textSize = 12f
        isAllCaps = false
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(Color.WHITE)
        background = roundBox(col, borderCol, 10)
        setPadding(dp(10), dp(6), dp(10), dp(6))
        isFocusable = true
        layoutParams = LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(6) }
        setOnClickListener { onClick() }
    }

    private fun matchWrap() = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) }
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
}
