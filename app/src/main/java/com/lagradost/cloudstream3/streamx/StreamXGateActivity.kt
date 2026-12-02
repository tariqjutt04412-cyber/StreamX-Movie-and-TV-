package com.lagradost.cloudstream3.streamx

import android.app.Activity
import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.Typeface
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
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.lagradost.cloudstream3.ui.account.AccountSelectActivity2
import java.util.Date

class StreamXGateActivity : Activity() {
    private val auth by lazy { FirebaseAuth.getInstance() }
    private val bg = Color.rgb(10, 15, 28)
    private val panel = Color.rgb(22, 31, 49)
    private val accent = Color.rgb(86, 145, 255)
    private lateinit var body: LinearLayout
    private var username = ""
    private var paymentNumber = "Admin payment details are not configured yet"
    private var whatsappNumber = ""
    private var monthlyPrice = 100
    private var durationDays = 30
    private var updateReceiver: BroadcastReceiver? = null

    private val adminEmails = setOf("tariq1@streamx.com", "tariq@streamx.com")

    private fun installCrashGuard() {
        val prevHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                val trace = Log.getStackTraceString(throwable)
                getSharedPreferences("streamx_crash_guard", Context.MODE_PRIVATE)
                    .edit()
                    .putString("last_crash", trace)
                    .commit()
            } catch (_: Throwable) {
            }
            prevHandler?.uncaughtException(thread, throwable)
        }
    }

    private fun getDb(): FirebaseFirestore? {
        return try {
            FirebaseFirestore.getInstance()
        } catch (e: Throwable) {
            showAuth("Database init error: ${e.localizedMessage ?: "Unknown"}")
            null
        }
    }

    private fun getCurrentVersionCode(): Long {
        return try {
            val pInfo = packageManager.getPackageInfo(packageName, 0)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) pInfo.longVersionCode
            else @Suppress("DEPRECATION") pInfo.versionCode.toLong()
        } catch (_: Exception) {
            1L
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = bg
        window.navigationBarColor = bg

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
        updateReceiver?.let {
            try { unregisterReceiver(it) } catch (_: Exception) {}
        }
    }

    private fun showCrashScreen(trace: String) {
        val c = base("Next Screen Error", "Main screen crashed after login. Loop stopped safely:")
        val shortTrace = if (trace.length > 1400) trace.substring(0, 1400) else trace
        val errView = TextView(this).apply {
            text = shortTrace
            textSize = 12f
            setTextColor(Color.rgb(255, 160, 160))
            setBackgroundColor(panel)
            setPadding(dp(12), dp(12), dp(12), dp(12))
            setTextIsSelectable(true)
        }
        c.addView(errView, matchWrap())
        c.addView(button("Copy Error Details") {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("StreamX Error", trace))
            toast("Error copied! Paste it in chat.")
        }, matchWrap())
        c.addView(button("Retry") {
            installCrashGuard()
            showLoading()
            checkRemoteConfigAndProceed()
        }, matchWrap())
        c.addView(button("Sign Out") {
            auth.signOut()
            showAuth()
        }, matchWrap())
    }

    private fun checkRemoteConfigAndProceed() {
        val db = getDb() ?: return
        db.collection("app_settings").document("public").get().addOnSuccessListener { cfg ->
            if (!cfg.exists()) {
                val defaults = hashMapOf(
                    "latestVersionCode" to getCurrentVersionCode(),
                    "latestVersionName" to "1.0.0",
                    "apkUrl" to "",
                    "updateNotes" to "Bug fixes and performance improvements",
                    "forceUpdate" to false,
                    "maintenanceMode" to false,
                    "maintenanceMessage" to "StreamX is under maintenance. Please check back shortly.",
                    "paymentNumber" to "0300-0000000",
                    "whatsappNumber" to "03000000000",
                    "monthlyPricePkr" to 100L,
                    "subscriptionDays" to 30L
                )
                db.collection("app_settings").document("public").set(defaults)
                continueAuthFlow()
                return@addOnSuccessListener
            }

            paymentNumber = cfg.getString("paymentNumber") ?: paymentNumber
            whatsappNumber = cfg.getString("whatsappNumber") ?: ""
            monthlyPrice = (cfg.getLong("monthlyPricePkr") ?: 100L).toInt()
            durationDays = (cfg.getLong("subscriptionDays") ?: 30L).toInt()

            val maintenance = cfg.getBoolean("maintenanceMode") ?: false
            val maintenanceMsg = cfg.getString("maintenanceMessage") ?: "StreamX is under maintenance."
            val latestCode = cfg.getLong("latestVersionCode") ?: getCurrentVersionCode()
            val latestName = cfg.getString("latestVersionName") ?: "New Version"
            val apkUrl = cfg.getString("apkUrl") ?: ""
            val notes = cfg.getString("updateNotes") ?: ""
            val forceUpdate = cfg.getBoolean("forceUpdate") ?: false

            val emailLower = (auth.currentUser?.email ?: "").lowercase()
            val isAdminUser = adminEmails.contains(emailLower)

            if (maintenance && !isAdminUser) {
                showMaintenance(maintenanceMsg)
                return@addOnSuccessListener
            }

            if (latestCode > getCurrentVersionCode() && apkUrl.isNotBlank()) {
                showUpdateAvailable(latestName, notes, apkUrl, forceUpdate)
                return@addOnSuccessListener
            }

            continueAuthFlow()
        }.addOnFailureListener {
            continueAuthFlow()
        }
    }

    private fun continueAuthFlow() {
        if (auth.currentUser != null) checkAccess() else showAuth()
    }

    private fun showMaintenance(msg: String) {
        val c = base("Maintenance", msg)
        c.addView(button("Retry") { showLoading(); checkRemoteConfigAndProceed() }, matchWrap())
    }

    private fun showUpdateAvailable(versionName: String, notes: String, apkUrl: String, forceUpdate: Boolean) {
        val c = base("Update Available ($versionName)", "A new version of StreamX is ready to install.")
        if (notes.isNotBlank()) {
            c.addView(label(notes, 14f, Color.WHITE), matchWrap())
        }
        c.addView(button("Update Now (In-App Download)") {
            startInAppUpdate(apkUrl)
        }, matchWrap())
        c.addView(button("Download via Browser") {
            try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(apkUrl))) }
            catch (_: Exception) { toast("Cannot open link") }
        }, matchWrap())
        if (!forceUpdate) {
            c.addView(button("Later") { continueAuthFlow() }, matchWrap())
        }
    }

    private fun startInAppUpdate(apkUrl: String) {
        try {
            toast("Downloading update in background... Please wait")
            val dm = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val request = DownloadManager.Request(Uri.parse(apkUrl))
                .setTitle("StreamX Update")
                .setDescription("Downloading latest StreamX APK...")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalFilesDir(this, Environment.DIRECTORY_DOWNLOADS, "StreamX-Update.apk")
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
                            catch (_: Exception) { toast("Tap the completed download notification to install") }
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
        } catch (e: Exception) {
            toast("Opening browser download...")
            try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(apkUrl))) } catch (_: Exception) {}
        }
    }

    private fun base(title: String, subtitle: String): LinearLayout {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(24), dp(22), dp(24))
            setBackgroundColor(bg)
        }
        val scroll = ScrollView(this).apply { isFillViewport = true }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        val brand = TextView(this).apply {
            text = "STREAMX"
            textSize = 30f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        }
        val name = TextView(this).apply {
            text = title
            textSize = 22f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(0, dp(22), 0, dp(6))
        }
        val desc = TextView(this).apply {
            text = subtitle
            textSize = 14f
            setTextColor(Color.LTGRAY)
            gravity = Gravity.CENTER
        }
        content.addView(brand, matchWrap())
        content.addView(name, matchWrap())
        content.addView(desc, matchWrap())
        body = content
        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        return content
    }

    private fun showLoading() {
        val c = base("Movie and TV", "Checking your StreamX account...")
        c.addView(label("Please wait", 15f, Color.LTGRAY))
        c.addView(button("Sign Out / Reset") {
            auth.signOut()
            showAuth()
        }, matchWrap())
    }

    private fun showAuth(message: String = "Sign in or create your StreamX account") {
        val c = base("Welcome", message)
        val user = field("Username (for new account)", false)
        val email = field("Email address", false)
        val pass = field("Password", true)

        val signIn = button("Sign in") {
            val e = email.text.toString().trim()
            val p = pass.text.toString()
            if (e.isBlank() || p.length < 6) toast("Enter a valid email and password (minimum 6 characters)")
            else auth.signInWithEmailAndPassword(e, p)
                .addOnSuccessListener { showLoading(); checkAccess() }
                .addOnFailureListener { showAuth(it.localizedMessage ?: "Sign-in failed") }
        }

        val register = button("Create account") {
            val u = user.text.toString().trim()
            val e = email.text.toString().trim()
            val p = pass.text.toString()
            if (u.length < 3 || e.isBlank() || p.length < 6) {
                toast("Enter username, email and password (minimum 6 characters)")
            } else {
                auth.createUserWithEmailAndPassword(e, p).addOnSuccessListener { result ->
                    val uid = result.user?.uid ?: return@addOnSuccessListener
                    val db = getDb() ?: return@addOnSuccessListener
                    val isAdmin = adminEmails.contains(e.lowercase())
                    val data = hashMapOf(
                        "uid" to uid,
                        "username" to u,
                        "email" to e,
                        "role" to if (isAdmin) "admin" else "customer",
                        "accountStatus" to if (isAdmin) "active" else "pending",
                        "createdAt" to Timestamp.now()
                    )
                    db.collection("users").document(uid).set(data)
                        .addOnSuccessListener { showLoading(); checkAccess() }
                        .addOnFailureListener { err -> showAuth("Save failed: ${err.localizedMessage}") }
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
        val db = getDb() ?: return
        val emailLower = (u.email ?: "").lowercase()
        val isHardcodedAdmin = adminEmails.contains(emailLower)

        db.collection("users").document(u.uid).get().addOnSuccessListener { profile ->
            if (!profile.exists()) {
                val initData = hashMapOf(
                    "uid" to u.uid,
                    "username" to if (isHardcodedAdmin) "Tariq" else (u.email?.substringBefore("@") ?: "User"),
                    "email" to (u.email ?: ""),
                    "role" to if (isHardcodedAdmin) "admin" else "customer",
                    "accountStatus" to if (isHardcodedAdmin) "active" else "pending",
                    "createdAt" to Timestamp.now()
                )
                db.collection("users").document(u.uid).set(initData).addOnSuccessListener {
                    if (isHardcodedAdmin) openCloudStream() else checkSubscription(db, u.uid)
                }.addOnFailureListener {
                    if (isHardcodedAdmin) openCloudStream() else showPaymentRequired()
                }
                return@addOnSuccessListener
            }

            username = profile.getString("username") ?: u.email.orEmpty()
            val status = profile.getString("accountStatus") ?: "pending"
            val role = profile.getString("role") ?: "customer"

            if (status == "blocked" || status == "suspended") {
                auth.signOut()
                showAuth("This account has been suspended. Please contact the StreamX administrator.")
                return@addOnSuccessListener
            }

            if (role == "admin" || isHardcodedAdmin) {
                openCloudStream()
                return@addOnSuccessListener
            }

            checkSubscription(db, u.uid)
        }.addOnFailureListener {
            if (isHardcodedAdmin) openCloudStream()
            else showAuth("Could not load profile: ${it.localizedMessage}")
        }
    }

    private fun checkSubscription(db: FirebaseFirestore, uid: String) {
        db.collection("subscriptions").document(uid).get().addOnSuccessListener { sub ->
            val expiry = sub.getTimestamp("expiresAt")?.toDate()
            if (sub.getString("status") == "active" && expiry != null && expiry.after(Date())) {
                openCloudStream()
            } else {
                showPaymentRequired()
            }
        }.addOnFailureListener {
            showPaymentRequired("Could not verify subscription. Check your connection and try again.")
        }
    }

    private fun showPaymentRequired(message: String = "Your account needs admin payment approval before premium access.") {
        val c = base("Subscription required", message)
        c.addView(label("PKR $monthlyPrice / $durationDays days", 21f, Color.WHITE), matchWrap())
        c.addView(label("Send payment to the Admin account:", 15f, Color.LTGRAY), matchWrap())
        c.addView(label(paymentNumber, 18f, Color.WHITE), matchWrap())
        val method = field("Payment method (Easypaisa / JazzCash)", false)
        val reference = field("Payment reference / transaction ID", false)
        c.addView(method, matchWrap())
        c.addView(reference, matchWrap())
        c.addView(button("Submit payment reference for review") {
            val r = reference.text.toString().trim()
            val m = method.text.toString().trim()
            val uid = auth.currentUser?.uid ?: return@button showAuth()
            val db = getDb() ?: return@button
            if (r.isBlank() || m.isBlank()) toast("Enter payment method and transaction reference")
            else {
                val data = hashMapOf(
                    "userId" to uid,
                    "username" to username,
                    "amountPkr" to monthlyPrice,
                    "method" to m,
                    "reference" to r,
                    "status" to "pending",
                    "createdAt" to Timestamp.now()
                )
                db.collection("payments").add(data)
                    .addOnSuccessListener { toast("Request sent. Wait for admin approval.") }
                    .addOnFailureListener { toast("Could not submit request: ${it.localizedMessage}") }
            }
        }, matchWrap())
        c.addView(button("Open WhatsApp to send payment screenshot") {
            if (whatsappNumber.isBlank()) toast("Admin WhatsApp number is not configured yet")
            else {
                val digits = whatsappNumber.filter { it.isDigit() }
                val text = Uri.encode("StreamX payment proof\nUsername: $username\nEmail: ${auth.currentUser?.email ?: ""}\nAmount: PKR $monthlyPrice\nPlease verify my subscription.")
                try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$digits?text=$text"))) }
                catch (_: Exception) { toast("WhatsApp could not be opened") }
            }
        }, matchWrap())
        c.addView(button("Refresh subscription status") { checkAccess() }, matchWrap())
        c.addView(button("Sign out") { auth.signOut(); showAuth() }, matchWrap())
    }

    private fun openCloudStream() {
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
        setHintTextColor(Color.GRAY)
        setTextColor(Color.WHITE)
        textSize = 15f
        setSingleLine(true)
        setPadding(dp(14), dp(10), dp(14), dp(10))
        setBackgroundColor(panel)
        if (secret) inputType = 129
        else if (hintText.contains("Email")) inputType = 33
    }

    private fun button(textValue: String, action: () -> Unit): Button = Button(this).apply {
        text = textValue
        isAllCaps = false
        setTextColor(Color.WHITE)
        setBackgroundTintList(android.content.res.ColorStateList.valueOf(accent))
        setOnClickListener { action() }
    }

    private fun label(value: String, size: Float, color: Int): TextView = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
        gravity = Gravity.CENTER
        setPadding(dp(4), dp(10), dp(4), dp(10))
    }

    private fun matchWrap() = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
    ).apply { bottomMargin = dp(10) }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
}
