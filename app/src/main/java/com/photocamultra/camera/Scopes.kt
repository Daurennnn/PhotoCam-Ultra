package com.photocamultra

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** What the Hist button shows in the corner of the picture. */
enum class Scope(val label: String, val short: String, val hint: String) {
    HISTOGRAM("Histogram", "Hist", "Histogram: dark tones on the left, bright on the right. The colours are red, green and blue, the white line is brightness"),
    WAVEFORM("Waveform", "Wave", "Waveform: left to right as in the picture, dark at the bottom, bright at the top. Red at the top is burnt out"),
    PARADE("RGB parade", "Parade", "RGB parade: a waveform each for red, green and blue. Equal heights mean a neutral grey"),
    VECTOR("Vectorscope", "Vector", "Vectorscope: direction is the colour, distance from the middle how strong it is. Skin lies along the line")
}

/** One finished reading: [bars] for the histogram (red, green, blue, brightness), otherwise a small picture. */
class ScopePic(val kind: Scope, val w: Int, val h: Int, val px: IntArray?, val bars: Array<FloatArray>?)

/** Works the scopes out from a small upright picture. Plain arithmetic, so it also runs in the tests on a computer. */
object Scopes {
    /** Brightness of a colour, as video measures it (Rec. 709). */
    private fun lum(p: Int) = (0.2126f * (p shr 16 and 255) + 0.7152f * (p shr 8 and 255) + 0.0722f * (p and 255)).toInt().coerceIn(0, 255)

    /** Computes a scope from a small upright sample of the live picture. [fine] = twice the detail in both directions, for a sample twice as large. */
    fun of(kind: Scope, px: IntArray, w: Int, h: Int, fine: Boolean = false): ScopePic { val z = if (fine) 2 else 1; return when (kind) {
        Scope.HISTOGRAM -> {
            // Fine: one bar for each of the 256 levels, evened out a little with the neighbours, because the camera leaves some levels empty.
            val n = if (fine) 256 else 64; val s = if (fine) 0 else 2; val b = Array(4) { FloatArray(n) }
            for (p in px) { b[0][(p shr 16 and 255) shr s]++; b[1][(p shr 8 and 255) shr s]++; b[2][(p and 255) shr s]++; b[3][lum(p) shr s]++ }
            if (fine) for (a in b) { val o = a.copyOf(); for (i in 1 until n - 1) { val i0 = max(1, i - 2); val i1 = min(n - 2, i + 2); var t = 0f; for (j in i0..i1) t += o[j]; a[i] = t / (i1 - i0 + 1) } }
            // One scale for all four, as square roots: small peaks at the ends matter most and would vanish otherwise.
            val top = sqrt(b.maxOf { it.max() }).coerceAtLeast(1f); for (a in b) for (i in 0 until n) a[i] = sqrt(a[i]) / top
            ScopePic(kind, n, 1, null, b) }
        Scope.WAVEFORM -> { val W = 128 * z; val H = 76 * z; val o = IntArray(W * H); trace(px, w, h, o, W, 0, W, H, 0xE4FFEE) { lum(it) }; ScopePic(kind, W, H, o, null) }
        Scope.PARADE -> { val W = 132 * z; val H = 76 * z; val o = IntArray(W * H)
            trace(px, w, h, o, W, 0, 42 * z, H, 0xFF6464) { it shr 16 and 255 }; trace(px, w, h, o, W, 45 * z, 42 * z, H, 0x64F078) { it shr 8 and 255 }; trace(px, w, h, o, W, 90 * z, 42 * z, H, 0x6E9BFF) { it and 255 }
            ScopePic(kind, W, H, o, null) }
        Scope.VECTOR -> { val S = 96 * z; val cnt = IntArray(S * S); val o = IntArray(S * S)
            for (p in px) { val (x, y) = place(p, S); cnt[y * S + x]++ }
            val k = 9000f * z * z / px.size
            for (y in 0 until S) for (x in 0 until S) { val c = cnt[y * S + x]; if (c == 0) continue
                // Every point in the colour it stands for.
                val u = (x - S / 2f) / (S / 2f) * REACH; val v = (S / 2f - y) / (S / 2f) * REACH; val l = 165f
                val r = l + 1.5748f * v; val g = l - 0.1873f * u - 0.4681f * v; val b = l + 1.8556f * u; fun q(f: Float) = f.toInt().coerceIn(40, 255)
                o[y * S + x] = (min(255f, 90 + 60 * c * k).toInt() shl 24) or (q(r) shl 16) or (q(g) shl 8) or q(b) }
            ScopePic(kind, S, S, o, null) }
    } }

    /** Colour strength at the edge of the vectorscope, of at most 128. */
    const val REACH = 112f
    /** Place of a colour on a vectorscope [s] pixels wide: blue to the right, red upwards (Rec. 709). */
    fun place(p: Int, s: Int): Pair<Int, Int> { val r = p shr 16 and 255; val g = p shr 8 and 255; val b = p and 255
        val cb = -0.1146f * r - 0.3854f * g + 0.5f * b; val cr = 0.5f * r - 0.4542f * g - 0.0458f * b
        return (s / 2f + cb / REACH * s / 2f).toInt().coerceIn(0, s - 1) to (s / 2f - cr / REACH * s / 2f).toInt().coerceIn(0, s - 1) }

    /** One waveform: every column of the picture becomes a column of dots, as high as they are bright and as clear as they are frequent. */
    private inline fun trace(px: IntArray, w: Int, h: Int, o: IntArray, W: Int, x0: Int, cols: Int, H: Int, colour: Int, value: (Int) -> Int) {
        val cnt = IntArray(cols * H)
        for (y in 0 until h) { val r = y * w; for (x in 0 until w) cnt[(H - 1 - value(px[r + x]) * (H - 1) / 255) * cols + x * cols / w]++ }
        val k = 60f * cols * H / (w * h).toFloat() / 1.6f
        for (y in 0 until H) for (x in 0 until cols) { val c = cnt[y * cols + x]; if (c > 0) o[y * W + x0 + x] = (min(255f, 45 + k * c).toInt() shl 24) or (if (y == 0) 0xFF4040 else colour) }
    }
}

/** Draws a [ScopePic] in the corner of the picture. */
class ScopePaint(ctx: Context) {
    private val u = ctx.dp(1f)
    private val back = Paint().apply { color = 0x99000000.toInt() }
    private val grid = Paint().apply { color = 0x38FFFFFF; strokeWidth = u }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x55FFFFFF; style = Paint.Style.STROKE; strokeWidth = u }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN) }
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.2f * u; color = 0xE6FFFFFF.toInt() }
    private val clip = Paint()
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xB3FFFFFF.toInt(); textSize = 7.5f * u; textAlign = Paint.Align.CENTER }
    private val smooth = Paint(Paint.FILTER_BITMAP_FLAG)
    private val path = Path(); private var bmp: Bitmap? = null

    /** Width of this scope on the screen. */
    fun width(k: Scope) = when (k) { Scope.HISTOGRAM -> 120f; Scope.WAVEFORM -> 132f; Scope.PARADE -> 148f; Scope.VECTOR -> 96f } * u
    /** Height of this scope on the screen. */
    fun height(k: Scope) = when (k) { Scope.HISTOGRAM -> 56f; Scope.VECTOR -> 96f; else -> 76f } * u

    /** Draws a computed scope with its scale. */
    fun draw(c: Canvas, s: ScopePic, x: Float, y: Float) {
        val w = width(s.kind); val h = height(s.kind); c.drawRect(x, y, x + w, y + h, back)
        s.bars?.let { b -> val n = s.w
            c.saveLayer(x, y, x + w, y + h, null)
            for (k in 0..2) { path.reset(); path.moveTo(x, y + h); for (i in 0 until n) path.lineTo(x + w * i / (n - 1), y + h - b[k][i] * h * 0.96f); path.lineTo(x + w, y + h); path.close(); fill.color = RGB[k]; c.drawPath(path, fill) }
            c.restore()
            path.reset(); for (i in 0 until n) { val px = x + w * i / (n - 1); val py = y + h - b[3][i] * h * 0.96f; if (i == 0) path.moveTo(px, py) else path.lineTo(px, py) }; c.drawPath(path, edge)
            // Burnt out: a bar at the right edge in each colour that has reached the end.
            for (k in 0..2) if ((n - n / 64 until n).maxOf { b[k][it] } > 0.08f) { clip.color = RGB[k] or 0xFF000000.toInt(); c.drawRect(x + w - 3 * u, y + h * k / 3, x + w, y + h * (k + 1) / 3, clip) }
            return }
        val px = s.px ?: return
        val m = bmp?.takeIf { it.width == s.w && it.height == s.h } ?: Bitmap.createBitmap(s.w, s.h, Bitmap.Config.ARGB_8888).also { bmp = it }
        m.setPixels(px, 0, s.w, 0, 0, s.w, s.h)
        if (s.kind == Scope.VECTOR) { val cx = x + w / 2; val cy = y + h / 2; val r = w / 2
            c.drawCircle(cx, cy, r * 0.96f, ring); c.drawLine(cx - r, cy, cx + r, cy, grid); c.drawLine(cx, cy - r, cx, cy + r, grid)
            // Skin of every tone has nearly the same hue; only its strength differs.
            c.drawLine(cx, cy, cx - 0.545f * r * 0.96f, cy - 0.839f * r * 0.96f, ring)
            for ((name, p) in TARGETS) { val (tx, ty) = Scopes.place(p, 1000); val ax = x + w * tx / 1000; val ay = y + h * ty / 1000; c.drawRect(ax - 3 * u, ay - 3 * u, ax + 3 * u, ay + 3 * u, ring)
                c.drawText(name, ax + (if (ax > cx) -8 else 8) * u, ay + 2.6f * u, text) }
        } else { for (f in LINES) c.drawLine(x, y + h * f, x + w, y + h * f, grid) }
        c.drawBitmap(m, null, RectF(x, y, x + w, y + h), smooth)
    }
    private companion object {
        val RGB = intArrayOf(0xC8E04848.toInt(), 0xC83CC85A.toInt(), 0xC84878F0.toInt())
        val LINES = floatArrayOf(0.01f, 0.25f, 0.5f, 0.75f, 0.99f)
        /** Full colours at 75 %, where the colour bars of a test picture would lie. */
        val TARGETS = listOf("R" to 0xBF0000, "Y" to 0xBFBF00, "G" to 0x00BF00, "C" to 0x00BFBF, "B" to 0x0000BF, "M" to 0xBF00BF)
    }
}
