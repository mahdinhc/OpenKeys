package com.openkeys.keyboard

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

/**
 * Gboard-style top bar: [apps/back] [suggestions | tools | emoji-search field] [mic].
 * The apps button toggles the tool row even while suggestions are showing.
 */
class SuggestionBar(ctx: Context) : LinearLayout(ctx) {
    interface Listener { fun onPick(s: String); fun onTool(name: String); fun onToolsArranged(order: List<String>, hidden: Set<String>) }

    var listener: Listener? = null
    /** Which list a suggestion comes from (WordDict.SRC_*); set by the keyboard. Used for the suggestion colours. */
    var classifier: ((String) -> Int)? = null
    private var colorsOn = false
    private var srcColors = IntArray(4)     // indexed by WordDict.SRC_*
    private var theme = Theme.DARK
    private var suggestions: List<String> = emptyList()
    private var forceTools = false
    private var searching = false

    private val left = IconView(ctx, "keyboard", Theme.DARK.hint, 0.5f)
    private val micBg = FrameLayout(ctx)
    private val mic = IconView(ctx, "mic", Theme.DARK.keyText, 0.55f)
    private val center = FrameLayout(ctx)
    private val sugRow = LinearLayout(ctx)
    private val toolRow = LinearLayout(ctx)
    private val searchRow = LinearLayout(ctx)
    private val searchIcon = IconView(ctx, "search", Theme.DARK.hint, 0.6f)
    private val query = TextView(ctx)
    private val slots = ArrayList<TextView>()

    // NOTE: these MUST be declared before the init block below. Kotlin runs property initialisers and init blocks in
    // source order, and init calls setTools()/render(), which use them. Declared after init they were still null ->
    // NullPointerException in the constructor -> the keyboard crashed as soon as it launched.
    private val toolIds = ArrayList<String>()           // id of every view in toolRow, same order
    private val toolViews = ArrayList<View>()
    private val toolScroll = HorizontalScrollView(ctx)
    private var order: List<String> = TopTools.BUILTIN   // every button (hidden ones too), in order
    private var hidden: Set<String> = setOf("hand")
    private var pluginGlyph: Map<String, String> = emptyMap()   // "js:<key>" -> glyph
    private var arranging = false
    private var selected: String? = null
    private val arrangeBtn = TextView(ctx)
    private var mode = "abc"
    private var iconScale = 0.5f
    private val toolIcons = mapOf("emoji" to "emoji", "clip" to "clipboard", "piano" to "piano", "hand" to "one_hand", "settings" to "settings")

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        val h = ViewGroup.LayoutParams.MATCH_PARENT
        left.setOnLongClickListener {
            if (searching || arranging || mode != "abc") false
            else { left.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS); startArrange(); true }
        }
        left.setOnClickListener {
            if (arranging) finishArrange()
            else if (searching) listener?.onTool("searchBack")
            else if (mode != "abc") listener?.onTool("abc")
            else { forceTools = !forceTools; render() }
        }
        addView(left, LayoutParams(ctx.dpi(48f), h))

        for (i in 0 until 3) {
            val t = TextView(ctx).apply {
                gravity = Gravity.CENTER; textSize = 17f; maxLines = 1
                ellipsize = TextUtils.TruncateAt.END; isClickable = true
                setPadding(ctx.dpi(6f), 0, ctx.dpi(6f), 0)
                setOnClickListener { val s = text.toString(); if (s.isNotEmpty()) listener?.onPick(s) }
            }
            slots.add(t); sugRow.addView(t, LayoutParams(0, h, 1f))
        }
        searchRow.gravity = Gravity.CENTER_VERTICAL
        query.textSize = 17f; query.maxLines = 1
        searchRow.addView(searchIcon, LayoutParams(ctx.dpi(36f), h))
        searchRow.addView(query, LayoutParams(0, h, 1f).also { })
        query.gravity = Gravity.CENTER_VERTICAL
        toolScroll.isHorizontalScrollBarEnabled = false
        toolScroll.overScrollMode = View.OVER_SCROLL_NEVER
        toolScroll.isFillViewport = true
        toolScroll.addView(toolRow, FrameLayout.LayoutParams(h, h))
        center.addView(toolScroll, FrameLayout.LayoutParams(h, h))
        center.addView(sugRow, FrameLayout.LayoutParams(h, h))
        center.addView(searchRow, FrameLayout.LayoutParams(h, h))
        addView(center, LayoutParams(0, h, 1f))

        micBg.addView(mic, FrameLayout.LayoutParams(ctx.dpi(40f), ctx.dpi(40f), Gravity.CENTER))
        arrangeBtn.apply { gravity = Gravity.CENTER; textSize = 13f; typeface = Typeface.DEFAULT_BOLD; visibility = GONE }
        micBg.addView(arrangeBtn, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        micBg.setOnClickListener { if (arranging) toggleSelectedHidden() else listener?.onTool("mic") }
        addView(micBg, LayoutParams(ctx.dpi(56f), h))
        rebuildTools()
        render()
    }

    /**
     * [order] = every button in order, [hidden] = the ones not shown, [plugin] = (key, glyph) of plugin buttons.
     * While the user is arranging, the order / hidden set they are editing is kept.
     */
    fun setTools(order: List<String>, hidden: Set<String>, plugin: List<Pair<String, String>>, scale: Float = 0.5f) {
        pluginGlyph = plugin.associate { ("js:" + it.first) to it.second }
        iconScale = scale
        if (!arranging) { this.order = order; this.hidden = hidden }
        rebuildTools()
    }

    private fun rebuildTools() {
        val h = ViewGroup.LayoutParams.MATCH_PARENT
        val w = context.dpi(48f)
        toolRow.removeAllViews(); toolIds.clear(); toolViews.clear()
        for (id in if (arranging) order else order.filter { it !in hidden }) {
            val v: View
            if (id.startsWith("js:")) {
                val tv = TextView(context)
                tv.gravity = Gravity.CENTER; tv.text = pluginGlyph[id] ?: "\u2022"; tv.textSize = 40f * iconScale; tv.maxLines = 1; tv.isClickable = true
                v = tv
            } else {
                val icon = toolIcons[id] ?: continue
                v = IconView(context, icon, theme.hint, iconScale)
            }
            v.setOnClickListener { onToolTap(id) }
            toolIds.add(id); toolViews.add(v); toolRow.addView(v, LayoutParams(w, h, 1f))
        }
        tintTools()
        updateArrangeButton()
    }

    private fun tintTools() {
        toolViews.forEachIndexed { i, v ->
            val id = toolIds[i]
            val sel = arranging && id == selected
            v.alpha = if (arranging && id in hidden) 0.35f else 1f
            v.background = if (sel) GradientDrawable().apply {
                cornerRadius = context.dpf(10f); setColor((theme.accent and 0xFFFFFF) or (70 shl 24)); setStroke(context.dpi(1.5f), theme.accent)
            } else null
            val c = if (sel || (!arranging && id == mode)) theme.accent else theme.hint
            if (v is IconView) { v.tint = c; v.invalidate() } else if (v is TextView) v.setTextColor(c)
        }
    }

    // ---------------------------------------------------------------- arrange mode (hold the keyboard button)
    val isArranging get() = arranging

    private fun startArrange() {
        arranging = true; selected = null; forceTools = false
        rebuildTools(); render()
        Toast.makeText(context, "Tap a button, then tap where it should go. Use Hide / Show on the right. Tap \u2713 when done.", Toast.LENGTH_LONG).show()
    }

    /** Leaves arrange mode and reports the new order (the keyboard saves it). Safe to call when not arranging. */
    fun finishArrange() {
        if (!arranging) return
        arranging = false; selected = null
        rebuildTools(); render()
        listener?.onToolsArranged(order, hidden)
    }

    private fun onToolTap(id: String) {
        if (!arranging) { listener?.onTool(id); return }
        val sel = selected
        if (sel == null) selected = id
        else if (sel == id) selected = null
        else {
            val l = order.toMutableList()
            val to = l.indexOf(id)
            l.remove(sel); l.add(minOf(to, l.size), sel)
            order = l
        }
        rebuildTools()
    }

    private fun toggleSelectedHidden() {
        val s = selected ?: run { Toast.makeText(context, "Tap a button first", Toast.LENGTH_SHORT).show(); return }
        if (s in hidden) hidden = hidden - s
        else {
            if (order.count { it !in hidden } <= 1) { Toast.makeText(context, "Keep at least one button visible", Toast.LENGTH_SHORT).show(); return }
            hidden = hidden + s
        }
        rebuildTools()
    }

    private fun updateArrangeButton() {
        val s = selected
        arrangeBtn.text = if (s != null && s in hidden) "Show" else "Hide"
        arrangeBtn.alpha = if (s == null) 0.4f else 1f
    }

    /** Which mode is active ("abc", "emoji", "clip", "piano"); its tool icon is drawn in the accent colour. */
    fun setMode(m: String) { mode = m; tintTools(); render() }

    /** Colours for normal / learned / anime / urban suggestions (already fitted to the theme by the keyboard). */
    fun setSuggestColors(on: Boolean, colors: IntArray) { colorsOn = on; srcColors = colors; render() }

    fun setSuggestions(l: List<String>) { suggestions = l; if (l.isEmpty()) forceTools = false; render() }

    fun setSearch(active: Boolean, q: String) {
        searching = active
        query.text = if (q.isEmpty()) "Search emoji" else q
        query.setTextColor(if (q.isEmpty()) theme.hint else theme.keyText)
        render()
    }

    private fun render() {
        left.set(if (searching) "back" else if (arranging) "done" else "keyboard", if (arranging || (!searching && mode == "abc")) theme.accent else theme.hint)
        micBg.visibility = if (searching) GONE else VISIBLE
        mic.visibility = if (arranging) GONE else VISIBLE
        arrangeBtn.visibility = if (arranging) VISIBLE else GONE
        searchRow.visibility = if (searching) VISIBLE else GONE
        val showSug = !searching && !arranging && suggestions.isNotEmpty() && !forceTools && mode == "abc"
        sugRow.visibility = if (showSug) VISIBLE else GONE
        toolScroll.visibility = if (!searching && !showSug) VISIBLE else GONE
        if (showSug) for (i in 0 until 3) {
            val sug = suggestions.getOrNull(i) ?: ""
            slots[i].text = sug
            val emoji = EmojiFont.isEmojiText(sug)
            var src = 0
            if (colorsOn && sug.isNotEmpty() && !emoji) { try { src = classifier?.invoke(sug) ?: 0 } catch (e: Exception) { src = 0 } }
            slots[i].setTextColor(if (colorsOn) srcColors.getOrElse(src) { theme.keyText } else theme.keyText)
            if (emoji) slots[i].setTypeface(EmojiFont.get(context), Typeface.NORMAL)   // chosen emoji font (Noto) for emoji suggestions
            else slots[i].setTypeface(null, if (i == 1 && suggestions.size > 1) Typeface.BOLD else Typeface.NORMAL)
        }
    }

    fun applyTheme(t: Theme) {
        theme = t
        slots.forEach { it.setTextColor(t.keyText) }
        tintTools()
        searchIcon.set("search", t.hint)
        mic.set("mic", t.keyText)
        arrangeBtn.setTextColor(t.keyText)
        micBg.background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(t.key) }
        val pad = context.dpi(4f)
        micBg.setPadding(pad, pad, pad, pad)
        render()
    }
}

/** Horizontal strip of emoji search results shown above the keyboard while searching. */
class EmojiResultStrip(ctx: Context, private val onPick: (String) -> Unit) : android.widget.HorizontalScrollView(ctx) {
    var onHold: ((String) -> Unit)? = null          // hold a result -> send it as a sticker
    private val row = LinearLayout(ctx)
    private var color = Theme.DARK.keyText
    init { isHorizontalScrollBarEnabled = false; addView(row, ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT)) }
    fun setResults(items: List<String>) {
        row.removeAllViews()
        scrollTo(0, 0)
        if (items.isEmpty()) {
            row.addView(TextView(context).apply { text = "No emoji found"; setTextColor(color); gravity = Gravity.CENTER_VERTICAL; setPadding(context.dpi(16f), 0, 0, 0) },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT))
            return
        }
        for (e in items) row.addView(TextView(context).apply {
            text = e; textSize = 28f; typeface = EmojiFont.get(context) ?: android.graphics.Typeface.DEFAULT; gravity = Gravity.CENTER; setPadding(context.dpi(10f), 0, context.dpi(10f), 0)
            setOnClickListener { onPick(e) }
            setOnLongClickListener { if (onHold == null) false else { performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS); onHold?.invoke(e); true } }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }
    fun applyTheme(t: Theme) { color = t.keyText; setBackgroundColor(t.bg) }
}
