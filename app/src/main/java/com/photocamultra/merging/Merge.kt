package com.photocamultra

import java.nio.ByteOrder
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/** What a series of frames becomes. */
enum class MergeMode(val label: String) {
    CLEAN("Low noise"), ND("ND / long exposure"), TRAILS("Light trails"), MULTI("Multiple exposure"),
    LONG("Stacked long exposure"), NIGHT("Night stack"), FOCUS("Focus stack"), HDR("HDR merge"),
    DETAIL("High resolution"),
    /** Lens-covered frames, averaged and kept for the night stack; never saved as a photo. */
    DARK("Dark frames")
}

/** How the frames of a multiple exposure are put together. */
enum class Blend(val label: String) { AVERAGE("Average"), ADD("Add"), LIGHTEN("Lighten"), DARKEN("Darken") }

/**
 * One merge from the first frame to the finished file. Frames are copied into shared memory as they arrive, then lined
 * up and added one after the other by a [Stacker] (Stackers.kt), so memory stays small whatever the frame count.
 * The camera side is CameraController.attach; the exposures are chosen in MainActivity.runMerge and MergePlan.
 */
class MergeSession(
    val mode: MergeMode, total: Int, private val align: Boolean, private val ghost: Int, private val blend: Blend,
    private var baselineEv: Double, private val opts: MergeOpts = MergeOpts()
) {
    /** Bracketing merges: the single frames are saved as well. */
    @Volatile var keepFrames = false
    /** Milliseconds the last frame took to merge. */
    @Volatile var frameMs = 0L; private set
    /** DARK only: called with the average glow above black, instead of onFinished. */
    var onDark: ((ShortArray) -> Unit)? = null

    val backlog = AtomicInteger(0)
    @Volatile var total = total; private set
    @Volatile private var finished = false
    @Volatile var received = 0; private set
    @Volatile var processed = 0; private set
    /** Camera JPEG of the latest frame (used for the multiple-exposure ghost overlay). */
    @Volatile var lastJpeg: ByteArray? = null
    var onProgress: ((Int, Int) -> Unit)? = null
    /** Called once with the merged result: (DNG params with pixels via row reader, first frame JPEG or null). */
    var onFinished: ((DngWriter.Params, (Int, ShortArray) -> Unit, ByteArray?, IntArray?) -> Unit)? = null
    var onError: ((Throwable) -> Unit)? = null

    private val exec = Executors.newSingleThreadExecutor()
    private var w = 0; private var h = 0
    private var params: DngWriter.Params? = null
    private var firstJpeg: ByteArray? = null
    private lateinit var st: Stacker
    private var expSum = 0.0
    private var firstT = 0L; private var lastT = 0L
    /** The camera was moved on purpose (panning, walking): later frames are stacked as they are. */
    val motionMode: Boolean get() = ::st.isInitialized && st.moved

    private val pool = FramePool(4)
    /** Frames allowed to wait for merging (set from free RAM). */
    var maxQueue: Int get() = pool.max; set(v) { pool.max = v }
    /** Whether another frame fits, counting those on their way. */
    fun canAccept(inflight: Int) = (if (mode == MergeMode.DETAIL) pool.used else backlog.get()) + inflight < pool.max

    /** Memory for a frame; waits until the merge gives one back. */
    private fun obtain(need: Int): FramePool.Slot {
        while (true) {
            pool.poll(need)?.let { return it }
            if (finished) throw IllegalStateException("merge finished")
            // Detail keeps all its frames: without memory for more, finish with those there are.
            if (mode == MergeMode.DETAIL || pool.max == 0) { stop(); throw IllegalStateException("not enough memory for more frames") }
            Thread.sleep(4)   // wait for the merge thread to free a buffer (the burst just slows down)
        }
    }
    /** Frees the shared memory. */
    private fun releaseSlots() = pool.close()
    private var work: ShortArray? = null
    private var keep: java.nio.ShortBuffer? = null

    /** Copies the frame into shared memory (fast) and queues it; the caller frees the camera's own buffer right after. */
    fun add(f: RawPx, p: DngWriter.Params, jpeg: ByteArray?, expNs: Long) {
        if (finished) return
        val n = f.w * f.h
        val slot = obtain(n * 2)
        FramePool.copy(f, slot.buf)
        enqueue(f.w, f.h, p, jpeg, expNs) { first ->
            val d = if (first) ShortArray(n) else (work?.takeIf { it.size == n } ?: ShortArray(n).also { work = it })
            val px = slot.buf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
            px.duplicate().get(d)
            // Detail keeps every frame until the end; the others hand the memory to the next frame.
            if (mode == MergeMode.DETAIL) keep = px else pool.give(slot)
            d
        }
    }

    /** A frame that is already an array (tests). */
    fun addFrame(data: ShortArray, iw: Int, ih: Int, p: DngWriter.Params, jpeg: ByteArray?, expNs: Long) =
        enqueue(iw, ih, p, jpeg, expNs) { data }

    /** Puts a frame in line for the merge thread. */
    private fun enqueue(iw: Int, ih: Int, p: DngWriter.Params, jpeg: ByteArray?, expNs: Long, pixels: (Boolean) -> ShortArray) {
        if (finished) return
        val now = System.currentTimeMillis()
        if (received == 0) firstT = now
        lastT = now
        val idx = received++
        backlog.incrementAndGet()
        exec.execute {
            try {
                val t0 = System.nanoTime()
                process(idx, pixels(idx == 0), iw, ih, p, jpeg, expNs)
                frameMs = (System.nanoTime() - t0) / 1_000_000
                processed++
                onProgress?.invoke(processed, total)
                if (processed == total && !finished) finish()
            } catch (t: Throwable) {
                // A frame that can't be used is left out; the rest still becomes a photo.
                onError?.invoke(t); total = max(0, total - 1)
                if (!finished && processed > 0 && processed == total) runCatching { finish() }
            }
            finally { backlog.decrementAndGet() }
        }
    }

    /** Merges one frame: the first decides size and method, dark frames are subtracted. */
    private fun process(idx: Int, d: ShortArray, iw: Int, ih: Int, p: DngWriter.Params, jpeg: ByteArray?, expNs: Long) {
        if (idx == 0) {
            w = iw; h = ih; params = p; firstJpeg = jpeg
            groupOf = if (opts.stars) opts.group.coerceIn(1, max(1, (65535 / p.white).toInt())) else 1
            if (groupOf == 1) st = stacker(p)
        }
        if (iw != w || ih != h) return
        expSum += expNs / 1e9
        opts.dark?.takeIf { it.size == d.size }?.let { k -> Par.rows(h) { a, b -> for (i in a * w until b * w) d[i] = max(0, (d[i].toInt() and 0xFFFF) - k[i]).toShort() } }
        keep?.let { (st as? DetailStacker)?.hold(it) }; keep = null
        if (groupOf > 1) { bundle(d); return }
        if (idx == 0 && mode == MergeMode.CLEAN && align && total >= 4 && w.toLong() * h * 18 < Runtime.getRuntime().maxMemory() * 0.6 && w.toLong() * h * 8 < Runtime.getRuntime().let { it.maxMemory() - (it.totalMemory() - it.freeMemory()) }) toss = 3
        if (idx < toss) { tries.add(Triple(d.copyOf(), p, Sharp.of(d, w, h, p))); if (tries.size == toss) chooseFirst(); return }
        if (toss > 0) steady(d, p) else st.add(idx, d, p)
    }
    /** Low noise: this many frames are looked at before the merge starts. The sharpest becomes the one all others are lined up with; the very first often shakes from the press. */
    private var toss = 0
    /** Those frames, with their sharpness. */
    private val tries = ArrayList<Triple<ShortArray, DngWriter.Params, DoubleArray>>()
    private var bestSharp = DoubleArray(2); private var used = 0
    /** Starts the merge with the sharpest of the first frames. */
    private fun chooseFirst() {
        if (tries.isEmpty()) return
        for (k in 0..1) bestSharp[k] = tries.maxOf { it.third[k] }
        val l = tries.sortedByDescending { Sharp.against(it.third, bestSharp) }; tries.clear(); bestSharp = l[0].third; st.add(0, l[0].first, l[0].second); used = 1
        for (q in l.drop(1)) steady(q.first, q.second, q.third)
    }
    /** Adds a frame that counts the less, the more it is smeared by hand shake against the sharpest one. */
    private fun steady(d: ShortArray, p: DngWriter.Params, s: DoubleArray = Sharp.of(d, w, h, p)) {
        (st as? HdrStacker)?.share = ((Sharp.against(s, bestSharp) - 0.4) / 0.4).coerceIn(0.1, 1.0).toFloat()
        st.add(used++, d, p)
    }
    /** The stacker for this kind of merge, described by its first frame. */
    private fun stacker(p: DngWriter.Params) = Stacker.of(StackInfo(mode, w, h, p.black.copyOf(), p.white.toDouble(), p, align, ghost, blend, opts))

    private var groupOf = 1; private var inGroup = 0; private var groups = 0; private var sum: ShortArray? = null
    /** Night sky with a short longest shutter: a few frames are added up and count as one. The sky hardly moves in that time. */
    private fun bundle(d: ShortArray) {
        val s = sum ?: ShortArray(w * h).also { sum = it }; val first = inGroup == 0
        Par.rows(h) { a, b -> for (k in a * w until b * w) s[k] = if (first) d[k] else ((s[k].toInt() and 0xFFFF) + (d[k].toInt() and 0xFFFF)).toShort() }
        if (++inGroup == groupOf) endBundle()
    }
    /** Hands the bundle to the stacker. One that was cut short by stopping is scaled up, or left out when it is less than half. */
    private fun endBundle() {
        val s = sum ?: return; val n = inGroup; inGroup = 0; if (n == 0 || n * 2 < groupOf && groups > 0) return
        if (n < groupOf) { val k = groupOf.toFloat() / n; Par.rows(h) { a, b -> for (i in a * w until b * w) s[i] = min(65535, ((s[i].toInt() and 0xFFFF) * k).roundToInt()).toShort() } }
        val p = params!!; val g = groupOf
        val q = p.copy(black = DoubleArray(4) { p.black[it] * g }, white = p.white * g, noiseProfile = StackInfo.noiseOf(p).let { v -> doubleArrayOf(v[0] / g, v[1] / g) })
        if (groups == 0) st = stacker(q)
        st.add(groups++, s, q)
    }

    /** Fewer frames than planned (not enough memory). Call before the first frame. */
    fun limit(n: Int) { total = n }

    /** Stopped early: merge whatever has been captured so far. */
    fun stop() {
        if (finished) return
        try {
            exec.execute { if (!finished) { total = processed; if (processed > 0) finish() else { finished = true; releaseSlots(); exec.shutdown() } } }
        } catch (_: Exception) {}
    }

    // ---------------- output ----------------

    /** Turns the stack into a DNG description and a row reader, and works out exposure, ISO and noise for its metadata. */
    private fun finish() {
        finished = true
        val p = params ?: return
        val n = processed.coerceAtLeast(1)
        try {
            if (groupOf > 1) endBundle()
            chooseFirst()                                // stopped before the choice was made
            st.finish()
            onDark?.let { f ->
                val k = ShortArray(w * h)
                Par.rows(h) { a, b -> val r = FloatArray(w); for (y in a until b) { st.row(y, r); for (x in 0 until w) k[y * w + x] = (r[x] * (p.white - p.black[(y and 1) * 2 + (x and 1)])).roundToInt().coerceIn(0, 60000).toShort() } }
                f(k); return
            }
            baselineEv += st.lift                        // opens at the metered brightness
            if (mode == MergeMode.HDR) when (opts.open) { 1 -> baselineEv -= 1; 2 -> baselineEv = baselineEv.coerceAtMost(0.0) }
            val white = (1 shl opts.bits) - 1
            // Black sits a little above 0, so the noise of dark areas can go both ways and shadows keep their colour.
            // A night photo that is made much brighter needs more of that room: three times its remaining noise.
            val rest = if (opts.gain > 1) 3 * opts.gain * Math.sqrt(StackInfo.noiseOf(p)[1] / n) else 0.0
            val ped = max(1 shl (opts.bits - 7), (rest.coerceAtMost(0.12) * (1 shl opts.bits)).toInt()); val span = (white - ped).toFloat(); val ow = w * st.scale
            val lit = opts.gain.toFloat()
            fun put(src: FloatArray, row: ShortArray, len: Int) { for (x in 0 until len) row[x] = (ped + src[x] * span * lit).roundToInt().coerceIn(0, white).toShort() }
            val reader: (Int, ShortArray) -> Unit = { y, row -> val f = FloatArray(ow); st.row(y, f); put(f, row, ow) }
            val quick: (Int, ShortArray) -> Unit = { y, row -> val f = FloatArray(ow); st.previewRow(y, f); put(f, row, w) }
            val iso = p.iso ?: 100; val lv = DoubleArray(4) { ped.toDouble() }
            val averaged = mode == MergeMode.ND || mode == MergeMode.NIGHT || mode == MergeMode.CLEAN || (mode == MergeMode.MULTI && blend == Blend.AVERAGE)
            val np = if (averaged) p.noiseProfile?.let { q -> DoubleArray(q.size) { i -> q[i] / n * (if (i % 2 == 0) opts.gain else opts.gain * opts.gain) } } else p.noiseProfile     // N frames averaged: 1/N of the noise
            // ND: describe the result like one exposure through an ND filter spanning the whole capture.
            val perFrame = expSum / n
            val time = maxOf(expSum, (lastT - firstT) / 1000.0 + perFrame)
            val out = p.copy(w = ow, h = h * st.scale, black = lv, white = white.toLong(), baselineExposure = baselineEv, noiseProfile = np,
                gainMap = p.gainMap?.let { if (st.scale > 1) DngWriter.resizeGainMap(it, ow, h * st.scale) else it },
                expS = when (mode) { MergeMode.ND -> time; MergeMode.CLEAN, MergeMode.MULTI, MergeMode.FOCUS, MergeMode.HDR, MergeMode.DETAIL -> p.expS; else -> expSum },
                iso = when (mode) { MergeMode.ND -> max(1, (iso * perFrame / time).roundToInt()); MergeMode.CLEAN -> max(1, (iso / n.toDouble()).roundToInt()); MergeMode.NIGHT -> max(1, (iso / n.toDouble() * opts.gain * 2.0.pow(baselineEv)).roundToInt()); else -> iso })
            onFinished?.invoke(out, reader, firstJpeg, renderPreview(quick, out))
        } finally { releaseSlots(); exec.shutdown() }
    }

    /** JPEG-like picture of the result for galleries. */
    private fun renderPreview(reader: (Int, ShortArray) -> Unit, p: DngWriter.Params) =
        RawLook.render(reader, w, h, p, baselineEv, mode == MergeMode.HDR || mode == MergeMode.TRAILS)
}

/**
 * Quick picture of RAW data for the gallery and the DNG's embedded preview: quads → white balance → the camera's colour
 * matrix → sRGB with a contrast curve, much like a RAW editor opens the file.
 * With [shoulder], tones brighter than white are rolled off instead of cut, so merged highlights show too.
 * Returns [w, h, argb...] in raw (unrotated) orientation.
 */
object RawLook {
    private const val PUNCH = 0.30          // contrast: share of the S curve
    private const val RICH = 1.06           // richness on top of the matrix

    /** RAW to screen colours: white balance, camera matrix, contrast curve. */
    fun render(reader: (Int, ShortArray) -> Unit, w: Int, h: Int, p: DngWriter.Params, ev0: Double, shoulder: Boolean): IntArray {
        val step = max(1, (w / 2) / 1200)
        val pw = (w / 2) / step; val ph = (h / 2) / step
        val outA = IntArray(2 + pw * ph); outA[0] = pw; outA[1] = ph
        val gain = doubleArrayOf(1 / p.neutral[0], 1 / p.neutral[1], 1 / p.neutral[2]); val gm = gain.min()
        val ev = 2.0.pow(ev0); val cfa = p.cfa; val b = p.black[0]; val r = p.white - b
        val m = matrix(p)
        val lut = curve(shoulder)
        fun tone(c: Double): Int = lut[(Math.sqrt((c / 16).coerceIn(0.0, 1.0)) * 4095).toInt()]
        Par.rows(ph) { y0, y1 -> val r0 = ShortArray(w); val r1 = ShortArray(w)
            for (py in y0 until y1) { val y = py * step * 2
                reader(y, r0); reader(y + 1, r1)
                for (px in 0 until pw) { val x = px * step * 2; var rr = 0.0; var gg = 0.0; var bb = 0.0
                    for (k in 0..3) { val v = max(0.0, ((if (k < 2) r0[x + k] else r1[x + k - 2]).toInt() and 0xFFFF) - b) / r * ev
                        when (cfa[k]) { 0 -> rr = v; 2 -> bb = v; else -> gg += v / 2 } }
                    // Cut where the first colour burns out, or lamps would turn pink.
                    val R = minOf(rr * gain[0] / gm, ev); val G = minOf(gg * gain[1] / gm, ev); val B = minOf(bb * gain[2] / gm, ev)
                    outA[2 + py * pw + px] = (0xFF shl 24) or (tone(m[0] * R + m[1] * G + m[2] * B) shl 16) or (tone(m[3] * R + m[4] * G + m[5] * B) shl 8) or tone(m[6] * R + m[7] * G + m[8] * B) } } }
        return outA
    }

    /** Table from linear light (0..16, square root spacing) to a screen value. [shoulder]: tones above white roll off instead of being cut. */
    internal fun curve(shoulder: Boolean) = IntArray(4096) { k -> var l = k / 4095.0; l = l * l * 16
            if (shoulder && l > 0.6) l = 0.6 + 0.4 * (1 - Math.exp(-(l - 0.6) / 0.9)) / (1 - Math.exp(-(16 - 0.6) / 0.9))
            l = l.coerceIn(0.0, 1.0); val v = if (l <= 0.0031308) 12.92 * l else 1.055 * l.pow(1 / 2.4) - 0.055
            ((v * (1 - PUNCH) + v * v * (3 - 2 * v) * PUNCH) * 255).roundToInt() }

    /** White-balanced camera colours → linear sRGB. Grey stays grey whatever the numbers in the camera's matrices. */
    internal fun matrix(p: DngWriter.Params): DoubleArray {
        val id = doubleArrayOf(1.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 1.0)
        val m = runCatching {
            val t = warmth(p)
            val fm = mix(p.fm1, p.fm2, t); val cm = mix(p.cm1, p.cm2, t)
            if (fm != null && (0..2).all { r -> fm[r * 3] + fm[r * 3 + 1] + fm[r * 3 + 2] > 0.3 }) mul(XYZ50_RGB, fm)
            else if (cm != null) inv(norm(mul(cm, RGB_XYZ65))) else id
        }.getOrDefault(id)
        val n = if (m.all { it.isFinite() && kotlin.math.abs(it) < 8 }) norm(m) else id
        // A little richer, around the brightness.
        val y = doubleArrayOf(0.2126, 0.7152, 0.0722)
        val rich = DoubleArray(9) { (if (it / 3 == it % 3) RICH else 0.0) + (1 - RICH) * y[it % 3] }
        return mul(rich, n)
    }
    /** Share of the second set of matrices, from the colour of the light (the DNG way: guess, look up, repeat). */
    private fun warmth(p: DngWriter.Params): Double {
        val c1 = p.cm1 ?: return 0.0; val c2 = p.cm2 ?: return 0.0
        fun kelvin(i: Int) = when (i) { 17, 3 -> 2856.0; 24 -> 3200.0; 2, 14 -> 4200.0; 23 -> 5003.0; 20, 1, 4, 9 -> 5503.0; 22, 11 -> 7504.0; else -> 6504.0 }
        val a = 1 / kelvin(p.ill1); val b = 1 / kelvin(p.ill2 ?: return 0.0); if (a == b) return 0.0
        var t = 0.5
        repeat(5) { val v = inv(mix(c1, c2, t)!!); val q = DoubleArray(3) { r -> (0..2).sumOf { v[r * 3 + it] * p.neutral[it] } }; val s = q.sum()
            val n = (q[0] / s - 0.3320) / (0.1858 - q[1] / s); val k = (449 * n * n * n + 3525 * n * n + 6823.3 * n + 5520.33).coerceIn(2000.0, 12000.0)
            t = ((1 / k - a) / (b - a)).coerceIn(0.0, 1.0) }
        return t
    }
    /** Matrix between two calibration lights. */
    private fun mix(a: DoubleArray?, b: DoubleArray?, t: Double) = if (a == null) b else if (b == null) a else DoubleArray(9) { a[it] * (1 - t) + b[it] * t }
    /** 3×3 matrix product. */
    private fun mul(a: DoubleArray, b: DoubleArray) = DoubleArray(9) { k -> (0..2).sumOf { a[k / 3 * 3 + it] * b[it * 3 + k % 3] } }
    /** Rows scaled so that grey stays grey. */
    private fun norm(m: DoubleArray) = DoubleArray(9) { val r = it / 3 * 3; m[it] / (m[r] + m[r + 1] + m[r + 2]) }
    /** Inverse of a 3×3 matrix. */
    private fun inv(m: DoubleArray): DoubleArray { val c = { a: Int, b: Int, d: Int, e: Int -> m[a] * m[e] - m[b] * m[d] }
        val x = c(4, 5, 7, 8); val y = c(5, 3, 8, 6); val z = c(3, 4, 6, 7); val d = m[0] * x + m[1] * y + m[2] * z
        return doubleArrayOf(x, c(2, 1, 8, 7), c(1, 2, 4, 5), y, c(0, 2, 6, 8), c(2, 0, 5, 3), z, c(1, 0, 7, 6), c(0, 1, 3, 4)).map { it / d }.toDoubleArray() }
    private val XYZ50_RGB = doubleArrayOf(3.1338561, -1.6168667, -0.4906146, -0.9787684, 1.9161415, 0.0334540, 0.0719453, -0.2289914, 1.4052427)
    private val RGB_XYZ65 = doubleArrayOf(0.4124564, 0.3575761, 0.1804375, 0.2126729, 0.7151522, 0.0721750, 0.0193339, 0.1191920, 0.9503041)
}
