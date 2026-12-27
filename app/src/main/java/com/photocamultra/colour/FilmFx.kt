package com.photocamultra

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * What a colour table can't do: the parts of the film look that depend on the neighbouring pixels or the place in the
 * picture. Amounts 0..100. The live picture shows the same effects (GlPreview), dust and date only appear in the photo.
 */
data class FilmFx(
    /** Grain, strongest in the mid-tones as on film. */
    val grain: Int = 0, val coarse: Float = 1f,
    /** Red-orange glow around lamps: light that went through the film and came back from its base. */
    val halation: Int = 0,
    /** Soft veil of light around everything bright. */
    val glow: Int = 0,
    val vignette: Int = 0,
    /** Light that got into the camera back: 0 = none. */
    val leak: Int = 0, val dust: Int = 0,
    /** Orange date in the corner. */
    val date: String = "",
    /** Decides where grain, leak and dust land; the same photo always looks the same. */
    val seed: Int = 0
) {
    val isNone get() = grain + halation + glow + vignette + leak + dust == 0 && date.isEmpty()
    override fun toString() = "$grain;$coarse;$halation;$glow;$vignette;$leak;$dust;$date;$seed"

    companion object {
        fun parse(s: String?): FilmFx? = runCatching { val p = s!!.split(';'); FilmFx(p[0].toInt(), p[1].toFloat(), p[2].toInt(), p[3].toInt(), p[4].toInt(), p[5].toInt(), p[6].toInt(), p[7], p[8].toInt()) }.getOrNull()?.takeIf { !it.isNone }

        /** Names of the choices in Settings: 0 follows the film, 1 is off, the rest are fixed amounts. */
        val LEVELS = listOf("As the film", "Off", "Light", "Medium", "Strong")
        /** Effects for the next photo, from the chosen film and the settings; null = none. */
        fun of(p: Prefs, look: Look, shot: Boolean = true): FilmFx? {
            if (!p.fxOn) return null
            fun lv(k: Int, own: Int, m: Int) = when (k) { 0 -> own; 1 -> 0; 2 -> m / 3; 3 -> m * 2 / 3; else -> m }
            return FilmFx(lv(p.fxGrain, look.grain, 80), look.coarse, lv(p.fxHalation, look.halation, 90), lv(p.fxGlow, look.glow, 60), lv(p.fxVignette, look.vignette, 60),
                listOf(0, 40, 75)[p.fxLeak.coerceIn(0, 2)], listOf(0, 35, 80)[p.fxDust.coerceIn(0, 2)],
                if (p.fxDate && shot) SimpleDateFormat("''yy  M  d", Locale.US).format(Date()) else "", if (shot) (System.nanoTime() and 0x7FFFFFFF).toInt() else 1).takeIf { !it.isNone }
        }

        /** Colours (table with 33 steps, or null) and effects into a JPEG. [frame] = the part that stays after cropping. */
        fun jpeg(jpeg: ByteArray, quality: Int, lut: CubeLut?, fx: FilmFx?, tag: Int, frame: ((Int, Int) -> IntArray)?): ByteArray {
            if (lut == null && fx == null) return jpeg
            val b = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size, BitmapFactory.Options().apply { inMutable = true }) ?: return jpeg
            bake(b, lut, fx, frame?.invoke(b.width, b.height), tag)
            val o = ByteArrayOutputStream(jpeg.size); b.compress(Bitmap.CompressFormat.JPEG, quality, o); b.recycle(); return o.toByteArray()
        }
        /** Into a changeable bitmap. [tag] = its EXIF orientation, for the date. */
        fun bake(b: Bitmap, lut: CubeLut?, fx: FilmFx?, frame: IntArray? = null, tag: Int = 1) {
            FilmPrint(b.width, b.height, lut, fx, frame ?: intArrayOf(0, 0, b.width, b.height), { y, n, px -> synchronized(b) { b.getPixels(px, 0, b.width, 0, y, b.width, n) } }, { y, n, px -> synchronized(b) { b.setPixels(px, 0, b.width, 0, y, b.width, n) } }).run()
            if (fx != null && fx.date.isNotEmpty()) stamp(b, fx.date, frame ?: intArrayOf(0, 0, b.width, b.height), tag)
        }
        private fun stamp(b: Bitmap, text: String, f: IntArray, tag: Int) {
            val deg = when (tag) { 6 -> 90; 3 -> 180; 8 -> 270; else -> 0 }; val side = deg % 180 != 0
            val w = (if (side) f[3] else f[2]).toFloat(); val h = (if (side) f[2] else f[3]).toFloat(); val s = min(w, h)
            val c = Canvas(b); c.translate(f[0] + f[2] / 2f, f[1] + f[3] / 2f); c.rotate(-deg.toFloat())
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = s * 0.036f; typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD); textAlign = Paint.Align.RIGHT; color = Color.rgb(255, 150, 50); setShadowLayer(s * 0.010f, 0f, 0f, Color.rgb(255, 70, 10)) }
            c.drawText(text, w / 2 - s * 0.055f, h / 2 - s * 0.055f, p)
        }
    }
}

/** Applies colours and effects to a picture of any size, slice by slice on all cores. */
class FilmPrint(private val w: Int, private val h: Int, private val lut: CubeLut?, private val fx: FilmFx?, private val f: IntArray,
                private val read: (Int, Int, IntArray) -> Unit, private val write: (Int, Int, IntArray) -> Unit) {
    private val T = lut?.table; private val long = max(f[2], f[3]).toFloat()

    /** Colour between the eight nearest entries of the table, so smooth skies stay smooth. */
    private fun colour(t: IntArray, p: Int, o: IntArray) {
        val r = (p shr 16 and 255) * 32; val g = (p shr 8 and 255) * 32; val b = (p and 255) * 32
        val r0 = min(31, r / 255); val g0 = min(31, g / 255); val b0 = min(31, b / 255); val fr = r - r0 * 255; val fg = g - g0 * 255; val fb = b - b0 * 255
        // Tetrahedra: only four of the eight are needed, and greys stay exactly grey.
        val i = (b0 * 33 + g0) * 33 + r0; val c0 = t[i]; val c3 = t[i + 1 + 33 + 1089]; val c1: Int; val c2: Int; val a: Int; val m: Int; val z: Int
        if (fr >= fg) { if (fg >= fb) { c1 = t[i + 1]; c2 = t[i + 34]; a = fr; m = fg; z = fb } else if (fr >= fb) { c1 = t[i + 1]; c2 = t[i + 1090]; a = fr; m = fb; z = fg } else { c1 = t[i + 1089]; c2 = t[i + 1090]; a = fb; m = fr; z = fg } }
        else { if (fb >= fg) { c1 = t[i + 1089]; c2 = t[i + 1122]; a = fb; m = fg; z = fr } else if (fb >= fr) { c1 = t[i + 33]; c2 = t[i + 1122]; a = fg; m = fb; z = fr } else { c1 = t[i + 33]; c2 = t[i + 34]; a = fg; m = fr; z = fb } }
        var s = 16; for (k in 0..2) { o[k] = (255 - a) * (c0 shr s and 255) + (a - m) * (c1 shr s and 255) + (m - z) * (c2 shr s and 255) + z * (c3 shr s and 255); s -= 8 }     // 0..255·255
    }

    // Light spreading out, on a small copy of the picture.
    private var sw = 0; private var sh = 0; private var step = 1; private var hal: FloatArray? = null; private var glo: FloatArray? = null
    /** Makes the blurred copies for halation and glow from a small version of the picture. */
    private fun spread() {
        val x = fx ?: return; if (x.halation == 0 && x.glow == 0) return
        step = max(1, (long / 500).roundToInt()); sw = (w + step - 1) / step; sh = (h + step - 1) / step
        val hot = FloatArray(sw * sh); val lum = FloatArray(sw * sh)
        Par.rows(sh, 4) { a, b -> val px = IntArray(w * step); for (j in a until b) { val n = min(step, h - j * step); read(j * step, n, px)
            for (i in 0 until sw) { var s = 0f; var q = 0f; var c = 0; val e = min(w, (i + 1) * step); val sk = max(1, step / 3); var y = 0
                while (y < n) { var k = i * step; while (k < e) { val p = px[y * w + k]; val v = (0.35f * (p shr 16 and 255) + 0.5f * (p shr 8 and 255) + 0.15f * (p and 255)) / 255f; q += v * v
                    val u = ((v - 0.74f) / 0.24f).coerceIn(0f, 1f); s += u * u * (3 - 2 * u); c++; k += sk }; y += sk }
                hot[j * sw + i] = s / c; lum[j * sw + i] = q / c } } }
        if (x.halation > 0) hal = blur(hot, max(1, (long * 0.0045f / step).roundToInt()))
        if (x.glow > 0) glo = blur(FloatArray(sw * sh) { hot[it] * 0.7f + lum[it] * 0.3f }, max(2, (long * 0.016f / step).roundToInt()))
    }
    /** Three box blurs ≈ a round, soft one. */
    private fun blur(s: FloatArray, r: Int): FloatArray { var a = s; var b = FloatArray(s.size); val k = 1f / (2 * r + 1)
        repeat(3) {
            Par.rows(sh) { p, q -> for (y in p until q) { val o = y * sw; var c = 0f; for (i in -r..r) c += a[o + i.coerceIn(0, sw - 1)]; for (x in 0 until sw) { b[o + x] = c * k; c += a[o + min(sw - 1, x + r + 1)] - a[o + max(0, x - r)] } } }
            val c1 = if (it == 0) FloatArray(s.size) else a
            Par.rows(sw) { p, q -> for (x in p until q) { var c = 0f; for (i in -r..r) c += b[i.coerceIn(0, sh - 1) * sw + x]; for (y in 0 until sh) { c1[y * sw + x] = c * k; c += b[min(sh - 1, y + r + 1) * sw + x] - b[max(0, y - r) * sw + x] } } }
            a = c1 }
        return a }
    /** Value of a small blurred copy at a place of the full picture. */
    private fun small(m: FloatArray, x: Int, y: Int): Float { val fx = ((x + 0.5f) / step - 0.5f).coerceIn(0f, sw - 1.001f); val fy = ((y + 0.5f) / step - 0.5f).coerceIn(0f, sh - 1.001f); val i = fx.toInt(); val j = fy.toInt(); val u = fx - i; val v = fy - j; val o = j * sw + i
        val r = if (i + 1 < sw) 1 else 0; val d = if (j + 1 < sh) sw else 0
        return (m[o] * (1 - u) + m[o + r] * u) * (1 - v) + (m[o + d] * (1 - u) + m[o + d + r] * u) * v }

    /** The whole picture, slice by slice: colours, vignette, halation, glow, leak, grain, dust. */
    fun run() {
        spread()
        val x = fx; val t = T; val gr = if (x != null && x.grain > 0) grainTile() else null
        // Grain has a size on the film, not in pixels: it scales with the resolution.
        val gs = if (x == null) 1f else 3200f / long / x.coarse; val rnd = java.util.Random((x?.seed ?: 0).toLong()); val ox = rnd.nextInt(512); val oy = rnd.nextInt(512); val leak = Leak(rnd); val ga = (x?.grain ?: 0) / 100f * 30f
        val hA = (x?.halation ?: 0) / 100f; val gA = (x?.glow ?: 0) / 100f; val vA = (x?.vignette ?: 0) / 100f; val lA = (x?.leak ?: 0) / 100f; val cx = f[0] + f[2] / 2f; val cy = f[1] + f[3] / 2f; val hd = sqrt(f[2] * f[2].toFloat() + f[3] * f[3]) / 2
        val slice = 32
        Par.rows((h + slice - 1) / slice, 1) { a, b -> val px = IntArray(w * slice); val o = IntArray(3); val lk = FloatArray(3)
            for (j in a until b) { val y0 = j * slice; val n = min(slice, h - y0); read(y0, n, px)
                for (y in y0 until y0 + n) for (i in 0 until w) { val k = (y - y0) * w + i; val p = px[k]
                    var r: Float; var g: Float; var l: Float
                    if (t != null) { colour(t, p, o); r = o[0] / 255f; g = o[1] / 255f; l = o[2] / 255f } else { r = (p shr 16 and 255).toFloat(); g = (p shr 8 and 255).toFloat(); l = (p and 255).toFloat() }
                    if (x != null) {
                        if (vA > 0) { val dx = (i - cx) / hd; val dy = (y - cy) / hd; val d = dx * dx + dy * dy; val v = 1 - vA * 0.85f * smooth((d - 0.12f) / 0.95f); r *= v; g *= v; l *= v }
                        // Light adds up like a second exposure ("screen"): never clips.
                        hal?.let { m -> val q = min(1f, small(m, i, y) * 1.7f) * hA; r += (255 - r) * q * 0.92f; g += (255 - g) * q * 0.30f; l += (255 - l) * q * 0.07f }
                        glo?.let { m -> val q = min(1f, small(m, i, y) * 1.2f) * gA * 0.55f; r += (255 - r) * q; g += (255 - g) * q * 0.95f; l += (255 - l) * q * 0.86f }
                        if (lA > 0) { leak.at((i - f[0]) / f[2].toFloat(), (y - f[1]) / f[3].toFloat(), lk); r += (255 - r) * lk[0] * lA; g += (255 - g) * lk[1] * lA; l += (255 - l) * lk[2] * lA }
                        if (gr != null) { val e = ((0.3f * r + 0.6f * g + 0.1f * l) / 255f).coerceIn(0f, 1f); val m = ga * (0.30f + 2.8f * e * (1 - e)) * (1 - 0.35f * e)
                            val u = i * gs + ox; val v = y * gs + oy; val z = noise(gr, u, v); r += m * (z + 0.22f * noise(gr, u + 131, v + 57)); g += m * (z + 0.10f * noise(gr, u + 77, v + 211)); l += m * (z + 0.30f * noise(gr, u + 303, v + 19)) }
                    }
                    px[k] = (p and 0xFF000000.toInt()) or (c8(r) shl 16) or (c8(g) shl 8) or c8(l) }
                write(y0, n, px) } }
        if (x != null && x.dust > 0) dust(rnd, x.dust / 100f)
    }
    /** 0..1 to 0..255. */
    private fun c8(v: Float) = (v + 0.5f).toInt().coerceIn(0, 255)
    /** Soft step from 0 to 1. */
    private fun smooth(v: Float): Float { val t = v.coerceIn(0f, 1f); return t * t * (3 - 2 * t) }
    /** Grain value between four grain points. */
    private fun noise(g: FloatArray, x: Float, y: Float): Float { val i = x.toInt(); val j = y.toInt(); val u = x - i; val v = y - j; val a = (j and 511) shl 9; val b = (j + 1 and 511) shl 9; val c = i and 511; val d = i + 1 and 511
        return (g[a + c] * (1 - u) + g[a + d] * u) * (1 - v) + (g[b + c] * (1 - u) + g[b + d] * u) * v }

    /** Warm light from one edge, with an uneven border. */
    private class Leak(r: java.util.Random) { val a = r.nextInt(4); val p = 0.15f + 0.7f * r.nextFloat(); val s = 0.10f + 0.14f * r.nextFloat(); val q = 0.18f + 0.30f * r.nextFloat(); val k = r.nextFloat() * 6
        fun at(x: Float, y: Float, o: FloatArray) { val d = when (a) { 0 -> x; 1 -> 1 - x; 2 -> y; else -> 1 - y }; val e = if (a < 2) y else x
            val wv = 1 + 0.25f * sin(e * 9 + k) + 0.12f * cos(e * 23 + k * 2); val v = exp(-d / (s * wv)) * exp(-(e - p) * (e - p) / (2 * q * q)); o[0] = min(1f, v * 1.15f); o[1] = min(1f, v * v * 0.72f); o[2] = v * v * v * 0.22f } }

    /** Specks, hairs and fine scratches. */
    private fun dust(r: java.util.Random, amount: Float) {
        val marks = HashMap<Int, Int>(); fun dot(x: Float, y: Float, a: Float) { val i = x.toInt(); val j = y.toInt(); if (i in 0 until w && j in 0 until h) { val k = j * w + i; marks[k] = max(marks[k] ?: 0, (a * 255).toInt()) } }
        val u = max(1f, long / 2400f)
        repeat((40 * amount).toInt()) { val x = f[0] + r.nextFloat() * f[2]; val y = f[1] + r.nextFloat() * f[3]; val s = u * (0.8f + 2.2f * r.nextFloat() * r.nextFloat()); val a = 0.35f + 0.45f * r.nextFloat()
            var dy = -s; while (dy <= s) { var dx = -s; while (dx <= s) { if (dx * dx + dy * dy <= s * s) dot(x + dx, y + dy, a); dx++ }; dy++ } }
        repeat((7 * amount).toInt() + 1) { var x = f[0] + r.nextFloat() * f[2]; var y = f[1] + r.nextFloat() * f[3]; var d = r.nextFloat() * 6.28f; val bend = (r.nextFloat() - 0.5f) * 0.05f; val a = 0.25f + 0.3f * r.nextFloat()
            repeat((u * (30 + 90 * r.nextFloat())).toInt()) { for (j in 0..u.toInt()) dot(x + j, y, a); x += cos(d); y += sin(d); d += bend / u } }
        repeat((3 * amount).toInt()) { val x = f[0] + r.nextFloat() * f[2]; val y0 = f[1] + r.nextFloat() * f[3] * 0.6f; val n = (f[3] * (0.2f + 0.5f * r.nextFloat())).toInt(); for (j in 0 until n) for (i in 0 until max(1, (u * 0.7f).toInt())) dot(x + i + sin(j / (90f * u)) * u, y0 + j, 0.22f) }
        val row = IntArray(w); for ((y, l) in marks.keys.groupBy { it / w }) { read(y, 1, row); for (k in l) { val i = k - y * w; val a = marks[k]!! / 255f; val p = row[i]
            fun m(s: Int) = c8((p shr s and 255).let { it + (238 - it) * a }) shl s
            row[i] = (p and 0xFF000000.toInt()) or m(16) or m(8) or m(0) }; write(y, 1, row) }
    }

    companion object {
        private var tile: FloatArray? = null
        /** 512×512 of film grain that repeats without a seam: random points, softened so they clump. */
        @Synchronized fun grainTile(): FloatArray = tile ?: run {
            val r = java.util.Random(7); val n = 512; var a = FloatArray(n * n) { r.nextGaussian().toFloat() }; val k = floatArrayOf(0.25f, 0.5f, 0.25f)
            val fine = a; val b = FloatArray(n * n); for (y in 0 until n) for (x in 0 until n) { var s = 0f; for (i in -1..1) s += k[i + 1] * a[y * n + (x + i and 511)]; b[y * n + x] = s }
            val c = FloatArray(n * n); for (y in 0 until n) for (x in 0 until n) { var s = 0f; for (i in -1..1) s += k[i + 1] * b[(y + i and 511) * n + x]; c[y * n + x] = s }
            a = FloatArray(n * n) { c[it] + 0.18f * fine[it] }; var v = 0.0; for (e in a) v += e * e; val g = (1 / sqrt(v / a.size)).toFloat(); for (i in a.indices) a[i] = (a[i] * g).coerceIn(-2.6f, 2.6f); a }.also { tile = it }
    }
}
