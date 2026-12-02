package com.lagradost.cloudstream3.streamx

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.lagradost.cloudstream3.MainActivity

class StreamXMusicActivity : Activity() {
    private val bg = Color.rgb(11, 17, 32)
    private val cardBg = Color.rgb(22, 33, 58)
    private val inputBg = Color.rgb(15, 23, 42)
    private val borderCol = Color.rgb(59, 82, 128)
    private val goldCol = Color.rgb(250, 204, 21)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = bg
        window.navigationBarColor = bg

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
            text = "🎵 STREAMX MUSIC, QAWWALI & NAAT"
            textSize = 17f
            setTextColor(goldCol)
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        val closeBtn = pillBtn("✕ Back", cardBg) { finish() }
        closeBtn.layoutParams = LinearLayout.LayoutParams(-2, -2)
        top.addView(title)
        top.addView(closeBtn)
        root.addView(top, matchWrap())

        val sub = TextView(this).apply {
            text = "کسی بھی کیٹیگری یا گانے پر کلک کریں—تمام فعال لنکس سے گانے، قوالیاں اور نعتیں چلائیں یا فون میں ڈاؤن لوڈ کریں۔"
            textSize = 13f
            setTextColor(Color.rgb(203, 213, 225))
            setPadding(0, 0, 0, dp(10))
        }
        root.addView(sub)

        val searchBox = EditText(this).apply {
            hint = "🔍 گانا، قوالی، نعت یا سنگر کا نام لکھیں..."
            setHintTextColor(Color.rgb(148, 163, 184))
            setTextColor(Color.WHITE)
            textSize = 14f
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = roundBox(inputBg, borderCol, 14)
        }
        root.addView(searchBox, matchWrap())
        root.addView(pillBtn("▶ Search & Download Audio/Video", Color.rgb(225, 29, 72)) {
            val q = searchBox.text.toString().trim().ifBlank { "Hindi Songs" }
            openSearch(q)
        }, matchWrap())

        val scroll = ScrollView(this).apply { isFillViewport = true }
        val grid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        val presets = listOf(
            Triple("🎶 Bollywood & Hindi Hit Songs", "Latest Hindi Songs Video", Color.rgb(37, 99, 235)),
            Triple("🕌 Heart Touching Naat Sharif", "Best Urdu Naat Sharif", Color.rgb(16, 185, 129)),
            Triple("🎤 Nusrat & Rahat Qawwali", "Best Sufi Qawwali", Color.rgb(124, 58, 237)),
            Triple("💃 Punjabi & Desi Bhangra Hits", "Latest Punjabi Songs", Color.rgb(217, 119, 6)),
            Triple("🌙 Sad Ghazals & Classic Urdu", "Best Urdu Ghazals", Color.rgb(14, 116, 144)),
            Triple("🎧 Coke Studio & Pakistani Music", "Coke Studio Pakistan Songs", Color.rgb(190, 24, 93))
        )

        for ((label, query, col) in presets) {
            grid.addView(pillBtn(label, col) { openSearch(query) }, matchWrap())
        }

        scroll.addView(grid)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
    }

    private fun openSearch(query: String) {
        val i = Intent(this, MainActivity::class.java).apply {
            action = Intent.ACTION_SEARCH
            putExtra("query", query)
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        startActivity(i)
        finish()
    }

    private fun roundBox(fill: Int, stroke: Int, rad: Int) = GradientDrawable().apply {
        setColor(fill); setStroke(dp(1), stroke); cornerRadius = dp(rad).toFloat()
    }
    private fun pillBtn(t: String, col: Int, onClick: () -> Unit) = Button(this).apply {
        text = t; textSize = 14f; isAllCaps = false; typeface = Typeface.DEFAULT_BOLD; setTextColor(Color.WHITE)
        background = roundBox(col, Color.argb(120, 255, 255, 255), 14)
        setPadding(dp(14), dp(13), dp(14), dp(13)); setOnClickListener { onClick() }
    }
    private fun matchWrap() = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) }
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
