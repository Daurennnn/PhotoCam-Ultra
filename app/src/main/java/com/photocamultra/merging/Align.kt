package com.photocamultra

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/*
 * Lining up RAW frames.
 *
 * Everything here works on the brightness of 2×2 Bayer blocks ("quads"), so one unit = 2 raw pixels.
 *   Pyr    – brightness picture of a frame at 1/2, 1/8 and 1/16 of the raw size
 *   Align  – finds the shift of a whole frame, then of every tile, then the rotation that explains the tiles
 *   Warp   – the result: a shift for every place in the picture
 *   Stars  – finds stars and follows them from frame to frame
 */

/** Brightness pyramid. [gain] brings a frame of another exposure to the reference's brightness. */
class Pyr(val w: Int, val h: Int) {
    val qw = w / 2; val qh = h / 2
    val w1 = qw / 4; val h1 = qh / 4
    val w2 = w1 / 2; val h2 = h1 / 2
    val q = FloatArray(qw * qh); val l1 = FloatArray(w1 * h1); val l2 = FloatArray(w2 * h2)

    /** Builds the pyramid from RAW pixels. */
    fun fill(d: ShortArray, blackSum: Float, gain: Float): Pyr {
        Par.rows(qh) { a, b -> for (y in a until b) { var i = 2 * y * w; var o = y * qw
            repeat(qw) {
                q[o++] = ((d[i].toInt() and 0xFFFF) + (d[i + 1].toInt() and 0xFFFF) + (d[i + w].toInt() and 0xFFFF) + (d[i + w + 1].toInt() and 0xFFFF) - blackSum) * gain
                i += 2 } } }
        down(q, qw, l1, w1, h1, 4); down(l1, w1, l2, w2, h2, 2)
        return this
    }
    /** Smaller version of a picture, averaging f × f pixels. */
    private fun down(src: FloatArray, sw: Int, out: FloatArray, dw: Int, dh: Int, f: Int) = Par.rows(dh) { a, b ->
        val k = 1f / (f * f)
        for (y in a until b) for (x in 0 until dw) { var s = 0f
            for (j in 0 until f) { val r = (y * f + j) * sw + x * f; for (i in 0 until f) s += src[r + i] }
            out[y * dw + x] = s * k }
    }
}

/**
 * Shift of every place of the reference frame, in raw pixels, held on a coarse grid (one value per tile, at the tile's
 * centre) and interpolated in between. A place (x, y) of the reference is found at (x + dx, y + dy) in the other frame.
 */
class Warp(val nx: Int, val ny: Int, val tile: Int, val dx: FloatArray, val dy: FloatArray) {
    /** Same shift everywhere: the fast case. */
    val uniform = (1 until dx.size).all { dx[it] == dx[0] && dy[it] == dy[0] }

    /** Shifts along one row of quads, into [ox], [oy]. */
    fun row(qy: Int, qw: Int, ox: FloatArray, oy: FloatArray) {
        if (uniform) { java.util.Arrays.fill(ox, 0, qw, dx[0]); java.util.Arrays.fill(oy, 0, qw, dy[0]); return }
        val t = tile.toFloat()
        val fy = ((qy + 0.5f) / t - 0.5f).coerceIn(0f, (ny - 1).toFloat()); val y0 = fy.toInt().coerceAtMost(max(0, ny - 2)); val v = fy - y0
        val r0 = y0 * nx; val r1 = min(ny - 1, y0 + 1) * nx
        for (x in 0 until qw) {
            val fx = ((x + 0.5f) / t - 0.5f).coerceIn(0f, (nx - 1).toFloat()); val x0 = fx.toInt().coerceAtMost(max(0, nx - 2)); val x1 = min(nx - 1, x0 + 1); val u = fx - x0
            ox[x] = (dx[r0 + x0] * (1 - u) + dx[r0 + x1] * u) * (1 - v) + (dx[r1 + x0] * (1 - u) + dx[r1 + x1] * u) * v
            oy[x] = (dy[r0 + x0] * (1 - u) + dy[r0 + x1] * u) * (1 - v) + (dy[r1 + x0] * (1 - u) + dy[r1 + x1] * u) * v
        }
    }
    companion object {
        fun shift(x: Float, y: Float) = Warp(1, 1, 1 shl 20, floatArrayOf(x), floatArrayOf(y))
        val NONE = shift(0f, 0f)
        /** Nearest even number: keeps red on red and blue on blue. */
        fun even(v: Float): Int = Math.round(v * 0.5f) * 2
    }
}

/** Finds how a frame is shifted against the reference, from the whole frame down to small tiles. */
object Align {
    /** Largest shift that can be found, in raw pixels (±10 at 1/16 scale). */
    const val LIMIT = 160
    private const val T = 64          // tile side in quads

    /** Mean absolute difference between a and b moved by (ox, oy). Values above [cap] (burnt out in one frame) don't count. */
    private fun sad(a: FloatArray, b: FloatArray, w: Int, h: Int, x0: Int, y0: Int, x1: Int, y1: Int, ox: Int, oy: Int, step: Int, cap: Float): Float {
        var s = 0f; var n = 0; var y = max(y0, -oy); val ye = min(y1, h - oy); val xs = max(x0, -ox); val xe = min(x1, w - ox)
        while (y < ye) { var i = y * w + xs; var j = (y + oy) * w + xs + ox; val e = y * w + xe
            while (i < e) { val p = a[i]; val r = b[j]; if (p < cap && r < cap) { s += abs(p - r); n++ }; i += step; j += step }
            y += step }
        return if (n > 16) s / n else Float.MAX_VALUE
    }

    /**
     * Shift of the whole frame in raw pixels (even numbers). Several coarse candidates and "no shift" are refined, so
     * repeating patterns can't lock onto the wrong period.
     */
    fun global(r: Pyr, f: Pyr, cap: Float = Float.MAX_VALUE): IntArray {
        fun scan(a: FloatArray, b: FloatArray, w: Int, h: Int, cx: Int, cy: Int, rad: Int, margin: Int, step: Int): List<Triple<Int, Int, Float>> {
            val side = 2 * rad + 1; val res = FloatArray(side * side); val m = min(margin, min(w, h) / 4)
            Par.rows(res.size, 1) { p, q -> for (k in p until q) res[k] = sad(a, b, w, h, m, m, w - m, h - m, cx - rad + k % side, cy - rad + k / side, step, cap) }
            return res.indices.sortedBy { res[it] }.map { Triple(cx - rad + it % side, cy - rad + it / side, res[it]) }
        }
        val coarse = scan(r.l2, f.l2, r.w2, r.h2, 0, 0, 10, 12, 2)
        val cands = (coarse.take(3).map { it.first to it.second } + (0 to 0)).distinct()
        var bx = 0; var by = 0; var bs = Float.MAX_VALUE
        for ((cx, cy) in cands) {
            val m = scan(r.l1, f.l1, r.w1, r.h1, cx * 2, cy * 2, 2, 24, 2)[0]
            val g = scan(r.q, f.q, r.qw, r.qh, m.first * 4, m.second * 4, 3, 100, 5)[0]
            if (g.third < bs) { bs = g.third; bx = g.first; by = g.second }
        }
        return intArrayOf(bx * 2, by * 2)
    }

    /**
     * Separate shift for every tile, starting from the whole-frame shift: follows rotation, perspective and larger
     * moving things. Flat tiles, where nothing can be measured, take the whole-frame shift. [sub] = finer than a pixel.
     */
    fun tiles(r: Pyr, f: Pyr, g: IntArray, cap: Float = Float.MAX_VALUE, sub: Boolean = false): Warp {
        val nx = (r.qw + T - 1) / T; val ny = (r.qh + T - 1) / T
        val gx = g[0] / 2; val gy = g[1] / 2
        val vx = IntArray(nx * ny); val vy = IntArray(nx * ny); val sure = BooleanArray(nx * ny)
        Par.rows(nx * ny, 4) { p, q -> for (k in p until q) {
            val tx = k % nx; val ty = k / nx
            // 1/8 scale: ±3 around the whole-frame shift (±24 raw pixels), on an area a little larger than the tile.
            val c = T / 4; val a0 = tx * c - c / 4; val b0 = ty * c - c / 4
            var bx = 0; var by = 0; var best = Float.MAX_VALUE; var home = Float.MAX_VALUE
            val hx = Math.round(gx / 4f); val hy = Math.round(gy / 4f)
            for (oy in -3..3) for (ox in -3..3) {
                val s = sad(r.l1, f.l1, r.w1, r.h1, max(0, a0), max(0, b0), min(r.w1, a0 + c * 3 / 2), min(r.h1, b0 + c * 3 / 2), hx + ox, hy + oy, 1, cap)
                if (ox == 0 && oy == 0) home = s
                if (s < best) { best = s; bx = ox; by = oy }
            }
            // Only leave the whole-frame shift for a clear gain: noise alone always finds a slightly better place.
            if (best > home * 0.90f) { bx = 0; by = 0 }
            val sx = if (bx == 0) gx else (hx + bx) * 4; val sy = if (by == 0) gy else (hy + by) * 4
            var fx = 0; var fy = 0; var fb = Float.MAX_VALUE; var fh = Float.MAX_VALUE
            for (oy in -3..3) for (ox in -3..3) {
                val s = sad(r.q, f.q, r.qw, r.qh, tx * T, ty * T, min(r.qw, (tx + 1) * T), min(r.qh, (ty + 1) * T), sx + ox, sy + oy, 2, cap)
                if (ox == 0 && oy == 0) fh = s
                if (s < fb) { fb = s; fx = ox; fy = oy }
            }
            val clear = fb < fh * 0.96f
            if (!clear) { fx = 0; fy = 0 }
            vx[k] = sx + fx; vy[k] = sy + fy; sure[k] = clear || bx != 0 || by != 0 || textured(r, tx, ty)
        } }
        // A lone tile that disagrees with all its neighbours is a mistake: take the middle value of the 3×3 around it.
        val ox = FloatArray(nx * ny); val oy = FloatArray(nx * ny); val lx = IntArray(9); val ly = IntArray(9)
        for (ty in 0 until ny) for (tx in 0 until nx) { var n = 0
            for (j in -1..1) for (i in -1..1) { val a = tx + i; val b = ty + j
                if (a in 0 until nx && b in 0 until ny && sure[b * nx + a]) { lx[n] = vx[b * nx + a]; ly[n] = vy[b * nx + a]; n++ } }
            if (n >= 3) { java.util.Arrays.sort(lx, 0, n); java.util.Arrays.sort(ly, 0, n); ox[ty * nx + tx] = lx[n / 2].toFloat(); oy[ty * nx + tx] = ly[n / 2].toFloat() }
            else { ox[ty * nx + tx] = gx.toFloat(); oy[ty * nx + tx] = gy.toFloat() } }
        if (sub) Par.rows(nx * ny, 4) { p, q -> for (k in p until q) lucasKanade(r, f, k % nx, k / nx, k, ox, oy) }
        for (k in ox.indices) { ox[k] *= 2f; oy[k] *= 2f }
        return Warp(nx, ny, T, ox, oy)
    }

    /** Enough detail to measure a shift: neighbouring pixels differ by clearly more than the noise. */
    private fun textured(r: Pyr, tx: Int, ty: Int): Boolean {
        val c = T / 4; var s = 0f; var m = 0f; var n = 0
        for (y in ty * c until min(r.h1 - 1, (ty + 1) * c)) for (x in tx * c until min(r.w1 - 1, (tx + 1) * c)) { val i = y * r.w1 + x; val v = r.l1[i]
            s += abs(v - r.l1[i + 1]) + abs(v - r.l1[i + r.w1]); m += v; n++ }
        return n > 0 && s > n * (4f + 0.03f * m / n)
    }

    /** Refines one tile to a fraction of a quad from the brightness slopes (Lucas–Kanade). */
    private fun lucasKanade(r: Pyr, f: Pyr, tx: Int, ty: Int, k: Int, ox: FloatArray, oy: FloatArray) {
        val w = r.qw; val h = r.qh; var ux = ox[k]; var uy = oy[k]; val sx = ux; val sy = uy
        repeat(3) {
            var a = 0.0; var b = 0.0; var c = 0.0; var p = 0.0; var q = 0.0
            var y = max(1, ty * T); val ye = min(h - 1, (ty + 1) * T)
            while (y < ye) { var x = max(1, tx * T); val xe = min(w - 1, (tx + 1) * T)
                while (x < xe) {
                    val fx = x + ux; val fy = y + uy; val ix = Math.floor(fx.toDouble()).toInt(); val iy = Math.floor(fy.toDouble()).toInt()
                    if (ix >= 0 && iy >= 0 && ix + 1 < w && iy + 1 < h) {
                        val i = y * w + x; val u = fx - ix; val v = fy - iy; val j = iy * w + ix
                        val s = (f.q[j] * (1 - u) + f.q[j + 1] * u) * (1 - v) + (f.q[j + w] * (1 - u) + f.q[j + w + 1] * u) * v
                        val gx = (r.q[i + 1] - r.q[i - 1]) * 0.5f; val gy = (r.q[i + w] - r.q[i - w]) * 0.5f; val e = r.q[i] - s
                        a += gx * gx; b += gx * gy; c += gy * gy; p += gx * e; q += gy * e
                    }
                    x += 1 }
                y += 1 }
            val det = a * c - b * b
            if (det < 1e-3 * (a + c) * (a + c) || det <= 0) return
            ux += ((c * p - b * q) / det).toFloat().coerceIn(-1f, 1f); uy += ((a * q - b * p) / det).toFloat().coerceIn(-1f, 1f)
            if (abs(ux - sx) > 1.5f || abs(uy - sy) > 1.5f) return      // ran away: keep the measured whole-quad shift
        }
        ox[k] = ux; oy[k] = uy
    }

    /**
     * The one shift + rotation + size change that explains most tiles. For modes where motion must stay blurred
     * (ND, light trails): the camera's own movement is taken out, but nothing that moves in the picture is followed.
     */
    fun rigid(t: Warp): Warp {
        val n = t.dx.size; if (n < 6) return t
        val cx = (t.nx - 1) / 2f; val cy = (t.ny - 1) / 2f; val on = BooleanArray(n) { true }
        var a = 0.0; var b = 0.0; var s = 0.0; var r = 0.0
        repeat(5) {
            // dx = a + s·X − r·Y,  dy = b + r·X + s·Y
            var m = 0; var sx = 0.0; var sy = 0.0; var su = 0.0; var sv = 0.0
            for (k in 0 until n) if (on[k]) { m++; sx += k % t.nx - cx; sy += k / t.nx - cy; su += t.dx[k]; sv += t.dy[k] }
            if (m < 6) return Warp.shift(median(t.dx), median(t.dy))
            val mx = sx / m; val my = sy / m; val mu = su / m; val mv = sv / m; var d = 0.0; var ps = 0.0; var pr = 0.0
            for (k in 0 until n) if (on[k]) { val x = k % t.nx - cx - mx; val y = k / t.nx - cy - my; val u = t.dx[k] - mu; val v = t.dy[k] - mv
                d += x * x + y * y; ps += x * u + y * v; pr += x * v - y * u }
            if (d > 0) { s = ps / d; r = pr / d }
            a = mu - s * mx + r * my; b = mv - r * mx - s * my
            val err = FloatArray(n) { k -> val x = k % t.nx - cx; val y = k / t.nx - cy
                sqrt(((a + s * x - r * y - t.dx[k]).let { it * it } + (b + r * x + s * y - t.dy[k]).let { it * it }).toFloat()) }
            val lim = max(2.5f, 2.5f * median(err)); for (k in 0 until n) on[k] = err[k] <= lim
        }
        return Warp(t.nx, t.ny, t.tile, FloatArray(n) { k -> (a + s * (k % t.nx - cx) - r * (k / t.nx - cy)).toFloat() },
            FloatArray(n) { k -> (b + r * (k % t.nx - cx) + s * (k / t.nx - cy)).toFloat() })
    }
    /** The value in the middle. */
    private fun median(v: FloatArray): Float { val c = v.copyOf(); c.sort(); return c[c.size / 2] }

    /** Focus changes the picture size a little. Returns (size, shift x, shift y in quads) for focus stacking. */
    fun scaleShift(r: Pyr, f: Pyr): FloatArray {
        val cw = r.w1 / 2f; val ch = r.h1 / 2f
        fun cost(a: FloatArray, b: FloatArray, w: Int, h: Int, sc: Float, ox: Float, oy: Float, step: Int, m: Int): Float {
            var s = 0f; var n = 0; val hw = w / 2f; val hh = h / 2f; var y = m
            while (y < h - m) { val yb = Math.round((y - hh) * sc + hh + oy); if (yb in 0 until h) { var x = m
                while (x < w - m) { val xb = Math.round((x - hw) * sc + hw + ox); if (xb in 0 until w) { s += abs(a[y * w + x] - b[yb * w + xb]); n++ }; x += step } }
                y += step }
            return if (n > 0) s / n else Float.MAX_VALUE
        }
        val scales = FloatArray(17) { 0.96f + it * 0.005f }; val res = Array(scales.size) { FloatArray(3) }
        Par.rows(scales.size, 1) { p, q -> for (k in p until q) { var best = Float.MAX_VALUE
            for (oy in -5..5) for (ox in -5..5) { val c = cost(r.l1, f.l1, r.w1, r.h1, scales[k], ox.toFloat(), oy.toFloat(), 4, min(16, (min(cw, ch) / 4).toInt()))
                if (c < best) { best = c; res[k][0] = c; res[k][1] = ox.toFloat(); res[k][2] = oy.toFloat() } } } }
        val k = res.indices.minByOrNull { res[it][0] }!!
        // Then on the full quad picture: size in 1/1000, shift to half a quad.
        var sc = scales[k]; var x = res[k][1] * 4; var y = res[k][2] * 4; val m = min(60, min(r.qw, r.qh) / 8)
        for (st in floatArrayOf(4f, 2f, 1f, 0.5f)) {
            val opts = ArrayList<FloatArray>()
            for (ds in -2..2) for (dy in -1..1) for (dx in -1..1) opts.add(floatArrayOf(sc + ds * 0.0005f * st, x + dx * st, y + dy * st))
            val c = FloatArray(opts.size)
            Par.rows(opts.size, 1) { p, q -> for (i in p until q) c[i] = cost(r.q, f.q, r.qw, r.qh, opts[i][0], opts[i][1], opts[i][2], 7, m) }
            val o = opts[c.indices.minByOrNull { c[it] }!!]; sc = o[0]; x = o[1]; y = o[2]
        }
        return floatArrayOf(sc, x, y)
    }
}

/**
 * How sharp a frame is, separately across and down: the mean square of its brightness steps, without the share that noise adds.
 * Hand shake smears in one direction, so the two are never added up. Only for comparing frames of one series.
 */
object Sharp {
    fun of(d: ShortArray, w: Int, h: Int, p: DngWriter.Params): DoubleArray {
        val b = p.black.sum(); val range = p.white - p.black[0]; val (nS, nO) = StackInfo.noiseOf(p); val full = 4 * range * 0.9; val qh = h / 2; val qw = w / 2
        val part = java.util.Collections.synchronizedList(ArrayList<DoubleArray>())
        /** Brightness of one 2 × 2 block. */
        fun q(x: Int, y: Int): Double { val i = 2 * y * w + 2 * x; return (d[i].toInt() and 0xFFFF) + (d[i + 1].toInt() and 0xFFFF) + (d[i + w].toInt() and 0xFFFF) + (d[i + w + 1].toInt() and 0xFFFF) - b }
        Par.rows(qh / 3 - 1) { r0, r1 -> var sx = 0.0; var sy = 0.0; var n = 0.0
            for (r in r0 until r1) { val y = r * 3; for (x in 0 until qw - 2 step 3) { val a = q(x, y); val u = q(x + 2, y); val v = q(x, y + 2); if (a > full || u > full || v > full) continue
                // Noise of the difference of two blocks: twice the variance of one.
                val nz = 8 * range * range * (nS * maxOf(0.0, a) / (4 * range) + nO); sx += (a - u) * (a - u) - nz; sy += (a - v) * (a - v) - nz; n++ } }
            part.add(doubleArrayOf(sx, sy, n)) }
        val n = part.sumOf { it[2] }; return if (n == 0.0) DoubleArray(2) else DoubleArray(2) { k -> maxOf(0.0, part.sumOf { it[k] } / n) }
    }
    /** Sharpness against the best of the series, 0..1: the worse of the two directions decides. */
    fun against(s: DoubleArray, best: DoubleArray): Double = (0..1).minOf { if (best[it] <= 0) 1.0 else s[it] / best[it] }
}

/** Finds stars and follows the sky's turning. Positions in quads. */
object Stars {
    /** A star: place and brightness. */
    class Star(val x: Float, val y: Float, val v: Float)
    /** Where a place of the first frame is in this one: x' = a·x − b·y + tx, y' = b·x + a·y + ty. */
    class Move(val a: Float = 1f, val b: Float = 0f, val tx: Float = 0f, val ty: Float = 0f) {
        fun x(x: Float, y: Float) = a * x - b * y + tx
        fun y(x: Float, y: Float) = b * x + a * y + ty
        val size: Float get() = max(abs(tx), abs(ty))
    }

    /** The brightest points of light, spread over the whole picture. */
    fun find(p: Pyr, max: Int = 260, least: Float = 60f): List<Star> {
        val w = p.qw; val h = p.qh; val q = p.q
        val cols = 16; val rowsN = 12; val cell = Array(cols * rowsN) { ArrayList<Star>() }
        Par.rows(h - 12, 16) { a, b ->
            val mine = ArrayList<Star>()
            for (y in a + 6 until b + 6) for (x in 6 until w - 6) { val i = y * w + x; val v = q[i]
                if (v <= q[i - 1] || v < q[i + 1] || v <= q[i - w] || v < q[i + w] || v <= q[i - w - 1] || v < q[i + w + 1]) continue
                // Dark ring around it, and light only in the middle: a point, not an edge or a lamp.
                var ring = 0f; var top = 0f
                for (k in RING) { val r = q[i + k[0] * w + k[1]]; ring += r; if (r > top) top = r }
                ring /= RING.size
                val peak = v - ring; if (peak < least || top - ring > peak * 0.35f || peak < ring * 0.12f) continue
                var s = 0f; var sx = 0f; var sy = 0f
                for (dy in -2..2) for (dx in -2..2) { val e = max(0f, q[i + dy * w + dx] - ring); s += e; sx += e * dx; sy += e * dy }
                if (s < peak * 1.6f) continue                    // a single hot pixel, not a star
                mine.add(Star(x + sx / s, y + sy / s, s)) }
            synchronized(cell) { for (s in mine) cell[(s.y * rowsN / h).toInt().coerceIn(0, rowsN - 1) * cols + (s.x * cols / w).toInt().coerceIn(0, cols - 1)].add(s) }
        }
        // The brightest of every area, so one bright region doesn't decide everything.
        val per = max(2, max / (cols * rowsN) + 1)
        return cell.flatMap { c -> c.sortedByDescending { it.v }.take(per) }.sortedByDescending { it.v }.take(max)
    }
    private val RING = ArrayList<IntArray>().apply { for (y in -5..5) for (x in -5..5) { val d = x * x + y * y; if (d in 20..29) add(intArrayOf(y, x)) } }.toTypedArray()

    /** Movement from the first frame's stars to this frame's, starting near [guess]; null when too few stars agree. */
    fun match(ref: List<Star>, cur: List<Star>, guess: Move, reach: Float = 14f): Move? {
        if (ref.size < 8 || cur.size < 8) return null
        // Vote: the shift most star pairs share.
        val n = (reach * 2 + 1).toInt(); val votes = IntArray(n * n)
        for (s in ref) { val px = guess.x(s.x, s.y); val py = guess.y(s.x, s.y)
            for (c in cur) { val dx = c.x - px; val dy = c.y - py; if (abs(dx) < reach && abs(dy) < reach) votes[(dy + reach).toInt() * n + (dx + reach).toInt()]++ } }
        var best = 0; var bi = -1
        for (y in 0 until n) for (x in 0 until n) { var v = 0; for (j in -1..1) for (i in -1..1) if (x + i in 0 until n && y + j in 0 until n) v += votes[(y + j) * n + x + i]
            if (v > best) { best = v; bi = y * n + x } }
        if (best < 6) return null
        var m = Move(guess.a, guess.b, guess.tx + bi % n - reach + 0.5f, guess.ty + bi / n - reach + 0.5f)
        for (lim in floatArrayOf(3f, 1.8f, 1.2f, 0.9f)) {
            var k = 0; var ax = 0.0; var ay = 0.0; var bx = 0.0; var by = 0.0; val pairs = ArrayList<Pair<Star, Star>>()
            for (s in ref) { val px = m.x(s.x, s.y); val py = m.y(s.x, s.y); val c = cur.minByOrNull { (it.x - px) * (it.x - px) + (it.y - py) * (it.y - py) } ?: continue
                if (abs(c.x - px) < lim && abs(c.y - py) < lim) { pairs.add(s to c); k++; ax += s.x; ay += s.y; bx += c.x; by += c.y } }
            if (k < 6) return null
            ax /= k; ay /= k; bx /= k; by /= k; var d = 0.0; var c1 = 0.0; var c2 = 0.0
            for ((s, c) in pairs) { val x = s.x - ax; val y = s.y - ay; val u = c.x - bx; val v = c.y - by; d += x * x + y * y; c1 += x * u + y * v; c2 += x * v - y * u }
            if (d <= 0) return null
            val a = (c1 / d).toFloat(); val b = (c2 / d).toFloat()
            m = Move(a, b, (bx - a * ax + b * ay).toFloat(), (by - b * ax - a * ay).toFloat())
        }
        return if (abs(m.a - 1f) < 0.05f && abs(m.b) < 0.2f) m else null
    }

    /** Roundest-star limit: seconds before stars turn into lines at this focal length (35 mm equivalent). */
    fun sharpSeconds(eq: Float): Double = if (eq > 0) (300.0 / eq) else 10.0
}

/** Rounded text for the log. */
internal fun Double.r() = roundToInt()
