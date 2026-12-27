package com.photocamultra

import android.graphics.Bitmap
import android.media.FaceDetector
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Finds faces in the live picture by itself (Android's built-in FaceDetector), for phones that don't tell apps where the
 * faces are, or stop doing so while RAW is running. Detection takes some time and needs both eyes, so it runs a few times
 * a second beside the live picture; in between, and when a head turns away, the main face is followed by its look (Tracker).
 * All places are shares of the sensor's frame (0..1), sizes shares of its width.
 */
class FaceFinder {
    /** [half] = half the side of the square around the face, as a share of the frame's width. */
    class Face(val x: Float, val y: Float, val half: Float, val score: Float)

    /** Gets the faces of every analysed frame, the main one first. null = off. */
    @Volatile var sink: ((List<Face>) -> Unit)? = null; set(v) { field = v; if (v == null) { found = null; faces = emptyList(); main = null; tracker.stop() } }
    /** Clockwise turn that makes the sensor's picture upright, with the phone as it is held now: 0, 90, 180, 270. */
    @Volatile var turn = 90

    private val worker = Executors.newSingleThreadExecutor()
    private val busy = AtomicBoolean(false)
    @Volatile private var found: List<Face>? = null
    private var faces = emptyList<Face>()
    private var main: Face? = null; private var seenT = 0L
    private val tracker = Tracker().apply { sticky = true }
    private var fineNext = false

    /** One analysis frame: moves the main face with the tracker and starts a new detection when the last one is done. */
    fun step(y: ByteArray, w: Int, h: Int, rs: Int, ps: Int, now: Long) {
        val out = sink ?: return
        tracker.load(y, w, h, rs, ps)
        var m = main
        if (m != null) { val (tx, ty, ok) = tracker.step(); if (ok && tracker.lostFrames == 0) m = Face(tx, ty, m.half, m.score) }
        found?.let { f -> found = null
            if (f.isNotEmpty()) {
                // Large, sure and near the middle wins; the face followed so far gets a bonus, so it doesn't jump between two people.
                val o = m; val best = f.maxByOrNull { (it.half * (0.5f + it.score) * (1.2f - Math.hypot(it.x - 0.5, it.y - 0.5).toFloat())) * (if (o != null && Math.abs(it.x - o.x) < o.half && Math.abs(it.y - o.y) * h / w < o.half) 1.6f else 1f) }!!
                m = if (o != null && Math.abs(best.half - o.half) < o.half * 0.4f) Face(best.x, best.y, o.half + (best.half - o.half) * 0.4f, best.score) else best
                tracker.start(m!!.x, m!!.y); seenT = now; faces = f.filter { it !== best }
            } else if (now - seenT > 700) faces = emptyList() }
        // Without a new sighting the look alone is trusted for a while, longer when it fits well.
        if (m != null && now - seenT > (if (tracker.lastScore > 0.75f) 4000 else 1200)) { m = null; tracker.stop(); faces = emptyList() }
        main = m
        out(if (m == null) emptyList() else listOf(m!!) + faces)
        if (busy.compareAndSet(false, true)) {
            // Every other time in more detail, for faces further away.
            val fine = fineNext; fineNext = !fineNext; val r = ((turn % 360) + 360) % 360; val side = r % 180 != 0
            val long = if (fine) minOf(720, maxOf(w, h)) else 320; val k = long.toFloat() / maxOf(w, h)
            val bw = ((if (side) h else w) * k).toInt() and 1.inv(); val bh = ((if (side) w else h) * k).toInt()
            val px = IntArray(bw * bh)
            for (oy in 0 until bh) for (ox in 0 until bw) { val nx = (ox + .5f) / bw; val ny = (oy + .5f) / bh
                val sx: Float; val sy: Float; when (r) { 90 -> { sx = ny; sy = 1 - nx }; 180 -> { sx = 1 - nx; sy = 1 - ny }; 270 -> { sx = 1 - ny; sy = nx }; else -> { sx = nx; sy = ny } }
                val v = y[(sy * h).toInt().coerceIn(0, h - 1) * rs + (sx * w).toInt().coerceIn(0, w - 1) * ps].toInt() and 255; px[oy * bw + ox] = (0xFF shl 24) or (v * 0x010101) }
            worker.execute { try { found = detect(px, bw, bh, r, w, h) } catch (t: Throwable) { android.util.Log.w("PhotoCam", "faces", t) } finally { Thread.sleep(if (fine) 90 else 50); busy.set(false) } }
        }
    }

    /** Android's FaceDetector on a small upright picture; its finds in the sensor's directions. */
    private fun detect(px: IntArray, bw: Int, bh: Int, r: Int, w: Int, h: Int): List<Face> {
        val b = Bitmap.createBitmap(px, bw, bh, Bitmap.Config.RGB_565); val got = arrayOfNulls<FaceDetector.Face>(5)
        val n = FaceDetector(bw, bh, got.size).findFaces(b, got); b.recycle(); val p = android.graphics.PointF(); val out = ArrayList<Face>()
        for (i in 0 until n) { val f = got[i] ?: continue; if (f.confidence() < 0.45f) continue
            // Known: the middle between the eyes and their distance. The face reaches further down than up.
            f.getMidPoint(p); val d = f.eyesDistance(); val nx = p.x / bw; val ny = (p.y + 0.45f * d) / bh
            val x: Float; val y: Float; when (r) { 90 -> { x = ny; y = 1 - nx }; 180 -> { x = 1 - nx; y = 1 - ny }; 270 -> { x = 1 - ny; y = nx }; else -> { x = nx; y = ny } }
            out.add(Face(x, y, 1.25f * d / (if (r % 180 != 0) bh else bw), f.confidence().coerceIn(0f, 1f))) }
        return out
    }
}
