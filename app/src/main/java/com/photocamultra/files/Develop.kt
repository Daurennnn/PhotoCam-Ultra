package com.photocamultra

import android.content.Context
import android.graphics.Bitmap
import android.media.ExifInterface
import android.net.Uri
import android.os.Handler
import android.os.Looper
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/** The pixels of one of the app's own DNGs, with everything needed to turn them into a picture. */
class RawFile(val p: DngWriter.Params, val px: ShortArray, val shading: Array<Shading?>) {
    /** Lens shading of one Bayer position: how much brighter each part of the frame has to become. */
    class Shading(val rows: Int, val cols: Int, val v: FloatArray) {
        /** Between the four nearest table entries; [u], [t] = place in the frame, 0..1. */
        fun at(u: Float, t: Float): Float { val x = u * (cols - 1); val y = t * (rows - 1); val i = min(x.toInt(), cols - 2); val j = min(y.toInt(), rows - 2); val a = x - i; val b = y - j; val o = j * cols + i
            return (v[o] * (1 - a) + v[o + 1] * a) * (1 - b) + (v[o + cols] * (1 - a) + v[o + cols + 1] * a) * b }
    }

    companion object {
        /** Lens shading tables from a DNG's gain maps (OpcodeList2). */
        fun shadingOf(maps: ByteBuffer): Array<Shading?> { val sh = arrayOfNulls<Shading>(4); val g = maps.duplicate().order(ByteOrder.BIG_ENDIAN); var o = 4
            repeat(g.getInt(0)) { val n = g.getInt(o + 12); val q = o + 16; val pos = g.getInt(q) * 2 + g.getInt(q + 4); val rows = g.getInt(q + 32); val cols = g.getInt(q + 36)
                if (pos in 0..3 && rows > 1 && cols > 1) sh[pos] = Shading(rows, cols, FloatArray(rows * cols) { g.getFloat(q + 76 + 4 * it) }); o = q + n }
            return sh }

        /** A picture that is still in memory: the result of a merge, read row by row. [lift] = stops brighter than the RAW opens. */
        fun of(p: DngWriter.Params, reader: (Int, ShortArray) -> Unit, lift: Double): RawFile { val px = ShortArray(p.w * p.h)
            Par.rows(p.h) { a, b -> val row = ShortArray(p.w); for (y in a until b) { reader(y, row); System.arraycopy(row, 0, px, y * p.w, p.w) } }
            return RawFile(p.copy(baselineExposure = p.baselineExposure + lift), px, p.gainMap?.let { shadingOf(ByteBuffer.wrap(it)) } ?: arrayOfNulls(4)) }

        /** Reads plain and packed files written by DngWriter. Other DNGs are refused. */
        fun read(ch: FileChannel): RawFile {
            fun bytes(off: Long, n: Int): ByteBuffer { val b = ByteBuffer.allocate(n); while (b.hasRemaining()) if (ch.read(b, off + b.position()) < 0) break; b.flip(); return b.order(ByteOrder.LITTLE_ENDIAN) }
            val h = bytes(0, 8); require(h.getShort(0).toInt() == 0x4949 && h.getShort(2).toInt() == 42) { "Not a RAW file of this app" }
            class Tag(val type: Int, val n: Int, val at: ByteBuffer) {
                private val size = when (type) { 1, 2, 7 -> 1; 3 -> 2; 5, 10, 12 -> 8; else -> 4 }
                val data: ByteBuffer by lazy { if (size * n <= 4) at else bytes(at.getInt(0).toLong() and 0xFFFFFFFFL, size * n) }
                fun num(i: Int = 0): Double = when (type) { 1, 7 -> (data.get(i).toInt() and 255).toDouble(); 3 -> (data.getShort(2 * i).toInt() and 0xFFFF).toDouble(); 4 -> (data.getInt(4 * i).toLong() and 0xFFFFFFFFL).toDouble()
                    5, 10 -> data.getInt(8 * i).toDouble() / data.getInt(8 * i + 4); 12 -> data.getDouble(8 * i); else -> data.getInt(4 * i).toDouble() }
                fun all() = DoubleArray(n) { num(it) }
            }
            fun ifd(off: Int): Map<Int, Tag> { val n = bytes(off.toLong(), 2).getShort(0).toInt(); val b = bytes(off + 2L, 12 * n)
                return (0 until n).associate { i -> val o = 12 * i; val v = ByteBuffer.wrap(ByteArray(4) { b.get(o + 8 + it) }).order(ByteOrder.LITTLE_ENDIAN); (b.getShort(o).toInt() and 0xFFFF) to Tag(b.getShort(o + 2).toInt(), b.getInt(o + 4), v) } }
            val a = ifd(h.getInt(4)); val r = ifd(a[330]!!.num().toInt()); val x = a[34665]?.let { ifd(it.num().toInt()) } ?: emptyMap()
            val w = r[256]!!.num().toInt(); val hh = r[257]!!.num().toInt(); val px = ShortArray(w * hh)
            if (r[259]!!.num().toInt() == 7) {
                val ts = r[322]!!.num().toInt(); val tx = (w + ts - 1) / ts; val off = r[324]!!.all(); val len = r[325]!!.all()
                Par.rows(off.size, 1) { i0, i1 -> val t = ShortArray(ts * ts); for (i in i0 until i1) {
                    LJpeg.decode(bytes(off[i].toLong(), len[i].toInt()).array(), t, ts, ts)
                    val x0 = i % tx * ts; val y0 = i / tx * ts; for (y in 0 until min(ts, hh - y0)) System.arraycopy(t, y * ts, px, (y0 + y) * w + x0, min(ts, w - x0)) } }
            } else { val off = r[273]!!.num().toLong(); Par.rows(hh, 64) { y0, y1 -> bytes(off + 2L * w * y0, 2 * w * (y1 - y0)).asShortBuffer().get(px, y0 * w, w * (y1 - y0)) } }
            val cfa = r[33422]!!.all().map { it.toInt() }.toIntArray()
            val sh = r[51009]?.let { shadingOf(it.data) } ?: arrayOfNulls(4)
            val m = { t: Int -> a[t]?.all() }
            val prm = DngWriter.Params(w, hh, r[50714]!!.all(), r[50717]!!.num().toLong(), cfa, m(50721), m(50722), m(50964), m(50965), null, null, a[50778]?.num()?.toInt() ?: 21, a[50779]?.num()?.toInt(),
                m(50728)!!.toList(), a[274]?.num()?.toInt() ?: 1, null, 1f, 0f, "", "", x[33434]?.num(), x[33437]?.num(), x[34855]?.num()?.toInt(), x[37386]?.num(), null,
                baselineExposure = a[50730]?.num() ?: 0.0, noiseProfile = r[51041]?.all())
            return RawFile(prm, px, sh)
        }
    }
}

/**
 * Makes a full-size JPG from one of the app's RAW files: for bursts taken as RAW only and for merged photos, where the camera gave no JPG.
 *
 * Steps for every pixel: black level, lens shading, white balance → the two missing colours (Malvar, He and Cutler's 5 × 5 filters) →
 * noise reduction, strong for colour specks and gentle for brightness, both measured against the noise the sensor should have →
 * a little sharpening above the noise → camera colours to sRGB → contrast curve (RawLook).
 */
object Develop {
    /** Above this size four pixels become one, so memory suffices. */
    private const val MAX_PIXELS = 26_000_000

    /** The developed picture, still lying the way the sensor sees it. */
    fun render(f: RawFile): Bitmap {
        val p = f.p; val half = p.w.toLong() * p.h > MAX_PIXELS; val s = if (half) 2 else 1; val w = p.w / s; val h = p.h / s
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        pixels(f, half) { y, n, argb -> synchronized(bmp) { bmp.setPixels(argb, 0, w, 0, y, w, n) } }
        return bmp
    }

    /** Works through the picture in bands on all cores; [put] gets the first row, the number of rows and their colours. */
    fun pixels(f: RawFile, half: Boolean, put: (Int, Int, IntArray) -> Unit) {
        val p = f.p; val cfa = p.cfa; val s = if (half) 2 else 1; val w = p.w / s; val h = p.h / s; val W = p.w; val H = p.h
        val gm = p.neutral.maxOf { it }; val wb = FloatArray(3) { (gm / p.neutral[it]).toFloat() }         // smallest gain = 1
        val ev = (2.0.pow(if (p.baselineExposure != 0.0) p.baselineExposure else 0.8)).toFloat()
        val mt = RawLook.matrix(p).map { it.toFloat() }.toFloatArray(); val curve = RawLook.curve(true)
        // Expected noise of a value v (0..1): sqrt(ns · v + no); four averaged pixels have half of it.
        val np = p.noiseProfile; val iso = p.iso ?: 100; val k = if (half) .25f else 1f
        val ns = k * (np?.getOrNull(0)?.toFloat() ?: (2.5e-6f * iso)); val no = k * (np?.getOrNull(1)?.toFloat() ?: (1.5e-6f + 3e-10f * iso * iso))
        val M = 16                                                                // rows needed above and below a band
        Par.rows(h, 48) { y0, y1 ->
            val a0 = y0 - M; val n = y1 - y0 + 2 * M; val R = FloatArray(w * n); val G = FloatArray(w * n); val B = FloatArray(w * n)
            fun mir(v: Int, m: Int) = if (v < 0) -v else if (v >= m) 2 * m - 2 - v else v          // keeps the Bayer pattern at the edges
            /** One row of sensor values, ready for colour. */
            fun row(y: Int, o: FloatArray) { val yy = mir(y, H); val r = yy * W; val q = (yy and 1) * 2; val t = yy / (H - 1f)
                for (x in 0 until W) { val c = q + (x and 1); var v = ((f.px[r + x].toInt() and 0xFFFF) - p.black[c].toFloat()) / (p.white - p.black[c].toFloat()) * wb[cfa[c]]          // may be below 0: cutting noise here would tint shadows
                    f.shading[c]?.let { v *= it.at(x / (W - 1f), t) }; o[x] = min(v, 1f) } }
            if (half) { val u = FloatArray(W); val d = FloatArray(W)
                for (j in 0 until n) { val y = mir(a0 + j, h) * 2; row(y, u); row(y + 1, d)
                    for (x in 0 until w) { var g = 0f; val o = j * w + x; for (c in 0..3) { val v = if (c < 2) u[2 * x + c] else d[2 * x + c - 2]; when (cfa[c]) { 0 -> R[o] = v; 2 -> B[o] = v; else -> g += v / 2 } }; G[o] = g } }
            } else { val l = Array(5) { FloatArray(W) }; for (i in 0..4) row(a0 + i - 2, l[i])
                for (j in 0 until n) { if (j > 0) { val t = l[0]; for (i in 0..3) l[i] = l[i + 1]; l[4] = t; row(a0 + j + 2, t) }
                    val yy = mir(a0 + j, H) and 1; val c = l[2]; val u = l[1]; val d = l[3]; val uu = l[0]; val dd = l[4]
                    for (x in 0 until W) { val x1 = mir(x - 1, W); val x2 = mir(x + 1, W); val x3 = mir(x - 2, W); val x4 = mir(x + 2, W); val o = j * w + x; val col = cfa[yy * 2 + (x and 1)]; val v = c[x]
                        if (col == 1) { val hor = (5 * v + 4 * (c[x1] + c[x2]) - c[x3] - c[x4] - u[x1] - u[x2] - d[x1] - d[x2] + .5f * (uu[x] + dd[x])) / 8
                            val ver = (5 * v + 4 * (u[x] + d[x]) - uu[x] - dd[x] - u[x1] - u[x2] - d[x1] - d[x2] + .5f * (c[x3] + c[x4])) / 8
                            G[o] = v; if (cfa[yy * 2 + 1 - (x and 1)] == 0) { R[o] = hor; B[o] = ver } else { B[o] = hor; R[o] = ver }
                        } else { G[o] = ((4 * v + 2 * (c[x1] + c[x2] + u[x] + d[x]) - c[x3] - c[x4] - uu[x] - dd[x]) / 8)
                            val e = ((6 * v + 2 * (u[x1] + u[x2] + d[x1] + d[x2]) - 1.5f * (c[x3] + c[x4] + uu[x] + dd[x])) / 8); if (col == 0) { R[o] = v; B[o] = e } else { B[o] = v; R[o] = e } } } } }
            val Y = FloatArray(w * n) { (R[it] + 2 * G[it] + B[it]) / 4 }
            // Colour specks are bigger than pixels: averages of 4 × 4 blocks, smoothed again with blocks of similar brightness.
            val gw = (w + 3) / 4; val g0 = Math.floorDiv(a0 + 3, 4); val gh = Math.floorDiv(a0 + n, 4) - g0; val gy = FloatArray(gw * gh); val gr = FloatArray(gw * gh); val gb = FloatArray(gw * gh); val fr = FloatArray(gw * gh); val fb = FloatArray(gw * gh)
            for (j in 0 until gh) for (i in 0 until gw) { var a = 0f; var b = 0f; var c = 0f; var m = 0; for (y in 0..3) for (x in 4 * i until min(w, 4 * i + 4)) { val o = ((g0 + j) * 4 - a0 + y) * w + x; a += Y[o]; b += R[o] - Y[o]; c += B[o] - Y[o]; m++ }; val o = j * gw + i; gy[o] = a / m; gr[o] = b / m; gb[o] = c / m }
            for (j in 0 until gh) for (i in 0 until gw) { val o = j * gw + i; val c = gy[o]; val tt = 3 * (ns * max(0f, c) + no) + .01f * c * c; var a = 0f; var b = 0f; var m = 0f
                for (v in max(0, j - 2)..min(gh - 1, j + 2)) for (u in max(0, i - 2)..min(gw - 1, i + 2)) { val q = v * gw + u; val e = (gy[q] - c) * (gy[q] - c); if (e < tt) { val g = 1 - e / tt; a += g * gr[q]; b += g * gb[q]; m += g } }; fr[o] = a / m; fb[o] = b / m }
            val out = IntArray(w * (y1 - y0)); val rad = 2; val lim = curve.size - 1
            fun tone(v: Float): Int = curve[(sqrt((v / 16).coerceIn(0f, 1f)) * lim).toInt()]
            for (y in M until n - M) for (x in 0 until w) { val o = y * w + x; val yc = Y[o]; val vr = 1.3f * (ns * max(0f, yc) + no); val rough = ((sqrt(vr) / (max(0f, yc) + .01f) - .02f) / .08f).coerceIn(0f, 1f)      // 0 clean … 1 very noisy
                // Single specks must not decide which neighbours count: in noisy places the middle of 3 × 3 pixels is compared instead.
                var bl = 0f; for (j in -1..1) for (i in -1..1) bl += Y[o + j * w + (if (x + i in 0 until w) i else 0)]; val yr = yc + .8f * rough * (bl / 9 - yc)
                // Neighbours of similar brightness: wide for colour (every second pixel), narrow for brightness.
                var cr = 0f; var cb = 0f; var cw = 0f; var ly = 0f; var lw = 0f; val tc = 40 * vr + .004f * yc * yc; val tl = (7 + 6 * rough) * vr
                for (j in -rad..rad) for (i in -rad..rad) { val q = o + 2 * j * w + (if (x + 2 * i in 0 until w) 2 * i else 0); val z = Y[q]; val e = (z - yr) * (z - yr)
                    if (e < tc) { val g = 1 - e / tc; cr += g * (R[q] - z); cb += g * (B[q] - z); cw += g } }
                for (j in -2..2) for (i in -2..2) { val q = o + j * w + (if (x + i in 0 until w) i else 0); val z = Y[q]; val e = (z - yr) * (z - yr); if (e < tl) { val g = 1 - e / tl; ly += g * z; lw += g } }
                var crm = if (cw > 0f) cr / cw else R[o] - yc; var cbm = if (cw > 0f) cb / cw else B[o] - yc
                if (rough > 0f) { val u = ((x + .5f) / 4 - .5f).coerceIn(0f, gw - 1.001f); val v = ((a0 + y + .5f) / 4 - .5f - g0).coerceIn(0f, gh - 1.001f); val i = u.toInt(); val j = v.toInt(); val a = u - i; val b = v - j; val q = j * gw + i; val i1 = if (i + 1 < gw) 1 else 0
                    fun mix(t: FloatArray) = (t[q] * (1 - a) + t[q + i1] * a) * (1 - b) + (t[q + gw] * (1 - a) + t[q + gw + i1] * a) * b
                    crm += (mix(fr) - crm) * rough; cbm += (mix(fb) - cbm) * rough
                    // Deep in the noise colour can't be trusted: it fades to grey.
                    val m = max(0f, mix(gy)); val keep = (m + 1e-4f) / (m + 1e-4f + .5f * rough * sqrt(vr)); crm *= keep; cbm *= keep }
                var l = yc + (.6f + .3f * rough) * ((if (lw > 0f) ly / lw else yr) - yc); val det = yc - bl / 9; val sg = 1.5f * sqrt(vr); if (abs(det) > sg) l += .8f * (det - (if (det > 0) sg else -sg)); l = max(0f, l)
                val r = (l + crm) * ev; val b = (l + cbm) * ev; val g = 2 * l * ev - (r + b) / 2
                val rr = r.coerceIn(0f, ev); val gg = g.coerceIn(0f, ev); val bb = b.coerceIn(0f, ev)
                out[(y - M) * w + x] = (0xFF shl 24) or (tone(mt[0] * rr + mt[1] * gg + mt[2] * bb) shl 16) or (tone(mt[3] * rr + mt[4] * gg + mt[5] * bb) shl 8) or tone(mt[6] * rr + mt[7] * gg + mt[8] * bb) }
            put(y0, y1 - y0, out) }
    }

    /** A finished JPEG of the whole frame, without look or crop, with the usual EXIF. Slow: off the main thread. */
    fun jpeg(ctx: Context, dng: Uri, quality: Int): ByteArray {
        return jpeg(ctx, ctx.contentResolver.openFileDescriptor(dng, "r")!!.use { d -> FileInputStream(d.fileDescriptor).channel.use { RawFile.read(it) } }, quality)
    }
    /** The same for a picture in memory. */
    fun jpeg(ctx: Context, f: RawFile, quality: Int): ByteArray {
        val b = render(f); val o = ByteArrayOutputStream(6_000_000); b.compress(Bitmap.CompressFormat.JPEG, quality, o); b.recycle()
        val t = File.createTempFile("develop", ".jpg", ctx.cacheDir)
        try { t.writeBytes(o.toByteArray()); val e = ExifInterface(t.path); val p = f.p
            e.setAttribute(ExifInterface.TAG_ORIENTATION, p.orientation.toString()); e.setAttribute(ExifInterface.TAG_MAKE, android.os.Build.MANUFACTURER); e.setAttribute(ExifInterface.TAG_MODEL, android.os.Build.MODEL)
            p.expS?.let { e.setAttribute(ExifInterface.TAG_EXPOSURE_TIME, it.toString()) }; p.iso?.let { e.setAttribute(ExifInterface.TAG_ISO_SPEED_RATINGS, it.toString()) }
            p.fNum?.let { e.setAttribute(ExifInterface.TAG_F_NUMBER, it.toString()) }; p.focal?.let { e.setAttribute(ExifInterface.TAG_FOCAL_LENGTH, "${(it * 1000).toInt()}/1000") }
            e.saveAttributes(); return t.readBytes()
        } finally { t.delete() }
    }

    // ---------------- making JPGs one after the other ----------------

    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "photocam-develop").apply { priority = Thread.MIN_PRIORITY } }
    private val main by lazy { Handler(Looper.getMainLooper()) }
    /** Photos still waiting. */
    @Volatile var waiting = 0; private set

    /** Makes the JPG of a RAW-only photo, with its look and crop, saves it next to the RAW and puts it into the gallery entry. */
    fun queue(ctx: Context, e: GalleryEntry, done: (GalleryEntry?, String?) -> Unit = { _, _ -> }) {
        val c = ctx.applicationContext; synchronized(this) { waiting++ }
        worker.execute {
            var fresh: GalleryEntry? = null; var err: String? = null
            try {
                val prefs = Prefs(c); val whole = jpeg(c, Uri.parse(e.dng ?: throw IllegalStateException("This photo has no RAW file")), prefs.jpegQuality)
                val fin = PhotoEdit(c, e).cook(whole) ?: whole
                val u = Storage(c, prefs).write("${e.name}.jpg", "image/jpeg") { it.write(fin) }
                fresh = GalleryStore.withJpeg(c, e, u.toString())
            } catch (t: Throwable) { Crash.note("develop", t); err = if (t is OutOfMemoryError) "not enough memory" else t.message ?: t.javaClass.simpleName }
            finally { synchronized(this) { waiting-- } }
            main.post { done(fresh, err) }
        }
    }
}
