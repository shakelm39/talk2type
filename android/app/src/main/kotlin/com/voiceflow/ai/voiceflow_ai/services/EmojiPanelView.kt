package com.voiceflow.ai.voiceflow_ai.services

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.emoji2.text.DefaultEmojiCompatConfig
import androidx.emoji2.text.EmojiCompat
import androidx.emoji2.widget.EmojiTextView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.voiceflow.ai.voiceflow_ai.R
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors

/**
 * Lazy-loaded Gboard-style Emoji, Bangla Fun ("মজার"), and Emoticon panel.
 * Uses RecyclerView for fast scrolling and EmojiCompat (androidx.emoji2) for rendering.
 */
@SuppressLint("ViewConstructor")
class EmojiPanelView(
    ctx: Context,
    private val listener: Listener
) : LinearLayout(ctx) {

    interface Listener {
        fun onEmojiSelected(text: String)
        fun onCloseEmojiPanel()
        fun onBackspaceDown()
        fun onBackspaceUp()
        fun onSearchRequested()
    }

    companion object {
        private const val PREFS_NAME = "FlutterSharedPreferences"
        private const val KEY_RECENT_EMOJIS = "flutter.vf_kb_recent_emojis"
        private const val MAX_RECENTS = 32

        @Volatile
        private var emojiCompatInitialized = false

        fun ensureEmojiCompat(context: Context) {
            if (emojiCompatInitialized) return
            emojiCompatInitialized = true
            try {
                if (!EmojiCompat.isConfigured()) {
                    val config = DefaultEmojiCompatConfig.create(context.applicationContext)
                    if (config != null) {
                        EmojiCompat.init(config)
                    }
                }
            } catch (_: Throwable) {
                // Fallback gracefully to system emoji rendering
            }
        }
    }

    private enum class PanelMode { EMOJI, FUN, EMOTICON }

    private data class CategoryTab(val id: String, val label: String, val isFun: Boolean = false)

    private val tabs = listOf(
        CategoryTab("recent", "🕒"),
        CategoryTab("fun", "মজার", isFun = true),
        CategoryTab("smileys", "😀"),
        CategoryTab("people", "👋"),
        CategoryTab("animals", "🐶"),
        CategoryTab("food", "🍔"),
        CategoryTab("activities", "⚽"),
        CategoryTab("travel", "🚗"),
        CategoryTab("objects", "💡"),
        CategoryTab("symbols", "❤️"),
        CategoryTab("flags", "🇧🇩")
    )

    private val mainHandler = Handler(Looper.getMainLooper())
    private val loaderExecutor = Executors.newSingleThreadExecutor()

    private var dataLoaded = false
    private var dataLoading = false
    private val categoryMap = mutableMapOf<String, List<String>>()
    private var funCombos: List<String> = emptyList()
    private var emoticons: List<String> = emptyList()
    private var keywordMap: Map<String, List<String>> = emptyMap()
    private val recentEmojis = mutableListOf<String>()

    private var activeTabId: String = "smileys"
    private var activeMode: PanelMode = PanelMode.EMOJI
    private var currentTheme: ResolvedKeyboardTheme? = null

    // Views
    private var searchPill: LinearLayout? = null
    private var searchIcon: ImageView? = null
    private var searchHintTv: TextView? = null
    private var tabsScroll: HorizontalScrollView? = null
    private val tabViews = mutableMapOf<String, TextView>()
    private var emoticonHeaderTv: TextView? = null
    private var recyclerView: RecyclerView? = null
    private val gridAdapter = GridAdapter()

    // Bottom bar views
    private var abcBtn: TextView? = null
    private var emojiModeBtn: FrameLayout? = null
    private var emojiModeIcon: ImageView? = null
    private var emoticonModeBtn: FrameLayout? = null
    private var emoticonModeIcon: ImageView? = null
    private var backspaceBtn: FrameLayout? = null
    private var backspaceIcon: ImageView? = null

    // Inline search results strip
    private var searchResultsRv: RecyclerView? = null
    private val searchStripAdapter = SearchStripAdapter()

    init {
        ensureEmojiCompat(ctx)
        orientation = VERTICAL
        layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, dpToPx(268))
        loadRecentsFromPrefs()
        if (recentEmojis.isNotEmpty()) {
            activeTabId = "recent"
        }
        buildUi(ctx)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun buildUi(ctx: Context) {
        // 1. Search Box Pill
        val searchBox = LinearLayout(ctx).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dpToPx(12), 0, dpToPx(12), 0)
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, dpToPx(36)).apply {
                topMargin = dpToPx(2)
                bottomMargin = dpToPx(4)
                marginStart = dpToPx(4)
                marginEnd = dpToPx(4)
            }
            setOnClickListener { listener.onSearchRequested() }
        }
        val sIcon = ImageView(ctx).apply {
            setImageResource(R.drawable.ic_search)
            layoutParams = LayoutParams(dpToPx(18), dpToPx(18)).apply {
                marginEnd = dpToPx(8)
            }
        }
        searchIcon = sIcon
        searchBox.addView(sIcon)

        val sTv = TextView(ctx).apply {
            text = "ইমোজি খুঁজুন (হাসি, love...)"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        }
        searchHintTv = sTv
        searchBox.addView(sTv)
        searchPill = searchBox
        addView(searchBox)

        // 2. Category Tabs Bar
        val tScroll = HorizontalScrollView(ctx).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, dpToPx(34)).apply {
                bottomMargin = dpToPx(2)
            }
        }
        val tabRow = LinearLayout(ctx).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        for (tab in tabs) {
            val tv = TextView(ctx).apply {
                text = tab.label
                gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_SP, if (tab.isFun) 12.5f else 17f)
                typeface = if (tab.isFun) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                setPadding(dpToPx(if (tab.isFun) 10 else 8), 0, dpToPx(if (tab.isFun) 10 else 8), 0)
                layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, dpToPx(30)).apply {
                    marginEnd = dpToPx(2)
                }
                setOnClickListener {
                    selectTab(tab.id)
                }
            }
            tabViews[tab.id] = tv
            tabRow.addView(tv)
        }
        tScroll.addView(tabRow)
        tabsScroll = tScroll
        addView(tScroll)

        // Emoticon mode subtitle (shown instead of emoji category tabs when in Emoticon mode)
        val emoHeader = TextView(ctx).apply {
            text = "ইমোটিকন (Text Faces)"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dpToPx(10), 0, dpToPx(10), 0)
            visibility = View.GONE
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, dpToPx(34)).apply {
                bottomMargin = dpToPx(2)
            }
        }
        emoticonHeaderTv = emoHeader
        addView(emoHeader)

        // 3. Lazy-loaded RecyclerView Grid
        val rv = RecyclerView(ctx).apply {
            setHasFixedSize(true)
            itemAnimator = null
            layoutManager = GridLayoutManager(ctx, 8)
            adapter = gridAdapter
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f)
        }
        recyclerView = rv
        addView(rv)

        // 4. Bottom Row: [ABC] [emoji] [emoticon] ... [backspace]
        val bottom = LinearLayout(ctx).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, dpToPx(44)).apply {
                topMargin = dpToPx(2)
            }
        }

        val abc = TextView(ctx).apply {
            text = "ABC"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            contentDescription = "কিবোর্ডে ফিরে যান"
            layoutParams = LayoutParams(dpToPx(56), dpToPx(38)).apply {
                marginEnd = dpToPx(6)
            }
            setOnClickListener { listener.onCloseEmojiPanel() }
        }
        abcBtn = abc
        bottom.addView(abc)

        val eBtn = FrameLayout(ctx).apply {
            layoutParams = LayoutParams(dpToPx(44), dpToPx(38)).apply {
                marginEnd = dpToPx(6)
            }
            contentDescription = "ইমোজি"
            setOnClickListener {
                activeMode = if (activeTabId == "fun") PanelMode.FUN else PanelMode.EMOJI
                refreshModeAndGrid()
            }
        }
        val eIv = ImageView(ctx).apply {
            setImageResource(R.drawable.ic_emoji)
            layoutParams = FrameLayout.LayoutParams(dpToPx(20), dpToPx(20), Gravity.CENTER)
        }
        eBtn.addView(eIv)
        emojiModeBtn = eBtn
        emojiModeIcon = eIv
        bottom.addView(eBtn)

        val kBtn = FrameLayout(ctx).apply {
            layoutParams = LayoutParams(dpToPx(44), dpToPx(38)).apply {
                marginEnd = dpToPx(6)
            }
            contentDescription = "ইমোটিকন"
            setOnClickListener {
                activeMode = PanelMode.EMOTICON
                refreshModeAndGrid()
            }
        }
        val kIv = ImageView(ctx).apply {
            setImageResource(R.drawable.ic_emoticon)
            layoutParams = FrameLayout.LayoutParams(dpToPx(20), dpToPx(20), Gravity.CENTER)
        }
        kBtn.addView(kIv)
        emoticonModeBtn = kBtn
        emoticonModeIcon = kIv
        bottom.addView(kBtn)

        // Spacer
        bottom.addView(View(ctx).apply {
            layoutParams = LayoutParams(0, LayoutParams.MATCH_PARENT, 1f)
        })

        val bsBtn = FrameLayout(ctx).apply {
            layoutParams = LayoutParams(dpToPx(52), dpToPx(38))
            contentDescription = "মুছুন"
            setOnTouchListener { _, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        isPressed = true
                        listener.onBackspaceDown()
                        true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        isPressed = false
                        listener.onBackspaceUp()
                        true
                    }
                    else -> false
                }
            }
        }
        val bsIv = ImageView(ctx).apply {
            setImageResource(R.drawable.ic_backspace)
            layoutParams = FrameLayout.LayoutParams(dpToPx(20), dpToPx(20), Gravity.CENTER)
        }
        bsBtn.addView(bsIv)
        backspaceBtn = bsBtn
        backspaceIcon = bsIv
        bottom.addView(bsBtn)

        addView(bottom)
    }

    fun onPanelOpened() {
        if (!dataLoaded && !dataLoading) {
            loadAssetsAsync()
        } else {
            refreshModeAndGrid()
        }
    }

    private fun loadAssetsAsync() {
        dataLoading = true
        val appCtx = context.applicationContext
        loaderExecutor.execute {
            val loadedCats = mutableMapOf<String, List<String>>()
            var loadedEmoticons = emptyList<String>()
            val loadedKeywords = mutableMapOf<String, List<String>>()
            var loadedFun = emptyList<String>()

            try {
                val emojiStr = appCtx.assets.open("emojis.json").bufferedReader().use { it.readText() }
                val root = JSONObject(emojiStr)

                val catsObj = root.optJSONObject("categories")
                if (catsObj != null) {
                    val keys = catsObj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val arr = catsObj.optJSONArray(k) ?: continue
                        val list = ArrayList<String>(arr.length())
                        for (i in 0 until arr.length()) {
                            val item = arr.optString(i)
                            if (item.isNotEmpty()) list.add(item)
                        }
                        loadedCats[k] = list
                    }
                }

                val emoArr = root.optJSONArray("emoticons")
                if (emoArr != null) {
                    val list = ArrayList<String>(emoArr.length())
                    for (i in 0 until emoArr.length()) {
                        val item = emoArr.optString(i)
                        if (item.isNotEmpty()) list.add(item)
                    }
                    loadedEmoticons = list
                }

                val kwObj = root.optJSONObject("keywords")
                if (kwObj != null) {
                    val keys = kwObj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val arr = kwObj.optJSONArray(k) ?: continue
                        val list = ArrayList<String>(arr.length())
                        for (i in 0 until arr.length()) {
                            val item = arr.optString(i)
                            if (item.isNotEmpty()) list.add(item)
                        }
                        loadedKeywords[k.lowercase()] = list
                    }
                }
            } catch (_: Exception) {}

            try {
                val funStr = appCtx.assets.open("bangla_fun_combos.json").bufferedReader().use { it.readText() }
                val funArr = JSONArray(funStr)
                val list = ArrayList<String>(funArr.length())
                for (i in 0 until funArr.length()) {
                    val item = funArr.optString(i)
                    if (item.isNotEmpty()) list.add(item)
                }
                loadedFun = list
            } catch (_: Exception) {}

            mainHandler.post {
                categoryMap.clear()
                categoryMap.putAll(loadedCats)
                emoticons = loadedEmoticons
                keywordMap = loadedKeywords
                funCombos = loadedFun
                dataLoaded = true
                dataLoading = false
                refreshModeAndGrid()
            }
        }
    }

    private fun selectTab(tabId: String) {
        activeTabId = tabId
        activeMode = if (tabId == "fun") PanelMode.FUN else PanelMode.EMOJI
        refreshModeAndGrid()
    }

    private fun refreshModeAndGrid() {
        val rv = recyclerView ?: return
        when (activeMode) {
            PanelMode.EMOTICON -> {
                tabsScroll?.visibility = View.GONE
                emoticonHeaderTv?.visibility = View.VISIBLE
                (rv.layoutManager as? GridLayoutManager)?.spanCount = 3
                gridAdapter.updateItems(emoticons, PanelMode.EMOTICON)
            }
            PanelMode.FUN -> {
                tabsScroll?.visibility = View.VISIBLE
                emoticonHeaderTv?.visibility = View.GONE
                (rv.layoutManager as? GridLayoutManager)?.spanCount = 2
                gridAdapter.updateItems(funCombos, PanelMode.FUN)
            }
            PanelMode.EMOJI -> {
                tabsScroll?.visibility = View.VISIBLE
                emoticonHeaderTv?.visibility = View.GONE
                (rv.layoutManager as? GridLayoutManager)?.spanCount = 8
                val items = if (activeTabId == "recent") {
                    if (recentEmojis.isNotEmpty()) recentEmojis.toList() else (categoryMap["smileys"] ?: emptyList())
                } else {
                    categoryMap[activeTabId] ?: emptyList()
                }
                gridAdapter.updateItems(items, PanelMode.EMOJI)
            }
        }
        rv.scrollToPosition(0)
        updateTabAndBottomHighlights()
    }

    fun applyTheme(theme: ResolvedKeyboardTheme) {
        currentTheme = theme
        val spec = theme.spec

        searchPill?.background = GradientDrawable().apply {
            setColor(spec.specialKeyColor)
            cornerRadius = dpToPx(18).toFloat()
            if (theme.keyBorders) setStroke(dpToPx(1), spec.keyBorderColor)
        }
        searchIcon?.setColorFilter(spec.hintTextColor)
        searchHintTv?.setTextColor(spec.hintTextColor)
        emoticonHeaderTv?.setTextColor(spec.keyTextColor)

        val radius = dpToPx(8).toFloat()
        val shadowPx = dpToPx(2)
        val borderPx = dpToPx(1)
        abcBtn?.background = KeyboardThemeConfig.createKeyDrawable(theme, isSpecial = true, isAccent = false, isSpaceBar = false, radius, shadowPx, borderPx)
        abcBtn?.setTextColor(spec.specialKeyTextColor)

        backspaceBtn?.background = KeyboardThemeConfig.createKeyDrawable(theme, isSpecial = true, isAccent = false, isSpaceBar = false, radius, shadowPx, borderPx)
        backspaceIcon?.setColorFilter(spec.specialKeyTextColor)

        updateTabAndBottomHighlights()
        gridAdapter.notifyDataSetChanged()
        searchStripAdapter.notifyDataSetChanged()
    }

    private fun updateTabAndBottomHighlights() {
        val theme = currentTheme ?: return
        val spec = theme.spec
        val radius = dpToPx(8).toFloat()

        for ((id, tv) in tabViews) {
            val selected = (activeMode != PanelMode.EMOTICON && id == activeTabId)
            if (selected) {
                tv.setTextColor(Color.WHITE)
                tv.background = GradientDrawable().apply {
                    setColor(spec.accentColor)
                    cornerRadius = dpToPx(14).toFloat()
                }
            } else {
                tv.setTextColor(spec.keyTextColor)
                tv.background = null
            }
        }

        val isEmojiActive = activeMode != PanelMode.EMOTICON
        emojiModeBtn?.background = if (isEmojiActive) {
            GradientDrawable().apply {
                setColor(spec.accentColor)
                cornerRadius = radius
            }
        } else {
            KeyboardThemeConfig.createKeyDrawable(theme, isSpecial = true, isAccent = false, isSpaceBar = false, radius, dpToPx(2), dpToPx(1))
        }
        emojiModeIcon?.setColorFilter(if (isEmojiActive) Color.WHITE else spec.specialKeyTextColor)

        val isEmoticonActive = activeMode == PanelMode.EMOTICON
        emoticonModeBtn?.background = if (isEmoticonActive) {
            GradientDrawable().apply {
                setColor(spec.accentColor)
                cornerRadius = radius
            }
        } else {
            KeyboardThemeConfig.createKeyDrawable(theme, isSpecial = true, isAccent = false, isSpaceBar = false, radius, dpToPx(2), dpToPx(1))
        }
        emoticonModeIcon?.setColorFilter(if (isEmoticonActive) Color.WHITE else spec.specialKeyTextColor)
    }

    // =========================================================================
    // RECENT EMOJIS PERSISTENCE
    // =========================================================================

    private fun loadRecentsFromPrefs() {
        try {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val raw = prefs.getString(KEY_RECENT_EMOJIS, null) ?: return
            val arr = JSONArray(raw)
            recentEmojis.clear()
            for (i in 0 until arr.length()) {
                val e = arr.optString(i)
                if (e.isNotEmpty()) recentEmojis.add(e)
            }
        } catch (_: Exception) {}
    }

    fun recordRecentEmoji(emoji: String) {
        recentEmojis.remove(emoji)
        recentEmojis.add(0, emoji)
        while (recentEmojis.size > MAX_RECENTS) {
            recentEmojis.removeAt(recentEmojis.size - 1)
        }
        try {
            val arr = JSONArray()
            for (e in recentEmojis) arr.put(e)
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_RECENT_EMOJIS, arr.toString())
                .apply()
        } catch (_: Exception) {}
    }

    // =========================================================================
    // INLINE EMOJI SEARCH STRIP
    // =========================================================================

    fun createSearchResultsStrip(ctx: Context, onPick: (String) -> Unit): View {
        searchStripAdapter.onPick = onPick
        val rv = RecyclerView(ctx).apply {
            layoutManager = LinearLayoutManager(ctx, LinearLayoutManager.HORIZONTAL, false)
            adapter = searchStripAdapter
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, dpToPx(44)).apply {
                bottomMargin = dpToPx(4)
            }
        }
        searchResultsRv = rv
        return rv
    }

    fun filterSearchResults(rawQuery: String, banglaQuery: String) {
        if (!dataLoaded && !dataLoading) {
            loadAssetsAsync()
        }
        val q1 = rawQuery.trim().lowercase()
        val q2 = banglaQuery.trim().lowercase()

        if (q1.isEmpty() && q2.isEmpty()) {
            val defaults = if (recentEmojis.isNotEmpty()) {
                recentEmojis.take(20)
            } else {
                (categoryMap["smileys"] ?: emptyList()).take(20)
            }
            searchStripAdapter.update(defaults)
            return
        }

        val matches = LinkedHashSet<String>()
        for ((kw, emojis) in keywordMap) {
            if ((q1.isNotEmpty() && kw.contains(q1)) || (q2.isNotEmpty() && kw.contains(q2))) {
                matches.addAll(emojis)
            }
        }
        // Also search Bangla fun combos if query matches
        for (combo in funCombos) {
            if ((q1.isNotEmpty() && combo.lowercase().contains(q1)) ||
                (q2.isNotEmpty() && combo.lowercase().contains(q2))) {
                matches.add(combo)
            }
        }
        if (matches.isEmpty() && q1.isNotEmpty()) {
            // Broaden match to recent or popular smileys if nothing exact matched yet
            matches.addAll(listOf("😂", "❤️", "🙏", "🔥", "🥰", "👍", "😊", "🎉"))
        }
        searchStripAdapter.update(matches.toList())
    }

    // =========================================================================
    // ADAPTERS
    // =========================================================================

    private inner class GridAdapter : RecyclerView.Adapter<GridAdapter.VH>() {
        private var items: List<String> = emptyList()
        private var mode: PanelMode = PanelMode.EMOJI

        fun updateItems(newItems: List<String>, newMode: PanelMode) {
            items = newItems
            mode = newMode
            notifyDataSetChanged()
        }

        inner class VH(val tv: EmojiTextView) : RecyclerView.ViewHolder(tv)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val tv = EmojiTextView(parent.context).apply {
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
            return VH(tv)
        }

        override fun getItemCount(): Int = items.size

        override fun onBindViewHolder(holder: VH, position: Int) {
            val value = items[position]
            val tv = holder.tv
            val spec = currentTheme?.spec

            tv.text = value
            when (mode) {
                PanelMode.EMOJI -> {
                    tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f)
                    tv.setTextColor(spec?.keyTextColor ?: Color.WHITE)
                    tv.background = null
                    tv.setPadding(0, 0, 0, 0)
                    tv.layoutParams = RecyclerView.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        dpToPx(42)
                    )
                }
                PanelMode.FUN -> {
                    tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                    tv.typeface = Typeface.DEFAULT_BOLD
                    tv.setTextColor(spec?.keyTextColor ?: Color.WHITE)
                    val bg = spec?.specialKeyColor ?: Color.parseColor("#23252A")
                    val pressed = spec?.specialKeyPressedColor ?: Color.parseColor("#33363D")
                    val border = spec?.keyBorderColor ?: Color.parseColor("#42454D")
                    tv.background = KeyboardThemeConfig.createPillDrawable(
                        bg, pressed, dpToPx(10).toFloat(), strokeColor = border, strokePx = dpToPx(1)
                    )
                    tv.setPadding(dpToPx(8), dpToPx(6), dpToPx(8), dpToPx(6))
                    tv.layoutParams = RecyclerView.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        dpToPx(42)
                    ).apply {
                        setMargins(dpToPx(3), dpToPx(3), dpToPx(3), dpToPx(3))
                    }
                }
                PanelMode.EMOTICON -> {
                    tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                    tv.typeface = Typeface.DEFAULT
                    tv.setTextColor(spec?.keyTextColor ?: Color.WHITE)
                    val bg = spec?.specialKeyColor ?: Color.parseColor("#23252A")
                    val pressed = spec?.specialKeyPressedColor ?: Color.parseColor("#33363D")
                    tv.background = KeyboardThemeConfig.createPillDrawable(
                        bg, pressed, dpToPx(8).toFloat()
                    )
                    tv.setPadding(dpToPx(4), dpToPx(4), dpToPx(4), dpToPx(4))
                    tv.layoutParams = RecyclerView.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        dpToPx(40)
                    ).apply {
                        setMargins(dpToPx(3), dpToPx(3), dpToPx(3), dpToPx(3))
                    }
                }
            }

            tv.setOnClickListener {
                if (mode == PanelMode.EMOJI) {
                    recordRecentEmoji(value)
                }
                listener.onEmojiSelected(value)
            }
        }
    }

    private inner class SearchStripAdapter : RecyclerView.Adapter<SearchStripAdapter.VH>() {
        private var items: List<String> = emptyList()
        var onPick: ((String) -> Unit)? = null

        fun update(newItems: List<String>) {
            items = newItems
            notifyDataSetChanged()
        }

        inner class VH(val tv: EmojiTextView) : RecyclerView.ViewHolder(tv)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val tv = EmojiTextView(parent.context).apply {
                gravity = Gravity.CENTER
                setPadding(dpToPx(10), dpToPx(4), dpToPx(10), dpToPx(4))
                layoutParams = RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    dpToPx(40)
                ).apply {
                    marginEnd = dpToPx(4)
                }
            }
            return VH(tv)
        }

        override fun getItemCount(): Int = items.size

        override fun onBindViewHolder(holder: VH, position: Int) {
            val valStr = items[position]
            val isCombo = valStr.length > 4
            holder.tv.text = valStr
            holder.tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, if (isCombo) 13f else 24f)
            holder.tv.setTextColor(currentTheme?.spec?.keyTextColor ?: Color.WHITE)
            holder.tv.setOnClickListener { onPick?.invoke(valStr) }
        }
    }

    private fun dpToPx(dp: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            dp.toFloat(),
            resources.displayMetrics
        ).toInt()
    }
}
