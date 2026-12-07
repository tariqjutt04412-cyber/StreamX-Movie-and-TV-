package com.lagradost.cloudstream3.streamx

import android.Manifest
import android.app.Activity
import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.util.Log
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.preference.PreferenceManager
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.lagradost.cloudstream3.R
import com.lagradost.cloudstream3.ui.account.AccountSelectActivity2
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.concurrent.thread

class StreamXGateActivity : Activity() {
    private val auth by lazy { FirebaseAuth.getInstance() }
    private val bg = Color.rgb(5, 5, 7)
    private val cardBg = Color.rgb(16, 16, 19)
    private val inputBg = Color.rgb(13, 19, 34)
    private val borderCol = Color.argb(125, 255, 255, 255)
    private val accentPrimary = Color.rgb(34, 34, 40)
    private val accentSecondary = Color.rgb(22, 22, 26)
    private val goldCol = Color.WHITE

    private var username = ""
    private var paymentNumber = "Admin payment details are not configured yet"
    private var whatsappNumber = ""
    private var monthlyPrice = 100
    private var durationDays = 30
    private var updateReceiver: BroadcastReceiver? = null

    private val adminEmails = setOf("tariq1@streamx.com", "tariq@streamx.com")

    private fun configurePhoneStorageDownloads() {
        try {
            if (Build.VERSION.SDK_INT in 23..29) {
                if (checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                    requestPermissions(arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE, Manifest.permission.READ_EXTERNAL_STORAGE), 101)
                }
            }
            val publicDir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                "StreamX"
            )
            if (!publicDir.exists()) publicDir.mkdirs()

            val prefs = PreferenceManager.getDefaultSharedPreferences(this)
            val key = getString(R.string.download_path_key)
            if (prefs.getString(key, null).isNullOrBlank()) {
                prefs.edit().putString(key, publicDir.absolutePath).apply()
            }
        } catch (_: Throwable) {
        }
    }

    private fun getProjectId(): String {
        return try {
            FirebaseApp.getInstance().options.projectId ?: "cloud-movie-and-tv"
        } catch (_: Throwable) {
            "cloud-movie-and-tv"
        }
    }

    private fun fsUrl(docPath: String): String {
        return "https://firestore.googleapis.com/v1/projects/${getProjectId()}/databases/(default)/documents/$docPath"
    }

    private fun fsGet(docPath: String, token: String?, onResult: (JSONObject?, Int, String?) -> Unit) {
        thread {
            try {
                val conn = (URL(fsUrl(docPath)).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 10000
                    readTimeout = 10000
                    if (!token.isNullOrBlank()) setRequestProperty("Authorization", "Bearer $token")
                }
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
                runOnUiThread {
                    if (code in 200..299) onResult(JSONObject(text), code, null)
                    else onResult(null, code, text)
                }
            } catch (e: Throwable) {
                runOnUiThread { onResult(null, -1, e.localizedMessage ?: "Network error") }
            }
        }
    }

    private fun fsPatch(docPath: String, fields: JSONObject, token: String?, onDone: (Boolean, String?) -> Unit) {
        thread {
            try {
                val conn = (URL(fsUrl(docPath)).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    setRequestProperty("X-HTTP-Method-Override", "PATCH")
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                    connectTimeout = 10000
                    readTimeout = 10000
                    if (!token.isNullOrBlank()) setRequestProperty("Authorization", "Bearer $token")
                    doOutput = true
                }
                val payload = JSONObject().put("fields", fields).toString()
                conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
                val code = conn.responseCode
                val err = if (code in 200..299) null else conn.errorStream?.bufferedReader()?.use { it.readText() }
                runOnUiThread { onDone(code in 200..299, err) }
            } catch (e: Throwable) {
                runOnUiThread { onDone(false, e.localizedMessage) }
            }
        }
    }

    private fun getStringField(doc: JSONObject?, key: String): String? {
        return doc?.optJSONObject("fields")?.optJSONObject(key)?.optString("stringValue")?.takeIf { it.isNotEmpty() }
    }

    private fun getIntField(doc: JSONObject?, key: String, defaultVal: Int): Int {
        val raw = doc?.optJSONObject("fields")?.optJSONObject(key)?.optString("integerValue")
        return raw?.toIntOrNull() ?: defaultVal
    }

    private fun getLongField(doc: JSONObject?, key: String, defaultVal: Long): Long {
        val raw = doc?.optJSONObject("fields")?.optJSONObject(key)?.optString("integerValue")
        return raw?.toLongOrNull() ?: defaultVal
    }

    private fun getBoolField(doc: JSONObject?, key: String, defaultVal: Boolean): Boolean {
        val f = doc?.optJSONObject("fields")?.optJSONObject(key) ?: return defaultVal
        return if (f.has("booleanValue")) f.getBoolean("booleanValue") else defaultVal
    }

    private fun getTimestampField(doc: JSONObject?, key: String): Date? {
        val ts = doc?.optJSONObject("fields")?.optJSONObject(key)?.optString("timestampValue") ?: return null
        return try {
            val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
            fmt.parse(ts.substringBefore(".").substringBefore("Z"))
        } catch (_: Throwable) { null }
    }

    private fun strVal(v: String) = JSONObject().put("stringValue", v)
    private fun intVal(v: Long) = JSONObject().put("integerValue", v.toString())
    private fun boolVal(v: Boolean) = JSONObject().put("booleanValue", v)
    private fun nowVal(): JSONObject {
        val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return JSONObject().put("timestampValue", fmt.format(Date()))
    }

    private fun installCrashGuard() {
        val prevHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                val trace = Log.getStackTraceString(throwable)
                getSharedPreferences("streamx_crash_guard", Context.MODE_PRIVATE)
                    .edit()
                    .putString("last_crash", trace)
                    .commit()
            } catch (_: Throwable) {}
            prevHandler?.uncaughtException(thread, throwable)
        }
    }

    private fun getCurrentVersionCode(): Long {
        return try {
            val pInfo = packageManager.getPackageInfo(packageName, 0)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) pInfo.longVersionCode
            else @Suppress("DEPRECATION") pInfo.versionCode.toLong()
        } catch (_: Exception) { 1L }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        var streamxPermanentPluginCache = true
        if (streamxPermanentPluginCache) {
            try {
                val pluginDir = java.io.File(filesDir, "plugins")
                val hasSavedPlugins = pluginDir.exists() && (pluginDir.listFiles()?.any { it.name.endsWith(".cs3") } == true)
                val defPrefs = android.preference.PreferenceManager.getDefaultSharedPreferences(this)
                // Never reset/re-download plugins from 0% once saved on phone
                defPrefs.edit()
                    .putBoolean("auto_update_plugins", !hasSavedPlugins)
                    .putBoolean("skip_plugin_reload", hasSavedPlugins)
                    .apply()
            } catch (_: Throwable) {}
        }

        var streamx18PlusPolicyEnforced = true
        if (streamx18PlusPolicyEnforced) {
            try {
                val sp = getSharedPreferences("streamx_prefs", android.content.Context.MODE_PRIVATE)
                val allow18 = sp.getBoolean("allow18Plus", false)
                android.preference.PreferenceManager.getDefaultSharedPreferences(this)
                    .edit().putBoolean("enable_nsfw", allow18).apply()
            } catch (_: Throwable) {}
        }

        super.onCreate(savedInstanceState)
        var streamxFrontUpdateChecked = false
        if (!streamxFrontUpdateChecked) {
            streamxFrontUpdateChecked = true
            Thread {
                try {
                    val u = java.net.URL("https://api.github.com/repos/tariqjutt04412-cyber/StreamX-Movie-and-TV-/releases/latest")
                    val c = (u.openConnection() as java.net.HttpURLConnection).apply {
                        requestMethod = "GET"
                        connectTimeout = 8000
                        readTimeout = 8000
                        setRequestProperty("Accept", "application/vnd.github+json")
                    }
                    if (c.responseCode in 200..299) {
                        val obj = org.json.JSONObject(c.inputStream.bufferedReader().use { it.readText() })
                        val tag = obj.optString("tag_name").filter { it.isDigit() }.toLongOrNull() ?: 0L
                        val releaseUpdatedAt = obj.optString("updated_at").ifEmpty { obj.optString("published_at") }
                        val pInfo = packageManager.getPackageInfo(packageName, 0)
                        val currentCode = if (android.os.Build.VERSION.SDK_INT >= 28) pInfo.longVersionCode else @Suppress("DEPRECATION") pInfo.versionCode.toLong()
                        val sdf = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US).apply {
                            timeZone = java.util.TimeZone.getTimeZone("UTC")
                        }
                        val installedIsoUtc = sdf.format(java.util.Date(pInfo.lastUpdateTime + 120_000L))
                        var apkLink = ""
                        val assets = obj.optJSONArray("assets")
                        if (assets != null) {
                            for (i in 0 until assets.length()) {
                                val dl = assets.getJSONObject(i).optString("browser_download_url")
                                if (dl.endsWith(".apk")) { apkLink = dl; break }
                            }
                        }
                        val needsUpdate = false
                        if (needsUpdate && apkLink.startsWith("http")) {
                            runOnUiThread {
                                if (isFinishing || isDestroyed) return@runOnUiThread
                                val box = android.app.AlertDialog.Builder(this)
                                    .setTitle("⚠️ ضروری اپڈیٹ (Mandatory Update)")
                                    .setMessage("یہ اپڈیٹ آپ کے لیے ضروری ہے، براہِ کرم اسے لازمی اپڈیٹ کریں۔\n\nنوٹ: اپڈیٹ کرنے سے آپ کا لاگ ان، کوڈ اور ڈیوائس لاک محفوظ رہے گا۔")
                                    .setCancelable(false)
                                    .setPositiveButton("فوری اپڈیٹ کریں (Update Now)", null)
                                    .create()
                                box.setCanceledOnTouchOutside(false)
                                box.setOnShowListener {
                                    val btn = box.getButton(android.app.AlertDialog.BUTTON_POSITIVE)
                                    btn.setOnClickListener {
                                        btn.isEnabled = false
                                        btn.text = "ڈاؤن لوڈ ہو رہا ہے... 0%"
                                        Thread {
                                            try {
                                                val outFile = java.io.File(externalCacheDir ?: cacheDir, "StreamX_Update.apk")
                                                val dConn = (java.net.URL(apkLink).openConnection() as java.net.HttpURLConnection).apply {
                                                    instanceFollowRedirects = true
                                                    connectTimeout = 15000
                                                    readTimeout = 30000
                                                }
                                                val total = dConn.contentLength
                                                dConn.inputStream.use { input ->
                                                    java.io.FileOutputStream(outFile).use { output ->
                                                        val buf = ByteArray(16384)
                                                        var read: Int
                                                        var done = 0L
                                                        var lastPct = -1
                                                        while (input.read(buf).also { read = it } != -1) {
                                                            output.write(buf, 0, read)
                                                            done += read
                                                            if (total > 0) {
                                                                val pct = ((done * 100) / total).toInt()
                                                                if (pct != lastPct) {
                                                                    lastPct = pct
                                                                    runOnUiThread { btn.text = "ڈاؤن لوڈ ہو رہا ہے... $pct%" }
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                                runOnUiThread {
                                                    btn.isEnabled = true
                                                    btn.text = "انسٹال کریں (Install Now)"
                                                    try {
                                                        val apkUri = androidx.core.content.FileProvider.getUriForFile(
                                                            this,
                                                            "${packageName}.provider",
                                                            outFile
                                                        )
                                                        val installIntent = android.content.Intent(android.content.Intent.ACTION_VIEW).apply {
                                                            setDataAndType(apkUri, "application/vnd.android.package-archive")
                                                            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                                        }
                                                        startActivity(installIntent)
                                                    } catch (_: Throwable) {
                                                        startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(apkLink)))
                                                    }
                                                }
                                            } catch (_: Throwable) {
                                                runOnUiThread {
                                                    btn.isEnabled = true
                                                    btn.text = "دوبارہ کوشش کریں (Retry)"
                                                }
                                            }
                                        }.start()
                                    }
                                }
                                box.setOnDismissListener {
                                    if (!isFinishing && !isDestroyed) {
                                        window?.decorView?.postDelayed({
                                            try { if (!isFinishing && !isDestroyed) streamxShowUpdateIfNewer(box) } catch (_: Throwable) {}
                                        }, 600L)
                                    }
                                }
                                box.show()
                            }
                        }
                    }
                } catch (_: Throwable) {}
            }.start()
        }
        try {
            val dnsInitSp = getSharedPreferences("streamx_prefs", android.content.Context.MODE_PRIVATE)
            if (!dnsInitSp.getBoolean("dns_reset_to_none_v3", false)) {
                val defSp = getSharedPreferences("${packageName}_preferences", android.content.Context.MODE_PRIVATE)
                defSp.edit().putInt(getString(com.lagradost.cloudstream3.R.string.dns_key), 0).apply()
                dnsInitSp.edit().putBoolean("dns_reset_to_none_v3", true).apply()
            }
        } catch (_: Throwable) {}
        StreamXDockManager.init(application)
        val sp = getSharedPreferences("streamx_prefs", Context.MODE_PRIVATE)
        if (!sp.contains("home_mode")) sp.edit().putString("home_mode", "AUTO").apply()
        androidx.preference.PreferenceManager.getDefaultSharedPreferences(this).edit().putBoolean(getString(com.lagradost.cloudstream3.R.string.enable_nsfw_on_providers_key), true).apply()
        window.statusBarColor = bg
        window.navigationBarColor = bg
        configurePhoneStorageDownloads()

        val prefs = getSharedPreferences("streamx_crash_guard", Context.MODE_PRIVATE)
        val lastCrash = prefs.getString("last_crash", null)
        if (!lastCrash.isNullOrBlank()) {
            prefs.edit().remove("last_crash").commit()
            showCrashScreen(lastCrash)
            return
        }

        installCrashGuard()
        showLoading()
        checkRemoteConfigAndProceed()
    }

    override fun onDestroy() {
        super.onDestroy()
        updateReceiver?.let { try { unregisterReceiver(it) } catch (_: Exception) {} }
    }

    private fun showCrashScreen(trace: String) {
        val c = base("System Notice", "Playback screen encountered an error:")
        val shortTrace = if (trace.length > 1400) trace.substring(0, 1400) else trace
        val errView = TextView(this).apply {
            text = shortTrace
            textSize = 12f
            setTextColor(Color.rgb(255, 160, 160))
            background = roundBox(inputBg, borderCol, 14)
            setPadding(dp(12), dp(12), dp(12), dp(12))
            setTextIsSelectable(true)
        }
        c.addView(errView, matchWrap())
        c.addView(button("Copy Error Details", accentSecondary) {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("StreamX Error", trace))
            toast("Error copied!")
        }, matchWrap())
        c.addView(button("Retry", accentPrimary) {
            installCrashGuard()
            showLoading()
            checkRemoteConfigAndProceed()
        }, matchWrap())
        c.addView(button("Sign Out", cardBg) { auth.signOut(); showAuth() }, matchWrap())
    }

    private fun withIdToken(onToken: (String?) -> Unit) {
        val u = auth.currentUser
        if (u == null) { onToken(null); return }
        u.getIdToken(false)
            .addOnSuccessListener { onToken(it.token) }
            .addOnFailureListener { onToken(null) }
    }

    private fun checkRemoteConfigAndProceed() {
        withIdToken { token ->
            fsGet("app_settings/public", token) { cfg, code, _ ->
                if (code == 404) {
                    val defaults = JSONObject()
                        .put("latestVersionCode", intVal(getCurrentVersionCode()))
                        .put("latestVersionName", strVal("1.0.0"))
                        .put("apkUrl", strVal(""))
                        .put("updateNotes", strVal("Bug fixes and improvements"))
                        .put("forceUpdate", boolVal(false))
                        .put("maintenanceMode", boolVal(false))
                        .put("maintenanceMessage", strVal("StreamX is under maintenance."))
                        .put("paymentNumber", strVal("0300-0000000"))
                        .put("whatsappNumber", strVal("03000000000"))
                        .put("monthlyPricePkr", intVal(100L))
                        .put("subscriptionDays", intVal(30L))
                    fsPatch("app_settings/public", defaults, token) { _, _ -> continueAuthFlow() }
                    return@fsGet
                }

                if (cfg != null) {
                    paymentNumber = getStringField(cfg, "paymentNumber") ?: paymentNumber
                    whatsappNumber = getStringField(cfg, "whatsappNumber") ?: ""
                    monthlyPrice = getIntField(cfg, "monthlyPricePkr", 100)
                    durationDays = getIntField(cfg, "subscriptionDays", 30)

                    val maintenance = getBoolField(cfg, "maintenanceMode", false)
                    val maintenanceMsg = getStringField(cfg, "maintenanceMessage") ?: "StreamX is under maintenance."
                    val latestCode = getLongField(cfg, "latestVersionCode", getCurrentVersionCode())
                    val latestName = getStringField(cfg, "latestVersionName") ?: "New Version"
                    val apkUrl = getStringField(cfg, "apkUrl") ?: ""
                    val notes = getStringField(cfg, "updateNotes") ?: ""
                    val forceUpdate = getBoolField(cfg, "forceUpdate", false)

                    val emailLower = (auth.currentUser?.email ?: "").lowercase()
                    val isAdminUser = adminEmails.contains(emailLower)

                    if (maintenance && !isAdminUser) {
                        showMaintenance(maintenanceMsg)
                        return@fsGet
                    }

                    if (latestCode > getCurrentVersionCode() && apkUrl.isNotBlank()) {
                        showUpdateAvailable(latestName, notes, apkUrl, forceUpdate)
                        return@fsGet
                    }
                }
                continueAuthFlow()
            }
        }
    }

    private fun continueAuthFlow() {
        if (auth.currentUser != null) checkAccess() else showAuth()
    }

    private fun showMaintenance(msg: String) {
        val c = base("Maintenance", msg)
        c.addView(button("Retry", accentPrimary) { showLoading(); checkRemoteConfigAndProceed() }, matchWrap())
    }

    private fun showUpdateAvailable(versionName: String, notes: String, apkUrl: String, forceUpdate: Boolean) {
        val c = base("Update Available ($versionName)", "A new version of StreamX Cinema is ready.")
        if (notes.isNotBlank()) c.addView(label(notes, 14f, Color.WHITE), matchWrap())
        c.addView(button("Update Now (In-App Download)", accentPrimary) { startInAppUpdate(apkUrl) }, matchWrap())
        c.addView(button("Download via Browser", accentSecondary) {
            try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(apkUrl))) }
            catch (_: Exception) { toast("Cannot open link") }
        }, matchWrap())
        if (!forceUpdate) c.addView(button("Later", cardBg) { continueAuthFlow() }, matchWrap())
    }

    private fun startInAppUpdate(apkUrl: String) {
        try {
            toast("Downloading update to Downloads/StreamX...")
            val dm = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val request = DownloadManager.Request(Uri.parse(apkUrl))
                .setTitle("StreamX Update")
                .setDescription("Downloading latest StreamX APK...")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "StreamX/StreamX-Update.apk")
            val downloadId = dm.enqueue(request)

            updateReceiver?.let { try { unregisterReceiver(it) } catch (_: Exception) {} }
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context?, intent: Intent?) {
                    val id = intent?.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L) ?: -1L
                    if (id == downloadId) {
                        val apkUri = dm.getUriForDownloadedFile(downloadId)
                        if (apkUri != null) {
                            val install = Intent(Intent.ACTION_VIEW).apply {
                                setDataAndType(apkUri, "application/vnd.android.package-archive")
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            try { startActivity(install) }
                            catch (_: Exception) { toast("Open Downloads/StreamX to install update") }
                        }
                    }
                }
            }
            updateReceiver = receiver
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(receiver, IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE), Context.RECEIVER_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                registerReceiver(receiver, IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE))
            }
        } catch (_: Exception) {
            try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(apkUrl))) } catch (_: Exception) {}
        }
    }

    private fun roundBox(fillColor: Int, strokeColor: Int, radiusDp: Int): GradientDrawable {
        val topC = if (fillColor == Color.BLACK) Color.rgb(18, 18, 22) else Color.rgb(36, 36, 42)
        val botC = Color.rgb(8, 8, 10)
        return GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(topC, botC)).apply {
            cornerRadius = dp(radiusDp).toFloat()
            setStroke(dp(1), Color.argb(135, 255, 255, 255))
        }
    }

    private fun base(title: String, subtitle: String): LinearLayout {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(22), dp(18), dp(22))
            setBackgroundColor(bg)
        }
        val scroll = ScrollView(this).apply { isFillViewport = true }
        val outer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }

        val badge = TextView(this).apply {
            text = "  ★  4K MOVIES  •  DRAMAS  •  LIVE TV  ★  "
            textSize = 11f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = roundBox(Color.rgb(28, 22, 12), Color.rgb(120, 90, 20), 20)
            setPadding(dp(12), dp(6), dp(12), dp(6))
        }

        val brand = TextView(this).apply {
            text = "STREAMX"
            textSize = 34f
            letterSpacing = 0.14f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(0, dp(10), 0, dp(2))
        }

        val tagline = TextView(this).apply {
            text = "ULTRA HD CINEMA & STREAMING HUB"
            textSize = 11f
            letterSpacing = 0.12f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(18))
        }

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = roundBox(cardBg, borderCol, 20)
            setPadding(dp(18), dp(20), dp(18), dp(20))
        }

        val name = TextView(this).apply {
            text = title
            textSize = 21f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        }
        val desc = TextView(this).apply {
            text = subtitle
            textSize = 13f
            setTextColor(Color.rgb(175, 188, 210))
            gravity = Gravity.CENTER
            setPadding(0, dp(6), 0, dp(16))
        }

        card.addView(name, matchWrap())
        card.addView(desc, matchWrap())

        outer.addView(badge, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        outer.addView(brand, matchWrap())
        outer.addView(tagline, matchWrap())
        outer.addView(card, matchWrap())

        val footer = TextView(this).apply {
            text = "Downloads save directly to Phone Storage › Downloads › StreamX"
            textSize = 11f
            setTextColor(Color.rgb(120, 135, 160))
            gravity = Gravity.CENTER
            setPadding(0, dp(14), 0, 0)
        }
        outer.addView(footer, matchWrap())

        scroll.addView(outer)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        return card
    }

    private fun showLoading() {
        val c = base("StreamX Cinema", "Connecting to your streaming library...")
        c.addView(label("Loading your profile, please wait...", 14f, Color.LTGRAY), matchWrap())
        c.addView(button("Switch Account / Sign Out", cardBg) { auth.signOut(); showAuth() }, matchWrap())
    }

    private fun showAuth(message: String = "Sign in or create a free account to start watching") {
        val c = base("Member Access", message)
        val user = field("👤  Username (for new account)", false)
        val email = field("✉️  Email address", false)
        val pass = field("🔒  Password (min 6 chars)", true)

        val signIn = button("▶  Sign In & Watch Now", accentPrimary) {
            val e = email.text.toString().trim()
            val p = pass.text.toString()
            if (e.isBlank() || p.length < 6) toast("Enter a valid email and password (minimum 6 characters)")
            else auth.signInWithEmailAndPassword(e, p)
                .addOnSuccessListener { showLoading(); checkAccess() }
                .addOnFailureListener { showAuth(it.localizedMessage ?: "Sign-in failed") }
        }

        val register = button("＋  Create New Account", accentSecondary) {
            val u = user.text.toString().trim()
            val e = email.text.toString().trim()
            val p = pass.text.toString()
            if (u.length < 3 || e.isBlank() || p.length < 6) {
                toast("Enter username, email and password (minimum 6 characters)")
            } else {
                auth.createUserWithEmailAndPassword(e, p).addOnSuccessListener { result ->
                    val uid = result.user?.uid ?: return@addOnSuccessListener
                    val isAdmin = adminEmails.contains(e.lowercase())
                    val fields = JSONObject()
                        .put("uid", strVal(uid))
                        .put("username", strVal(u))
                        .put("email", strVal(e))
                        .put("role", strVal(if (isAdmin) "admin" else "customer"))
                        .put("accountStatus", strVal(if (isAdmin) "active" else "pending"))
                        .put("createdAt", nowVal())
                    withIdToken { token ->
                        fsPatch("users/$uid", fields, token) { _, _ ->
                            showLoading()
                            checkAccess()
                        }
                    }
                }.addOnFailureListener { showAuth(it.localizedMessage ?: "Registration failed") }
            }
        }
        c.addView(user, matchWrap())
        c.addView(email, matchWrap())
        c.addView(pass, matchWrap())
        c.addView(signIn, matchWrap())
        c.addView(register, matchWrap())
    }

    private fun checkAccess() {
        val u = auth.currentUser ?: return showAuth()
        val emailLower = (u.email ?: "").lowercase()
        val isHardcodedAdmin = adminEmails.contains(emailLower)

        withIdToken { token ->
            fsGet("users/${u.uid}", token) { profile, code, _ ->
                if (code == 404 || profile == null) {
                    val initFields = JSONObject()
                        .put("uid", strVal(u.uid))
                        .put("username", strVal(if (isHardcodedAdmin) "Tariq" else (u.email?.substringBefore("@") ?: "User")))
                        .put("email", strVal(u.email ?: ""))
                        .put("role", strVal(if (isHardcodedAdmin) "admin" else "customer"))
                        .put("accountStatus", strVal(if (isHardcodedAdmin) "active" else "pending"))
                        .put("createdAt", nowVal())
                    fsPatch("users/${u.uid}", initFields, token) { _, _ ->
                        if (isHardcodedAdmin) openCloudStream() else checkSubscription(u.uid, token)
                    }
                    return@fsGet
                }

                username = getStringField(profile, "username") ?: u.email.orEmpty()
                val status = getStringField(profile, "accountStatus") ?: "pending"
                val role = getStringField(profile, "role") ?: "customer"

                if (status == "blocked" || status == "suspended") {
                    auth.signOut()
                    showAuth("This account has been suspended. Please contact the StreamX administrator.")
                    return@fsGet
                }

                val currentDeviceId = try {
                android.provider.Settings.Secure.getString(contentResolver, android.provider.Settings.Secure.ANDROID_ID) ?: "unknown_dev"
            } catch (_: Throwable) { "unknown_dev" }
            val lockedDeviceId = getStringField(profile, "deviceId") ?: ""
            if (!isHardcodedAdmin && !role.equals("admin", ignoreCase = true) && !username.equals("TARIQ", ignoreCase = true)) {
                if (lockedDeviceId.isNotBlank() && lockedDeviceId != currentDeviceId) {
                    auth.signOut()
                    showAuth("⛔ یہ آئی ڈی پہلے سے کسی دوسرے موبائل پر رجسٹرڈ ہے۔ ایک آئی ڈی صرف ایک فون پر چل سکتی ہے۔")
                    return@fsGet
                }
            }
            val isTariqUser = username.equals("TARIQ", ignoreCase = true)
                if (role.equals("admin", ignoreCase = true) || isHardcodedAdmin || isTariqUser) {
                    getSharedPreferences("streamx_prefs", Context.MODE_PRIVATE).edit().putBoolean("is_admin", true).apply()
                    val adminBox = base("Super Admin Access ($username)", "Choose your destination:")
                    adminBox.addView(button("▶  Movies, Dramas & Home", accentPrimary) { openCloudStream() }, matchWrap())
                    adminBox.addView(button("📺  Live TV / IPTV (All Countries)", accentSecondary) {
                        startActivity(Intent(this, StreamXLiveTvActivity::class.java))
                    }, matchWrap())
                    adminBox.addView(button("👑  Super Admin Control Panel", Color.rgb(36, 36, 42)) {
                        startActivity(Intent(this, StreamXAdminActivity::class.java))
                    }, matchWrap())
                    adminBox.addView(button("👤  My Dashboard & Kids/18+ PIN", cardBg) {
                        startActivity(Intent(this, StreamXUserDashboardActivity::class.java))
                    }, matchWrap())
                    adminBox.addView(button("Sign Out", cardBg) {
                        getSharedPreferences("streamx_prefs", Context.MODE_PRIVATE).edit().putBoolean("is_admin", false).apply()
                        auth.signOut()
                        showAuth()
                    }, matchWrap())
                    return@fsGet
                }
                getSharedPreferences("streamx_prefs", Context.MODE_PRIVATE).edit().putBoolean("is_admin", false).apply()

                checkSubscription(u.uid, token)
            }
        }
    }

    private fun checkSubscription(uid: String, token: String?) {
        fsGet("subscriptions/$uid", token) { sub, _, _ ->
            val expiry = getTimestampField(sub, "expiresAt")
            if (getStringField(sub, "status") == "active" && expiry != null && expiry.after(Date())) {
                openCloudStream()
            } else {
                showPaymentRequired()
            }
        }
    }

    private fun showPaymentRequired(message: String = "Activate VIP membership to unlock StreamX.") {
        val u = auth.currentUser
        val uidStr = u?.uid ?: ""
        val emailStr = u?.email ?: ""
        val devId = try {
            android.provider.Settings.Secure.getString(contentResolver, android.provider.Settings.Secure.ANDROID_ID) ?: "unknown_dev"
        } catch (_: Throwable) { "unknown_dev" }

        val c = base("VIP Access & Activation", message)

        c.addView(label("🔑 Enter Activation Code (ایڈمن کا بھیجا ہوا کوڈ درج کریں):", 14.5f, Color.WHITE).apply {
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        })
        val codeBox = field("Enter Activation Code", false)
        c.addView(codeBox)
        c.addView(button("✅ Verify Code & Register This Phone", accentPrimary) {
            val entered = codeBox.text.toString().trim().uppercase()
            if (entered.isBlank()) {
                toast("پہلے ایڈمن کا بھیجا ہوا کوڈ درج کریں!")
                return@button
            }
            if (uidStr.isBlank()) return@button showAuth()
            withIdToken { tk ->
                fsGet("users/$uidStr", tk) { uDoc, _, _ ->
                    fsGet("subscriptions/$uidStr", tk) { sDoc, _, _ ->
                        val expectedUserCode = (if (uDoc != null) getStringField(uDoc, "activationCode") else null) ?: ""
                        val expectedSubCode = (if (sDoc != null) getStringField(sDoc, "activationCode") else null) ?: ""
                        val expectedCode = expectedUserCode.ifBlank { expectedSubCode }.trim().uppercase()
                        if (expectedCode.isBlank() || entered != expectedCode) {
                            toast("❌ غلط کوڈ! واٹس ایپ پر ایڈمن سے درست کوڈ حاصل کریں۔")
                            return@fsGet
                        }
                        val pkgDays = (if (uDoc != null) getLongField(uDoc, "pendingDays", 0L) else 0L).let {
                            if (it > 0L) it.toInt() else durationDays
                        }
                        val pkgPrice = (if (uDoc != null) getLongField(uDoc, "pendingPrice", 0L) else 0L).let {
                            if (it > 0L) it else monthlyPrice
                        }
                        val unameVal = if (uDoc != null) (getStringField(uDoc, "username") ?: "").ifBlank { emailStr } else emailStr

                        val uFields = JSONObject()
                            .put("accountStatus", strVal("active"))
                            .put("deviceId", strVal(devId))
                            .put("activationCode", strVal(""))
                        fsPatch("users/$uidStr?updateMask.fieldPaths=accountStatus&updateMask.fieldPaths=deviceId&updateMask.fieldPaths=activationCode", uFields, tk) { _, _ -> }

                        val sFields = JSONObject()
                            .put("status", strVal("active"))
                            .put("expiresAt", JSONObject().put("timestampValue", java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US).apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }.format(java.util.Date(System.currentTimeMillis() + pkgDays.toLong() * 86400_000L))))
                            .put("deviceId", strVal(devId))
                            .put("days", JSONObject().put("integerValue", pkgDays.toString()))
                            .put("amountPkr", JSONObject().put("integerValue", pkgPrice.toString()))
                            .put("activationCode", strVal(""))
                        fsPatch("subscriptions/$uidStr", sFields, tk) { okSub, _ ->
                            if (okSub) {
                                val payFields = JSONObject()
                                    .put("userId", strVal(uidStr))
                                    .put("username", strVal(unameVal))
                                    .put("email", strVal(emailStr))
                                    .put("amountPkr", JSONObject().put("integerValue", pkgPrice.toString()))
                                    .put("days", JSONObject().put("integerValue", pkgDays.toString()))
                                    .put("method", strVal("WhatsApp Code ($entered)"))
                                    .put("reference", strVal(entered))
                                    .put("deviceId", strVal(devId))
                                    .put("status", strVal("approved"))
                                    .put("createdAt", nowVal())
                                val autoPayId = "${uidStr}_${System.currentTimeMillis()}"
                                fsPatch("payments/$autoPayId", payFields, tk) { _, _ -> }
                                toast("✅ موبائل رجسٹر اور $pkgDays دن کا پلان ایکٹیویٹ ہو گیا!")
                                openCloudStream()
                            } else {
                                toast("نیٹ ورک مسئلہ، دوبارہ کوشش کریں۔")
                            }
                        }
                    }
                }
            }
        }, matchWrap())

        val planLabel = label("Plan: PKR $monthlyPrice / $durationDays Days", 17f, Color.WHITE)
        c.addView(planLabel)
        c.addView(label("Your User ID: $uidStr", 12.5f, Color.LTGRAY))
        val payNumView = label(paymentNumber.ifBlank { "Loading Admin Account..." }, 15f, Color.WHITE)
        c.addView(payNumView, matchWrap())
        val waNumView = label("Admin WhatsApp: ${whatsappNumber.ifBlank { "Loading..." }}", 14f, Color.LTGRAY)
        c.addView(waNumView, matchWrap())

        withIdToken { tk ->
            fsGet("app_settings/public", tk) { freshCfg, _, _ ->
                if (freshCfg != null) {
                    paymentNumber = getStringField(freshCfg, "paymentNumber") ?: paymentNumber
                    whatsappNumber = getStringField(freshCfg, "whatsappNumber") ?: whatsappNumber
                    monthlyPrice = getIntField(freshCfg, "monthlyPricePkr", monthlyPrice)
                    durationDays = getIntField(freshCfg, "subscriptionDays", durationDays)
                    planLabel.text = "Plan: PKR $monthlyPrice / $durationDays Days"
                    payNumView.text = paymentNumber
                    waNumView.text = "Admin WhatsApp: $whatsappNumber"
                }
            }
        }

        c.addView(button("📲 Send User ID & Payment on WhatsApp", accentPrimary) {
            if (whatsappNumber.isBlank()) {
                toast("Admin WhatsApp number is not configured yet.")
            } else {
                val digits = whatsappNumber.filter { it.isDigit() }
                val waIntl = if (digits.startsWith("0")) "92" + digits.substring(1) else digits
                val msg = "Assalam-o-Alaikum Admin! Mujhe StreamX VIP chahiye.\nUser ID: $uidStr\nEmail: $emailStr\nPlan: PKR $monthlyPrice ($durationDays Days)\nMain payment screenshot bhej raha hoon, mujhe Activation Code send kar dein."
                try {
                    val uri = android.net.Uri.parse("https://wa.me/$waIntl?text=" + android.net.Uri.encode(msg))
                    startActivity(Intent(Intent.ACTION_VIEW, uri))
                } catch (_: Throwable) {
                    toast("WhatsApp app not found.")
                }
            }
        }, matchWrap())

        c.addView(button("🔄 Refresh Status", accentSecondary) { checkAccess() }, matchWrap())
        c.addView(button("Sign Out", accentSecondary) { auth.signOut(); showAuth() }, matchWrap())
    }

    private fun downloadAndInstallApk(apkUrl: String) {
        toast("Downloading update in background...")
        thread {
            try {
                val outApk = java.io.File(cacheDir, "streamx_update.apk")
                java.net.URL(apkUrl).openStream().use { inp ->
                    outApk.outputStream().use { out -> inp.copyTo(out) }
                }
                runOnUiThread {
                    try {
                        val uri = androidx.core.content.FileProvider.getUriForFile(
                            this,
                            "${packageName}.provider",
                            outApk
                        )
                        val intent = android.content.Intent(android.content.Intent.ACTION_VIEW).apply {
                            setDataAndType(uri, "application/vnd.android.package-archive")
                            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        startActivity(intent)
                    } catch (_: Throwable) {
                        startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(apkUrl)))
                    }
                }
            } catch (_: Throwable) {
                runOnUiThread {
                    try {
                        startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(apkUrl)))
                    } catch (_: Throwable) {}
                }
            }
        }
    }

    private fun checkGithubAutoUpdate(currentCode: Int) {
        thread {
            try {
                val u = java.net.URL("https://api.github.com/repos/tariqjutt04412-cyber/StreamX-Movie-and-TV/releases/latest")
                val c = (u.openConnection() as java.net.HttpURLConnection).apply {
                    requestMethod = "GET"; connectTimeout = 7000; readTimeout = 7000
                    setRequestProperty("Accept", "application/vnd.github+json")
                }
                if (c.responseCode in 200..299) {
                    val obj = org.json.JSONObject(c.inputStream.bufferedReader().use { it.readText() })
                    val tag = obj.optString("tag_name").filter { it.isDigit() }.toIntOrNull() ?: 0
                    val assets = obj.optJSONArray("assets")
                    var apkLink = ""
                    if (assets != null) {
                        for (i in 0 until assets.length()) {
                            val a = assets.getJSONObject(i)
                            val dl = a.optString("browser_download_url")
                            if (dl.endsWith(".apk")) { apkLink = dl; break }
                        }
                    }
                    val releaseUpdatedAt = obj.optString("updated_at").ifEmpty { obj.optString("published_at") }
                    val installedIsoUtc = try {
                        val sdf = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US).apply {
                            timeZone = java.util.TimeZone.getTimeZone("UTC")
                        }
                        sdf.format(java.util.Date(packageManager.getPackageInfo(packageName, 0).lastUpdateTime + 120_000L))
                    } catch (_: Throwable) { "" }
                    val hasNewerRelease = false
                    if (hasNewerRelease && apkLink.startsWith("http")) {
                        runOnUiThread {
                            val updateDialog = android.app.AlertDialog.Builder(this)
                                .setTitle("⚠️ ضروری اپڈیٹ (Mandatory Update)")
                                .setMessage("یہ اپڈیٹ آپ کے لیے انتہائی ضروری ہے۔\n\nایپ چلانے کے لیے اسے لازمی اپڈیٹ کریں، اس کے بغیر ایپ آگے نہیں چلے گی۔")
                                .setCancelable(false)
                                .setPositiveButton("Update Now") { _, _ -> downloadAndInstallApk(apkLink) }
                                .create()
                        updateDialog.setCanceledOnTouchOutside(false)
                        updateDialog.setOnDismissListener {
                            if (!isFinishing && !isDestroyed) {
                                window?.decorView?.postDelayed({
                                    try { if (!isFinishing && !isDestroyed) updateDialog.show() } catch (_: Throwable) {}
                                }, 800L)
                            }
                        }
                        updateDialog.show()
                        }
                    }
                }
            } catch (_: Throwable) {}
        }
    }

    private fun syncAdminRepositories(token: String?) {
        thread {
            try {
                val isAdmin = getSharedPreferences("streamx_prefs", Context.MODE_PRIVATE).getBoolean("is_admin", false)
                val docUrl = "https://firestore.googleapis.com/v1/projects/cloud-movie-and-tv/databases/(default)/documents/app_settings/public"

                val conn = (java.net.URL(docUrl).openConnection() as java.net.HttpURLConnection).apply {
                    requestMethod = "GET"; connectTimeout = 10000; readTimeout = 10000
                    if (!token.isNullOrBlank()) setRequestProperty("Authorization", "Bearer $token")
                }

                var remoteRepos = ""
                if (conn.responseCode in 200..299) {
                    val fieldsObj = org.json.JSONObject(conn.inputStream.bufferedReader().use { it.readText() }).optJSONObject("fields")
                    remoteRepos = fieldsObj?.optJSONObject("repoUrls")?.optString("stringValue") ?: ""
                }

                val rm = com.lagradost.cloudstream3.plugins.RepositoryManager
                val pm = com.lagradost.cloudstream3.plugins.PluginManager

                // Agar Admin hai to Firestore aur local repositories ko merge karke permanent Firestore mein save karein
                val localUrls = rm.getRepositories().map { it.url.trim() }.filter { it.isNotBlank() }
                val remoteList = remoteRepos.lines().map { it.trim() }.filter { it.isNotBlank() }
                val mergedUrls = (remoteList + localUrls)
                    .map { if (it.startsWith("http")) it else "https://raw.githubusercontent.com/LikDev-256/cs3-megarepo/main/repo.json" }
                    .distinct()

                if (isAdmin && !token.isNullOrBlank() && mergedUrls.isNotEmpty()) {
                    try {
                        val fields = org.json.JSONObject()
                            .put("repoUrls", org.json.JSONObject().put("stringValue", mergedUrls.joinToString("\n")))
                        val pConn = (java.net.URL("$docUrl?updateMask.fieldPaths=repoUrls").openConnection() as java.net.HttpURLConnection).apply {
                            requestMethod = "PATCH"
                            setRequestProperty("Authorization", "Bearer $token")
                            setRequestProperty("Content-Type", "application/json")
                            doOutput = true
                        }
                        pConn.outputStream.use { it.write(org.json.JSONObject().put("fields", fields).toString().toByteArray()) }
                        pConn.responseCode
                    } catch (_: Throwable) {}
                }

                if (mergedUrls.isEmpty()) return@thread

                kotlinx.coroutines.runBlocking {
                    val currentRepos = rm.getRepositories()
                    val currentUrls = currentRepos.map { it.url.trim() }.toSet()

                    // Non-admin users ke liye jo repo Admin ne Firebase se delete kar di hai usay remove karein
                    if (!isAdmin) {
                        for (repo in currentRepos) {
                            if (!mergedUrls.contains(repo.url.trim())) {
                                try {
                                    rm.removeRepository(applicationContext, repo)
                                } catch (_: Throwable) {}
                            }
                        }
                    }

                    // Nayi active repositories ko RepositoryManager mein register karein (bina duplicate ke)
                    val addM = rm.javaClass.methods.firstOrNull { it.name == "addRepository" }
                    val repoCls = addM?.parameterTypes?.firstOrNull()
                    val ctor = repoCls?.constructors?.firstOrNull { it.parameterTypes.size >= 2 }

                    var repoAdded = false
                    for (rUrl in mergedUrls) {
                        if (currentUrls.contains(rUrl)) continue
                        try {
                            val parsed = rm.parseRepository(rUrl) ?: continue
                            if (addM != null && ctor != null) {
                                val pTypes = ctor.parameterTypes
                                val args = arrayOfNulls<Any>(pTypes.size)
                                for (idx in pTypes.indices) {
                                    args[idx] = when (idx) {
                                        0 -> parsed.name
                                        1 -> rUrl
                                        else -> if (pTypes[idx] == Boolean::class.javaPrimitiveType) false else null
                                    }
                                }
                                val repoObj = ctor.newInstance(*args)
                                if (addM.parameterTypes.size == 2) {
                                    kotlin.coroutines.intrinsics.suspendCoroutineUninterceptedOrReturn<Any?> { cont ->
                                        addM.invoke(rm, repoObj, cont)
                                    }
                                } else {
                                    addM.invoke(rm, repoObj)
                                }
                                repoAdded = true
                            }
                        } catch (_: Throwable) {}
                    }

                    // CloudStream ka apna native batch downloader call karein jo tamam repositories ke sare plugins install & load karta hai
                    val beforeCount = synchronized(com.lagradost.cloudstream3.APIHolder.apis) { com.lagradost.cloudstream3.APIHolder.apis.size }
                    try {
                        val mBatch = pm.javaClass.declaredMethods.firstOrNull {
                            it.name.contains("downloadNotExistingPluginsAndLoad")
                        }?.apply { isAccessible = true }
                        if (mBatch != null) {
                            val pTypes = mBatch.parameterTypes
                            if (pTypes.lastOrNull()?.name?.contains("Continuation") == true) {
                                kotlin.coroutines.intrinsics.suspendCoroutineUninterceptedOrReturn<Any?> { cont ->
                                    mBatch.invoke(pm, applicationContext, cont)
                                }
                            } else {
                                mBatch.invoke(pm, applicationContext)
                            }
                        }
                    } catch (_: Throwable) {}
                    val afterCount = synchronized(com.lagradost.cloudstream3.APIHolder.apis) { com.lagradost.cloudstream3.APIHolder.apis.size }

                    if (repoAdded || afterCount > beforeCount) {
                        runOnUiThread {
                            toast("StreamX Synced: $afterCount plugins ready!")
                            com.lagradost.cloudstream3.MainActivity.reloadHomeEvent.invoke(true)
                        }
                    }
                }
            } catch (_: Throwable) {}
        }
    }

    private fun openCloudStream() {
        // Handled in MainActivity.startStreamXVerifiedRepoSync()
        installCrashGuard()
        try {
            startActivity(Intent(this, AccountSelectActivity2::class.java))
            finish()
        } catch (t: Throwable) {
            showCrashScreen(Log.getStackTraceString(t))
        }
    }

    private fun field(hintText: String, secret: Boolean): EditText = EditText(this).apply {
        hint = hintText
        setHintTextColor(Color.rgb(130, 145, 170))
        setTextColor(Color.WHITE)
        textSize = 14f
        setSingleLine(true)
        setPadding(dp(14), dp(12), dp(14), dp(12))
        background = roundBox(inputBg, borderCol, 14)
        if (secret) inputType = 129
        else if (hintText.contains("Email")) inputType = 33
    }

    private fun button(textValue: String, btnColor: Int, action: () -> Unit): Button = Button(this).apply {
        text = textValue
        textSize = 14f
        typeface = Typeface.DEFAULT_BOLD
        isAllCaps = false
        setTextColor(Color.WHITE)
        background = roundBox(btnColor, if (btnColor == cardBg) borderCol else btnColor, 14)
        setPadding(dp(14), dp(12), dp(14), dp(12))
        setOnClickListener { action() }
    }

    private fun label(value: String, size: Float, color: Int): TextView = TextView(this).apply {
        text = value
        textSize = size
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(color)
        gravity = Gravity.CENTER
        setPadding(dp(4), dp(8), dp(4), dp(8))
    }

    private fun matchWrap() = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
    ).apply { bottomMargin = dp(10) }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
}

private fun android.app.Activity.streamxShowUpdateIfNewer(dlg: android.app.AlertDialog) {
    Thread {
        try {
            val pi = packageManager.getPackageInfo(packageName, 0)
            val curV = if (android.os.Build.VERSION.SDK_INT >= 28) pi.longVersionCode else @Suppress("DEPRECATION") pi.versionCode.toLong()
            val js = java.net.URL("https://streamx-prime-default-rtdb.firebaseio.com/app_settings/public/latest_update.json?t=" + System.currentTimeMillis()).readText()
            val remV = Regex("""\x22versionCode\x22\s*:\s*(\d+)""").find(js)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
            if (remV > curV) {
                runOnUiThread { if (!isFinishing) dlg.show() }
            }
        } catch (_: Throwable) {}
    }.start()
}
