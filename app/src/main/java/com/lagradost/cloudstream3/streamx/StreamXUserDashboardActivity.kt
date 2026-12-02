package com.lagradost.cloudstream3.streamx

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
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
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

class StreamXUserDashboardActivity : Activity() {
    private val auth by lazy { FirebaseAuth.getInstance() }
    private val bg = Color.rgb(7, 11, 20)
    private val cardBg = Color.rgb(17, 25, 42)
    private val inputBg = Color.rgb(13, 19, 34)
    private val borderCol = Color.rgb(44, 62, 95)
    private val redBtn = Color.rgb(229, 9, 20)
    private val blueBtn = Color.rgb(37, 99, 235)
    private val greenBtn = Color.rgb(22, 163, 74)
    private val goldCol = Color.rgb(250, 204, 21)

    private lateinit var body: LinearLayout

    private fun getProjectId(): String {
        return try {
            FirebaseApp.getInstance().options.projectId ?: "cloud-movie-and-tv"
        } catch (_: Throwable) { "cloud-movie-and-tv" }
    }

    private fun fsUrl(path: String) =
        "https://firestore.googleapis.com/v1/projects/${getProjectId()}/databases/(default)/documents/$path"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = bg
        window.navigationBarColor = bg
        buildUi()
        loadUserStatus()
    }

    private fun roundBox(fill: Int, stroke: Int, rad: Int) = GradientDrawable().apply {
        setColor(fill); setStroke(dp(1), stroke); cornerRadius = dp(rad).toFloat()
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg)
            setPadding(dp(16), dp(18), dp(16), dp(16))
        }
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val title = TextView(this).apply {
            text = "👤 STREAMX MY DASHBOARD"
            textSize = 18f
            setTextColor(goldCol)
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        val closeBtn = btn("✕ Back", cardBg) { finish() }
        closeBtn.layoutParams = LinearLayout.LayoutParams(-2, -2)
        top.addView(title)
        top.addView(closeBtn)
        root.addView(top, matchWrap())

        val scroll = ScrollView(this).apply { isFillViewport = true }
        body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(body)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
    }

    private fun loadUserStatus() {
        body.removeAllViews()
        val u = auth.currentUser
        if (u == null) {
            startActivity(Intent(this, StreamXGateActivity::class.java))
            finish()
            return
        }
        body.addView(text("Loading account & subscription details...", Color.LTGRAY, 14f, false))

        u.getIdToken(false).addOnSuccessListener { tok ->
            thread {
                val userDoc = httpGet(fsUrl("users/${u.uid}"), tok.token)
                val subDoc = httpGet(fsUrl("subscriptions/${u.uid}"), tok.token)
                val cfgDoc = httpGet(fsUrl("app_settings/public"), tok.token)

                runOnUiThread {
                    body.removeAllViews()
                    val uname = strField(userDoc, "username").ifBlank { u.email?.substringBefore("@") ?: "User" }
                    val role = strField(userDoc, "role").ifBlank { "customer" }
                    val accStatus = strField(userDoc, "accountStatus").ifBlank { "pending" }
                    val subStatus = strField(subDoc, "status").ifBlank { if (role == "admin") "active (Admin)" else "inactive" }
                    val expiresAt = tsField(subDoc, "expiresAt").ifBlank { if (role == "admin") "Unlimited" else "Not Active" }
                    val payNum = strField(cfgDoc, "paymentNumber").ifBlank { "Contact Admin" }
                    val price = intField(cfgDoc, "monthlyPricePkr", 100)

                    // Profile & Subscription Card
                    val pCard = card()
                    pCard.addView(text("Account Profile & VIP Status", goldCol, 15f, true))
                    pCard.addView(text("Username: $uname", Color.WHITE, 14f, false))
                    pCard.addView(text("Email: ${u.email ?: ""}", Color.LTGRAY, 13f, false))
                    pCard.addView(text("Account Status: ${accStatus.uppercase()}", Color.rgb(74, 222, 128), 13f, true))
                    pCard.addView(text("Subscription: ${subStatus.uppercase()}", goldCol, 13f, true))
                    pCard.addView(text("Expiry Date: $expiresAt", Color.LTGRAY, 13f, false))
                    pCard.addView(text("Easypaisa Payment Info: $payNum (PKR $price/month)", Color.WHITE, 13f, false))
                    body.addView(pCard, matchWrap())

                    // Kids Mode & Parental Controls Card
                    val kCard = card()
                    kCard.addView(text("👨‍👩‍👧 Kids Mode & Parental Controls", goldCol, 15f, true))
                    val prefs = getSharedPreferences("streamx_prefs", Context.MODE_PRIVATE)
                    var kidsOn = prefs.getBoolean("kids_mode", false)
                    var adultOn = prefs.getBoolean("adult_mode", false)
                    val savedPin = prefs.getString("parental_pin", "") ?: ""

                    val kidsBtn = btn("Kids Mode: ${if (kidsOn) "ON (Family Safe Active)" else "OFF"}", if (kidsOn) greenBtn else cardBg) {}
                    val adultBtn = btn("18+ Optional Mode: ${if (adultOn && !kidsOn) "UNLOCKED" else "LOCKED (Default OFF)"}", if (adultOn && !kidsOn) redBtn else cardBg) {}
                    val pinInput = EditText(this).apply {
                        hint = if (savedPin.isBlank()) "Set 4-digit PIN (e.g. 1234)" else "Enter your 4-digit PIN to toggle 18+"
                        inputType = 18
                        setHintTextColor(Color.GRAY)
                        setTextColor(Color.WHITE)
                        textSize = 13f
                        setPadding(dp(12), dp(10), dp(12), dp(10))
                        background = roundBox(inputBg, borderCol, 10)
                    }

                    kidsBtn.setOnClickListener {
                        kidsOn = !kidsOn
                        if (kidsOn) {
                            adultOn = false
                            prefs.edit().putBoolean("kids_mode", true).putBoolean("adult_mode", false).apply()
                            PreferenceManager.getDefaultSharedPreferences(this).edit()
                                .putBoolean(getString(R.string.enable_nsfw_on_providers_key), false).apply()
                            toast("Kids Mode ON: 18+ hidden & Live TV restricted to Kids/Religious")
                        } else {
                            prefs.edit().putBoolean("kids_mode", false).apply()
                            toast("Kids Mode OFF")
                        }
                        kidsBtn.text = "Kids Mode: ${if (kidsOn) "ON (Family Safe Active)" else "OFF"}"
                        kidsBtn.background = roundBox(if (kidsOn) greenBtn else cardBg, borderCol, 12)
                        adultBtn.text = "18+ Optional Mode: ${if (adultOn && !kidsOn) "UNLOCKED" else "LOCKED (Default OFF)"}"
                        adultBtn.background = roundBox(if (adultOn && !kidsOn) redBtn else cardBg, borderCol, 12)
                    }

                    adultBtn.setOnClickListener {
                        if (kidsOn) {
                            toast("Turn OFF Kids Mode first! 18+ is blocked in Kids Mode.")
                            return@setOnClickListener
                        }
                        val entered = pinInput.text.toString().trim()
                        val currentPin = prefs.getString("parental_pin", "") ?: ""
                        if (currentPin.isBlank()) {
                            if (entered.length < 4) {
                                toast("Enter a 4-digit PIN in the box below first")
                                return@setOnClickListener
                            }
                            prefs.edit().putString("parental_pin", entered).apply()
                            toast("Parental PIN saved! Tap again with PIN to unlock 18+.")
                            pinInput.setText("")
                            return@setOnClickListener
                        }
                        if (entered != currentPin) {
                            toast("Incorrect PIN!")
                            return@setOnClickListener
                        }
                        adultOn = !adultOn
                        prefs.edit().putBoolean("adult_mode", adultOn).apply()
                        PreferenceManager.getDefaultSharedPreferences(this).edit()
                            .putBoolean(getString(R.string.enable_nsfw_on_providers_key), adultOn).apply()
                        pinInput.setText("")
                        adultBtn.text = "18+ Optional Mode: ${if (adultOn) "UNLOCKED" else "LOCKED (Default OFF)"}"
                        adultBtn.background = roundBox(if (adultOn) redBtn else cardBg, borderCol, 12)
                        toast(if (adultOn) "18+ Mode Unlocked" else "18+ Mode Locked")
                    }

                    kCard.addView(kidsBtn, matchWrap())
                    kCard.addView(pinInput, matchWrap())
                    kCard.addView(adultBtn, matchWrap())
                    body.addView(kCard, matchWrap())

                    // Security & Session Card
                    val sCard = card()
                    sCard.addView(btn("🔑 Send Password Reset Email", blueBtn) {
                        val em = u.email
                        if (!em.isNullOrBlank()) {
                            auth.sendPasswordResetEmail(em)
                                .addOnSuccessListener { toast("Password reset link sent to $em") }
                                .addOnFailureListener { toast("Error: ${it.localizedMessage}") }
                        }
                    }, matchWrap())
                    sCard.addView(btn("🚪 Sign Out", redBtn) {
                        prefs.edit().putBoolean("is_admin", false).apply()
                        auth.signOut()
                        startActivity(Intent(this, StreamXGateActivity::class.java))
                        finish()
                    }, matchWrap())
                    body.addView(sCard, matchWrap())
                }
            }
        }
    }

    private fun httpGet(urlStr: String, token: String?): JSONObject? {
        return try {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"; connectTimeout = 10000; readTimeout = 10000
                if (!token.isNullOrBlank()) setRequestProperty("Authorization", "Bearer $token")
            }
            if (conn.responseCode in 200..299) JSONObject(conn.inputStream.bufferedReader().use { it.readText() }) else null
        } catch (_: Throwable) { null }
    }

    private fun strField(doc: JSONObject?, k: String) =
        doc?.optJSONObject("fields")?.optJSONObject(k)?.optString("stringValue") ?: ""
    private fun intField(doc: JSONObject?, k: String, def: Long) =
        doc?.optJSONObject("fields")?.optJSONObject(k)?.optString("integerValue")?.toLongOrNull() ?: def
    private fun tsField(doc: JSONObject?, k: String) =
        doc?.optJSONObject("fields")?.optJSONObject(k)?.optString("timestampValue")?.substringBefore("T") ?: ""

    private fun card() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; background = roundBox(cardBg, borderCol, 14); setPadding(dp(14), dp(14), dp(14), dp(14))
    }
    private fun text(t: String, col: Int, sz: Float, bold: Boolean) = TextView(this).apply {
        text = t; setTextColor(col); textSize = sz; if (bold) typeface = Typeface.DEFAULT_BOLD; setPadding(0, dp(3), 0, dp(3))
    }
    private fun btn(t: String, col: Int, onClick: () -> Unit) = Button(this).apply {
        text = t; textSize = 13f; isAllCaps = false; typeface = Typeface.DEFAULT_BOLD; setTextColor(Color.WHITE)
        background = roundBox(col, borderCol, 12); setPadding(dp(12), dp(10), dp(12), dp(10)); setOnClickListener { onClick() }
    }
    private fun matchWrap() = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) }
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
}
