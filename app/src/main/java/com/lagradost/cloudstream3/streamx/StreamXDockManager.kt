package com.lagradost.cloudstream3.streamx

import android.app.Activity
import android.app.AlertDialog
import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.preference.PreferenceManager
import com.lagradost.cloudstream3.MainActivity
import com.lagradost.cloudstream3.R
import com.lagradost.cloudstream3.ui.home.HomeViewModel

object StreamXDockManager {
    private var initialized = false
    private var autoTriggered = false

    fun init(app: Application) {
        if (initialized) return
        initialized = true
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
            override fun onActivityStarted(activity: Activity) {}
            override fun onActivityResumed(activity: Activity) {
                // Purane floating side buttons agar kisi view mein hon to hide kar dein
                try {
                    val decor = activity.window.decorView as? ViewGroup
                    decor?.findViewWithTag<View>("streamx_side_dock")?.visibility = View.GONE
                    decor?.findViewWithTag<View>("streamx_mode_bar")?.visibility = View.GONE
                } catch (_: Throwable) {}
            }
            override fun onActivityPaused(activity: Activity) {}
            override fun onActivityStopped(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })
    }

    fun ensureAutoLoaded(context: Context, vm: HomeViewModel) {
        if (autoTriggered) return
        autoTriggered = true
        val prefs = context.getSharedPreferences("streamx_prefs", Context.MODE_PRIVATE)
        if (!prefs.contains("home_mode")) {
            prefs.edit().putString("home_mode", "AUTO").apply()
        }
        PreferenceManager.getDefaultSharedPreferences(context).edit()
            .putBoolean(context.getString(R.string.enable_nsfw_on_providers_key), true)
            .apply()
        vm.loadAndCancel("Random", forceReload = true, fromUI = false)
    }

    fun getCurrentModeLabel(context: Context): String {
        val mode = context.getSharedPreferences("streamx_prefs", Context.MODE_PRIVATE)
            .getString("home_mode", "AUTO") ?: "AUTO"
        return when (mode) {
            "ADULT" -> "🔞 NSFW (18+)"
            else -> "⚡ Auto (All)"
        }
    }

    fun showHomeHubMenu(activity: Activity) {
        val prefs = activity.getSharedPreferences("streamx_prefs", Context.MODE_PRIVATE)
        val isAdmin = prefs.getBoolean("is_admin", false)
        val labelAuto = "⚡ Auto (All Movies & Dramas)"
        val labelAdult = "🔞 NSFW (18+ Vault 🔒)"
        val labelLive = "📺 Live TV (IPTV Channels)"
        val labelAccount = "👤 My Account & VIP Status"
        val labelAdmin = "👑 Super Admin Panel (TARIQ)"

        val items = mutableListOf(
            labelAuto,
            labelAdult,
            labelLive,
            labelAccount
        )
        if (isAdmin) {
            items.add(labelAdmin)
        }

        AlertDialog.Builder(activity)
            .setTitle("STREAMX HUB")
            .setItems(items.toTypedArray()) { _, which ->
                when (items[which]) {
                    labelAuto -> switchHomeMode(activity, "AUTO", "⚡ Auto (All)")
                    labelAdult -> promptAdultPinAndUnlock(activity)
                    labelLive -> activity.startActivity(Intent(activity, StreamXLiveTvActivity::class.java))
                    labelAccount -> activity.startActivity(Intent(activity, StreamXUserDashboardActivity::class.java))
                    labelAdmin -> if (isAdmin) activity.startActivity(Intent(activity, StreamXAdminActivity::class.java))
                }
            }
            .show()
    }

    private fun promptAdultPinAndUnlock(activity: Activity) {
        val prefs = activity.getSharedPreferences("streamx_prefs", Context.MODE_PRIVATE)
        val savedPin = prefs.getString("adult_pin", "") ?: ""
        if (savedPin.length != 4) {
            AlertDialog.Builder(activity)
                .setTitle("🔒 18+ VIP Vault مقفل ہے")
                .setMessage("18+ سیکشن کھولنے کے لیے پہلے 'My Account & VIP Status' میں جا کر اپنا 4 ہندسوں والا PIN کوڈ سیٹ کریں، پھر یہ سیکشن کھلے گا۔")
                .setPositiveButton("ابھی PIN سیٹ کریں") { _, _ ->
                    activity.startActivity(Intent(activity, StreamXUserDashboardActivity::class.java))
                }
                .setNegativeButton("بند کریں", null)
                .show()
            return
        }

        val input = android.widget.EditText(activity).apply {
            hint = "4-Digit PIN (مثلاً 1234)"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD
            filters = arrayOf(android.text.InputFilter.LengthFilter(4))
            gravity = android.view.Gravity.CENTER
            textSize = 20f
            setPadding(40, 36, 40, 36)
        }

        AlertDialog.Builder(activity)
            .setTitle("🔞 NSFW (18+ Vault 🔒)")
            .setMessage("18+ سیکشن ان لاک کرنے کے لیے اپنا 4 ہندسوں والا VIP PIN درج کریں:")
            .setView(input)
            .setPositiveButton("ان لاک کریں") { _, _ ->
                val entered = input.text?.toString()?.trim() ?: ""
                if (entered == savedPin) {
                    switchHomeMode(activity, "ADULT", "🔞 NSFW (18+)")
                } else {
                    Toast.makeText(activity, "❌ غلط PIN کوڈ! دوبارہ کوشش کریں۔", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("کینسل", null)
            .show()
    }

    private fun switchHomeMode(activity: Activity, newMode: String, label: String) {
        activity.getSharedPreferences("streamx_prefs", Context.MODE_PRIVATE).edit()
            .putString("home_mode", newMode)
            .putBoolean("adult_mode", newMode == "ADULT")
            .apply()
        try {
            val defSp = PreferenceManager.getDefaultSharedPreferences(activity)
            defSp.edit()
                .putBoolean("nsfw", true)
                .putBoolean("enable_nsfw", true)
                .putBoolean(activity.getString(R.string.enable_nsfw_on_providers_key), true)
                .apply()
        } catch (_: Throwable) {}
        Toast.makeText(activity, "Switched to $label", Toast.LENGTH_SHORT).show()
        MainActivity.reloadHomeEvent.invoke(true)
    }
}
