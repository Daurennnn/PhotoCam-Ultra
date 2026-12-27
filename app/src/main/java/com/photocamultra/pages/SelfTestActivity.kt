package com.photocamultra

import android.app.Activity
import android.app.ActivityManager
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.SurfaceTexture
import android.graphics.Typeface
import android.hardware.camera2.CameraMetadata
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.Gravity
import android.view.TextureView
import android.view.WindowManager
import android.widget.*
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.max

/**
 * On-device self-test: opens every lens, shoots RAW+JPG, runs merges, measures shutter lag, burst speed,
 * merge time and memory, and checks every file it produces. Files go to memory only, never to the gallery.
 */
class SelfTestActivity : Activity(), CameraController.Listener {
    private lateinit var prefs: Prefs
    private lateinit var cam: CameraController
    private lateinit var texture: TextureView
    private lateinit var logView: TextView
    private lateinit var scroll: ScrollView
    private lateinit var startBtn: TextView
    private val log = StringBuilder()
    private val results = ArrayList<Pair<String, Boolean>>()
    @Volatile private var running = false
    @Volatile private var abort = false

    // events from the camera
    @Volatile private var ready: Lens? = null
    @Volatile private var openError: String? = null
    @Volatile private var meterCount = 0
    @Volatile private var seqDone = false
    @Volatile private var savedCount = 0
    private val starts = CopyOnWriteArrayList<Long>()
    private val files = ConcurrentHashMap<String, ByteArray>()
    private val notes = CopyOnWriteArrayList<String>()
    @Volatile private var peakHeap = 0L

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Theme.load(this)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        prefs = Prefs(this)
        cam = CameraController(this, prefs, this)
        cam.testSink = { name, bytes, len -> files[name] = bytes.copyOf(len) }

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(0xFF0B0B0B.toInt())
            setPadding(0, 0, dp(14f).toInt(), dp(10f).toInt()) }
        root.setPadding(dp(14f).toInt(), 0, dp(14f).toInt(), dp(10f).toInt())
        root.addView(screenHeader("Self-test"), LinearLayout.LayoutParams(-1, -2).apply { leftMargin = -dp(14f).toInt() })
        root.addView(TextView(this).apply {
            text = "Put the phone on a table facing something with detail. Takes about 1–2 minutes. Nothing is saved to your gallery."
            textSize = 12.5f; setTextColor(0xFF9E9E9E.toInt()); setPadding(0, dp(4f).toInt(), 0, dp(10f).toInt()) })
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        texture = TextureView(this)
        top.addView(texture, LinearLayout.LayoutParams(dp(120f).toInt(), dp(160f).toInt()))
        val btns = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14f).toInt(), 0, 0, 0) }
        fun btn(t: String, f: () -> Unit) = TextView(this).apply {
            text = t; textSize = 15f; setTextColor(0xFF111111.toInt()); gravity = Gravity.CENTER; typeface = Typeface.DEFAULT_BOLD
            background = android.graphics.drawable.GradientDrawable().apply { setColor(Theme.accent); cornerRadius = Theme.r(dp(14f)) }
            setPadding(dp(18f).toInt(), dp(12f).toInt(), dp(18f).toInt(), dp(12f).toInt()); setOnClickListener { f() }; squishy()
        }
        startBtn = btn("Run test") { start() }
        btns.addView(startBtn, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10f).toInt() })
        btns.addView(btn("Share report") {
            startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, log.toString()), "Send self-test report"))
        }, LinearLayout.LayoutParams(-1, -2))
        top.addView(btns, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(top)
        logView = TextView(this).apply { textSize = 10.5f; setTextColor(0xFFDDDDDD.toInt()); typeface = Typeface.MONOSPACE; setTextIsSelectable(true)
            setPadding(0, dp(12f).toInt(), 0, 0) }
        scroll = ScrollView(this).apply { addView(logView) }
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
    }

    override fun onPause() { super.onPause(); abort = true; cam.close() }

    /** Adds a line to the report. */
    private fun line(s: String) {
        synchronized(log) { log.append(s).append('\n') }
        runOnUiThread { logView.text = log.toString(); scroll.post { scroll.fullScroll(ScrollView.FOCUS_DOWN) } }
    }

    /** Adds passed or failed to the report. */
    private fun result(name: String, ok: Boolean, detail: String) {
        results.add(name to ok)
        line((if (ok) "  PASS  " else "  FAIL  ") + name + if (detail.isNotEmpty()) " – $detail" else "")
    }

    /** Waits until [cond] is true, at most [ms] milliseconds. */
    private fun waitFor(ms: Long, cond: () -> Boolean): Boolean {
        val end = SystemClock.elapsedRealtime() + ms
        while (!cond()) { if (abort || SystemClock.elapsedRealtime() > end) return false; Thread.sleep(15)
            val rt = Runtime.getRuntime(); peakHeap = max(peakHeap, rt.totalMemory() - rt.freeMemory()) }
        return true
    }

    /** Runs all tests one after the other. */
    private fun start() {
        if (running) return
        if (!texture.isAvailable) { pill("Preview not ready yet, try again"); return }
        running = true; abort = false; startBtn.alpha = 0.4f
        synchronized(log) { log.setLength(0) }; results.clear()
        Thread {
            try { runTests() } catch (t: Throwable) { line("\nTEST CRASHED: " + t.stackTraceToString().take(1500)) }
            cam.close()
            running = false
            runOnUiThread { startBtn.alpha = 1f }
        }.start()
    }

    // ---------------- test plan ----------------

    /** Settings for a test photo. */
    private fun meta(ln: Lens, ms: MergeSession? = null) =
        ShotMeta(ln, Format.RAW_JPG, Ratio.R4_3, false, ln.sensorOrientation, 6, 95, "TEST", 0, 1f, ms)

    /** Goes through all lenses: single photos, long exposure, merges, files, speed and memory. */
    private fun runTests() {
        val v = packageManager.getPackageInfo(packageName, 0).versionName
        val am = getSystemService(ActivityManager::class.java)
        val mi = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        line("PhotoCam Ultra $v self-test · ${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
        line("Build ${Build.DISPLAY}")
        line(String.format(Locale.US, "Memory: heap limit %d MB (large %d MB), RAM free %.1f / %.1f GB",
            Runtime.getRuntime().maxMemory() / 1048576, am.largeMemoryClass, mi.availMem / 1e9, mi.totalMem / 1e9))

        val lenses = Lenses.enumerate(cam.manager).filter { it.facing != CameraMetadata.LENS_FACING_EXTERNAL }
        line("\n== Lenses found: ${lenses.size}")
        lenses.forEach { line("  " + it.describe() + String.format(Locale.US, " · %s–%s · ISO %d–%d · focus %s",
            fmtShutter(it.expMin), fmtShutter(it.expMax), it.isoMin, it.isoMax, if (it.canFocus) "yes" else "fixed")) }
        result("Lens list", lenses.isNotEmpty(), "${lenses.size} lenses")

        for (ln in lenses) {
            if (abort) break
            line("\n== ${ln.label} (id ${ln.openId}${ln.physicalId?.let { " → $it" } ?: ""})")
            if (!openLens(ln)) continue
            singleShot(ln)
        }

        val main = lenses.filter { it.facing == CameraMetadata.LENS_FACING_BACK && it.raw }.minByOrNull { kotlin.math.abs(it.eq - 24f) }
        if (main != null && !abort) {
            line("\n== Merge and speed tests on ${main.label}")
            if (openLens(main, quiet = true)) {
                mergeTest(main, MergeMode.CLEAN, 8)
                mergeTest(main, MergeMode.ND, 16)
                mergeTest(main, MergeMode.TRAILS, 12)
                mergeTest(main, MergeMode.DETAIL, 8)
                longExposure(main)
                stackedLong(main, 2_000_000_000L)
            }
        } else line("\n(no RAW-capable back lens: merge tests skipped)")

        cam.close()
        val failed = results.count { !it.second }
        line("\n== SUMMARY: ${results.size - failed} passed, $failed failed")
        results.filter { !it.second }.forEach { line("  FAILED: ${it.first}") }
        if (notes.isNotEmpty()) { line("\nMessages from the app:"); notes.distinct().take(30).forEach { line("  • $it") } }
        line(String.format(Locale.US, "Peak Java heap during test: %d MB", peakHeap / 1048576))
    }

    /** Opens a lens and waits for its picture. */
    private fun openLens(ln: Lens, quiet: Boolean = false): Boolean {
        ready = null; openError = null; meterCount = 0
        val t0 = SystemClock.elapsedRealtime()
        runOnUiThread { cam.open(ln, texture.surfaceTexture!!, Format.RAW_JPG) }
        val ok = waitFor(8000) { ready != null || openError != null }
        if (!ok || openError != null) { result("Open ${ln.label}", false, openError ?: "timed out after 8 s"); return false }
        val openMs = SystemClock.elapsedRealtime() - t0
        val metered = waitFor(4000) { meterCount >= 6 }
        if (!quiet) result("Open ${ln.label}", metered, "${openMs} ms" + if (!metered) ", but no preview frames" else "")
        if (!quiet) line("        preview: ${cam.previewDiag}")
        return metered
    }

    /** Forgets the last test photo. */
    private fun resetShot() { files.clear(); starts.clear(); seqDone = false; savedCount = 0 }

    /** Takes a photo and checks its RAW, JPG and metadata. */
    private fun singleShot(ln: Lens) {
        resetShot()
        val (exp, iso, _) = cam.planned()
        val t0 = SystemClock.elapsedRealtime()
        cam.capture(listOf(ShotSpec(exp, iso, null, "")), meta(ln))
        val expectFiles = if (ln.raw) 1 else 1   // DNG + (private preview) or JPG
        val done = waitFor(15000) { seqDone && savedCount >= 1 && files.size >= expectFiles }
        val lag = starts.firstOrNull()?.let { it - t0 }
        if (!done) { result("Shot ${ln.label}", false, "no file after 15 s (seqDone=$seqDone, saved=$savedCount)"); return }
        result("Shot ${ln.label}", true, String.format(Locale.US, "%s ISO %d · shutter lag %s", fmtShutter(exp), iso, lag?.let { "$it ms" } ?: "?"))
        files.forEach { (name, bytes) ->
            if (name.endsWith(".dng")) checkDng("DNG ${ln.label}", bytes, expect16 = false)
            if (name.endsWith(".jpg")) {
                val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
                result("JPG ${ln.label}", o.outWidth > 0, "${o.outWidth}×${o.outHeight}, ${bytes.size / 1024} KB")
            }
        }
        if (!ln.raw) line("  note  this lens gives no RAW to apps")
        files.clear()
    }

    /** Merges a few frames and checks the result. */
    private fun mergeTest(ln: Lens, mode: MergeMode, n: Int) {
        resetShot()
        val (exp, iso, _) = cam.planned()
        val ms = MergeSession(mode, n, true, 1, Blend.AVERAGE, 0.0)
        val m = meta(ln, ms)
        cam.attach(ms, m, "TEST") { _, _ -> }
        line("  ${mode.label}: $n frames at ${fmtShutter(exp)} ISO $iso, RAM queue ${ms.maxQueue} frames")
        val t0 = SystemClock.elapsedRealtime()
        cam.capture(List(n) { ShotSpec(exp, iso, null, "") }, m)
        val captured = waitFor(30000) { seqDone }
        val tCap = SystemClock.elapsedRealtime()
        if (!captured) { result("${mode.label} capture", false, "sequence not finished after 30 s (${starts.size}/$n frames started)"); return }
        val span = if (starts.size > 1) (starts.last() - starts.first()) else 0
        val fps = if (span > 0) (starts.size - 1) * 1000.0 / span else 0.0
        result("${mode.label} capture", starts.size == n, String.format(Locale.US, "%d/%d frames in %d ms (%.1f fps), first frame %d ms after press",
            starts.size, n, tCap - t0, fps, (starts.firstOrNull() ?: t0) - t0))
        val merged = waitFor(120000) { files.keys.any { it.endsWith(".dng") } }
        val tMerge = SystemClock.elapsedRealtime()
        if (!merged) { result("${mode.label} merge", false, "no DNG after 120 s (merged ${ms.processed}/$n)"); return }
        result("${mode.label} merge", true, String.format(Locale.US, "finished %.1f s after capture (%.2f s per frame)", (tMerge - tCap) / 1000.0, (tMerge - tCap) / 1000.0 / n))
        files.forEach { (name, bytes) -> if (name.endsWith(".dng")) checkDng("${mode.label} DNG", bytes, expect16 = true) }
        files.clear()
    }

    /** Compares the exposure the phone delivers with the one asked for. */
    private fun longExposure(ln: Lens) {
        resetShot()
        val e = minOf(1_000_000_000L, ln.expMax)
        val iso = ln.isoMin
        line("  Long exposure: ${fmtShutter(e)} at ISO $iso (lens max ${fmtShutter(ln.expMax)})")
        val t0 = SystemClock.elapsedRealtime()
        cam.capture(listOf(ShotSpec(e, iso, null, "")), meta(ln))
        val done = waitFor(e / 1_000_000 + 15000) { seqDone && files.keys.any { it.endsWith(".dng") } }
        val took = SystemClock.elapsedRealtime() - t0
        if (!done) { result("Long exposure", false, "no file (took > ${took} ms)"); return }
        val dng = files.entries.first { it.key.endsWith(".dng") }.value
        val recorded = exifExposure(dng)
        val ok = recorded != null && kotlin.math.abs(recorded - e / 1e9) < 0.25 * e / 1e9 + 0.01
        result("Long exposure", ok, String.format(Locale.US, "asked %s, file says %s, total time %d ms", fmtShutter(e),
            recorded?.let { fmtShutter((it * 1e9).toLong()) } ?: "?", took))
        files.clear()
    }

    /** Exposure longer than the lens allows, built by adding frames. */
    private fun stackedLong(ln: Lens, total: Long) {
        resetShot()
        val n = kotlin.math.ceil(total.toDouble() / ln.expMax).toInt().coerceAtLeast(2)
        val per = total / n
        val ms = MergeSession(MergeMode.LONG, n, false, 0, Blend.ADD, 0.0)
        val m = meta(ln, ms)
        cam.attach(ms, m, "TESTLONG") { _, _ -> }
        line("  Stacked ${fmtShutter(total)}: $n × ${fmtShutter(per)} at ISO ${ln.isoMin}")
        val t0 = SystemClock.elapsedRealtime()
        cam.capture(List(n) { ShotSpec(per, ln.isoMin, null, "") }, m)
        val done = waitFor(total / 1_000_000 + 60000) { files.keys.any { it.endsWith(".dng") } }
        val took = SystemClock.elapsedRealtime() - t0
        if (!done) { result("Stacked long exposure", false, "no file after ${took} ms (${starts.size}/$n frames)"); return }
        val dng = files.entries.first { it.key.endsWith(".dng") }.value
        val rec = exifExposure(dng)
        val ok = rec != null && kotlin.math.abs(rec - total / 1e9) < 0.2 * total / 1e9
        result("Stacked long exposure", ok, String.format(Locale.US, "file says %s, %d frames, %.1f s from press to file",
            rec?.let { fmtShutter((it * 1e9).toLong()) } ?: "?", starts.size, took / 1000.0))
        checkDng("Stacked DNG", dng, expect16 = true)
        files.clear()
    }

    // ---------------- DNG checks ----------------

    /** A small reader for TIFF tags, independent of DngWriter. */
    private class Tiff(val b: ByteArray) {
        val bb: ByteBuffer = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN)
        fun u16(o: Int) = bb.getShort(o).toInt() and 0xFFFF
        fun u32(o: Int) = bb.getInt(o).toLong() and 0xFFFFFFFFL
        /** tag → (type, count, value-or-offset) */
        fun ifd(off: Int): Map<Int, Triple<Int, Long, Long>> {
            val n = u16(off); val m = HashMap<Int, Triple<Int, Long, Long>>()
            for (i in 0 until n) { val e = off + 2 + 12 * i
                val type = u16(e + 2); val count = u32(e + 4)
                val v = if (type == 3 && count == 1L) u16(e + 8).toLong() else u32(e + 8)
                m[u16(e)] = Triple(type, count, v) }
            return m
        }
    }

    /** Shutter time written in a JPEG. */
    private fun exifExposure(b: ByteArray): Double? = try {
        val t = Tiff(b); val i0 = t.ifd(t.u32(4).toInt())
        val ex = t.ifd(i0[34665]!!.third.toInt())
        val o = ex[33434]!!.third.toInt()
        t.u32(o).toDouble() / t.u32(o + 4)
    } catch (e: Exception) { null }

    /** Reads a DNG back and checks its structure and values. */
    private fun checkDng(name: String, b: ByteArray, expect16: Boolean) {
        try {
            if (b[0] != 'I'.code.toByte() || b[1] != 'I'.code.toByte()) { result(name, false, "not a little-endian TIFF"); return }
            val t = Tiff(b)
            val i0 = t.ifd(t.u32(4).toInt())
            val sub = i0[330]?.let { t.ifd(it.third.toInt()) } ?: i0
            val w = sub[256]?.third ?: 0; val h = sub[257]?.third ?: 0
            val off = sub[273]?.third ?: 0; val len = sub[279]?.third ?: 0
            val white = sub[50717]?.third ?: 0
            // Packed files keep the picture in tiles: every tile must lie inside the file.
            val tiles = sub[324]
            val okData = if (tiles == null) off + len <= b.size && len == w * h * 2 else {
                val sizes = sub[325]!!; (0 until tiles.second.toInt()).all { i -> t.u32(tiles.third.toInt() + 4 * i) + t.u32(sizes.third.toInt() + 4 * i) <= b.size } }
            var prevInfo = "no embedded preview"
            var prevOk = false
            if (i0[254]?.third == 1L) {
                val po = i0[273]!!.third.toInt(); val pl = i0[279]!!.third.toInt()
                val bmp = BitmapFactory.decodeByteArray(b, po, pl)
                prevOk = bmp != null; prevInfo = if (bmp != null) "preview ${bmp.width}×${bmp.height}" else "preview unreadable"
            }
            val t0 = SystemClock.elapsedRealtime()
            val platform = try {
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(b))) { d, info, _ ->
                    d.setTargetSampleSize(max(1, info.size.width / 800)); d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE }
                "phone can open it (${SystemClock.elapsedRealtime() - t0} ms)"
            } catch (e: Exception) { "phone decoder can't open it: ${e.javaClass.simpleName}" }
            val ok = okData && prevOk && (!expect16 || white == 65535L)
            result(name, ok, "${w}×${h}, white $white, ${b.size / 1048576} MB, $prevInfo, $platform" +
                (if (!okData) ", RAW DATA SIZE MISMATCH" else "") +
                (if (i0[50721] == null) ", no colour matrix" else ""))
        } catch (e: Exception) { result(name, false, "parse error ${e.message}") }
    }

    // ---------------- camera listener ----------------

    override fun onCameraReady(lens: Lens, analysis: Boolean) { ready = lens; if (!analysis) notes.add("${lens.label}: no analysis stream (histogram/meter off)") }
    override fun onCameraError(msg: String) { openError = msg }
    override fun onPreviewMeter(expNs: Long, iso: Int, focusD: Float, afState: Int) { meterCount++ }
    override fun onExposureStarted(expNs: Long) { starts.add(SystemClock.elapsedRealtime()) }
    override fun onSequenceDone() { seqDone = true }
    override fun onFaces(faces: List<android.graphics.RectF>) {}
    override fun onSaved(entry: GalleryEntry) { savedCount++ }
    override fun onMessage(msg: String) { notes.add(msg); line("  note  $msg") }
}
