package com.lagradost.cloudstream3.streamx

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.concurrent.thread

class StreamXAdminActivity : Activity() {
    private val auth by lazy { FirebaseAuth.getInstance() }
    private val bg = Color.rgb(11, 17, 32)
    private val cardBg = Color.rgb(22, 33, 58)
    private val inputBg = Color.rgb(13, 19, 34)
    private val borderCol = Color.rgb(59, 82, 128)
    private val redBtn = Color.rgb(34, 34, 40)
    private val blueBtn = Color.rgb(34, 34, 40)
    private val greenBtn = Color.rgb(36, 36, 42)
    private val goldCol = Color.WHITE

    private lateinit var listContainer: LinearLayout

    private fun getProjectId(): String {
        return try {
            FirebaseApp.getInstance().options.projectId ?: "cloud-movie-and-tv"
        } catch (_: Throwable) { "cloud-movie-and-tv" }
    }

    private fun fsUrl(path: String) =
        "https://firestore.googleapis.com/v1/projects/${getProjectId()}/databases/(default)/documents/$path"

    private fun withToken(cb: (String?) -> Unit) {
        val u = auth.currentUser
        if (u == null) { cb(null); return }
        u.getIdToken(false).addOnSuccessListener { cb(it.token) }.addOnFailureListener { cb(null) }
    }

    private fun fsRequest(method: String, path: String, body: String?, token: String?, cb: (JSONObject?, Int, String?) -> Unit) {
        thread {
            try {
                val conn = (URL(fsUrl(path)).openConnection() as HttpURLConnection).apply {
                    requestMethod = if (method == "PATCH") "POST" else method
                    if (method == "PATCH") setRequestProperty("X-HTTP-Method-Override", "PATCH")
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                    connectTimeout = 10000; readTimeout = 10000
                    if (!token.isNullOrBlank()) setRequestProperty("Authorization", "Bearer $token")
                    if (body != null) {
                        doOutput = true
                        outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                    }
                }
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
                runOnUiThread {
                    if (code in 200..299) cb(if (text.isBlank()) JSONObject() else JSONObject(text), code, null)
                    else cb(null, code, text)
                }
            } catch (e: Throwable) {
                runOnUiThread { cb(null, -1, e.localizedMessage ?: "Network error") }
            }
        }
    }

    private fun strField(doc: JSONObject?, k: String) =
        doc?.optJSONObject("fields")?.optJSONObject(k)?.optString("stringValue") ?: ""
    private fun intField(doc: JSONObject?, k: String, def: Long) =
        doc?.optJSONObject("fields")?.optJSONObject(k)?.optString("integerValue")?.toLongOrNull() ?: def
    private fun boolField(doc: JSONObject?, k: String, def: Boolean): Boolean {
        val f = doc?.optJSONObject("fields")?.optJSONObject(k) ?: return def
        return if (f.has("booleanValue")) f.getBoolean("booleanValue") else def
    }
    private fun strVal(v: String) = JSONObject().put("stringValue", v)
    private fun intVal(v: Long) = JSONObject().put("integerValue", v.toString())
    private fun boolVal(v: Boolean) = JSONObject().put("booleanValue", v)
    private fun futureIsoDate(days: Int): String {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
        cal.add(Calendar.DAY_OF_YEAR, days)
        val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
        return fmt.format(cal.time)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = bg
        window.navigationBarColor = bg
        verifyServerAdminAndLoad()
    }

    private fun verifyServerAdminAndLoad() {
        val u = auth.currentUser
        if (u == null) { finish(); return }
        withToken { token ->
            fsRequest("GET", "users/${u.uid}", null, token) { profile, _, _ ->
                val role = strField(profile, "role")
                val uname = strField(profile, "username")
                val isTariqAdmin = role.equals("admin", true) || uname.equals("TARIQ", true)
                if (!isTariqAdmin) {
                    toast("Access Denied: Super Admin (TARIQ) only.")
                    finish()
                    return@fsRequest
                }
                buildShell()
                loadOverviewTab()
            }
        }
    }

    private fun roundBox(fill: Int, stroke: Int, rad: Int) = GradientDrawable().apply {
        setColor(fill); setStroke(dp(1), stroke); cornerRadius = dp(rad).toFloat()
    }

    private fun buildShell() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setBackgroundColor(bg); setPadding(dp(12), dp(14), dp(12), dp(12))
        }
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val title = TextView(this).apply {
            text = "👑 SUPER ADMIN (TARIQ)"
            textSize = 17f; setTextColor(goldCol); typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        val closeBtn = pillBtn("✕ Exit", cardBg) { finish() }
        top.addView(title); top.addView(closeBtn)
        root.addView(top, matchWrap())

        val navScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val navRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        navRow.addView(pillBtn("📊 Overview", blueBtn) { loadOverviewTab() })
        navRow.addView(pillBtn("👥 Users", blueBtn) { loadUsersTab() })
        navRow.addView(pillBtn("💳 Payments", greenBtn) { loadPaymentsTab() })
        navRow.addView(pillBtn("📺 IPTV & M3U", redBtn) { loadIptvTab() })
        navRow.addView(pillBtn("⚙️ Settings & Update", cardBg) { loadSettingsTab() })
        navScroll.addView(navRow)
        root.addView(navScroll, matchWrap())

        val scroll = ScrollView(this).apply { isFillViewport = true }
        listContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(listContainer)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
    }

    private fun loadOverviewTab() {
        listContainer.removeAllViews()
        listContainer.addView(infoText("Loading dashboard summary..."))
        withToken { token ->
            fsRequest("GET", "users?pageSize=200", null, token) { uRes, _, _ ->
                fsRequest("GET", "payments?pageSize=200", null, token) { pRes, _, _ ->
                    fsRequest("GET", "iptv_channels?pageSize=200", null, token) { cRes, _, _ ->
                        listContainer.removeAllViews()
                        val uCount = uRes?.optJSONArray("documents")?.length() ?: 0
                        val pDocs = pRes?.optJSONArray("documents")
                        var pendingPay = 0
                        if (pDocs != null) {
                            for (i in 0 until pDocs.length()) {
                                if (strField(pDocs.getJSONObject(i), "status") == "pending") pendingPay++
                            }
                        }
                        val chCount = cRes?.optJSONArray("documents")?.length() ?: 0

                        val card = cardBox()
                        card.addView(boldText("StreamX Live Control Summary", goldCol, 16f))
                        card.addView(subText("• Total Registered Users: $uCount"))
                        card.addView(subText("• Pending Easypaisa Payments: $pendingPay"))
                        card.addView(subText("• Custom IPTV Channels: $chCount"))
                        card.addView(subText("• Recommended Movie/Drama Repo: megarepo"))
                        listContainer.addView(card, matchWrap())
                    }
                }
            }
        }
    }

    private fun loadUsersTab() {
        listContainer.removeAllViews()
        listContainer.addView(infoText("Loading customers..."))
        withToken { token ->
            fsRequest("GET", "users?pageSize=200", null, token) { res, _, _ ->
                listContainer.removeAllViews()
                val docs = res?.optJSONArray("documents")
                if (docs == null || docs.length() == 0) {
                    listContainer.addView(infoText("No customers registered yet."))
                    return@fsRequest
                }
                for (i in 0 until docs.length()) {
                    val doc = docs.getJSONObject(i)
                    val fullName = doc.optString("name", "")
                    val uid = fullName.substringAfterLast("/")
                    if (uid.isBlank()) continue
                    val uname = strField(doc, "username").ifBlank { uid }
                    val email = strField(doc, "email")
                    val status = strField(doc, "accountStatus").ifBlank { "pending" }
                    val role = strField(doc, "role").ifBlank { "customer" }
                    val devId = strField(doc, "deviceId").ifBlank { "Not Locked Yet" }
                    val curCode = strField(doc, "activationCode").ifBlank {
                        "SX" + (1000..9999).random().toString()
                    }
                    val curDays = intField(doc, "pendingDays", 30L).toString()
                    val curPrice = intField(doc, "pendingPrice", 100L).toString()

                    val card = cardBox()
                    card.addView(boldText("$uname (${role.uppercase()})", Color.WHITE, 15.5f))
                    card.addView(subText("Email: $email | Status: ${status.uppercase()}", Color.LTGRAY))
                    card.addView(subText("UID: $uid", Color.LTGRAY))
                    card.addView(subText("Device Lock: $devId", Color.WHITE))

                    val daysIn = editBox("Days (e.g. 30)", curDays)
                    val priceIn = editBox("Price PKR (e.g. 100)", curPrice)
                    val codeIn = editBox("Activation Code", curCode)
                    card.addView(daysIn, matchWrap())
                    card.addView(priceIn, matchWrap())
                    card.addView(codeIn, matchWrap())

                    val darkBtn = Color.rgb(34, 34, 40)
                    val blackBtn = Color.rgb(18, 18, 22)

                    card.addView(fullBtn("✓ Save Package & Activation Code", darkBtn) {
                        val dVal = daysIn.text.toString().trim().toLongOrNull() ?: 30L
                        val pVal = priceIn.text.toString().trim().toLongOrNull() ?: 100L
                        val cVal = codeIn.text.toString().trim().uppercase().ifBlank { "SX" + (1000..9999).random() }
                        codeIn.setText(cVal)
                        val body = JSONObject().put("fields", JSONObject()
                            .put("activationCode", strVal(cVal))
                            .put("pendingDays", intVal(dVal))
                            .put("pendingPrice", intVal(pVal))
                        )
                        fsRequest("PATCH", "users/$uid?updateMask.fieldPaths=activationCode&updateMask.fieldPaths=pendingDays&updateMask.fieldPaths=pendingPrice", body.toString(), token) { ok, _, _ ->
                            if (ok != null) toast("✅ Code $cVal ($dVal Days / Rs.$pVal) Saved!")
                            else toast("Failed to save code")
                        }
                    }, matchWrap())

                    card.addView(fullBtn("📲 Send Code to User on WhatsApp", darkBtn) {
                        val dVal = daysIn.text.toString().trim().ifBlank { "30" }
                        val pVal = priceIn.text.toString().trim().ifBlank { "100" }
                        val cVal = codeIn.text.toString().trim().uppercase()
                        val shareTxt = "StreamX VIP Activation Code: $cVal\nPackage: $dVal Days (PKR $pVal)\nApp open kar ke upar 'Enter Activation Code' box mein yeh code lagayein. Yeh ID sirf aap ke ek mobile par lock hogi."
                        val sendIntent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            setPackage("com.whatsapp")
                            putExtra(android.content.Intent.EXTRA_TEXT, shareTxt)
                        }
                        try {
                            startActivity(sendIntent)
                        } catch (_: Throwable) {
                            startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(android.content.Intent.EXTRA_TEXT, shareTxt)
                            }, "Send Code"))
                        }
                    }, matchWrap())

                    val row = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        layoutParams = matchWrap()
                    }
                    val toggleLabel = if (status == "blocked") "✅ Unblock" else "🚫 Block"
                    row.addView(pillBtn(toggleLabel, blackBtn) {
                        val nextStatus = if (status == "blocked") "active" else "blocked"
                        val b = JSONObject().put("fields", JSONObject().put("accountStatus", strVal(nextStatus)))
                        fsRequest("PATCH", "users/$uid?updateMask.fieldPaths=accountStatus", b.toString(), token) { _, _, _ ->
                            toast("User status: $nextStatus")
                            loadUsersTab()
                        }
                    })
                    row.addView(pillBtn("🔓 Reset Device", darkBtn) {
                        val b = JSONObject().put("fields", JSONObject().put("deviceId", strVal("")))
                        fsRequest("PATCH", "users/$uid?updateMask.fieldPaths=deviceId", b.toString(), token) { _, _, _ ->
                            toast("🔓 Device Lock Reset! User can login on new phone.")
                            loadUsersTab()
                        }
                    })
                    row.addView(pillBtn("🗑️ Delete", blackBtn) {
                        android.app.AlertDialog.Builder(this)
                            .setTitle("Delete Customer?")
                            .setMessage("Remove $uname ($email) permanently?")
                            .setPositiveButton("Delete") { _, _ ->
                                fsRequest("DELETE", "users/$uid", null, token) { _, _, _ ->
                                    fsRequest("DELETE", "subscriptions/$uid", null, token) { _, _, _ ->
                                        toast("🗑️ Customer Deleted")
                                        loadUsersTab()
                                    }
                                }
                            }
                            .setNegativeButton("Cancel", null)
                            .show()
                    })
                    card.addView(row)
                    listContainer.addView(card)
                }
            }
        }
    }

    private fun activateUserVip(uid: String, days: Int, token: String?) {
        val uBody = JSONObject().put("fields", JSONObject().put("accountStatus", strVal("active"))).toString()
        val sBody = JSONObject().put("fields", JSONObject()
            .put("status", strVal("active"))
            .put("expiresAt", JSONObject().put("timestampValue", futureIsoDate(days)))
        ).toString()
        fsRequest("PATCH", "users/$uid?updateMask.fieldPaths=accountStatus", uBody, token) { _, _, _ ->
            fsRequest("PATCH", "subscriptions/$uid", sBody, token) { ok, _, _ ->
                if (ok != null) { toast("VIP Activated for $days days!"); loadUsersTab() }
            }
        }
    }

    private fun blockUser(uid: String, token: String?) {
        val uBody = JSONObject().put("fields", JSONObject().put("accountStatus", strVal("blocked"))).toString()
        val sBody = JSONObject().put("fields", JSONObject().put("status", strVal("expired"))).toString()
        fsRequest("PATCH", "users/$uid?updateMask.fieldPaths=accountStatus", uBody, token) { _, _, _ ->
            fsRequest("PATCH", "subscriptions/$uid?updateMask.fieldPaths=status", sBody, token) { _, _, _ ->
                toast("User Blocked"); loadUsersTab()
            }
        }
    }

    private fun loadPaymentsTab() {
        listContainer.removeAllViews()
        listContainer.addView(infoText("Loading Easypaisa payment requests..."))
        withToken { token ->
            fsRequest("GET", "payments?pageSize=200", null, token) { res, _, _ ->
                listContainer.removeAllViews()
                val docs = res?.optJSONArray("documents")
                if (docs == null || docs.length() == 0) {
                    listContainer.addView(infoText("No payment requests yet."))
                    return@fsRequest
                }
                for (i in 0 until docs.length()) {
                    val doc = docs.getJSONObject(i)
                    val payId = doc.optString("name").substringAfterLast("/")
                    val uid = strField(doc, "userId")
                    val uname = strField(doc, "username")
                    val method = strField(doc, "method")
                    val ref = strField(doc, "reference")
                    val amt = intField(doc, "amountPkr", 100)
                    val st = strField(doc, "status").ifBlank { "pending" }

                    val card = cardBox()
                    card.addView(boldText("$uname — PKR $amt", Color.WHITE, 15f))
                    card.addView(subText("Method: $method | Ref: $ref"))
                    card.addView(subText("Status: ${st.uppercase()}", if (st == "approved") Color.rgb(74, 222, 128) else goldCol))

                    if (st == "pending") {
                        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(8), 0, 0) }
                        row.addView(pillBtn("✅ Approve (30d VIP)", greenBtn) {
                            val b = JSONObject().put("fields", JSONObject().put("status", strVal("approved"))).toString()
                            fsRequest("PATCH", "payments/$payId?updateMask.fieldPaths=status", b, token) { _, _, _ ->
                                activateUserVip(uid, 30, token)
                                loadPaymentsTab()
                            }
                        })
                        row.addView(pillBtn("❌ Reject", redBtn) {
                            val b = JSONObject().put("fields", JSONObject().put("status", strVal("rejected"))).toString()
                            fsRequest("PATCH", "payments/$payId?updateMask.fieldPaths=status", b, token) { _, _, _ ->
                                toast("Payment Rejected"); loadPaymentsTab()
                            }
                        })
                        card.addView(row)
                    }
                    listContainer.addView(card, matchWrap())
                }
            }
        }
    }

    private fun loadIptvTab() {
        listContainer.removeAllViews()
        withToken { token ->
            // Card 1: Add All-Country M3U Playlist
            val plCard = cardBox()
            plCard.addView(boldText("🌐 Add All-Country M3U / M3U8 Playlist", goldCol, 15f))
            val plName = editBox("Playlist Title (e.g. All Countries IPTV)", "")
            val plUrl = editBox("M3U / M3U8 Link (https://...)", "")
            val plCountry = editBox("Default Country (All / Pakistan / India / UK / USA)", "All")
            plCard.addView(plName, matchWrap())
            plCard.addView(plUrl, matchWrap())
            plCard.addView(plCountry, matchWrap())
            plCard.addView(fullBtn("＋ Save All-Country M3U Playlist", greenBtn) {
                val u = plUrl.text.toString().trim()
                if (u.isBlank()) { toast("Enter M3U playlist URL"); return@fullBtn }
                val id = "pl_${System.currentTimeMillis()}"
                val fields = JSONObject()
                    .put("name", strVal(plName.text.toString().trim().ifBlank { "IPTV Playlist" }))
                    .put("url", strVal(u))
                    .put("country", strVal(plCountry.text.toString().trim().ifBlank { "All" }))
                fsRequest("PATCH", "iptv_playlists/$id", JSONObject().put("fields", fields).toString(), token) { ok, _, _ ->
                    if (ok != null) { toast("M3U Playlist Added Live!"); plName.setText(""); plUrl.setText("") }
                    else toast("Failed to save playlist")
                }
            }, matchWrap())
            listContainer.addView(plCard, matchWrap())

            // Card 2: Add Single Live TV Channel
            val chCard = cardBox()
            chCard.addView(boldText("📺 Add Single Live TV Channel", goldCol, 15f))
            val chName = editBox("Channel Name (e.g. Geo News / PTV Sports)", "")
            val chCountry = editBox("Country (Pakistan / India / UK / USA / Bangladesh / UAE / Saudi Arabia)", "Pakistan")
            val chCat = editBox("Category (News / Sports / Entertainment / Movies / Kids / Music / Religious / Documentary)", "News")
            val chUrl = editBox("Stream URL (.m3u8 / HLS)", "")
            chCard.addView(chName, matchWrap())
            chCard.addView(chCountry, matchWrap())
            chCard.addView(chCat, matchWrap())
            chCard.addView(chUrl, matchWrap())
            chCard.addView(fullBtn("＋ Add Channel Live", blueBtn) {
                val n = chName.text.toString().trim()
                val u = chUrl.text.toString().trim()
                if (n.isBlank() || u.isBlank()) { toast("Enter channel name and stream URL"); return@fullBtn }
                val id = "ch_${System.currentTimeMillis()}"
                val fields = JSONObject()
                    .put("name", strVal(n))
                    .put("country", strVal(chCountry.text.toString().trim().ifBlank { "Pakistan" }))
                    .put("category", strVal(chCat.text.toString().trim().ifBlank { "Entertainment" }))
                    .put("streamUrl", strVal(u))
                fsRequest("PATCH", "iptv_channels/$id", JSONObject().put("fields", fields).toString(), token) { ok, _, _ ->
                    if (ok != null) { toast("Channel Added Live!"); chName.setText(""); chUrl.setText("") }
                    else toast("Failed to add channel")
                }
            }, matchWrap())
            listContainer.addView(chCard, matchWrap())
        }
    }

    private fun loadSettingsTab() {
        listContainer.removeAllViews()
        listContainer.addView(infoText("Loading settings..."))
        withToken { token ->
            fsRequest("GET", "app_settings/public", null, token) { cfg, _, _ ->
                listContainer.removeAllViews()
                val payNum = editBox("Easypaisa Account Number & Title", strField(cfg, "paymentNumber"))
                val waNum = editBox("Admin WhatsApp Number (e.g. 923001234567)", strField(cfg, "whatsappNumber"))
                val repoUrlsBox = editBox("Auto-Sync Repositories (one URL per line or megarepo)", strField(cfg, "repoUrls"))
                val emailWebhookBox = editBox("Free Email Notification Webhook URL (Optional)", strField(cfg, "emailWebhookUrl"))
                val priceBox = editBox("Monthly Price PKR", intField(cfg, "monthlyPricePkr", 100).toString())
                val daysBox = editBox("Subscription Days", intField(cfg, "subscriptionDays", 30).toString())
                val verCodeBox = editBox("Latest Version Code (increase for APK update)", intField(cfg, "latestVersionCode", 1).toString())
                val verNameBox = editBox("Latest Version Name", strField(cfg, "latestVersionName").ifBlank { "1.0.0" })
                val apkUrlBox = editBox("New APK Direct Download URL", strField(cfg, "apkUrl"))
                val notesBox = editBox("Update Notes", strField(cfg, "updateNotes"))

                var forceUpd = boolField(cfg, "forceUpdate", false)
                var maintMode = boolField(cfg, "maintenanceMode", false)

                val forceBtn = fullBtn("Force Update: ${if (forceUpd) "ON" else "OFF"}", if (forceUpd) redBtn else cardBg) {}
                forceBtn.setOnClickListener {
                    forceUpd = !forceUpd
                    forceBtn.text = "Force Update: ${if (forceUpd) "ON" else "OFF"}"
                    forceBtn.background = roundBox(if (forceUpd) redBtn else cardBg, borderCol, 12)
                }

                val maintBtn = fullBtn("Maintenance Mode: ${if (maintMode) "ON" else "OFF"}", if (maintMode) redBtn else cardBg) {}
                maintBtn.setOnClickListener {
                    maintMode = !maintMode
                    maintBtn.text = "Maintenance Mode: ${if (maintMode) "ON" else "OFF"}"
                    maintBtn.background = roundBox(if (maintMode) redBtn else cardBg, borderCol, 12)
                }

                val card = cardBox()
                card.addView(boldText("Easypaisa & Subscription Settings", goldCol, 15f))
                card.addView(payNum, matchWrap())
                card.addView(waNum, matchWrap())
                card.addView(repoUrlsBox, matchWrap())
                card.addView(emailWebhookBox, matchWrap())
                card.addView(priceBox, matchWrap())
                card.addView(daysBox, matchWrap())

                card.addView(boldText("Online APK Update Control", goldCol, 15f))
                card.addView(verCodeBox, matchWrap())
                card.addView(verNameBox, matchWrap())
                card.addView(apkUrlBox, matchWrap())
                card.addView(notesBox, matchWrap())
                card.addView(forceBtn, matchWrap())
                card.addView(maintBtn, matchWrap())

                card.addView(fullBtn("💾 Save & Push Live to All Users", greenBtn) {
                    val fields = JSONObject()
                        .put("paymentNumber", strVal(payNum.text.toString().trim()))
                        .put("whatsappNumber", strVal(waNum.text.toString().trim()))
                        .put("repoUrls", strVal(repoUrlsBox.text.toString().trim()))
                        .put("emailWebhookUrl", strVal(emailWebhookBox.text.toString().trim()))
                        .put("monthlyPricePkr", intVal(priceBox.text.toString().trim().toLongOrNull() ?: 100L))
                        .put("subscriptionDays", intVal(daysBox.text.toString().trim().toLongOrNull() ?: 30L))
                        .put("latestVersionCode", intVal(verCodeBox.text.toString().trim().toLongOrNull() ?: 1L))
                        .put("latestVersionName", strVal(verNameBox.text.toString().trim()))
                        .put("apkUrl", strVal(apkUrlBox.text.toString().trim()))
                        .put("updateNotes", strVal(notesBox.text.toString().trim()))
                        .put("forceUpdate", boolVal(forceUpd))
                        .put("maintenanceMode", boolVal(maintMode))
                        .put("maintenanceMessage", strVal("StreamX is under maintenance. Please check back shortly."))
                    fsRequest("PATCH", "app_settings/public", JSONObject().put("fields", fields).toString(), token) { ok, _, _ ->
                        if (ok != null) toast("Settings saved live for all users!")
                        else toast("Save failed")
                    }
                }, matchWrap())
                listContainer.addView(card, matchWrap())
            }
        }
    }

    private fun cardBox() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; background = roundBox(cardBg, borderCol, 14); setPadding(dp(14), dp(12), dp(14), dp(12))
    }
    private fun editBox(hintText: String, initial: String) = EditText(this).apply {
        hint = hintText; setText(initial); setHintTextColor(Color.GRAY); setTextColor(Color.WHITE); textSize = 13f
        setPadding(dp(12), dp(10), dp(12), dp(10)); background = roundBox(inputBg, borderCol, 10)
    }
    private fun pillBtn(label: String, col: Int, onClick: () -> Unit) = Button(this).apply {
        text = label; textSize = 12f; isAllCaps = false; typeface = Typeface.DEFAULT_BOLD; setTextColor(Color.WHITE)
        background = roundBox(col, borderCol, 10); setPadding(dp(10), dp(6), dp(10), dp(6))
        layoutParams = LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(6) }; setOnClickListener { onClick() }
    }
    private fun fullBtn(label: String, col: Int, onClick: () -> Unit) = Button(this).apply {
        text = label; textSize = 13f; isAllCaps = false; typeface = Typeface.DEFAULT_BOLD; setTextColor(Color.WHITE)
        background = roundBox(col, borderCol, 12); setPadding(dp(12), dp(10), dp(12), dp(10)); setOnClickListener { onClick() }
    }
    private fun boldText(t: String, col: Int, sz: Float) = TextView(this).apply {
        text = t; setTextColor(col); textSize = sz; typeface = Typeface.DEFAULT_BOLD; setPadding(0, dp(4), 0, dp(4))
    }
    private fun subText(t: String, col: Int = Color.LTGRAY) = TextView(this).apply {
        text = t; setTextColor(col); textSize = 13f; setPadding(0, dp(2), 0, dp(2))
    }
    private fun infoText(t: String) = TextView(this).apply {
        text = t; setTextColor(Color.LTGRAY); textSize = 14f; gravity = Gravity.CENTER; setPadding(0, dp(24), 0, dp(24))
    }
    private fun matchWrap() = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) }
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
}
