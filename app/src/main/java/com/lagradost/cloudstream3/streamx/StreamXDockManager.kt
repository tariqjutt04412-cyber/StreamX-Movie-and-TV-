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
                    attachDock(activity)
                }
            }
            override fun onActivityPaused(activity: Activity) {}
            override fun onActivityStopped(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })
    }

    private fun attachDock(activity: Activity) {
        try {
            activity.window.decorView.post {
                try {
                    val decor = activity.window.decorView as? ViewGroup ?: return@post
                    if (decor.findViewWithTag<View>("streamx_side_dock") != null) return@post
                    val d = activity.resources.displayMetrics.density
                    val isAdmin = activity.getSharedPreferences("streamx_prefs", Context.MODE_PRIVATE)
                        .getBoolean("is_admin", false)

                    val dock = LinearLayout(activity).apply {
                        tag = "streamx_side_dock"
                        orientation = LinearLayout.VERTICAL
                    }

                    fun makePill(label: String, bgCol: Int, onClick: () -> Unit): TextView {
                        return TextView(activity).apply {
                            text = label
                            textSize = 11f
                            setTextColor(Color.WHITE)
                            typeface = Typeface.DEFAULT_BOLD
                            isFocusable = true
                            setPadding((9 * d).toInt(), (6 * d).toInt(), (9 * d).toInt(), (6 * d).toInt())
                            background = GradientDrawable().apply {
                                setColor(bgCol)
                                setStroke((1 * d).toInt(), Color.argb(140, 255, 255, 255))
                                cornerRadius = 14 * d
                            }
                            layoutParams = LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.WRAP_CONTENT,
                                ViewGroup.LayoutParams.WRAP_CONTENT
                            ).apply { bottomMargin = (6 * d).toInt() }
                            setOnClickListener { onClick() }
                        }
                    }

                    dock.addView(makePill("📺 Live TV", Color.argb(220, 229, 9, 20)) {
                        activity.startActivity(Intent(activity, StreamXLiveTvActivity::class.java))
                    })
                    dock.addView(makePill("👤 Account", Color.argb(215, 37, 99, 235)) {
                        activity.startActivity(Intent(activity, StreamXUserDashboardActivity::class.java))
                    })
                    if (isAdmin) {
                        dock.addView(makePill("👑 Admin", Color.argb(225, 22, 163, 74)) {
                            activity.startActivity(Intent(activity, StreamXAdminActivity::class.java))
                        })
                    }

                    val lp = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply {
                        gravity = Gravity.CENTER_VERTICAL or Gravity.START
                        leftMargin = (6 * d).toInt()
                    }
                    decor.addView(dock, lp)
                } catch (_: Throwable) {}
            }
        } catch (_: Throwable) {}
    }
}
