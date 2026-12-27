package com.photocamultra

import android.content.Context
import android.net.Uri
import java.io.File
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * A 3D colour lookup table. Imported files of other kinds are turned into one (see read). Values are 0..1 RGB,
 * red changing fastest. Applied to the live preview, JPEGs and previews; RAW data is never changed.
 */
class CubeLut(val name: String, val n: Int, val data: FloatArray) {

    /** Trilinear lookup; rgb in/out 0..1. */
    fun apply(rgb: FloatArray) {
        val m = n - 1f
        val r = rgb[0].coerceIn(0f, 1f) * m; val g = rgb[1].coerceIn(0f, 1f) * m; val b = rgb[2].coerceIn(0f, 1f) * m
        val r0 = floor(r).toInt().coerceAtMost(n - 2).coerceAtLeast(0); val g0 = floor(g).toInt().coerceAtMost(n - 2).coerceAtLeast(0); val b0 = floor(b).toInt().coerceAtMost(n - 2).coerceAtLeast(0)
        val fr = r - r0; val fg = g - g0; val fb = b - b0
        for (c in 0..2) {
            fun v(ri: Int, gi: Int, bi: Int) = data[((bi * n + gi) * n + ri) * 3 + c]
            val c00 = v(r0, g0, b0) * (1 - fr) + v(r0 + 1, g0, b0) * fr
            val c10 = v(r0, g0 + 1, b0) * (1 - fr) + v(r0 + 1, g0 + 1, b0) * fr
            val c01 = v(r0, g0, b0 + 1) * (1 - fr) + v(r0 + 1, g0, b0 + 1) * fr
            val c11 = v(r0, g0 + 1, b0 + 1) * (1 - fr) + v(r0 + 1, g0 + 1, b0 + 1) * fr
            val c0 = c00 * (1 - fg) + c10 * fg; val c1 = c01 * (1 - fg) + c11 * fg
            rgb[c] = (c0 * (1 - fb) + c1 * fb).coerceIn(0f, 1f)
        }
    }

    /** A copy at most [max] points per side (the live preview packs the table into one texture). */
    fun resized(max: Int): CubeLut {
        if (n <= max) return this
        val k = max; val out = FloatArray(k * k * k * 3); val t = FloatArray(3)
        for (b in 0 until k) for (g in 0 until k) for (r in 0 until k) {
            t[0] = r / (k - 1f); t[1] = g / (k - 1f); t[2] = b / (k - 1f); apply(t)
            val o = ((b * k + g) * k + r) * 3; out[o] = t[0]; out[o + 1] = t[1]; out[o + 2] = t[2]
        }
        return CubeLut(name, k, out)
    }

    val table: IntArray by lazy {
        // 33³ results; FilmPrint blends between them.
        val k = 33; val tab = IntArray(k * k * k); val t = FloatArray(3)
        for (bi in 0 until k) for (gi in 0 until k) for (ri in 0 until k) {
            t[0] = ri / (k - 1f); t[1] = gi / (k - 1f); t[2] = bi / (k - 1f); apply(t)
            tab[(bi * k + gi) * k + ri] = ((t[0] * 255 + 0.5f).toInt() shl 16) or ((t[1] * 255 + 0.5f).toInt() shl 8) or (t[2] * 255 + 0.5f).toInt()
        }
        tab
    }

    companion object {
        /** Largest table kept in the app; bigger ones are resized. More points than this can't be seen in a photo. */
        private const val KEEP = 65

        /**
         * Reads a LUT of any common kind and turns it into a 3D table: 3D .cube of any size, 1D .cube (tone curves),
         * 1D + 3D .cube, .3dl, and HaldCLUT pictures (PNG, JPG). Throws with a readable message when it isn't a LUT.
         */
        fun read(name: String, bytes: ByteArray): CubeLut {
            val png = bytes.size > 8 && (bytes[0] == 0x89.toByte() && bytes[1] == 'P'.code.toByte() || bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte())
            if (png) return hald(name, bytes)
            val u16 = bytes.size > 2 && (bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte() || bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte())
            val text = bytes.toString(if (u16) Charsets.UTF_16 else Charsets.UTF_8).removePrefix("\uFEFF")
            return if (Regex("LUT_[13]D_SIZE", RegexOption.IGNORE_CASE).containsMatchIn(text)) parse(name, text) else threeDl(name, text)
        }

        /** .cube text, with a 1D table, a 3D table or both (the 1D one comes first). */
        fun parse(name: String, text: String): CubeLut {
            var n1 = 0; var n3 = 0; val dmin = floatArrayOf(0f, 0f, 0f); val dmax = floatArrayOf(1f, 1f, 1f); var r1 = 0f to 1f; var r3 = 0f to 1f
            val vals = ArrayList<Float>()
            for (raw in text.lineSequence()) {
                val l = raw.substringBefore('#').trim(); if (l.isEmpty()) continue
                val p = l.split(' ', '\t', ',', ';').filter { it.isNotEmpty() }; fun f(i: Int) = p[i].replace(',', '.').toFloat()
                when (p[0].uppercase()) {
                    "LUT_1D_SIZE" -> n1 = p[1].toInt()
                    "LUT_3D_SIZE" -> n3 = p[1].toInt()
                    "DOMAIN_MIN" -> for (c in 0..2) dmin[c] = f(c + 1)
                    "DOMAIN_MAX" -> for (c in 0..2) dmax[c] = f(c + 1)
                    "LUT_1D_INPUT_RANGE" -> r1 = f(1) to f(2)
                    "LUT_3D_INPUT_RANGE" -> r3 = f(1) to f(2)
                    else -> if (p[0].toFloatOrNull() != null) for (c in 0..2) vals.add(f(if (p.size >= 3) c else 0))
                }
            }
            require(n1 > 1 || n3 > 1) { "it isn't a LUT" }
            require(n3 <= 256) { "it has too many points (${n3}³)" }
            require(vals.size >= (n1 + n3 * n3 * n3) * 3) { "the file is incomplete (${vals.size / 3} of ${n1 + n3 * n3 * n3} entries)" }
            // The domain says which input values the table covers; ours are always 0..1.
            val first = if (n1 > 1) r1 else null; val lo = FloatArray(3) { dmin[it] + r3.first }; val hi = FloatArray(3) { if (r3 != 0f to 1f) r3.second else dmax[it] }
            val cube = if (n3 > 1) CubeLut(name, n3, FloatArray(n3 * n3 * n3 * 3) { vals[n1 * 3 + it].coerceIn(0f, 1f) }) else null
            val plain = n1 < 2 && lo.all { it == 0f } && hi.all { it == 1f }
            if (plain) return cube!!.resized(KEEP)
            return sample(name, if (cube == null) 33 else n3.coerceIn(33, KEEP)) { t ->
                if (n1 > 1) for (c in 0..2) { val a = if (cube == null) lo[c] else first!!.first; val b = if (cube == null && first!!.second == 1f) hi[c] else first!!.second
                    val x = ((t[c] - a) / (b - a)).coerceIn(0f, 1f) * (n1 - 1); val k = min(n1 - 2, x.toInt()); t[c] = vals[k * 3 + c] + (vals[k * 3 + 3 + c] - vals[k * 3 + c]) * (x - k) }
                if (cube != null) { for (c in 0..2) t[c] = (t[c] - lo[c]) / (hi[c] - lo[c]); cube.apply(t) } }
        }

        /** .3dl: a line of input steps, then whole numbers with blue changing fastest. */
        private fun threeDl(name: String, text: String): CubeLut {
            val v = ArrayList<Int>()
            for (raw in text.lineSequence()) { val p = raw.substringBefore('#').trim().split(' ', '\t').filter { it.isNotEmpty() }
                if (p.size == 3) { val q = p.map { it.toIntOrNull() }; if (q.all { it != null }) q.forEach { v.add(it!!) } } }
            val n = Math.cbrt(v.size / 3.0).roundToInt()
            require(n in 2..129 && n * n * n * 3 == v.size) { "it isn't a LUT this app knows (.cube, .3dl or a HaldCLUT picture)" }
            val top = v.max(); val full = listOf(255, 1023, 4095, 65535).first { it >= top || it == 65535 }.toFloat()
            return CubeLut(name, n, FloatArray(v.size) { i -> val c = i % 3; val k = i / 3; val r = k % n; val g = k / n % n; val b = k / n / n; v[((r * n + g) * n + b) * 3 + c] / full }).resized(KEEP)
        }

        /** HaldCLUT: a square picture holding every colour in a row, as used by RawTherapee, darktable and G'MIC. */
        private fun hald(name: String, bytes: ByteArray): CubeLut {
            val o = android.graphics.BitmapFactory.Options().apply { inScaled = false; inPremultiplied = false }
            val b = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o) ?: throw IllegalArgumentException("the picture can't be opened")
            val n = Math.cbrt(b.width.toDouble() * b.height).roundToInt()
            require(n in 4..256 && n * n * n == b.width * b.height) { "it is a normal picture, not a HaldCLUT" }
            val px = IntArray(b.width * b.height); b.getPixels(px, 0, b.width, 0, 0, b.width, b.height); b.recycle()
            return CubeLut(name, n, FloatArray(px.size * 3) { ((px[it / 3] shr (16 - 8 * (it % 3))) and 255) / 255f }).resized(KEEP)
        }

        private inline fun sample(name: String, k: Int, f: (FloatArray) -> Unit): CubeLut {
            val out = FloatArray(k * k * k * 3); val t = FloatArray(3); var o = 0
            for (b in 0 until k) for (g in 0 until k) for (r in 0 until k) { t[0] = r / (k - 1f); t[1] = g / (k - 1f); t[2] = b / (k - 1f); f(t); for (c in 0..2) out[o++] = t[c].coerceIn(0f, 1f) }
            return CubeLut(name, k, out)
        }

        /** Film-maker LUTs often expect flat "log" footage. The picture is turned into that log first, so the LUT fits a photo. */
        val INPUTS = listOf("Normal picture (sRGB, Rec.709)", "Cineon / film log", "ARRI LogC3", "Sony S-Log3", "Panasonic V-Log", "Fuji F-Log")
        fun forInput(l: CubeLut, input: Int): CubeLut = if (input == 0) l else sample(l.name, l.n.coerceAtLeast(33)) { t ->
            for (c in 0..2) { val e = t[c]; val x = (if (e <= 0.04045f) e / 12.92f else Math.pow((e + 0.055) / 1.055, 2.4).toFloat()).toDouble() * 0.9
                fun lg(v: Double) = Math.log10(v)
                t[c] = when (input) {
                    1 -> (685 + 300 * lg(x * (1 - 0.0108) + 0.0108)) / 1023
                    2 -> if (x > 0.010591) 0.247190 * lg(5.555556 * x + 0.052272) + 0.385537 else 5.367655 * x + 0.092809
                    3 -> if (x >= 0.01125) (420 + lg((x + 0.01) / 0.19) * 261.5) / 1023 else (x * (171.2102946929 - 95) / 0.01125 + 95) / 1023
                    4 -> if (x >= 0.01) 0.241514 * lg(x + 0.00873) + 0.598206 else 5.6 * x + 0.125
                    else -> if (x >= 0.00089) 0.344676 * lg(0.555556 * x + 0.009468) + 0.790453 else 8.735631 * x + 0.092864
                }.toFloat() }
            l.apply(t) }
        /** Guess from the file name; null = a normal LUT, no need to ask. */
        fun looksLog(name: String): Int? { val s = name.lowercase()
            return when { Regex("cineon|2383|2393|3510|3513|3521").containsMatchIn(s) -> 1; "logc" in s || "alexa" in s || "arri" in s -> 2; Regex("s-?_?log").containsMatchIn(s) -> 3
                Regex("v-?_?log").containsMatchIn(s) -> 4; Regex("f-?_?log").containsMatchIn(s) -> 5; Regex("(^|[ _.-])log").containsMatchIn(s) -> 1; else -> null } }

        private fun dir(ctx: Context) = File(ctx.filesDir, "luts").apply { mkdirs() }
        fun names(ctx: Context): List<String> = dir(ctx).listFiles()?.filter { it.name.endsWith(".cube") }?.map { it.name.removeSuffix(".cube") }?.sorted() ?: emptyList()
        private val cache = HashMap<String, CubeLut>()
        fun load(ctx: Context, name: String): CubeLut? = synchronized(cache) {
            cache[name] ?: runCatching { parse(name, File(dir(ctx), "$name.cube").readText()) }.getOrNull()?.also { cache[name] = it }
        }
        /** Reads a picked file; [save] keeps it. */
        fun open(ctx: Context, uri: Uri): CubeLut {
            val bytes = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: throw IllegalArgumentException("the file can't be read")
            val shown = runCatching { ctx.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } }.getOrNull()
            val file = shown ?: (uri.lastPathSegment ?: "LUT").substringAfterLast('/').substringAfterLast(':')
            val name = file.replace(Regex("\\.(cube|3dl|png|jpe?g|txt)$", RegexOption.IGNORE_CASE), "").replace(Regex("[^A-Za-z0-9 _.-]"), "_").take(40).ifBlank { "LUT" }
            return read(name, bytes)
        }
        /** Written as a plain 3D .cube, whatever it was before. */
        fun save(ctx: Context, l: CubeLut) {
            val sb = StringBuilder(l.data.size * 9).append("LUT_3D_SIZE ").append(l.n).append('\n')
            for (i in l.data.indices) { val v = (l.data[i] * 100000 + 0.5f).toInt(); sb.append(if (v >= 100000) "1.00000" else "0." + v.toString().padStart(5, '0')).append(if (i % 3 == 2) '\n' else ' ') }
            File(dir(ctx), "${l.name}.cube").writeText(sb.toString())
            synchronized(cache) { cache.remove(l.name) }
            Prefs(ctx).setHidden("lut:${l.name}", false)          // new filters always start on the visible list
        }
        fun delete(ctx: Context, name: String) { File(dir(ctx), "$name.cube").delete(); Prefs(ctx).setHidden("lut:$name", false); synchronized(cache) { cache.remove(name) } }
    }
}
