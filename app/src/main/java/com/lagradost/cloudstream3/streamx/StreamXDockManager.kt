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
import com.lagradost.cloudstream3.APIHolder
import com.lagradost.cloudstream3.CloudStreamApp
import com.lagradost.cloudstream3.utils.DataStoreHelper
import com.lagradost.cloudstream3.MainActivity
import com.lagradost.cloudstream3.R
import com.lagradost.cloudstream3.TvType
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
                try {
                    val decor = activity.window.decorView as? ViewGroup
                    decor?.findViewWithTag<View>("streamx_side_dock")?.visibility = View.GONE
                    decor?.findViewWithTag<View>("streamx_mode_bar")?.visibility = View.GONE
                    decor?.findViewWithTag<View>("streamx_livetv2_btn")?.visibility = View.GONE
                    decor?.findViewWithTag<View>("streamx_18plus_slot_btn")?.visibility = View.GONE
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
        val familyMode = prefs.getBoolean("family_mode", true)
        PreferenceManager.getDefaultSharedPreferences(context).edit()
            .putBoolean(context.getString(R.string.enable_nsfw_on_providers_key), !familyMode)
            .apply()
        vm.loadAndCancel("Random", forceReload = true, fromUI = false)
    }

    fun getCurrentModeLabel(context: Context): String {
        val prefs = context.getSharedPreferences("streamx_prefs", Context.MODE_PRIVATE)
        val mode = prefs.getString("home_mode", "AUTO") ?: "AUTO"
        return when (mode) {
            "ADULT" -> "🔓 Adult Section"
            "LIVE_PLUGIN" -> {
                val activeApi = CloudStreamApp.getKey<String>("home_api_used") ?: "Live TV"
                "📡 $activeApi"
            }
            else -> "⚡ Auto (Movies & Dramas)"
        }
    }

    fun showHomeHubMenu(activity: Activity) {
        val prefs = activity.getSharedPreferences("streamx_prefs", Context.MODE_PRIVATE)
        val isAdmin = prefs.getBoolean("is_admin", false)
        val familyMode = prefs.getBoolean("family_mode", true)

        val labelAuto = "⚡ Auto (All Movies & Dramas)"
        val labelAction = "🔥 Action & Thriller"
        val labelRomance = "❤️ Romance & Drama"
        val labelComedy = "😂 Comedy & Punjabi"
        val labelPakistani = "🇵🇰 Pakistani Dramas"
        val labelHorror = "👻 Horror & Mystery"
        val labelKids = "🧸 Cartoons & Anime"
        val labelMusic = "🎵 Music & Songs"
        val labelSports = "🏏 Sports & Highlights"
        val labelLive = "📺 Live TV (IPTV Channels)"
        val labelLivePlugins = "📡 Live TV 2 (Plugins)"
        val labelFamilyToggle = if (familyMode) "👨‍👩‍👧‍👦 Family Mode: ON" else "🔓 Family Mode: OFF"
        val labelAdultSection = "🔞 Open Adult Section"
        val labelAccount = "👤 My Account & VIP Status"
        val labelAdmin = "👑 Super Admin Panel (TARIQ)"

        val items = mutableListOf(
            labelAuto,
            labelAction,
            labelRomance,
            labelComedy,
            labelPakistani,
            labelHorror,
            labelKids,
            labelMusic,
            labelSports,
            labelLive,
            labelLivePlugins,
            labelFamilyToggle
        )
        if (!familyMode) {
            items.add(labelAdultSection)
        }
        items.add(labelAccount)
        if (isAdmin) {
            items.add(labelAdmin)
        }

        AlertDialog.Builder(activity)
            .setTitle("STREAMX HUB")
            .setItems(items.toTypedArray()) { _, which ->
                when (items[which]) {
                    labelAuto -> switchHomeMode(activity, "AUTO", labelAuto, "Random")
                labelAction -> switchHomeMode(activity, "ACTION", labelAction, "Random")
                labelRomance -> {
                    val isFam = activity.getSharedPreferences("streamx_prefs", Context.MODE_PRIVATE).getBoolean("family_mode", true)
                    if (isFam) {
                        Toast.makeText(activity, "🔒 Romance & 18+ locked! Turn OFF Family Mode with PIN first.", Toast.LENGTH_LONG).show()
                    } else {
                        switchHomeMode(activity, "ROMANCE", labelRomance, "Random")
                    }
                }
                labelComedy -> switchHomeMode(activity, "COMEDY", labelComedy, "Random")
                labelPakistani -> switchHomeMode(activity, "PAKISTANI", labelPakistani, "Random")
                labelHorror -> switchHomeMode(activity, "HORROR", labelHorror, "Random")
                labelKids -> switchHomeMode(activity, "KIDS", labelKids, "Random")
                labelMusic -> switchHomeMode(activity, "MUSIC", labelMusic, "Random")
                labelSports -> switchHomeMode(activity, "SPORTS", labelSports, "Random")
                    labelLive -> activity.startActivity(Intent(activity, StreamXLiveTvActivity::class.java))
                    labelLivePlugins -> {
                    val countries = arrayOf("🇵🇰 Pakistan Channels", "🇮🇳 India Channels", "🏏 Live Sports", "📰 News Channels", "🌍 All Countries")
                    val codes = arrayOf("PK", "IN", "SPORTS", "NEWS", "ALL")
                    android.app.AlertDialog.Builder(activity)
                        .setTitle("📡 Select Country for Live TV")
                        .setItems(countries) { _, idx ->
                            activity.getSharedPreferences("streamx_prefs", Context.MODE_PRIVATE).edit()
                                .putString("live_plugin_country", codes[idx])
                                .apply()
                            switchHomeMode(activity, "LIVE_PLUGIN", countries[idx], "Random")
                        }
                        .show()
                }
                    labelFamilyToggle -> {
                        if (familyMode) {
                            promptFamilyModeOffWithPin(activity)
                        } else {
                            setFamilyMode(activity, true)
                            switchHomeMode(activity, "AUTO", "👨‍👩‍👧‍👦 Family Mode: ON", "Random")
                        }
                    }
                    labelAdultSection -> switchHomeMode(activity, "ADULT", "🔓 Adult Section", "Random")
                    labelAccount -> activity.startActivity(Intent(activity, StreamXUserDashboardActivity::class.java))
                    labelAdmin -> if (isAdmin) activity.startActivity(Intent(activity, StreamXAdminActivity::class.java))
                }
            }
            .show()
    }

    private fun showLiveTvPluginsDialog(activity: Activity) {
        try {
            val liveApis = APIHolder.apis.filter { api ->
                !api.supportedTypes.contains(TvType.NSFW) && (
                    api.supportedTypes.contains(TvType.Live) ||
                    api.name.contains("tv", ignoreCase = true) ||
                    api.name.contains("live", ignoreCase = true) ||
                    api.name.contains("iptv", ignoreCase = true) ||
                    api.name.contains("channel", ignoreCase = true) ||
                    api.name.contains("pakistan", ignoreCase = true) ||
                    api.name.contains("sports", ignoreCase = true)
                )
            }.sortedByDescending { api ->
                val n = api.name.lowercase()
                when {
                    n.contains("pakistan") || n.contains("pk") || n.contains("urdu") -> 100
                    n.contains("hindi") || n.contains("india") -> 85
                    n.contains("live") || n.contains("tv") -> 60
                    else -> 20
                }
            }

            if (liveApis.isEmpty()) {
                Toast.makeText(activity, "کوئی لائیو ٹی وی پلگ ان انسٹال نہیں ملا، سیٹنگز سے چیک کریں۔", Toast.LENGTH_SHORT).show()
                return
            }

            val names = liveApis.map { "📺 ${it.name} (${it.lang.uppercase()})" }.toTypedArray()
            AlertDialog.Builder(activity)
                .setTitle("📡 Live TV 2 (Plugins)")
                .setItems(names) { _, which ->
                    val chosen = liveApis[which]
                    CloudStreamApp.setKey("home_api_used", chosen.name)
                    switchHomeMode(activity, "LIVE_PLUGIN", "📡 ${chosen.name}", chosen.name)
                }
                .setNegativeButton("بند کریں", null)
                .show()
        } catch (_: Throwable) {}
    }

    private fun setFamilyMode(activity: Activity, enabled: Boolean) {
        val prefs = activity.getSharedPreferences("streamx_prefs", Context.MODE_PRIVATE)
        prefs.edit()
            .putBoolean("family_mode", enabled)
            .putBoolean("allow18Plus", !enabled)
            .apply()
        try {
            PreferenceManager.getDefaultSharedPreferences(activity).edit()
                .putBoolean("nsfw", !enabled)
                .putBoolean("enable_nsfw", !enabled)
                .putBoolean(activity.getString(R.string.enable_nsfw_on_providers_key), !enabled)
                .apply()
        } catch (_: Throwable) {}
    }

    private fun promptFamilyModeOffWithPin(activity: Activity) {
        val prefs = activity.getSharedPreferences("streamx_prefs", Context.MODE_PRIVATE)
        val savedPin = prefs.getString("adult_pin", "") ?: ""
        if (savedPin.length != 4) {
            AlertDialog.Builder(activity)
                .setTitle("🔐 Family Mode PIN")
                .setMessage("Family Mode آف کرنے کے لیے پہلے 'My Account & VIP Status' میں جا کر اپنا 4 ہندسوں کا PIN سیٹ کریں۔")
                .setPositiveButton("PIN سیٹ کریں") { _, _ ->
                    activity.startActivity(Intent(activity, StreamXUserDashboardActivity::class.java))
                }
                .setNegativeButton("بند کریں", null)
                .show()
            return
        }

        val input = android.widget.EditText(activity).apply {
            hint = "4-Digit PIN درج کریں"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD
            filters = arrayOf(android.text.InputFilter.LengthFilter(4))
            gravity = android.view.Gravity.CENTER
            textSize = 20f
            setPadding(40, 36, 40, 36)
        }

        AlertDialog.Builder(activity)
            .setTitle("🔓 Family Mode OFF کریں")
            .setMessage("اپنا 4 ہندسوں کا PIN درج کریں:")
            .setView(input)
            .setPositiveButton("تصدیق کریں") { _, _ ->
                val entered = input.text?.toString()?.trim() ?: ""
                if (entered == savedPin) {
                    setFamilyMode(activity, false)
                    Toast.makeText(activity, "Family Mode: OFF — اب STREAMX HUB میں سیکشن دستیاب ہے", Toast.LENGTH_SHORT).show()
                    showHomeHubMenu(activity)
                } else {
                    Toast.makeText(activity, "❌ غلط PIN درج کیا گیا", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("کینسل", null)
            .show()
    }

    private fun switchHomeMode(activity: Activity, newMode: String, label: String, apiTarget: String) {
        activity.getSharedPreferences("streamx_prefs", Context.MODE_PRIVATE).edit()
            .putString("home_mode", newMode)
            .putBoolean("adult_mode", newMode == "ADULT")
            .apply()
        DataStoreHelper.currentHomePage = apiTarget
        Toast.makeText(activity, "Switched to $label", Toast.LENGTH_SHORT).show()
        MainActivity.reloadHomeEvent.invoke(true)
    }
}
