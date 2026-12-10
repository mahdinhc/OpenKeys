package com.openkeys.keyboard

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import com.facebook.react.ReactPackage
import com.facebook.react.bridge.Arguments
import com.facebook.react.bridge.Promise
import com.facebook.react.bridge.ReactApplicationContext
import com.facebook.react.bridge.ReactContextBaseJavaModule
import com.facebook.react.bridge.ReactMethod
import com.facebook.react.uimanager.ViewManager
import android.app.Activity
import android.net.Uri
import com.facebook.react.bridge.ActivityEventListener
import com.facebook.react.bridge.BaseActivityEventListener
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

class KeyboardModule(private val rc: ReactApplicationContext) : ReactContextBaseJavaModule(rc) {
    override fun getName() = "OpenKeys"

    private var fontPromise: Promise? = null
    private var bgPromise: Promise? = null
    private var savePromise: Promise? = null
    private var saveContent: String = ""
    private var openPromise: Promise? = null
    private var backupPromise: Promise? = null
    private var restorePromise: Promise? = null
    private val actListener: ActivityEventListener = object : BaseActivityEventListener() {
        override fun onActivityResult(a: Activity, req: Int, res: Int, data: Intent?) {
            if (req == 7702) { pickedBackground(res, data); return }
            if (req == 7703) {
                val pr = savePromise ?: return; savePromise = null
                val content = saveContent; saveContent = ""
                val uri: Uri? = data?.data
                if (res != Activity.RESULT_OK || uri == null) { pr.resolve(false); return }
                Thread {
                    try {
                        rc.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(content.toByteArray(Charsets.UTF_8)) }
                        pr.resolve(true)
                    } catch (e: Exception) { pr.reject("E_SAVE", e.message ?: "Could not write the file", e) }
                }.start()
                return
            }
            if (req == 7704) {
                val pr = openPromise ?: return; openPromise = null
                val uri: Uri? = data?.data
                if (res != Activity.RESULT_OK || uri == null) { pr.resolve(""); return }
                Thread {
                    try {
                        val bytes = rc.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
                        if (bytes.size > 50_000_000) throw IllegalArgumentException("File is too large")
                        pr.resolve(String(bytes, Charsets.UTF_8))
                    } catch (e: Exception) { pr.reject("E_OPEN", e.message ?: "Could not read the file", e) }
                }.start()
                return
            }
            if (req == 7705) {
                val pr = backupPromise ?: return; backupPromise = null
                val uri: Uri? = data?.data
                if (res != Activity.RESULT_OK || uri == null) { pr.resolve(""); return }
                Thread {
                    try { pr.resolve(rc.contentResolver.openOutputStream(uri, "wt")!!.use { FullBackup.export(rc, it) }.toString()) }
                    catch (e: Throwable) { pr.reject("E_BACKUP", e.message ?: "Could not write the backup", e) }
                }.start()
                return
            }
            if (req == 7706) {
                val pr = restorePromise ?: return; restorePromise = null
                val uri: Uri? = data?.data
                if (res != Activity.RESULT_OK || uri == null) { pr.resolve(""); return }
                Thread {
                    try { pr.resolve(rc.contentResolver.openInputStream(uri)!!.use { FullBackup.import(rc, it) }.toString()) }
                    catch (e: Throwable) { pr.reject("E_RESTORE", e.message ?: "Could not read the backup", e) }
                }.start()
                return
            }
            if (req != 7701) return
            val pr = fontPromise ?: return; fontPromise = null
            val uri: Uri? = data?.data
            if (res != Activity.RESULT_OK || uri == null) { pr.resolve(""); return }
            try {
                val dir = File(rc.filesDir, "fonts").also { it.mkdirs() }
                val out = File(dir, "custom.ttf")
                rc.contentResolver.openInputStream(uri)!!.use { i -> out.outputStream().use { o -> i.copyTo(o) } }
                android.graphics.Typeface.createFromFile(out) // validate
                var name = "custom font"
                rc.contentResolver.query(uri, null, null, null, null)?.use { c -> if (c.moveToFirst()) { val i = c.getColumnIndex("_display_name"); if (i >= 0) name = c.getString(i) } }
                Prefs(rc).touch(); pr.resolve(name)
            } catch (e: Exception) { File(rc.filesDir, "fonts/custom.ttf").delete(); pr.reject("E_FONT", "Not a valid font file") }
        }
    }
    private fun pickedBackground(res: Int, data: Intent?) {
        val pr = bgPromise ?: return; bgPromise = null
        val uri: Uri? = data?.data
        if (res != Activity.RESULT_OK || uri == null) { pr.resolve(""); return }
        try {
            val dir = File(rc.filesDir, "bg").also { it.mkdirs() }
            dir.listFiles()?.forEach { it.delete() }
            val out = File(dir, "bg_" + System.currentTimeMillis() + ".img")
            rc.contentResolver.openInputStream(uri)!!.use { i -> out.outputStream().use { o -> i.copyTo(o) } }
            val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            android.graphics.BitmapFactory.decodeFile(out.path, o)
            if (o.outWidth <= 0) { out.delete(); pr.reject("E_BG", "Not a valid image"); return }
            var name = "image"
            rc.contentResolver.query(uri, null, null, null, null)?.use { c -> if (c.moveToFirst()) { val i = c.getColumnIndex("_display_name"); if (i >= 0) name = c.getString(i) } }
            pr.resolve(JSONObject().put("name", name).put("path", out.path).put("rev", System.currentTimeMillis()).toString())
        } catch (e: Exception) { pr.reject("E_BG", e.message ?: "Could not read the image") }
    }

    @ReactMethod fun pickBackground(p: Promise) {
        val a = currentActivity ?: return p.reject("E_BG", "No activity")
        bgPromise = p
        a.startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"), 7702)
    }

    /** Lets the user choose where to save [content] (Storage Access Framework). Resolves false if cancelled. */
    @ReactMethod fun saveTextFile(name: String, mime: String, content: String, p: Promise) {
        val a = currentActivity ?: return p.reject("E_SAVE", "No activity")
        savePromise = p; saveContent = content
        try {
            a.startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType(mime).putExtra(Intent.EXTRA_TITLE, name), 7703)
        } catch (e: Exception) { savePromise = null; saveContent = ""; p.reject("E_SAVE", e.message ?: "No file picker available", e) }
    }

    /** Lets the user choose a text file; resolves with its content, or "" if cancelled. */
    @ReactMethod fun openTextFile(p: Promise) {
        val a = currentActivity ?: return p.reject("E_OPEN", "No activity")
        openPromise = p
        try {
            a.startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), 7704)
        } catch (e: Exception) { openPromise = null; p.reject("E_OPEN", e.message ?: "No file picker available", e) }
    }

    /** Developer -> Backup: everything (settings, words, plugins, clipboard ...) into one zip the user picks a place for. Resolves "" if cancelled, else a summary JSON. */
    @ReactMethod fun backupExportAll(name: String, p: Promise) {
        val a = currentActivity ?: return p.reject("E_BACKUP", "No activity")
        backupPromise = p
        try {
            a.startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/zip").putExtra(Intent.EXTRA_TITLE, name), 7705)
        } catch (e: Exception) { backupPromise = null; p.reject("E_BACKUP", e.message ?: "No file picker available", e) }
    }

    @ReactMethod fun backupImportAll(p: Promise) {
        val a = currentActivity ?: return p.reject("E_RESTORE", "No activity")
        restorePromise = p
        try {
            a.startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), 7706)
        } catch (e: Exception) { restorePromise = null; p.reject("E_RESTORE", e.message ?: "No file picker available", e) }
    }

    /** Plugin buttons the keyboard has seen (written when plugins load): [{id, glyph}]. */
    @ReactMethod fun getToolbarItems(p: Promise) = p.resolve(try { File(rc.filesDir, "toolbar_known.json").readText() } catch (e: Exception) { "[]" })

    @ReactMethod fun clearBackground(p: Promise) { File(rc.filesDir, "bg").listFiles()?.forEach { it.delete() }; p.resolve(true) }

    init { rc.addActivityEventListener(actListener); DevLog.installCrashHandler(rc) }

    private val synth = Synth()
    private var player: MelodyPlayer? = null

    @ReactMethod fun playMelody(text: String, speed: Double, p: Promise) {
        player?.stop()
        val steps = MelodyParser.parse(text)
        if (steps.isEmpty()) { p.reject("E_MELODY", "No playable notes found"); return }
        synth.params = SynthParams.from(Prefs(rc))
        val pl = MelodyPlayer(synth); player = pl
        pl.play(steps, speed.coerceIn(0.25, 4.0)) { p.resolve(true) }
    }

    @ReactMethod fun stopMelody(p: Promise) { player?.stop(); p.resolve(true) }

    @ReactMethod fun pickFont(p: Promise) {
        val a = currentActivity ?: return p.reject("E_FONT", "No activity")
        fontPromise = p
        a.startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), 7701)
    }

    @ReactMethod fun clearFont(p: Promise) { File(rc.filesDir, "fonts/custom.ttf").delete(); Prefs(rc).touch(); p.resolve(true) }

    // ---- developer typing log (password protected, encrypted at rest)
    @ReactMethod fun logHasPassword(p: Promise) = p.resolve(TypeLog.hasPassword(rc))
    @ReactMethod fun logSetPassword(old: String, new: String, p: Promise) = try { TypeLog.setPassword(rc, old, new); p.resolve(true) } catch (e: Exception) { p.reject("E_LOG", e.message, e) }
    @ReactMethod fun logVerify(pw: String, p: Promise) = p.resolve(TypeLog.verify(rc, pw))
    @ReactMethod fun logIndex(pw: String, p: Promise) = try { p.resolve(TypeLog.index(rc, pw)) } catch (e: Exception) { p.reject("E_LOG", e.message, e) }
    @ReactMethod fun logRead(pw: String, date: String, hour: String, p: Promise) = try { p.resolve(TypeLog.read(rc, pw, date, hour)) } catch (e: Exception) { p.reject("E_LOG", e.message, e) }
    @ReactMethod fun logClear(pw: String, p: Promise) = try { TypeLog.clear(rc, pw); p.resolve(true) } catch (e: Exception) { p.reject("E_LOG", e.message, e) }
    @ReactMethod fun logExport(pw: String, p: Promise) { Thread { try { p.resolve(TypeLog.export(rc, pw)) } catch (e: Throwable) { p.reject("E_LOG", e.message ?: "Export failed", e) } }.start() }
    @ReactMethod fun logImport(json: String, pw: String, p: Promise) { Thread { try { p.resolve(TypeLog.import(rc, json, pw)) } catch (e: Throwable) { p.reject("E_LOG", e.message ?: "Import failed", e) } }.start() }

    // ---- developer debug log (plain text, never contains typed text; only written while enabled)
    @ReactMethod fun debugLogRead(maxChars: Int, p: Promise) = try { p.resolve(DevLog.read(rc, maxChars.coerceIn(1000, 200_000))) } catch (e: Exception) { p.reject("E_DEBUGLOG", e.message, e) }
    @ReactMethod fun debugLogClear(p: Promise) = try { DevLog.clear(rc); p.resolve(true) } catch (e: Exception) { p.reject("E_DEBUGLOG", e.message, e) }
    @ReactMethod fun debugLogWrite(msg: String, p: Promise) = try { DevLog.i(rc, "App", msg); p.resolve(true) } catch (e: Exception) { p.reject("E_DEBUGLOG", e.message, e) }

    @ReactMethod fun getStatus(p: Promise) = try {
        val imm = rc.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        val id = ComponentName(rc, OpenKeysIME::class.java).flattenToShortString()
        val m = Arguments.createMap()
        m.putBoolean("enabled", imm.enabledInputMethodList.any { it.id == id })
        m.putBoolean("selected", Settings.Secure.getString(rc.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD) == id)
        p.resolve(m)
    } catch (e: Exception) { p.reject("E_STATUS", e) }

    @ReactMethod fun openImeSettings() {
        rc.startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    @ReactMethod fun showPicker() {
        (rc.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).showInputMethodPicker()
    }

    // ---- Emoji Kitchen index / offline cache
    @ReactMethod fun kitchenStatus(p: Promise) = p.resolve(EmojiKitchen.statusJson(rc))
    @ReactMethod fun kitchenBuildIndex(p: Promise) {
        Thread { try { p.resolve(EmojiKitchen.buildIndex(rc)) } catch (e: Exception) { p.reject("E_KITCHEN", e.message, e) } }.start()
    }
    @ReactMethod fun kitchenClearCache(p: Promise) = try { EmojiKitchen.clearCache(rc); p.resolve(true) } catch (e: Exception) { p.reject("E_KITCHEN", e.message, e) }

    @ReactMethod fun getConfig(p: Promise) = p.resolve(Prefs(rc).raw())

    @ReactMethod fun setConfig(json: String, p: Promise) = try { Prefs(rc).save(json); p.resolve(true) } catch (e: Exception) { p.reject("E_CONFIG", e) }

    @ReactMethod fun getLayouts(p: Promise) = try { p.resolve(LayoutRepo(rc).info().toString()) } catch (e: Exception) { p.reject("E_LAYOUTS", e) }

    @ReactMethod fun saveLayout(json: String, p: Promise) = try {
        LayoutRepo(rc).save(JSONObject(json)); Prefs(rc).touch(); p.resolve(true)
    } catch (e: Exception) { p.reject("E_LAYOUT", e.message ?: "Invalid layout", e) }

    @ReactMethod fun deleteLayout(id: String, p: Promise) = try {
        LayoutRepo(rc).delete(id); Prefs(rc).touch(); p.resolve(true)
    } catch (e: Exception) { p.reject("E_LAYOUT", e) }

    @ReactMethod fun exportBackup(p: Promise) = try {
        p.resolve(JSONObject().put("app", "openkeys").put("config", JSONObject(Prefs(rc).raw()))
            .put("layouts", LayoutRepo(rc).customAll()).put("plugins", PluginStore(rc).exportAll()).toString(2))
    } catch (e: Exception) { p.reject("E_EXPORT", e) }

    @ReactMethod fun importBackup(json: String, p: Promise) = try {
        val o = JSONObject(json)
        val repo = LayoutRepo(rc)
        val a = o.optJSONArray("layouts") ?: JSONArray()
        for (i in 0 until a.length()) repo.save(a.getJSONObject(i))
        o.optJSONObject("config")?.let { Prefs(rc).save(it.toString()) }
        val ps = o.optJSONArray("plugins")
        if (ps != null) {
            val st = PluginStore(rc)
            for (i in 0 until ps.length()) {
                val pj = ps.getJSONObject(i)
                val pid = pj.getString("id")
                st.save(pid, pj.getString("code"))
                st.setEnabled(pid, pj.optBoolean("enabled", true))
                pj.optJSONObject("settings")?.let { st.setSettings(pid, it.toString()) }
            }
        }
        Prefs(rc).touch(); p.resolve(true)
    } catch (e: Exception) { p.reject("E_IMPORT", e.message ?: "Invalid backup", e) }

    /** The running keyboard's engine when there is one (so edits are not overwritten by its in-memory copy), else a throw-away one. */
    private fun dictEngine(): SuggestEngine = SuggestEngine.live ?: SuggestEngine(rc)

    @ReactMethod fun clearUserDictionary(p: Promise) = try {
        dictEngine().clearUser(); p.resolve(true)
    } catch (e: Exception) { p.reject("E_DICT", e) }

    // ---- learned words (Settings -> Typing -> Learned words)
    /** [{code, word, count}] for every language, most used first. */
    @ReactMethod fun learnedWords(p: Promise) {
        Thread {
            try {
                val e = dictEngine()
                val a = JSONArray()
                for (code in e.codes()) for (w in e.dict(code).learnedWords()) a.put(JSONObject().put("code", code).put("word", w.word).put("count", w.count))
                p.resolve(a.toString())
            } catch (t: Throwable) { p.reject("E_DICT", t.message ?: "Could not read learned words", t) }
        }.start()
    }

    @ReactMethod fun learnedAdd(code: String, word: String, p: Promise) {
        Thread { try { dictEngine().dict(code).addLearned(word); p.resolve(true) } catch (t: Throwable) { p.reject("E_DICT", t.message ?: "Could not add the word", t) } }.start()
    }

    @ReactMethod fun learnedEdit(code: String, old: String, new: String, p: Promise) {
        Thread { try { dictEngine().dict(code).editLearned(old, new); p.resolve(true) } catch (t: Throwable) { p.reject("E_DICT", t.message ?: "Could not change the word", t) } }.start()
    }

    @ReactMethod fun learnedDelete(code: String, word: String, p: Promise) {
        Thread { try { dictEngine().dict(code).removeLearned(word); p.resolve(true) } catch (t: Throwable) { p.reject("E_DICT", t.message ?: "Could not delete the word", t) } }.start()
    }

    // ---- plugins (JavaScript files run by the keyboard, see plugins/README.md)
    @ReactMethod fun getPlugins(p: Promise) = try {
        val st = PluginStore(rc)
        val a = JSONArray()
        for (id in st.ids()) {
            val o = JSONObject().put("id", id).put("enabled", st.enabled(id))
                .put("settings", try { JSONObject(st.settings(id)) } catch (e: Exception) { JSONObject() })
            val m = st.meta(id)
            if (m != null) try { o.put("meta", JSONObject(m)) } catch (e: Exception) { }
            a.put(o)
        }
        p.resolve(a.toString())
    } catch (e: Exception) { p.reject("E_PLUGINS", e) }

    @ReactMethod fun getPluginCode(id: String, p: Promise) = p.resolve(PluginStore(rc).code(id) ?: "")

    @ReactMethod fun savePlugin(id: String, code: String, p: Promise) = try {
        PluginStore(rc).save(id, code); p.resolve(true)
    } catch (e: Exception) { p.reject("E_PLUGIN", e.message ?: "Invalid plugin", e) }

    @ReactMethod fun deletePlugin(id: String, p: Promise) = try {
        PluginStore(rc).delete(id); p.resolve(true)
    } catch (e: Exception) { p.reject("E_PLUGIN", e) }

    @ReactMethod fun setPluginEnabled(id: String, on: Boolean, p: Promise) = try {
        PluginStore(rc).setEnabled(id, on); p.resolve(true)
    } catch (e: Exception) { p.reject("E_PLUGIN", e) }

    @ReactMethod fun setPluginSettings(id: String, json: String, p: Promise) = try {
        PluginStore(rc).setSettings(id, json); p.resolve(true)
    } catch (e: Exception) { p.reject("E_PLUGIN", e.message ?: "Invalid settings", e) }

    @ReactMethod fun getBundledPlugins(p: Promise) = try {
        p.resolve(PluginStore(rc).bundled().toString())
    } catch (e: Exception) { p.reject("E_PLUGINS", e) }

    @ReactMethod fun getPluginLog(p: Promise) = p.resolve(PluginLog.dump())

    @ReactMethod fun clearPluginLog(p: Promise) { PluginLog.clear(); p.resolve(true) }


    // ---- developer: emoji / search testing
    /** All emoji with Unicode version + whether the chosen font can draw them. font = system | noto | colr | openemoji */
    @ReactMethod fun devEmojiList(font: String, p: Promise) = try {
        val ver = HashMap<String, String>()
        rc.assets.open("emoji/emoji_ver.txt").bufferedReader().useLines { ls -> ls.forEach { l -> val a = l.split("\t"); if (a.size > 1) ver[a[0]] = a[1] } }
        fun asset(f: String) = try { android.graphics.Typeface.createFromAsset(rc.assets, f) } catch (e: Throwable) { null }
        val face = when (font) {
            "colr" -> (if (android.os.Build.VERSION.SDK_INT >= 34) asset("fonts/Noto-COLRv1.ttf") else null) ?: asset("fonts/NotoColorEmoji.ttf")
            "noto" -> asset("fonts/NotoColorEmoji.ttf")
            "openemoji" -> asset("fonts/OpenEmoji.ttf")
            else -> null
        }
        val paint = android.graphics.Paint().apply { typeface = face }
        val arr = JSONArray()
        rc.assets.open("emoji/emoji.txt").bufferedReader().useLines { ls -> ls.forEach { l ->
            val a = l.split("\t"); if (a.size >= 3) arr.put(JSONArray().put(a[0].toInt()).put(a[1]).put(a.getOrElse(3) { "" }).put(ver[a[1]] ?: "").put(paint.hasGlyph(a[1]))) } }
        // OpenEmoji's custom (Private Use Area) emoji, group 9 -- only the OpenEmoji font can draw them
        if (font == "openemoji") rc.assets.open("emoji/openemoji.txt").bufferedReader().useLines { ls -> ls.forEach { l ->
            val a = l.split("\t"); if (a.size >= 3) arr.put(JSONArray().put(EmojiData.OPENEMOJI).put(a[0]).put(a[1] + " " + a[2]).put("PUA").put(paint.hasGlyph(a[0]))) } }
        p.resolve(arr.toString())
    } catch (e: Exception) { p.reject("E_DEV", e.message, e) }

    /** Runs the keyboard's real emoji search (and the word->emoji suggestion) so results match what the panel shows. */
    @ReactMethod fun devSearchEmoji(q: String, p: Promise) = try {
        EmojiData.load(rc) {
            val o = JSONObject()
            o.put("search", JSONArray(EmojiData.search(q, 60)))
            o.put("forWord", JSONArray(EmojiData.forWord(q, 5)))
            p.resolve(o.toString())
        }
    } catch (e: Exception) { p.reject("E_DEV", e.message, e) }

    /** Dictionary tests: completions, corrections, next-word for a language dictionary (en, bn ...). */
    @ReactMethod fun devSearchWord(code: String, word: String, prev: String, p: Promise) = try {
        val pr = Prefs(rc)
        val eng = SuggestEngine(rc); eng.urbanOn = { pr.bool("urbanWords", false) }; eng.animeOn = { pr.bool("animeWords", false) }
        val d = eng.dict(code)
        val pv = if (prev.isBlank()) null else prev
        val o = JSONObject()
        o.put("known", d.known(word.lowercase()))
        o.put("complete", JSONArray(d.complete(word, 8, pv)))
        o.put("correct", d.correct(word, pv) ?: JSONObject.NULL)
        o.put("fixes", JSONArray(d.fixes(word, 6, pv)))
        o.put("next", JSONArray(d.next(word, 6)))
        o.put("auto", d.autoCorrect(word) ?: JSONObject.NULL)
        p.resolve(o.toString())
    } catch (e: Exception) { p.reject("E_DEV", e.message, e) }

    @ReactMethod fun addListener(name: String) {}
    @ReactMethod fun removeListeners(count: Int) {}
}

class KeyboardPackage : ReactPackage {
    override fun createNativeModules(rc: ReactApplicationContext) = listOf<com.facebook.react.bridge.NativeModule>(KeyboardModule(rc))
    override fun createViewManagers(rc: ReactApplicationContext) = emptyList<ViewManager<*, *>>()
}
