package com.photocamultra

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Film looks. Two kinds, used the same way everywhere:
 *   film = true – a colour table made from real film (assets/films/NAME.film), by Pat David and Juan Melara (cinema print). Source: github.com/cyangraphics/clut, licence
 *                 CC BY-SA 4.0; smoothed and resized by tools/bake_films.py. Film names say which film a table imitates.
 *   otherwise   – a recipe in four steps: 1 layers (richness), 2 dyes (eight colour ranges), 3 density (rich colours get
 *                 darker), 4 tone curves.
 * Grain, halation, glow and vignette come on top (FilmFx).
 *
 * JPEGs and the live picture use the table. DNGs get Lightroom settings with the same effect, which stay changeable: a recipe
 * writes its own numbers, a table is measured first ([Fit]), so there it is a close match. The RAW data is never touched.
 *
 * Adding one: a line here, and for a table a line in tools/bake_films.py. Filter strip, settings and DNGs follow by themselves.
 */
enum class Look(
    val label: String, val group: String, val about: String,
    /** Richness of all colours: 1 = unchanged, 0 = black and white. */
    private val sat: Float = 1f,
    /** Per range (red orange yellow green aqua blue purple magenta): hue −100..100, richness, brightness; as in Lightroom. */
    private val dyes: IntArray? = null,
    private val density: Float = 0f,
    /** Tone curves, "in out in out …" 0..255: all colours, or red | green | blue. */
    private val curves: String = "0 0 255 255",
    /** Black and white: how bright each of the eight ranges becomes (−100..100). */
    private val grey: IntArray? = null,
    /** Colours come from assets/films. */
    private val film: Boolean = false,
    /** Own amounts of the film effects, 0..100. */
    val grain: Int = 0, val halation: Int = 0, val glow: Int = 0, val vignette: Int = 0,
    /** Grain size, 1 = fine. */
    val coarse: Float = 1f
) {
    NATURAL("Standard", "", "No filter: the camera's own colours"),

    PORTRAIT_400("Portra 400", "Colour negative", "Warm skin and soft highlights: people", film = true, grain = 10, halation = 6, glow = 0, vignette = 0, coarse = 1.0f),
    PRO_400H("Pro 400H", "Colour negative", "Clean and airy, slightly cool shadows: daylight portraits, weddings", film = true, grain = 10, halation = 4, glow = 0, vignette = 0, coarse = 1.0f),
    GOLD_200("Elite Color 200", "Colour negative", "Muted and earthy: travel, streets, everyday", film = true, grain = 12, halation = 6, glow = 0, vignette = 0, coarse = 1.0f),
    SLIDE_50("Velvia 50", "Slide film", "Deep skies, rich reds and greens: landscapes, sunsets", film = true, grain = 3, halation = 0, glow = 0, vignette = 0, coarse = 1.0f),
    CHROME_64("Kodachrome 64", "Slide film", "The magazine classic: strong reds, crisp contrast", film = true, grain = 5, halation = 0, glow = 0, vignette = 0, coarse = 1.0f),
    CINE_PRINT("Kodak 2383", "Cinema", "Cinema print film: deep blacks, warm lights", film = true, grain = 8, halation = 14, glow = 4, vignette = 0, coarse = 1.0f),
    NIGHT_800T("Night 800T", "Cinema", "Tungsten film at night: cool shadows and red glow around lamps", 0.98f,
        intArrayOf(-4, 6, 0, 4, 2, 4, -8, -6, 6, 18, -14, -4, 8, 8, 0, -14, 10, 0, 0, 4, 0, 0, 8, 0), 0.14f,
        "0 5 58 48 128 122 196 204 255 253|0 11 58 58 128 131 196 203 255 249|0 22 58 74 128 143 196 206 255 246", grain = 20, halation = 60, glow = 26, vignette = 10, coarse = 1.2f),
    INSTANT_100C("FP-100C", "Instant and vintage", "Instant film: vivid, violet shadows, soft glow", film = true, grain = 8, halation = 6, glow = 8, vignette = 10, coarse = 1.1f),
    BW_400("Tri-X 400", "Black and white", "Reportage classic: soft grey tones, lively grain", film = true, grain = 26, halation = 8, glow = 0, vignette = 0, coarse = 1.2f),
    BW_80S("Retro 80S", "Black and white", "Hard contrast, dark skies, bright skin", film = true, grain = 12, halation = 6, glow = 0, vignette = 6, coarse = 1.0f);

    val isNone get() = this == NATURAL
    val bw get() = grey != null || film && group == "Black and white"

    // ---------------- the recipe as maths ----------------

    /** The three curves as tables with 256 steps. */
    private val tone: Array<FloatArray> by lazy { val c = curves.split('|'); Array(3) { curve(points(c.getOrElse(it) { c[0] })) } }
    /** Curve text to pairs of in and out. */
    private fun points(s: String) = s.trim().split(' ').map { it.toFloat() }.chunked(2)

    /** Smooth curve through the points that never turns back (monotone cubic). */
    private fun curve(p: List<List<Float>>): FloatArray {
        val n = p.size; val d = FloatArray(n - 1) { (p[it + 1][1] - p[it][1]) / (p[it + 1][0] - p[it][0]) }
        val m = FloatArray(n) { if (it == 0) d[0] else if (it == n - 1) d[n - 2] else if (d[it - 1] * d[it] <= 0) 0f else 2 * d[it - 1] * d[it] / (d[it - 1] + d[it]) }
        return FloatArray(256) { x -> var k = 0; while (k < n - 2 && x > p[k + 1][0]) k++
            val h = p[k + 1][0] - p[k][0]; val t = ((x - p[k][0]) / h).coerceIn(0f, 1f); val t2 = t * t; val t3 = t2 * t
            ((2 * t3 - 3 * t2 + 1) * p[k][1] + (t3 - 2 * t2 + t) * h * m[k] + (-2 * t3 + 3 * t2) * p[k + 1][1] + (t3 - t2) * h * m[k + 1]) / 255f }
    }
    /** Curve value between two entries. */
    private fun at(c: FloatArray, v: Float): Float { val x = v.coerceIn(0f, 1f) * 255; val i = min(254, x.toInt()); return c[i] + (c[i + 1] - c[i]) * (x - i) }

    /** One colour through the film; values 0..1 as on screen. */
    fun apply(rgb: FloatArray) {
        if (isNone) return
        if (film) { cube.apply(rgb); return }
        // 1. layers: richness changed in linear light, where light really mixes
        var r = lin(rgb[0]); var g = lin(rgb[1]); var b = lin(rgb[2])
        val y = 0.2126f * r + 0.7152f * g + 0.0722f * b
        val g0 = grey
        if (g0 != null) {
            var v = y; val mx = max(r, max(g, b)); val mn = min(r, min(g, b))
            if (mx > 1e-5f) { val s = (mx - mn) / mx; v = y * 2f.pow(band(hue(r, g, b, mx, mn), g0, 1, 0) / 100f * 1.6f * s) }
            val e = gam(v); for (c in 0..2) rgb[c] = at(tone[c], e); return
        }
        r = y + (r - y) * sat; g = y + (g - y) * sat; b = y + (b - y) * sat
        val lo = min(r, min(g, b)); if (lo < 0) { val k = y / (y - lo + 1e-6f); r = y + (r - y) * k; g = y + (g - y) * k; b = y + (b - y) * k }
        // 2. dyes and 3. density
        val mx = max(r, max(g, b)); val mn = min(r, min(g, b)); val s = if (mx > 1e-5f) (mx - mn) / mx else 0f
        if (s > 0.001f) {
            var h = hue(r, g, b, mx, mn); var k = 1f; var l = 1f; val w = min(1f, s * 2.5f)
            dyes?.let { d -> val dh = band(h, d, 3, 0); k = 1 + band(h, d, 3, 1) / 100f; l = 2f.pow(band(h, d, 3, 2) / 100f * 1.4f * w); h = (h + dh * 0.3f * w + 360f) % 360f }
            l *= 1 - density * s * s * 0.55f
            val ns = (s * k).coerceIn(0f, 1f); val nm = mx * l; val c = nm * ns; val q = h / 60f; val x = c * (1 - abs(q % 2 - 1)); val z = nm - c
            when (q.toInt()) { 0 -> { r = c; g = x; b = 0f }; 1 -> { r = x; g = c; b = 0f }; 2 -> { r = 0f; g = c; b = x }; 3 -> { r = 0f; g = x; b = c }; 4 -> { r = x; g = 0f; b = c }; else -> { r = c; g = 0f; b = x } }
            r += z; g += z; b += z
        }
        // 4. curves
        rgb[0] = at(tone[0], gam(r)); rgb[1] = at(tone[1], gam(g)); rgb[2] = at(tone[2], gam(b))
    }

    /** The look as a table with 33 steps per colour. */
    val cube: CubeLut get() = kept?.get() ?: synchronized(this) { kept?.get() ?: load().also { kept = java.lang.ref.SoftReference(it) } }
    /** Let go when memory gets tight; [table] is much smaller and stays. */
    @Volatile private var kept: java.lang.ref.SoftReference<CubeLut>? = null
    private fun load(): CubeLut =
        (if (film) runCatching { readFilm() }.onFailure { android.util.Log.e("PhotoCam", "film $name", it) }.getOrNull() else null) ?: run {
            val n = 33; val d = FloatArray(n * n * n * 3); val t = FloatArray(3); var o = 0
            for (b in 0 until n) for (g in 0 until n) for (r in 0 until n) { t[0] = r / 32f; t[1] = g / 32f; t[2] = b / 32f; if (!film) apply(t); for (c in 0..2) d[o++] = t[c].coerceIn(0f, 1f) }
            CubeLut(label, n, d) }
    /** Format: tools/bake_films.py. */
    private fun readFilm(): CubeLut {
        val n = 33; val k = n * n * n
        val raw = java.util.zip.InflaterInputStream(app!!.assets.open("films/$name.film")).use { s -> val b = ByteArray(k * 6); var p = 0; while (true) { val r = s.read(b, p, b.size - p); if (r <= 0) break; p += r }; if (p == b.size) b else b.copyOf(p) }
        val half = raw.size / 2; val planes = half / k; val d = FloatArray(k * 3)
        for (p in 0 until planes) { var v = 0; for (i in 0 until k) { val q = p * k + i
            v += (raw[q].toInt() and 0xFF) or (raw[half + q].toInt() shl 8)
            if (planes == 3) d[i * 3 + p] = (v / 1023f + (when (p) { 0 -> i % n; 1 -> i / n % n; else -> i / n / n }) / 32f).coerceIn(0f, 1f)
            else for (c in 0..2) d[i * 3 + c] = (v / 1023f).coerceIn(0f, 1f) } }
        return CubeLut(label, n, d)
    }
    val table: IntArray by lazy { load().table }

    // ---------------- the recipe as Lightroom settings ----------------

    /** Curves and colour ranges that come closest to the look. For a recipe they are its own numbers. */
    private class Fit(val curves: List<List<List<Float>>>, val sat: Int, val hsl: IntArray?, val grey: IntArray?)
    private val fit: Fit by lazy {
        if (!film) { val c = curves.split('|')
            return@lazy Fit(List(3) { points(c.getOrElse(it) { c[0] }) }, ((sat - 1) * 80).toInt(),
                dyes?.let { d -> IntArray(24) { if (it % 3 == 2) (d[it] - density * 24).toInt() else d[it] } }, grey) }
        val t = FloatArray(3)
        fun table(r: Float, g: Float, b: Float): FloatArray { t[0] = r; t[1] = g; t[2] = b; cube.apply(t); return t.copyOf() }
        // Greys give the tone curves …
        val greys = List(9) { table(it / 8f, it / 8f, it / 8f) }
        val cv = List(3) { c -> List(9) { listOf(Math.round(it * 255 / 8f).toFloat(), Math.round(greys[it][c] * 255).toFloat()) } }
        val tn = List(3) { curve(cv[it]) }
        // … and what the curves don't explain, seen on medium-rich samples of each range, gives the colour settings.
        val hsl = IntArray(24); val gm = IntArray(8)
        for (k in 0..7) { var h = 0f; var s = 0f; var l = 0f; var y = 0f; var n = 0
            for (sa in listOf(0.35f, 0.6f)) for (va in listOf(0.45f, 0.75f)) {
                val p = FloatArray(3) { c -> val q = ((when (c) { 0 -> 5f; 1 -> 3f; else -> 1f }) + HUES[k] / 60f) % 6f; va - va * sa * max(0f, min(1f, min(q, 4f - q))) }
                val o = table(p[0], p[1], p[2])
                if (bw) { val lum = gam(0.2126f * lin(p[0]) + 0.7152f * lin(p[1]) + 0.0722f * lin(p[2]))
                    y += log2(lin(o[1]) / max(1e-4f, lin(at(tn[1], lum)))) / (1.6f * sa) * 100
                } else { val a = FloatArray(3) { at(tn[it], p[it]) }
                    val (h0, s0, v0) = hsv(a); val (h1, s1, v1) = hsv(o); var d = h1 - h0; if (d > 180) d -= 360; if (d < -180) d += 360
                    h += d / 0.3f; s += (s1 / max(0.02f, s0) - 1) * 100; l += log2(lin(v1) / max(1e-4f, lin(v0))) / 1.4f * 100 }
                n++ }
            fun r(v: Float) = Math.round(v / n).coerceIn(-90, 90)
            hsl[k * 3] = r(h); hsl[k * 3 + 1] = r(s); hsl[k * 3 + 2] = r(l); gm[k] = r(y) }
        Fit(cv, 0, if (bw) null else hsl, if (bw) gm else null)
    }
    /** Logarithm to base 2: light in stops. */
    private fun log2(v: Float) = (Math.log(max(v, 1e-4f).toDouble()) / Math.log(2.0)).toFloat()
    /** Hue, richness and brightness of a colour. */
    private fun hsv(c: FloatArray): Triple<Float, Float, Float> { val mx = c.max(); val mn = c.min(); return Triple(hue(c[0], c[1], c[2], mx, mn), if (mx > 1e-4f) (mx - mn) / mx else 0f, mx) }

    /** XMP attributes: colour ranges, richness, grain and vignette, all editable in Lightroom. */
    fun crsAttrs(fx: FilmFx?): String {
        val sb = StringBuilder(); fun a(k: String, v: Any) { sb.append(" crs:").append(k).append("=\"").append(v).append('"') }
        fun sg(v: Int) = if (v > 0) "+$v" else "$v"
        if (isNone && fx == null) return ""
        a("Version", "15.4"); a("ProcessVersion", "11.0"); a("WhiteBalance", "As Shot"); a("Exposure2012", "0.00")
        if (!isNone) { val f = fit
            f.grey?.let { g -> a("ConvertToGrayscale", "True"); RANGES.forEachIndexed { i, n -> a("GrayMixer$n", sg(g[i])) } }
            if (f.grey == null) a("Saturation", sg(f.sat))
            f.hsl?.takeIf { f.grey == null }?.let { d -> RANGES.forEachIndexed { i, n -> a("HueAdjustment$n", sg(d[i * 3])); a("SaturationAdjustment$n", sg(d[i * 3 + 1])); a("LuminanceAdjustment$n", sg(d[i * 3 + 2])) } }
            a("ToneCurveName2012", "Custom"); sb.append(" photocam:Film=\"").append(label.replace("&", "&amp;")).append('"') }          // our own field: crs:Look is a structure in Adobe's files, and text there can make Lightroom refuse everything
        fx?.let { f ->
            if (f.grain > 0) { a("GrainAmount", (f.grain * 0.7f).toInt()); a("GrainSize", (18 * f.coarse).toInt()); a("GrainFrequency", 50) }
            if (f.vignette > 0) { a("PostCropVignetteAmount", -(f.vignette * 0.6f).toInt()); a("PostCropVignetteMidpoint", 45); a("PostCropVignetteFeather", 60); a("PostCropVignetteStyle", 1) } }
        return sb.toString()
    }

    /** XMP elements: the three tone curves. */
    fun crsElements(): String {
        if (isNone) return ""
        val names = listOf("Red", "Green", "Blue")
        return "<crs:ToneCurvePV2012><rdf:Seq><rdf:li>0, 0</rdf:li><rdf:li>255, 255</rdf:li></rdf:Seq></crs:ToneCurvePV2012>" + (0..2).joinToString("") { i -> "<crs:ToneCurvePV2012${names[i]}><rdf:Seq>" + fit.curves[i].joinToString("") { "<rdf:li>${it[0].toInt()}, ${it[1].toInt()}</rdf:li>" } + "</rdf:Seq></crs:ToneCurvePV2012${names[i]}>" }
    }

    companion object {
        /** For reading the film tables; set by the first Prefs. */
        @Volatile var app: android.content.Context? = null
        const val CREDITS = "Film LUTs by Pat David (colour negative, slide, instant, black and white) and Juan Melara (Kodak 2383).\n\nFrom github.com/cyangraphics/clut, licence CC BY-SA 4.0 (creativecommons.org/licenses/by-sa/4.0). Softened, smoothed and resized for this app; the changed LUTs keep the same licence.\n\nFilm names only say which film a LUT imitates. The makers of the films are not involved. Night 800T is this app's own recipe."
        private val RANGES = listOf("Red", "Orange", "Yellow", "Green", "Aqua", "Blue", "Purple", "Magenta")
        private val HUES = floatArrayOf(0f, 30f, 60f, 120f, 180f, 240f, 270f, 300f, 360f)
        private fun lin(v: Float) = if (v <= 0.04045f) v / 12.92f else ((v + 0.055f) / 1.055f).pow(2.4f)
        private fun gam(v: Float) = if (v <= 0.0031308f) max(0f, v) * 12.92f else 1.055f * min(v, 1f).pow(1 / 2.4f) - 0.055f
        private fun hue(r: Float, g: Float, b: Float, mx: Float, mn: Float): Float { val d = mx - mn; if (d < 1e-6f) return 0f
            val h = if (mx == r) (g - b) / d else if (mx == g) (b - r) / d + 2 else (r - g) / d + 4; return (h * 60 + 360) % 360 }
        /** Value for a hue, blended softly between the two nearest ranges. */
        private fun band(h: Float, v: IntArray, step: Int, o: Int): Float { var i = 0; while (i < 7 && h >= HUES[i + 1]) i++
            var t = (h - HUES[i]) / (HUES[i + 1] - HUES[i]); t = t * t * (3 - 2 * t); return v[i * step + o] * (1 - t) + v[((i + 1) % 8) * step + o] * t }

        /** Filters of earlier versions, by their old number and name: the closest one of today. The first nine keep their order (numbers). */
        private val OLD = linkedMapOf("VIVID" to SLIDE_50, "WARM" to GOLD_200, "COOL" to PRO_400H, "PORTRA" to PORTRAIT_400, "CHROME" to CHROME_64, "TEAL_ORANGE" to CINE_PRINT,
            "FADED" to GOLD_200, "BW" to BW_400, "BW_HARD" to BW_80S,
            "PORTRAIT_160" to PORTRAIT_400, "PORTRA_VC" to PORTRAIT_400, "PRO_160C" to PRO_400H, "GREEN_400" to PRO_400H, "VISTA_200" to GOLD_200, "COLOR_100" to SLIDE_50,
            "CINE_2393" to CINE_PRINT, "CINE_3510" to CINE_PRINT, "CINE_3513" to CINE_PRINT, "CINE_DAY" to CINE_PRINT, "BLEACH" to CINE_PRINT,
            "VELVIA_100" to SLIDE_50, "SLIDE_100" to SLIDE_50, "ASTIA_100" to GOLD_200, "CHROME_25" to CHROME_64, "CHROME_MUTED" to CHROME_64, "EKTA_100" to CHROME_64, "PRECISA_100" to CHROME_64,
            "INSTANT" to INSTANT_100C, "INSTANT_669" to INSTANT_100C, "INSTANT_680" to INSTANT_100C, "SUMMER" to GOLD_200, "SPRING" to PRO_400H, "CROSS" to INSTANT_100C, "SEVENTIES" to GOLD_200, "TOY" to INSTANT_100C, "EXPIRED" to INSTANT_100C,
            "BW_HP5" to BW_400, "BW_100" to BW_400, "BW_50" to BW_400, "BW_3200" to BW_400, "BW_IR" to BW_80S, "BW_OLD" to BW_400, "SEPIA" to BW_400)
        fun of(name: String?): Look? = values().firstOrNull { it.name == name } ?: OLD[name]
        fun ofOldNumber(n: Int): Look = OLD.values.toList().getOrNull(n - 1)?.takeIf { n <= 9 } ?: NATURAL
    }
}
