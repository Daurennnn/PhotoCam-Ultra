package com.photocamultra

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Subject tracker for AF-T, on the preview's luminance.
 *
 *  - Normalised cross-correlation: unaffected by the subject getting brighter or darker.
 *  - Coarse-to-fine: a wide search on a half-size image, refined at full working size, centred
 *    where the subject is expected to be (its recent velocity), so fast movement stays inside the window.
 *  - Two templates: the first look of the subject (never changes, prevents drifting onto the
 *    background) and an adaptive one that follows slow changes in pose and light.
 *  - Size changes (walking toward / away) by testing slightly smaller and larger matches.
 *  - When lost, the whole frame is searched for the subject every frame, so it is picked up
 *    again when it reappears.
 */
class Tracker {
    // Working image ~320 px wide (level 0) and half that (level 1).
    private var w0 = 0; private var h0 = 0; private var l0 = FloatArray(0)
    private var w1 = 0; private var h1 = 0; private var l1 = FloatArray(0)
    private var scaleIn = 1f   // input pixels per working pixel

    private val T = 32                       // template side at level 0
    private val T1 = T / 2                   // at level 1
    private var anchor = FloatArray(T * T); private var adapt = FloatArray(T * T)
    private var anchor1 = FloatArray(T1 * T1)

    private var x = 0f; private var y = 0f        // centre, level-0 pixels
    private var vx = 0f; private var vy = 0f      // velocity per frame
    private var s = 1f                            // size relative to the first look
    var active = false; private set
    /**
     * Persistent: accepts weaker matches, learns the subject's changing look more slowly (so a passing
     * object can't take over), searches wider and waits much longer before calling it lost.
     */
    @Volatile var sticky = false
    private val lockMin get() = if (sticky) 0.42f else 0.55f
    private val learnMin get() = if (sticky) 0.80f else 0.75f
    private val learnRate get() = if (sticky) 0.06f else 0.15f
    private val lostAfter get() = if (sticky) 25 else 6
    var lostFrames = 0; private set
    var lastScore = 0f; private set

    /** Builds the working images from a luminance plane (row stride rs, pixel stride ps). */
    fun load(yb: ByteArray, w: Int, h: Int, rs: Int, ps: Int) {
        val f = max(1, (w / 320f).roundToInt()); scaleIn = f.toFloat()
        val nw = w / f; val nh = h / f
        if (nw != w0 || nh != h0) { w0 = nw; h0 = nh; l0 = FloatArray(nw * nh); w1 = nw / 2; h1 = nh / 2; l1 = FloatArray(w1 * h1) }
        val inv = 1f / (f * f)
        for (yy in 0 until h0) for (xx in 0 until w0) {
            var acc = 0
            val bx = xx * f; val by = yy * f
            for (j in 0 until f) { val r = (by + j) * rs; for (i in 0 until f) acc += yb[r + (bx + i) * ps].toInt() and 0xFF }
            l0[yy * w0 + xx] = acc * inv
        }
        for (yy in 0 until h1) for (xx in 0 until w1) {
            val a = 2 * yy * w0 + 2 * xx
            l1[yy * w1 + xx] = (l0[a] + l0[a + 1] + l0[a + w0] + l0[a + w0 + 1]) * 0.25f
        }
    }

    /** Start on the point (normalised 0..1). */
    fun start(nx: Float, ny: Float) {
        x = (nx * w0).coerceIn(0f, w0 - 1f); y = (ny * h0).coerceIn(0f, h0 - 1f)
        vx = 0f; vy = 0f; s = 1f
        patch(l0, w0, h0, x, y, 1f, T, anchor); anchor.copyInto(adapt)
        patch(l1, w1, h1, x / 2, y / 2, 1f, T1, anchor1)
        active = true; lostFrames = 0; lastScore = 1f
    }

    /** Forgets the subject. */
    fun stop() { active = false }

    /** Track one frame (after load). Returns (nx, ny, locked). */
    fun step(): Triple<Float, Float, Boolean> {
        if (!active) return Triple(0.5f, 0.5f, false)
        val px = x + vx; val py = y + vy
        // 1. Coarse: ±28 working px around the prediction, on the half-size image, anchor template.
        val R = if (lostFrames > 0) (if (sticky) 56 else 40) else (if (sticky) 36 else 28)
        val cands = ArrayList<FloatArray>()   // (x, y, score) at level 0
        coarse(px / 2, py / 2, R / 2, cands, 3)
        cands.add(floatArrayOf(px, py, 0f)); cands.add(floatArrayOf(x, y, 0f))
        // 2. Fine: ±3 px around each candidate, three sizes, best of the two templates.
        var bx = x; var by = y; var bs = s; var best = -2f
        val buf = FloatArray(T * T)
        for (c in cands) for (sc in floatArrayOf(s, s * 0.92f, s * 1.08f)) {
            if (sc < 0.4f || sc > 2.5f) continue
            for (dy in -3..3) for (dx in -3..3) {
                val cx = c[0] + dx; val cy = c[1] + dy
                if (!patch(l0, w0, h0, cx, cy, sc, T, buf)) continue
                val score = max(dot(buf, adapt), dot(buf, anchor) * 0.98f)
                if (score > best) { best = score; bx = cx; by = cy; bs = sc }
            }
        }
        lastScore = best
        if (best >= lockMin) {
            // Locked: follow it, learn its velocity and slowly its changing look.
            vx = vx * 0.5f + (bx - x) * 0.5f; vy = vy * 0.5f + (by - y) * 0.5f
            x = bx; y = by; s = s * 0.7f + bs * 0.3f
            if (best >= learnMin) { patch(l0, w0, h0, x, y, s, T, buf); val lr = learnRate; for (k in adapt.indices) adapt[k] = adapt[k] * (1 - lr) + buf[k] * lr; normalise(adapt) }
            lostFrames = 0
        } else {
            lostFrames++
            // Sticky: keep coasting along the last motion for a while (subject behind something).
            if (sticky && lostFrames < lostAfter) { x = (x + vx).coerceIn(0f, w0 - 1f); y = (y + vy).coerceIn(0f, h0 - 1f); vx *= 0.85f; vy *= 0.85f } else { vx *= 0.6f; vy *= 0.6f }
            // 3. Lost: look for the first look of the subject anywhere in the frame.
            val g = ArrayList<FloatArray>()
            coarse(w1 / 2f, h1 / 2f, max(w1, h1), g, 1, stride = 2)
            g.firstOrNull()?.let { c ->
                if (c[2] >= (if (sticky) 0.55f else 0.6f)) {
                    var gb = -2f; var gx = c[0]; var gy = c[1]
                    for (dy in -3..3) for (dx in -3..3) if (patch(l0, w0, h0, c[0] + dx, c[1] + dy, 1f, T, buf)) {
                        val sc = dot(buf, anchor); if (sc > gb) { gb = sc; gx = c[0] + dx; gy = c[1] + dy } }
                    if (gb >= (if (sticky) 0.56f else 0.62f)) { x = gx; y = gy; s = 1f; vx = 0f; vy = 0f; lostFrames = 0; lastScore = gb; anchor.copyInto(adapt) }
                }
            }
        }
        return Triple(x / w0, y / h0, lostFrames < lostAfter)
    }

    /** Best few positions of the half-size anchor around (cx, cy) on level 1, as level-0 coordinates. */
    private fun coarse(cx: Float, cy: Float, r: Int, out: ArrayList<FloatArray>, keep: Int, stride: Int = 1) {
        val buf = FloatArray(T1 * T1)
        val found = ArrayList<FloatArray>()
        val x0 = max(0, (cx - r).toInt()); val x1 = min(w1 - 1, (cx + r).toInt())
        val y0 = max(0, (cy - r).toInt()); val y1 = min(h1 - 1, (cy + r).toInt())
        var yy = y0
        while (yy <= y1) { var xx = x0
            while (xx <= x1) {
                if (patch(l1, w1, h1, xx.toFloat(), yy.toFloat(), 1f, T1, buf)) found.add(floatArrayOf(xx * 2f, yy * 2f, dot(buf, anchor1)))
                xx += stride }
            yy += stride }
        found.sortByDescending { it[2] }
        // keep distinct peaks
        for (f in found) { if (out.size >= keep) break
            if (out.none { abs(it[0] - f[0]) < 6 && abs(it[1] - f[1]) < 6 }) out.add(f) }
    }

    /** Zero-mean, unit-length patch of side n centred at (cx, cy), sampled with spacing sc. False if outside. */
    private fun patch(img: FloatArray, w: Int, h: Int, cx: Float, cy: Float, sc: Float, n: Int, out: FloatArray): Boolean {
        val half = (n - 1) / 2f * sc
        // Centre must be inside; a patch reaching past the edge repeats the edge pixels (subject partly out of frame).
        if (cx < 0 || cy < 0 || cx > w - 1 || cy > h - 1) return false
        var k = 0; var mean = 0f
        for (j in 0 until n) { val sy = (cy - half + j * sc).coerceIn(0f, h - 1f); val iy = sy.toInt(); val fy = sy - iy; val r0 = iy * w; val r1 = min(iy + 1, h - 1) * w
            for (i in 0 until n) { val sx = (cx - half + i * sc).coerceIn(0f, w - 1f); val ix = sx.toInt(); val fx = sx - ix; val ix1 = min(ix + 1, w - 1)
                val v = (img[r0 + ix] * (1 - fx) + img[r0 + ix1] * fx) * (1 - fy) + (img[r1 + ix] * (1 - fx) + img[r1 + ix1] * fx) * fy
                out[k++] = v; mean += v } }
        mean /= n * n
        for (i in 0 until n * n) out[i] -= mean
        normalise(out)
        return true
    }

    /** Length 1, so brightness and contrast don't matter when patches are compared. */
    private fun normalise(a: FloatArray) {
        var e = 0f; for (v in a) e += v * v
        val inv = if (e > 1e-3f) 1f / sqrt(e) else 0f
        for (i in a.indices) a[i] *= inv
    }

    /** Similarity of two normalised patches, 1 = the same. */
    private fun dot(a: FloatArray, b: FloatArray): Float { var s = 0f; for (i in a.indices) s += a[i] * b[i]; return s }
}
