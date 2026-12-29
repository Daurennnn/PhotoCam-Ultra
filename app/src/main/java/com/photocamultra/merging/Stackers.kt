package com.photocamultra

import java.nio.ShortBuffer
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/*
 * How frames are put together. MergeSession (Merge.kt) feeds the frames one by one; a Stacker holds the running result.
 *
 *   SumStacker    – adds or averages: ND, stacked long exposure, multiple exposure, night on a tripod
 *   ExtStacker    – brightest or darkest value: multiple exposure
 *   TrailStacker  – light trails without gaps, clean background
 *   HdrStacker    – any mix of exposures and ISOs, with motion protection: Clean Merge, bracketing, handheld night
 *   StarStacker   – night sky: stars followed, ground kept still
 *   FocusStacker  – sharpest detail of every frame, size by size
 *   DetailStacker – hand shake turned into real resolution (twice the width and height)
 *
 * All of them work on the untouched Bayer data. To add a mode: write a Stacker, return it from Stacker.of, done.
 */

/** Choices from Settings → Shooting modes → HDR merge (and the per-mode options). */
class MergeOpts(
    /** Bits per pixel of the merged file: 12, 14 or 16. */
    val bits: Int = 16,
    /** Follow local movement tile by tile (true) or shift whole frames (false). */
    val fine: Boolean = true,
    /** Where bright frames start to give way to darker ones: 0 early / smooth, 1 normal, 2 late / cleanest. */
    val blend: Int = 1,
    /** HDR files open 0 as metered, 1 one stop darker, 2 with every highlight visible. */
    val open: Int = 0,
    /** Night: follow the stars and keep the ground still. */
    val stars: Boolean = false,
    /** Night: picture of the sensor's own glow, taken with the lens covered; subtracted from every frame. */
    val dark: ShortArray? = null,
    /** High resolution: 0 no sharpening, 1 normal, 2 strong. */
    val sharp: Int = 1,
    /** Night: this many short frames in a row are added up before the stars are looked for; one alone is too dark to see them. */
    val group: Int = 1,
    /** Night: the finished picture is made this many times brighter, up to the exposure that was chosen. */
    val gain: Double = 1.0)

/** What every stacker needs to know about the frames. */
class StackInfo(val mode: MergeMode, val w: Int, val h: Int, val black: DoubleArray, val white: Double, val first: DngWriter.Params,
                val align: Boolean, val ghost: Int, val blend: Blend, val o: MergeOpts) {
    val blackSum = black.sum().toFloat()
    val qw = w / 2; val qh = h / 2
    val range = white - black[0]
    /** Noise of the first frame: variance = S·signal + O, signal 0..1. */
    val noise = noiseOf(first)
    companion object {
        fun noiseOf(p: DngWriter.Params): DoubleArray { val np = p.noiseProfile
            if (np == null || np.size < 2) return doubleArrayOf(2e-6 * (p.iso ?: 100), 1e-8 * (p.iso ?: 100))
            var s = 0.0; var o = 0.0; val n = np.size / 2; for (i in 0 until n) { s += np[2 * i]; o += np[2 * i + 1] }
            return doubleArrayOf(max(s / n, 1e-9), max(o / n, 1e-12)) }
    }
}

/** One way of putting frames together: add every frame, finish, then read the result row by row (0..1 above black). */
abstract class Stacker(val i: StackInfo) {
    /** Size of the result against the frames (2 = twice as wide and high). */
    open val scale = 1
    /** Frame [n] (0 = the reference). The array belongs to the caller and is reused, except for frame 0. */
    abstract fun add(n: Int, d: ShortArray, p: DngWriter.Params)
    /** Work left after the last frame. */
    open fun finish() {}
    /** One row of the result as linear light: 0 = black, 1 = white. Called from several threads. */
    abstract fun row(y: Int, out: FloatArray)
    /** Same at the frames' own size, for the quick preview. */
    open fun previewRow(y: Int, out: FloatArray) = row(y, out)
    /** Stops the result has to be brightened to look as metered. */
    open val lift = 0.0
    /** Set when the camera was clearly moved on purpose: later frames are no longer lined up. */
    var moved = false; protected set

    // ---- lining up, shared ----
    protected var refP: Pyr? = null; private var curP: Pyr? = null
    /** Remembers the first frame; the others are lined up with it. */
    protected fun setRef(d: ShortArray) { if (i.align) refP = Pyr(i.w, i.h).fill(d, i.blackSum, 1f) }
    /** Small versions of a frame for the search at several sizes. */
    protected fun pyr(d: ShortArray, gain: Float) = (curP ?: Pyr(i.w, i.h).also { curP = it }).fill(d, i.blackSum, gain)

    /** Shift for sharp results: every tile on its own. */
    protected fun warpSharp(d: ShortArray, gain: Float = 1f, sub: Boolean = false): Warp {
        val r = refP ?: return Warp.NONE
        val cap = (4 * i.range * 0.9 * min(1f, gain)).toFloat()
        val f = pyr(d, gain); val g = Align.global(r, f, cap)
        return if (i.o.fine || sub) Align.tiles(r, f, g, cap, sub) else Warp.shift(g[0].toFloat(), g[1].toFloat())
    }
    private var big = 0
    /** Shift for modes that keep motion blur: only the camera's own movement is taken out. */
    protected fun warpRigid(d: ShortArray): Warp {
        val r = refP ?: return Warp.NONE
        if (moved) return Warp.NONE
        val f = pyr(d, 1f); val g = Align.global(r, f)
        // Near the search limit it isn't hand shake but walking or panning: stack as they are from here on.
        if (abs(g[0]) >= Align.LIMIT * 3 / 4 || abs(g[1]) >= Align.LIMIT * 3 / 4) { if (++big >= 2) { moved = true; return Warp.NONE } }
        return if (i.o.fine) Align.rigid(Align.tiles(r, f, g)) else Warp.shift(g[0].toFloat(), g[1].toFloat())
    }

    /**
     * Runs over all quads on all cores. o = index of the quad's top-left pixel in the result, j = the matching one in
     * the frame, or -1 outside it ([edge] = use the nearest edge pixel instead).
     */
    protected inline fun quads(warp: Warp, edge: Boolean, crossinline f: (o: Int, j: Int, k: Int) -> Unit) {
        val w = i.w; val h = i.h; val qw = i.qw; val mx = (w - 2) and 1.inv(); val my = (h - 2) and 1.inv()
        Par.rows(i.qh) { a, b ->
            val ox = FloatArray(qw); val oy = FloatArray(qw)
            for (qy in a until b) {
                warp.row(qy, qw, ox, oy)
                for (qx in 0 until qw) {
                    var sx = qx * 2 + Warp.even(ox[qx]); var sy = qy * 2 + Warp.even(oy[qx])
                    if (sx < 0 || sy < 0 || sx > mx || sy > my) { if (!edge) { f(qy * 2 * w + qx * 2, -1, qy * qw + qx); continue }
                        sx = sx.coerceIn(0, mx); sy = sy.coerceIn(0, my) }
                    f(qy * 2 * w + qx * 2, sy * w + sx, qy * qw + qx)
                }
            }
        }
    }
    /**
     * Like [quads], for the sharpest result: frames can only be moved by even numbers of pixels, or the colours of the sensor would mix. What is left over,
     * up to a pixel, would blur the average, so [f] also gets how well this place fits: 1 = exactly, near 0 = a whole pixel beside it.
     */
    protected inline fun quadsFit(warp: Warp, crossinline f: (o: Int, j: Int, k: Int, fit: Float) -> Unit) {
        val w = i.w; val mx = i.w - 2; val my = i.h - 2; val qw = i.qw
        Par.rows(i.qh) { a, b -> val ox = FloatArray(qw); val oy = FloatArray(qw)
            for (qy in a until b) { warp.row(qy, qw, ox, oy)
                for (qx in 0 until qw) { val ex = Warp.even(ox[qx]); val ey = Warp.even(oy[qx]); val sx = qx * 2 + ex; val sy = qy * 2 + ey; val o = qy * 2 * w + qx * 2; val k = qy * qw + qx
                    if (sx < 0 || sy < 0 || sx > mx || sy > my) f(o, -1, k, 0f)
                    else { val rx = ox[qx] - ex; val ry = oy[qx] - ey; val r = rx * rx + ry * ry; f(o, sy * w + sx, k, 1f / (1f + 6f * r * r + 2f * r)) } } } }
    }
    /** Black level of this pixel. */
    protected fun bl(y: Int, x: Int) = i.black[(y and 1) * 2 + (x and 1)]

    companion object {
        fun of(i: StackInfo): Stacker = when (i.mode) {
            MergeMode.CLEAN, MergeMode.HDR -> HdrStacker(i)
            MergeMode.FOCUS -> FocusStacker(i)
            MergeMode.TRAILS -> TrailStacker(i)
            MergeMode.DETAIL -> DetailStacker(i)
            MergeMode.NIGHT -> if (i.o.stars) StarStacker(i) else if (i.align) HdrStacker(i) else SumStacker(i, false)
            MergeMode.LONG -> SumStacker(i, true)
            MergeMode.ND, MergeMode.DARK -> SumStacker(i, false)
            MergeMode.MULTI -> if (i.blend == Blend.LIGHTEN || i.blend == Blend.DARKEN) ExtStacker(i, i.blend == Blend.LIGHTEN) else SumStacker(i, i.blend == Blend.ADD)
        }
        /** Working memory in bytes per pixel, for the "does it fit" check before shooting. */
        fun bytesPerPixel(m: MergeMode, stars: Boolean) = when (m) { MergeMode.FOCUS -> 19; MergeMode.DETAIL -> 12; MergeMode.TRAILS -> 17; MergeMode.NIGHT -> if (stars) 19 else 12; else -> 12 }
    }
}

/** Plain sum. Added frames get brighter like one long exposure; averaged ones keep their brightness. */
class SumStacker(i: StackInfo, private val additive: Boolean) : Stacker(i) {
    private val sum = IntArray(i.w * i.h); private var n = 0
    override fun add(n: Int, d: ShortArray, p: DngWriter.Params) {
        val w = i.w; val s = sum
        if (n == 0) setRef(d)
        val warp = if (n == 0) Warp.NONE else warpRigid(d)
        quads(warp, true) { o, j, _ ->
            s[o] += d[j].toInt() and 0xFFFF; s[o + 1] += d[j + 1].toInt() and 0xFFFF
            s[o + w] += d[j + w].toInt() and 0xFFFF; s[o + w + 1] += d[j + w + 1].toInt() and 0xFFFF }
        this.n++
    }
    override fun row(y: Int, out: FloatArray) { val b0 = bl(y, 0); val b1 = bl(y, 1); val k = if (additive) 1.0 else 1.0 / n; val sub = if (additive) n.toDouble() else 1.0
        for (x in 0 until i.w) { val b = if (x and 1 == 0) b0 else b1; out[x] = ((sum[y * i.w + x] * k - b * sub) / (i.white - b)).toFloat() } }
}

/** Lighten or darken: keeps the brighter or darker value of every pixel. */
class ExtStacker(i: StackInfo, private val light: Boolean) : Stacker(i) {
    private lateinit var e: ShortArray
    override fun add(n: Int, d: ShortArray, p: DngWriter.Params) {
        if (n == 0) { e = d; return }
        Par.rows(i.h) { a, b -> for (k in a * i.w until b * i.w) { val v = d[k].toInt() and 0xFFFF; val c = e[k].toInt() and 0xFFFF; if (if (light) v > c else v < c) e[k] = v.toShort() } }
    }
    override fun row(y: Int, out: FloatArray) { for (x in 0 until i.w) { val b = bl(y, x); out[x] = (((e[y * i.w + x].toInt() and 0xFFFF) - b) / (i.white - b)).toFloat() } }
}

/**
 * Light trails.
 *  - A light crossing from one frame to the next leaves half its light in each, which "brightest wins" would show as a
 *    notch. So the brightest *pair* counts: this frame + the one before − what is always there.
 *  - Where nothing moved, the average of all frames is used instead: "brightest wins" would collect the noise.
 */
class TrailStacker(i: StackInfo) : Stacker(i) {
    private val sum = IntArray(i.w * i.h); private var n = 0
    /** Brightest pair so far · darkest value so far · last frame · last frame + the one before. */
    private lateinit var top: ShortArray; private lateinit var low: ShortArray; private lateinit var prev: ShortArray; private lateinit var pair: ShortArray
    private val wh = i.white.toInt()
    override fun add(n: Int, d: ShortArray, p: DngWriter.Params) {
        val w = i.w
        if (n == 0) { setRef(d); top = d.copyOf(); low = d.copyOf(); prev = d.copyOf(); pair = d.copyOf(); Par.rows(i.h) { a, b -> for (k in a * w until b * w) sum[k] = d[k].toInt() and 0xFFFF }; this.n = 1; return }
        val warp = warpRigid(d)
        quads(warp, true) { o, j, _ -> one(o, d[j]); one(o + 1, d[j + 1]); one(o + w, d[j + w]); one(o + w + 1, d[j + w + 1]) }
        this.n++
    }
    /** A pair is judged one frame later, when "what is always there" is known better (a light at the very start would hide itself). */
    @Suppress("NOTHING_TO_INLINE") private inline fun one(o: Int, s: Short) {
        val v = s.toInt() and 0xFFFF; val lo = min(low[o].toInt() and 0xFFFF, v); low[o] = lo.toShort()
        best(o, lo); pair[o] = min(65535, v + (prev[o].toInt() and 0xFFFF)).toShort(); prev[o] = s; sum[o] += v
    }
    /** The frame that is sharpest here. */
    @Suppress("NOTHING_TO_INLINE") private inline fun best(o: Int, lo: Int) {
        val t = min((pair[o].toInt() and 0xFFFF) - (if (n > 1) lo else 0), wh); if (t > (top[o].toInt() and 0xFFFF)) top[o] = t.toShort() }
    override fun finish() { if (n > 1) Par.rows(i.h) { a, b -> for (o in a * i.w until b * i.w) best(o, low[o].toInt() and 0xFFFF) } }
    override fun row(y: Int, out: FloatArray) {
        val (nS, nO) = i.noise
        for (x in 0 until i.w) { val k = y * i.w + x; val b = bl(y, x); val r = i.white - b
            val m = (sum[k].toDouble() / n - b) / r; val t = ((top[k].toInt() and 0xFFFF) - b) / r
            val lim = 6.5 * sqrt(nS * max(m, 0.0) + nO) + 0.002
            val u = ((t - m) / lim - 1).coerceIn(0.0, 1.0); out[x] = (m + (t - m) * u * u * (3 - 2 * u)).toFloat() }
    }
}

/**
 * Frames of different exposures and ISOs brought to one brightness and averaged, each counting as much as it is clean.
 * Burnt-out pixels don't count; where every frame is burnt out, the darkest one is kept.
 * Pixels that differ from the reference by more than noise (movement) fade out of the average.
 */
class HdrStacker(i: StackInfo) : Stacker(i) {
    private val sum = FloatArray(i.w * i.h)
    /** Total weight per quad; below 0 = only burnt-out values so far, holding the gain of the darkest. */
    private val wt = FloatArray(i.qw * i.qh)
    private lateinit var ref: ShortArray
    /** How much the next frame counts, 0..1. */
    var share = 1f
    private val refE = light(i.first); private var maxGain = 1.0; private var n = 0
    /** Light collected by a frame: time × ISO. */
    private fun light(p: DngWriter.Params) = (p.expS ?: 0.01) * (p.iso ?: 100)
    private val w0 = weight(StackInfo.noiseOf(i.first), 1.0)
    /** 1 / noise of a dark tone (2 % grey) once brought to the reference brightness. The same for the whole frame, so nothing is favoured. */
    private fun weight(nz: DoubleArray, g: Double) = 1.0 / (nz[0] * 0.02 * g + nz[1] * g * g)

    override fun add(n: Int, d: ShortArray, p: DngWriter.Params) {
        val e = light(p); val g = if (refE > 0 && e > 0) refE / e else 1.0
        if (n == 0) { ref = d; setRef(d) }
        val clean = i.mode == MergeMode.CLEAN; val warp = if (n == 0) Warp.NONE else warpSharp(d, g.toFloat(), clean)
        val w = i.w; val gain = g.toFloat(); val b0 = i.black[0].toFloat(); val b1 = i.black[1].toFloat(); val b2 = i.black[2].toFloat(); val b3 = i.black[3].toFloat()
        val rng = i.range.toFloat(); val hard = b0 + rng * 0.95f; val soft = b0 + rng * floatArrayOf(0.55f, 0.75f, 0.90f)[i.o.blend.coerceIn(0, 2)]
        val nz = StackInfo.noiseOf(p); val base = (weight(nz, g) / w0).toFloat() * share
        val guard = i.ghost > 0 && n > 0; val lim = if (i.ghost == 2) 1.8f else 2.8f
        val rn = i.noise; val nS = (rn[0] + nz[0] * g).toFloat(); val nO = (rn[1] + nz[1] * g * g).toFloat(); val sm = sum; val wq = wt; val rf = ref; val bs = i.blackSum
        /** One quad of the frame joins the average; [fit] = how well it lies there. */
        fun put(o: Int, j: Int, k: Int, fit: Float) { if (j >= 0) {
            val v0 = (d[j].toInt() and 0xFFFF).toFloat(); val v1 = (d[j + 1].toInt() and 0xFFFF).toFloat(); val v2 = (d[j + w].toInt() and 0xFFFF).toFloat(); val v3 = (d[j + w + 1].toInt() and 0xFFFF).toFloat()
            val mx = max(max(v0, v1), max(v2, v3))
            if (mx >= hard) {
                if (wq[k] == 0f || wq[k] < 0f && gain > -wq[k]) { sm[o] = (v0 - b0) * gain; sm[o + 1] = (v1 - b1) * gain; sm[o + w] = (v2 - b2) * gain; sm[o + w + 1] = (v3 - b3) * gain; wq[k] = -gain }
            } else {
                var u = base * fit
                if (mx > soft) { val t = (hard - mx) / (hard - soft); u *= max(0.004f, t * t * (3 - 2 * t)) }
                if (guard) {
                    val r0 = rf[o].toInt() and 0xFFFF; val r1 = rf[o + 1].toInt() and 0xFFFF; val r2 = rf[o + w].toInt() and 0xFFFF; val r3 = rf[o + w + 1].toInt() and 0xFFFF
                    if (max(max(r0, r1), max(r2, r3)) < hard) {
                        val rs = r0 + r1 + r2 + r3 - bs; val fs = (v0 + v1 + v2 + v3 - bs) * gain
                        val sig = max(0f, if (gain < 1) fs else rs) / (4 * rng)
                        val tol = lim * 2f * rng * sqrt(nS * sig + nO) + 0.05f * sig * 4 * rng + 4f
                        u *= (2f - abs(fs - rs) / tol).coerceIn(0f, 1f)
                    }
                }
                if (u > 0f) {
                    if (wq[k] < 0f) { wq[k] = 0f; sm[o] = 0f; sm[o + 1] = 0f; sm[o + w] = 0f; sm[o + w + 1] = 0f }
                    val c = gain * u
                    sm[o] += (v0 - b0) * c; sm[o + 1] += (v1 - b1) * c; sm[o + w] += (v2 - b2) * c; sm[o + w + 1] += (v3 - b3) * c; wq[k] += u
                }
            }
        } }
        if (clean && i.o.fine) quadsFit(warp) { o, j, k, f -> put(o, j, k, f) } else quads(warp, false) { o, j, k -> put(o, j, k, 1f) }
        if (g > maxGain) maxGain = g
        this.n++
    }
    override fun row(y: Int, out: FloatArray) { val k = (1.0 / (i.range * maxGain)).toFloat(); val r = min(y / 2, i.qh - 1) * i.qw
        for (x in 0 until i.w) { val q = wt[r + min(x / 2, i.qw - 1)]; out[x] = if (q > 0f) sum[y * i.w + x] / q * k else if (q < 0f) sum[y * i.w + x] * k else 0f } }
    override val lift get() = ln(maxGain) / ln(2.0)
}

/**
 * Night sky from a tripod: the sky is lined up on its stars, the ground is averaged as it stands, and the two meet at
 * the horizon, which is found from what moved with the stars and what didn't. The brightest value at every place of
 * the sky is left out, which removes planes and satellites. Without enough stars it is a plain average.
 */
class StarStacker(i: StackInfo) : Stacker(i) {
    private val ground = IntArray(i.w * i.h); private val sky = FloatArray(i.w * i.h); private val top = FloatArray(i.w * i.h); private val cnt = ShortArray(i.qw * i.qh)
    private lateinit var rp: Pyr; private lateinit var stars: List<Stars.Star>
    /** How far a point must stand out to count as a star: four times the noise of a 2×2 block in a dark sky. */
    private val least = max(if (i.o.group > 1) 40f else 60f, (4 * 2 * i.range * kotlin.math.sqrt(i.noise[1] + i.noise[0] * 0.01)).toFloat())
    private var last = Stars.Move(); private var before = Stars.Move(); private var n = 0
    /** Frames whose stars could be followed. */
    var followed = 0; private set
    private val T = 32; private val nx = (i.qw + T - 1) / T; private val ny = (i.qh + T - 1) / T
    /** Per tile: > 0 moved with the stars, < 0 stood still. */
    private val ev = FloatArray(nx * ny)
    /** Share of sky per tile, 0..1; null = no sky found. */
    private var mask: FloatArray? = null

    override fun add(n: Int, d: ShortArray, p: DngWriter.Params) {
        val w = i.w
        Par.rows(i.h) { a, b -> for (k in a * w until b * w) ground[k] += d[k].toInt() and 0xFFFF }
        this.n++
        val f: Pyr
        if (n == 0) { rp = Pyr(i.w, i.h).fill(d, i.blackSum, 1f); f = rp; stars = Stars.find(rp, least = least); followed = 1 }
        else {
            f = pyr(d, 1f)
            // The sky turns evenly: expect the same step as last time.
            val guess = Stars.Move(last.a, last.b, last.tx * 2 - before.tx, last.ty * 2 - before.ty)
            val cur = Stars.find(f, least = least)
            val m = Stars.match(stars, cur, guess) ?: Stars.match(stars, cur, last, 22f) ?: return
            before = last; last = m; followed++
            if (m.size > 1.5f) evidence(f, m)
        }
        val m = if (n == 0) Stars.Move() else last; val qw = i.qw; val qh = i.qh
        Par.rows(qh) { a, b -> for (qy in a until b) for (qx in 0 until qw) {
            val fx = m.x(qx.toFloat(), qy.toFloat()); val fy = m.y(qx.toFloat(), qy.toFloat())
            if (fx < -0.01f || fy < -0.01f || fx > qw - 0.99f || fy > qh - 0.99f) continue
            val x0 = max(0f, fx).toInt(); val y0 = max(0f, fy).toInt()
            val x1 = min(x0 + 1, qw - 1); val y1 = min(y0 + 1, qh - 1); val u = fx - x0; val v = fy - y0
            val j00 = y0 * 2 * w + x0 * 2; val j01 = y0 * 2 * w + x1 * 2; val j10 = y1 * 2 * w + x0 * 2; val j11 = y1 * 2 * w + x1 * 2; val o = qy * 2 * w + qx * 2
            for (c in 0..3) { val k = (c shr 1) * w + (c and 1)
                val s = ((d[j00 + k].toInt() and 0xFFFF) * (1 - u) + (d[j01 + k].toInt() and 0xFFFF) * u) * (1 - v) + ((d[j10 + k].toInt() and 0xFFFF) * (1 - u) + (d[j11 + k].toInt() and 0xFFFF) * u) * v
                sky[o + k] += s; if (s > top[o + k]) top[o + k] = s }
            cnt[qy * qw + qx]++
        } }
    }

    /** For every tile: does this frame fit better turned with the stars (sky) or unmoved (ground)? */
    private fun evidence(f: Pyr, m: Stars.Move) = Par.rows(ny, 1) { a, b -> for (ty in a until b) for (tx in 0 until nx) {
        var still = 0f; var turned = 0f; var lum = 0f; var c = 0
        var y = ty * T; while (y < min(i.qh, (ty + 1) * T)) { var x = tx * T; while (x < min(i.qw, (tx + 1) * T)) {
            val fx = Math.round(m.x(x.toFloat(), y.toFloat())); val fy = Math.round(m.y(x.toFloat(), y.toFloat()))
            if (fx in 0 until i.qw && fy in 0 until i.qh) { val r = rp.q[y * i.qw + x]; still += abs(f.q[y * i.qw + x] - r); turned += abs(f.q[fy * i.qw + fx] - r); lum += r; c++ }
            x++ }; y++ }
        if (c > 100) { val s = lum / c / (4 * i.range); val noise = c * 2f * i.range.toFloat() * sqrt((i.noise[0] * max(0.0, s) + i.noise[1]).toFloat()) * 1.13f
            // Only differences clearly above noise say anything.
            val e = (still - turned) / (noise + 1f); ev[ty * nx + tx] += if (abs(e) < 0.02f) 0f else e.coerceIn(-1f, 1f) }
    } }

    override fun finish() {
        if (followed < 3) return
        // Which way is up in the stored picture (it is saved unturned, with an orientation tag).
        val ori = i.first.orientation; val along = ori == 6 || ori == 8; val flip = ori == 8 || ori == 3
        val cols = if (along) ny else nx; val len = if (along) nx else ny
        fun at(c: Int, k: Int): Int { val q = if (flip) len - 1 - k else k; return if (along) c * nx + q else q * nx + c }
        val scale = ev.map { abs(it) }.average().toFloat(); if (scale <= 0f || ev.count { it > 0 } < ev.size / 100 + 1) return
        // Horizon: for every column the height that best splits "moved with the stars" from "stood still",
        // neighbours preferring similar heights (shortest path).
        val cost = Array(cols) { c -> FloatArray(len + 1).also { a -> var s = 0f; for (k in 0 until len) s += ev[at(c, k)]; a[0] = s
            for (k in 0 until len) { s -= 2 * ev[at(c, k)]; a[k + 1] = s } } }
        val lam = scale * 0.6f; val from = Array(cols) { IntArray(len + 1) }; var acc = cost[0].copyOf()
        for (c in 1 until cols) { val nw = FloatArray(len + 1)
            for (k in 0..len) { var best = Float.MAX_VALUE; for (q in 0..len) { val v = acc[q] + lam * min(abs(q - k), 12); if (v < best) { best = v; from[c][k] = q } }; nw[k] = best + cost[c][k] }
            acc = nw }
        val hz = IntArray(cols); hz[cols - 1] = acc.indices.minByOrNull { acc[it] }!!; for (c in cols - 1 downTo 1) hz[c - 1] = from[c][hz[c]]
        if (hz.all { it == 0 }) return
        mask = FloatArray(nx * ny).also { m -> for (c in 0 until cols) for (k in 0 until len) m[at(c, k)] = if (k < hz[c]) 1f else 0f }
    }
    /** Share of sky at a place, softly between the tiles. */
    private fun skyShare(qx: Int, qy: Int): Float { val m = mask ?: return 0f
        val fx = ((qx + 0.5f) / T - 0.5f).coerceIn(0f, nx - 1f); val fy = ((qy + 0.5f) / T - 0.5f).coerceIn(0f, ny - 1f); val x0 = fx.toInt(); val y0 = fy.toInt(); val x1 = min(nx - 1, x0 + 1); val y1 = min(ny - 1, y0 + 1); val u = fx - x0; val v = fy - y0
        return (m[y0 * nx + x0] * (1 - u) + m[y0 * nx + x1] * u) * (1 - v) + (m[y1 * nx + x0] * (1 - u) + m[y1 * nx + x1] * u) * v }
    override fun row(y: Int, out: FloatArray) {
        for (x in 0 until i.w) { val k = y * i.w + x; val b = bl(y, x); var v = ground[k].toDouble() / n
            val qx = min(x / 2, i.qw - 1); val qy = min(y / 2, i.qh - 1); val c = cnt[qy * i.qw + qx].toInt(); val s = if (c > 0) skyShare(qx, qy) else 0f
            if (s > 0f) { val a = if (c >= 5) (sky[k] - top[k]) / (c - 1) else sky[k] / c; v += (a - v) * s }
            out[x] = ((v - b) / (i.white - b)).toFloat() }
    }
    /** For tests: share of the picture taken as sky. */
    val skyPart: Float get() = mask?.average()?.toFloat() ?: 0f
}

/**
 * Focus stacking in layers of detail (Laplacian pyramid): fine hairs, medium shapes and broad areas are each taken from
 * the frame where they are sharpest, then put back together. That avoids the hard borders of cutting out whole areas.
 * Each of the four Bayer colours is handled as its own half-size picture, so the result is still RAW.
 */
class FocusStacker(i: StackInfo) : Stacker(i) {
    private val L = 6
    private val lw = IntArray(L + 1); private val lh = IntArray(L + 1)
    init { lw[0] = i.qw; lh[0] = i.qh; for (k in 1..L) { lw[k] = (lw[k - 1] + 1) / 2; lh[k] = (lh[k - 1] + 1) / 2 } }
    /** How many sizes the blending works with. */
    private fun levels() = Array(L + 1) { FloatArray(lw[it] * lh[it]) }
    private val out = Array(4) { levels() }                       // fused detail layers of the four colours
    private val best = levels()                                    // how sharp the chosen detail is
    private val gs = levels(); private val en = levels(); private var tmp = FloatArray(lw[0] * lh[0]); private var n = 0

    /** 5-tap blur and halve. */
    private fun down(s: FloatArray, k: Int, d: FloatArray) { val w = lw[k]; val h = lh[k]; val dw = lw[k + 1]; val t = tmp
        Par.rows(h) { a, b -> for (y in a until b) { val r = y * w; for (x in 0 until dw) { val c = x * 2
            t[r + x] = (s[r + max(0, c - 2)] + s[r + min(w - 1, c + 2)] + 4 * (s[r + max(0, c - 1)] + s[r + min(w - 1, c + 1)]) + 6 * s[r + min(c, w - 1)]) / 16f } } }
        Par.rows(lh[k + 1]) { a, b -> for (y in a until b) { val c = y * 2; val r0 = max(0, c - 2) * w; val r1 = max(0, c - 1) * w; val r2 = min(c, h - 1) * w; val r3 = min(h - 1, c + 1) * w; val r4 = min(h - 1, c + 2) * w
            for (x in 0 until dw) d[y * dw + x] = (t[r0 + x] + t[r4 + x] + 4 * (t[r1 + x] + t[r3 + x]) + 6 * t[r2 + x]) / 16f } } }
    /** Value of the smaller level at a place of the larger one. */
    @Suppress("NOTHING_TO_INLINE") private inline fun up(s: FloatArray, w: Int, h: Int, x: Int, y: Int): Float {
        val x0 = x shr 1; val y0 = y shr 1; val x1 = min(w - 1, x0 + (x and 1)); val y1 = min(h - 1, y0 + (y and 1))
        return (s[y0 * w + x0] + s[y0 * w + x1] + s[y1 * w + x0] + s[y1 * w + x1]) * 0.25f }

    override fun add(n: Int, d: ShortArray, p: DngWriter.Params) {
        if (n == 0) setRef(d)
        val a = if (n == 0 || refP == null) floatArrayOf(1f, 0f, 0f) else Align.scaleShift(refP!!, pyr(d, 1f))
        val w = i.w; val qw = i.qw; val qh = i.qh; val same = a[0] == 1f && a[1] == 0f && a[2] == 0f
        // Colour plane c (4 = brightness) of the frame, resized and shifted onto the reference.
        fun plane(c: Int, o: FloatArray) = Par.rows(qh) { ya, yb -> for (y in ya until yb) for (x in 0 until qw) {
            fun g(px: Int, py: Int): Float { val j = py * 2 * w + px * 2
                return if (c < 4) (d[j + (c shr 1) * w + (c and 1)].toInt() and 0xFFFF) - i.black[c].toFloat()
                else ((d[j].toInt() and 0xFFFF) + (d[j + 1].toInt() and 0xFFFF) + (d[j + w].toInt() and 0xFFFF) + (d[j + w + 1].toInt() and 0xFFFF) - i.blackSum) * 0.25f }
            if (same) o[y * qw + x] = g(x, y) else {
                val fx = ((x - qw / 2f) * a[0] + qw / 2f + a[1]).coerceIn(0f, qw - 1f); val fy = ((y - qh / 2f) * a[0] + qh / 2f + a[2]).coerceIn(0f, qh - 1f)
                val x0 = fx.toInt(); val y0 = fy.toInt(); val x1 = min(qw - 1, x0 + 1); val y1 = min(qh - 1, y0 + 1); val u = fx - x0; val v = fy - y0
                o[y * qw + x] = (g(x0, y0) * (1 - u) + g(x1, y0) * u) * (1 - v) + (g(x0, y1) * (1 - u) + g(x1, y1) * u) * v } } }
        // Sharpness of every layer, from the brightness.
        plane(4, gs[0]); for (k in 0 until L) down(gs[k], k, gs[k + 1])
        val floor = FloatArray(L + 1)
        for (k in 0 until L) { val W = lw[k]; val H = lh[k]; val g = gs[k]; val s = gs[k + 1]; val e = en[k]; val t = tmp; val W1 = lw[k + 1]; val H1 = lh[k + 1]
            Par.rows(H) { ya, yb -> for (y in ya until yb) for (x in 0 until W) e[y * W + x] = abs(g[y * W + x] - up(s, W1, H1, x, y)) }
            // Smoothed over 5×5, so the choice doesn't jump from pixel to pixel; relative to brightness.
            Par.rows(H) { ya, yb -> for (y in ya until yb) for (x in 0 until W) { var q = 0f; for (j in -2..2) q += e[y * W + (x + j).coerceIn(0, W - 1)]; t[y * W + x] = q } }
            Par.rows(H) { ya, yb -> for (y in ya until yb) for (x in 0 until W) { var q = 0f; for (j in -2..2) q += t[(y + j).coerceIn(0, H - 1) * W + x]; e[y * W + x] = q / 25f / (max(0f, g[y * W + x]) + i.range.toFloat() * 0.01f) } }
            floor[k] = 0.5f / (1 shl k) }
        val nS = i.noise[0].toFloat(); val nO = i.noise[1].toFloat(); val rg = i.range.toFloat()
        for (c in 0..3) {
            // en holds the sharpness; the layers of this colour are built in place, level by level.
            var cur = FloatArray(0); plane(c, gsC(0)); cur = gsC(0)
            for (k in 0 until L) { val nxt = gsC(k + 1); down(cur, k, nxt); val W = lw[k]; val H = lh[k]; val W1 = lw[k + 1]; val H1 = lh[k + 1]; val o = out[c][k]; val b = best[k]; val e = en[k]; val g = cur; val m = n.toFloat(); val lumK = gs[k]
                Par.rows(H) { ya, yb -> for (y in ya until yb) for (x in 0 until W) { val q = y * W + x; val lap = g[q] - up(nxt, W1, H1, x, y)
                    if (n == 0) { o[q] = lap; continue }
                    // Below the noise there is no detail to choose: average, which also cleans smooth areas.
                    val sg = max(0f, lumK[q]) / rg; val noise = floor[k] * sqrt(nS * sg + nO) / (sg + 0.01f)
                    if (e[q] < noise && b[q] < noise) o[q] = (o[q] * m + lap) / (m + 1)
                    else if (e[q] > b[q] * 1.03f) o[q] = lap } }
                cur = nxt }
            val o = out[c][L]; if (n == 0) System.arraycopy(cur, 0, o, 0, o.size) else for (q in o.indices) o[q] = (o[q] * n + cur[q]) / (n + 1)
        }
        for (k in 0 until L) { val b = best[k]; val e = en[k]; Par.rows(lh[k]) { ya, yb -> for (q in ya * lw[k] until yb * lw[k]) if (n == 0 || e[q] > b[q] * 1.03f) b[q] = e[q] } }
        this.n++
    }
    private val col = arrayOfNulls<FloatArray>(L + 1)
    /** Weight of the smoothing filter. */
    private fun gsC(k: Int) = col[k] ?: FloatArray(lw[k] * lh[k]).also { col[k] = it }

    override fun finish() { for (c in 0..3) for (k in L - 1 downTo 0) { val W = lw[k]; val o = out[c][k]; val s = out[c][k + 1]; val W1 = lw[k + 1]; val H1 = lh[k + 1]
        Par.rows(lh[k]) { a, b -> for (y in a until b) for (x in 0 until W) o[y * W + x] += up(s, W1, H1, x, y) } } }
    override fun row(y: Int, out: FloatArray) { val r = min(y / 2, i.qh - 1) * i.qw; val p = this.out
        for (x in 0 until i.w) { val c = (y and 1) * 2 + (x and 1); out[x] = p[c][0][r + min(x / 2, i.qw - 1)] / (i.white - i.black[c]).toFloat() } }
}

/**
 * More resolution from hand shake: every frame sees the scene a fraction of a pixel further, so together they fill in
 * the places a single Bayer frame has to guess. All frames stay in memory (outside the app's own heap) and each pixel
 * of the 2× picture is built from the nearby samples of its own colour in every frame.
 */
class DetailStacker(i: StackInfo) : Stacker(i) {
    /** One frame, how it is shifted, and how far each place can be trusted. */
    private class Fr(val px: ShortBuffer, val warp: Warp, val trust: ByteArray?)
    // The press of the shutter shakes the first frame most, so the sharpest of the first few becomes the reference.
    private val early = ArrayList<Pair<ShortBuffer, Pyr>>(); private var refCrisp = 1f
    /** How much fine detail a frame shows: average brightness step between neighbouring quads. Blurred frames show less. */
    private fun crisp(p: Pyr): Float { val part = FloatArray(p.qh)
        Par.rows(p.qh) { a, b -> for (y in a until b) { if (y % 3 != 0) continue; var s = 0f; val o = y * p.qw; for (x in 1 until p.qw) s += abs(p.q[o + x] - p.q[o + x - 1]); part[y] = s } }
        return part.sum() / (p.qw.toFloat() * p.qh / 3) }
    /** Takes the sharpest of the first frames as reference and joins the others. */
    private fun settle() { if (early.isEmpty()) return
        val c = early.map { crisp(it.second) }; val r = c.indices.maxByOrNull { c[it] }!!; val all = early.toList(); early.clear()
        refP = all[r].second; refCrisp = c[r]; fr.add(Fr(all[r].first, Warp.NONE, null))
        all.forEachIndexed { k, (px, p) -> if (k != r) join(px, p, c[k]) } }
    override fun finish() = settle()
    private val fr = ArrayList<Fr>()
    private var held: ShortBuffer? = null
    /** The frame's own memory, kept until the result is written. Call before [add]. */
    fun hold(b: ShortBuffer) { held = b }
    override val scale = 2
    override fun add(n: Int, d: ShortArray, p: DngWriter.Params) {
        val px = held ?: ShortBuffer.wrap(d.copyOf()); held = null
        if (refP == null) { early.add(px to Pyr(i.w, i.h).fill(d, i.blackSum, 1f)); if (early.size == 3) settle(); return }
        val f = pyr(d, 1f); join(px, f, crisp(f))
    }
    /** Lines a frame up and measures where it agrees with the reference. */
    private fun join(px: ShortBuffer, f: Pyr, crisp: Float) {
        // Frames blurred by a shake count much less, clearly sharper ones a little more.
        val worth = (crisp / refCrisp).let { it * it * it }.let { it * it }.coerceIn(0.05f, 1.25f)
        val r = refP!!; val g = Align.global(r, f); val warp = Align.tiles(r, f, g, sub = true)
        // Trust: does this frame's neighbourhood look like the reference's? The allowed difference grows with noise and local contrast.
        val qw = i.qw; val qh = i.qh; val t = ByteArray(qw * qh); val nS = i.noise[0] ; val nO = i.noise[1]; val rg = 4 * i.range
        Par.rows(qh) { a, b -> val ox = FloatArray(qw); val oy = FloatArray(qw)
            for (y in a until b) { warp.row(y, qw, ox, oy)
                for (x in 1 until qw - 1) { val sx = x + Math.round(ox[x] / 2); val sy = y + Math.round(oy[x] / 2)
                    if (y < 1 || y >= qh - 1 || sx < 1 || sy < 1 || sx >= qw - 1 || sy >= qh - 1) continue
                    var m = 0f; var s = 0f; var c = 0f; for (j in -1..1) for (k in -1..1) { val v = r.q[(y + j) * qw + x + k]; m += v; s += v * v; c += f.q[(sy + j) * qw + sx + k] }
                    m /= 9; c /= 9; val vr = max(0f, s / 9 - m * m); val nv = ((nS * max(0f, m) / rg + nO) * 4 * i.range * i.range).toFloat()
                    val q = (m - c) * (m - c) / (nv * 2 / 9 * 6 + vr * 0.25f + 4f); t[y * qw + x] = ((1.6f - q * 0.8f).coerceIn(0f, 1f) * worth * 100).toInt().toByte() } } }
        fr.add(Fr(px, warp, t))
    }
    val frames get() = fr.size

    /** Rows before sharpening, kept per thread: each one is needed for three results. */
    private val recent = ThreadLocal.withInitial { LinkedHashMap<Int, FloatArray>() }
    /** A row of the joined picture before sharpening, kept for its neighbours. */
    private fun joined(y: Int): FloatArray { val m = recent.get()!!; return m[y] ?: run { val a = (if (m.size >= 6) m.remove(m.keys.first())!! else FloatArray(i.w * 2)); build(y, a); m[y] = a; a } }

    /**
     * The joined picture, sharpened: joining spreads every sample over about a pixel, which softens edges. Each value is
     * pushed away from the average of its same-coloured neighbours. Differences the size of noise are left alone, and the
     * result stays close to the range around it, so no bright lines appear beside edges.
     */
    override fun row(y: Int, out: FloatArray) {
        val amount = floatArrayOf(0f, 1.1f, 2f)[i.o.sharp.coerceIn(0, 2)]
        val W = i.w * 2; val m = joined(y); if (amount == 0f || y < 2 || y >= i.h * 2 - 2) { System.arraycopy(m, 0, out, 0, W); return }
        val u = joined(y - 2); val d = joined(y + 2); val nS = i.noise[0].toFloat(); val nO = i.noise[1].toFloat(); val k = 1.2f / sqrt(max(1f, fr.size * 0.5f))
        for (x in 0 until W) { val v = m[x]; if (x < 2 || x >= W - 2) { out[x] = v; continue }
            val a = m[x - 2]; val b = m[x + 2]; val c = u[x]; val e = d[x]
            val df = v - (a + b + c + e) * 0.25f; val gate = k * sqrt(nS * max(0f, v) + nO); val s = if (df > gate) df - gate else if (df < -gate) df + gate else 0f
            val lo = min(v, min(min(a, b), min(c, e))); val hi = max(v, max(max(a, b), max(c, e))); val room = (hi - lo) * 0.30f
            out[x] = (v + s * amount).coerceIn(lo - room, hi + room) }
    }
    /** Collects the samples of all frames for one row of the double-size picture. */
    private fun build(y: Int, out: FloatArray) {
        val w = i.w; val h = i.h; val qw = i.qw; val cfa = i.first.cfa; val yr = (y + 0.5f) / 2 - 0.5f; val qy = (y / 4).coerceIn(0, i.qh - 1)
        val num = FloatArray(w * 2); val den = FloatArray(w * 2); val ox = FloatArray(qw); val oy = FloatArray(qw)
        val bl = FloatArray(4) { i.black[it].toFloat() }; val inv = FloatArray(4) { (1.0 / (i.white - i.black[it])).toFloat() }
        // Bayer places holding the colour of an even and an odd output pixel (green has two).
        val sites = Array(2) { x -> val c = cfa[(y and 1) * 2 + x]; (0..3).filter { cfa[it] == c }.toIntArray() }
        for ((n, f) in fr.withIndex()) {
            f.warp.row(qy, qw, ox, oy); val tr = f.trust; val px = f.px
            for (x in 0 until w * 2) { val qx = min(x shr 2, qw - 1)
                val t = if (tr == null) 1f else tr[qy * qw + qx] / 100f; if (t <= 0f) continue
                val fx = (x + 0.5f) / 2 - 0.5f + ox[qx]; val fy = yr + oy[qx]
                for (s in sites[x and 1]) { val cx = s and 1; val cy = s shr 1
                    val ix = Math.round((fx - cx) / 2) * 2 + cx; val iy = Math.round((fy - cy) / 2) * 2 + cy
                    if (ix < 0 || iy < 0 || ix >= w || iy >= h) continue
                    val dx = fx - ix; val dy = fy - iy; val k = t * K[min(255, ((dx * dx + dy * dy) * 100).toInt())] + (if (n == 0) 0.004f else 0f)
                    num[x] += k * ((px.get(iy * w + ix).toInt() and 0xFFFF) - bl[s]) * inv[s]; den[x] += k }
            }
        }
        for (x in 0 until w * 2) out[x] = if (den[x] > 0f) num[x] / den[x] else 0f
    }
    override fun previewRow(y: Int, out: FloatArray) { val p = fr[0].px; for (x in 0 until i.w) { val b = bl(y, x); out[x] = (((p.get(y * i.w + x).toInt() and 0xFFFF) - b) / (i.white - b)).toFloat() } }
    /** Weight by squared distance (in hundredths of a raw pixel²). The more frames, the closer the samples have to be: finer detail. */
    private val K by lazy { val s = if (fr.size >= 16) 0.42 else if (fr.size >= 11) 0.46 else 0.52; FloatArray(256) { exp(-it / 100.0 / (2 * s * s)).toFloat() } }
}
