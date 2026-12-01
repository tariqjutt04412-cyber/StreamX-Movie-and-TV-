package com.lagradost.cloudstream3.streamx

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** StreamX account and subscription gate. Existing CloudStream browsing/player is opened only
 * after a server-ruled Firestore subscription document confirms an unexpired subscription. */
class StreamXGateActivity : Activity() {
    private val auth by lazy { FirebaseAuth.getInstance() }
    private val db by lazy { FirebaseFirestore.getInstance() }
    private val bg = Color.rgb(10, 15, 28)
    private val panel = Color.rgb(22, 31, 49)
    private val accent = Color.rgb(86, 145, 255)
    private lateinit var body: LinearLayout
    private var username = ""
    private var paymentNumber = "Admin payment details are not configured yet"
    private var whatsappNumber = ""
    private var monthlyPrice = 100
    private var durationDays = 30

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = bg
        window.navigationBarColor = bg
        showLoading()
        if (auth.currentUser != null) checkAccess() else showAuth()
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
        val c = base("Movie and TV", "Checking your StreamX account…")
        c.addView(label("Please wait", 15f, Color.LTGRAY))
    }

    private fun showAuth(message: String = "Sign in or create your StreamX account") {
        val c = base("Welcome", message)
        val email = field("Email address", false)
        val pass = field("Password", true)
        val user = field("Username (for new account)", false)
        val signIn = button("Sign in") {
            val e = email.text.toString().trim(); val p = pass.text.toString()
            if (e.isBlank() || p.length < 6) toast("Enter a valid email and password (minimum 6 characters)")
            else auth.signInWithEmailAndPassword(e, p).addOnSuccessListener { checkAccess() }
                .addOnFailureListener { showAuth(it.localizedMessage ?: "Sign-in failed") }
        }
        val register = button("Create account") {
            val u = user.text.toString().trim(); val e = email.text.toString().trim(); val p = pass.text.toString()
            if (u.length < 3 || e.isBlank() || p.length < 6) toast("Enter username, email and password (minimum 6 characters)")
            else auth.createUserWithEmailAndPassword(e, p).addOnSuccessListener { result ->
                val uid = result.user?.uid ?: return@addOnSuccessListener
                val data = hashMapOf("uid" to uid, "username" to u, "email" to e,
                    "createdAt" to Timestamp.now(), "accountStatus" to "pending")
                db.collection("users").document(uid).set(data)
                    .addOnSuccessListener { username = u; showPaymentRequired() }
                    .addOnFailureListener { showAuth("Account created, but profile setup failed: ${it.localizedMessage}") }
            }.addOnFailureListener { showAuth(it.localizedMessage ?: "Registration failed") }
        }
        c.addView(user, matchWrap()); c.addView(email, matchWrap()); c.addView(pass, matchWrap())
        c.addView(signIn, matchWrap()); c.addView(register, matchWrap())
    }

    private fun checkAccess() {
        val u = auth.currentUser ?: return showAuth()
        db.collection("app_settings").document("public").get().addOnSuccessListener { cfg ->
            paymentNumber = cfg.getString("paymentNumber") ?: paymentNumber
            whatsappNumber = cfg.getString("whatsappNumber") ?: ""
            monthlyPrice = (cfg.getLong("monthlyPricePkr") ?: 100L).toInt()
            durationDays = (cfg.getLong("subscriptionDays") ?: 30L).toInt()
            db.collection("users").document(u.uid).get().addOnSuccessListener { profile ->
                username = profile.getString("username") ?: u.email.orEmpty()
                if (profile.getString("accountStatus") == "blocked" || profile.getString("accountStatus") == "suspended") {
                    auth.signOut()
                    showAuth("This account has been suspended. Please contact the StreamX administrator.")
                    return@addOnSuccessListener
                }
                db.collection("subscriptions").document(u.uid).get().addOnSuccessListener { sub ->
                    val expiry = sub.getTimestamp("expiresAt")?.toDate()
                    if (sub.getString("status") == "active" && expiry != null && expiry.after(Date())) {
                        openCloudStream()
                    } else showPaymentRequired()
                }.addOnFailureListener { showPaymentRequired("Could not verify subscription. Check your connection and try again.") }
            }.addOnFailureListener { showAuth("Could not load your profile: ${it.localizedMessage}") }
        }.addOnFailureListener { showPaymentRequired("Could not load payment settings. Please try again online.") }
    }

    private fun showPaymentRequired(message: String = "Your account needs admin payment approval before premium access.") {
        val c = base("Subscription required", message)
        c.addView(label("PKR $monthlyPrice / $durationDays days", 21f, Color.WHITE), matchWrap())
        c.addView(label("Send payment to the Admin account:", 15f, Color.LTGRAY), matchWrap())
        c.addView(label(paymentNumber, 18f, Color.WHITE), matchWrap())
        val reference = field("Payment reference / transaction ID", false)
        val method = field("Payment method (Easypaisa / JazzCash)", false)
        c.addView(method, matchWrap()); c.addView(reference, matchWrap())
        c.addView(button("Submit payment reference for review") {
            val r = reference.text.toString().trim(); val m = method.text.toString().trim()
            val uid = auth.currentUser?.uid ?: return@button showAuth()
            if (r.isBlank() || m.isBlank()) toast("Enter payment method and transaction reference")
            else {
                val data = hashMapOf("userId" to uid, "username" to username, "amountPkr" to monthlyPrice,
                    "method" to m, "reference" to r, "status" to "pending", "createdAt" to Timestamp.now())
                db.collection("payments").add(data).addOnSuccessListener { toast("Request sent. Wait for admin approval.") }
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
        startActivity(Intent(this, AccountSelectActivity2::class.java))
        finish()
    }

    private fun field(hintText: String, secret: Boolean): EditText = EditText(this).apply {
        hint = hintText; setHintTextColor(Color.GRAY); setTextColor(Color.WHITE)
        textSize = 15f; setSingleLine(true); setPadding(dp(14), dp(10), dp(14), dp(10))
        setBackgroundColor(panel)
        if (secret) inputType = 129
        else if (hintText.contains("Email")) inputType = 33
    }

    private fun button(textValue: String, action: () -> Unit): Button = Button(this).apply {
        text = textValue; isAllCaps = false; setTextColor(Color.WHITE); setBackgroundTintList(android.content.res.ColorStateList.valueOf(accent))
        setOnClickListener { action() }
    }

    private fun label(value: String, size: Float, color: Int) = TextView(this).apply {
        text = value; textSize = size; setTextColor(color); gravity = Gravity.CENTER
        setPadding(dp(4), dp(10), dp(4), dp(10))
    }
    private fun matchWrap() = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) }
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
}
