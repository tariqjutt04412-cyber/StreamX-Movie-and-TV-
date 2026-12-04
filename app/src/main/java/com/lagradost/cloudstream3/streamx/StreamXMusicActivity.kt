package com.lagradost.cloudstream3.streamx

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.inputmethod.EditorInfo
import android.widget.*
import com.lagradost.cloudstream3.APIHolder
import com.lagradost.cloudstream3.MainActivity
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.utils.AppContextUtils.loadSearchResult
import kotlinx.coroutines.*

class StreamXMusicActivity : Activity() {
    companion object {
        var pendingResult: com.lagradost.cloudstream3.SearchResponse? = null
    }


    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var searchJob: Job? = null
    private lateinit var searchBox: EditText
    private lateinit var statusTv: TextView
    private lateinit var resultsBox: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0B0E17"))
            setPadding(dp(14), dp(14), dp(14), dp(14))
        }

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val title = TextView(this).apply {
            text = "🕌 Naat, Qawwali & Songs Hub"
            textSize = 18f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#FFD54F"))
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        val closeBtn = Button(this).apply {
            text = "✕ Close"
            textSize = 12f
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = roundBox(Color.parseColor("#B71C1C"), Color.WHITE, 12)
            setOnClickListener { finish() }
        }
        top.addView(title)
        top.addView(closeBtn)
        root.addView(top)

        val searchRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) }
        }
        searchBox = EditText(this).apply {
            hint = "Search Naat, Qawwali, or Song name..."
            setHintTextColor(Color.parseColor("#90A4AE"))
            setTextColor(Color.WHITE)
            textSize = 14f
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            setPadding(dp(14), dp(10), dp(14), dp(10))
            background = roundBox(Color.parseColor("#161C2C"), Color.parseColor("#37474F"), 12)
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                    val q = text.toString().trim()
                    if (q.isNotEmpty()) runCategorySearch(q, "Custom Search")
                    true
                } else false
            }
        }
        val goBtn = Button(this).apply {
            text = "Search"
            textSize = 13f
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = roundBox(Color.parseColor("#E50914"), Color.parseColor("#FFD54F"), 12)
            layoutParams = LinearLayout.LayoutParams(-2, -2).apply { leftMargin = dp(8) }
            setOnClickListener {
                val q = searchBox.text.toString().trim()
                if (q.isNotEmpty()) runCategorySearch(q, "Custom Search")
            }
        }
        searchRow.addView(searchBox)
        searchRow.addView(goBtn)
        root.addView(searchRow)

        val chipRow = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) }
        }
        val chips = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val categories = listOf(
            Triple("🕌 Naat Sharif", "Naat Sharif Urdu", Color.parseColor("#00695C")),
            Triple("🎶 Qawwali", "Qawwali Nusrat Rahat", Color.parseColor("#4527A0")),
            Triple("🎵 Songs", "Hindi Bollywood Songs", Color.parseColor("#AD1457")),
            Triple("🌙 Islamic Bayan", "Islamic Bayan Urdu", Color.parseColor("#1565C0")),
            Triple("🎧 Urdu Ghazal", "Urdu Ghazal", Color.parseColor("#2E7D32"))
        )
        for ((label, query, col) in categories) {
            val b = Button(this).apply {
                text = label
                textSize = 13f
                isAllCaps = false
                setTextColor(Color.WHITE)
                setPadding(dp(14), dp(8), dp(14), dp(8))
                background = roundBox(col, Color.argb(140, 255, 255, 255), 14)
                layoutParams = LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(8) }
                setOnClickListener {
                    searchBox.setText(query)
                    runCategorySearch(query, label)
                }
            }
            chips.addView(b)
        }
        chipRow.addView(chips)
        root.addView(chipRow)

        statusTv = TextView(this).apply {
            text = "Tap Naat, Qawwali, or Songs above—results will appear right here."
            textSize = 13f
            setTextColor(Color.parseColor("#B0BEC5"))
            setPadding(dp(4), dp(10), dp(4), dp(8))
        }
        root.addView(statusTv)

        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(-1, 0, 1f)
        }
        resultsBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(resultsBox)
        root.addView(scroll)

        setContentView(root)
    }

    private fun runCategorySearch(query: String, label: String) {
        searchJob?.cancel()
        resultsBox.removeAllViews()
        statusTv.text = "Searching $label ($query) across active plugins..."

        searchJob = scope.launch {
            val matches = withContext(Dispatchers.IO) {
                val apis = synchronized(APIHolder.apis) { APIHolder.apis.toList() }
                    .filter { !it.supportedTypes.contains(TvType.NSFW) }
                    .sortedByDescending { if (listOf("youtube", "music", "audio", "hindi", "urdu", "desi", "multi").any { k -> it.name.lowercase().contains(k) }) 1 else 0 }

                val keywords = query.lowercase().split(" ").filter { it.length >= 3 }
                val collected = mutableListOf<SearchResponse>()

                for (api in apis) {
                    if (!isActive || collected.size >= 40) break
                    try {
                        val res = withTimeoutOrNull(4500L) { kotlinx.coroutines.withTimeoutOrNull(7000L) { api.search(query) } }.orEmpty()
                        val filtered = res.filter { item ->
                            val hay = "${item.name} ${item.apiName}".lowercase()
                            keywords.any { k -> hay.contains(k) }
                        }
                        collected.addAll(filtered)
                    } catch (_: Throwable) {}
                }
                collected.distinctBy { "${it.apiName}_${it.url}" }
            }

            resultsBox.removeAllViews()
            if (matches.isEmpty()) {
                statusTv.text = "No $label results found right now. Try another keyword in the search bar above."
                val emptyCard = TextView(this@StreamXMusicActivity).apply {
                    text = "No matching $label found in currently installed plugins.\nPlease try another search word above."
                    textSize = 14f
                    setTextColor(Color.parseColor("#CFD8DC"))
                    gravity = Gravity.CENTER
                    setPadding(dp(16), dp(24), dp(16), dp(24))
                    background = roundBox(Color.parseColor("#161C2C"), Color.parseColor("#37474F"), 14)
                }
                resultsBox.addView(emptyCard)
                return@launch
            }

            statusTv.text = "Found ${matches.size} results for $label (tap any item to play):"
            for (item in matches) {
                val row = LinearLayout(this@StreamXMusicActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(14), dp(12), dp(14), dp(12))
                    background = roundBox(Color.parseColor("#161C2C"), Color.parseColor("#263238"), 12)
                    layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) }
                    setOnClickListener {
                    pendingResult = item
                    val i = android.content.Intent(this@StreamXMusicActivity, com.lagradost.cloudstream3.MainActivity::class.java).apply {
                        putExtra("streamx_open_pending_result", true)
                        addFlags(android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP or android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    }
                    startActivity(i)
                    finish()
                }
                }
                val t1 = TextView(this@StreamXMusicActivity).apply {
                    text = "▶  ${item.name}"
                    textSize = 14.5f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(Color.WHITE)
                }
                val t2 = TextView(this@StreamXMusicActivity).apply {
                    text = "Source: ${item.apiName}"
                    textSize = 12f
                    setTextColor(Color.parseColor("#FFD54F"))
                    setPadding(0, dp(3), 0, 0)
                }
                row.addView(t1)
                row.addView(t2)
                resultsBox.addView(row)
            }
        }
    }

    private fun roundBox(fill: Int, stroke: Int, rad: Int): GradientDrawable =
        GradientDrawable().apply {
            setColor(fill)
            setStroke(dp(1), stroke)
            cornerRadius = dp(rad).toFloat()
        }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        super.onDestroy()
        scope.cancel()
    }
}
