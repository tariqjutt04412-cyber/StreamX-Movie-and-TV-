package com.lagradost.cloudstream3.streamx

import android.app.Activity
import android.app.AlertDialog
import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.preference.PreferenceManager
import com.lagradost.cloudstream3.MainActivity
import com.lagradost.cloudstream3.R

object StreamXDockManager {
    private var initialized = false

    fun init(app: Application) {
        if (initialized) return
        initialized = true
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
            override fun onActivityStarted(activity: Activity) {}
            override fun onActivityResumed(activity: Activity) {}
            override fun onActivityPaused(activity: Activity) {}
            override fun onActivityStopped(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })
    }

    fun getCurrentModeLabel(context: Context): String {
        val mode = context.getSharedPreferences("streamx_prefs", Context.MODE_PRIVATE)
            .getString("home_mode", "AUTO") ?: "AUTO"
        return when (mode) {
            "KIDS" -> "🧒 Kids"
            "ADULT" -> "🔞 18+"
            else -> "⚡ Auto"
        }
    }

    fun showHomeHubMenu(activity: Activity) {
        val prefs = activity.getSharedPreferences("streamx_prefs", Context.MODE_PRIVATE)
        val isAdmin = prefs.getBoolean("is_admin", false)
        val items = mutableListOf(
            "⚡ Auto (All Movies & Dramas)",
            "🧒 Kids Mode (Cartoons & Family)",
            "🔞 18+ Adult Mode",
            "📺 Live TV (IPTV Channels)",
            "🎵 Music, Qawwali & Naat",
            "👤 My Account & VIP Status"
        )
        if (isAdmin) {
            items.add("👑 Super Admin Panel (TARIQ)")
        }

        AlertDialog.Builder(activity)
            .setTitle("STREAMX MENU")
            .setItems(items.toTypedArray()) { _, which ->
                when (which) {
                    0 -> switchHomeMode(activity, "AUTO", "⚡ Auto (All Movies)")
                    1 -> switchHomeMode(activity, "KIDS", "🧒 Kids Mode")
                    2 -> switchHomeMode(activity, "ADULT", "🔞 18+ Adult Mode")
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
            .putBoolean(activity.getString(R.string.enable_nsfw_on_providers_key), newMode == "ADULT")
            .apply()
        Toast.makeText(activity, "Switched to $label", Toast.LENGTH_SHORT).show()
        MainActivity.reloadHomeEvent.invoke(true)
    }
}
