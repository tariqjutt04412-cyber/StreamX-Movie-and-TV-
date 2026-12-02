package com.lagradost.cloudstream3.streamx

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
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
            override fun onActivityResumed(activity: Activity) {
                if (activity.javaClass.name == "com.lagradost.cloudstream3.MainActivity") {
                    attachCollapsibleDock(activity)
                    attachHomeModeBar(activity)
                }
            }
            override fun onActivityPaused(activity: Activity) {}
            override fun onActivityStopped(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })
    }

    private fun attachHomeModeBar(activity: Activity) {
        try {
            activity.window.decorView.post {
                try {
                    val decor = activity.window.decorView as? ViewGroup ?: return@post
                    if (decor.findViewWithTag<View>("streamx_mode_bar") != null) return@post
                    val d = activity.resources.displayMetrics.density
                    val prefs = activity.getSharedPreferences("streamx_prefs", Context.MODE_PRIVATE)
                    var currentMode = prefs.getString("home_mode", "AUTO") ?: "AUTO"

                    val bar = LinearLayout(activity).apply {
                        tag = "streamx_mode_bar"
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER
                        setPadding((6 * d).toInt(), (4 * d).toInt(), (6 * d).toInt(), (4 * d).toInt())
                        background = GradientDrawable().apply {
                            setColor(Color.argb(215, 15, 23, 42))
                            setStroke((1 * d).toInt(), Color.argb(140, 96, 165, 250))
                            cornerRadius = 18 * d
                        }
                    }

                    lateinit var autoBtn: TextView
                    lateinit var kidsBtn: TextView
                    lateinit var adultBtn: TextView

                    fun refreshColors() {
                        autoBtn.background = pillBg(if (currentMode == "AUTO") Color.rgb(37, 99, 235) else Color.TRANSPARENT, d)
                        kidsBtn.background = pillBg(if (currentMode == "KIDS") Color.rgb(16, 185, 129) else Color.TRANSPARENT, d)
                        adultBtn.background = pillBg(if (currentMode == "ADULT") Color.rgb(225, 29, 72) else Color.TRANSPARENT, d)
                    }

                    fun switchMode(newMode: String, label: String) {
                        currentMode = newMode
                        prefs.edit()
                            .putString("home_mode", newMode)
                            .putBoolean("kids_mode", newMode == "KIDS")
                            .putBoolean("adult_mode", newMode == "ADULT")
                            .apply()
                        PreferenceManager.getDefaultSharedPreferences(activity).edit()
                            .putBoolean(activity.getString(R.string.enable_nsfw_on_providers_key), newMode == "ADULT")
                            .apply()
                        refreshColors()
                        Toast.makeText(activity, "Switched to $label", Toast.LENGTH_SHORT).show()
                        MainActivity.reloadHomeEvent.invoke(true)
                    }

                    autoBtn = modeChip(activity, "⚡ Auto", d) { switchMode("AUTO", "Auto (All Movies & Dramas)") }
                    kidsBtn = modeChip(activity, "🧒 Kids", d) { switchMode("KIDS", "Kids Mode") }
                    adultBtn = modeChip(activity, "🔞 18+", d) { switchMode("ADULT", "18+ Adult Mode") }

                    bar.addView(autoBtn)
                    bar.addView(kidsBtn)
                    bar.addView(adultBtn)
                    refreshColors()

                    val lp = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply {
                        gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                        topMargin = (34 * d).toInt()
                    }
                    decor.addView(bar, lp)
                } catch (_: Throwable) {}
            }
        } catch (_: Throwable) {}
    }

    private fun modeChip(activity: Activity, textStr: String, d: Float, onClick: () -> Unit): TextView {
        return TextView(activity).apply {
            text = textStr
            textSize = 11f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            isFocusable = true
            setPadding((10 * d).toInt(), (4 * d).toInt(), (10 * d).toInt(), (4 * d).toInt())
            setOnClickListener { onClick() }
        }
    }

    private fun pillBg(col: Int, d: Float) = GradientDrawable().apply {
        setColor(col)
        cornerRadius = 14 * d
    }

    private fun attachCollapsibleDock(activity: Activity) {
        try {
            activity.window.decorView.post {
                try {
                    val decor = activity.window.decorView as? ViewGroup ?: return@post
                    if (decor.findViewWithTag<View>("streamx_side_dock") != null) return@post
                    val d = activity.resources.displayMetrics.density
                    val isAdmin = activity.getSharedPreferences("streamx_prefs", Context.MODE_PRIVATE)
                        .getBoolean("is_admin", false)

                    val container = LinearLayout(activity).apply {
                        tag = "streamx_side_dock"
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                    }

                    val menuBox = LinearLayout(activity).apply {
                        orientation = LinearLayout.VERTICAL
                        visibility = View.GONE
                        setPadding((6 * d).toInt(), (6 * d).toInt(), (6 * d).toInt(), (6 * d).toInt())
                        background = GradientDrawable().apply {
                            setColor(Color.argb(235, 15, 23, 42))
                            setStroke((1 * d).toInt(), Color.rgb(96, 165, 250))
                            cornerRadius = 14 * d
                        }
                    }

                    fun makePill(label: String, bgCol: Int, onClick: () -> Unit): TextView {
                        return TextView(activity).apply {
                            text = label
                            textSize = 11f
                            setTextColor(Color.WHITE)
                            typeface = Typeface.DEFAULT_BOLD
                            isFocusable = true
                            setPadding((10 * d).toInt(), (6 * d).toInt(), (10 * d).toInt(), (6 * d).toInt())
                            background = GradientDrawable().apply {
                                setColor(bgCol)
                                cornerRadius = 10 * d
                            }
                            layoutParams = LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.WRAP_CONTENT,
                                ViewGroup.LayoutParams.WRAP_CONTENT
                            ).apply { bottomMargin = (5 * d).toInt() }
                            setOnClickListener {
                                menuBox.visibility = View.GONE
                                onClick()
                            }
                        }
                    }

                    menuBox.addView(makePill("📺 Live TV", Color.rgb(225, 29, 72)) {
                        activity.startActivity(Intent(activity, StreamXLiveTvActivity::class.java))
                    })
                    menuBox.addView(makePill("🎵 Music", Color.rgb(124, 58, 237)) {
                        activity.startActivity(Intent(activity, StreamXMusicActivity::class.java))
                    })
                    menuBox.addView(makePill("👤 Account", Color.rgb(37, 99, 235)) {
                        activity.startActivity(Intent(activity, StreamXUserDashboardActivity::class.java))
                    })
                    if (isAdmin) {
                        menuBox.addView(makePill("👑 Admin", Color.rgb(16, 185, 129)) {
                            activity.startActivity(Intent(activity, StreamXAdminActivity::class.java))
                        })
                    }

                    val edgeTab = TextView(activity).apply {
                        text = "▶"
                        textSize = 11f
                        setTextColor(Color.WHITE)
                        typeface = Typeface.DEFAULT_BOLD
                        gravity = Gravity.CENTER
                        isFocusable = true
                        setPadding((5 * d).toInt(), (14 * d).toInt(), (6 * d).toInt(), (14 * d).toInt())
                        background = GradientDrawable().apply {
                            setColor(Color.argb(180, 37, 99, 235))
                            setStroke((1 * d).toInt(), Color.argb(140, 255, 255, 255))
                            cornerRadii = floatArrayOf(0f, 0f, 12 * d, 12 * d, 12 * d, 12 * d, 0f, 0f)
                        }
                        setOnClickListener {
                            val show = menuBox.visibility != View.VISIBLE
                            menuBox.visibility = if (show) View.VISIBLE else View.GONE
                            text = if (show) "◀" else "▶"
                        }
                    }

                    container.addView(menuBox)
                    container.addView(edgeTab)

                    val lp = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply {
                        gravity = Gravity.CENTER_VERTICAL or Gravity.START
                    }
                    decor.addView(container, lp)
                } catch (_: Throwable) {}
            }
        } catch (_: Throwable) {}
    }
}
