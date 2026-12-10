package com.openkeys.keyboard

import org.json.JSONObject

/**
 * The buttons above the keyboard: the built-in tools plus the toolbar buttons plugins add ("js:<plugin>.<action>").
 * Settings keep `topOrder` (every button, in order, hidden ones included) and `topHidden`. Older configs only have
 * `topTools` (the chosen built-ins); those are read as before, and plugin buttons stay visible.
 */
object TopTools {
    val BUILTIN = listOf("emoji", "clip", "piano", "hand", "settings")
    private val LEGACY_DEFAULT = listOf("emoji", "clip", "piano", "settings")

    /** Returns (all available buttons in order, ids of the hidden ones). [plugin] holds (key, glyph) pairs. */
    fun layout(cfg: JSONObject, plugin: List<Pair<String, String>>): Pair<List<String>, Set<String>> {
        val avail = BUILTIN + plugin.map { "js:" + it.first }
        val hasNew = cfg.has("topOrder")
        val legacy = if (cfg.has("topTools")) jsonStrings(cfg.optJSONArray("topTools")).filter { it != "abc" } else LEGACY_DEFAULT
        val saved = if (hasNew) jsonStrings(cfg.optJSONArray("topOrder")) else legacy
        val hiddenSaved: Set<String> =
            if (cfg.has("topHidden")) jsonStrings(cfg.optJSONArray("topHidden")).toSet()
            else if (hasNew) emptySet()
            else (BUILTIN - legacy.toSet()).toSet()                    // old setting: built-ins that were not chosen are hidden
        val order = LinkedHashSet<String>()
        saved.filter { it in avail }.forEach { order.add(it) }
        avail.forEach { order.add(it) }                                // anything new (a plugin that just loaded) goes last
        var hidden = hiddenSaved.filter { it in order }.toSet()
        if (order.all { it in hidden }) hidden = hidden - (order.firstOrNull { it == "settings" } ?: order.first())   // never an empty bar
        return order.toList() to hidden
    }
}
