package com.photocamultra

import android.graphics.Bitmap
import android.media.Image
import kotlin.math.ln
import kotlin.math.pow

/** Turns the small YUV preview stream into zebra / false color / peaking overlays, a histogram and a meter. */
class Analyzer {
    private companion object { const val DX = 13; const val DY = 9 }
    @Volatile var zebra = false
    @Volatile var falseColor = false
    @Volatile var peaking = false
    @Volatile var zebraThreshold = 242
    @Volatile var peakThreshold = 60
    @Volatile var peakColor = 0xFFFF1744.toInt()
    @Volatile var sink: ((Bitmap?, IntArray, Float) -> Unit)? = null
    /** Motion / lightning trigger: (fraction of blocks that changed, relative jump in overall brightness). */
    @Volatile var motionSink: ((Float, Float) -> Unit)? = null
    private val GX = 16; private val GY = 12

    // ---- subject tracking (template match on the preview's luminance) ----
    /** (x, y in 0..1 of the analysis frame, i.e. sensor orientation; ok = still locked on). */
    @Volatile var trackSink: ((Float, Float, Boolean) -> Unit)? = null
    @Volatile private var trackStart: Pair<Float, Float>? = null
    @Volatile private var tracking = false
    private val tracker = Tracker()
    /** AF-T: hold on harder (Settings via the focus menu). */
    var sticky: Boolean get() = tracker.sticky; set(v) { tracker.sticky = v }

    /** Starts following the subject at this place (0..1, sensor direction). */
    fun startTrack(nx: Float, ny: Float) { trackStart = nx to ny }

    /** For tests: run the tracker on a plain luminance frame. */
    internal fun trackFrame(y: ByteArray, w: Int, h: Int) { yBuf = y; track(w, h, w, 1) }
    /** Stops following. */
    fun stopTrack() { tracking = false; trackStart = null; tracker.stop() }

    /** Follows the subject of AF-T in this frame. */
    private fun track(w: Int, h: Int, rs: Int, ps: Int) {
        tracker.load(yBuf, w, h, rs, ps)
        trackStart?.let { (nx, ny) ->
            trackStart = null
            tracker.start(nx, ny); tracking = true
            trackSink?.invoke(nx, ny, true)
            return
        }
        if (!tracking) return
        val (nx, ny, ok) = tracker.step()
        trackSink?.invoke(nx, ny, ok)
    }
    private var prevBlocks: FloatArray? = null
    private var prevMean = -1f

    private var yBuf = ByteArray(0)
    private var pixels = IntArray(0)
    private val bitmaps = arrayOfNulls<Bitmap>(2)
    private var front = 0
    private var phase = 0
    private var lastRun = 0L
    val lock = Any()

    private val linLut = FloatArray(256) { i ->
        val v = i / 255f
        if (v <= 0.04045f) v / 12.92f else ((v + 0.055f) / 1.055f).toDouble().pow(2.4).toFloat()
    }
    private val fcLut = IntArray(256) { y ->
        val p = y / 255f * 100f
        when {
            p < 2f -> 0xFF7B1FA2.toInt()
            p < 10f -> 0xFF1E3CFF.toInt()
            p < 20f -> 0xFF29B6F6.toInt()
            p in 42f..52f -> 0xFF3CB043.toInt()
            p in 58f..68f -> 0xFFFF8FB1.toInt()
            p in 85f..93f -> 0xFFFFF176.toInt()
            p in 93f..97f -> 0xFFFFC107.toInt()
            p in 97f..99f -> 0xFFFF6F00.toInt()
            p >= 99f -> 0xFFE53935.toInt()
            else -> (0xFF shl 24) or (y shl 16) or (y shl 8) or y
        }
    }

    /** Watches the picture around the AF point; asks for a new focus run when it really changed and has come to rest. */
    class SpotWatch {
        /** Place in the sensor's directions, 0..1; null = off. */
        @Volatile var at: FloatArray? = null; set(v) { val o = field; field = v; if (v == null || o == null || Math.hypot((v[0] - o[0]).toDouble(), (v[1] - o[1]).toDouble()) > 0.01) fresh = true }
        @Volatile var onChange: (() -> Unit)? = null
        @Volatile private var fresh = true
        private var ref: FloatArray? = null; private var refSharp = 0f; private var last: FloatArray? = null; private var since = 0L
        /** Focus has just been found: this is how it should look. */
        fun mark() { fresh = true }
        fun step(y: ByteArray, w: Int, h: Int, rs: Int, ps: Int, now: Long) {
            val p = at ?: return; val g = 10; val cell = (minOf(w, h) * 0.018f).toInt().coerceAtLeast(3); val side = g * cell
            val x0 = (p[0] * w - side / 2).toInt().coerceIn(0, w - side - 1); val y0 = (p[1] * h - side / 2).toInt().coerceIn(0, h - side - 1)
            val v = FloatArray(g * g); var sum = 0f; var grad = 0f
            for (j in 0 until side) { var i = (y0 + j) * rs + x0 * ps; for (k in 0 until side) { val a = y[i].toInt() and 255; val b = y[i + ps].toInt() and 255
                v[j / cell * g + k / cell] += a.toFloat(); sum += a; grad += Math.abs(a - b); i += ps } }
            val mean = sum / (g * g) + 1f; for (k in v.indices) v[k] /= mean; val sharp = grad / mean          // brightness changes alone don't count
            val r = ref; val l = last; last = v
            if (fresh || r == null) { fresh = false; ref = v; refSharp = sharp; since = 0; return }
            fun dist(a: FloatArray, b: FloatArray): Float { var s = 0f; for (k in a.indices) s += Math.abs(a[k] - b[k]); return s / a.size }
            if (dist(v, r) > 0.075f || sharp < refSharp * 0.7f) { if (since == 0L) since = now
                val calm = l != null && dist(v, l) < 0.035f
                if (calm && now - since > 120 || now - since > 700) { since = 0; ref = v; refSharp = sharp; onChange?.invoke() }
            } else since = 0
        }
    }
    val spot = SpotWatch()
    /** Face priority: the app's own search for faces. */
    val faces = FaceFinder()

    /** AF points: places of the frame that are sharp, as x, y pairs in the sensor's directions (0..1). */
    @Volatile var dotSink: ((FloatArray) -> Unit)? = null
    private var lastDots = 0L; private val dotScore = FloatArray(DX * DY); private val dotOn = BooleanArray(DX * DY); private var lastGroup = emptySet<Int>()
    /** 1 in the middle of the grid, less towards the edges. */
    private fun mid(i: Int) = 1.15f - Math.hypot((i % DX - (DX - 1) / 2.0) / DX, (i / DX - (DY - 1) / 2.0) / DY).toFloat()
    /**
     * A 13 × 9 grid like the AF points of a camera. In each place: the steepest edge against the contrast there. A sharp edge
     * climbs within a pixel or two, a blurred one slowly. Places without detail say nothing and stay dark, as in a real camera.
     */
    private fun dots(w: Int, h: Int, rs: Int, ps: Int) {
        val s = (minOf(w, h) / 22).coerceAtLeast(8); val got = FloatArray(DX * DY); val diffs = IntArray(256)
        for (gy in 0 until DY) for (gx in 0 until DX) {
            val x0 = (w * (0.12f + 0.76f * (gx + 0.5f) / DX) - s / 2).toInt(); val y0 = (h * (0.12f + 0.76f * (gy + 0.5f) / DY) - s / 2).toInt()
            java.util.Arrays.fill(diffs, 0); var lo = 255; var hi = 0; var n = 0
            for (j in 0 until s) for (k in 0 until s) { val i = (y0 + j) * rs + (x0 + k) * ps; val a = yBuf[i].toInt() and 255
                if (a < lo) lo = a; if (a > hi) hi = a; diffs[Math.abs(a - (yBuf[i + ps].toInt() and 255))]++; diffs[Math.abs(a - (yBuf[i + rs].toInt() and 255))]++; n += 2 }
            var left = n / 50; var d = 255; while (d > 0 && left > 0) { left -= diffs[d]; d-- }          // the steepest 2 %
            got[gy * DX + gx] = if (hi - lo < 36) 0f else d.toFloat() / (hi - lo)
        }
        for (i in got.indices) dotScore[i] += (got[i] - dotScore[i]) * 0.75f
        val best = dotScore.max(); val need = maxOf(0.26f, best * 0.75f)
        for (i in dotScore.indices) dotOn[i] = dotScore[i] >= need * (if (dotOn[i]) 0.78f else 1f)          // a dot that is on goes off a little later: no flicker
        // Not every sharp edge, that is what peaking is for: one group of neighbouring points, the subject. Many sharp points
        // near the middle win (there the phone focuses first), and the group shown so far gets a bonus.
        val seen = BooleanArray(dotOn.size); var top = 0f; var group = emptyList<Int>()
        for (i0 in dotOn.indices) if (dotOn[i0] && !seen[i0]) {
            val g = ArrayList<Int>(); g.add(i0); seen[i0] = true; var k = 0
            while (k < g.size) { val c = g[k++]; for (dy in -1..1) for (dx in -1..1) { val x = c % DX + dx; val y = c / DX + dy; if (x in 0 until DX && y in 0 until DY) { val n = y * DX + x; if (dotOn[n] && !seen[n]) { seen[n] = true; g.add(n) } } } }
            var v = 0f; for (c in g) v += dotScore[c] * mid(c) * (if (c in lastGroup) 1.7f else 1f)
            if (v > top) { top = v; group = g }
        }
        // A large group is shown by its nine best points around its own middle.
        if (group.size > 9) { var sx = 0f; var sy = 0f; var w0 = 0f; for (c in group) { val v = dotScore[c] * mid(c) * mid(c); sx += v * (c % DX); sy += v * (c / DX); w0 += v }
            val cx = sx / w0; val cy = sy / w0; group = group.sortedBy { Math.hypot((it % DX - cx).toDouble(), (it / DX - cy).toDouble()) - (if (it in lastGroup) 0.7 else 0.0) }.take(9) }
        lastGroup = group.toSet()
        val out = ArrayList<Float>()
        for (i in group) { out.add(0.12f + 0.76f * (i % DX + 0.5f) / DX); out.add(0.12f + 0.76f * (i / DX + 0.5f) / DY) }
        dotSink?.invoke(out.toFloatArray())
    }

    /** The scope to work out, and who gets it; null = off. */
    @Volatile var scope = Scope.HISTOGRAM
    @Volatile var scopeSink: ((ScopePic) -> Unit)? = null
    private var lastScope = 0L

    @Volatile var paused = false
    /** Battery saving: fewer passes (tracking and the motion trigger keep full speed). */
    @Volatile var minGapMs = 60L
    /** Small square colour picture of the middle of the frame (filter strip); (pixels, side), upright. */
    @Volatile var thumbSink: ((IntArray, Int) -> Unit)? = null
    @Volatile var thumbZoom = 1f
    private var lastThumb = 0L

    /** Small colour picture of the whole frame, upright (focus-zoom window); (pixels, width, height). */
    @Volatile var mapSink: ((IntArray, Int, Int) -> Unit)? = null
    private var lastMap = 0L
    /** The screen shows this camera mirrored (front cameras): the mini map of the focus zoom and the filter pictures must match it. Set with every camera change. */
    @Volatile var mirrored = false

    /** [ow]×[oh] upright pixels covering [sw]×[sh] sensor pixels around the middle of the frame. */
    private fun sample(img: Image, rot: Int, ow: Int, oh: Int, sw: Float, sh: Float): IntArray {
        val w = img.width; val h = img.height; val out = IntArray(ow * oh); val mir = mirrored
        val yp = img.planes[0]; val up = img.planes[1]; val vp = img.planes[2]
        val yb = yp.buffer; val ub = up.buffer; val vb = vp.buffer
        val x0 = (w - sw) / 2; val y0 = (h - sh) / 2
        for (oy in 0 until oh) for (ox in 0 until ow) {
            // Upright position (0..1) back to the sensor's own direction.
            val px = (ox + 0.5f) / ow; val nx = if (mir) 1 - px else px; val ny = (oy + 0.5f) / oh
            val sx: Float; val sy: Float
            when (rot) { 90 -> { sx = ny; sy = 1 - nx }; 180 -> { sx = 1 - nx; sy = 1 - ny }; 270 -> { sx = 1 - ny; sy = nx }; else -> { sx = nx; sy = ny } }
            val x = (x0 + sx * sw).toInt().coerceIn(0, w - 1); val y = (y0 + sy * sh).toInt().coerceIn(0, h - 1)
            val l = yb.get(y * yp.rowStride + x * yp.pixelStride).toInt() and 255
            val u = (ub.get((y / 2) * up.rowStride + (x / 2) * up.pixelStride).toInt() and 255) - 128
            val v = (vb.get((y / 2) * vp.rowStride + (x / 2) * vp.pixelStride).toInt() and 255) - 128
            val r = (l + 1.402f * v).toInt().coerceIn(0, 255); val g = (l - 0.344f * u - 0.714f * v).toInt().coerceIn(0, 255); val b = (l + 1.772f * u).toInt().coerceIn(0, 255)
            out[oy * ow + ox] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
        return out
    }
    /** Small square picture for the filter strip. */
    private fun thumb(img: Image, rot: Int) {
        val side = minOf(img.width, img.height) / thumbZoom.coerceIn(1f, 8f)
        thumbSink?.invoke(sample(img, rot, 96, 96, side, side), 96)
    }
    /** Small picture of the whole view for the focus zoom. */
    private fun map(img: Image, rot: Int) {
        val turned = rot % 180 != 0; val w = img.width; val h = img.height
        val ow = 96; val oh = (ow * (if (turned) w.toFloat() / h else h.toFloat() / w)).toInt().coerceIn(24, 256)
        mapSink?.invoke(sample(img, rot, ow, oh, w.toFloat(), h.toFloat()), ow, oh)
    }

    /** Works through one analysis frame. The parts run at their own pace: AF points on every frame, meter and histogram less often. */
    fun process(img: Image, rotation: Int) {
        if (paused) return
        val now = System.currentTimeMillis()
        // Filter squares: about 25 times a second, on their own clock.
        if (thumbSink != null && now - lastThumb > 38) { lastThumb = now; runCatching { thumb(img, ((rotation % 360) + 360) % 360) } }
        // Scopes: about 20 times a second with 256 × 256 samples; while saving battery 4 times with 128 × 128. The picture is turned as the phone is held, so left in the waveform is left in the picture.
        if (scopeSink != null && now - lastScope >= (if (minGapMs > 100) minGapMs else 50L)) { lastScope = now; val fine = minGapMs <= 100; val n = if (fine) 256 else 128
            runCatching { scopeSink?.invoke(Scopes.of(scope, sample(img, ((faces.turn % 360) + 360) % 360, n, n, img.width.toFloat(), img.height.toFloat()), n, n, fine)) } }
        // AF points: with every camera frame (about 30 a second), or they would trail behind the lens.
        if (dotSink != null && now - lastDots >= 28) { lastDots = now; runCatching { val q = img.planes[0]; val n = q.buffer.remaining(); if (yBuf.size < n) yBuf = ByteArray(n); q.buffer.duplicate().get(yBuf, 0, n); dots(img.width, img.height, q.rowStride, q.pixelStride) } }
        if (now - lastRun < (if (tracking || trackStart != null || motionSink != null) 60L else if (faces.sink != null) 45L else minGapMs)) return
        if (mapSink != null && now - lastMap > 140) { lastMap = now; runCatching { map(img, ((rotation % 360) + 360) % 360) } }
        lastRun = now
        val w = img.width; val h = img.height
        val plane = img.planes[0]
        val rs = plane.rowStride; val ps = plane.pixelStride
        val buf = plane.buffer
        val need = buf.remaining()
        if (yBuf.size < need) yBuf = ByteArray(need)
        buf.get(yBuf, 0, need)
        runCatching { spot.step(yBuf, w, h, rs, ps, now) }
        runCatching { faces.step(yBuf, w, h, rs, ps, now) }

        val step = 2
        val ow = w / step; val oh = h / step
        val rot = ((rotation % 360) + 360) % 360
        val bw = if (rot == 90 || rot == 270) oh else ow
        val bh = if (rot == 90 || rot == 270) ow else oh
        if (pixels.size != bw * bh) pixels = IntArray(bw * bh)
        val hist = IntArray(64)
        val drawAny = zebra || falseColor || peaking
        val zt = zebraThreshold; val pt = peakThreshold; val pc = peakColor
        val zb = zebra; val fc = falseColor; val pk = peaking
        var sum = 0.0; var wsum = 0.0
        val cx0 = ow / 4; val cx1 = ow * 3 / 4; val cy0 = oh / 4; val cy1 = oh * 3 / 4
        val ph = phase
        for (y in 0 until oh) {
            val sy = y * step
            val row = sy * rs
            for (x in 0 until ow) {
                val sx = x * step
                val yv = yBuf[row + sx * ps].toInt() and 0xFF
                hist[yv shr 2]++
                val wgt = if (x in cx0..cx1 && y in cy0..cy1) 3.0 else 1.0
                sum += linLut[yv] * wgt; wsum += wgt
                if (!drawAny) continue
                var c = 0
                if (fc) c = fcLut[yv]
                else {
                    if (zb && yv >= zt && ((x + y + ph) and 7) < 3) c = 0xD0000000.toInt()
                    if (pk && c == 0 && sx >= 2 && sy >= 2 && sx < w - 2 && sy < h - 2) {
                        val gx = (yBuf[row + (sx + 2) * ps].toInt() and 0xFF) - (yBuf[row + (sx - 2) * ps].toInt() and 0xFF)
                        val gy = (yBuf[row + 2 * rs + sx * ps].toInt() and 0xFF) - (yBuf[row - 2 * rs + sx * ps].toInt() and 0xFF)
                        if (kotlin.math.abs(gx) + kotlin.math.abs(gy) > pt) c = pc
                    }
                }
                val ox: Int; val oy: Int
                when (rot) {
                    90 -> { ox = oh - 1 - y; oy = x }
                    180 -> { ox = ow - 1 - x; oy = oh - 1 - y }
                    270 -> { ox = y; oy = ow - 1 - x }
                    else -> { ox = x; oy = y }
                }
                pixels[oy * bw + ox] = c
            }
        }
        phase = (phase + 1) and 7
        val mean = (sum / wsum).toFloat()
        val ev = if (mean > 1e-5f) (ln(mean / 0.18f) / ln(2f)) else -10f

        var out: Bitmap? = null
        if (drawAny) {
            val back = 1 - front
            var bmp = bitmaps[back]
            if (bmp == null || bmp.width != bw || bmp.height != bh) {
                bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888); bitmaps[back] = bmp
            }
            synchronized(lock) { bmp.setPixels(pixels, 0, bw, 0, 0, bw, bh) }
            front = back
            out = bmp
            java.util.Arrays.fill(pixels, 0)
        }
        sink?.invoke(out, hist, ev)
        if (tracking || trackStart != null) runCatching { track(w, h, rs, ps) }
        motionSink?.let { ms ->
            // Block means on a 16×12 grid, compared with the previous frame.
            val blocks = FloatArray(GX * GY); val counts = IntArray(GX * GY)
            var ty = 0
            while (ty < h) { val by = ty * GY / h
                var tx = 0
                while (tx < w) { val bi = by * GX + tx * GX / w
                    blocks[bi] += (yBuf[ty * rs + tx * ps].toInt() and 0xFF).toFloat(); counts[bi]++; tx += 4 }
                ty += 4 }
            var mean = 0f
            for (i in blocks.indices) { blocks[i] /= counts[i].coerceAtLeast(1); mean += blocks[i] }
            mean /= blocks.size
            val pb = prevBlocks
            if (pb != null && prevMean >= 0f) {
                var changed = 0
                for (i in blocks.indices) if (kotlin.math.abs(blocks[i] - pb[i]) > 7f) changed++
                ms(changed.toFloat() / blocks.size, (mean - prevMean) / (prevMean + 4f))
            }
            prevBlocks = blocks; prevMean = mean
        }
    }
}
