package com.openkeys.keyboard

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * One-file backup (.zip) of everything the user made: settings and themes, custom layouts, plugins (code, on/off, settings,
 * stored data), learned words and next-word history, clipboard history and pins, emoji recents / skin tones / favourites,
 * the custom font and the background image. The typing key log (and its password) is never included, and neither are
 * caches that can be rebuilt (Emoji Kitchen downloads, emoji stickers, dictionaries).
 *
 * Layout of the zip: manifest.json, prefs/<name>.json (every SharedPreferences value with its type), files/<path>.
 */
object FullBackup {
    const val FORMAT = 1
    private val PREFS_APPLY_ORDER = listOf("openkeys_plugin_data", "openkeys_clip", "openkeys_plugins", "openkeys")   // config last: it wakes the keyboard
    private val SKIP_KEYS = setOf("rev")
    private val NAME_OK = Regex("[A-Za-z0-9_.\\-]{1,120}")

    private fun isUserFile(n: String) = n.startsWith("user_") && n.endsWith(".txt") && NAME_OK.matches(n)

    private fun files(ctx: Context): List<Pair<String, File>> {
        val root = ctx.filesDir
        val out = ArrayList<Pair<String, File>>()
        fun dir(name: String, accept: (File) -> Boolean = { true }) {
            File(root, name).listFiles()?.filter { it.isFile && accept(it) }?.sortedBy { it.name }?.forEach { out.add("$name/${it.name}" to it) }
        }
        dir("layouts") { it.name.endsWith(".json") }
        dir("plugins") { it.name.endsWith(".js") }
        dir("bg")
        dir("clips") { !it.name.startsWith("emoji_") && !it.name.endsWith(".part") && !it.name.endsWith(".tmp") }
        File(root, "fonts/custom.ttf").let { if (it.isFile) out.add("fonts/custom.ttf" to it) }
        root.listFiles { f -> f.isFile && isUserFile(f.name) }?.sortedBy { it.name }?.forEach { out.add(it.name to it) }
        return out
    }

    private fun dumpPrefs(ctx: Context, name: String): JSONObject {
        val o = JSONObject()
        for ((k, v) in ctx.applicationContext.getSharedPreferences(name, Context.MODE_PRIVATE).all) {
            if (k in SKIP_KEYS || v == null) continue
            val e = JSONObject()
            when (v) {
                is String -> e.put("t", "s").put("v", v)
                is Boolean -> e.put("t", "b").put("v", v)
                is Int -> e.put("t", "i").put("v", v)
                is Long -> e.put("t", "l").put("v", v)
                is Float -> e.put("t", "f").put("v", v.toDouble())
                is Set<*> -> e.put("t", "set").put("v", JSONArray(v.map { it.toString() }))
                else -> continue
            }
            o.put(k, e)
        }
        return o
    }

    private fun summary(list: List<Pair<String, File>>): JSONObject {
        var words = 0
        for ((n, f) in list) if (isUserFile(n) && !n.endsWith("_bi.txt")) try { f.bufferedReader().useLines { words += it.count { l -> l.isNotBlank() } } } catch (e: Exception) { }
        return JSONObject()
            .put("files", list.size)
            .put("layouts", list.count { it.first.startsWith("layouts/") })
            .put("plugins", list.count { it.first.startsWith("plugins/") })
            .put("clipFiles", list.count { it.first.startsWith("clips/") })
            .put("words", words)
            .put("background", list.any { it.first.startsWith("bg/") })
            .put("font", list.any { it.first == "fonts/custom.ttf" })
    }

    /** Writes the backup to [out]; returns what it contains. */
    fun export(ctx: Context, out: OutputStream): JSONObject {
        SuggestEngine.live?.flush()                 // learned words that are still only in memory
        val fl = files(ctx)
        val zip = ZipOutputStream(BufferedOutputStream(out, 64 * 1024))
        fun put(name: String, bytes: ByteArray) { zip.putNextEntry(ZipEntry(name)); zip.write(bytes); zip.closeEntry() }
        put("manifest.json", JSONObject().put("app", "openkeys").put("format", FORMAT).put("created", System.currentTimeMillis()).toString(2).toByteArray(Charsets.UTF_8))
        for (n in PREFS_APPLY_ORDER) put("prefs/$n.json", dumpPrefs(ctx, n).toString().toByteArray(Charsets.UTF_8))
        for ((name, f) in fl) { zip.putNextEntry(ZipEntry("files/$name")); f.inputStream().use { it.copyTo(zip, 64 * 1024) }; zip.closeEntry() }
        zip.finish(); zip.flush()
        return summary(fl)
    }

    /** Only these paths (below files/) are ever written, so a hand-made zip cannot reach anything else. */
    private fun allowed(rel: String): Boolean {
        if (rel.isEmpty() || rel.contains("..") || rel.startsWith("/") || rel.contains("\\") || rel.contains('\u0000')) return false
        val p = rel.split("/")
        return when (p.size) {
            1 -> isUserFile(p[0])
            2 -> NAME_OK.matches(p[1]) && when (p[0]) {
                "layouts" -> p[1].endsWith(".json")
                "plugins" -> Regex("[a-z0-9_-]{1,40}\\.js").matches(p[1])
                "bg", "clips" -> true
                "fonts" -> p[1] == "custom.ttf"
                else -> false
            }
            else -> false
        }
    }

    private fun fixConfig(ctx: Context, s: String): String {
        val o = JSONObject(s)
        val bg = o.optString("bgPath", "")
        if (bg.isNotEmpty()) {                       // the image now lives under this install's own files folder
            val f = File(ctx.filesDir, "bg/" + File(bg).name)
            o.put("bgPath", if (f.exists()) f.path else "")
            if (!f.exists()) o.put("bgName", "")
        }
        return o.toString()
    }

    /**
     * Restores a backup made by [export]: everything it holds REPLACES the current settings, words, plugins, layouts and
     * clipboard. The zip is unpacked and checked in a temporary folder first, so a broken file changes nothing.
     */
    fun import(ctx: Context, ins: InputStream): JSONObject {
        val stage = File(ctx.cacheDir, "restore_" + System.nanoTime()); stage.mkdirs()
        try {
            var manifest = false
            val prefs = HashMap<String, JSONObject>()
            val staged = ArrayList<Pair<String, File>>()
            ZipInputStream(BufferedInputStream(ins, 64 * 1024)).use { zin ->
                while (true) {
                    val e = zin.nextEntry ?: break
                    if (e.isDirectory) continue
                    val n = e.name
                    if (n == "manifest.json") {
                        val o = JSONObject(String(zin.readBytes(), Charsets.UTF_8))
                        require(o.optString("app") == "openkeys") { "This is not an OpenKeys backup" }
                        require(o.optInt("format", 0) in 1..FORMAT) { "This backup was made by a newer version of OpenKeys" }
                        manifest = true
                    } else if (n.startsWith("prefs/") && n.endsWith(".json")) {
                        val name = n.removePrefix("prefs/").removeSuffix(".json")
                        if (name in PREFS_APPLY_ORDER) prefs[name] = JSONObject(String(zin.readBytes(), Charsets.UTF_8))
                    } else if (n.startsWith("files/")) {
                        val rel = n.removePrefix("files/")
                        if (!allowed(rel)) continue
                        val f = File(stage, rel); f.parentFile?.mkdirs()
                        f.outputStream().use { zin.copyTo(it, 64 * 1024) }
                        staged.add(rel to f)
                    }
                }
            }
            require(manifest) { "This is not an OpenKeys backup" }
            prefs["openkeys"]?.optJSONObject("config")?.optString("v")?.let { JSONObject(it) }    // the settings must parse before anything is replaced

            // ---- files: replace what is there
            val root = ctx.filesDir
            for (d in listOf("layouts", "plugins", "bg")) File(root, d).listFiles()?.forEach { it.delete() }
            File(root, "clips").listFiles()?.filter { !it.name.startsWith("emoji_") }?.forEach { it.delete() }
            File(root, "fonts/custom.ttf").delete()
            root.listFiles { f -> f.isFile && isUserFile(f.name) }?.forEach { it.delete() }
            for ((rel, f) in staged) {
                val dst = File(root, rel); dst.parentFile?.mkdirs()
                if (!f.renameTo(dst)) { f.copyTo(dst, overwrite = true); f.delete() }
            }

            // ---- preferences: replace the values
            for (name in PREFS_APPLY_ORDER) {
                val o = prefs[name] ?: continue
                val sp = ctx.applicationContext.getSharedPreferences(name, Context.MODE_PRIVATE)
                val ed = sp.edit()
                for (k in sp.all.keys) if (k !in SKIP_KEYS) ed.remove(k)
                for (k in o.keys()) {
                    if (k in SKIP_KEYS) continue
                    val e = o.optJSONObject(k) ?: continue
                    when (e.optString("t")) {
                        "s" -> ed.putString(k, if (name == "openkeys" && k == "config") fixConfig(ctx, e.optString("v")) else e.optString("v"))
                        "b" -> ed.putBoolean(k, e.optBoolean("v"))
                        "i" -> ed.putInt(k, e.optInt("v"))
                        "l" -> ed.putLong(k, e.optLong("v"))
                        "f" -> ed.putFloat(k, e.optDouble("v").toFloat())
                        "set" -> ed.putStringSet(k, jsonStrings(e.optJSONArray("v")).toSet())
                    }
                }
                if (name == "openkeys" || name == "openkeys_plugins") ed.putLong("rev", System.nanoTime())   // wakes the running keyboard
                ed.commit()
            }
            SuggestEngine.live?.reloadUser()
            return summary(staged)
        } finally { stage.deleteRecursively() }
    }
}
