package com.photocamultra

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Camera presets: a named snapshot of the shooting setup (mode, exposure, format, ratio, crop zoom,
 * drive, focus, metering, white balance, aids, lens…). Where files are saved and hotkeys are not included.
 */
object Presets {
    private val EXCLUDE = setOf("tree", "folder", "prefix", "lrSend", "sound", "haptics", "hiddenLooks", "eco", "ecoPause", "filterPrev", "pinchLens", "pinchMode", "menuHidden", "focusZoom", "tutorialSeen",
        "mergeBits", "rawPacked", "instant", "backSingle", "bigPreview", "pinchZoom", "afDots", "burstFps", "burstRawOnly", "burstJpg")
    /** Storage of the presets. */
    private fun store(ctx: Context) = ctx.getSharedPreferences("presets", Context.MODE_PRIVATE)
    /** Storage of the current settings. */
    private fun main(ctx: Context) = settingsFile(ctx)

    /** Names in the order of the menu. */
    fun names(ctx: Context): List<String> = try {
        val a = JSONArray(store(ctx).getString("order", "[]")); List(a.length()) { a.getString(it) }
    } catch (e: Exception) { emptyList() }

    /** Saves the names in this order. */
    private fun setNames(ctx: Context, l: List<String>) = store(ctx).edit().putString("order", JSONArray(l).toString()).apply()

    /** Stores the present setup under this name. */
    fun save(ctx: Context, name: String) {
        val o = JSONObject()
        for ((k, v) in main(ctx).all) {
            if (k in EXCLUDE || k.startsWith("hk_")) continue
            val t = when (v) { is Int -> "i"; is Long -> "l"; is Float -> "f"; is Boolean -> "b"; is String -> "s"; else -> null } ?: continue
            o.put(k, JSONArray().put(t).put(v))
        }
        store(ctx).edit().putString("p_$name", o.toString()).apply()
        if (name !in names(ctx)) setNames(ctx, names(ctx) + name)
    }

    /** Loads a setup; false when it is gone. */
    fun apply(ctx: Context, name: String): Boolean {
        val raw = store(ctx).getString("p_$name", null) ?: return false
        val o = JSONObject(raw)
        val e = main(ctx).edit()
        for (k in o.keys()) {
            if (k in EXCLUDE) continue          // older presets still carry some of these
            val a = o.getJSONArray(k)
            when (a.getString(0)) {
                "i" -> e.putInt(k, a.getInt(1)); "l" -> e.putLong(k, a.getLong(1))
                "f" -> e.putFloat(k, a.getDouble(1).toFloat()); "b" -> e.putBoolean(k, a.getBoolean(1))
                "s" -> e.putString(k, a.getString(1))
            }
        }
        e.apply()
        return true
    }

    /** Removes a preset. */
    fun delete(ctx: Context, name: String) {
        store(ctx).edit().remove("p_$name").apply()
        setNames(ctx, names(ctx) - name)
    }

    /** Gives a setup another name, in the same place. */
    fun rename(ctx: Context, from: String, to: String) {
        val raw = store(ctx).getString("p_$from", null) ?: return
        store(ctx).edit().remove("p_$from").putString("p_$to", raw).apply()
        setNames(ctx, names(ctx).map { if (it == from) to else it })
    }

    /** One place up or down in the list. */
    fun move(ctx: Context, name: String, up: Boolean) {
        val l = names(ctx).toMutableList(); val i = l.indexOf(name); val j = if (up) i - 1 else i + 1
        if (i < 0 || j !in l.indices) return
        l[i] = l[j]; l[j] = name; setNames(ctx, l)
    }
}
