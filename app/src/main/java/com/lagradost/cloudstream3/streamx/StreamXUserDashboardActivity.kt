package com.lagradost.cloudstream3.streamx

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

class StreamXUserDashboardActivity : Activity() {
    private val auth by lazy { FirebaseAuth.getInstance() }
    private val bg = Color.rgb(11, 17, 32)
    private val cardBg = Color.rgb(22, 33, 58)
    private val borderCol = Color.rgb(59, 82, 128)
    private val redBtn = Color.rgb(225, 29, 72)
    private val blueBtn = Color.rgb(34, 34, 40)
    private val goldCol = Color.WHITE

    private lateinit var body: LinearLayout

    private fun getProjectId(): String = try {
        FirebaseApp.getInstance().options.projectId ?: "cloud-movie-and-tv"
    } catch (_: Throwable) { "cloud-movie-and-tv" }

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
            orientation = LinearLayout.VERTICAL; setBackgroundColor(bg); setPadding(dp(16), dp(18), dp(16), dp(16))
        }
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val title = TextView(this).apply {
            text = "👤 MY STREAMX ACCOUNT"
            textSize = 18f; setTextColor(goldCol); typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        val closeBtn = btn("✕ Back", cardBg) { finish() }
        closeBtn.layoutParams = LinearLayout.LayoutParams(-2, -2)
        top.addView(title); top.addView(closeBtn)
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
            startActivity(Intent(this, StreamXGateActivity::class.java)); finish(); return
        }
        body.addView(text("Loading account & VIP status...", Color.LTGRAY, 14f, false))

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
                    val waNum = strField(cfgDoc, "whatsappNumber").ifBlank { "Not Set" }
                    val price = intField(cfgDoc, "monthlyPricePkr", 100)

                    val pCard = card()
                    pCard.addView(text("Profile & VIP Membership", goldCol, 16f, true))
                    pCard.addView(text("Username: $uname", Color.WHITE, 14f, false))
                    pCard.addView(text("Email: ${u.email ?: ""}", Color.rgb(203, 213, 225), 13f, false))
                    pCard.addView(text("Account Status: ${accStatus.uppercase()}", Color.rgb(74, 222, 128), 14f, true))
                    pCard.addView(text("Subscription: ${subStatus.uppercase()}", goldCol, 14f, true))
                    pCard.addView(text("Valid Until: $expiresAt", Color.rgb(203, 213, 225), 13f, false))
                    pCard.addView(text("Easypaisa: $payNum (PKR $price/month)", Color.WHITE, 13f, false))
                    pCard.addView(text("Admin WhatsApp: $waNum", Color.WHITE, 13f, false))
                    pCard.addView(text("Tip: Family سیکشن چلانے کے لیے نیچے اپنا 4 ہندسوں والا PIN کوڈ سیٹ کریں، پھر ہوم اسکرین پر STREAMX HUB سے Family Mode کھولیں۔", Color.rgb(147, 197, 253), 13f, false))
                    body.addView(pCard, matchWrap())

                    val sCard = card()
                    val spPin = getSharedPreferences("streamx_prefs", MODE_PRIVATE)
                    val curPin = spPin.getString("adult_pin", "") ?: ""
                    val pinStatusTv = text(
                        if (curPin.length == 4) "🔒 Family Mode PIN Status: SET ✅ (Active)" else "🔒 Family Mode PIN Status: NOT SET ⚠️ (Set below)",
                        if (curPin.length == 4) Color.rgb(74, 222, 128) else Color.rgb(251, 191, 36),
                        13.5f,
                        true
                    )
                    sCard.addView(pinStatusTv)
                    sCard.addView(btn("🔒 Set / Change Family Mode PIN (4-Digit)", goldCol) {
                        val existingPin = spPin.getString("adult_pin", "") ?: ""
                        val box = LinearLayout(this).apply {
                            orientation = LinearLayout.VERTICAL
                            setPadding(dp(20), dp(12), dp(20), dp(8))
                        }
                        val oldInput = android.widget.EditText(this).apply {
                            hint = "پرانا 4-Digit PIN درج کریں"
                            inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD
                            filters = arrayOf(android.text.InputFilter.LengthFilter(4))
                        }
                        if (existingPin.length == 4) {
                            box.addView(oldInput)
                        }
                        val newInput = android.widget.EditText(this).apply {
                            hint = "نیا 4-Digit PIN درج کریں (مثلاً 1234)"
                            inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD
                            filters = arrayOf(android.text.InputFilter.LengthFilter(4))
                        }
                        box.addView(newInput)
                        android.app.AlertDialog.Builder(this)
                            .setTitle("🔒 Family VIP Vault PIN سیٹنگ")
                            .setMessage(if (existingPin.length == 4) "PIN تبدیل کرنے کے لیے پرانا اور نیا 4 ہندسوں والا PIN لکھیں:" else "Family سیکشن کو لاک کرنے کے لیے نیا 4 ہندسوں والا PIN کوڈ رکھیں:")
                            .setView(box)
                            .setPositiveButton("محفوظ کریں") { _, _ ->
                                if (existingPin.length == 4 && oldInput.text.toString().trim() != existingPin) {
                                    toast("❌ پرانا PIN غلط ہے!")
                                    return@setPositiveButton
                                }
                                val np = newInput.text.toString().trim()
                                if (np.length != 4 || !np.all { it.isDigit() }) {
                                    toast("⚠️ براہِ کرم پورا 4 ہندسوں والا نمبر درج کریں!")
                                    return@setPositiveButton
                                }
                                spPin.edit().putString("adult_pin", np).apply()
                                pinStatusTv.text = "🔒 Family Mode PIN Status: SET ✅ (Active)"
                                pinStatusTv.setTextColor(Color.rgb(74, 222, 128))
                                toast("✅ Family Mode PIN کوڈ محفوظ ہو گیا ہے!")
                            }
                            .setNegativeButton("کینسل", null)
                            .show()
                    })
                    sCard.addView(btn("🔑 Send Password Reset Email", blueBtn) {
                        val em = u.email
                        if (!em.isNullOrBlank()) {
                            auth.sendPasswordResetEmail(em)
                                .addOnSuccessListener { toast("Password reset email sent to $em") }
                                .addOnFailureListener { toast("Error: ${it.localizedMessage}") }
                        }
                    }, matchWrap())
                    sCard.addView(btn("🚪 Sign Out", redBtn) {
                        getSharedPreferences("streamx_prefs", Context.MODE_PRIVATE).edit().putBoolean("is_admin", false).apply()
                        auth.signOut()
                        startActivity(Intent(this, StreamXGateActivity::class.java))
                        finish()
                    }, matchWrap())
                    body.addView(sCard, matchWrap())
                }
            }
        }
    }

    private fun httpGet(urlStr: String, token: String?): JSONObject? = try {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"; connectTimeout = 10000; readTimeout = 10000
            if (!token.isNullOrBlank()) setRequestProperty("Authorization", "Bearer $token")
        }
        if (conn.responseCode in 200..299) JSONObject(conn.inputStream.bufferedReader().use { it.readText() }) else null
    } catch (_: Throwable) { null }

    private fun strField(doc: JSONObject?, k: String) =
        doc?.optJSONObject("fields")?.optJSONObject(k)?.optString("stringValue") ?: ""
    private fun intField(doc: JSONObject?, k: String, def: Long) =
        doc?.optJSONObject("fields")?.optJSONObject(k)?.optString("integerValue")?.toLongOrNull() ?: def
    private fun tsField(doc: JSONObject?, k: String) =
        doc?.optJSONObject("fields")?.optJSONObject(k)?.optString("timestampValue")?.substringBefore("T") ?: ""

    private fun card() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; background = roundBox(cardBg, borderCol, 16); setPadding(dp(16), dp(16), dp(16), dp(16))
    }
    private fun text(t: String, col: Int, sz: Float, bold: Boolean) = TextView(this).apply {
        text = t; setTextColor(col); textSize = sz; if (bold) typeface = Typeface.DEFAULT_BOLD; setPadding(0, dp(3), 0, dp(3))
    }
    private fun btn(t: String, col: Int, onClick: () -> Unit) = Button(this).apply {
        text = t; textSize = 13f; isAllCaps = false; typeface = Typeface.DEFAULT_BOLD; setTextColor(Color.WHITE)
        background = roundBox(col, Color.argb(120, 255, 255, 255), 14); setPadding(dp(12), dp(12), dp(12), dp(12)); setOnClickListener { onClick() }
    }
    private fun matchWrap() = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) }
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
}
