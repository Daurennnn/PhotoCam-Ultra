package com.photocamultra

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.ImageFormat
import android.graphics.SurfaceTexture
import android.hardware.camera2.*
import android.hardware.camera2.CameraMetadata.*
import android.hardware.camera2.params.MeteringRectangle
import android.hardware.camera2.params.ColorSpaceTransform
import android.hardware.camera2.params.RggbChannelVector
import android.hardware.camera2.params.OutputConfiguration
import android.hardware.camera2.params.SessionConfiguration
import android.media.Image
import android.media.ImageReader
import android.media.MediaActionSound
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.os.Looper
import android.util.Log
import android.util.Size
import android.view.Surface
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** One exposure: time in nanoseconds, ISO, and focus in dioptres (null = as it is). */
class ShotSpec(val expNs: Long, val iso: Int, val focusD: Float?, val tag: String)

/** Everything about a photo that is decided at the press and needed when its file is written. */
class ShotMeta(
    val lens: Lens, val format: Format, val ratio: Ratio, val cropOn: Boolean,
    val jpegOrientation: Int, val exifOrientation: Int, val jpegQuality: Int, val prefix: String, val evThirds: Int, val zoom: Float,
    val merge: MergeSession? = null, val artist: String = "", val copyright: String = "", val location: android.location.Location? = null,
    val look: Look = Look.NATURAL, val lut: CubeLut? = null, val fx: FilmFx? = null,
    /** Middle of the crop against the middle of the upright photo (share of its width and height). */
    val cropX: Float = 0f, val cropY: Float = 0f,
    /** RAW files packed without loss (off for bursts, where writing speed counts). */
    val packed: Boolean = true
) {
    /** The photo leaves the app with other colours than the camera gave it. */
    val coloured get() = !look.isNone || lut != null || fx != null
}

/**
 * Everything that talks to Camera2. All camera work runs on its own thread ("camera"); public functions may be called
 * from the screen and post there. Answers come back through [Listener] on the main thread.
 *
 *   open / createSession  – camera, output streams; steps down when a phone can't run all of them together
 *   previewBuilder        – live picture: exposure modes, metering, focus, "pick an exposure", RAW kept ready
 *   capture               – one photo or a list, one after the other (next / shoot)
 *   pumpFast              – merges and bursts: several requests queued, so exposures follow without a gap
 *   onImage / tryComplete – brings the RAW, the JPG and the result of one photo together
 *   hand / save           – writes the files on other threads
 *   attach                – connects a MergeSession, so its result is saved like a photo
 * More: docs/CAPTURE.md
 */
class CameraController(private val ctx: Context, private val prefs: Prefs, private val l: Listener) {
    /** What the camera reports to the camera screen, always on the main thread. */
    interface Listener {
        fun onCameraReady(lens: Lens, analysis: Boolean)
        fun onCameraError(msg: String)
        /** Face priority: faces found (left, top, right, bottom as shares of the whole picture on screen), the one in focus first. */
        fun onFaces(faces: List<android.graphics.RectF>)
        fun onPreviewMeter(expNs: Long, iso: Int, focusD: Float, afState: Int)
        fun onExposureStarted(expNs: Long)
        fun onSequenceDone()
        fun onSaved(entry: GalleryEntry)
        fun onMessage(msg: String)
        /** RAW clipping / headroom of the last single shot, plus a histogram in stops below clipping. */
        fun onRawStats(text: String, hist: IntArray) {}
        /** Tap-to-focus finished: time from the tap, and whether it found focus. */
        fun onAfTimed(ms: Long, ok: Boolean) {}
    }

    @Volatile var rawReadout = true
    val pendingSaves = java.util.concurrent.atomic.AtomicInteger(0)
    /** AF-C area with no focus point: 0 = center, 1 = matrix (camera decides), 2 = face priority */
    @Volatile var focusArea = 1
    /** Spot metering follows the focus point; false = separate exposure point (setExposurePoint). */
    @Volatile var spotLinked = true
    @Volatile var facePriority = true
    /** Tap in AF-C: a one-shot focus (AUTO + trigger) before going back to continuous, like the Samsung camera. */
    private var tapBoostUntil = 0L
    @Volatile private var afTapT = 0L
    @Volatile private var afScanned = false
    /** What the preview stream is really showing (crop region, zoom ratio, distortion correction). */
    @Volatile var previewDiag = ""

    /** Reads every 4th Bayer quad of the RAW frame: clipped % per colour, highlight headroom and a stops histogram. */
    private fun rawStats(img: RawPx, p: DngWriter.Params) {
        val w = img.w; val h = img.h; val rs = img.stride
        val sb = img.buf.duplicate().order(java.nio.ByteOrder.LITTLE_ENDIAN)
        val white = p.white.toDouble()
        val clip = LongArray(3); val tot = LongArray(3)
        val hist = IntArray(64)
        val top = IntArray(3)    // brightest (after black) seen per colour, robust via histogram below
        val chHist = Array(3) { IntArray(1024) }
        var y = 0
        while (y + 1 < h) {
            var x = 0
            while (x + 1 < w) {
                var gSum = 0.0
                for (k in 0..3) {
                    val yy = y + k / 2; val xx = x + k % 2
                    val v = sb.getShort(yy * rs + xx * 2).toInt() and 0xFFFF
                    val c = p.cfa[k]; val ci = if (c == 1) 1 else if (c == 0) 0 else 2
                    val lin = (v - p.black[k]) / (white - p.black[k])
                    tot[ci]++
                    if (v >= white * 0.995) clip[ci]++
                    chHist[ci][(lin.coerceIn(0.0, 0.9999) * 1024).toInt()]++
                    if (ci == 1) gSum += lin
                }
                val g = (gSum / 2).coerceAtLeast(1e-6)
                val stops = Math.log(g) / Math.log(2.0)          // 0 = clipping, negative = below
                hist[(((stops + 10) / 10) * 63).toInt().coerceIn(0, 63)]++
                x += 8
            }
            y += 8
        }
        // 99.9th percentile per colour → headroom in EV
        for (ci in 0..2) {
            val limit = tot[ci] * 0.999; var acc = 0L
            for (b in 0 until 1024) { acc += chHist[ci][b]; if (acc >= limit) { top[ci] = b; break } }
        }
        val brightest = (top.maxOrNull() ?: 1023).coerceAtLeast(1) / 1024.0
        val headroom = -Math.log(brightest) / Math.log(2.0)
        fun pct(ci: Int) = if (tot[ci] > 0) 100.0 * clip[ci] / tot[ci] else 0.0
        val text = String.format(Locale.US, "RAW  clipped R %.1f%%  G %.1f%%  B %.1f%%  ·  headroom %s",
            pct(0), pct(1), pct(2), if (headroom < 0.05) "none" else String.format(Locale.US, "+%.1f EV", headroom))
        post { l.onRawStats(text, hist) }
    }

    val manager: CameraManager = ctx.getSystemService(CameraManager::class.java)
    private val thread = Crash.thread("camera")
    private val handler = Handler(thread.looper)
    private val exec = Executor { handler.post(it) }
    private val anaThread = Crash.thread("analysis")
    private val anaHandler = Handler(anaThread.looper)
    private val io = Executors.newSingleThreadExecutor()
    /** Burst photos are written by several threads: as many as the app's memory allows (each needs about 60 MB). */
    private val burstIo = Executors.newFixedThreadPool((Runtime.getRuntime().maxMemory() / 160_000_000L).toInt().coerceIn(1, 3))
    /** Copies of burst frames waiting to be written. */
    private var burstPool: FramePool? = null
    private val main = Handler(Looper.getMainLooper())
    private val storage = Storage(ctx, prefs)
    init { Thread { runCatching { Sounds.init(ctx) } }.start() }
    val analyzer = Analyzer()

    @Volatile var lens: Lens? = null; private set
    private var device: CameraDevice? = null
    private var session: CameraCaptureSession? = null
    private var previewSurface: Surface? = null
    private var rawReader: ImageReader? = null
    private var jpegReader: ImageReader? = null
    private var anaReader: ImageReader? = null
    private var analysisActive = false
    private var stillMinFrame = 0L
    /** Shortest time between two frames without the JPG. */
    private var rawMinFrame = 0L
    private var openToken = 0
    private var openRetries = 0

    // Controls, set from the UI thread followed by updatePreview().
    @Volatile var mode = ExpMode.P
    @Volatile var userIso = 100
    @Volatile var userExpNs = 8_000_000L
    @Volatile var evSteps = 0
    /** 0 = AF-C, 1 = AF-S, 2 = MF */
    @Volatile var focusMode = 0
    var manualFocus: Boolean get() = focusMode == 2; set(v) { focusMode = if (v) 2 else 0 }
    /** 0 = matrix, 1 = center-weighted, 2 = spot */
    @Volatile var metering = 0
    @Volatile var wbManual = false
    @Volatile var wbKelvin = 5500
    @Volatile var wbTint = 0
    @Volatile var previewSize: Size = Size(1440, 1080); private set
    private var spot: Pair<Float, Float>? = null   // sensor-normalized
    private var afLocked = false
    private var lastAfState = 0
    private var lastGains: RggbChannelVector? = null
    private var lastTransform: ColorSpaceTransform? = null
    private var dayGains: RggbChannelVector? = null
    private var dayTransform: ColorSpaceTransform? = null
    private var calibrating = false
    @Volatile var focusD = 0f
    @Volatile var awbMode = CONTROL_AWB_MODE_AUTO
    @Volatile var ois = true
    @Volatile var jpegProc = 0
    @Volatile var soundStyle = Sounds.MECHANICAL
    private var regions: Array<MeteringRectangle>? = null
    private var focusOverride: Float? = null

    @Volatile var autoExpNs = 10_000_000L; private set
    @Volatile var autoIso = 100; private set
    @Volatile var lastFocusD = 0f; private set
    /** Last closed-loop focus result, for the screen. */
    @Volatile var lastSettle = ""
    private var lastMeterPost = 0L

    // ---------------- open / close ----------------

    /** Milliseconds from the start of a lens change to the first picture, newest last, for the capability report. */
    val switchTimes = ArrayDeque<String>()
    private var openedAt = 0L; private var openedHow = ""
    /** What was opened last, to open it again after another app had the camera or the camera service failed. */
    private var lastOpen: Triple<Lens, SurfaceTexture, Format>? = null
    private var lostWatch: CameraManager.AvailabilityCallback? = null
    /** Lenses whose [Lens.twin] this phone refused. */
    private val noTwin = HashSet<String>()

    /**
     * Opens a lens and starts the preview on [texture]. When the camera that is open already contains the lens (Samsung's back cameras
     * are one multi-camera), it stays open and only gets a new session, which saves most of the waiting. Otherwise the old one is closed first.
     */
    @SuppressLint("MissingPermission")
    fun open(wanted: Lens, texture: SurfaceTexture, fmt: Format): Boolean = handler.post {
        val open = device
        val ln = wanted.twin?.takeIf { it.openId == open?.id && wanted.key !in noTwin } ?: wanted
        val keep = open != null && session != null && open.id == ln.openId
        openedAt = SystemClock.elapsedRealtime(); openedHow = "${lens?.label ?: "start"} → ${ln.label}" + if (keep) " (camera kept open)" else ""
        closeInternal(keep); lastOpen = Triple(wanted, texture, fmt); unwatch()
        val token = ++openToken
        faceArea = null; if (facesShown) { facesShown = false; post { l.onFaces(emptyList()) } }
        lens = ln
        val map = ln.chars[CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP]
        if (map == null) { failed("This lens reports no stream configuration."); return@post }
        val aspect = ln.active.width().toFloat() / ln.active.height()
        val pSize = choose(map.getOutputSizes(SurfaceTexture::class.java), aspect, if (eco) 1280 else 1920)
        texture.setDefaultBufferSize(pSize.width, pSize.height)
        previewSize = pSize
        dayGains = null; dayTransform = null; afLocked = false
        previewSurface = Surface(texture)

        val aSize = choose(map.getOutputSizes(ImageFormat.YUV_420_888), aspect, 800)
        anaReader = ImageReader.newInstance(aSize.width, aSize.height, ImageFormat.YUV_420_888, 3).apply {
            setOnImageAvailableListener({ r ->
                val img = r.acquireLatestImage() ?: return@setOnImageAvailableListener
                try { analyzer.process(img, ln.sensorOrientation) } catch (e: Exception) { Log.w(TAG, "analysis", e) } finally { img.close() }
            }, anaHandler)
        }
        stillMinFrame = 0L; rawMinFrame = 0L
        if (fmt.raw && ln.raw) {
            val s = map.getOutputSizes(ImageFormat.RAW_SENSOR)?.maxByOrNull { it.width * it.height }
            if (s != null) {
                rawReader = ImageReader.newInstance(s.width, s.height, ImageFormat.RAW_SENSOR, if (instantOn(ln)) 12 else 9).apply {
                    setOnImageAvailableListener({ r -> drain(r, true) }, handler)
                }
                rawMinFrame = runCatching { map.getOutputMinFrameDuration(ImageFormat.RAW_SENSOR, s) }.getOrDefault(0L); stillMinFrame = rawMinFrame
            }
        }
        // JPEG is always captured: saved when asked for, otherwise kept only as a private gallery preview.
        run {
            if (fmt.raw && rawReader == null) post { l.onMessage("This lens doesn't offer RAW to apps. Saving JPG.") }
            val sizes = map.getOutputSizes(ImageFormat.JPEG)
            val s = sizes?.filter { abs(it.width.toFloat() / it.height - aspect) < 0.03f }?.maxByOrNull { it.width * it.height }
                ?: sizes?.maxByOrNull { it.width * it.height }
            if (s != null) {
                jpegReader = ImageReader.newInstance(s.width, s.height, ImageFormat.JPEG, 6).apply {
                    setOnImageAvailableListener({ r -> drain(r, false) }, handler)
                }
                stillMinFrame = max(stillMinFrame, runCatching { map.getOutputMinFrameDuration(ImageFormat.JPEG, s) }.getOrDefault(0L))
            }
        }
        if (keep) { device = open; createSession(true); return@post }
        try {
            manager.openCamera(ln.openId, exec, object : CameraDevice.StateCallback() {
                override fun onOpened(d: CameraDevice) {
                    if (token != openToken) { d.close(); return }
                    openRetries = 0
                    device = d; createSession(true)
                }
                override fun onDisconnected(d: CameraDevice) { d.close(); if (device !== d) return
                    // Another app (a video call, for example) has taken the camera.
                    closeInternal(); post { l.onCameraError("Another app is using the camera. It comes back by itself.") }; watch(ln.openId) }
                override fun onError(d: CameraDevice, e: Int) {
                    val now = openToken; fun retry(ms: Long) { handler.postDelayed({ val o = lastOpen; if (now == openToken && o != null) open(o.first, o.second, o.third) }, ms) }
                    val mine = device === d || token == openToken          // a kept camera serves several lens changes
                    d.close(); if (device === d) device = null
                    // "In use" errors right after a lens switch: the previous lens is still closing. Try again shortly.
                    if (mine && (e == ERROR_CAMERA_IN_USE || e == ERROR_MAX_CAMERAS_IN_USE) && openRetries < 5) {
                        openRetries++; retry(300L * openRetries); return }
                    if (!mine) return
                    // The camera itself or Android's camera service has failed: one more try after a pause usually helps.
                    if (openRetries < 2) { openRetries++; Crash.note("camera error $e on ${ln.label}, trying again", IllegalStateException("CameraDevice error $e"))
                        retry(700L * openRetries); return }
                    openRetries = 0; failed("Camera ${ln.label} failed (error $e). Close other camera apps, or restart the phone if it stays."); watch(ln.openId)
                }
            })
        } catch (e: Exception) {
            failed("Can't open ${ln.label}: ${e.message}"); watch(ln.openId)
        }
    }

    /** Tells the screen that the camera can't be used. */
    private fun failed(msg: String) = post { l.onCameraError(msg) }

    /** Opens the last lens again as soon as Android says that camera [id] is free. */
    private fun watch(id: String) {
        unwatch()
        val cb = object : CameraManager.AvailabilityCallback() { private val from = SystemClock.elapsedRealtime()
            override fun onCameraAvailable(c: String) { if (c != id) return
                // Android reports free cameras at once when the callback is new; a short pause lets the other side finish.
                val o = lastOpen ?: return; unwatch(); handler.postDelayed({ if (device == null && lastOpen === o) open(o.first, o.second, o.third) }, if (SystemClock.elapsedRealtime() - from < 300) 1500 else 300) } }
        lostWatch = cb; runCatching { manager.registerAvailabilityCallback(cb, handler) }
    }
    /** Ends [watch]. */
    private fun unwatch() { lostWatch?.let { runCatching { manager.unregisterAvailabilityCallback(it) } }; lostWatch = null }

    /** Closes the camera. */
    fun close() = handler.post { lastOpen = null; unwatch(); closeInternal() }

    /** Ends session and streams; the camera too, unless [keep]. */
    private fun closeInternal(keep: Boolean = false) {
        openToken++; watchdog.let { handler.removeCallbacks(it) }
        try { if (keep) { session?.stopRepeating(); session?.abortCaptures() } else session?.close() } catch (_: Exception) {}
        session = null
        if (!keep) try { device?.close() } catch (_: Exception) {}
        device = null
        seq = null; busy = false; burst = false; heldAf = null; dropRing()
        for (p in pending.values) p.close()
        pending.clear(); orphans.forEach { it.second.close() }; orphans.clear()
        val r = rawReader; val j = jpegReader; val a = anaReader
        rawReader = null; jpegReader = null; anaReader = null
        io.execute { r?.close(); j?.close() }
        // On the thread that reads its pictures: closing it while one is being read would crash the whole app.
        a?.let { r -> anaHandler.post { r.close() } }
        previewSurface?.release(); previewSurface = null
    }

    /** Largest size with the wanted shape that isn't wider than [maxW]. */
    private fun choose(sizes: Array<Size>?, aspect: Float, maxW: Int): Size {
        if (sizes.isNullOrEmpty()) return Size(1440, 1080)
        return sizes.filter { abs(it.width.toFloat() / it.height - aspect) < 0.03f && it.width <= maxW }.maxByOrNull { it.width * it.height }
            ?: sizes.filter { it.width <= maxW }.maxByOrNull { it.width * it.height } ?: sizes[0]
    }

    /** The JPEG stream is part of the session (phones that can't stream RAW + JPEG + preview together drop it). */
    @Volatile private var jpegActive = true

    /**
     * Opens the capture session. Not every phone can run preview + analysis + RAW + JPEG at once (only
     * the top hardware level guarantees four streams), so it steps down: without the analysis stream,
     * then RAW-only without the JPEG.
     */
    private fun createSession(withAna: Boolean, withJpeg: Boolean = true) {
        val d = device ?: return
        val ln = lens ?: return
        val outs = ArrayList<OutputConfiguration>()
        fun add(s: Surface) { val oc = OutputConfiguration(s); ln.physicalId?.let { oc.setPhysicalCameraId(it) }; outs.add(oc) }
        add(previewSurface ?: return)
        if (withAna) anaReader?.let { add(it.surface) }
        rawReader?.let { add(it.surface) }
        val jpegOn = withJpeg || rawReader == null
        if (jpegOn) jpegReader?.let { add(it.surface) }
        val next: (() -> Unit)? = when {
            withAna -> { { createSession(false, withJpeg) } }
            jpegOn && rawReader != null -> { { createSession(false, false) } }
            // Not even preview and RAW together: give up RAW for this lens rather than show no picture at all.
            rawReader != null && jpegReader != null && lastOpen?.first?.twin !== ln -> { { rawReader?.close(); rawReader = null; post { l.onMessage("This lens can't give RAW next to the preview here: saving JPG") }; createSession(true, true) } }
            else -> null
        }
        val token = openToken
        val cb = object : CameraCaptureSession.StateCallback() {
            override fun onConfigured(s: CameraCaptureSession) {
                if (token != openToken) { s.close(); return }
                session = s; analysisActive = withAna; jpegActive = jpegOn
                if (!jpegOn && jpegReader != null) post { l.onMessage("This lens can't save RAW and JPG together here: saving RAW only") }
                updatePreviewInternal(); seenResults = resultCount; handler.removeCallbacks(watchdog); handler.postDelayed(watchdog, 8000)
                post { if (token == openToken) l.onCameraReady(ln, withAna) }
            }
            override fun onConfigureFailed(s: CameraCaptureSession) {
                if (token != openToken) return
                // Reached inside the multi-camera, but it refuses: from now on this lens is opened on its own.
                val o = lastOpen; if (next == null && o != null && ln === o.first.twin) { noTwin.add(o.first.key); open(o.first, o.second, o.third); return }
                next?.invoke() ?: failed("${ln.label} can't stream preview together with this file format. Try another format or lens.")
            }
        }
        try {
            d.createCaptureSession(SessionConfiguration(SessionConfiguration.SESSION_REGULAR, outs, exec, cb))
        } catch (e: Exception) {
            next?.invoke() ?: failed("Session failed: ${e.message}")
        }
    }

    // ---------------- requests ----------------

    /** An empty request for this lens; for a lens inside a multi-camera also with settings of its own. */
    private fun builder(template: Int): CaptureRequest.Builder {
        val d = device ?: throw IllegalStateException("camera closed")
        val pid = lens?.physicalId
        return if (pid != null) d.createCaptureRequest(template, setOf(pid)) else d.createCaptureRequest(template)
    }

    /**
     * How hand-set focus is sent for a lens reached through a multi-camera: 0 = both the multi-camera's
     * setting and the lens's own, 1 = the lens's own only, 2 = the multi-camera's only. Some phones limit
     * one route to the lens's stated minimum distance while another reaches as close as autofocus does.
     */
    @Volatile var focusRoute = 0

    private fun <T> CaptureRequest.Builder.put(key: CaptureRequest.Key<T>, v: T) {
        val focusKey = key == CaptureRequest.LENS_FOCUS_DISTANCE || key == CaptureRequest.CONTROL_AF_MODE
        val pid = lens?.physicalId
        if (!(focusKey && pid != null && focusRoute == 1)) try { set(key, v) } catch (_: Exception) {}
        if (pid != null && !(focusKey && focusRoute == 2)) try { setPhysicalCameraKey(key, v, pid) } catch (_: Exception) {}
    }

    /**
     * Tries each focus route with focus set to [target] and reports, for the best one, how close the lens
     * really got (by its own reading). Leaves that route selected. Returns (route, reached) on the main thread.
     */
    fun probeFocusRoutes(target: Float, done: (Int, Float) -> Unit) = handler.post {
        val ln = lens ?: return@post
        val routes = if (ln.physicalId != null) listOf(0, 1, 2) else listOf(0)
        val reach = FloatArray(3) { -1f }
        var k = 0
        fun tryNext() {
            if (k >= routes.size) {
                val best = routes.maxByOrNull { reach[it] } ?: 0
                focusRoute = best; focusOverride = null; updatePreviewInternal()
                Log.i(TAG, "focus routes: target $target reach ${reach.toList()} → $best")
                post { done(best, reach[best]) }; return
            }
            val r = routes[k]; focusRoute = r; focusOverride = target; updatePreviewInternal()
            val since = resultCount; val t0 = System.currentTimeMillis()
            val wait = object : Runnable { override fun run() {
                if ((resultCount - since < 6 || lensMoving) && System.currentTimeMillis() - t0 < 900) { handler.postDelayed(this, 30); return }
                reach[r] = lastFocusD; k++; tryNext()
            } }
            handler.postDelayed(wait, 60)
        }
        tryNext()
    }

    // ---- AF-C on a point, a tracked subject or a face ----
    // In continuous mode many phones (Samsung) quietly ignore the chosen area after a moment and focus on the middle. So a
    // point is focused with single AF runs, which do respect it, and a new run starts as soon as the picture there changes.
    private fun spotAf(ln: Lens) = (focusMode == 0 || focusMode == 3) && (regions != null || facesOn(ln) && faceArea != null) &&
        analysisActive && ln.maxAfRegions > 0 && CONTROL_AF_MODE_AUTO in ln.afModes
    private var kickT = 0L
    /** Tells the analyzer which place to watch. */
    private fun watchSpot() { val ln = lens ?: return; val r = (regions ?: faceArea)?.firstOrNull()?.rect
        if (r == null || !spotAf(ln)) { analyzer.spot.at = null; return }
        analyzer.spot.at = floatArrayOf(r.exactCenterX() / ln.active.width(), r.exactCenterY() / ln.active.height())
        if (analyzer.spot.onChange == null) analyzer.spot.onChange = { handler.post { kickAf() } } }
    /** Starts one autofocus run on the present area. */
    private fun kickAf() { val ln = lens ?: return; val s = session ?: return
        if (busy || !spotAf(ln) || focusOverride != null || now0() - kickT < 450 || lastAfState == CONTROL_AF_STATE_ACTIVE_SCAN) return
        kickT = now0(); afLocked = false
        try { val b = previewBuilder() ?: return; b.put(CaptureRequest.CONTROL_AF_TRIGGER, CONTROL_AF_TRIGGER_START); s.capture(b.build(), null, handler) } catch (e: Exception) { Log.w(TAG, "af", e) } }

    /** The autofocus mode held for a stacked series, so nothing changes between its frames. */
    @Volatile private var heldAf: Int? = null
    private fun afModeFor(ln: Lens): Int? = when {
        (focusMode == 1 || spotAf(ln) || System.currentTimeMillis() < tapBoostUntil) && CONTROL_AF_MODE_AUTO in ln.afModes -> CONTROL_AF_MODE_AUTO
        CONTROL_AF_MODE_CONTINUOUS_PICTURE in ln.afModes -> CONTROL_AF_MODE_CONTINUOUS_PICTURE
        else -> null
    }

    /**
     * Keeps the lens where autofocus put it. The distance the camera reports in AF must not be set by hand: on some lenses
     * it is not true (the S25 Ultra jumped to 10 m), so the autofocus itself is held. Continuous AF is locked with a
     * trigger; single AF stays put anyway until the next trigger.
     */
    private fun holdFocus(ln: Lens, done: () -> Unit) {
        val mode = afModeFor(ln) ?: return done()
        heldAf = mode; updatePreviewInternal()
        if (mode != CONTROL_AF_MODE_CONTINUOUS_PICTURE) return done()
        try { previewBuilder()?.let { b -> b.put(CaptureRequest.CONTROL_AF_TRIGGER, CONTROL_AF_TRIGGER_START); session?.capture(b.build(), previewCb, handler) } } catch (e: Exception) { Log.w(TAG, "af hold", e) }
        val since = resultCount; val t0 = System.currentTimeMillis()
        val wait = object : Runnable { override fun run() {
            val locked = resultCount - since >= 2 && (lastAfState == CONTROL_AF_STATE_FOCUSED_LOCKED || lastAfState == CONTROL_AF_STATE_NOT_FOCUSED_LOCKED)
            if (locked || cancelReq || System.currentTimeMillis() - t0 > 800) done() else handler.postDelayed(this, 25)
        } }
        handler.postDelayed(wait, 40)
    }

    /** Lets autofocus run again after a series. */
    private fun releaseFocus() {
        val mode = heldAf ?: return; heldAf = null
        if (mode == CONTROL_AF_MODE_CONTINUOUS_PICTURE) { afLocked = false
            try { previewBuilder()?.let { b -> b.put(CaptureRequest.CONTROL_AF_TRIGGER, CONTROL_AF_TRIGGER_CANCEL); session?.capture(b.build(), previewCb, handler) } } catch (e: Exception) { Log.w(TAG, "af release", e) } }
        updatePreviewInternal()
    }

    /** Focus settings that live picture and photos share. */
    private fun CaptureRequest.Builder.commonFocus(ln: Lens, overrideD: Float?) {
        val d = overrideD ?: if (manualFocus && ln.canFocus) focusD else null
        if (d != null && ln.canFocus) {
            put(CaptureRequest.CONTROL_AF_MODE, CONTROL_AF_MODE_OFF)
            put(CaptureRequest.LENS_FOCUS_DISTANCE, d.coerceIn(0f, ln.minFocus))
        } else {
            val mode = heldAf ?: afModeFor(ln) ?: return
            put(CaptureRequest.CONTROL_AF_MODE, mode)
            if (ln.maxAfRegions > 0) (regions ?: defaultRegions(ln))?.let { put(CaptureRequest.CONTROL_AF_REGIONS, it) }
        }
    }

    /** White balance settings that live picture and photos share. */
    private fun CaptureRequest.Builder.commonColor(ln: Lens) {
        val dg = dayGains; val dt = dayTransform
        if (calibrating) put(CaptureRequest.CONTROL_AWB_MODE, CONTROL_AWB_MODE_DAYLIGHT)
        else if (wbManual && dg != null && dt != null) {
            put(CaptureRequest.CONTROL_AWB_MODE, CONTROL_AWB_MODE_OFF)
            put(CaptureRequest.COLOR_CORRECTION_MODE, COLOR_CORRECTION_MODE_TRANSFORM_MATRIX)
            put(CaptureRequest.COLOR_CORRECTION_GAINS, manualGains(dg))
            put(CaptureRequest.COLOR_CORRECTION_TRANSFORM, dt)
        } else { put(CaptureRequest.CONTROL_AWB_MODE, awbMode); if (awbLocked) put(CaptureRequest.CONTROL_AWB_LOCK, true) }
        if (ln.oisModes.size > 1) put(CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE,
            if (ois) LENS_OPTICAL_STABILIZATION_MODE_ON else LENS_OPTICAL_STABILIZATION_MODE_OFF)
    }

    /** Battery saving: smaller, slower preview. Photos are not affected. */
    @Volatile var eco = false
    val analysisRunning: Boolean get() = analysisActive
    /** Preview shown this many stops from the metered exposure (choosing merge exposures); null = normal. */
    @Volatile var pickEv: Float? = null

    // ---- Android 16: the camera meters with a fixed ISO or shutter, so the live picture is exactly the photo ----

    /** 0 off, 1 fixed ISO, 2 fixed shutter: what the preview runs with now. */
    @Volatile private var prioNow = 0
    /** Not in the SDK this app is built with (35), so the key is made by its name. */
    private val AE_PRIORITY by lazy { CaptureRequest.Key("android.control.aePriorityMode", Int::class.javaObjectType) }

    /** Only while the metered exposure fits between the limits of a 24–30 fps preview; otherwise normal metering is right. */
    private fun priorityFor(ln: Lens): Int {
        if (Build.VERSION.SDK_INT < 36 || !ln.manual) return 0
        val want = when (mode) { ExpMode.ISO -> 1; ExpMode.S -> 2; else -> 0 }
        if (want == 0 || want !in ln.aePriorities) return 0
        val e = autoExpNs.toDouble() * autoIso; val slow = 1e9 / (ln.fpsRange?.lower ?: 24)
        val ok = if (want == 1) (e / userIso.coerceAtLeast(1)).let { it > ln.expMin * 1.2 && it < slow * 0.85 }
            else userExpNs < slow * 0.98 && (e / userExpNs.coerceAtLeast(1)).let { it > ln.isoMin * 1.1 && it < ln.isoMax * 0.9 }
        return if (ok) want else 0
    }

    // ---- no shutter delay: the last RAW frames are kept ready ----

    /** Setting: on = RAW frames run along with the preview. */
    @Volatile var instant = false
    private fun instantOn(ln: Lens) = instant && !eco && ln.raw && ln.manual
    private val ring = ArrayDeque<Image>()
    private val ringResults = LinkedHashMap<Long, TotalCaptureResult>()
    /** Gives back the RAW frames kept for zero shutter lag. */
    private fun dropRing() { ring.forEach { it.close() }; ring.clear(); ringResults.clear() }

    /** The newest finished frame of the running preview, when it is just what a photo taken now would be. */
    private fun instantFrame(sp: ShotSpec): Pair<Image, TotalCaptureResult>? {
        val ln = lens ?: return null
        if (!instantOn(ln) || pickEv != null || sp.focusD != null || focusOverride != null) return null
        if (lastAfState == CONTROL_AF_STATE_ACTIVE_SCAN || lastAfState == CONTROL_AF_STATE_PASSIVE_SCAN || lensMoving) return null
        while (ring.isNotEmpty()) { val img = ring.removeLast(); val r = ringResults[img.timestamp]
            val p = r?.let { q -> ln.physicalId?.let { physical(q, it) } ?: q }
            val e = p?.get(CaptureResult.SENSOR_EXPOSURE_TIME); val i = p?.get(CaptureResult.SENSOR_SENSITIVITY)
            // S, ISO and M: only if the preview really ran with the chosen shutter and ISO.
            if (r != null && e != null && i != null && abs(e - sp.expNs) < sp.expNs / 10 && abs(i - sp.iso) <= sp.iso / 10 + 1) return img to r
            img.close() }
        return null
    }

    /** The request that runs all the time: exposure as the photo will have it, focus, colour, faces, meter. */
    private fun previewBuilder(): CaptureRequest.Builder? {
        val ln = lens ?: return null
        val ps = previewSurface ?: return null
        if (device == null) return null
        val b = builder(CameraDevice.TEMPLATE_PREVIEW)
        b.addTarget(ps)
        if (analysisActive) anaReader?.let { b.addTarget(it.surface) }
        if (instantOn(ln) && !busy) rawReader?.let { b.addTarget(it.surface)
            if (STATISTICS_LENS_SHADING_MAP_MODE_ON in ln.shadingModes) b.put(CaptureRequest.STATISTICS_LENS_SHADING_MAP_MODE, STATISTICS_LENS_SHADING_MAP_MODE_ON) }
        b.put(CaptureRequest.CONTROL_MODE, CONTROL_MODE_AUTO)
        // Preview = the RAW frame: no lens-distortion crop, no hidden zoom. Crop steps are measured against this.
        if (CameraMetadata.DISTORTION_CORRECTION_MODE_OFF in (ln.chars[CameraCharacteristics.DISTORTION_CORRECTION_AVAILABLE_MODES]?.toSet() ?: emptySet()))
            b.put(CaptureRequest.DISTORTION_CORRECTION_MODE, CameraMetadata.DISTORTION_CORRECTION_MODE_OFF)
        if (Build.VERSION.SDK_INT >= 30 && ln.chars[CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE] != null)
            b.put(CaptureRequest.CONTROL_ZOOM_RATIO, 1.0f)
        val pick = pickEv
        if (pick != null && ln.manual) {
            // Choosing a merge exposure: metering is held and the preview shows exactly this much brighter or darker.
            val (pe, pi, _) = planned()
            val k = Math.pow(2.0, pick.toDouble())
            val (e, i) = MergePlan.preview(pe.toDouble() * pi * k, pe * k, ln.expMin, ln.isoMin, ln.isoMax)
            b.put(CaptureRequest.CONTROL_AE_MODE, CONTROL_AE_MODE_OFF)
            b.put(CaptureRequest.SENSOR_EXPOSURE_TIME, e)
            b.put(CaptureRequest.SENSOR_SENSITIVITY, i)
            b.put(CaptureRequest.SENSOR_FRAME_DURATION, max(e, if (eco) 50_000_000L else 33_333_333L))
        } else if (mode == ExpMode.M && ln.manual) {
            // Preview simulates the brightness of the chosen exposure, also when it will be stacked.
            var exp = userExpNs.coerceAtLeast(ln.expMin)
            var iso = userIso.toDouble()
            val maxPrev = 33_333_333L          // keep the preview at 30 fps (AF speed); brightness made up with ISO
            if (exp > maxPrev) { iso = iso * exp / maxPrev; exp = maxPrev }
            b.put(CaptureRequest.CONTROL_AE_MODE, CONTROL_AE_MODE_OFF)
            b.put(CaptureRequest.SENSOR_EXPOSURE_TIME, exp)
            b.put(CaptureRequest.SENSOR_SENSITIVITY, iso.roundToInt().coerceIn(ln.isoMin, ln.isoMax))
            b.put(CaptureRequest.SENSOR_FRAME_DURATION, max(exp, if (eco) 50_000_000L else 33_333_333L))
        } else {
            b.put(CaptureRequest.CONTROL_AE_MODE, CONTROL_AE_MODE_ON)
            b.put(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, evSteps.coerceIn(ln.aeCompMin, ln.aeCompMax))
            (ln.ecoFps.takeIf { eco } ?: ln.fpsRange)?.let { b.put(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, it) }
            prioNow = priorityFor(ln)
            if (prioNow != 0) {
                b.put(AE_PRIORITY, prioNow)
                if (prioNow == 1) b.put(CaptureRequest.SENSOR_SENSITIVITY, userIso.coerceIn(ln.isoMin, ln.isoMax)) else b.put(CaptureRequest.SENSOR_EXPOSURE_TIME, userExpNs)
            }
            if (focusArea == 2 && regions == null &&
                CONTROL_SCENE_MODE_FACE_PRIORITY in (ln.chars[CameraCharacteristics.CONTROL_AVAILABLE_SCENE_MODES]?.toSet() ?: emptySet())) {
                b.put(CaptureRequest.CONTROL_MODE, CONTROL_MODE_USE_SCENE_MODE)
                b.put(CaptureRequest.CONTROL_SCENE_MODE, CONTROL_SCENE_MODE_FACE_PRIORITY)
            }
            if (ln.maxAeRegions > 0) aeRegions(ln)?.let { b.put(CaptureRequest.CONTROL_AE_REGIONS, it) }
        }
        if (facesOn(ln) && ln.faceMode != 0) b.put(CaptureRequest.STATISTICS_FACE_DETECT_MODE, ln.faceMode)
        b.commonFocus(ln, focusOverride)
        b.commonColor(ln)
        return b
    }

    /** Applies changed settings to the running preview. Call after changing any field. */
    fun updatePreview() = handler.post { updatePreviewInternal() }

    /** Sends the live picture request again with the current settings. */
    private fun updatePreviewInternal() {
        val s = session ?: return
        try {
            val b = previewBuilder() ?: return
            s.setRepeatingRequest(b.build(), previewCb, handler); watchFaces(); watchSpot()
        } catch (e: Exception) { Log.w(TAG, "preview", e) }
    }

    /** Result of the single lens behind a multi-camera. */
    private fun physical(r: TotalCaptureResult, pid: String): CaptureResult? =
        if (Build.VERSION.SDK_INT >= 31) r.physicalCameraTotalResults[pid]
        else @Suppress("DEPRECATION") r.physicalCameraResults[pid]

    private var prioT = 0L
    /** Milliseconds now. */
    private fun now0() = System.currentTimeMillis()

    private var seenResults = 0L; private var stalls = 0
    /** The live picture has stopped although nothing is being taken: starts the camera again, at most three times in a row. */
    private val watchdog: Runnable = object : Runnable { override fun run() {
        val o = lastOpen
        if (session != null && o != null) {
            if (resultCount == seenResults && !busy && seq == null && pending.isEmpty() && mode != ExpMode.M) { if (stalls++ < 3) { Crash.note("live picture stopped, camera started again", IllegalStateException("no frames for 8 s on ${o.first.label}")); open(o.first, o.second, o.third); return } }
            else if (resultCount != seenResults) stalls = 0
            seenResults = resultCount
        }
        handler.postDelayed(this, 8000)
    } }

    private val previewCb = object : CameraCaptureSession.CaptureCallback() {
        override fun onCaptureCompleted(s: CameraCaptureSession, req: CaptureRequest, result: TotalCaptureResult) {
            if (openedAt != 0L) { synchronized(switchTimes) { switchTimes.addLast("$openedHow: ${SystemClock.elapsedRealtime() - openedAt} ms"); while (switchTimes.size > 12) switchTimes.removeFirst(); lastTimes = switchTimes.toList() }; openedAt = 0L }
            val r = lens?.physicalId?.let { physical(result, it) } ?: result
            val exp = r.get(CaptureResult.SENSOR_EXPOSURE_TIME) ?: result.get(CaptureResult.SENSOR_EXPOSURE_TIME) ?: return
            val iso = r.get(CaptureResult.SENSOR_SENSITIVITY) ?: result.get(CaptureResult.SENSOR_SENSITIVITY) ?: return
            // The physical lens' own result can leave the focus distance out: fall back to the logical one,
            // and never read a missing value as 0 (= infinity) – focus bracketing starts from this.
            val fd = r.get(CaptureResult.LENS_FOCUS_DISTANCE) ?: result.get(CaptureResult.LENS_FOCUS_DISTANCE) ?: lastFocusD
            val af = result.get(CaptureResult.CONTROL_AF_STATE) ?: 0
            previewDiag = buildString {
                append("crop ").append(result.get(CaptureResult.SCALER_CROP_REGION)?.let { "${it.width()}×${it.height()}" } ?: "?")
                lens?.let { append(" of ${it.active.width()}×${it.active.height()}") }
                if (Build.VERSION.SDK_INT >= 30) append(" · zoom ").append(result.get(CaptureResult.CONTROL_ZOOM_RATIO) ?: "?")
                append(" · distortion corr ").append(when (result.get(CaptureResult.DISTORTION_CORRECTION_MODE)) { 0 -> "off"; 1 -> "fast"; 2 -> "HQ"; null -> "n/a"; else -> "?" })
            }
            lens?.let { readFaces(it, if (r.get(CaptureResult.STATISTICS_FACES) != null) r else result) }
            val aeMode = result.get(CaptureResult.CONTROL_AE_MODE) ?: CONTROL_AE_MODE_ON
            if (aeMode != CONTROL_AE_MODE_OFF && pickEv == null) { autoExpNs = exp; autoIso = iso }
            if (instantOn(lens ?: return)) result.get(CaptureResult.SENSOR_TIMESTAMP)?.let { ringResults[it] = result; while (ringResults.size > 10) ringResults.remove(ringResults.keys.first()) }
            lens?.let { if (aeMode != CONTROL_AE_MODE_OFF && Build.VERSION.SDK_INT >= 36 && priorityFor(it) != prioNow && now0() - prioT > 700) { prioT = now0(); handler.post { updatePreviewInternal() } } }
            lastFocusD = fd
            lensMoving = (r.get(CaptureResult.LENS_STATE) ?: result.get(CaptureResult.LENS_STATE)) == CaptureResult.LENS_STATE_MOVING
            resultCount++
            lastAfState = af
            if (afTapT != 0L && (af == CONTROL_AF_STATE_ACTIVE_SCAN || af == CONTROL_AF_STATE_PASSIVE_SCAN)) afScanned = true
            if (afTapT != 0L && System.currentTimeMillis() - afTapT > 3000) afTapT = 0L
            if (afTapT != 0L && afScanned && (af == CONTROL_AF_STATE_FOCUSED_LOCKED || af == CONTROL_AF_STATE_NOT_FOCUSED_LOCKED || af == CONTROL_AF_STATE_PASSIVE_FOCUSED)) {
                val ms = System.currentTimeMillis() - afTapT; afTapT = 0L
                post { l.onAfTimed(ms, af != CONTROL_AF_STATE_NOT_FOCUSED_LOCKED) }
            }
            if (af == CONTROL_AF_STATE_FOCUSED_LOCKED || af == CONTROL_AF_STATE_NOT_FOCUSED_LOCKED) {
                if (!afLocked) analyzer.spot.mark()                  // from here on, changes count against this moment
                afLocked = true
                // One-shot tap focus finished: back to continuous AF on the same area.
                if (tapBoostUntil != 0L && focusMode == 0) { tapBoostUntil = 0; handler.post { updatePreviewInternal() } }
            } else if (tapBoostUntil != 0L && System.currentTimeMillis() > tapBoostUntil) { tapBoostUntil = 0; handler.post { updatePreviewInternal() } }
            if (result.get(CaptureResult.CONTROL_AWB_MODE) != CONTROL_AWB_MODE_OFF) {
                result.get(CaptureResult.COLOR_CORRECTION_GAINS)?.let { lastGains = it }
                result.get(CaptureResult.COLOR_CORRECTION_TRANSFORM)?.let { lastTransform = it }
            }
            val now = System.currentTimeMillis()
            if (now - lastMeterPost > 120) { lastMeterPost = now; post { l.onPreviewMeter(exp, iso, fd, af) } }
        }
    }

    // ---------------- exposure maths ----------------

    /** Exposure that a shot taken now would use, plus the error in stops if limits forced a compromise. */
    fun planned(): Triple<Long, Int, Float> {
        val ln = lens ?: return Triple(userExpNs, userIso, 0f)
        val e = autoExpNs.toDouble() * autoIso
        return when (mode) {
            ExpMode.P -> Triple(autoExpNs, autoIso, 0f)
            ExpMode.S -> {
                val exp = userExpNs.coerceIn(ln.expMin, MAX_STACK_NS)
                val iso = (e / exp).roundToInt().coerceIn(ln.isoMin, ln.isoMax)
                Triple(exp, iso, stops(exp.toDouble() * iso, e))
            }
            ExpMode.ISO -> {
                val iso = userIso.coerceIn(ln.isoMin, ln.isoMax)
                val exp = (e / iso).roundToLong().coerceIn(ln.expMin, ln.expMax)   // auto never goes past one frame
                Triple(exp, iso, stops(exp.toDouble() * iso, e))
            }
            ExpMode.M -> Triple(userExpNs.coerceIn(ln.expMin, MAX_STACK_NS), userIso.coerceIn(ln.isoMin, ln.isoMax), 0f)
        }
    }

    /** Difference of two exposures in stops. */
    private fun stops(a: Double, b: Double) = if (a > 0 && b > 0) (Math.log(a / b) / Math.log(2.0)).toFloat() else 0f

    // ---------------- focus ----------------

    /** Place on the upright screen (0..1) → place on the sensor. */
    private fun toSensor(ln: Lens, vx: Float, ny: Float): Pair<Float, Float> { val nx = if (ln.front) 1 - vx else vx      // front cameras are shown mirrored
        return when (ln.sensorOrientation) {
        90 -> ny to 1 - nx
        180 -> 1 - nx to 1 - ny
        270 -> 1 - ny to nx
        else -> nx to ny
    } }
    /** Place on the sensor (0..1) → place on the upright screen. */
    private fun toView(ln: Lens, sx: Float, sy: Float): Pair<Float, Float> { val (x, y) = when (ln.sensorOrientation) {
        90 -> 1 - sy to sx
        180 -> 1 - sx to 1 - sy
        270 -> sy to 1 - sx
        else -> sx to sy }
        return (if (ln.front) 1 - x else x) to y }

    // ---- face priority ----
    // Faces come from the camera when it reports any, otherwise from the app's own search (Faces.kt): many phones offer face
    // detection but deliver nothing while RAW is running.
    /** Focus area on the main face; null = none. */
    private var faceArea: Array<MeteringRectangle>? = null
    private var faceT = 0L; private var facesShown = false
    /** Lenses on which the camera has reported a face: there it is trusted alone, the own search rests. */
    private val camFinds = HashSet<String>()
    /** Whether face priority is in charge now. */
    private fun facesOn(ln: Lens) = focusArea == 2 && focusMode == 0 && regions == null
    /** Starts or stops the app's own search to match the focus mode. */
    private fun watchFaces() {
        val ln = lens; val f = analyzer.faces
        if (ln == null || !facesOn(ln)) { if (f.sink != null) f.sink = null; if (facesShown) { facesShown = false; post { l.onFaces(emptyList()) } }; faceArea = null; return }
        if (ln.key in camFinds) { f.sink = null; return }
        if (f.sink == null) f.sink = { got -> handler.post { val n = lens; if (n != null && facesOn(n) && n.key !in camFinds) { val a = n.active
            useFaces(n, got.map { q -> val hw = (q.half * a.width()).toInt(); val cx = (q.x * a.width()).toInt(); val cy = (q.y * a.height()).toInt(); android.graphics.Rect(cx - hw, cy - hw, cx + hw, cy + hw) }) } } }
    }
    /** Takes the faces from a camera result, if this lens reports any. */
    private fun readFaces(ln: Lens, r: CaptureResult) {
        if (!facesOn(ln)) return
        val a = ln.active; val f = r.get(CaptureResult.STATISTICS_FACES)?.filter { it.score >= 30 && !it.bounds.isEmpty } ?: return
        if (f.isEmpty()) { if (ln.key in camFinds && now0() - faceT > 400) useFaces(ln, emptyList()); return }
        if (camFinds.add(ln.key)) analyzer.faces.sink = null
        // Large, sure and near the middle wins; the face already in focus gets a bonus, so it doesn't jump between two people.
        val old = faceArea?.firstOrNull()?.rect
        useFaces(ln, f.sortedByDescending { val b = it.bounds; val d = Math.hypot((b.exactCenterX() / a.width() - 0.5), (b.exactCenterY() / a.height() - 0.5))
            b.width().toDouble() * (0.5 + it.score / 200.0) * (1.2 - d) * (if (old != null && android.graphics.Rect.intersects(old, b)) 1.4 else 1.0) }.map { it.bounds })
    }
    /** Shows the faces (the main one first) and focuses on the main one. */
    private fun useFaces(ln: Lens, f: List<android.graphics.Rect>) {
        val a = ln.active; val now = now0(); val old = faceArea?.firstOrNull()?.rect
        if (f.isNotEmpty() || facesShown) { facesShown = f.isNotEmpty()
            val out = f.map { b -> val (x0, y0) = toView(ln, b.left / a.width().toFloat(), b.top / a.height().toFloat()); val (x1, y1) = toView(ln, b.right / a.width().toFloat(), b.bottom / a.height().toFloat())
                android.graphics.RectF(minOf(x0, x1), minOf(y0, y1), maxOf(x0, x1), maxOf(y0, y1)) }
            post { l.onFaces(out) } }
        // The focus area follows, but only for real movement: every new area can start the focus again.
        val b = f.firstOrNull()?.let { android.graphics.Rect(it).apply { if (!intersect(0, 0, a.width(), a.height())) setEmpty() } }?.takeIf { !it.isEmpty }
        val new = if (b == null) (if (now - faceT > 1000) null else faceArea) else {
            faceT = now; val o = old
            if (o != null && abs(o.centerX() - b.centerX()) < b.width() * 0.25f && abs(o.centerY() - b.centerY()) < b.height() * 0.25f && abs(o.width() - b.width()) < b.width() * 0.4f) faceArea
            else arrayOf(MeteringRectangle(b.left, b.top, b.width(), b.height(), MeteringRectangle.METERING_WEIGHT_MAX - 1)) }
        if (new !== faceArea) { faceArea = new; updatePreviewInternal(); kickAf() }
    }

    /** A metering or focus area around a place, [frac] of the frame wide. */
    private fun rectAt(ln: Lens, sx: Float, sy: Float, frac: Float): MeteringRectangle {
        val a = ln.active
        val hw = (a.width() * frac / 2).toInt(); val hh = (a.height() * frac / 2).toInt()
        val cx = (sx * a.width()).toInt(); val cy = (sy * a.height()).toInt()
        val x0 = (cx - hw).coerceIn(0, a.width() - 2 * hw); val y0 = (cy - hh).coerceIn(0, a.height() - 2 * hh)
        return MeteringRectangle(x0, y0, 2 * hw, 2 * hh, MeteringRectangle.METERING_WEIGHT_MAX - 1)
    }

    /** Areas for metering: none (matrix), a soft middle, or one spot. */
    private fun aeRegions(ln: Lens): Array<MeteringRectangle>? = when (metering) {
        1 -> arrayOf(rectAt(ln, 0.5f, 0.5f, 0.4f))
        2 -> { val p = spot ?: (0.5f to 0.5f); arrayOf(rectAt(ln, p.first, p.second, 0.06f)) }
        else -> null          // matrix; face priority leaves the weighting of the face to the camera
    }

    /** AF-S / AF-C tap: a precise spot (small box); AF-T a larger zone that copes with movement. */
    private fun areaSize() = if (focusMode == 0 || focusMode == 1) 0.06f else 0.16f
    /** AF-C with no point: a center box, or nothing (= the camera decides over the whole frame / faces). */
    private fun defaultRegions(ln: Lens): Array<MeteringRectangle>? =
        if (focusArea == 0) arrayOf(rectAt(ln, 0.5f, 0.5f, 0.2f)) else if (facesOn(ln)) faceArea else null

    /**
     * Focus (and spot metering) at a point. trigger = a deliberate tap: in AF-C it fires a one-shot focus
     * straight away, then hands back to continuous AF once locked. Tracking updates move the area silently.
     */
    fun tapFocus(nx: Float, ny: Float, trigger: Boolean = true) = handler.post {
        val ln = lens ?: return@post; val s = session ?: return@post
        val p = toSensor(ln, nx, ny)
        if (spotLinked) spot = p
        regions = arrayOf(rectAt(ln, p.first, p.second, areaSize()))
        afLocked = false
        try {
            val fast = trigger && focusMode == 0 && CONTROL_AF_MODE_AUTO in ln.afModes
            if (trigger && !manualFocus) { afTapT = System.currentTimeMillis(); afScanned = false }
            if (fast) tapBoostUntil = System.currentTimeMillis() + 1500
            val b = previewBuilder() ?: return@post
            s.setRepeatingRequest(b.build(), previewCb, handler); watchFaces(); watchSpot()
            if (!trigger && spotAf(ln)) { kickAf(); return@post }
            if ((focusMode == 1 || fast) && CONTROL_AF_MODE_AUTO in ln.afModes) {
                b.put(CaptureRequest.CONTROL_AF_TRIGGER, CONTROL_AF_TRIGGER_START)
                s.capture(b.build(), null, handler)
            }
        } catch (e: Exception) { Log.w(TAG, "tap", e) }
    }

    /** Wide area: let the camera choose (whole frame, faces first when enabled). */
    fun clearFocusArea() = handler.post { regions = null; tapBoostUntil = 0; updatePreviewInternal() }

    /** Daylight reference for manual white balance (camera gains + color matrix under the D55 preset). */
    fun calibrateWb() = handler.post {
        if (dayGains != null || calibrating) { updatePreviewInternal(); return@post }
        calibrating = true
        updatePreviewInternal()
        handler.postDelayed({
            dayGains = lastGains ?: RggbChannelVector(2f, 1f, 1f, 1.6f)
            dayTransform = lastTransform
            calibrating = false
            if (dayTransform == null) post { l.onMessage("This lens doesn't allow manual white balance.") }
            updatePreviewInternal()
        }, 700)
    }

    /** Colour of light with this temperature, as linear RGB. */
    private fun srgbOfKelvin(k: Int): FloatArray {
        // Tanner Helland's blackbody approximation, linearised.
        val t = k / 100.0
        val r = if (t <= 66) 255.0 else 329.698727446 * Math.pow(t - 60, -0.1332047592)
        val g = if (t <= 66) 99.4708025861 * Math.log(t) - 161.1195681661 else 288.1221695283 * Math.pow(t - 60, -0.0755148492)
        val b = if (t >= 66) 255.0 else if (t <= 19) 0.0 else 138.5177312231 * Math.log(t - 10) - 305.0447927307
        fun lin(v: Double): Float { val x = (v.coerceIn(1.0, 255.0)) / 255.0; return Math.pow(x, 2.2).toFloat() }
        return floatArrayOf(lin(r), lin(g), lin(b))
    }

    /** Red, green and blue amplification for the chosen kelvin and tint, relative to daylight. */
    private fun manualGains(day: RggbChannelVector): RggbChannelVector {
        val ref = srgbOfKelvin(5500); val cur = srgbOfKelvin(wbKelvin)
        val rr = (cur[1] / cur[0]) / (ref[1] / ref[0])
        val bb = (cur[1] / cur[2]) / (ref[1] / ref[2])
        val g = Math.pow(2.0, -wbTint / 100.0 * 0.5).toFloat()
        return RggbChannelVector(day.red * rr, day.greenEven * g, day.greenOdd * g, day.blue * bb)
    }

    /** Separate spot-metering point (when not linked to focus). */
    fun setExposurePoint(nx: Float, ny: Float) = handler.post {
        val ln = lens ?: return@post
        spot = toSensor(ln, nx, ny)
        updatePreviewInternal()
    }

    /** Forgets point, lock and tracking. */
    fun resetFocus() = handler.post {
        regions = null; if (spotLinked) spot = null; afLocked = false
        val s = session ?: return@post
        try {
            previewBuilder()?.let { b ->
                b.put(CaptureRequest.CONTROL_AF_TRIGGER, CONTROL_AF_TRIGGER_CANCEL)
                s.capture(b.build(), null, handler)
            }
        } catch (_: Exception) {}
        updatePreviewInternal()
    }

    // ---------------- capture ----------------

    /** A photo whose RAW, JPG and result haven't all arrived yet. */
    private class Pending(val meta: ShotMeta, val spec: ShotSpec, val needRaw: Boolean, val needJpeg: Boolean) {
        var raw: Image? = null; var jpeg: Image? = null; var result: TotalCaptureResult? = null
        /** RAW taken from the running preview (no shutter delay): only the JPG is still to come. */
        var early: Pair<Image, TotalCaptureResult>? = null
        fun close() { raw?.close(); jpeg?.close(); early?.first?.close() }
    }

    private val pending = LinkedHashMap<Long, Pending>()
    private val orphans = ArrayList<Pair<Boolean, Image>>()
    private var seq: List<ShotSpec>? = null
    private var seqIdx = 0
    private var seqMeta: ShotMeta? = null
    private var cancelReq = false
    @Volatile var busy = false; private set
    /** Running a burst: frames are copied to memory at sensor speed and written by several threads. */
    private var burst = false
    private var burstNs = 0L
    private var burstJpeg = false
    /** Photos of a burst still waiting to be written. */
    val burstWaiting: Int get() = pendingSaves.get()

    /**
     * Shoots until cancel(), [fps] photos a second (0 = as fast as this lens can). [rawOnly] leaves the JPG out, which
     * is faster on most phones; the gallery picture is then made from the RAW data.
     */
    fun captureBurst(spec: ShotSpec, meta: ShotMeta, fps: Int, rawOnly: Boolean) = handler.post {
        val ln = lens
        if (session == null || ln == null || busy) { post { l.onSequenceDone() }; return@post }
        burstJpeg = rawReader == null || !rawOnly
        val min = if (burstJpeg) stillMinFrame else rawMinFrame
        burstNs = max(if (fps > 0) 1_000_000_000L / fps else 0L, max(min, 1_000_000L)); burst = true
        rawReader?.let { r -> burstPool?.takeIf { pendingSaves.get() == 0 }?.let { it.close(); burstPool = null }
            if (burstPool == null) burstPool = FramePool(FramePool.budget(ctx, r.width.toLong() * r.height * 2)) }
        capture(List(9999) { i -> ShotSpec(spec.expNs, spec.iso, null, String.format(Locale.US, "_B%03d", i + 1)) }, meta)
    }

    /** Takes these exposures one after the other; with a merge in [meta] the frames go there. */
    fun capture(specs: List<ShotSpec>, meta: ShotMeta) = handler.post {
        if (session == null || specs.isEmpty()) { post { l.onSequenceDone() }; return@post }
        val ln = lens
        if (specs.size == 1 && meta.merge == null && !busy && (focusMode != 1 || afLocked)) instantFrame(specs[0])?.let { f ->
            // The photo is already there. RAW+JPG: the JPG follows with the next frame.
            post { l.onExposureStarted(0L) }
            if (!meta.format.jpeg) {
                val p = Pending(meta, specs[0], needRaw = true, needJpeg = false); p.raw = f.first; p.result = f.second
                hand(p); post { l.onSequenceDone() }; return@post
            }
            early = f
        }
        seq = specs; seqIdx = 0; seqMeta = meta; busy = true; cancelReq = false
        if (ln != null && instantOn(ln)) { updatePreviewInternal(); dropRing() }
        if (focusMode == 1 && !afLocked && ln != null && CONTROL_AF_MODE_AUTO in ln.afModes && specs.first().focusD == null) {
            // AF-S: focus first, then shoot once locked (or after 1.2 s).
            try {
                previewBuilder()?.let { b -> b.put(CaptureRequest.CONTROL_AF_TRIGGER, CONTROL_AF_TRIGGER_START); session?.capture(b.build(), null, handler) }
            } catch (_: Exception) {}
            val start = System.currentTimeMillis()
            val wait = object : Runnable { override fun run() {
                if (afLocked || System.currentTimeMillis() - start > 700) startSequence() else handler.postDelayed(this, 25)
            } }
            handler.postDelayed(wait, 60)
        } else {
            // Focus bracket starting from where autofocus put the lens: the distance the camera reports in AF
            // doesn't land on the same spot when set by hand on this phone's tele lenses, so every frame is
            // focused in a closed loop (set → read back → correct) instead of trusting the number.
            closedLoopFocus = !manualFocus && ln != null && ln.canFocus && specs.first().focusD != null
            loopOffset = 0f
            startSequence()
        }
    }

    private var early: Pair<Image, TotalCaptureResult>? = null
    @Volatile private var closedLoopFocus = false
    private var loopOffset = 0f
    @Volatile private var lensMoving = false
    @Volatile private var resultCount = 0L

    /** Manual focus at [target] as reported by the camera; calls back with the correction to apply to commands. */
    private fun settleFocus(target: Float, ln: Lens, done: (Float) -> Unit) {
        var cmd = target + loopOffset; var round = 0
        val hi = max(ln.minFocus, target) * 2f
        val tol = max(0.015f, max(ln.minFocus, target) * 0.02f)
        fun step() {
            focusOverride = cmd; updatePreviewInternal()
            val since = resultCount; val t0 = System.currentTimeMillis()
            val wait = object : Runnable { override fun run() {
                if (cancelReq) { done(0f); return }
                val settled = resultCount - since >= 4 && !lensMoving
                if (!settled && System.currentTimeMillis() - t0 < 700) { handler.postDelayed(this, 25); return }
                val err = target - lastFocusD
                round++
                if (kotlin.math.abs(err) <= tol || round >= 5) {
                    Log.i(TAG, "focus settle: target $target cmd $cmd read $lastFocusD after $round")
                    lastSettle = "target ${"%.2f".format(target)} → lens ${"%.2f".format(lastFocusD)} (${round} steps)"
                    done(cmd - target); return }
                cmd = (cmd + err * 0.9f).coerceIn(0f, hi); step()
            } }
            handler.postDelayed(wait, 40)
        }
        step()
    }

    /** Stops a series after the present frame. */
    fun cancel() = handler.post { cancelReq = true }

    /** A series has ended: back to the normal preview. */
    private fun finishSeq() {
        val ms = seqMeta?.merge
        if (cancelReq && ms != null && ms.mode != MergeMode.MULTI) handler.postDelayed({ io.execute { ms.stop() } }, 600)
        seq = null; busy = false; burst = false; early?.first?.close(); early = null
        releaseFocus()
        if (focusOverride != null || awbLocked || lens?.let { instantOn(it) } == true) { focusOverride = null; awbLocked = false; updatePreviewInternal() }
        post { l.onSequenceDone() }
    }

    /** Takes the next exposure of a series, or waits when too many photos are still being written. */
    private fun next() {
        // Too many photos still being written: the next one waits a moment instead of running out of memory.
        if (!cancelReq && seq != null && seqIdx < seq!!.size && pendingSaves.get() >= (if (seqMeta?.merge?.keepFrames == false) 4 else saveMax)) { handler.postDelayed({ next() }, 40); return }
        val specs = seq ?: return
        if (cancelReq || seqIdx >= specs.size) { finishSeq(); return }
        // Merging: don't run ahead of the merge thread (keeps memory flat).
        val m = seqMeta?.merge
        if (m != null && m.backlog.get() >= 4) { handler.postDelayed({ next() }, 25); return }
        val sp = specs[seqIdx]
        val ln0 = lens
        if (sp.focusD != null && closedLoopFocus && ln0 != null) {
            settleFocus(sp.focusD, ln0) { off -> loopOffset = off; if (cancelReq) { finishSeq(); return@settleFocus }
                shoot(ShotSpec(sp.expNs, sp.iso, sp.focusD + off, sp.tag)) }
        } else if (sp.focusD != null) {
            focusOverride = sp.focusD
            updatePreviewInternal()
            handler.postDelayed({ shoot(sp) }, 350)
        } else shoot(sp)
    }

    /** Builds a still request. Merge bursts skip the JPEG after the first frame and keep the preview alive. */
    private fun stillRequest(sp: ShotSpec, meta: ShotMeta, withJpeg: Boolean, withPreview: Boolean, withRaw: Boolean = true, minNs: Long = 0L): CaptureRequest {
        val ln = lens!!
        val tmpl = if (ln.manual) CameraDevice.TEMPLATE_MANUAL else CameraDevice.TEMPLATE_STILL_CAPTURE
        val b = try { builder(tmpl) } catch (e: Exception) { builder(CameraDevice.TEMPLATE_STILL_CAPTURE) }
        val raw = rawReader; val jpg = jpegReader
        if (withRaw) raw?.let { b.addTarget(it.surface) }
        val jpgOn = (withJpeg || raw == null) && jpegActive
        if (jpgOn) jpg?.let { b.addTarget(it.surface) }
        if (withPreview) previewSurface?.let { b.addTarget(it) }
        b.put(CaptureRequest.CONTROL_MODE, CONTROL_MODE_AUTO)
        if (ln.manual) {
            b.put(CaptureRequest.CONTROL_AE_MODE, CONTROL_AE_MODE_OFF)
            val e = sp.expNs.coerceIn(ln.expMin, ln.expMax)
            b.put(CaptureRequest.SENSOR_EXPOSURE_TIME, e)
            b.put(CaptureRequest.SENSOR_SENSITIVITY, sp.iso.coerceIn(ln.isoMin, ln.isoMax))
            // Without the JPG the sensor may run faster; minNs sets the pace of a burst.
            b.put(CaptureRequest.SENSOR_FRAME_DURATION, max(max(e, minNs), if (jpgOn) stillMinFrame else rawMinFrame))
        } else {
            b.put(CaptureRequest.CONTROL_AE_MODE, CONTROL_AE_MODE_ON)
            b.put(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, evSteps.coerceIn(ln.aeCompMin, ln.aeCompMax))
        }
        b.commonFocus(ln, sp.focusD ?: focusOverride)
        b.commonColor(ln)
        b.put(CaptureRequest.JPEG_ORIENTATION, meta.jpegOrientation)
        b.put(CaptureRequest.JPEG_QUALITY, meta.jpegQuality.coerceIn(50, 100).toByte())
        meta.location?.let { b.put(CaptureRequest.JPEG_GPS_LOCATION, it) }
        val nr = when (jpegProc) { 0 -> NOISE_REDUCTION_MODE_OFF; 1 -> NOISE_REDUCTION_MODE_FAST; else -> NOISE_REDUCTION_MODE_HIGH_QUALITY }
        if (nr in ln.nrModes) b.put(CaptureRequest.NOISE_REDUCTION_MODE, nr)
        val edge = when (jpegProc) { 0 -> EDGE_MODE_OFF; 1 -> EDGE_MODE_FAST; else -> EDGE_MODE_HIGH_QUALITY }
        if (edge in ln.edgeModes) b.put(CaptureRequest.EDGE_MODE, edge)
        if (raw != null && STATISTICS_LENS_SHADING_MAP_MODE_ON in ln.shadingModes)
            b.put(CaptureRequest.STATISTICS_LENS_SHADING_MAP_MODE, STATISTICS_LENS_SHADING_MAP_MODE_ON)
        return b.build()
    }

    /** Collects the result of a photo. */
    private fun stillCallback(sp: ShotSpec, meta: ShotMeta, needRaw: Boolean, needJpeg: Boolean, sound: Boolean, done: () -> Unit) =
        object : CameraCaptureSession.CaptureCallback() {
            val frameTs = HashMap<Long, Long>()
            override fun onCaptureStarted(ss: CameraCaptureSession, r: CaptureRequest, ts: Long, frame: Long) {
                val p = Pending(meta, sp, needRaw, needJpeg)
                early?.let { p.early = it; early = null }
                pending[ts] = p; frameTs[frame] = ts
                val it = orphans.iterator()
                while (it.hasNext()) { val (isRaw, img) = it.next()
                    if (img.timestamp == ts) { if (isRaw) p.raw = img else p.jpeg = img; it.remove() } }
                if (sound) Sounds.shutter(soundStyle, sp.expNs)
                post { l.onExposureStarted(sp.expNs) }
            }
            override fun onCaptureCompleted(ss: CameraCaptureSession, r: CaptureRequest, result: TotalCaptureResult) {
                val ts = result.get(CaptureResult.SENSOR_TIMESTAMP) ?: frameTs[result.frameNumber]
                val p = pending[ts] ?: frameTs[result.frameNumber]?.let { pending[it] }
                if (p != null && ts != null) { p.result = result; tryComplete(ts, p) }
                done()
            }
            override fun onCaptureFailed(ss: CameraCaptureSession, r: CaptureRequest, f: CaptureFailure) {
                frameTs[f.frameNumber]?.let { ts -> pending.remove(ts)?.close() }
                if (meta.merge == null) post { l.onMessage("Capture failed (reason ${f.reason}).") }
                done()
            }
        }

    /** Sends one still request. */
    private fun shoot(sp: ShotSpec) {
        val s = session; val ln = lens; val meta = seqMeta
        if (s == null || ln == null || meta == null || device == null) { finishSeq(); return }
        try {
            val req = stillRequest(sp, meta, withJpeg = true, withPreview = false, withRaw = early == null)
            // Short exposures already clicked on press; long ones open/close with the real exposure.
            val sound = sp.expNs >= 250_000_000L || seqIdx > 0
            s.capture(req, stillCallback(sp, meta, rawReader != null && early == null, jpegReader != null && jpegActive, sound) { seqIdx++; next() }, handler)
        } catch (e: Exception) {
            Crash.note("shoot", e)
            post { l.onMessage("Capture error: ${e.message}") }
            finishSeq()
        }
    }

    // ---------------- fast pipelined capture: merges and bursts ----------------

    private var fastSubmitted = 0
    private var fastInflight = 0
    /** Frames queued ahead. Fewer when they are long, so stopping doesn't take many seconds. */
    private fun depth(sp: ShotSpec) = if (sp.expNs >= 400_000_000L) 3 else 6

    /**
     * Keeps several frames queued, so the sensor runs back to back without a gap between exposures. Merges take a JPG
     * with the first frame only; bursts take it with every frame if it was asked for.
     */
    private fun pumpFast() {
        val specs = seq ?: return; val meta = seqMeta ?: return; val ms = meta.merge
        val s = session
        if (s == null || device == null) { finishSeq(); return }
        val pool = burstPool
        // Room for one more? Merges: buffers not yet merged. Bursts: copies not yet written (JPG bursts sit in the app's own memory).
        fun room() = if (ms != null) ms.canAccept(fastInflight) else if (rawReader != null && pool != null) pool.used + fastInflight < pool.max else pendingSaves.get() + fastInflight < 40
        try {
            while (!cancelReq && fastSubmitted < specs.size && fastInflight < depth(specs[fastSubmitted]) && room()) {
                val i = fastSubmitted++
                fastInflight++
                val sp = specs[i]
                val jpg = (if (ms != null) i == 0 else burstJpeg) && jpegReader != null && jpegActive
                s.capture(stillRequest(sp, meta, withJpeg = jpg, withPreview = true, minNs = if (ms == null) burstNs else 0L),
                    stillCallback(sp, meta, rawReader != null, jpg, sound = false) {
                        fastInflight--
                        pumpFast()
                    }, handler)
            }
        } catch (e: Exception) {
            Crash.note("burst", e); post { l.onMessage("Capture error: ${e.message}") }; cancelReq = true
        }
        if ((cancelReq || fastSubmitted >= specs.size) && fastInflight == 0) finishSeq()
        else if (fastInflight == 0 && !cancelReq) handler.postDelayed({ pumpFast() }, 15)   // waiting for memory
    }

    /** Merge sequences: white balance held for every frame (exposure is already fixed per ShotSpec). */
    private var awbLocked = false

    /** Starts a series. For a merge, focus and white balance are held, so all frames match. */
    private fun startSequence() {
        val specs = seq ?: return
        val m = seqMeta?.merge
        if (m != null) {
            // Lock everything at the first frame so the frames match: focus at its current distance, AWB held.
            val ln = lens
            awbLocked = true
            if (ln != null && ln.canFocus && !manualFocus && heldAf == null && specs.all { it.focusD == null }) { holdFocus(ln) { startSequence() }; return }
        }
        if (burst || m != null && specs.size > 1 && specs.all { it.focusD == null }) { fastSubmitted = 0; fastInflight = 0; pumpFast() }
        else next()
    }

    /**
     * Takes new frames from a reader. A reader lends out only a few frames at a time and throws when all are out (crash
     * reported on 0.65): then frames nobody asked for are given back first; otherwise the new one simply waits its turn.
     */
    private fun drain(r: ImageReader, isRaw: Boolean) {
        if (r !== (if (isRaw) rawReader else jpegReader)) return            // the camera was closed meanwhile
        while (true) {
            val img = try { r.acquireNextImage() } catch (e: IllegalStateException) {
                val old = orphans.firstOrNull { it.first == isRaw }
                if (old != null) { orphans.remove(old); old.second.close(); continue }
                handler.postDelayed({ drain(r, isRaw) }, 40); return
            } ?: return
            onImage(img, isRaw)
        }
    }

    /** A RAW or JPG has arrived: finds the photo it belongs to by its time stamp. */
    private fun onImage(img: Image, isRaw: Boolean) {
        var p = pending[img.timestamp]
        var key = img.timestamp
        if (p == null) {
            // Fallback when timestamps differ (e.g. physical streams): oldest pending shot missing this type.
            // (Frames of the running preview come in between when RAW frames are kept ready: those are never older than the shot.)
            val e = pending.entries.firstOrNull { img.timestamp > it.key - 20_000_000L && (if (isRaw) it.value.needRaw && it.value.raw == null else it.value.needJpeg && it.value.jpeg == null) && it.value.result != null }
            if (e != null) { p = e.value; key = e.key }
        }
        if (p == null && isRaw && !busy && lens?.let { instantOn(it) } == true) { ring.addLast(img); while (ring.size > 3) ring.removeFirst().close(); return }
        if (p == null) { orphans.add(isRaw to img); while (orphans.count { it.first == isRaw } > 3) orphans.first { it.first == isRaw }.let { orphans.remove(it); it.second.close() }; return }
        if (isRaw) p.raw = img else p.jpeg = img
        tryComplete(key, p)
    }

    /** Saves the photo as soon as all its parts are there. */
    private fun tryComplete(ts: Long, p: Pending) {
        if (p.result == null) return
        if (p.needRaw && p.raw == null) orphans.firstOrNull { it.first }?.let { orphans.remove(it); p.raw = it.second }
        if (p.needJpeg && p.jpeg == null) orphans.firstOrNull { !it.first }?.let { orphans.remove(it); p.jpeg = it.second }
        if (p.needRaw && p.raw == null) return
        if (p.needJpeg && p.jpeg == null) return
        pending.remove(ts)
        hand(p)
    }

    /** What is needed to write a photo, no longer tied to the camera's own few buffers when it comes from a burst. */
    private class Shot(val meta: ShotMeta, val spec: ShotSpec, val raw: RawPx?, val rawResult: TotalCaptureResult, val jpeg: ByteArray?, val burst: Boolean)

    /** The JPEG bytes of a camera image. */
    private fun bytesOf(img: Image): ByteArray { val bb = img.planes[0].buffer; return ByteArray(bb.remaining()).also { bb.get(it) } }

    /** Passes a complete photo on to be written. */
    private fun hand(p: Pending) {
        pendingSaves.incrementAndGet()
        val pool = burstPool
        if (burst && p.meta.merge == null) {
            try {
                val j = p.jpeg?.let { bytesOf(it) }; p.jpeg?.close(); p.jpeg = null
                val raw = p.raw?.let { img -> val src = RawPx.of(img); val slot = pool?.poll(src.w * src.h * 2)
                    // No copy possible: write from the camera's own buffer; the burst slows down until that is done.
                    if (slot == null) src else { FramePool.copy(src, slot.buf); src.free(); RawPx(src.w, src.h, src.w * 2, slot.buf) { pool.give(slot) } } }
                p.raw = null
                val shot = Shot(p.meta, p.spec, raw, p.result!!, j, true)
                burstIo.execute { try { save(shot) } finally { pendingSaves.decrementAndGet() } }
            } catch (t: Throwable) { p.close(); pendingSaves.decrementAndGet(); Crash.note("burst frame", t) }
            return
        }
        // The camera's own buffers go back at once: writing a file takes a second or more, and there are only nine of them.
        val e = p.early; var raw: RawPx? = null; var j: ByteArray? = null
        try {
            j = p.jpeg?.let { bytesOf(it) }; p.jpeg?.close(); p.jpeg = null
            raw = (e?.first ?: p.raw)?.let { RawPx.of(it) }
            val ms = p.meta.merge
            raw?.takeIf { ms == null || ms.keepFrames }?.let { src ->
                val sp = savePool ?: FramePool(saveRoom(src)).also { savePool = it }
                sp.poll(src.w * src.h * 2)?.let { slot -> FramePool.copy(src, slot.buf); src.free(); raw = RawPx(src.w, src.h, src.w * 2, slot.buf) { sp.give(slot) } } }
        } catch (t: Throwable) { Crash.note("frame", t) }
        val px = raw; val jp = j
        io.execute { try { save(Shot(p.meta, p.spec, px, e?.second ?: p.result!!, jp, false)) } finally {
            if (pendingSaves.decrementAndGet() == 0) handler.post { if (pendingSaves.get() == 0) { savePool?.close(); savePool = null } } } }
    }
    /** Copies of photos waiting to be written; given back when all are saved. */
    private var savePool: FramePool? = null
    private var saveMax = 6
    /** Gives the frame back to the pool after saving. */
    private fun saveRoom(p: RawPx) = FramePool.budget(ctx, p.w.toLong() * p.h * 2).coerceAtMost(24).also { saveMax = it }

    /** Self-test: when set, files go here instead of the gallery. */
    @Volatile var testSink: ((name: String, bytes: ByteArray, len: Int) -> Unit)? = null

    /** Real file sizes seen this session: mime → (bytes per megapixel). Used for the "shots left" estimate. */
    val bytesPerMp = java.util.concurrent.ConcurrentHashMap<String, Float>()

    /** Writes a file and remembers its size, for the count of photos left. */
    private fun store(name: String, mime: String, len: Int, put: (java.io.OutputStream) -> Unit): String {
        testSink?.let { t -> val b = java.io.ByteArrayOutputStream(len); put(b); t(name, b.toByteArray(), len); return "test://$name" }
        lens?.megapixels?.takeIf { it > 0f && !name.contains("_PREV") }?.let { mp -> bytesPerMp[mime] = len / mp }
        return storage.write(name, mime, put).toString()
    }

    /** Latitude, longitude and height for the file, if geotagging is on. */
    private fun gpsOf(meta: ShotMeta): DoubleArray? = meta.location?.let { doubleArrayOf(it.latitude, it.longitude, if (it.hasAltitude()) it.altitude else Double.NaN) }

    /** Whether this photo is cropped, and to which shape. */
    private fun cropInfo(meta: ShotMeta): Pair<Boolean, Float> {
        val ln = meta.lens
        val ratio = meta.ratio.value
        val native = ln.active.width().toFloat() / ln.active.height()
        val ratioUsed = if (meta.cropOn) ratio else native
        return ((meta.cropOn && abs(ratio - native) > 0.02f) || meta.zoom > 1.01f) to ratioUsed
    }

    /** Lightroom settings for the file: crop and look, both changeable there. The sensor picture itself stays whole. */
    private fun xmpOf(meta: ShotMeta, w: Int, h: Int): String? {
        val (doCrop, ratioUsed) = cropInfo(meta)
        if (!doCrop && meta.look.isNone && meta.fx == null) return null
        val (ox, oy) = Crop.turn(meta.cropX, meta.cropY, 360 - when (meta.exifOrientation) { 6 -> 90; 3 -> 180; 8 -> 270; else -> 0 })   // upright photo → sensor
        return DngXmp.build(w, h, ratioUsed, meta.zoom, doCrop, meta.look, ox, oy, meta.fx)
    }
    /** Writes a finished DNG; returns its address. */
    private fun writeDng(base: String, f: DngWriter.File) = store("$base.dng", "image/x-adobe-dng", f.len) { f.writeTo(it) }

    /** The photo's look or LUT baked into a JPEG. */
    private fun coloured(j: ByteArray, meta: ShotMeta): ByteArray = runCatching {
        if (!meta.coloured) return j
        val (crop, ratio) = cropInfo(meta); val tag = jpegTag(j)
        val out = FilmFx.jpeg(j, meta.jpegQuality, meta.lut ?: meta.look.takeIf { !it.isNone }?.cube, meta.fx, tag, if (crop) { w, h -> cropInJpeg(w, h, tag, ratio, meta.zoom, meta.cropX, meta.cropY) } else null)
        if (out === j) j else JpegCrop.keepExif(ctx, j, out)
    }.getOrDefault(j)

    /** The gallery entry of a finished photo. */
    private fun entryOf(meta: ShotMeta, jpg: String?, dng: String?, base: String, info: String, prev: String?, original: ByteArray?): GalleryEntry {
        val (doCrop, ratio) = cropInfo(meta)
        return GalleryEntry(System.currentTimeMillis(), jpg, dng, base, info, prev,
            if (testSink == null) original?.let { Previews.saveOriginal(ctx, base, it) } else null, doCrop, ratio, meta.zoom,
            if (meta.look.isNone || meta.lut != null) "" else meta.look.name, meta.lut?.name ?: "", meta.cropX, meta.cropY, meta.fx?.toString() ?: "")
    }

    /** Writes DNG and JPG of one photo. */
    private fun save(p: Shot) {
        val meta = p.meta; val ln = meta.lens; val result = p.rawResult
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())
        val base = "${meta.prefix}_$stamp${p.spec.tag}"
        var dngUri: String? = null; var jpgUri: String? = null
        val (doCrop, ratioUsed) = cropInfo(meta)
        try {
            var original = p.jpeg
            // Colour look: baked into the JPEG (and so the previews); the DNG gets it as Lightroom settings instead.
            var cameraJpeg = original?.let { coloured(it, meta) }
            p.raw?.let { img ->
                val r: CaptureResult = ln.physicalId?.let { physical(result, it) } ?: result
                val logical = if (ln.physicalId != null) runCatching { manager.getCameraCharacteristics(ln.openId) }.getOrNull() else null
                val prm = DngWriter.paramsFor(img.w, img.h, ln.chars, logical, r, meta.exifOrientation, ln.eq)
                    .copy(zoom = meta.zoom, artist = meta.artist, copyright = meta.copyright, gps = gpsOf(meta))
                meta.merge?.let { ms ->
                    // (bracketing merges keep the single frames too: falls through to the normal save below)
                    if (cameraJpeg != null) ms.lastJpeg = cameraJpeg
                    ms.add(img, prm, if (ms.received == 0) original else null, p.spec.expNs)
                    if (!ms.keepFrames) return
                }
                if (rawReadout && !p.burst) runCatching { rawStats(img, prm) }
                if (original == null) {
                    // No JPG with this photo: the gallery picture is made from the RAW data.
                    val bb = img.buf.duplicate().order(java.nio.ByteOrder.LITTLE_ENDIAN)
                    val px = RawLook.render({ y, row -> val q = bb.duplicate().order(java.nio.ByteOrder.LITTLE_ENDIAN); q.position(y * img.stride); q.asShortBuffer().get(row, 0, img.w) }, img.w, img.h, prm, 0.8, true)
                    original = PreviewImages.fromArgb(px, meta.exifOrientation).second; cameraJpeg = coloured(original!!, meta)
                }
                val prev = cameraJpeg?.let { PreviewImages.forDng(it, meta.exifOrientation, if (prefs.bigPreview && !p.burst) PreviewImages.FULL else PreviewImages.SMALL) }
                val out = DngWriter.write(img.buf, img.stride, prm.copy(preview = prev?.first, previewW = prev?.second ?: 0, previewH = prev?.third ?: 0, xmp = xmpOf(meta, img.w, img.h)), meta.packed && !p.burst)
                dngUri = writeDng(base, out)
            }
            var prevUri: String? = null
            cameraJpeg?.let { raw ->
                var bytes = raw
                if (doCrop) bytes = JpegCrop.crop(ctx, bytes, ratioUsed, meta.zoom, meta.jpegQuality, meta.cropX, meta.cropY)
                if (p.jpeg != null && meta.format.jpeg || dngUri == null) {
                    bytes = JpegMeta.tag(ctx, bytes, meta.artist, meta.copyright)
                    jpgUri = store("$base.jpg", "image/jpeg", bytes.size) { it.write(bytes) }
                } else prevUri = if (testSink != null) null else Previews.save(ctx, base, bytes)
            }
            val info = "${fmtShutter(p.spec.expNs)} · ISO ${p.spec.iso} · " + (if (meta.zoom > 1.01f) "${(ln.eq * meta.zoom).roundToInt()}mm crop" else ln.label) + (if (p.spec.tag.isNotEmpty()) " · ${p.spec.tag.trim('_')}" else "")
            val entry = entryOf(meta, jpgUri, dngUri, base, info, prevUri,
                // Not needed when the saved JPG is the camera's own; too slow to keep for every burst photo.
                original?.takeIf { !p.burst && (jpgUri == null || doCrop || meta.coloured) })
            if (testSink == null) GalleryStore.add(ctx, entry)
            post { l.onSaved(entry) }
        } catch (e: Exception) {
            Crash.note("save", e)
            post { l.onMessage("Save failed: ${e.message}") }
        } finally { p.raw?.free() }
    }

    /** Hooks a merge session up so its result is written like any other shot. */
    fun attach(ms: MergeSession, meta: ShotMeta, label: String, onProgress: (Int, Int) -> Unit) {
        // Memory for frames waiting to be merged (kept outside the Java heap).
        ms.maxQueue = FramePool.budget(ctx, rawReader?.let { it.width.toLong() * it.height * 2 } ?: 25_000_000L)
        ms.onProgress = { d, t -> post { onProgress(d, t) } }
        ms.onError = { t -> Crash.note("merge", t); post { l.onMessage(if (Crash.outOfMemory(t)) Crash.RAM else "Merge failed: ${t.message}") } }
        ms.onFinished = { prm, reader, firstJpeg, argb ->
            try {
                val stamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())
                val base = "${meta.prefix}_${stamp}_$label"
                // Low noise and night: the gallery shows the merged photo itself, developed at full size. The camera's JPEG is only its first
                // frame, with that frame's blur and noise; it stands in when memory is short, and for DETAIL, which is too big to develop here.
                val merged = if (ms.mode == MergeMode.CLEAN || ms.mode == MergeMode.NIGHT) try { Develop.jpeg(ctx, RawFile.of(prm, reader, 0.8), meta.jpegQuality) }
                    catch (t: Throwable) { Crash.note("merge preview", t); null } else null
                val pic = merged ?: firstJpeg.takeIf { ms.mode == MergeMode.DETAIL || prm.baselineExposure < 0.3 && (ms.mode == MergeMode.CLEAN || ms.mode == MergeMode.NIGHT) }
                var dngPrev: Triple<ByteArray, Int, Int>? = null; var galleryJpeg: ByteArray? = null
                if (pic != null) { dngPrev = PreviewImages.forDng(coloured(pic, meta), meta.exifOrientation, if (prefs.bigPreview) PreviewImages.FULL else PreviewImages.SMALL); galleryJpeg = pic }
                else if (argb != null) { val (d, g) = PreviewImages.fromArgb(argb, meta.exifOrientation); dngPrev = if (!meta.coloured) d else PreviewImages.forDng(coloured(g, meta), meta.exifOrientation, if (prefs.bigPreview) PreviewImages.FULL else PreviewImages.SMALL); galleryJpeg = g }
                val out = DngWriter.encode(prm.copy(preview = dngPrev?.first, previewW = dngPrev?.second ?: 0, previewH = dngPrev?.third ?: 0, xmp = xmpOf(meta, prm.w, prm.h)), meta.packed, reader)
                val dngUri = writeDng(base, out)
                val prevUri = if (testSink != null) null else galleryJpeg?.let { g ->
                    val (doCrop, ratio) = cropInfo(meta)
                    var j = coloured(g, meta); if (doCrop) j = JpegCrop.crop(ctx, j, ratio, meta.zoom, meta.jpegQuality, meta.cropX, meta.cropY)
                    Previews.save(ctx, base, j) }
                val info = "${ms.mode.label} · ${ms.total} frames · ${prm.expS?.let { fmtShutter((it * 1e9).toLong()) } ?: ""} · ISO ${prm.iso}"
                val entry = entryOf(meta, null, dngUri, base, info, prevUri, galleryJpeg)
                if (testSink == null) GalleryStore.add(ctx, entry)
                post { l.onSaved(entry); l.onMessage("${ms.mode.label} saved") }
            } catch (e: Exception) {
                Crash.note("merge save", e); post { l.onMessage(if (Crash.outOfMemory(e)) Crash.RAM else "Merge save failed: ${e.message}") }
            }
        }
    }

    /** Runs something on the main thread. */
    private fun post(r: () -> Unit) { main.post(r) }

    companion object {
        const val TAG = "PhotoCam"
        /** Copy of [switchTimes] for the capability report, which runs without a camera. */
        @Volatile var lastTimes: List<String> = emptyList()
        /** Longest exposure offered: anything past the lens limit is built by adding frames. */
        const val MAX_STACK_NS = 30_000_000_000L
    }
}
