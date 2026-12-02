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
            "KIDS" -> "🧒 Kids"
            "ADULT" -> "🔞 NSFW (18+)"
            else -> "⚡ Auto (All)"
        }
    }

    fun showHomeHubMenu(activity: Activity) {
        val prefs = activity.getSharedPreferences("streamx_prefs", Context.MODE_PRIVATE)
        val isAdmin = prefs.getBoolean("is_admin", false)
        val items = mutableListOf(
            "⚡ Auto (All Movies & Dramas)",
            "🧒 Kids Mode (Cartoons & Family)",
            "🔞 NSFW (18+ Links Only)",
            "📺 Live TV (IPTV Channels)",
            "🎵 Music, Qawwali & Naat",
            "👤 My Account & VIP Status"
        )
        if (isAdmin) {
            items.add("👑 Super Admin Panel (TARIQ)")
        }

        AlertDialog.Builder(activity)
            .setTitle("STREAMX HUB")
            .setItems(items.toTypedArray()) { _, which ->
                when (which) {
                    0 -> switchHomeMode(activity, "AUTO", "⚡ Auto (All Movies)")
                    1 -> switchHomeMode(activity, "KIDS", "🧒 Kids Mode")
                    2 -> switchHomeMode(activity, "ADULT", "🔞 NSFW (18+)")
                    3 -> activity.startActivity(Intent(activity, StreamXLiveTvActivity::class.java))
                    4 -> activity.startActivity(Intent(activity, StreamXMusicActivity::class.java))
                    5 -> activity.startActivity(Intent(activity, StreamXUserDashboardActivity::class.java))
                    6 -> if (isAdmin) activity.startActivity(Intent(activity, StreamXAdminActivity::class.java))
                }
            }
            .show()
    }

    private fun switchHomeMode(activity: Activity, newMode: String, label: String) {
        activity.getSharedPreferences("streamx_prefs", Context.MODE_PRIVATE).edit()
            .putString("home_mode", newMode)
            .putBoolean("kids_mode", newMode == "KIDS")
            .putBoolean("adult_mode", newMode == "ADULT")
            .apply()
        PreferenceManager.getDefaultSharedPreferences(activity).edit()
            .putBoolean(activity.getString(R.string.enable_nsfw_on_providers_key), true)
            .apply()
        Toast.makeText(activity, "Switched to $label", Toast.LENGTH_SHORT).show()
        MainActivity.reloadHomeEvent.invoke(true)
    }
}
