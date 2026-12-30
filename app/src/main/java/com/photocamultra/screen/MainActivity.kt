package com.photocamultra

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.PointF
import android.graphics.SurfaceTexture
import android.graphics.Typeface
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.camera2.CameraMetadata
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.*
import android.widget.*
import java.util.Locale
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The camera screen. One large class, in this order (search for the "// ----" headings):
 *   lifecycle · UI (buildUi) · wheels · info and status line · listener (answers from the camera) · tutorial · shooting ·
 *   burst · location · quick settings of the drive modes (buildModePanel) · Clean Merge exposures (startPick) ·
 *   focus square and tracking · exposure circle · focus zoom · merges (runMerge) · trigger · timelapse and
 *   its video · focus bracket · controls · lenses and pinch zoom · menus · filters and effects · presets · reset ·
 *   sleep and battery saving · keys.
 *
 * It decides *what* to shoot and hands ready exposures (ShotSpec) to CameraController, which decides *how*.
 * Settings live in Prefs and are read again in onResume (loadPrefsIntoUi), so other screens only write Prefs.
 * More: docs/ARCHITECTURE.md
 */
class MainActivity : Activity(), CameraController.Listener {
    companion object {
        /** Total times offered for night photos, in seconds. */
        val NIGHT_SEC = listOf(2, 5, 10, 15, 30, 60, 120, 240)
        /** ND TOTAL wheel stops, in ms (0 = use ND stops instead). */
        val ND_TOTALS = listOf(0, 125, 250, 500, 1000, 2000, 4000, 8000, 15000, 30000, 60000, 120000, 180000, 300000, 600000, 900000, 1200000, 1800000)
        const val FRAME_NS = 41_700_000L
        /** Merging takes ~0.05–0.1 s per frame, so a long ND gets about this many frames per second. */
        const val MERGE_NS = 70_000_000L
        fun ndLabel(ms: Int): String = when {
            ms < 1000 -> "1/${(1000.0 / ms).roundToInt()}"
            ms < 60000 -> "${ms / 1000}s"
            else -> "${ms / 60000}m"
        }
    }

    private lateinit var prefs: Prefs
    private lateinit var cam: CameraController
    private val main = Handler(Looper.getMainLooper())

    private var lenses: List<Lens> = emptyList()
    private var findingLenses = false
    private var lensIdx = 0
    private var resumed = false
    private var openedFormat: Format? = null

    private lateinit var previewFrame: FrameLayout
    private lateinit var texture: GlPreview
    private var previewSt: SurfaceTexture? = null
    private lateinit var wbPanel: LinearLayout
    private lateinit var wbPad: WbPadView
    private lateinit var wbLabel: TextView
    private lateinit var mtrBtn: TextView
    private lateinit var flashView: View
    private lateinit var topBar: LinearLayout
    private lateinit var topBox: LinearLayout
    private lateinit var modePanel: HorizontalScrollView
    private lateinit var modeRow: LinearLayout
    private lateinit var presetBtn: View
    private lateinit var sleepView: SleepView
    private var sleeping = false
    private var seqTotal = 0
    private var seqDone = 0
    private var longExp = false
    private lateinit var overlay: OverlayView
    private lateinit var info: TextView
    private lateinit var center: TextView
    private lateinit var modeBtn: TextView; private lateinit var driveBtn: TextView; private lateinit var timerBtn: TextView
    private lateinit var fmtBtn: TextView; private lateinit var ratioBtn: TextView
    private lateinit var afBtn: TextView; private lateinit var zebBtn: TextView; private lateinit var fcBtn: TextView
    private lateinit var pkBtn: TextView; private lateinit var histBtn: TextView; private lateinit var gridBtn: TextView; private lateinit var wbBtn: TextView
    private lateinit var wheelBox: LinearLayout
    private lateinit var shutter: ShutterButton
    private lateinit var thumb: ImageView
    private lateinit var lensStrip: LensScroller
    private lateinit var flipBtn: FlipButton
    private var stripIdx: List<Int> = emptyList()
    private val lastIdxByFacing = HashMap<Int, Int>()

    private lateinit var isoWheel: WheelView; private lateinit var expWheel: WheelView
    private lateinit var evWheel: WheelView; private lateinit var focusWheel: WheelView
    private lateinit var ndWheel: WheelView
    private var bottomBox: LinearLayout? = null
    private lateinit var lookBtn: LookButton; private lateinit var resetBtn: ResetButton
    private lateinit var filterStrip: FilterStrip; private lateinit var ecoBtn: EcoButton; private lateinit var dotBtn: DotButton
    private lateinit var focusMap: FocusMap
    private lateinit var assistBtn: View
    private var themeAtCreate = 0
    private var cornerAtCreate = 1f
    private var wheelsForNd: Boolean? = null
    private var isoValues = listOf(100); private var expValues = listOf(8_000_000L)
    private var evThirdValues = listOf(0); private var focusValues = listOf(0f)

    private var meterEv = 0f
    private var lastAf = 0
    private var deviceOrientation = 0
    private var orientationListener: OrientationEventListener? = null
    private var sensorManager: SensorManager? = null
    private var gx = 0f; private var gy = 9.8f

    // sequences
    private var seqRunning = false
    private var intervalRunning = false
    private var intervalCount = 0
    private var intervalTotal = 0
    private var intervalStart = 0L
    private var countdown: Runnable? = null
    private var exposureTicker: Runnable? = null

    // ---------------- lifecycle ----------------

    override fun onCreate(b: Bundle?) {
        ecoAsked = b != null                     // turning the screen or changing the style is no new start
        super.onCreate(b)
        Theme.load(this); themeAtCreate = Theme.accent; cornerAtCreate = Theme.corner
        Crash.install(this)
        if (Crash.file(this).exists()) { startActivity(Intent(this, CrashActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); finish(); return }
        Prefs(this).unstash()          // a tour was interrupted
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        prefs = Prefs(this)
        cam = CameraController(this, prefs, this)
        buildUi()
        cam.analyzer.sink = { _, hist, ev -> main.post { if (pickHi == null && !seqRunning && now() - pickEnd > 900) lastHist = hist; meterEv = ev; if (cam.mode == ExpMode.M) refreshInfo()
            if (prefs.drive == Drive.CLEAN && prefs.drHiEv == MergePlan.AUTO) refreshDrNote() } }
        texture.onTextureReady = { st -> previewSt = st; if (openedFormat != null) { cam.close(); openedFormat = null }; maybeOpen() }

        orientationListener = object : OrientationEventListener(this) {
            override fun onOrientationChanged(o: Int) {
                if (o == ORIENTATION_UNKNOWN) return
                // Hysteresis: only switch when clearly past the 45° line, so it doesn't flicker.
                val near = ((o + 45) / 90 * 90) % 360
                val diff = abs(((o - deviceOrientation + 540) % 360) - 180)
                if (near != deviceOrientation && diff > 60) { deviceOrientation = near; main.post { applyUiRotation() } }
            }
        }
        sensorManager = getSystemService(SensorManager::class.java)

        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(arrayOf(Manifest.permission.CAMERA), 1)

        Cleanup.schedule(this)
        findLenses()
    }
    /**
     * Asks the phone for its cameras, in the background. Only once the camera is allowed: without the permission Android leaves out some facts
     * (how close a lens focuses, among others), and every lens would pass for fixed focus until the next start.
     */
    private fun findLenses() {
        if (findingLenses || lenses.isNotEmpty() || checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) return
        findingLenses = true
        Thread {
            var ls = Lenses.enumerate(cam.manager, getSharedPreferences("lenses", MODE_PRIVATE))
            // Right after "Allow" the facts may still be the reduced ones: if nothing can focus, one more look a moment later.
            if (ls.none { it.canFocus }) { Thread.sleep(800); ls = Lenses.enumerate(cam.manager, getSharedPreferences("lenses", MODE_PRIVATE)) }
            main.post {
                findingLenses = false
                lenses = ls.filter { it.facing != CameraMetadata.LENS_FACING_EXTERNAL }
                lensIdx = max(0, lenses.indexOfFirst { it.key == prefs.lensKey }.takeIf { it >= 0 }
                    ?: lenses.indexOfFirst { it.facing == CameraMetadata.LENS_FACING_BACK && it.eq in 20f..30f }.takeIf { it >= 0 }
                    ?: lenses.indexOfFirst { it.facing == CameraMetadata.LENS_FACING_BACK && it.listed })
                if (lenses.isEmpty()) problem.error("No camera found", "The phone doesn't hand over any camera. Another app may be blocking it, or camera access is switched off for the whole phone.", "Try again") { problem.loading("Looking for cameras"); findLenses() } else { problem.hide(); maybeOpen() }
            }
            // Colour tables of all films, ready before the filter strip is opened.
            Look.values().forEach { if (!it.isNone) it.table }
        }.start()
    }

    override fun onResume() {
        super.onResume()
        Theme.load(this); if (Theme.accent != themeAtCreate || Theme.corner != cornerAtCreate) { recreate(); return }
        resumed = true
        texture.onResume()
        idlePaused = false; pausedView?.visibility = View.GONE; window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        loadPrefsIntoUi(); applyEco()
        main.removeCallbacks(statusTick); main.post(statusTick)
        orientationListener?.enable()
        listenLevel()
        startLocation()
        findLenses()                   // allowed just now, in the dialog or in the phone's settings
        maybeOpen()
        Thread { val n = runCatching { Cleanup.sweep(this) }.getOrDefault(0); main.post { refreshThumb() } }.start()
    }

    override fun onPause() {
        super.onPause()
        endPick(); closeFilters(); main.removeCallbacks(idleRunnable)
        resumed = false
        main.removeCallbacks(statusTick)
        cancelAll()
        orientationListener?.disable()
        stopLocation()
        sensorManager?.unregisterListener(levelListener)
        pinching = false; pinchMm = 0f; cam.close(); openedFormat = null
        texture.onPause()
        seqRunning = false; shutter.busy = false
    }

    override fun onRequestPermissionsResult(code: Int, p: Array<out String>, r: IntArray) {
        if (r.firstOrNull() == PackageManager.PERMISSION_GRANTED) { problem.hide(); findLenses(); maybeOpen() }
        else askCamera()
    }
    /** Over the preview when there can't be any: no permission or no camera. */
    private lateinit var problem: ScreenState
    /** Says that the camera may not be used and leads to where that can be changed. */
    private fun askCamera() = problem.error("The camera is off for this app", "Without this permission there is no picture. Photos stay on your phone.", "Allow camera") {
        // After a second "no" Android doesn't ask any more; then only the phone's settings help.
        if (shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)) requestPermissions(arrayOf(Manifest.permission.CAMERA), 1)
        else runCatching { startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", packageName, null))) } }

    /** Opens the chosen lens once permission, preview surface and activity are all ready; does nothing otherwise. */
    private fun maybeOpen() {
        val st = previewSt
        if (!resumed || idlePaused || lenses.isEmpty() || st == null || openedFormat != null) return
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) return
        problem.hide(); val ln = lenses[lensIdx]
        val aspect = ln.active.width().toFloat() / ln.active.height()
        fitPreview(aspect)
        setupWheels(ln)
        updateLensStrip()
        overlay.nativeAspect = aspect
        // Stabilisation off: some lenses only allow it when they are opened on their own.
        cam.open(if (prefs.ois) ln else ln.steady ?: ln, st, prefs.format)
        openedFormat = prefs.format
        prefs.lensKey = ln.key
    }


    /**
     * Preview as wide as the screen, or narrower on short screens (16:9 phones, foldables, tablets), so the buttons,
     * wheels and shutter below it always fit.
     */
    private fun fitPreview(aspect: Float) {
        val root = previewFrame.parent as? View
        val sw = root?.width?.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels
        val sh = root?.height?.takeIf { it > 0 } ?: resources.displayMetrics.heightPixels
        var controls = dp(84f + 30f + 2 * 36f)          // shutter row, bottom gap, two wheels
        bottomBox?.let { b -> for (i in 0..1) controls += b.getChildAt(i).height.takeIf { it > 0 }?.toFloat() ?: dp(38f) }
        val h = (sw * aspect).coerceAtMost(max(sh - controls, sh * 0.4f))
        val lp = previewFrame.layoutParams as LinearLayout.LayoutParams
        val nw = (h / aspect).roundToInt(); val nh = h.roundToInt()
        previewAspect = aspect
        val width = if (abs(nw - sw) <= 2) -1 else nw
        if (overlay.layoutParams.width == width && lp.height == nh) return
        lp.height = nh; previewFrame.layoutParams = lp
        // Only the picture gets narrower; the bars over it keep the whole screen width.
        for (v in listOf<View>(texture, ghost, overlay, flashView)) v.layoutParams = FrameLayout.LayoutParams(width, -1, Gravity.CENTER_HORIZONTAL)
    }
    private var previewAspect = 4f / 3f

    // ---------------- hiding the two button rows ----------------

    private lateinit var menuTab: MenuTab
    private var menuAnim: android.animation.ValueAnimator? = null
    /** Height one button row takes when shown. */
    private fun rowHeight(v: View): Int { v.measure(View.MeasureSpec.makeMeasureSpec((v.parent as View).width, View.MeasureSpec.EXACTLY), View.MeasureSpec.UNSPECIFIED); return v.measuredHeight }

    /** Shows or hides the two button rows. [animated]: they fold away while the wheels grow into their place. */
    private fun applyMenu(animated: Boolean = false) {
        val hide = prefs.menuHidden; val b = bottomBox ?: return; val rows = listOf(b.getChildAt(0), b.getChildAt(1))
        fun done() {
            rows.forEach { it.visibility = if (hide) View.GONE else View.VISIBLE; it.alpha = 1f; it.layoutParams.height = ViewGroup.LayoutParams.WRAP_CONTENT }; b.requestLayout()
            menuTab.closed = hide; menuTab.turn = if (hide) 1f else 0f
            lenses.getOrNull(lensIdx)?.let { l -> b.post { layoutWheels(l, force = true) } }
        }
        placeMenuTab(); val from = menuTab.turn; val to = if (hide) 1f else 0f; menuAnim?.cancel(); menuAnim = null
        if (!animated || b.width == 0) { done(); return }
        rows.forEach { it.visibility = View.VISIBLE; it.layoutParams.height = ViewGroup.LayoutParams.WRAP_CONTENT }
        val full = rows.map { rowHeight(it) }; val n = wheelBox.childCount.coerceAtLeast(1)
        var rest = b.height; for (k in 2 until b.childCount) { val c = b.getChildAt(k); if (c !== wheelBox && c.tag != "flex" && c.visibility != View.GONE) rest -= c.height }
        fun wheel(hidden: Boolean) = ((rest - (if (hidden) 0 else full.sum())) / n).coerceIn(dp(32f).toInt(), dp(if (hidden) 88f else 58f).toInt())
        val w0 = wheel(false); val w1 = wheel(true)
        menuAnim = android.animation.ValueAnimator.ofFloat(from, to).apply {
            duration = 240; interpolator = android.view.animation.DecelerateInterpolator(1.7f); var stopped = false
            addUpdateListener { val t = it.animatedValue as Float
                rows.forEachIndexed { k, r -> r.layoutParams.height = (full[k] * (1 - t)).roundToInt(); r.alpha = (1 - t * 1.5f).coerceIn(0f, 1f) }
                for (k in 0 until wheelBox.childCount) wheelBox.getChildAt(k).layoutParams.height = (w0 + (w1 - w0) * t).roundToInt()
                menuTab.turn = t; b.requestLayout() }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationCancel(a: android.animation.Animator) { stopped = true }
                override fun onAnimationEnd(a: android.animation.Animator) { if (!stopped) done() } })
            start() }
    }
    /** A small tab standing out above the black area, the same whether the buttons are shown or hidden. */
    private fun placeMenuTab() { menuTab.translationY = previewFrame.bottom - dp(MenuTab.OUT); info.setPadding(0, 0, 0, dp(15f).toInt()) }

    // ---------------- UI ----------------

    /** A text button in the style of the camera screen. */
    private fun tv(text: String, size: Float = 13f, onClick: (() -> Unit)? = null): TextView = TextView(this).apply {
        this.text = text; textSize = size; setTextColor(Color.WHITE); gravity = Gravity.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        val p = dp(8f).toInt(); setPadding(p, p, p, p)
        if (onClick != null) { setOnClickListener { onClick() }; isClickable = true; isFocusable = true; foreground = Skin(context, Variant.ICON) }
        squishy()
    }

    /** Views side by side with equal width. */
    private fun row(vararg v: View): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        v.forEach { addView(it, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)) }
    }

    /** Builds the whole camera screen in code: preview, overlay, bars, button rows, wheels, shutter row. */
    private fun buildUi() {
        flipBtn = FlipButton(this).apply { setOnClickListener { flip() }; setOnLongClickListener { pickLens(); true } }
        lensStrip = LensScroller(this).apply {
            onSelect = { i -> stripItems.getOrNull(i)?.let { pickStripItem(it) } }
            // Crops of the current lens apply instantly while scrolling; other lenses open when the strip stops.
            onScrub = { i -> stripItems.getOrNull(i)?.let { item ->
                main.removeCallbacks(pendingLens)
                if (item.lens == lensIdx) setZoom(item.zoom, snap = false, fromStrip = true)
                else {
                    // Another physical lens: switch as soon as the strip rests on it for a moment.
                    pendingLens = Runnable { if (stripItems.getOrNull(lensStrip.index) === item) openLens(item.lens, item.zoom) }
                    main.postDelayed(pendingLens, 140)
                }
            } }
        }
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.BLACK) }

        modeBtn = tv("P", 15f) { pickMode() }
        driveBtn = tv("Single", 12.5f) { pickDrive() }
        // Hold a moment, then slide along the long side of the phone to change; a normal tap still opens the list.
        holdScrub(modeBtn, { ExpMode.values().map { it.label } }, { prefs.mode.ordinal }) { setExpMode(ExpMode.values()[it]); tellMode() }
        holdScrub(driveBtn, { Drive.values().map { it.label } }, { prefs.drive.ordinal }) { setDrive(Drive.values()[it]) }
        timerBtn = tv("⏱ off", 12.5f) { pickTimer() }
        fmtBtn = tv("RAW+JPG", 12.5f) { pickFormat() }
        ratioBtn = tv("4:3", 12.5f) { pickRatio() }
        ratioBtn.setOnLongClickListener { toggleCrop(); true }
        presetBtn = PresetIcon(this).apply { minimumHeight = dp(Tok.TOUCH).toInt(); setOnClickListener { pickPreset() } }
        val setBtn = tv("⚙", 18f) { startActivity(Intent(this, SettingsActivity::class.java)) }.apply { tag = "settings"; contentDescription = "Settings"; minHeight = dp(Tok.TOUCH).toInt() }
        topBar = row(modeBtn, driveBtn, timerBtn, fmtBtn, ratioBtn, presetBtn, setBtn).apply {
            // One line each, shrinking to fit narrow phones.
            for (b in listOf(modeBtn, driveBtn, timerBtn, fmtBtn, ratioBtn)) {
                val s = (b.textSize / resources.displayMetrics.scaledDensity).roundToInt()
                b.maxLines = 1; b.setPadding(dp(5f).toInt(), 0, dp(5f).toInt(), 0)
                b.layoutParams = LinearLayout.LayoutParams(0, dp(Tok.TOUCH).toInt(), 1f)
                b.setAutoSizeTextTypeUniformWithConfiguration(7, s, 1, android.util.TypedValue.COMPLEX_UNIT_SP)
            }
            // A thin line between all buttons.
            for (i in childCount - 1 downTo 1) addView(View(this@MainActivity).apply {
                background = android.graphics.drawable.GradientDrawable().apply { setColor(0x80FFFFFF.toInt()); cornerRadius = dp(1f) } }, i, LinearLayout.LayoutParams(dp(1.5f).toInt().coerceAtLeast(1), dp(13f).toInt()))
            background = android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0xB0000000.toInt(), 0x00000000))
            setPadding(0, 0, 0, dp(6f).toInt())
        }

        previewFrame = FrameLayout(this)
        texture = GlPreview(this)
        overlay = OverlayView(this)
        info = TextView(this).apply {
            setTextColor(Color.WHITE); textSize = Tok.LABEL; setShadowLayer(4f, 0f, 0f, Color.BLACK)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL); fontFeatureSettings = "tnum"
            gravity = Gravity.CENTER; setPadding(0, 0, 0, dp(6f).toInt())
            maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
            setAutoSizeTextTypeUniformWithConfiguration(9, 13, 1, android.util.TypedValue.COMPLEX_UNIT_SP)
        }
        center = TextView(this).apply { setTextColor(Color.WHITE); textSize = Tok.SUBTITLE; setShadowLayer(8f, 0f, 0f, Color.BLACK); gravity = Gravity.CENTER }
        previewFrame.addView(texture, FrameLayout.LayoutParams(-1, -1))
        ghost = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP; alpha = 0.4f; visibility = View.GONE }
        previewFrame.addView(ghost, FrameLayout.LayoutParams(-1, -1))
        previewFrame.addView(overlay, FrameLayout.LayoutParams(-1, -1))
        flashView = View(this).apply { setBackgroundColor(Color.BLACK); alpha = 0f; isClickable = false }
        previewFrame.addView(flashView, FrameLayout.LayoutParams(-1, -1))
        previewFrame.addView(center, FrameLayout.LayoutParams(-1, -1))
        problem = ScreenState(this); previewFrame.addView(problem, FrameLayout.LayoutParams(-1, -1))
        previewFrame.addView(info, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        modeRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8f).toInt(), dp(2f).toInt(), dp(8f).toInt(), dp(6f).toInt()) }
        modePanel = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; visibility = View.GONE; addView(modeRow) }
        topBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; addView(topBar); addView(modePanel) }
        previewFrame.addView(topBox, FrameLayout.LayoutParams(-1, -2, Gravity.TOP))
        previewFrame.addView(lensStrip, FrameLayout.LayoutParams(-1, dp(52f).toInt(), Gravity.BOTTOM).apply { bottomMargin = dp(30f).toInt() })
        lookBtn = LookButton(this).apply { setOnClickListener { pickLook() }; active = !prefs.look.isNone }
        // Hold and slide up the long side: filters change live; back on the button = the one you had.
        var fs = listOf<FilterChoice>()
        holdScrub(lookBtn, { closeFilters(); fs = filterChoices(); fs.map { it.name } }, { fs.indexOfFirst { it.inUse() }.coerceAtLeast(0) }, up = true, live = { useFilter(fs[it]) }, split = true) { toast(fs[it].about) }
        // Bottom-right corner of the preview, level with the lens strip (whose numbers fade before reaching it).
        previewFrame.addView(lookBtn, FrameLayout.LayoutParams(dp(Tok.TOUCH).toInt(), dp(Tok.TOUCH).toInt(), Gravity.BOTTOM or Gravity.END).apply {
            bottomMargin = dp(33f).toInt(); rightMargin = dp(8f).toInt() })
        lensStrip.rightReserve = dp(62f)
        // Bottom-left: back to the default setup; hold to undo that.
        resetBtn = ResetButton(this).apply {
            contentDescription = "Reset camera settings"
            setOnClickListener { resetSetup() }; setOnLongClickListener { undoReset(); true } }
        previewFrame.addView(resetBtn, FrameLayout.LayoutParams(dp(Tok.TOUCH).toInt(), dp(Tok.TOUCH).toInt(), Gravity.BOTTOM or Gravity.START).apply {
            bottomMargin = dp(32f).toInt(); leftMargin = dp(5f).toInt() })
        lensStrip.leftReserve = dp(54f)
        filterStrip = FilterStrip(this).apply { visibility = View.GONE }
        previewFrame.addView(filterStrip, FrameLayout.LayoutParams(-1, dp(72f).toInt(), Gravity.BOTTOM).apply { bottomMargin = dp(30f + 52f + 6f).toInt() })
        focusMap = FocusMap(this).apply { visibility = View.GONE }
        previewFrame.addView(focusMap, FrameLayout.LayoutParams(dp(78f).toInt(), dp(104f).toInt()))
        // Top right, only while battery saving is on: tap to turn it off.
        ecoBtn = EcoButton(this).apply { visibility = View.GONE; setOnClickListener { prefs.eco = false; applyEco(); toast("Battery saving is off") } }
        previewFrame.addView(ecoBtn, FrameLayout.LayoutParams(dp(Tok.TOUCH).toInt(), dp(Tok.TOUCH).toInt(), Gravity.TOP or Gravity.END))
        overlay.onFocusShown = { if (::afBtn.isInitialized && ::dotBtn.isInitialized) nameAf() }
        // Same place, in AF-C Wide: AF points on / off. Never both: battery saving switches the points off.
        dotBtn = DotButton(this).apply { visibility = View.GONE; setOnClickListener { prefs.afDots = !prefs.afDots; nameAf(); toast(if (prefs.afDots) "AF points on" else "AF points off") } }
        previewFrame.addView(dotBtn, FrameLayout.LayoutParams(dp(Tok.TOUCH).toInt(), dp(Tok.TOUCH).toInt(), Gravity.TOP or Gravity.END))
        topBox.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ -> overlay.topInset = v.height.toFloat(); overlay.invalidate()
            val lp = ecoBtn.layoutParams as FrameLayout.LayoutParams; val t = v.height - dp(6f).toInt()
            if (lp.topMargin != t) { lp.topMargin = t; ecoBtn.post { ecoBtn.layoutParams = lp; dotBtn.layoutParams = (dotBtn.layoutParams as FrameLayout.LayoutParams).apply { topMargin = t } } } }
        wbPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; visibility = View.GONE
            val pad = dp(10f).toInt(); setPadding(pad, pad, pad, pad)
            background = android.graphics.drawable.GradientDrawable().apply { setColor(0xCC000000.toInt()); cornerRadius = Theme.r(dp(16f)) }
        }
        val padSize = dp(240f).toInt()
        val presets = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        AWB_MODES.chunked(3).forEach { rowModes ->
            val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            rowModes.forEach { (mode, name) -> r.addView(tv(name, 13f) { setWbPreset(mode); toast(when (name) { "AWB" -> "Auto white balance: the phone keeps white neutral"; "Day" -> "White balance for sunlight"; "Cloud" -> "White balance for cloudy sky: a bit warmer"; "Shade" -> "White balance for shade: warmer"; "Tung" -> "White balance for warm bulbs: cooler"; else -> "White balance for fluorescent tubes" }) }.apply { setPadding(0, dp(6f).toInt(), 0, dp(6f).toInt()) },
                LinearLayout.LayoutParams(0, -2, 1f)) }
            presets.addView(r, LinearLayout.LayoutParams(padSize, -2))
        }
        wbLabel = TextView(this).apply { setTextColor(Color.WHITE); textSize = Tok.LABEL; gravity = Gravity.CENTER; setPadding(0, dp(4f).toInt(), 0, dp(6f).toInt()) }
        wbPad = WbPadView(this).apply { onChange = { k, t -> prefs.wbKelvin = k; prefs.wbTint = t; setWbManual() } }
        wbPanel.addView(presets)
        wbPanel.addView(wbLabel)
        wbPanel.addView(wbPad, LinearLayout.LayoutParams(padSize, padSize))
        previewFrame.addView(wbPanel, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = dp(34f).toInt() })
        root.addView(previewFrame, LinearLayout.LayoutParams(-1, (resources.displayMetrics.widthPixels * 4f / 3f).toInt()))

        // Button rows stay right under the preview; wheels follow; the shutter row stays at the bottom.
        val bottom = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.TOP }
        bottomBox = bottom
        bottom.addOnLayoutChangeListener { _, _, t, _, b, _, ot, _, ob -> if (b - t != ob - ot) lenses.getOrNull(lensIdx)?.let { main.post { layoutWheels(it, force = true) } } }
        afBtn = tv("AF-C", 13f) { pickFocus() }
        mtrBtn = tv("Meter Matrix", 13f) { pickMetering() }
        zebBtn = tv("Zebra") { prefs.zebra = !prefs.zebra; applyAids(); if (prefs.zebra) toast(Help.ZEBRA) }
        fcBtn = tv("FC") { prefs.falseColor = !prefs.falseColor; applyAids(); if (prefs.falseColor) toast(Help.FC) }
        pkBtn = tv("Peak") { prefs.peaking = !prefs.peaking; applyAids(); if (prefs.peaking) toast(Help.PEAK) }
        histBtn = tv("Hist") { pickScope() }
        gridBtn = tv("Guide") { pickGuide() }
        wbBtn = tv("AWB") { toggleWbPanel() }
        gridBtn.text = "Guide"
        // As high as a finger needs, a little less on short phones, or no room would be left for the wheels.
        val aidH = dp(if (resources.configuration.screenHeightDp >= 780) Tok.TOUCH else 42f).toInt()
        listOf(afBtn, mtrBtn, zebBtn, fcBtn, pkBtn, histBtn, gridBtn, wbBtn).forEach {
            it.textSize = Tok.LABEL; it.maxLines = 1; it.setPadding(dp(2f).toInt(), 0, dp(2f).toInt(), 0); it.minHeight = aidH }
        bottom.addView(row(afBtn, mtrBtn, gridBtn, wbBtn))
        bottom.addView(row(zebBtn, fcBtn, pkBtn, histBtn))
        // Small gaps, so tinted buttons next to each other stay separate.
        for (b in listOf(afBtn, mtrBtn, gridBtn, wbBtn, zebBtn, fcBtn, pkBtn, histBtn)) (b.layoutParams as LinearLayout.LayoutParams).setMargins(dp(3f).toInt(), 0, dp(3f).toInt(), 0)

        wheelBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        isoWheel = WheelView(this).apply { title = "ISO" }
        expWheel = WheelView(this).apply { title = "SHUTTER" }
        evWheel = WheelView(this).apply { title = "EV" }
        focusWheel = WheelView(this).apply { title = "FOCUS"; majorEvery = 10 }
        ndWheel = WheelView(this).apply { title = "ND TOTAL"; majorEvery = 4
            labels = ND_TOTALS.map { if (it == 0) "stops" else ndLabel(it) }
            setIndex(ND_TOTALS.indexOf(prefs.ndTotalMs).coerceAtLeast(0))
            onChange = { i -> prefs.ndTotalMs = ND_TOTALS[i]; buildModePanel(); refreshInfo() } }
        isoWheel.onChange = { i -> prefs.iso = isoValues[i]; cam.userIso = isoValues[i]; cam.updatePreview(); refreshInfo() }
        expWheel.onChange = { i -> prefs.expNs = expValues[i]; cam.userExpNs = expValues[i]; cam.updatePreview(); refreshInfo() }
        evWheel.onChange = { i -> prefs.evThirds = evThirdValues[i]; applyEv(); refreshInfo() }
        focusWheel.onChange = { i -> prefs.focusD = focusValues[i]; cam.focusD = focusValues[i]; cam.updatePreview(); updateDof(); refreshFbNote() }
        focusWheel.onTouchState = { down -> if (prefs.mfMagnify) { if (down) magnify(true, auto = true) else main.postDelayed(magOff, 1300) } }
        bottom.addView(wheelBox, LinearLayout.LayoutParams(-1, -2))
        bottom.addView(View(this).apply { tag = "flex" }, LinearLayout.LayoutParams(-1, 0, 1f))

        thumb = ImageView(this).apply {
            contentDescription = "Gallery"
            scaleType = ImageView.ScaleType.CENTER_CROP; setBackgroundColor(0xFF222222.toInt())
            setOnClickListener { startActivity(Intent(this@MainActivity, GalleryActivity::class.java)) }
            clipToOutline = true
            outlineProvider = object : ViewOutlineProvider() { override fun getOutline(v: View, o: android.graphics.Outline) { o.setRoundRect(0, 0, v.width, v.height, Theme.r(dp(10f))) } }
            squishy()
        }
        shutter = ShutterButton(this).apply { onPress = { onShutter() }; onHold = { startBurst() }; onRelease = { stopBurst() } }
        val shutterRow = FrameLayout(this)
        val ts = dp(52f).toInt(); val ss = dp(78f).toInt()
        shutterRow.addView(thumb, FrameLayout.LayoutParams(ts, ts, Gravity.CENTER_VERTICAL or Gravity.START).apply { leftMargin = dp(28f).toInt() })
        shutterRow.addView(shutter, FrameLayout.LayoutParams(ss, ss, Gravity.CENTER))
        shutterRow.addView(flipBtn, FrameLayout.LayoutParams(ts, ts, Gravity.CENTER_VERTICAL or Gravity.END).apply { rightMargin = dp(28f).toInt() })
        // Zoom assist: hold to look closer (at the focus point), let go to return.
        assistBtn = AssistButton(this).apply {
            setOnTouchListener { v, e ->
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> { v.isPressed = true; v.buzz(HapticFeedbackConstants.CLOCK_TICK); magnify(true, auto = true) }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { v.isPressed = false; if (!magPinned) magnify(false) }
                }
                true
            }
        }
        shutterRow.addView(assistBtn, FrameLayout.LayoutParams(dp(58f).toInt(), dp(70f).toInt(), Gravity.CENTER_VERTICAL or Gravity.END).apply { rightMargin = dp(92f).toInt() })
        bottom.addView(shutterRow, LinearLayout.LayoutParams(-1, dp(84f).toInt()))
        // Keep the shutter clear of the bottom edge (system swipe-up gesture area).
        bottom.addView(View(this), LinearLayout.LayoutParams(-1, dp(30f).toInt()))
        root.addView(bottom, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        // Split screen, unfolding, first layout: fit again whenever the space changes.
        root.addOnLayoutChangeListener { _, l, t, r, b, ol, ot, or, ob -> if (r - l != or - ol || b - t != ob - ot) main.post { fitPreview(previewAspect) } }
        menuTab = MenuTab(this).apply { setOnClickListener { prefs.menuHidden = !prefs.menuHidden; applyMenu(true) }; squishy() }
        addContentView(menuTab, FrameLayout.LayoutParams(dp(46f).toInt(), dp(26f).toInt(), Gravity.TOP or Gravity.CENTER_HORIZONTAL))
        previewFrame.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> placeMenuTab() }
        applyMenu()
        sleepView = SleepView(this).apply { visibility = View.GONE; onWake = { wake(); armSleep() }; onTouched = { sleepLight(true) } }
        addContentView(sleepView, ViewGroup.LayoutParams(-1, -1))

        val gd = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent) = true
            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                if (wbPanel.visibility == View.VISIBLE) { wbPanel.visibility = View.GONE; return true }
                if (filterStrip.visibility == View.VISIBLE) { closeFilters(); return true }
                // Separate exposure point: in MF the tap moves it; otherwise taps focus and you drag the circle.
                if (overlay.magLabel != null) return true
                if (cam.manualFocus && separateSpot()) { placeExposure(e.x, e.y); return true }
                if (cam.manualFocus) return true
                placeFocus(e.x, e.y); return true
            }
            override fun onDoubleTap(e: MotionEvent): Boolean {
                // In manual focus, double-tap punches in to check focus at that spot (double-tap again to leave).
                if (cam.manualFocus) { magPinned = !magPinned; if (magPinned) { mfLook = PointF(e.x, e.y); lookAt(e.x, e.y); magnify(true) } else magnify(false); return true }
                perform(prefs.hotkey(Hotkey.DOUBLE_TAP)); return true
            }
            override fun onLongPress(e: MotionEvent) { longPress() }
            override fun onFling(a: MotionEvent?, e: MotionEvent, vx: Float, vy: Float): Boolean {
                val s = a ?: return false
                val dx = e.x - s.x; val dy = e.y - s.y
                val min = dp(70f)
                if (abs(dx) > abs(dy) && abs(dx) > min) perform(prefs.hotkey(if (dx < 0) Hotkey.SWIPE_LEFT else Hotkey.SWIPE_RIGHT))
                else if (abs(dy) > min) perform(prefs.hotkey(if (dy < 0) Hotkey.SWIPE_UP else Hotkey.SWIPE_DOWN))
                return true
            }
        })
        val sd = ScaleGestureDetector(this, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScaleBegin(d: ScaleGestureDetector): Boolean { pinchStart(); return true }
            override fun onScale(d: ScaleGestureDetector): Boolean { if (pinchMm > 0f) pinchTo(d.scaleFactor) else setZoom(overlay.zoom * d.scaleFactor, snap = false); return true }
            override fun onScaleEnd(d: ScaleGestureDetector) { if (pinchMm > 0f) pinchEnd() else setZoom(overlay.zoom, snap = true) }
        })
        overlay.setOnTouchListener { _, e ->
            if (dragFocus(e)) return@setOnTouchListener true
            sd.onTouchEvent(e)
            if (!sd.isInProgress && e.pointerCount == 1) gd.onTouchEvent(e)
            true
        }
    }

    /** Focus button text: in AF-C the area, or "Spot" while a point is set on the picture. */
    private fun nameAf() {
        afBtn.text = when (cam.focusMode) { 1 -> "AF-S"; 2 -> "MF"; 3 -> "AF-T"
            else -> "AF-C" + if (overlay.focusPoint != null) " Spot" else when (prefs.focusArea) { 0 -> " Center"; 2 -> " Face"; else -> " Wide" } }
        // AF points, and the button for them, only where they can be drawn: AF-C Wide without a point of your own and without focus zoom.
        val wide = cam.focusMode == 0 && prefs.focusArea == 1 && overlay.focusPoint == null && overlay.magLabel == null && !prefs.eco && cam.analysisRunning && lenses.getOrNull(lensIdx)?.canFocus != false
        val dots = wide && prefs.afDots
        dotBtn.on = prefs.afDots; dotBtn.visibility = if (wide) View.VISIBLE else View.GONE
        val room = if (wide || prefs.eco) dp(34f) else 0f; if (overlay.statusRight != room) { overlay.statusRight = room; overlay.invalidate() }
        if (!dots) { cam.analyzer.dotSink = null; overlay.afDots = null }
        else if (cam.analyzer.dotSink == null) cam.analyzer.dotSink = { p -> main.post { if (cam.analyzer.dotSink != null) overlay.afDots =
            FloatArray(p.size).also { o -> for (i in p.indices step 2) { val q = frameToView(p[i], p[i + 1]); o[i] = q.x; o[i + 1] = q.y } } } }
        markAf()
    }
    /** Focus button: tinted for everything but AF-C. */
    private fun markAf() = mark(afBtn, cam.focusMode != 0, lenses.getOrNull(lensIdx)?.canFocus != false)
    /** Shows a button as on (tinted, outlined), off or not available. */
    private fun mark(v: TextView, on: Boolean, enabled: Boolean = true) {
        v.setTextColor(if (!enabled) 0x55FFFFFF else if (on) Theme.accent else 0xFFFFFFFF.toInt())
        // "On" buttons also get a soft tinted backing, so state reads at a glance.
        v.isSelected = on && enabled; val gap = ((v.minHeight - dp(34f)) / 2).toInt().coerceAtLeast(0)
        v.background = if (on && enabled) android.graphics.drawable.InsetDrawable(android.graphics.drawable.GradientDrawable().apply {
            setColor(Theme.a(0x24)); cornerRadius = Theme.r(dp(12f)); setStroke(dp(1.3f).roundToInt().coerceAtLeast(1), Theme.a(0xD0)) }, 0, gap, 0, gap) else null
    }

    /** Copies the stored settings into the controller, wheels and buttons. Called at the start and after anything replaced the settings. */
    private fun loadPrefsIntoUi() {
        cam.mode = prefs.mode; cam.userIso = prefs.iso; cam.userExpNs = prefs.expNs
        cam.focusMode = prefs.focusMode; cam.focusD = prefs.focusD; cam.awbMode = prefs.awb
        cam.metering = prefs.metering; cam.spotLinked = prefs.spotLinked; cam.focusArea = prefs.focusArea; cam.facePriority = prefs.facePriority; cam.wbManual = prefs.wbManual; cam.wbKelvin = prefs.wbKelvin; cam.wbTint = prefs.wbTint
        if (prefs.wbManual) cam.calibrateWb()
        overlay.zoom = prefs.zoom
        applyCropStyle()
        cam.ois = prefs.ois; cam.jpegProc = prefs.jpegProc; cam.soundStyle = prefs.soundStyle; cam.rawReadout = prefs.rawReadout; cam.instant = prefs.instant
        listOf(isoWheel, expWheel, evWheel, focusWheel, ndWheel).forEach { it.haptics = prefs.haptics }
        Haptics.on = prefs.haptics; Sounds.enabled = prefs.soundOn; cam.analyzer.sticky = prefs.trackSticky
        if (lenses.isNotEmpty()) updateLensStrip()
        applyAids()
        updateTopBar()
        if (openedFormat != null && openedFormat != prefs.format) { cam.close(); openedFormat = null; maybeOpen() }
        else if (lenses.isEmpty() && checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) center.text = "" 
        else { lenses.getOrNull(lensIdx)?.let { setupWheels(it) }; cam.updatePreview() }
    }

    /** Texts of the top bar: mode, drive, timer, format, ratio. */
    private fun updateTopBar() {
        modeBtn.text = prefs.mode.label
        driveBtn.text = prefs.drive.label
        buildModePanel()
        lenses.getOrNull(lensIdx)?.let { layoutWheels(it) }
        timerBtn.text = if (prefs.timer == 0) "⏱ off" else "⏱ ${prefs.timer}s"
        mark(timerBtn, prefs.timer > 0)
        fmtBtn.text = prefs.format.label
        ratioBtn.text = prefs.ratio.label + if (prefs.cropOn) " ✂" else ""
        mark(ratioBtn, prefs.cropOn)
        overlay.ratio = prefs.ratio; overlay.clampCrop()
        wbBtn.text = if (prefs.wbManual) "${prefs.wbKelvin / 100 * 100}K" else AWB_MODES.firstOrNull { it.first == prefs.awb }?.second ?: "AWB"
        mark(wbBtn, prefs.wbManual || prefs.awb != CameraMetadata.CONTROL_AWB_MODE_AUTO)
        gridBtn.text = "Guide"
        mark(gridBtn, prefs.guide != Guide.NONE)
        updateZoomLabel()
    }

    /** Passes zebra, false colour, peaking, histogram, level and guides on to preview, overlay and analyzer. */
    private fun applyAids() {
        val a = cam.analyzer
        a.zebra = false; a.falseColor = false; a.peaking = false   // drawn on the GPU now
        texture.zebra = prefs.zebra
        val lut = prefs.activeLut.takeIf { it.isNotEmpty() }?.let { CubeLut.load(this, it) }
        if (lut == null && prefs.activeLut.isNotEmpty()) prefs.activeLut = ""
        texture.lut = lut ?: prefs.look.takeIf { !it.isNone }?.cube
        texture.fx = if (prefs.eco) null else FilmFx.of(prefs, if (lut != null) Look.NATURAL else prefs.look, shot = false); placeFx()
        if (::lookBtn.isInitialized) lookBtn.active = lut != null || !prefs.look.isNone
        texture.falseColor = prefs.falseColor
        texture.peaking = prefs.peaking
        texture.zebraLevel = (prefs.zebraPct / 100f).coerceIn(0.6f, 0.995f)
        texture.peakThreshold = when (prefs.peakSens) { 0 -> 0.30f; 1 -> 0.20f; else -> 0.12f }
        texture.peakColor = PEAK_COLORS.getOrElse(prefs.peakColor) { PEAK_COLORS[0] }.first
        overlay.showHist = prefs.histogram; histBtn.text = prefs.scope.short
        cam.analyzer.scope = prefs.scope; if (!prefs.histogram) { cam.analyzer.scopeSink = null; overlay.scope = null } else if (cam.analyzer.scopeSink == null) cam.analyzer.scopeSink = { p -> main.post { if (cam.analyzer.scopeSink != null) overlay.scope = p } }
        overlay.showLevel = prefs.level
        overlay.guide = prefs.guide; overlay.guideAlpha = (prefs.guideOpacity * 255 / 100)
        mark(zebBtn, prefs.zebra); mark(fcBtn, prefs.falseColor); mark(pkBtn, prefs.peaking); mark(histBtn, prefs.histogram)
        if (cam.manualFocus) overlay.focusPoint = null         // nothing to focus on: no box in MF
        nameAf()
        overlay.focusClearable = cam.focusMode == 0 || cam.focusMode == 3
        overlay.focusSmall = cam.focusMode == 0 || cam.focusMode == 1
        overlay.focusColored = cam.focusMode == 0 || cam.focusMode == 1
        overlay.centerHint = cam.focusMode == 0 && prefs.focusArea == 0
        mtrBtn.text = "Meter " + when (prefs.metering) { 1 -> "Center"; 2 -> "Spot"; else -> "Matrix" }; mark(mtrBtn, prefs.metering != 0)
        overlay.invalidate()
    }

    // ---------------- wheels ----------------

    private val SHUTTERS = doubleArrayOf(1.0 / 100000, 1.0 / 80000, 1.0 / 64000, 1.0 / 50000, 1.0 / 40000, 1.0 / 32000, 1.0 / 25000,
        1.0 / 20000, 1.0 / 16000, 1.0 / 12800, 1.0 / 10000, 1.0 / 8000, 1.0 / 6400, 1.0 / 5000, 1.0 / 4000, 1.0 / 3200, 1.0 / 2500,
        1.0 / 2000, 1.0 / 1600, 1.0 / 1250, 1.0 / 1000, 1.0 / 800, 1.0 / 640, 1.0 / 500, 1.0 / 400, 1.0 / 320, 1.0 / 250, 1.0 / 200,
        1.0 / 160, 1.0 / 125, 1.0 / 100, 1.0 / 80, 1.0 / 60, 1.0 / 50, 1.0 / 40, 1.0 / 30, 1.0 / 25, 1.0 / 20, 1.0 / 15, 1.0 / 13,
        1.0 / 10, 1.0 / 8, 1.0 / 6, 1.0 / 5, 1.0 / 4, 0.3, 0.4, 0.5, 0.6, 0.8, 1.0, 1.3, 1.6, 2.0, 2.5, 3.2, 4.0, 5.0, 6.0, 8.0,
        10.0, 13.0, 15.0, 20.0, 25.0, 30.0)
    private val ISOS = intArrayOf(25, 32, 40, 50, 64, 80, 100, 125, 160, 200, 250, 320, 400, 500, 640, 800, 1000, 1250, 1600,
        2000, 2500, 3200, 4000, 5000, 6400, 8000, 10000, 12800, 16000, 20000, 25600, 32000, 40000, 51200)

    /** Fills the wheels with the ISO, shutter and focus values this lens really has. */
    private fun setupWheels(ln: Lens) {
        val ex = SHUTTERS.map { (it * 1e9).toLong() }.filter { it in ln.expMin..ln.expMax }.toMutableList()
        if (ex.none { abs(it - ln.expMin) < ln.expMin / 20 }) ex.add(0, ln.expMin)
        if (ex.none { abs(it - ln.expMax) < ln.expMax / 20 }) ex.add(ln.expMax)
        // Past the lens limit the wheel keeps going to 30 s: those exposures are built by adding frames.
        if (ln.manual && ln.raw && prefs.drive != Drive.ND) SHUTTERS.map { (it * 1e9).toLong() }.filter { it > ln.expMax * 1.05 && it <= CameraController.MAX_STACK_NS }.forEach { ex.add(it) }
        expValues = ex.sorted()
        val iv = ISOS.filter { it in ln.isoMin..ln.isoMax }.toMutableList()
        if (ln.isoMin !in iv) iv.add(0, ln.isoMin)
        if (ln.isoMax !in iv) iv.add(ln.isoMax)
        isoValues = iv.sorted()
        val evMin = ceil(ln.aeCompMin * ln.aeCompStep * 3 - 0.01f).toInt().coerceAtLeast(-9)
        val evMax = (ln.aeCompMax * ln.aeCompStep * 3 + 0.01f).toInt().coerceAtMost(9)
        evThirdValues = if (evMax > evMin) (evMin..evMax).toList() else listOf(0)
        // If a focus route was found that reaches closer than the stated minimum, the wheel goes that far too.
        val maxF = max(ln.minFocus, closeReach)
        focusValues = if (ln.canFocus) List(101) { maxF * it / 100f } else listOf(0f)

        expWheel.labels = expValues.map { if (it > ln.expMax * 1.05) fmtShutter(it) + "ˢ" else fmtShutter(it) }
        expWheel.majorEvery = 3
        isoWheel.labels = isoValues.map { it.toString() }
        evWheel.labels = evThirdValues.map { evLabel(it) }
        evWheel.defaultIndex = evThirdValues.indexOf(0).takeIf { it >= 0 }      // double-tap: back to ±0
        focusWheel.labels = focusValues.map { d -> ln.distLabel(d, compact = true).replace(" ", "") }

        expWheel.setIndex(nearestL(expValues, prefs.expNs)); cam.userExpNs = expValues[expWheel.index]
        isoWheel.setIndex(nearestI(isoValues, prefs.iso)); cam.userIso = isoValues[isoWheel.index]
        evWheel.setIndex(evThirdValues.indexOf(prefs.evThirds.coerceIn(evThirdValues.first(), evThirdValues.last())).coerceAtLeast(0))
        focusWheel.setIndex(focusValues.indices.minByOrNull { abs(focusValues[it] - prefs.focusD) } ?: 0)
        cam.focusD = focusValues[focusWheel.index]
        if (!ln.canFocus) cam.manualFocus = false
        updateDof()
        applyEv()
        layoutWheels(ln)
    }

    /** Thirds of a stop as text: 2 → +0.7. */
    private fun evLabel(t: Int): String = if (t == 0) "±0" else String.format(Locale.US, "%+.1f", t / 3f)
    /** Position of the closest shutter time. */
    private fun nearestL(l: List<Long>, v: Long) = l.indices.minByOrNull { abs(Math.log(l[it].toDouble() / v)) } ?: 0
    /** Position of the closest ISO. */
    private fun nearestI(l: List<Int>, v: Int) = l.indices.minByOrNull { abs(l[it] - v) } ?: 0

    /** Exposure compensation from the wheel to the camera. */
    private fun applyEv() {
        val ln = lenses.getOrNull(lensIdx) ?: return
        cam.evSteps = ((prefs.evThirds / 3f) / ln.aeCompStep).roundToInt()
        cam.updatePreview()
    }

    /** Shows the wheels that fit the exposure mode: EV in P, shutter in S, ISO in ISO, both in M, plus focus in MF. */
    private fun layoutWheels(ln: Lens, force: Boolean = false) {
        // ND with a total time: the shutter wheel only offers single-frame times (it is the time per frame).
        val nd = prefs.drive == Drive.ND
        if (wheelsForNd != null && wheelsForNd != nd) { wheelsForNd = nd; setupWheels(ln); return }
        wheelsForNd = nd
        val list: MutableList<View> = when (prefs.mode) {
            ExpMode.P -> listOf(evWheel)
            ExpMode.S -> listOf(expWheel, evWheel)
            ExpMode.ISO -> listOf(isoWheel, evWheel)
            ExpMode.M -> listOf(isoWheel, expWheel)
        }.toMutableList<View>()
        if (cam.manualFocus && ln.canFocus) list.add(focusWheel)
        if (!ln.manual) { list.clear(); list.add(evWheel) }
        // ND drive: total time on its own wheel, above the exposure wheels (shutter there = time per frame).
        if (prefs.drive == Drive.ND && ln.raw) { list.add(0, ndWheel); ndWheel.setIndex(ND_TOTALS.indexOf(prefs.ndTotalMs).coerceAtLeast(0)) }
        if (pickHi != null) { list.clear(); list.add(pickWheel); list.add(pickRow) }
        // Fit the wheels in the space left under the preview, so the button rows never get pushed out.
        var h = dp(46f).toInt()
        bottomBox?.let { bb ->
            if (bb.height > 0) {
                var other = 0
                for (k in 0 until bb.childCount) { val c = bb.getChildAt(k); if (c !== wheelBox && c.tag != "flex" && c.visibility != View.GONE) other += c.height }
                if (list.isNotEmpty()) h = ((bb.height - other) / list.size).coerceIn(dp(32f).toInt(), dp(if (prefs.menuHidden) 88f else 58f).toInt())
            }
        }
        val now = (0 until wheelBox.childCount).map { wheelBox.getChildAt(it) }
        if (now != list || force || wheelBox.getChildAt(0)?.layoutParams?.height != h) {
            wheelBox.removeAllViews(); list.forEach { wheelBox.addView(it, LinearLayout.LayoutParams(-1, h)) } }
        afBtn.isEnabled = ln.canFocus; markAf()
    }

    // ---------------- info line ----------------

    /** The line above the buttons: mode, shutter, ISO, focal length, aperture. */
    private fun refreshInfo() {
        val ln = lenses.getOrNull(lensIdx) ?: return
        val (exp, iso, err) = cam.planned()
        val sb = StringBuilder()
        sb.append(prefs.mode.label).append("  ").append(fmtShutter(exp)).append("  ISO ").append(iso)
        if (prefs.mode != ExpMode.M) { if (prefs.evThirds != 0) sb.append("  ").append(evLabel(prefs.evThirds)) }
        else sb.append(String.format(Locale.US, "  meter %+.1f", meterEv))
        sb.append("  ").append(if (overlay.zoom > 1.01f && ln.eq > 0) "${(ln.eq * overlay.zoom).roundToInt()}mm crop" else ln.label)
        if (ln.aperture > 0) sb.append(String.format(Locale.US, " f/%.1f", ln.aperture))
        if (abs(err) > 0.33f) sb.append(String.format(Locale.US, "  ⚠ %+.1f EV (limit)", err))
        if (!ln.manual) sb.append("  auto only")
        if (prefs.drive == Drive.ND && prefs.ndTotalMs > 0) sb.append("  ×").append(String.format(Locale.US, "%,d", ndFrames(prefs.ndTotalMs, exp))).append(" = ").append(ndLabel(prefs.ndTotalMs))
        else if (exp > ln.expMax * 1.05) sb.append("  stacked ×${ceil(exp.toDouble() / ln.expMax).toInt()}")
        info.text = sb.toString(); if (Theme.uiRot % 180 != 0) infoTurned()
    }

    // ---------------- status: battery · free space · shots left · format ----------------

    private val statusTick = object : Runnable { override fun run() { updateStatus(); main.postDelayed(this, if (seqRunning || intervalRunning) 5_000 else 15_000) } }

    /** The line at the top of the picture: battery, free space, photos left, format. */
    private fun updateStatus() {
        Battery.sample(this, seqRunning || intervalRunning)
        val pct = Battery.pct; val charging = Battery.charging
        refreshBatteryNote()
        val free = runCatching { android.os.StatFs(android.os.Environment.getExternalStorageDirectory().path).availableBytes }.getOrDefault(-1L)
        val ln = lenses.getOrNull(lensIdx)
        val mp = ln?.megapixels?.takeIf { it > 0f } ?: 12f
        // Per-shot size: measured sizes from this session, otherwise typical sizes (16-bit DNG + preview, JPEG ~0.35 MB/MP).
        val dng = (cam.bytesPerMp["image/x-adobe-dng"] ?: 2.15e6f) * mp
        val jpg = (cam.bytesPerMp["image/jpeg"] ?: 0.38e6f) * mp
        val per = (if (prefs.format.raw && ln?.raw == true) dng else 0f) + (if (prefs.format.jpeg || ln?.raw != true) jpg else 0f)
        val shots = if (free > 0 && per > 0) (free / per).toLong() else -1L
        val sb = StringBuilder()
        if (pct >= 0) sb.append(pct).append("%").append(if (charging) "+" else "")
        if (free >= 0) sb.append("  ·  ").append(if (free >= 10e9) "${(free / 1e9).roundToInt()} GB" else String.format(Locale.US, "%.1f GB", free / 1e9))
        if (shots >= 0) sb.append("  ·  ").append(String.format(Locale.US, "%,d", shots)).append(" left")
        sb.append("  ·  ").append(if (ln?.raw == false && prefs.format.raw) "JPG (no RAW)" else prefs.format.label)
        overlay.statusText = sb.toString()
        overlay.statusWarn = (pct in 0..14 && !charging) || shots in 0..49
        overlay.invalidate()
    }

    // ---------------- listener ----------------

    override fun onCameraReady(lens: Lens, analysis: Boolean) {
        center.text = ""
        updateStatus()
        if (cam.focusMode == 3 && overlay.focusTracking) overlay.focusPoint?.let { main.postDelayed({ startTracking(it.x, it.y) }, 300) }
        turnFaces(); nameAf()                    // the new lens may have fixed focus: no AF points then
        texture.softEdge = !prefs.eco; texture.newCamera()                  // the zoom of the new lens counts from its first picture on
        shownEq = lens.eq
        pendingZoom?.let { z -> pendingZoom = null; overlay.zoom = z; prefs.zoom = z; applyCropStyle(); updateZoomLabel(); overlay.invalidate(); refreshInfo(); updateDof() }
        if (prefs.pinchMode == 2 && pinchMm > 0f) pinchGoOn() else if (!pinching) { pinchMm = 0f; syncStrip() }
        if (pendingZoom != null) return                  // already on the way to the next lens
        texture.bufW = cam.previewSize.width; texture.bufH = cam.previewSize.height
        overlay.focusPoint?.let { focusAt(it.x, it.y) }
        syncSpotLink()
        if (prefs.wbManual) cam.calibrateWb()
        refreshInfo()
        if (!prefs.tutorialSeen) main.postDelayed({ startTutorial() }, 500) else if (!ecoAsked) { ecoAsked = true; main.postDelayed({ offerEco() }, 600) }
    }
    /** Asked once per start of the app. */
    private var ecoAsked = false
    /** The phone is saving power: offers the app's own battery saving. */
    private fun offerEco() {
        if (!resumed || isFinishing || prefs.eco || !prefs.ecoAsk || seqRunning || intervalRunning || getSystemService(android.os.PowerManager::class.java)?.isPowerSaveMode != true) return
        val never = TextView(this).apply { textSize = Tok.BODY; setTextColor(0xFFDDDDDD.toInt()); setPadding(0, dp(8f).toInt(), 0, dp(8f).toInt()); fun show() { text = if (prefs.ecoAsk) "☐  Don't ask again" else "☑  Don't ask again" }; show(); setOnClickListener { prefs.ecoAsk = !prefs.ecoAsk; show() } }
        themedDialog(this, "Your phone is saving power", "Turn on battery saving in the app too? The preview gets a little smaller and slower, and the camera pauses when you don't touch the phone. Your photos stay the same.\n\nThe small battery at the top right turns it off again.", never, ok = "Turn on") { prefs.eco = true; applyEco() }
    }

    // ---------------- tutorial ----------------

    private var tutorial: TutorialView? = null

    /** Shown once, after the first start (the camera must be running), and again from the settings. */
    private fun startTutorial() {
        if (tutorial != null || prefs.tutorialSeen || !resumed || idlePaused || shootingNow()) return
        endPick(); closeFilters(); wbPanel.visibility = View.GONE; magPinned = false; magnify(false)
        // The tour always shows the same screen: P, autofocus, no helpers. The own setup comes back afterwards.
        val f = prefs.format; prefs.stash(); prefs.resetShooting(); prefs.format = f; prefs.menuHidden = false; reloadSetup(f); applyMenu()
        val steps = listOf(
            TutorialStep("Welcome to PhotoCam Ultra", "A quick tour of the main buttons. It takes less than a minute, and you can skip it at any time."),
            TutorialStep("Take a photo", "Tap for one photo, hold for a burst. The volume keys work too.") { listOf(shutter) },
            TutorialStep("Choose how to shoot", "P, S, ISO and M decide what you set yourself. Next to it are the drive modes: bracketing, timelapse, merge, night and more.\n\nTap for the list, or hold and slide down to switch quickly.") { listOf(modeBtn, driveBtn) },
            TutorialStep("Zoom", "Slide the numbers to change lens or crop. You can also pinch the picture.") { listOf(lensStrip) },
            TutorialStep("Filters", "Film looks, live. Tap to see them all, or hold and slide up to try them one by one. Effects… adds grain, glow, light leaks or a date.") { listOf(lookBtn) },
            TutorialStep("Focus, light and helpers", "Top row: focus, metering, guide lines and white balance. Bottom row: tools that show brightness and sharpness. A short message explains each one when you turn it on.") { listOf(afBtn, mtrBtn, gridBtn, wbBtn, zebBtn, fcBtn, pkBtn, histBtn) },
            TutorialStep("Wheels", "Turn them to set brightness, ISO, shutter or focus. The small arrow hides the buttons above, so the wheels get bigger.") { listOf(wheelBox, menuTab) },
            TutorialStep("Check the focus", "Hold this button to look closer. A small window shows which part you are seeing.") { listOf(assistBtn) },
            TutorialStep("Start fresh", "Puts all camera settings back to normal. Hold it to undo.") { listOf(resetBtn) },
            TutorialStep("Your photos", "Opens the gallery: zoom in, compare with the original, share or delete.") { listOf(thumb) },
            TutorialStep("Settings and saved setups", "The bookmark saves your whole camera setup. The gear opens the settings, where question marks explain the harder options. The Tutorial folder there explains every mode and tool with pictures, and starts this tour again.") { listOfNotNull(presetBtn, topBar.findViewWithTag("settings")) })
        val v = TutorialView(this, steps) { tutorial = null; prefs.tutorialSeen = true; val now = prefs.format; prefs.unstash(); reloadSetup(now); applyMenu(); armIdle() }
        tutorial = v
        addContentView(v, ViewGroup.LayoutParams(-1, -1))
    }

    override fun onCameraError(msg: String) {
        center.textSize = Tok.SUBTITLE; center.text = msg
        main.postDelayed({ center.textSize = Tok.SUBTITLE }, 4000)
    }

    private val clearAfTime = Runnable { overlay.afTime = null; overlay.invalidate() }
    override fun onAfTimed(ms: Long, ok: Boolean) {
        overlay.afTime = if (ok) String.format(Locale.US, "%.2f s", ms / 1000f) else "no focus"
        overlay.invalidate(); main.removeCallbacks(clearAfTime); main.postDelayed(clearAfTime, 1500)
    }

    override fun onPreviewMeter(expNs: Long, iso: Int, focusD: Float, afState: Int) {
        lastAf = afState
        refreshInfo()
        if (prefs.drive == Drive.CLEAN && pickHi == null) refreshDrNote()
        refreshTrailNote(); refreshNightNote()
        // Live focus distance (all modes), in the note lines under the status.
        lenses.getOrNull(lensIdx)?.takeIf { it.canFocus }?.let { ln ->
            val t = "focus " + ln.distLabel(if (cam.manualFocus) cam.focusD else focusD)
            if (notes["fnow"]?.first != t) setNote("fnow", t)
        }
        if (prefs.drive == Drive.FOCUS) refreshFbNote()
    }

    override fun onExposureStarted(expNs: Long) {
        seqDone++
        fbPlan?.let { plan -> if (seqDone in 1..plan.size) { center.textSize = Tok.SUBTITLE
            center.text = "$seqDone / ${plan.size}  ·  focus ${fmtDist(plan[seqDone - 1])}" } }
        if (bursting) { val t = now(); if (burstStart == 0L) burstStart = t; burstLast = t
            if (t - burstClick > 95) { burstClick = t; Sounds.shutter(prefs.soundStyle, expNs) }          // clicks can't follow 30 photos a second
            overlay.intervalText = "BURST · $seqDone"; overlay.invalidate() }
        exposureTicker?.let { main.removeCallbacks(it) }
        if (expNs < 900_000_000L) {
            if (seqDone > 1 && seqTotal <= 9 && !seqIsMerge) flash()   // brackets only; merge bursts would flicker
            if (seqTotal > 1 && !bursting) shutter.progress = seqDone.toFloat() / seqTotal
            return
        }
        // Long exposure: ring + seconds in the frame, and the shutter ring fills.
        val total = expNs / 1_000_000
        val end = System.currentTimeMillis() + total
        overlay.exposureTotal = total; overlay.exposureEnd = end; overlay.invalidate()
        shutter.busy = true
        val r = object : Runnable { override fun run() {
            val left = end - System.currentTimeMillis()
            if (seqTotal > 1) shutter.progress = (seqDone - 1 + (1f - left.toFloat() / total).coerceIn(0f, 1f)) / seqTotal
            else shutter.progress = (1f - left.toFloat() / total).coerceIn(0f, 1f)
            if (left > 0) main.postDelayed(this, 50)
        } }
        exposureTicker = r; r.run()
    }

    /** Short dark blink of the preview when a photo is taken. */
    private fun flash() {
        flashView.animate().cancel(); flashView.alpha = 0.6f; flashView.animate().alpha(0f).setDuration(170).start()
    }

    override fun onSequenceDone() {
        seqRunning = false
        if (fbPlan != null) { fbPlan = null; center.text = ""; center.textSize = Tok.SUBTITLE }
        val wasNd = ndFinishing; ndFinishing = false
        if (multiSession != null) updateGhost()
        if (prefs.drive == Drive.MULTI) buildModePanel()
        exposureTicker?.let { main.removeCallbacks(it) }
        overlay.exposureEnd = 0L; overlay.invalidate()
        if (!intervalRunning && !trigArmed) { shutter.busy = false; shutter.progress = -1f; center.text = ""; center.textSize = Tok.SUBTITLE }
        if (wasNd) { center.textSize = Tok.SUBTITLE; center.text = "Saving…"; exposureTicker?.let { main.removeCallbacks(it) } }    // cleared when the merged file is saved
        if (!takingDark) backToSingle(); takingDark = false
    }
    private var takingDark = false

    override fun onSaved(entry: GalleryEntry) {
        // RAW-only bursts: the JPG is made from the RAW, if wanted.
        if (prefs.burstJpg && prefs.burstRawOnly && prefs.format == Format.RAW_JPG && !seqIsMerge && entry.jpg == null && entry.dng != null) Develop.queue(this, entry)
        if (tlWaiting && entry.name.contains("_TL")) tlShots.add(entry)
        if (cam.pendingSaves.get() < 2) { refreshThumb(entry); main.postDelayed({ updateStatus() }, 300) }
        // A merged file is written after the sequence ends: clear any "ND · n frames" / "Saving…" left in the middle.
        if (!seqRunning && !intervalRunning && !trigArmed && countdown == null && !center.text.startsWith("Armed")) { center.text = ""; center.textSize = Tok.SUBTITLE }
    }
    override fun onMessage(msg: String) = toast(msg)
    override fun onRawStats(text: String, hist: IntArray) { if (prefs.rawReadout) overlay.showRaw(text, hist) }

    /** Shows the newest photo in the gallery button. */
    private fun refreshThumb(e: GalleryEntry? = null) {
        val entry = e ?: GalleryStore.list(this).firstOrNull() ?: run { thumb.setImageBitmap(null); return }
        val uri = entry.display ?: return
        Thread { val bmp = Thumbs.decode(this, uri, 256); main.post { thumb.setImageBitmap(bmp) } }.start()
    }

    /** Short message on the camera screen. */
    private fun toast(s: String) = pill(s)

    // ---------------- shooting ----------------

    /** The shutter was pressed: stops whatever is running, or starts the self-timer or the drive mode. */
    private fun onShutter() {
        if (pickHi != null) { toast("Press Apply or Cancel first"); return }
        if (seqRunning || intervalRunning || countdown != null || trigArmed) { cancelAll(); return }
        val t = prefs.timer
        if (t > 0) {
            var left = t
            shutter.busy = true
            val r = object : Runnable { override fun run() {
                if (left <= 0) { countdown = null; center.text = ""; center.textSize = Tok.SUBTITLE; runDrive(); return }
                center.textSize = 44f; center.text = left.toString(); left--
                main.postDelayed(this, 1000)
            } }
            countdown = r; r.run()
        } else runDrive()
    }

    // ---------------- burst: hold the shutter in single mode ----------------

    private var bursting = false

    /** Holding the shutter: continuous shooting until it is let go. */
    private fun startBurst() {
        if (prefs.drive != Drive.SINGLE || prefs.timer > 0 || intervalRunning) return
        val ln = lenses.getOrNull(lensIdx) ?: return
        val (exp, iso, _) = cam.planned()
        if (exp > 250_000_000L) return     // long exposures: no burst
        val start = { bursting = true; overlay.intervalText = "BURST"; overlay.invalidate()
            // Exposure fixed from the first shot. Frames go to memory at the camera's speed; files are written meanwhile and after.
            seqIsMerge = false; seqRunning = true; seqTotal = 9999; seqDone = 0; burstStart = 0L; shutter.busy = true; shutter.progress = 0f
            cam.captureBurst(ShotSpec(exp.coerceAtMost(ln.expMax), iso, null, ""), meta(), prefs.burstFps, prefs.burstRawOnly && prefs.format.raw && ln.raw) }
        // The press already took one photo; the burst follows as soon as that is done, if the shutter is still held.
        val go = object : Runnable { override fun run() { if (!shutter.isPressed) return; if (!seqRunning) start() else main.postDelayed(this, 40) } }
        go.run()
    }

    /** Shutter let go: no more new photos, those in memory are still written. */
    private fun stopBurst() {
        if (!bursting) return
        bursting = false; cam.cancel()
        val ms = burstLast - burstStart
        toast("Burst: $seqDone photos" + if (seqDone > 2 && ms > 0) String.format(Locale.US, " · %.0f per second", (seqDone - 1) * 1000.0 / ms) else "")
        burstSaving.run()
    }
    private var burstStart = 0L; private var burstLast = 0L; private var burstClick = 0L
    /** Counts down the photos still being written after a burst. */
    private val burstSaving: Runnable = object : Runnable { override fun run() {
        if (bursting || intervalRunning) return
        val n = cam.burstWaiting
        overlay.intervalText = if (n > 0) "Saving $n photo${if (n == 1) "" else "s"}…" else null; overlay.invalidate()
        if (n > 0) main.postDelayed(this, 200)
    } }

    /** Stops whatever is running. A merge that is stopped early uses the frames taken so far. */
    private fun cancelAll() {
        // Stopping a merge (ND, trails, …) early: stop shooting now and merge the frames already taken.
        if (seqRunning && seqIsMerge && !ndFinishing) {
            ndFinishing = true
            Sounds.shutter(prefs.soundStyle, 0L)
            exposureTicker?.let { main.removeCallbacks(it) }
            overlay.exposureEnd = 0L; overlay.invalidate()
            center.textSize = Tok.SUBTITLE; center.text = "Stopping · merging frames…"
        }
        ndEnd = 0L
        val ended = trigArmed || intervalRunning
        disarmTrigger()
        wake()
        countdown?.let { main.removeCallbacks(it) }; countdown = null
        intervalRunning = false
        main.removeCallbacks(intervalTick)
        overlay.intervalText = null; overlay.intervalProgress = -1f; overlay.invalidate()
        shutter.progress = -1f
        cam.cancel()
        if (!seqRunning) shutter.busy = false
        center.text = ""
        if (ended) backToSingle()
    }

    // ---------------- location ----------------

    private var lastLocation: android.location.Location? = null
    private val locListener = android.location.LocationListener { loc ->
        val cur = lastLocation
        if (cur == null || loc.accuracy <= cur.accuracy || loc.time - cur.time > 30_000) lastLocation = loc
    }

    /** Starts listening for the place, only while geotagging is on. */
    @android.annotation.SuppressLint("MissingPermission")
    private fun startLocation() {
        if (!prefs.saveLocation) return
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED &&
            checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) return
        val lm = getSystemService(android.location.LocationManager::class.java) ?: return
        for (prov in listOf(android.location.LocationManager.GPS_PROVIDER, android.location.LocationManager.NETWORK_PROVIDER)) {
            runCatching {
                if (lm.isProviderEnabled(prov)) {
                    lm.getLastKnownLocation(prov)?.let { locListener.onLocationChanged(it) }
                    lm.requestLocationUpdates(prov, if (prefs.eco) 30_000L else 5000L, 0f, locListener, Looper.getMainLooper())
                }
            }
        }
    }

    /** Stops listening for the place. */
    private fun stopLocation() { runCatching { getSystemService(android.location.LocationManager::class.java)?.removeUpdates(locListener) } }

    /** The last known place if it is fresh enough to be written into a photo. */
    private fun currentLocation(): android.location.Location? {
        if (!prefs.saveLocation) return null
        val l = lastLocation ?: return null
        return if (System.currentTimeMillis() - l.time < 10 * 60_000) l else null
    }

    /** Everything the file will need, frozen at the moment of the press: orientation, crop, look, effects, place, format. */
    private fun meta(merge: MergeSession? = null): ShotMeta {
        val ln = lenses[lensIdx]
        val so = ln.sensorOrientation
        val jo = if (ln.facing == CameraMetadata.LENS_FACING_FRONT) (so - deviceOrientation + 360) % 360 else (so + deviceOrientation) % 360
        val exif = when (jo) { 90 -> 6; 180 -> 3; 270 -> 8; else -> 1 }
        // Screen (held upright) → sensor → photo as it is held now. Front cameras show a mirror picture.
        val front = ln.facing == CameraMetadata.LENS_FACING_FRONT
        val (sx, sy) = Crop.turn(if (front) -overlay.cropX else overlay.cropX, overlay.cropY, 360 - so)
        val (cx, cy) = Crop.turn(sx, sy, jo)
        return ShotMeta(ln, prefs.format, prefs.ratio, prefs.cropOn, jo, exif, prefs.jpegQuality, prefs.prefix, prefs.evThirds, overlay.zoom,
            merge, prefs.author, prefs.copyright.ifBlank { if (prefs.author.isNotBlank()) "© ${java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)} ${prefs.author}" else "" },
            currentLocation(), if (prefs.activeLut.isNotEmpty()) Look.NATURAL else prefs.look,
            prefs.activeLut.takeIf { it.isNotEmpty() }?.let { CubeLut.load(this, it) }, FilmFx.of(prefs, if (prefs.activeLut.isNotEmpty()) Look.NATURAL else prefs.look), cx, cy, prefs.rawPacked)
    }

    private var seqIsMerge = false

    /** Hands a list of exposures to the camera, with shutter sound and blink. */
    private fun launch(specs: List<ShotSpec>, merge: MergeSession? = null, feedback: Boolean = true) {
        seqIsMerge = merge != null
        // Instant feedback: click + flash right away for a normal shot.
        if (feedback && specs.first().expNs < 250_000_000L) { Sounds.shutter(prefs.soundStyle, specs.first().expNs); flash() }
        seqRunning = true
        seqTotal = specs.size; seqDone = 0
        if (specs.size > 1) { shutter.busy = true; shutter.progress = 0f }
        cam.capture(specs, meta(merge))
    }

    // ---------------- quick settings for the current drive mode ----------------

    /** A small button with a name and its value, for the panel of a drive mode. */
    private fun chip(label: String, value: String, onClick: (View) -> Unit): TextView = uiButton(this, if (label.isEmpty()) "$value ▾" else "$label  $value ▾", Variant.SECONDARY, f = onClick).apply {
        setTextColor(Theme.accent); (background as Skin).fill = Theme.alpha(Theme.surface, 0xC8)          // see-through: it lies on the picture
    }

    /** A chip that opens a list of values. */
    private fun <T> opt(label: String, values: List<T>, names: List<String>, cur: T, set: (T) -> Unit) {
        val c = chip(label, names.getOrElse(values.indexOf(cur)) { cur.toString() }) { v ->
            dropdown(v, names, values.indexOf(cur), label.ifEmpty { null }) { i -> set(values[i]); buildModePanel(); optInfo(label, names[i])?.let { toast(it) } }
        }
        modeRow.addView(c, LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(6f).toInt() })
    }

    /** One-line explanation shown when an option in the mode panel is picked. */
    private fun optInfo(label: String, name: String): String? {
        // Only options whose effect isn't obvious from their name get an explanation.
        val d = prefs.drive
        return when {
            name == "Handheld" -> "Handheld: frames are aligned to cancel hand shake (big deliberate movement is left as blur)"
            name == "Tripod" -> "Tripod: frames are stacked as they are – sharpest when the phone doesn't move"
            d == Drive.INTERVAL && label == "Smooth" -> if (name == "on") "Smooth on: exposure changes gently between shots – no flicker in sunsets and sunrises (holy grail)"
                else "Smooth off: every shot is metered on its own – can flicker when light changes"
            d == Drive.INTERVAL && label == "Sleep" && name != "never" -> "Screen goes dark $name into the timelapse to save battery – swipe to wake"
            d == Drive.AEB && label == "HDR merge" && name == "on" -> "Also merges the brackets into one HDR DNG. The single frames are kept too"
            d == Drive.FOCUS && label == "Stack" && name == "on" -> "Also merges the frames into one DNG sharp from front to back. The single frames are kept too"
            d == Drive.INTERVAL && label == "Video" && name != "off" -> "Also makes an MP4 when the timelapse ends. The photos are kept"
            d == Drive.TRAILS && label == "Light" -> when (name) { "soft" -> "Keeps the colour of strong headlights, darker surroundings"; "bright" -> "Brighter surroundings, strong lights turn white"; else -> "Good for most streets" }
            d == Drive.NIGHT && label == "Stars" -> if (name == "follow") "Stars are lined up, the ground stays sharp" else "Plain average: stars draw short lines"
            d == Drive.CLEAN && label == "Deghost" -> when (name) { "off" -> "Moving things will smear"; "strong" -> "Anything that moves is taken from one frame"; else -> "Moving things are taken from one frame" }
            else -> null
        }
    }

    /** A chip that switches between on and off. */
    private fun onOff(label: String, cur: Boolean, set: (Boolean) -> Unit) =
        opt(label, listOf(true, false), listOf("On", "Off"), cur, set)

    // Mode notes (ND frames, battery estimate, focus range) go in a small line under the status line,
    // not between the option chips.
    private val notes = LinkedHashMap<String, Pair<String, Boolean>>()
    /** A small line under the status: battery estimate, number of frames, focus range. [key] tells the notes apart. */
    private fun setNote(key: String, text: String?, warn: Boolean = false) {
        if (text.isNullOrEmpty()) notes.remove(key) else notes[key] = text to warn
        overlay.noteText = notes.values.joinToString("\n") { it.first }.ifEmpty { null }
        overlay.noteWarn = notes.values.any { it.second }; overlay.invalidate()
    }

    private var batNoteFn: (() -> Double)? = null
    private var batPerHour = false

    /** "battery 78% → ~71%", refreshed with the status line. */
    private var lastHist: IntArray? = null

    /** Highlight stops to protect when set to auto: from how much of the preview is at or near white. */
    private fun autoHighlightStops(): Int {
        val h = lastHist ?: return 2
        val total = h.sum().coerceAtLeast(1)
        val top = h.size * 97 / 100
        var bright = 0; for (i in top until h.size) bright += h[i]
        val f = bright.toDouble() / total
        return when { f < 0.001 -> 0; f < 0.01 -> 1; f < 0.04 -> 2; f < 0.10 -> 3; else -> 4 }
    }

    // ---------------- Clean Merge: exposures for highlights and shadows ----------------

    /** Highlight exposure in use, in thirds of a stop (auto: from the preview); always below the shadow one. */
    private fun drHi(): Int = (if (prefs.drHiEv == MergePlan.AUTO) -3 * autoHighlightStops() else prefs.drHiEv)
        .coerceIn(-MergePlan.LIMIT, drLo() - MergePlan.GAP)
    /** Shadow exposure in use, in thirds of a stop. */
    private fun drLo(): Int = prefs.drLoEv.coerceIn(-MergePlan.LIMIT + MergePlan.GAP, MergePlan.LIMIT)

    /** The frames an HDR merge would take now (MergePlan.frames with the settings). */
    private fun drFrames(ln: Lens, exp: Long, iso: Int) =
        MergePlan.frames(exp, iso, drHi(), drLo(), ln.expMin, ln.expMax, ln.isoMin, prefs.mergeAlign, prefs.drFrames,
            prefs.hdrStep, 1_000_000_000L / prefs.hdrHand.coerceAtLeast(1), if (prefs.dualGain) ln.isoGain else 0)

    /** Updates the note with number of frames and time of an HDR merge. */
    private fun refreshDrNote() {
        if (prefs.drive != Drive.CLEAN) return
        if (pickHi != null) { setNote("dr", if (pickHi == true) "Highlights: darken until bright areas show detail" else "Shadows: brighten until dark areas show detail"); return }
        val ln = lenses.getOrNull(lensIdx) ?: return
        val (exp, iso, _) = cam.planned()
        val f = drFrames(ln, exp, iso)
        val sec = f.sumOf { max(it.first / 1e9, 1 / 24.0) }
        setNote("dr", String.format(Locale.US, "%s … %s EV · %d frames · ~%.1f s", evLabel(drHi()), evLabel(drLo()), f.size, sec))
    }

    /** Updates the note with frames and time of light trails. */
    private fun refreshTrailNote() {
        if (prefs.drive != Drive.TRAILS || seqRunning) return
        val ln = lenses.getOrNull(lensIdx) ?: return; val (e0, i0, _) = cam.planned(); val (e, i) = trailFrame(ln, e0, i0)
        val gaps = e < 100_000_000L
        setNote("trail", "${fmtShutter(e)} · ISO $i · ${((prefs.trailsSec * 1e9) / max(e, 33_000_000L)).roundToInt()} frames" + if (gaps) "\ntoo bright: lines may have gaps" else "", gaps)
    }

    /** Which merge exposure is being chosen on the preview: true highlights, false shadows, null none. */
    private var pickHi: Boolean? = null
    private var pickEnd = 0L
    private var pickValues = listOf(0)
    /** Milliseconds now. */
    private fun now() = System.currentTimeMillis()

    private val pickWheel by lazy { WheelView(this).apply {
        haptics = prefs.haptics
        onChange = { i -> cam.pickEv = pickValues[i] / 3f; cam.updatePreview(); refreshInfo() } } }
    private val pickAuto by lazy { pickButton("Auto", false) { if (pickHi == true) prefs.drHiEv = MergePlan.AUTO; endPick() } }
    private val pickRow by lazy { LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER
        val lp = { LinearLayout.LayoutParams(0, -1, 1f).apply { val m = dp(4f).toInt(); setMargins(m, m, m, m) } }
        addView(pickButton("Cancel", false) { endPick() }, lp()); addView(pickAuto, lp())
        addView(pickButton("Apply", true) {
            val v = pickValues[pickWheel.index]
            if (pickHi == true) prefs.drHiEv = v else prefs.drLoEv = v
            endPick()
        }, lp())
    } }
    /** Button of the bar shown while an HDR exposure is chosen on the live picture. */
    private fun pickButton(t: String, main: Boolean, f: () -> Unit): TextView = uiButton(this, t, if (main) Variant.PRIMARY else Variant.CHOICE) { f() }.apply { setPadding(0, 0, 0, 0)
    }

    /** Preview shows the exposure being chosen; the wheel only offers values that keep shadows above highlights. */
    private fun startPick(highlights: Boolean) {
        val ln = lenses.getOrNull(lensIdx) ?: return
        if (seqRunning || intervalRunning || countdown != null) return
        if (!ln.manual) { toast("This lens only has automatic exposure"); return }
        val cur = if (highlights) drHi() else drLo()
        pickValues = if (highlights) MergePlan.highlightRange(drLo()) else MergePlan.shadowRange(drHi())
        pickHi = highlights
        pickWheel.title = if (highlights) "HIGHLIGHTS EV" else "SHADOWS EV"
        pickWheel.labels = pickValues.map { evLabel(it) }
        pickWheel.defaultIndex = pickValues.indexOf(0).takeIf { it >= 0 }
        pickWheel.setIndex(pickValues.indexOf(cur).coerceAtLeast(0))
        pickAuto.visibility = if (highlights) View.VISIBLE else View.GONE
        cam.pickEv = pickValues[pickWheel.index] / 3f; cam.updatePreview()
        layoutWheels(ln); buildModePanel(); refreshInfo()
    }

    /** Ends choosing a highlight or shadow exposure; the preview is metered normally again. */
    private fun endPick() {
        if (pickHi == null) return
        pickHi = null; pickEnd = now(); cam.pickEv = null; cam.updatePreview()
        lenses.getOrNull(lensIdx)?.let { layoutWheels(it) }
        buildModePanel(); refreshInfo()
    }

    /** Shows what a long series will cost; [used] works it out in percent. */
    private fun batteryNote(used: () -> Double) {
        batNoteFn = used; batPerHour = prefs.drive == Drive.INTERVAL && prefs.durationMin == 0
        refreshBatteryNote()
    }

    /** Updates that estimate from the present battery level. */
    private fun refreshBatteryNote() {
        val f = batNoteFn ?: return
        val used = f()
        val t = if (batPerHour) (if (Battery.pct >= 0) String.format(Locale.US, "battery ~%.0f%%/h", used) else "")
                else Battery.note(used).let { if (it.startsWith("battery") || it == "charging") it else "battery $it" }
        setNote("bat", t, !Battery.charging && Battery.pct - used < 10)
    }

    /** The row of chips for the chosen drive mode. */
    private fun buildModePanel() {
        if (!::modeRow.isInitialized) return
        if (pickHi != null && prefs.drive != Drive.CLEAN) { endPick(); return }
        modeRow.removeAllViews()
        batNoteFn = null; fbOn = false; fbNoteText = ""
        val keep = notes["fnow"]; notes.clear(); keep?.let { notes["fnow"] = it }
        if (::overlay.isInitialized) { overlay.noteText = keep?.first; overlay.noteWarn = false }
        Battery.sample(this, seqRunning || intervalRunning)
        val secs = { l: List<Int> -> l.map { if (it < 60) "$it s" else if (it % 60 == 0) "${it / 60} min" else "${it / 60}m${it % 60}s" } }
        when (prefs.drive) {
            Drive.SINGLE -> {}
            Drive.AEB -> {
                opt("", listOf(3, 5, 7, 9), listOf("3 frames", "5 frames", "7 frames", "9 frames"), prefs.aebFrames) { prefs.aebFrames = it }
                val st = listOf(1, 2, 3, 4, 5, 6, 9)
                opt("Step", st, listOf("1/3 EV", "2/3 EV", "1 EV", "1⅓ EV", "1⅔ EV", "2 EV", "3 EV"), prefs.aebStepThirds) { prefs.aebStepThirds = it }
                opt("HDR merge", listOf(true, false), listOf("on", "off"), prefs.aebMerge) { prefs.aebMerge = it }
            }
            Drive.FOCUS -> {
                val n = listOf(3, 5, 8, 10, 15, 20, 30, 50, 100)
                opt("", n, n.map { "$it frames" }, prefs.fbCount) { prefs.fbCount = it }
                val st = listOf(1, 2, 5, 10, 20, 50, 100)
                opt("Shift", st, st.map { String.format(Locale.US, "%.2f dpt", it / 100f) }, prefs.fbStepCenti) { prefs.fbStepCenti = it }
                opt("", listOf(false, true), listOf("→ ∞", "→ close"), prefs.fbTowardNear) { prefs.fbTowardNear = it }
                opt("Stack", listOf(true, false), listOf("on", "off"), prefs.fbMerge) { prefs.fbMerge = it }
                fbOn = true; refreshFbNote()
            }
            Drive.INTERVAL -> {
                val iv = listOf(1, 2, 3, 5, 10, 15, 20, 30, 60, 120, 300, 600, 900, 1800, 3600)
                opt("Every", iv, secs(iv), prefs.intervalSec) { prefs.intervalSec = it }
                val du = listOf(0, 1, 5, 10, 15, 30, 60, 120, 180, 240, 480, 720, 1440)
                opt("For", du, du.map { if (it == 0) "until stopped" else if (it < 60) "$it min" else "${it / 60} h" }, prefs.durationMin) { prefs.durationMin = it }
                val sl = listOf(0, 10, 15, 30, 60, 120)
                opt("Sleep", sl, sl.map { if (it == 0) "never" else "after $it s" }, prefs.sleepAfterSec) { prefs.sleepAfterSec = it }
                opt("Video", listOf(0, 1, 2), listOf("off", "Full HD", "4K"), prefs.tlVideo) { prefs.tlVideo = it }
                if (prefs.mode != ExpMode.M) opt("Smooth", listOf(true, false), listOf("on", "off"), prefs.tlSmooth) { prefs.tlSmooth = it }
                batteryNote {
                    // Per hour when it runs until stopped; otherwise for the whole timelapse (screen dark after the sleep delay).
                    val sec = if (prefs.durationMin == 0) 3600.0 else prefs.durationMin * 60.0
                    val shots = sec / prefs.intervalSec
                    val (e, _, _) = cam.planned()
                    val shootSec = shots * (max(e / 1e9, 0.05) + 0.4)
                    Battery.use(shootSec, true) + Battery.use((sec - shootSec).coerceAtLeast(0.0), false, sleep = prefs.sleepAfterSec > 0)
                }
            }
            Drive.CLEAN -> {
                // Each button shows its exposure live on the preview until Apply or Cancel.
                fun exposure(label: String, value: String, hi: Boolean) = modeRow.addView(
                    chip(label, value) { if (pickHi == hi) endPick() else startPick(hi) }.apply {
                        text = "$label  $value"
                        if (pickHi == hi) { setTextColor(Tok.ON_ACCENT); (background as Skin).fill = Theme.accent } },
                    LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(6f).toInt() })
                exposure("Highlights", if (prefs.drHiEv == MergePlan.AUTO) "auto" else "${evLabel(drHi())} EV", true)
                exposure("Shadows", "${evLabel(drLo())} EV", false)
                val fr = listOf(0, 4, 8, 16, 32, 64)
                opt("Frames", fr, fr.map { if (it == 0) "auto" else "$it" }, prefs.drFrames) { prefs.drFrames = it }
                refreshDrNote()
                opt("", listOf(true, false), listOf("Handheld", "Tripod"), prefs.mergeAlign) { prefs.mergeAlign = it }
                opt("Deghost", listOf(0, 1, 2), listOf("off", "normal", "strong"), prefs.mergeGhost) { prefs.mergeGhost = it }
            }
            Drive.ND -> {
                val (exp, _, _) = cam.planned()
                val note: String
                if (prefs.ndTotalMs == 0) {
                    val st = (1..8).toList()
                    opt("ND", st, st.map { "$it stops · ${1 shl it}×" }, prefs.ndStops) { prefs.ndStops = it }
                    note = "≈ ${fmtShutter(exp * (1L shl prefs.ndStops))} total"
                } else {
                    val n = ndFrames(prefs.ndTotalMs, exp)
                    val stops = Math.log(prefs.ndTotalMs * 1e6 / max(exp, 1L)).coerceAtLeast(0.0) / Math.log(2.0)
                    note = String.format(Locale.US, "Total %s · ≈ %,d frames · ND %.1f", ndLabel(prefs.ndTotalMs), n, stops)
                }
                batteryNote { val t = if (prefs.ndTotalMs > 0) prefs.ndTotalMs / 1000.0 else exp * (1L shl prefs.ndStops) / 1e9; Battery.use(t + 3, true) }
                opt("", listOf(true, false), listOf("Handheld", "Tripod"), prefs.mergeAlign) { prefs.mergeAlign = it }
                setNote("nd", note)
            }
            Drive.TRAILS -> {
                val ts = listOf(5, 10, 20, 30, 60, 120, 300, 600)
                opt("For", ts, secs(ts), prefs.trailsSec) { prefs.trailsSec = it }
                opt("Light", listOf(0, 1, 2), listOf("soft", "normal", "bright"), prefs.trailLight) { prefs.trailLight = it }
                refreshTrailNote()
                opt("", listOf(true, false), listOf("Handheld", "Tripod"), prefs.mergeAlign) { prefs.mergeAlign = it }
                batteryNote { Battery.use(prefs.trailsSec + 3.0, true) }
            }
            Drive.NIGHT -> {
                opt("For", NIGHT_SEC, secs(NIGHT_SEC), prefs.nightSec) { prefs.nightSec = it }
                opt("", listOf(false, true), listOf("Tripod", "Handheld"), prefs.nightAlign) { prefs.nightAlign = it }
                if (!prefs.nightAlign) opt("Stars", listOf(true, false), listOf("follow", "off"), prefs.nightStars) { prefs.nightStars = it }
                val lnN = lenses.getOrNull(lensIdx); val plan = lnN?.let { nightPlan(it) }
                val ready = plan != null && darkFrame != null && darkKey == darkKeyFor(lnN, plan.exp, plan.iso)
                modeRow.addView(chip("", "Dark frames") { if (ready) { darkFrame = null; darkKey = ""; buildModePanel(); toast("Dark frames removed") } else takeDark() }.apply { text = if (ready) "Dark frames ✓" else "Dark frames…" },
                    LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(6f).toInt() })
                refreshNightNote()
                batteryNote { Battery.use(prefs.nightSec + 3.0, true) }
            }
            Drive.LOWNOISE -> {
                val n = listOf(4, 8, 16, 32)
                opt("", n, n.map { "$it frames" }, prefs.lowFrames) { prefs.lowFrames = it }
                opt("Deghost", listOf(1, 2), listOf("normal", "strong"), prefs.mergeGhost.coerceAtLeast(1)) { prefs.mergeGhost = it }
            }
            Drive.DETAIL -> {
                val n = listOf(8, 12, 16, 20)
                opt("", n, n.map { "$it frames" }, prefs.detailFrames) { prefs.detailFrames = it }
                setNote("det", "handheld, no tripod")
            }
            Drive.TRIGGER -> {
                opt("", listOf(0, 1, 2), listOf("Motion", "Lightning", "Both"), prefs.trigType) { prefs.trigType = it }
                opt("Sens", listOf(0, 1, 2), listOf("low", "medium", "high"), prefs.trigSens) { prefs.trigSens = it }
                opt("", listOf(1, 3, 5), listOf("1 shot", "3 shots", "5 shots"), prefs.trigShots) { prefs.trigShots = it }
            }
            Drive.MULTI -> {
                val n = (2..9).toList()
                opt("", n, n.map { "$it frames" }, prefs.multiFrames) { prefs.multiFrames = it }
                opt("Blend", Blend.values().toList(), Blend.values().map { it.label }, Blend.values()[prefs.multiBlend]) { prefs.multiBlend = it.ordinal }
                if (multiSession != null) modeRow.addView(chip("", "Discard frames") { multiSession = null; ghost.visibility = View.GONE; buildModePanel(); toast("Multiple exposure discarded") }.apply { text = "✕ Discard" })
            }
        }
        // (Self-timer lives in the top bar only.)
        modePanel.visibility = if (prefs.drive == Drive.SINGLE) View.GONE else View.VISIBLE
    }

    // ---------------- floating focus / spot square ----------------

    private var dragging = false
    private var lastDragSend = 0L

    /** View position → camera frame position (accounts for the zoomed preview when the Dazz frame is off). */
    private fun focusAt(x: Float, y: Float, trigger: Boolean = true) {
        val (nx, ny) = whole(x, y)
        cam.tapFocus(nx, ny, trigger)
    }

    /** Screen position → place in the whole picture (0..1), also while the preview is enlarged to a crop. */
    private fun whole(x: Float, y: Float): Pair<Float, Float> { val nx = x / overlay.width; val ny = y / overlay.height
        return if (!prefs.framed && overlay.zoom > 1f) (0.5f + overlay.cropX + (nx - 0.5f) / overlay.zoom) to (0.5f + overlay.cropY + (ny - 0.5f) / overlay.zoom) else nx to ny }

    /** Vignette and light leak belong to the photo, not to the screen: they follow the crop frame. */
    private fun placeFx() { if (overlay.width == 0) return; val r = android.graphics.RectF(); overlay.cropRect(r); val on = prefs.cropOn || overlay.zoom > 1.01f
        texture.frame = if (on) floatArrayOf(r.left / overlay.width, r.top / overlay.height, r.width() / overlay.width, r.height() / overlay.height) else floatArrayOf(0f, 0f, 1f, 1f) }

    /** Crop shown as a bright-line frame, or as an enlarged preview. */
    private fun applyCropStyle() {
        overlay.cropFrame = prefs.framed; overlay.clampCrop()
        texture.midX = if (prefs.framed) 0f else overlay.cropX; texture.midY = if (prefs.framed) 0f else overlay.cropY
        texture.zoomTo(if (prefs.framed) 1f else overlay.zoom)
        placeFx(); overlay.invalidate()
    }

    /** Long press on the picture: removes the focus point (AF-S: back to the middle). */
    private fun longPress() { if (cam.manualFocus) return; clearFocusPoint(); toast(if (cam.focusMode == 1) "Focus point back to center" else "Focus point cleared") }

    // ---------------- separate exposure point ----------------

    private var exposeDrag = false
    private var swallowTap = false
    /** Metering spot has its own circle: when set so, and always in MF (there is no focus box to link it to). */
    private fun separateSpot() = prefs.metering == 2 && (!prefs.spotLinked || cam.manualFocus)
    /** MF: where the focus box was (not shown); the magnifier looks there, and AF picks it up again. */
    private var mfPoint: PointF? = null
    /** MF: place picked by double-tap for the magnifier; null = the middle. Forgotten when the focus mode changes. */
    private var mfLook: PointF? = null

    /** Tells the camera where to meter in spot metering. */
    private fun exposeAt(p: PointF) {
        val (nx, ny) = whole(p.x, p.y)
        cam.setExposurePoint(nx, ny)
    }

    /** Moves the circle of spot metering, when it isn't linked to focus. */
    private fun placeExposure(x: Float, y: Float) {
        val m = dp(24f)
        overlay.exposePoint = PointF(x.coerceIn(m, overlay.width - m), y.coerceIn(m, overlay.height - m)); overlay.invalidate()
        overlay.exposePoint?.let { exposeAt(it) }
    }

    /** Show/hide the separate exposure circle to match the metering mode and the link setting. */
    private fun syncSpotLink() {
        cam.spotLinked = prefs.spotLinked && !cam.manualFocus
        if (separateSpot()) {
            if (overlay.exposePoint == null) {
                val f = overlay.focusPoint; val mp = mfPoint
                if (cam.manualFocus && mp != null) placeExposure(mp.x, mp.y)
                else if (f != null) placeExposure(f.x + overlay.width * 0.18f * (if (f.x > overlay.width * 0.6f) -1 else 1), f.y)
                else placeExposure(overlay.width / 2f, overlay.height / 2f)
            } else overlay.exposePoint?.let { exposeAt(it) }
        } else {
            overlay.exposePoint = null
            overlay.focusPoint?.let { if (prefs.metering == 2) focusAt(it.x, it.y, trigger = false) }
        }
        overlay.focusMeters = prefs.metering == 2 && prefs.spotLinked
        overlay.invalidate()
    }

    /** Sets the focus point and starts focusing there. */
    private fun placeFocus(x: Float, y: Float) {
        val m = dp(20f)
        val px = x.coerceIn(m, overlay.width - m); val py = y.coerceIn(m, overlay.height - m)
        overlay.focusPoint = PointF(px, py); overlay.focusMeters = prefs.metering == 2 && prefs.spotLinked; overlay.invalidate()
        nameAf()
        focusAt(px, py)
        if (cam.focusMode == 3) startTracking(px, py)
    }

    // ---------------- AF-T: tracking focus ----------------

    private var lastTrackFocus = 0L
    private var lastTrackPt: PointF? = null

    /** View point → analysis-frame point (sensor orientation), the inverse of what tapFocus does. */
    private fun viewToFrame(x: Float, y: Float): Pair<Float, Float> {
        val (vx, ny) = whole(x, y); val nx = if (lenses.getOrNull(lensIdx)?.front == true) 1 - vx else vx          // shown mirrored
        return when (lenses.getOrNull(lensIdx)?.sensorOrientation ?: 90) { 90 -> ny to 1 - nx; 180 -> 1 - nx to 1 - ny; 270 -> 1 - ny to nx; else -> nx to ny }
    }

    /** Place in the analysis frame (sensor direction, 0..1) → pixel on the screen, with lens direction, mirroring and crop zoom. */
    private fun frameToView(fx: Float, fy: Float): PointF {
        var (nx, ny) = when (lenses.getOrNull(lensIdx)?.sensorOrientation ?: 90) { 90 -> (1 - fy) to fx; 180 -> (1 - fx) to (1 - fy); 270 -> fy to (1 - fx); else -> fx to fy }
        if (lenses.getOrNull(lensIdx)?.front == true) nx = 1 - nx
        if (!prefs.framed && overlay.zoom > 1f) { nx = 0.5f + (nx - 0.5f - overlay.cropX) * overlay.zoom; ny = 0.5f + (ny - 0.5f - overlay.cropY) * overlay.zoom }
        return PointF(nx * overlay.width, ny * overlay.height)
    }

    /** AF-T: starts following the subject at this place. */
    private fun startTracking(x: Float, y: Float) {
        val (fx, fy) = viewToFrame(x, y)
        overlay.focusTracking = true; overlay.focusLost = false
        cam.analyzer.trackSink = { tx, ty, ok -> main.post { onTracked(tx, ty, ok) } }
        cam.analyzer.startTrack(fx, fy)
    }

    /** Ends AF-T tracking. */
    private fun stopTracking() {
        cam.analyzer.stopTrack(); cam.analyzer.trackSink = null; trackPt = null
        overlay.focusTracking = false; overlay.focusLost = false; overlay.invalidate()
    }

    /** New place of the tracked subject: moves the box, the focus area and the focus zoom. */
    private fun onTracked(fx: Float, fy: Float, ok: Boolean) {
        if (cam.focusMode != 3 || dragging) return
        val p = frameToView(fx, fy); if (ok) trackPt = p
        val m = dp(20f)
        overlay.focusPoint = PointF(p.x.coerceIn(m, overlay.width - m), p.y.coerceIn(m, overlay.height - m))
        overlay.focusLost = !ok
        overlay.invalidate()
        val now = System.currentTimeMillis()
        val fp = overlay.focusPoint ?: return
        val moved = lastTrackPt?.let { Math.hypot((it.x - fp.x).toDouble(), (it.y - fp.y).toDouble()) > overlay.width * 0.04 } ?: true
        if (ok && moved && now - lastTrackFocus > 350) { lastTrackFocus = now; lastTrackPt = PointF(fp.x, fp.y); focusAt(fp.x, fp.y, trigger = false) }
    }

    /** Grab the square and move it; focus (and spot metering) follow while dragging. Returns true if it handled the touch. */
    private fun dragFocus(e: MotionEvent): Boolean {
        if (overlay.magLabel != null && !dragging && !exposeDrag && !swallowTap) return false      // focus zoom: the boxes aren't shown
        val p = overlay.focusPoint
        // The × on the focus square removes the point.
        if (e.actionMasked == MotionEvent.ACTION_DOWN && p != null && overlay.hitClear(e.x, e.y)) {
            overlay.buzz(HapticFeedbackConstants.CLOCK_TICK); clearFocusPoint(); swallowTap = true; return true
        }
        if (swallowTap) { if (e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL) swallowTap = false; return true }
        // The separate exposure circle gets first pick of the touch.
        val ep = overlay.exposePoint
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> if (ep != null && abs(e.x - ep.x) < dp(48f) && abs(e.y - ep.y) < dp(48f)) {
                exposeDrag = true; overlay.exposeDragging = true; overlay.invalidate()
                overlay.buzz(HapticFeedbackConstants.CLOCK_TICK)
                return true
            }
            MotionEvent.ACTION_MOVE -> if (exposeDrag) {
                val m = dp(24f)
                overlay.exposePoint = PointF(e.x.coerceIn(m, overlay.width - m), e.y.coerceIn(m, overlay.height - m)); overlay.invalidate()
                val now = System.currentTimeMillis()
                if (now - lastDragSend > 150) { lastDragSend = now; overlay.exposePoint?.let { exposeAt(it) } }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (exposeDrag) {
                exposeDrag = false; overlay.exposeDragging = false
                overlay.exposePoint?.let { exposeAt(it) }; overlay.invalidate()
                return true
            }
        }
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (p == null || (cam.manualFocus && prefs.metering != 2)) return false
                val hit = dp(56f)
                if (abs(e.x - p.x) > hit || abs(e.y - p.y) > hit) return false
                dragging = true; overlay.focusDragging = true; overlay.invalidate()
                overlay.buzz(HapticFeedbackConstants.CLOCK_TICK)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (!dragging) return false
                val m = dp(20f)
                overlay.focusPoint = PointF(e.x.coerceIn(m, overlay.width - m), e.y.coerceIn(m, overlay.height - m)); overlay.invalidate()
                val now = System.currentTimeMillis()
                if (now - lastDragSend > 250) { lastDragSend = now; overlay.focusPoint?.let { focusAt(it.x, it.y, trigger = false) } }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (!dragging) return false
                dragging = false; overlay.focusDragging = false
                overlay.focusPoint?.let { placeFocus(it.x, it.y) }
                return true
            }
            MotionEvent.ACTION_POINTER_DOWN -> if (dragging) return true
        }
        return dragging
    }

    // ---------------- focus magnifier & depth of field ----------------

    private var magPinned = false
    /**
     * Magnifier setting that puts a place of the screen in the middle of the enlarged picture. The preview enlarges around a
     * fixed point, which by itself would leave a subject near the edge near the edge.
     */
    private fun lookFor(x: Float, y: Float): Pair<Float, Float> { val s = 1f / prefs.focusZoom.coerceAtLeast(2)
        fun one(v: Float): Float { return (v.coerceIn(s / 2, 1 - s / 2) - s / 2) / (1 - s) }
        return one(x / overlay.width) to one(y / overlay.height) }
    /** Points the focus zoom at a place on the screen. */
    private fun lookAt(x: Float, y: Float) { val (a, b) = lookFor(x, y); texture.magX = a; texture.magY = b }
    private val magOff = Runnable { if (!magPinned) magnify(false) }

    /** The whole picture in a corner, with the enlarged part framed. */
    private fun showFocusMap() {
        val m = focusMap; val a = cam.analyzer
        partOnMap()
        placeFocusMap()
        if (m.visibility != View.VISIBLE) { m.clear(); m.visibility = View.VISIBLE }
        if (a.mapSink == null) a.mapSink = { px, w, h -> m.post { m.setPicture(px, w, h) } }
    }
    /** Updates the frame in the small map that shows which part is enlarged. */
    private fun partOnMap() { val q = FocusMap.part(texture.baseZoom, texture.mag, texture.magX, texture.magY, texture.midX, texture.midY); focusMap.setPart(q[0], q[1], q[2], q[3]) }

    /** Middle of the face in focus (face priority) on the screen. */
    private fun faceAt(): PointF? { val f = overlay.faces.firstOrNull() ?: return null; val z = if (!prefs.framed && overlay.zoom > 1f) overlay.zoom else 1f
        return PointF((0.5f + (f.centerX() - 0.5f) * z) * overlay.width, (0.5f + (f.centerY() - 0.5f) * z) * overlay.height) }
    /** Subject being tracked (AF-T), exactly as measured; the focus zoom stays on it while the button is held. */
    private var trackPt: PointF? = null
    private var following = false
    private val follow: Runnable = object : Runnable { override fun run() {
        val face = if (overlay.focusPoint == null && !cam.manualFocus) faceAt() else null
        val p = face ?: trackPt
        if (texture.mag <= 1.01f || !following) return
        if (p != null && (face != null || overlay.focusTracking && !overlay.focusLost)) {
            // Glides, so small jumps don't shake the enlarged picture, but hurries when the subject gets away from the middle.
            val (tx, ty) = lookFor(p.x, p.y); val dx = tx - texture.magX; val dy = ty - texture.magY
            val k = (0.25f + Math.hypot(dx.toDouble(), dy.toDouble()).toFloat() * 6f).coerceAtMost(0.8f); texture.magX += dx * k; texture.magY += dy * k
            texture.requestRender(); partOnMap()
        }
        overlay.postOnAnimation(this)
    } }
    /** Hides the small map and stops making pictures for it. */
    private fun hideFocusMap() { cam.analyzer.mapSink = null; focusMap.visibility = View.GONE }
    /** Top left as the person holds the phone, below the top bar and clear of the lens numbers. */
    private fun placeFocusMap() {
        val long = dp(104f); val short = long * overlay.width / overlay.height.coerceAtLeast(1)
        val side = overlay.left + dp(10f).toInt()
        val g = when (Theme.uiRot) { 90 -> Gravity.TOP or Gravity.END; 180 -> Gravity.BOTTOM or Gravity.END; 270 -> Gravity.BOTTOM or Gravity.START; else -> Gravity.TOP or Gravity.START }
        focusMap.layoutParams = FrameLayout.LayoutParams(short.roundToInt().coerceAtLeast(1), long.roundToInt(), g).apply {
            leftMargin = side; rightMargin = side; topMargin = topBox.height + dp(if (Theme.uiRot == 90 && prefs.eco) 40f else 8f).toInt(); bottomMargin = dp(92f).toInt() }
    }

    /** Focus zoom on or off. [auto]: it follows the focus point, the tracked subject or the face. */
    private fun magnify(on: Boolean, auto: Boolean = false) {
        main.removeCallbacks(magOff)
        if (on) {
            if (auto && !magPinned) { val p = overlay.focusPoint ?: (if (cam.manualFocus) mfLook else faceAt()); // Nothing chosen: the middle of the crop.
                val mid = android.graphics.RectF().also { overlay.cropRect(it) }
                lookAt(p?.x ?: mid.centerX(), p?.y ?: mid.centerY()) }
            texture.mag = prefs.focusZoom.toFloat(); overlay.magLabel = "${prefs.focusZoom}× focus zoom"
            showFocusMap()
            if (auto && !following) { following = true; overlay.postOnAnimation(follow) } else if (!auto) following = false
        } else { following = false;  texture.mag = 1f; overlay.magLabel = null; hideFocusMap() }
        overlay.invalidate()
    }

    /** Near / far limits of acceptable sharpness and the hyperfocal distance, shown on the focus wheel. */
    private fun updateDof() {
        val ln = lenses.getOrNull(lensIdx) ?: return
        val ss = ln.chars[android.hardware.camera2.CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE]
        if (ss == null || ln.focal <= 0f || ln.aperture <= 0f) { focusWheel.title = "FOCUS"; return }
        val f = ln.focal.toDouble(); val n = ln.aperture.toDouble()
        val coc = Math.hypot(ss.width.toDouble(), ss.height.toDouble()) / 1500.0 / overlay.zoom
        val hyp = f * f / (n * coc) + f                        // mm
        fun m(mm: Double) = if (mm >= 1000) String.format(Locale.US, "%.1fm", mm / 1000) else "${(mm / 10).roundToInt()}cm"
        val d = cam.focusD.toDouble()
        if (lenses.getOrNull(lensIdx)?.focusCal == 0) {
            // Lens reports focus only as a position, not a distance: no depth-of-field numbers.
            focusWheel.title = "FOCUS  ·  ${fmtDist(cam.focusD)}  ·  hyperfocal ${m(hyp)}"; focusWheel.invalidate(); return
        }
        val text = if (d <= 0.0005) "∞ · sharp from ${m(hyp / 2)}" else {
            val s = 1000.0 / d
            val near = s * (hyp - f) / (hyp + s - 2 * f)
            val far = if (s < hyp) s * (hyp - f) / (hyp - s) else Double.POSITIVE_INFINITY
            "sharp ${m(near)} – ${if (far.isInfinite()) "∞" else m(far)}"
        }
        focusWheel.title = "FOCUS  ·  $text  ·  hyperfocal ${m(hyp)}"
        focusWheel.invalidate()
    }

    // ---------------- merge modes ----------------

    /** Frames a timed ND will get: back-to-back frames, at most ~24 per second (burst rate). */
    private fun ndFrames(totalMs: Int, exp: Long): Int =
        ceil(totalMs * 1e6 / max(exp, if (totalMs >= 1000) MERGE_NS else FRAME_NS)).toInt().coerceAtLeast(2)

    private var ndEnd = 0L
    private var ndFinishing = false
    /** Counts down a timed ND capture and stops it at the end (the frames so far are merged). */
    private val ndTick: Runnable = object : Runnable { override fun run() {
        if (ndEnd == 0L) return
        val left = ndEnd - System.currentTimeMillis()
        if (!seqRunning) { ndEnd = 0L; return }
        if (left <= 0) {
            // Time's up: stop shooting now. Frames already captured still get merged, but the counter stops here.
            ndEnd = 0L; ndFinishing = true; cam.cancel()
            overlay.exposureEnd = 0L; overlay.invalidate()
            shutter.progress = 1f; Sounds.shutter(prefs.soundStyle, 0L)
            center.textSize = Tok.SUBTITLE; center.text = "Saving…"
            return
        }
        overlay.exposureTotal = prefs.ndTotalMs.toLong(); overlay.exposureEnd = ndEnd; overlay.invalidate()
        shutter.busy = true; shutter.progress = 1f - left.toFloat() / prefs.ndTotalMs
        main.postDelayed(this, 100)
    } }

    private var multiSession: MergeSession? = null
    private var multiTaken = 0
    private lateinit var ghost: ImageView

    /** Creates a MergeSession with the settings, progress display and saving of the result. */
    private fun newMerge(mode: MergeMode, total: Int, align: Boolean, blend: Blend, baselineEv: Double, label: String, dark: ShortArray? = null, group: Int = 1, gain: Double = 1.0): MergeSession {
        // Motion protection belongs to the sharp results; ND, trails and long exposures want the blur.
        val ghost = when (mode) { MergeMode.HDR -> prefs.mergeGhost; MergeMode.NIGHT -> if (align) 1 else 0; MergeMode.CLEAN -> prefs.mergeGhost.coerceAtLeast(1); else -> 0 }
        val opts = MergeOpts(prefs.mergeBits, prefs.mergeFine, prefs.hdrBlend, prefs.hdrOpen, mode == MergeMode.NIGHT && prefs.nightStars && !align, dark, prefs.detailSharp, group, gain)
        val ms = MergeSession(mode, total, align, ghost, blend, baselineEv, opts)
        cam.attach(ms, meta(ms), label) { d, t ->
            // Late progress after the sequence ended (timed ND stops early, so d never reaches t): don't redraw it.
            if ((ndFinishing || !seqRunning && mode == MergeMode.ND) && d < t) return@attach
            if (fbPlan != null && d < t) return@attach            // focus bracket shows its own frame / distance counter
            center.textSize = Tok.SUBTITLE
            center.text = if (d >= t) (if (mode == MergeMode.DETAIL) "Building 4× the pixels…" else "Saving…") else if (mode == MergeMode.ND && prefs.ndTotalMs > 0) "ND · $d frames" else "${mode.label}  $d / $t"
            if (d >= t) main.postDelayed({ if (!seqRunning) { center.text = ""; center.textSize = Tok.SUBTITLE } }, 2500)
        }
        return ms
    }

    /** An exposure longer than the lens allows: n frames back to back, added together into one 16-bit DNG. */
    private fun stackedLong(ln: Lens, exp: Long, iso: Int) {
        if (!canMerge(ln)) return
        val n = ceil(exp.toDouble() / ln.expMax).toInt().coerceAtLeast(2)
        val per = exp / n
        val ms = newMerge(MergeMode.LONG, n, prefs.mergeAlign, Blend.ADD, 0.0, "LONG${fmtShutter(exp).replace("\"", "s").replace("/", "-")}")
        Sounds.shutter(prefs.soundStyle, exp)                           // opening click now, closing click at the end
        overlay.exposureTotal = exp / 1_000_000; overlay.exposureEnd = System.currentTimeMillis() + exp / 1_000_000; overlay.invalidate()
        launch(List(n) { ShotSpec(per, iso, null, "") }, ms, feedback = false)
    }

    // ---------------- motion / lightning trigger ----------------

    private var trigArmed = false
    private var trigArmedAt = 0L
    private var trigLastFire = 0L
    private var trigCount = 0

    /** Motion / lightning trigger: starts watching. */
    private fun armTrigger() {
        if (cam.analyzer.motionSink != null && trigArmed) return
        trigArmed = true; trigArmedAt = System.currentTimeMillis(); trigCount = 0
        shutter.busy = true; shutter.progress = -1f
        center.textSize = Tok.SUBTITLE; center.text = "Armed · waiting for ${listOf("motion", "lightning", "motion or lightning")[prefs.trigType]}"
        cam.analyzer.motionSink = { changed, jump -> main.post { onMotion(changed, jump) } }
        armSleep()
    }

    /** Motion / lightning trigger: stops watching. */
    private fun disarmTrigger() {
        trigArmed = false
        cam.analyzer.motionSink = null
        if (center.text.startsWith("Armed")) { center.text = ""; center.textSize = Tok.SUBTITLE }
    }

    /** Called for every analysed frame while the trigger watches: shoots when enough blocks changed or the light jumped. */
    private fun onMotion(changed: Float, jump: Float) {
        if (!trigArmed || seqRunning) return
        val now = System.currentTimeMillis()
        if (now - trigArmedAt < 800 || now - trigLastFire < 1500) return
        val motionThr = when (prefs.trigSens) { 0 -> 0.10f; 1 -> 0.04f; else -> 0.015f }
        val flashThr = when (prefs.trigSens) { 0 -> 0.30f; 1 -> 0.15f; else -> 0.07f }
        val motion = prefs.trigType != 1 && changed >= motionThr
        val flash = prefs.trigType != 0 && jump >= flashThr
        if (!motion && !flash) return
        trigLastFire = now; trigCount++
        val (exp, iso, _) = cam.planned()
        val ln = lenses.getOrNull(lensIdx) ?: return
        val e = exp.coerceAtMost(ln.expMax)
        val tag = String.format(Locale.US, "_TRIG%03d", trigCount)
        seqRunning = true; seqTotal = prefs.trigShots; seqDone = 0; seqIsMerge = false
        Sounds.shutter(prefs.soundStyle, e)
        cam.capture(List(prefs.trigShots) { ShotSpec(e, iso, null, tag) }, meta())
        center.text = "Armed · $trigCount triggered (${if (flash) "flash" else "motion"})"
    }

    // ---------------- holy-grail interval exposure ----------------

    private var tlEv = Double.NaN

    /** Smooths exposure between timelapse frames (max 1/6 stop per frame) so sunsets don't flicker or jump. */
    private fun smoothInterval(ln: Lens, exp: Long, iso: Int): Pair<Long, Int> {
        if (!prefs.tlSmooth || prefs.mode == ExpMode.M) return exp to iso
        val target = Math.log(exp.toDouble() * iso) / Math.log(2.0)
        tlEv = if (tlEv.isNaN()) target else tlEv + (target - tlEv).coerceIn(-1.0 / 6, 1.0 / 6)
        val product = Math.pow(2.0, tlEv)
        val maxExp = minOf(ln.expMax, prefs.intervalSec * 800_000_000L)
        var e = (product / iso).toLong().coerceIn(ln.expMin, maxExp)
        val i = (product / e).roundToInt().coerceIn(ln.isoMin, ln.isoMax)
        if (i == ln.isoMax || i == ln.isoMin) e = (product / i).toLong().coerceIn(ln.expMin, maxExp)
        return e to i
    }

    /** Whether this lens can deliver what merging needs (RAW and manual exposure), with a message if not. */
    private fun canMerge(ln: Lens): Boolean {
        if (!prefs.format.raw || !ln.raw) { toast("Merge modes need RAW. Switch the format to RAW or RAW+JPG."); return false }
        // Merging keeps a few full-size working pictures in the app's memory, which some phones with very large
        // RAW files (50 MP+) can't hold.
        val mode = when (prefs.drive) { Drive.CLEAN, Drive.AEB -> MergeMode.HDR; Drive.TRAILS -> MergeMode.TRAILS; Drive.NIGHT -> MergeMode.NIGHT; Drive.DETAIL -> MergeMode.DETAIL; Drive.LOWNOISE -> MergeMode.CLEAN; Drive.FOCUS -> MergeMode.FOCUS; else -> MergeMode.ND }
        val need = ln.megapixels * 1e6 * Stacker.bytesPerPixel(mode, prefs.nightStars && !prefs.nightAlign)
        if (need > Runtime.getRuntime().maxMemory() * 0.7) { toast("This lens's RAW files are too large to merge on this phone (${ln.megapixels.roundToInt()} MP)."); return false }
        // Earlier merges that are still working hold their pictures: starting another on top would fill the memory.
        val rt = Runtime.getRuntime(); fun free() = rt.maxMemory() - (rt.totalMemory() - rt.freeMemory())
        if (need > free()) { System.gc(); if (need > free()) { toast("${Crash.RAM}: wait for the last photo to finish merging"); return false } }
        return true
    }

    /** Chooses the exposures of the merging drive modes and starts them. */
    private fun runMerge(ln: Lens, exp: Long, iso: Int) {
        if (!canMerge(ln)) return
        when (prefs.drive) {
            Drive.CLEAN -> {
                val f = drFrames(ln, exp, iso)
                // The first frame is the reference; the DNG still opens at the metered brightness.
                val refEv = Math.log(f[0].first.toDouble() * f[0].second / (exp.toDouble() * iso)) / Math.log(2.0)
                val ms = newMerge(MergeMode.HDR, f.size, prefs.mergeAlign, Blend.AVERAGE, -refEv, "MERGE${f.size}"); ms.keepFrames = prefs.hdrKeep
                launch(f.mapIndexed { i, s -> ShotSpec(s.first, s.second, null, if (prefs.hdrKeep) String.format(Locale.US, "_M%02d", i + 1) else "") }, ms)
            }
            Drive.ND -> {
                val total = prefs.ndTotalMs
                if (total > 0) {
                    // Shoot continuously for the chosen time, then merge everything captured.
                    // Under 1 s: a fixed number of back-to-back frames. From 1 s: keep shooting until the time is up.
                    val timed = total >= 1000
                    val n = if (timed) 60_000 else ndFrames(total, exp)
                    val ms = newMerge(MergeMode.ND, n, prefs.mergeAlign, Blend.AVERAGE, 0.0, "ND" + ndLabel(total).replace("/", "-"))
                    launch(List(n) { ShotSpec(exp, iso, null, "") }, ms)
                    if (timed) { ndEnd = System.currentTimeMillis() + total; main.post(ndTick) }
                } else {
                    val n = 1 shl prefs.ndStops
                    val ms = newMerge(MergeMode.ND, n, prefs.mergeAlign, Blend.AVERAGE, 0.0, "ND${prefs.ndStops}")
                    launch(List(n) { ShotSpec(exp, iso, null, "") }, ms)
                }
            }
            Drive.TRAILS -> {
                val (e, i) = trailFrame(ln, exp, iso)
                val n = ((prefs.trailsSec * 1e9) / max(e, 33_000_000L)).roundToInt().coerceIn(2, 20_000)
                val ms = newMerge(MergeMode.TRAILS, n, prefs.mergeAlign, Blend.LIGHTEN, 0.0, "TRAILS")
                launch(List(n) { ShotSpec(e, i, null, "") }, ms)
            }
            Drive.NIGHT -> {
                val q = nightPlan(ln)
                // Two stops stay in reserve, so lamps and bright stars can still be recovered in an editor; the rest is real brightness.
                val open = min(q.lift, 2.0)
                val ms = newMerge(MergeMode.NIGHT, q.frames, prefs.nightAlign, Blend.AVERAGE, open, "NIGHT${prefs.nightSec}s",
                    darkFrame.takeIf { darkKey == darkKeyFor(ln, q.exp, q.iso) }, q.group, Math.pow(2.0, q.lift - open))
                launch(List(q.frames) { ShotSpec(q.exp, q.iso, null, "") }, ms)
            }
            Drive.LOWNOISE -> {
                val q = lowPlan(ln, exp, iso)
                val ms = newMerge(MergeMode.CLEAN, q.frames, true, Blend.AVERAGE, q.lift, "LOWNOISE")
                launch(List(q.frames) { ShotSpec(q.exp, q.iso, null, "") }, ms)
            }
            Drive.DETAIL -> {
                val n = prefs.detailFrames; val (e, i) = steady(ln, exp, iso, 2.5)
                val ms = newMerge(MergeMode.DETAIL, n, true, Blend.AVERAGE, 0.0, "DETAIL")
                // All frames stay in memory until the end: only as many as fit.
                val fit = min(n, ms.maxQueue - 1)
                if (fit < 4) { toast("Not enough free memory for high resolution. Close some apps and try again."); ms.stop(); return }
                if (fit < n) ms.limit(fit)
                launch(List(fit) { ShotSpec(e, i, null, "") }, ms)
            }
            Drive.MULTI -> {
                val ms = multiSession ?: newMerge(MergeMode.MULTI, prefs.multiFrames, false, Blend.values()[prefs.multiBlend], 0.0, "MULTI").also { multiSession = it; multiTaken = 0 }
                val k = ++multiTaken
                launch(listOf(ShotSpec(exp, iso, null, "")), ms)
                if (k >= ms.total) { multiSession = null; main.postDelayed({ ghost.setImageDrawable(null); ghost.visibility = View.GONE }, 400) }
                else toast("Multiple exposure: frame $k of ${ms.total} taken")
            }
            else -> {}
        }
    }

    /**
     * P mode, frames that will be averaged: a shutter short enough for a hand (1 / (focal length × [k])), with more ISO instead.
     * The noise averages out again, blur in every single frame wouldn't. Chosen shutter speeds (S, M) and ISO stay as they are.
     */
    private fun steady(ln: Lens, exp: Long, iso: Int, k: Double): Pair<Long, Int> {
        val e0 = exp.coerceAtMost(ln.expMax); if (prefs.mode != ExpMode.P || !ln.manual) return e0 to iso
        val want = (1e9 / (max(ln.eq, 24f) * k)).toLong(); if (e0 <= want) return e0 to iso
        val top = min(min(ln.isoGain, 3200), iso * 6).coerceAtLeast(iso); val light = e0.toDouble() * iso
        val i = (light / want).coerceAtMost(top.toDouble()); return (light / i).toLong().coerceIn(ln.expMin, ln.expMax) to i.roundToInt()
    }

    /** Frames of a low noise photo: shutter and ISO of each, how many, and how many stops darker than metered they are (made up for when the RAW opens). */
    private class LowPlan(val exp: Long, val iso: Int, val frames: Int, val lift: Double)
    /**
     * Low noise in P mode. Blur by a shaking hand can't be taken out of a photo any more, noise can: so the shutter gets half the time of the
     * usual rule for hands (1 / focal length, zoom counted), the ISO goes as high as the sensor really amplifies, then the frames may be up to
     * two stops darker, and only what is still missing makes the shutter longer. Up to twice as many frames collect the light that short ones lose.
     */
    private fun lowPlan(ln: Lens, exp: Long, iso: Int): LowPlan {
        val n = prefs.lowFrames; val e0 = exp.coerceAtMost(ln.expMax); if (prefs.mode != ExpMode.P || !ln.manual) return LowPlan(e0, iso, n, 0.0)
        val hand = max(ln.eq, 24f) * prefs.zoom.coerceIn(1f, 3f); val want = 1e9 / (hand * 2); if (e0 <= want) return LowPlan(e0, iso, n, 0.0)
        val light = e0.toDouble() * iso; val top = max(ln.isoGain, iso)
        val i = (light / want).coerceAtMost(top.toDouble()).roundToInt()
        val missing = light / i / want                                       // how many times too dark at the wanted shutter
        val e = (want * max(1.0, missing / 4)).toLong().coerceIn(ln.expMin, e0)
        val lift = (Math.log(light / (e.toDouble() * i)) / Math.log(2.0)).coerceAtLeast(0.0)
        val old = min(e0.toDouble(), 1e9 / hand)                              // the usual rule: the light it would collect is the goal
        return LowPlan(e, i, (n * old / e).roundToInt().coerceIn(n, max(n, min(2 * n, 32))), if (lift < 0.05) 0.0 else lift)
    }

    /** Slow modes are for one photo: when it is taken, the next press is a normal one again (Settings: Return to Single). */
    private fun backToSingle() {
        val slow = prefs.drive in setOf(Drive.ND, Drive.TRAILS, Drive.NIGHT, Drive.MULTI, Drive.FOCUS, Drive.INTERVAL, Drive.TRIGGER)
        if (!prefs.backToSingle || !slow || seqRunning || intervalRunning || trigArmed || multiSession != null) return
        prefs.drive = Drive.SINGLE; updateTopBar(); toast("Drive mode is back to Single")
    }

    /**
     * Shutter and ISO of one light-trails frame. Many short frames at high ISO leave gaps in the lines and burn the
     * lights out, so the same brightness is reached with about 1 s at a low ISO: a passing light then crosses a pixel
     * in a fraction of the frame and stays coloured. "Light" darkens the whole a little more or less.
     */
    private fun trailFrame(ln: Lens, exp: Long, iso: Int): Pair<Long, Int> {
        if (!prefs.trailAuto || !ln.manual) return exp.coerceIn(ln.expMin, ln.expMax) to iso
        val light = exp.toDouble() * iso * Math.pow(2.0, listOf(-2.0, -1.0, 0.0)[prefs.trailLight.coerceIn(0, 2)])
        var e = min(if (prefs.trailsSec <= 5) 5e8 else 1e9, ln.expMax.toDouble())
        if (light / e < ln.isoMin) e = light / ln.isoMin                                   // too bright for a long frame
        if (light / e > ln.isoGain) e = min(light / ln.isoGain, min(4e9, ln.expMax.toDouble()))
        return e.toLong().coerceIn(ln.expMin, ln.expMax) to (light / e).roundToInt().coerceIn(ln.isoMin, ln.isoMax)
    }

    // ---- dark frames for the night stack ----

    /** Frames of a night photo: shutter and ISO of each, how many, how many are bundled for finding stars, and stops still missing to the chosen exposure. */
    private class NightPlan(val exp: Long, val iso: Int, val frames: Int, val group: Int, val lift: Double)
    /**
     * Phones allow only short single exposures (a Galaxy S25 Ultra 1/6 s on its main lens). So the total time is filled with frames as
     * long as the lens allows, but no longer than stars stay round, and the photo is brought to the brightness of the chosen shutter speed.
     */
    private fun nightPlan(ln: Lens): NightPlan {
        val (want, iso, _) = cam.planned(); val follow = prefs.nightStars && !prefs.nightAlign
        val round = Stars.sharpSeconds(ln.eq) * 1e9
        val e = min(want, if (follow) min(ln.expMax.toDouble(), round).toLong() else ln.expMax).coerceAtLeast(ln.expMin)
        // Bundles of up to two seconds, less with long lenses, where the sky moves faster through the picture.
        val group = if (follow) (min(2e9, round / 6) / e).toInt().coerceIn(1, 60) else 1
        val n = ceil(max(prefs.nightSec * 1e9, want.toDouble()) / max(e, 33_000_000L)).toInt().coerceIn(4, 1500)
        return NightPlan(e, iso, (n + group - 1) / group * group, group, (Math.log(want.toDouble() / e) / Math.log(2.0)).coerceAtLeast(0.0))
    }
    /** What a night photo will consist of, under the status line. */
    private fun refreshNightNote() {
        if (prefs.drive != Drive.NIGHT) return
        val ln = lenses.getOrNull(lensIdx) ?: return; val q = nightPlan(ln)
        setNote("star", "${q.frames} × ${fmtShutter(q.exp)}" + if (q.lift > 0.1) " · bright as ${fmtShutter((q.exp * Math.pow(2.0, q.lift)).toLong())}" else "")
    }

    private var darkFrame: ShortArray? = null
    private var darkKey = ""
    /** Dark frames only fit the same lens, shutter and ISO: this names the combination. */
    private fun darkKeyFor(ln: Lens, exp: Long, iso: Int) = "${ln.key}|$iso|${exp / 1_000_000}"

    /** Frames with the lens covered: they show only the sensor's own glow and hot pixels, for this exact shutter and ISO. */
    private fun takeDark() {
        val ln = lenses.getOrNull(lensIdx) ?: return
        if (seqRunning || !canMerge(ln)) return
        val q = nightPlan(ln); val e = q.exp; val iso = q.iso
        if (prefs.mode != ExpMode.M) { toast("Set M mode first, so the night photo uses the same shutter and ISO"); return }
        themedDialog(this, "Take dark frames", "Cover the lens completely with your hand or put the phone face up on a table.\n\n8 frames of ${fmtShutter(e)} at ISO $iso. They are subtracted from your next night photos with the same settings, which removes glow and hot pixels.", ok = "Start") {
            takingDark = true
            val ms = newMerge(MergeMode.DARK, 8, false, Blend.AVERAGE, 0.0, "DARK")
            ms.onDark = { d -> main.post { darkFrame = d; darkKey = darkKeyFor(ln, e, iso); center.text = ""; buildModePanel(); toast("Dark frames ready. Uncover the lens and take the night photo") } }
            launch(List(8) { ShotSpec(e, iso, null, "") }, ms)
        }
    }

    /** Shows the previous multiple-exposure frame faintly over the preview. */
    private fun updateGhost() {
        val ms = multiSession ?: return
        val j = ms.lastJpeg ?: return
        Thread {
            val bmp = runCatching { android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(java.nio.ByteBuffer.wrap(j))) { d, info, _ ->
                d.setTargetSampleSize(maxOf(1, maxOf(info.size.width, info.size.height) / 1600)); d.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE } }.getOrNull()
            main.post { if (multiSession === ms && bmp != null) { ghost.setImageBitmap(bmp); ghost.visibility = View.VISIBLE } }
        }.start()
    }

    /** Starts the chosen drive mode with the planned exposure. */
    private fun runDrive() {
        val ln = lenses.getOrNull(lensIdx) ?: return
        val (exp, iso, _) = cam.planned()
        when (prefs.drive) {
            Drive.CLEAN, Drive.ND, Drive.TRAILS, Drive.MULTI, Drive.NIGHT, Drive.DETAIL, Drive.LOWNOISE -> runMerge(ln, exp, iso)
            Drive.TRIGGER -> armTrigger()
            Drive.SINGLE -> if (exp > ln.expMax * 1.05) stackedLong(ln, exp, iso) else launch(listOf(ShotSpec(exp, iso, null, "")))
            Drive.AEB -> {
                val specs = aeb(ln, exp, iso)
                if (prefs.aebMerge && prefs.format.raw && ln.raw && ln.megapixels * 1.2e7 < Runtime.getRuntime().maxMemory() * 0.7) {
                    val ms = newMerge(MergeMode.HDR, specs.size, true, Blend.AVERAGE, 0.0, "HDR"); ms.keepFrames = true
                    launch(specs, ms)
                } else launch(specs)
            }
            Drive.FOCUS -> {
                if (!ln.canFocus) { toast("This lens has fixed focus."); shutter.busy = false; return }
                if (beyondManual(ln)) {
                    // The stated manual limit is closer-blocked: try the other ways of setting focus on this lens.
                    val target = cam.lastFocusD
                    center.text = "Finding how to focus this close…"
                    cam.probeFocusRoutes(target) { route, reached ->
                        center.text = ""
                        if (reached >= target * 0.93f) {
                            closeReach = reached; setupWheels(ln)      // MF wheel now reaches this close too
                            toast("Close focus works on this lens through route ${route + 1} – shooting the bracket")
                            launchFocusBracket(ln, exp, iso)
                        } else {
                            shutter.busy = false
                            offerCloseLens(ln, target)
                        }
                    }
                    return
                }
                launchFocusBracket(ln, exp, iso)
            }
            Drive.INTERVAL -> {
                tlShots.clear(); tlWaiting = true; intervalRunning = true; intervalCount = 0; intervalStart = System.currentTimeMillis()
                intervalTotal = if (prefs.durationMin > 0) max(1, (prefs.durationMin * 60) / max(1, prefs.intervalSec)) else Int.MAX_VALUE
                shutter.busy = true
                intervalTick.run()
                intervalUi.run()
                armSleep()
            }
        }
    }

    /** Milliseconds as "1:20" or "3 s". */
    private fun fmtDur(ms: Long): String { val t = ms / 1000; return if (t >= 3600) String.format(Locale.US, "%d:%02d:%02d", t / 3600, t / 60 % 60, t % 60) else String.format(Locale.US, "%d:%02d", t / 60, t % 60) }

    private val intervalUi: Runnable = object : Runnable { override fun run() {
        if (!intervalRunning) {
            overlay.intervalText = null; overlay.intervalProgress = -1f; overlay.invalidate()
            tlEnd()
            if (sleeping && !seqRunning) { wake(); toast("Timelapse finished: $intervalCount shots") }
            else if (sleeping) main.postDelayed(this, 500)
            return
        }
        val now = System.currentTimeMillis()
        val nextIn = (intervalStart + intervalCount.toLong() * prefs.intervalSec * 1000L - now).coerceAtLeast(0)
        val sb = StringBuilder("Interval ${prefs.intervalSec}s  ·  shot $intervalCount")
        if (intervalTotal != Int.MAX_VALUE) {
            val totalMs = prefs.durationMin * 60_000L
            sb.append("/$intervalTotal  ·  ${fmtDur(totalMs - (now - intervalStart))} left")
            overlay.intervalProgress = ((now - intervalStart).toFloat() / totalMs).coerceIn(0f, 1f)
            shutter.progress = overlay.intervalProgress
        } else { sb.append("  ·  ${fmtDur(now - intervalStart)} elapsed"); overlay.intervalProgress = -1f; shutter.progress = -1f }
        sb.append("  ·  next ${(nextIn + 999) / 1000}s")
        overlay.intervalText = sb.toString(); overlay.invalidate()
        if (sleeping) sleepView.text = sb.toString().replace("  ·  ", "\n")
        main.postDelayed(this, 250)
    } }

    // ---- timelapse video ----

    /** Photos of the running timelapse, for its video. */
    private val tlShots = ArrayList<GalleryEntry>()
    private var tlWaiting = false
    private var tlMaking = false
    /** Timelapse over: once the last photo is written, make the video. Runs on even if the camera screen is left. */
    private fun tlEnd() {
        if (!tlWaiting) return
        if (seqRunning || cam.pendingSaves.get() > 0) { main.postDelayed({ tlEnd() }, 400); return }
        tlWaiting = false; val l = tlShots.toList(); tlShots.clear()
        if (prefs.tlVideo == 0) return
        if (l.size < prefs.tlFps / 2) { if (l.size > 1) toast("Too few photos for a video (${l.size})"); return }
        if (tlMaking) return
        tlMaking = true; val big = prefs.tlVideo == 2; val fps = prefs.tlFps; val folder = prefs.folderName; val app = applicationContext; var shown = 0L
        toast("Making the video…")
        Thread {
            val r = runCatching { TimelapseVideo.make(app, l.mapNotNull { TimelapseVideo.source(it, big) }, if (big) 2160 else 1080, fps, folder, l[0].name + "_VIDEO") { n ->
                val t = now(); if (t - shown > 500) { shown = t; main.post { if (tlMaking && !shootingNow()) { overlay.intervalText = "Video ${n * 100 / l.size} %"; overlay.invalidate() } } } } }
            main.post { tlMaking = false; if (!intervalRunning) { overlay.intervalText = null; overlay.invalidate() }
                pill(r.fold({ String.format(Locale.US, "Video saved in Movies/%s (%.1f s)", folder, l.size / fps.toFloat()) }, { "Video failed: ${it.message}" }), long = true) }
        }.start()
    }

    private val intervalTick: Runnable = object : Runnable { override fun run() {
        if (!intervalRunning) return
        if (seqRunning) { main.postDelayed(this, 200); return }
        val ln0 = lenses.getOrNull(lensIdx)
        val (exp0, iso0, _) = cam.planned()
        if (intervalCount == 0) tlEv = Double.NaN
        val (exp, iso) = if (ln0 != null) smoothInterval(ln0, exp0.coerceAtMost(ln0.expMax), iso0) else exp0 to iso0
        intervalCount++
        seqRunning = true; seqTotal = 1; seqDone = 0
        if (exp < 250_000_000L && !sleeping) Sounds.shutter(prefs.soundStyle, exp)
        cam.capture(listOf(ShotSpec(exp, iso, null, String.format(Locale.US, "_TL%04d", intervalCount))), meta())
        if (intervalCount >= intervalTotal) {
            intervalRunning = false
            main.postDelayed({ if (!seqRunning) { shutter.busy = false; shutter.progress = -1f } }, 1500)
            return
        }
        val nextAt = intervalStart + intervalCount.toLong() * prefs.intervalSec * 1000L
        main.postDelayed(this, max(0L, nextAt - System.currentTimeMillis()))
    } }

    /** The exposures of a bracketing series, normal one first. */
    private fun aeb(ln: Lens, exp: Long, iso: Int): List<ShotSpec> {
        val n = prefs.aebFrames; val step = prefs.aebStepThirds / 3.0
        val order = mutableListOf(0)
        for (k in 1..n / 2) { order.add(-k); order.add(k) }
        return order.map { k ->
            val ev = k * step
            val target = exp.toDouble() * iso * Math.pow(2.0, ev)
            var e = (exp * Math.pow(2.0, ev)).toLong()
            var i = iso
            if (e > ln.expMax) { e = ln.expMax; i = (target / e).roundToInt() }
            if (e < ln.expMin) { e = ln.expMin; i = (target / e).roundToInt() }
            i = i.coerceIn(ln.isoMin, ln.isoMax)
            ShotSpec(e, i, null, String.format(Locale.US, "_AEB%+.1f", ev))
        }
    }

    private var fbOn = false
    /** Focus distance of every frame of the running focus bracket (for the on-screen counter). */
    private var fbPlan: List<Float>? = null
    private var fbNoteText = ""

    /** Dioptres as a distance: 2 → 50 cm, 0 → ∞. */
    private fun fmtDist(d: Float): String = lenses.getOrNull(lensIdx)?.distLabel(d, compact = true) ?: "?"

    /** "1.2 m → 35 cm" for the planned focus bracket, from the current focus; notes when the lens limit is reached early. */
    private fun refreshFbNote() {
        if (!fbOn) return
        if (seqRunning && fbPlan != null) return          // while shooting, the range stays as planned
        val ln = lenses.getOrNull(lensIdx) ?: return
        if (!ln.canFocus) { setNote("fb", "fixed-focus lens"); return }
        if (beyondManual(ln)) {
            setNote("fb", "closer than this lens's stated manual range (${ln.distLabel(ln.minFocus, true)}) – will try other focus control when you shoot", true); fbNoteText = ""; return }
        val hiLim = max(ln.minFocus, closeReach)
        val start = (if (cam.manualFocus) cam.focusD else cam.lastFocusD).coerceIn(0f, hiLim)
        val step = prefs.fbStepCenti / 100f * (if (prefs.fbTowardNear) 1 else -1)
        val rawEnd = start + (prefs.fbCount - 1) * step
        val end = rawEnd.coerceIn(0f, hiLim)
        val sb = StringBuilder(fmtDist(start)).append(" → ").append(fmtDist(end))
        if (rawEnd != end) {
            // Frames after the limit would all be at the same distance.
            val useful = (abs((end - start) / step).toInt() + 1).coerceAtMost(prefs.fbCount)
            sb.append(" · limit after ").append(useful).append(" frames")
        }
        val t = "focus " + sb.toString()
        if (t != fbNoteText) { fbNoteText = t; setNote("fb", t, rawEnd != end) }
    }

    /**
     * Autofocus can take some lenses (this phone's 111 mm) closer than their manual focus range: the camera
     * clamps hand-set focus at the stated minimum, so a bracket can't start at such a subject.
     */
    private fun beyondManual(ln: Lens) = !cam.manualFocus && cam.lastFocusD > max(ln.minFocus, closeReach) * 1.03f

    /**
     * This lens can't be focused by hand as close as the subject: offer the next wider lens that can,
     * cropped to the same framing (fewer pixels, same picture), keeping the focus bracket setup.
     */
    private fun offerCloseLens(ln: Lens, target: Float) {
        val same = lenses.indices.filter { lenses[it].facing == ln.facing && lenses[it].canFocus && lenses[it].eq > 0 && lenses[it].eq < ln.eq - 1 }
        // Prefer the longest lens whose manual range reaches the subject (dioptres only comparable when reported as distances).
        val reaches = same.filter { lenses[it].focusCal == 0 || ln.focusCal == 0 || lenses[it].minFocus >= target * 1.05f }
        val pick = (reaches.ifEmpty { same }).maxByOrNull { lenses[it].eq }
        if (pick == null) { toast("This lens can't be focused by hand closer than ${ln.distLabel(ln.minFocus, true)}, and there's no wider lens to switch to."); return }
        val alt = lenses[pick]; val zoom = (ln.eq / alt.eq).coerceAtLeast(1f)
        themedDialog(this, "Too close for ${ln.label} by hand",
            "Autofocus reaches your subject, but this lens can only be set by hand down to ${ln.distLabel(ln.minFocus, true)}.\n\n" +
            "Switch to ${alt.label} cropped to ${ln.eq.roundToInt()} mm framing? It focuses closer by hand; the crop has fewer pixels (×${String.format(Locale.US, "%.1f", zoom)} crop).",
            ok = "Switch") {
            openLens(pick, zoom)
            toast("Tap your subject to focus, then shoot the bracket")
        }
    }

    /** Closest focus reached by hand on this lens (when a route beats its stated minimum), else 0. */
    private var closeReach = 0f

    /** Starts focus bracketing, with merging if set. */
    private fun launchFocusBracket(ln: Lens, exp: Long, iso: Int) {
        val specs = focusBracket(ln, exp, iso)
        if (prefs.fbMerge && prefs.format.raw && ln.raw && ln.megapixels * 1.9e7 < Runtime.getRuntime().maxMemory() * 0.7) {
            val ms = newMerge(MergeMode.FOCUS, specs.size, true, Blend.AVERAGE, 0.0, "STACK"); ms.keepFrames = true
            launch(specs, ms)
        } else launch(specs)
    }

    /** The focus positions of a series, from the present focus in even dioptre steps. */
    private fun focusBracket(ln: Lens, exp: Long, iso: Int): List<ShotSpec> {
        val hiLim = max(ln.minFocus, closeReach)
        val start = (if (cam.manualFocus) cam.focusD else cam.lastFocusD).coerceIn(0f, hiLim)
        val step = prefs.fbStepCenti / 100f * (if (prefs.fbTowardNear) 1 else -1)
        val specs = List(prefs.fbCount) { i ->
            ShotSpec(exp, iso, (start + i * step).coerceIn(0f, hiLim), String.format(Locale.US, "_FB%02d", i + 1))
        }
        fbPlan = specs.map { it.focusD ?: 0f }
        return specs
    }

    // ---------------- controls ----------------

    /** Hotkey: next exposure mode. */
    private fun cycleMode() {
        prefs.mode = ExpMode.values()[(prefs.mode.ordinal + 1) % ExpMode.values().size]
        cam.mode = prefs.mode; updateTopBar()
        lenses.getOrNull(lensIdx)?.let { layoutWheels(it) }
        cam.updatePreview(); refreshInfo()
    }

    /** Hotkey: next drive mode. */
    private fun cycleDrive() { prefs.drive = Drive.values()[(prefs.drive.ordinal + 1) % Drive.values().size]; updateTopBar()
        toast(when (prefs.drive) {
            Drive.AEB -> "AEB: ${prefs.aebFrames} frames, ${evLabel(prefs.aebStepThirds)} EV steps"
            Drive.FOCUS -> "Focus bracket: ${prefs.fbCount} frames, ${prefs.fbStepCenti / 100f} dpt steps"
            Drive.INTERVAL -> "Interval: every ${prefs.intervalSec}s for ${if (prefs.durationMin == 0) "until stopped" else "${prefs.durationMin} min"}"
            else -> "Single shot" }) }

    /** Hotkey: next self-timer. */
    private fun cycleTimer() { val opts = listOf(0, 2, 3, 5, 10); prefs.timer = opts[(opts.indexOf(prefs.timer) + 1) % opts.size]; updateTopBar() }
    /** Hotkey: next file format. The camera has to start again, because it sends other pictures then. */
    private fun cycleFormat() { prefs.format = Format.values()[(prefs.format.ordinal + 1) % Format.values().size]; updateTopBar(); cam.close(); openedFormat = null; maybeOpen() }
    /** Hotkey: next photo shape. */
    private fun cycleRatio() { prefs.ratio = Ratio.values()[(prefs.ratio.ordinal + 1) % Ratio.values().size]; updateTopBar(); overlay.invalidate() }
    /** Cut files to the chosen shape, or only show the frame. */
    private fun toggleCrop() { prefs.cropOn = !prefs.cropOn; updateTopBar(); toast(if (prefs.cropOn) "Crop ON: files are cropped (DNG keeps all pixels, crop is a flag)" else "Crop OFF: frame lines only, full image saved") }
    /** Hotkey: next composition guide. */
    private fun cycleGuide() { prefs.guide = Guide.values()[(prefs.guide.ordinal + 1) % Guide.values().size]; applyAids(); updateTopBar(); toast(prefs.guide.label) }
    /** Menu of the Hist button: histogram, waveform, RGB parade, vectorscope or nothing. */
    private fun pickScope() = themedMenu(histBtn, listOf(Mi("Off", !prefs.histogram) { prefs.histogram = false; applyAids(); toast("Scope off") }) +
        Scope.values().map { s -> Mi(s.label, prefs.histogram && s == prefs.scope) { prefs.scope = s; prefs.histogram = true; applyAids(); toast(s.hint) } })
    /** Menu of the Guide button. */
    private fun pickGuide() = themedMenu(gridBtn, Guide.values().map { g -> Mi(g.label, g == prefs.guide) { prefs.guide = g; applyAids(); updateTopBar(); toast(if (g == Guide.NONE) "Guide off" else "${g.label}: lines to help you compose. They aren't in the photo") } })

    /**
     * Phone turned: icons and labels turn to stay upright (the screen layout itself stays put, like a camera).
     * Read-outs in the preview, menus, messages and dialogs follow too.
     */
    private fun applyUiRotation() {
        val r = (360 - deviceOrientation) % 360
        Theme.uiRot = r; turnFaces()
        overlay.hudRot = r
        val target = if (r > 180) r - 360f else r.toFloat()      // -90, 0, 90, 180: shortest turn
        val views = listOf<View>(modeBtn, driveBtn, timerBtn, fmtBtn, ratioBtn, presetBtn, thumb, flipBtn, lookBtn, resetBtn, ecoBtn, dotBtn, assistBtn, center)
        views.forEach { v -> v.animate().rotation(target).setDuration(220).start() }
        topBar.findViewWithTag<View>("settings")?.animate()?.rotation(target)?.setDuration(220)?.start()
        placeFocusMap(); scrubList?.invalidate(); filterStrip.turn(); lensStrip.invalidate(); infoTurned()
    }

    /** Held sideways, the info line is drawn along the long side with the other read-outs instead of under the lens numbers. */
    private fun infoTurned() { val side = Theme.uiRot % 180 != 0; info.visibility = if (side) View.INVISIBLE else View.VISIBLE; overlay.infoText = if (side) info.text.toString() else null; overlay.invalidate() }

    /** Opens or closes the white balance panel. */
    private fun toggleWbPanel() {
        if (wbPanel.visibility == View.VISIBLE) { wbPanel.visibility = View.GONE; return }
        wbPad.set(prefs.wbKelvin, prefs.wbTint); updateWbLabel()
        wbPanel.visibility = View.VISIBLE
    }
    /** Text of the white balance button. */
    private fun updateWbLabel() {
        wbLabel.text = if (prefs.wbManual) String.format(Locale.US, "%d K   Tint %+d", prefs.wbKelvin, prefs.wbTint)
            else "${AWB_MODES.firstOrNull { it.first == prefs.awb }?.second ?: "AWB"} – drag the pad for manual"
    }
    /** Automatic white balance or one of the camera's presets. */
    private fun setWbPreset(mode: Int) {
        prefs.wbManual = false; prefs.awb = mode
        cam.wbManual = false; cam.awbMode = mode; cam.updatePreview(); updateTopBar(); updateWbLabel()
    }
    /** White balance from the kelvin and tint wheels. */
    private fun setWbManual() {
        val first = !prefs.wbManual
        prefs.wbManual = true
        cam.wbKelvin = prefs.wbKelvin; cam.wbTint = prefs.wbTint; cam.wbManual = true
        if (first) cam.calibrateWb() else cam.updatePreview()
        updateTopBar(); updateWbLabel()
    }

    /** Hotkey: next way of measuring light. */
    private fun cycleMetering() {
        prefs.metering = (prefs.metering + 1) % 3; cam.metering = prefs.metering; cam.updatePreview(); applyAids(); syncSpotLink()
        toast(when (prefs.metering) { 1 -> "Center-weighted metering"; 2 -> "Spot metering (tap to move)"; else -> "Matrix metering (whole frame)" })
    }

    private val FOCALS = intArrayOf(14, 16, 18, 20, 21, 24, 28, 35, 40, 50, 58, 70, 75, 85, 90, 100, 105, 120, 135, 150, 180, 200, 250, 300, 400, 500)
    /** Crop zoom of the present lens. [snap]: rests on whole steps, [fromStrip]: the lens strip already shows it. */
    private fun setZoom(z: Float, snap: Boolean, fromStrip: Boolean = false) {
        val ln = lenses.getOrNull(lensIdx) ?: return
        var v = z.coerceIn(1f, 4f)
        if (v < 1.03f) v = 1f
        if (snap && v > 1f && ln.eq > 0) {
            val mm = ln.eq * v
            FOCALS.firstOrNull { abs(it - mm) / mm < 0.04f }?.let { v = (it / ln.eq).coerceIn(1f, 4f) }
            if (prefs.haptics) overlay.buzz(HapticFeedbackConstants.CLOCK_TICK)
        }
        overlay.zoom = v; prefs.zoom = v
        if (v <= 1.01f && !prefs.cropOn) { overlay.cropX = 0f; overlay.cropY = 0f }
        applyCropStyle()
        updateZoomLabel(); overlay.invalidate(); refreshInfo(); updateDof()
        if (!fromStrip && (snap || stripItems.isNotEmpty())) syncStrip()
    }
    /** Text and frame of the present crop. */
    private fun updateZoomLabel() {
        val ln = lenses.getOrNull(lensIdx) ?: return
        overlay.zoomLabel = if (ln.eq > 0) "${(ln.eq * overlay.zoom).roundToInt()}mm" else String.format(Locale.US, "%.1f×", overlay.zoom)
    }

    /** Hotkey: between autofocus and manual focus. */
    private fun toggleFocus() { setFocusMode((cam.focusMode + 1) % 4); if (cam.focusMode == 2) pill(mfInfo(), long = true) }

    /** Distances the focus wheel reaches on this lens, and why it ends there. */
    private fun mfInfo(): String {
        val ln = lenses.getOrNull(lensIdx) ?: return Help.focus[2]; val near = max(ln.minFocus, closeReach)
        if (ln.focusCal == 0) return "MF on the ${ln.label} lens: from its closest point to infinity. This lens doesn't report distances, so the wheel shows percent"
        val best = lenses.filter { it.facing == ln.facing && it.canFocus && it.focusCal != 0 }.maxByOrNull { it.minFocus }
        return "MF on the ${ln.label} lens: ${ln.distLabel(near)} to infinity. It can't go closer, because the glass inside the lens can't move further." +
            if (best != null && best !== ln && best.minFocus > near * 1.15f) " Closest lens: ${best.label}, from ${best.distLabel(best.minFocus)}" else ""
    }

    /** AF-C area (center / matrix / face priority): drops any tapped point and uses the area. */
    private fun setFocusArea(a: Int) {
        prefs.focusArea = a; cam.focusArea = a
        if (cam.focusMode != 0) setFocusMode(0)
        clearFocusPoint()
        applyAids()
    }

    /** Remove the focus point: AF-C/AF-T go back to the chosen area, AF-S always keeps a point (back to center). */
    private fun clearFocusPoint() {
        stopTracking()
        if (cam.focusMode == 1) { placeFocus(overlay.width / 2f, overlay.height / 2f); return }
        overlay.focusPoint = null; overlay.invalidate(); nameAf()
        cam.resetFocus()
    }

    /** Changes between AF-C, AF-S, MF and AF-T and tidies up what the old one left (point, tracking, magnifier). */
    private fun setFocusMode(next: Int) {
        val ln = lenses.getOrNull(lensIdx) ?: return
        if (!ln.canFocus) { toast("Fixed-focus lens"); return }
        if (next == 2 && cam.focusMode != 2) {
            val d = cam.lastFocusD
            focusWheel.setIndex(focusValues.indices.minByOrNull { abs(focusValues[it] - d) } ?: 0)
            cam.focusD = focusValues[focusWheel.index]; prefs.focusD = cam.focusD
        }
        if (next == 2 && cam.focusMode != 2) mfPoint = overlay.focusPoint
        if (next != 2 && cam.focusMode == 2) {
            // Back to autofocus: the box returns where it was, or where linked spot metering was put meanwhile.
            overlay.focusPoint = overlay.exposePoint?.takeIf { prefs.metering == 2 && prefs.spotLinked } ?: mfPoint
            mfPoint = null
        }
        mfLook = null
        if (next != 3) stopTracking()
        else { toast("AF-T: tap a subject to track it"); overlay.focusPoint?.let { startTracking(it.x, it.y) } }
        cam.focusMode = next; prefs.focusMode = next
        if (next != 2) { magPinned = false; magnify(false) }
        applyAids(); syncSpotLink(); layoutWheels(ln); cam.updatePreview()
        when (next) {
            0 -> overlay.focusPoint?.let { focusAt(it.x, it.y) } ?: cam.resetFocus()
            1 -> overlay.focusPoint?.let { focusAt(it.x, it.y) } ?: placeFocus(overlay.width / 2f, overlay.height / 2f)
        }
    }

    /** Lenses facing the same way as the current one, in focal-length order. */
    private fun sameFacing(): List<Int> {
        val f = lenses.getOrNull(lensIdx)?.facing ?: return emptyList()
        return lenses.indices.filter { lenses[it].facing == f }
    }

    /** One stop on the lens strip: a real lens (zoom 1) or a crop of the widest lens that covers it. */
    private class StripItem(val lens: Int, val zoom: Float, val crop: Boolean, val label: String, val mm: Float = 0f)
    /** Lenses and fixed crops; [stripItems] may hold one more: the focal length in use, when it lies between two of them. */
    private var stripBase: List<StripItem> = emptyList()
    private var stripItems: List<StripItem> = emptyList()
    private val CROP_STEPS = intArrayOf(18, 21, 28, 35, 40, 50, 58, 85, 105, 135, 200, 300, 400, 600)

    /** Fills the lens strip with the lenses and the crop steps between them. */
    private fun updateLensStrip() {
        stripIdx = sameFacing()
        val items = ArrayList<StripItem>()
        for ((k, li) in stripIdx.withIndex()) {
            val l = lenses[li]
            items.add(StripItem(li, 1f, false, if (l.eq > 0) "${l.eq.roundToInt()}" else l.label, l.eq))
            if (!prefs.cropInStrip || l.eq <= 0f) continue
            val nextEq = stripIdx.getOrNull(k + 1)?.let { lenses[it].eq } ?: Float.MAX_VALUE
            for (mm in CROP_STEPS) {
                val z = mm / l.eq
                if (z > 1.12f && z <= 4f && mm < nextEq * 0.93f) items.add(StripItem(li, z, true, "$mm", mm.toFloat()))
            }
        }
        stripBase = items; if (stripItems.isEmpty()) stripItems = items
        syncStrip()
        lensStrip.visibility = if (items.size > 1) View.VISIBLE else View.GONE
    }

    /** Puts the strip on the item matching the current lens + crop zoom. */
    private var pendingLens = Runnable {}

    /** Moves the lens strip to the lens and crop in use. */
    private fun syncStrip() {
        if (lensStrip.busy) return
        val ln = lenses.getOrNull(lensIdx) ?: return; val base = stripBase; if (base.isEmpty()) return
        val flow = pinchMm > 0f && prefs.pinchMode == 2
        val z = pendingZoom ?: overlay.zoom; val mm = if (flow) pinchMm else ln.eq * z
        // On a lens or a fixed crop (within 2.5 %)? Otherwise the exact focal length gets its own circle between its neighbours.
        val hit = base.indices.filter { flow || base[it].lens == lensIdx }.minByOrNull { if (mm > 0) abs(Math.log((base[it].mm.coerceAtLeast(1f) / mm).toDouble())) else abs(base[it].zoom - z).toDouble() }
        val near = hit != null && (mm <= 0f || abs(base[hit].mm / mm - 1) < 0.025f)
        val items: List<StripItem>; val at: Int
        if (near || ln.eq <= 0f) { items = base; at = hit ?: 0 }
        else { val k = base.indexOfFirst { it.mm > mm }.let { if (it < 0) base.size else it }
            items = base.toMutableList().apply { add(k, StripItem(lensIdx, z, true, "${mm.roundToInt()}", mm)) }; at = k }
        stripItems = items
        lensStrip.setItems(items.map { it.label }, items.map { it.crop }, items.mapIndexed { i, it -> if (items.size > base.size && i == at) "now" else "${it.lens}/${it.label}" }, at)
    }

    /** A number in the lens strip was chosen: opens the lens or sets the crop. */
    private fun pickStripItem(it: StripItem) {
        if (it.lens != lensIdx) openLens(it.lens, it.zoom) else setZoom(it.zoom, snap = false, fromStrip = true)
        main.post { syncStrip() }          // the circle of an exact focal length goes once another one is chosen
    }

    /** Next / previous lens on the same side (used by swipe and key hotkeys). */
    private fun switchLens(d: Int) {
        if (lenses.isEmpty()) return
        val same = sameFacing()
        val target = if (lensIdx + d in lenses.indices && lenses[lensIdx + d].facing == lenses[lensIdx].facing) lensIdx + d
            else if (abs(d) == 1 && same.size > 1) same[(same.indexOf(lensIdx) + d + same.size) % same.size] else (lensIdx + d).coerceIn(0, lenses.size - 1)
        openLens(target)
    }

    /** Crop zoom to apply once the new lens is running (see onCameraReady). */
    private var pendingZoom: Float? = null

    // Pinching through the real lenses (Settings, off by default): the focal length follows the fingers and the
    // longest lens that isn't too tight takes over.
    private var pinchMm = 0f
    /** Focal length of the lens whose picture is on the screen (still the old one while the next lens starts). */
    private var shownEq = 0f
    private val pinchSwitch: Runnable = Runnable { pinchLens() }
    /** The lenses a pinch may change to, by focal length. */
    private fun pinchLenses() = sameFacing().filter { lenses[it].eq > 0f }
    /** Fingers are on the picture. */
    private var pinching = false
    /** Two fingers on the picture: remembers the zoom to start from. */
    private fun pinchStart() {
        val ln = lenses.getOrNull(lensIdx); pinching = true
        pinchMm = if (prefs.pinchLens && ln != null && ln.eq > 0f && !seqRunning && !intervalRunning && countdown == null && pickHi == null && pinchLenses().size > 1)
            ln.eq * (pendingZoom ?: overlay.zoom) else 0f
    }

    override fun onFaces(faces: List<android.graphics.RectF>) { overlay.faces = faces }
    /** The app's own face search needs the picture upright, however the phone is held. */
    private fun turnFaces() { val ln = lenses.getOrNull(lensIdx) ?: return; cam.analyzer.mirrored = ln.front; cam.analyzer.faces.turn = ln.sensorOrientation + (if (ln.front) Theme.uiRot else -Theme.uiRot) }

    /** The lens that fits the focal length reached by pinching: the longest one that is not too tight. */
    private fun pinchTarget(): Int = if (lenses[lensIdx].eq * 0.97f <= pinchMm && pinchMm <= lenses[lensIdx].eq) lensIdx else pinchLenses().filter { lenses[it].eq <= pinchMm * 1.01f }.maxByOrNull { lenses[it].eq } ?: pinchLenses().minByOrNull { lenses[it].eq } ?: lensIdx
    /** Continuous zoom: new focal length from the fingers; opens the next lens when its own is reached. */
    private fun pinchTo(factor: Float) {
        val eqs = pinchLenses().map { lenses[it].eq }
        pinchMm = (pinchMm * factor).coerceIn(eqs.min(), eqs.max() * 4f)
        if (!seqRunning) { center.textSize = 20f; center.text = "${pinchMm.roundToInt()} mm" }
        val flow = prefs.pinchMode == 2
        val t = pinchTarget(); val z = pinchMm / lenses[lensIdx].eq
        if (flow) {
            // The next lens is opened the moment its focal length is reached. Until its first picture comes, the last one
            // of the old lens keeps growing or shrinking with the fingers. One at a time: onCameraReady goes on from there.
            if (pendingZoom != null) { if (t == lensIdx) pendingZoom = z.coerceIn(1f, 4f) }
            else if (t != lensIdx) openLens(t, pinchMm / lenses[t].eq)
            else setZoom(z, snap = false)
            if (pendingZoom != null && shownEq > 0) { texture.zoomTo((pinchMm / shownEq).coerceIn(0.35f, 12f)); texture.requestRender(); syncStrip() }
            return
        }
        if (t == lensIdx) { main.removeCallbacks(pinchSwitch); if (pendingZoom != null) pendingZoom = z.coerceIn(1f, 4f) else setZoom(z, snap = false) }
        else { if (pendingZoom == null) setZoom(z, snap = false); main.removeCallbacks(pinchSwitch); main.postDelayed(pinchSwitch, 160) }
    }
    /** Continuous zoom, a lens has just started: is it still the right one? */
    private fun pinchGoOn() { if (prefs.pinchMode != 2 || pinchMm <= 0f) return; val t = pinchTarget(); if (t != lensIdx) openLens(t, pinchMm / lenses[t].eq) else if (!pinching) { pinchMm = 0f; syncStrip() } }
    /** Pinch zoom "Switch lenses": changes when the next real lens fits. */
    private fun pinchLens() {
        if (pinchMm <= 0f || seqRunning || intervalRunning) return
        if (pendingZoom != null) { main.postDelayed(pinchSwitch, 60); return }       // the last lens is still starting
        val t = pinchTarget()
        if (t != lensIdx) openLens(t, pinchMm / lenses[t].eq)
    }
    /** Fingers lifted: rests on the exact focal length and shows it in the strip. */
    private fun pinchEnd() {
        pinching = false; main.removeCallbacks(pinchSwitch); center.text = ""; center.textSize = Tok.SUBTITLE
        val t = pinchTarget()
        if (prefs.pinchMode == 2 && pendingZoom != null) return                  // onCameraReady finishes it
        if (t != lensIdx) { if (pendingZoom != null) main.postDelayed(pinchSwitch, 60) else pinchLens() } else if (pendingZoom == null) setZoom(pinchMm / lenses[lensIdx].eq, snap = true)
        if (pendingZoom == null && t == lensIdx) { pinchMm = 0f; syncStrip() }
    }

    /** Changes to lens number [i] with this crop zoom. */
    private fun openLens(i: Int, zoom: Float = 1f) {
        endPick()
        closeReach = 0f; cam.focusRoute = 0
        if (i == lensIdx && openedFormat != null) { setZoom(zoom, snap = false); return }
        val target = zoom.coerceIn(1f, 4f)
        val prev = lenses.getOrNull(lensIdx); val next = lenses.getOrNull(i)
        // Bridge: until the new lens delivers frames, show the old lens cropped to the new focal length,
        // so the view keeps getting tighter instead of jumping wide.
        if (pendingZoom == null) shownEq = prev?.eq ?: 0f          // otherwise the screen still shows an earlier camera
        val bridge = if (prev != null && next != null && prev.facing == next.facing && prev.eq > 0 && next.eq > 0)
            (next.eq * target / prev.eq).coerceIn(1f, 10f) else 1f
        pendingZoom = target; prefs.zoom = target
        overlay.cropX = 0f; overlay.cropY = 0f
        overlay.zoom = bridge
        if (prefs.pinchMode == 2 && next != null && next.eq > 0f && shownEq > 0f) texture.zoomTo((next.eq * target / shownEq).coerceIn(0.35f, 12f)) else texture.zoomTo(if (prefs.framed) 1f else bridge)
        overlay.zoomLabel = next?.takeIf { it.eq > 0 }?.let { "${(it.eq * target).roundToInt()}mm" } ?: ""
        overlay.invalidate()
        lenses.getOrNull(lensIdx)?.let { lastIdxByFacing[it.facing] = lensIdx }
        lensIdx = i
        wbPanel.visibility = View.GONE
        magPinned = false; magnify(false)
        val wasTracking = overlay.focusTracking
        stopTracking()
        if (wasTracking) overlay.focusTracking = true      // restart on the new lens once it runs (onCameraReady)
        openedFormat = null; maybeOpen()                   // open() ends the old lens itself, or keeps the camera open
    }

    /** Front ↔ back camera; the back one returns to the lens used last. */
    private fun flip() {
        val cur = lenses.getOrNull(lensIdx) ?: return
        val other = if (cur.facing == CameraMetadata.LENS_FACING_FRONT) CameraMetadata.LENS_FACING_BACK else CameraMetadata.LENS_FACING_FRONT
        val target = lastIdxByFacing[other]?.takeIf { lenses.getOrNull(it)?.facing == other }
            ?: lenses.indices.filter { lenses[it].facing == other }.let { c ->
                if (other == CameraMetadata.LENS_FACING_BACK) c.minByOrNull { abs(lenses[it].eq - 24f) } else c.firstOrNull() }
        if (target == null) { toast("No ${if (other == CameraMetadata.LENS_FACING_FRONT) "front" else "back"} camera available"); return }
        flipBtn.animate().rotationBy(180f).setDuration(260).start()
        openLens(target)
    }

    /** List of all lenses. */
    private fun pickLens() = dropdown(flipBtn, lenses.map { it.describe() }, lensIdx, "All lenses") { i -> openLens(i) }

    // ---------------- dropdowns ----------------

    /** Lists on the camera screen never cover the lens numbers. */
    private fun dropdown(anchor: View, items: List<String>, checked: Int = -1, title: String? = null, onPick: (Int) -> Unit) =
        com.photocamultra.dropdown(anchor, items, checked, title, lensStrip, onPick)

    /** List of exposure modes. */
    private fun pickMode() { val names = listOf("P – Program", "S – Shutter priority", "ISO – ISO priority", "M – Manual")
        themedMenu(modeBtn, ExpMode.values().map { m -> Mi(names[m.ordinal], m == prefs.mode, help = Help.modeHelp[m]) { setExpMode(m); tellMode() } }, keepClear = lensStrip) }
    /** Short message that explains the exposure mode. */
    private fun tellMode() = toast(Help.mode[prefs.mode] ?: "")
    /** Changes P, S, ISO or M and shows the wheels for it. */
    private fun setExpMode(m: ExpMode) {
        endPick()
        prefs.mode = m; cam.mode = prefs.mode; updateTopBar()
        lenses.getOrNull(lensIdx)?.let { l -> layoutWheels(l) }; cam.updatePreview(); refreshInfo()
    }

    private var scrubList: ScrubList? = null

    /**
     * Press and hold (~0.3 s), then slide along the long side of the phone, away from the top bar: the options are
     * listed beside the finger and the one level with it is picked on release. Back on the bar = no change.
     * A quick tap is left to the view's normal click (the dropdown). [split]: a line sets the first option (none, standard) apart.
     */
    private fun holdScrub(v: View, labels: () -> List<String>, cur: () -> Int, up: Boolean = false, live: ((Int) -> Unit)? = null, split: Boolean = false, apply: (Int) -> Unit) {
        var downX = 0f; var lastY = 0f; var scrubbing = false; var start = 0; var idx = 0
        val loc = IntArray(2)
        fun pick(list: ScrubList): Int { previewFrame.getLocationOnScreen(loc); return list.indexAt(lastY - loc[1], idx, start) }
        val begin = Runnable {
            val list = scrubList ?: ScrubList(this).also { scrubList = it; previewFrame.addView(it, FrameLayout.LayoutParams(-1, -1)) }
            val names = labels()
            scrubbing = true; start = cur(); idx = start; list.split = split && names.size > 1
            if (up) list.open(names, start, v.top - dp(4f), topBar.bottom + dp(6f), v.left - dp(16f), true)
            else list.open(names, start, topBar.bottom + dp(6f), previewFrame.height - dp(8f), v.right + dp(28f), false)
            idx = pick(list); list.index = idx; if (idx != start) live?.invoke(idx)
            v.isPressed = false; v.buzz(HapticFeedbackConstants.LONG_PRESS)
        }
        v.setOnTouchListener { _, e ->
            lastY = e.rawY
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { downX = e.rawX; scrubbing = false; main.postDelayed(begin, 300) }
                MotionEvent.ACTION_MOVE -> if (scrubbing) {
                    scrubList?.let { list ->
                        val ni = pick(list)
                        if (ni != idx) { idx = ni; list.index = ni; v.buzz(HapticFeedbackConstants.CLOCK_TICK); live?.invoke(ni) }
                    }
                    return@setOnTouchListener true
                } else if (abs(e.rawX - downX) > dp(12f)) main.removeCallbacks(begin)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    main.removeCallbacks(begin)
                    if (scrubbing) {
                        scrubbing = false; scrubList?.visibility = View.GONE; v.isPressed = false
                        if (idx != start) { if (e.actionMasked == MotionEvent.ACTION_UP) apply(idx) else live?.invoke(start) }
                        return@setOnTouchListener true
                    }
                }
            }
            false
        }
    }
    /** Menu of drive modes, with help and a way to their settings. */
    private fun pickDrive() { themedMenu(driveBtn, Drive.values().map { d -> Mi(d.long, d == prefs.drive, icon = d, help = Help.drive[d]) { setDrive(d) } } +
        Mi("Settings for these modes…", divider = true) { startActivity(Intent(this, SettingsActivity::class.java).putExtra("page", "Drive modes").putExtra("at", SettingsActivity.sectionOf(prefs.drive))) }, keepClear = lensStrip) }
    /** Changes the drive mode, builds its panel and explains it. */
    private fun setDrive(d: Drive) {
        if (d != Drive.MULTI && multiSession != null) { multiSession = null; ghost.visibility = View.GONE; toast("Multiple exposure discarded") }
        prefs.drive = d; updateTopBar()
        when (d) {
            Drive.CLEAN -> toast("HDR merge: highlights ${evLabel(drHi())} EV, shadows ${evLabel(drLo())} EV, ${if (prefs.mergeAlign) "handheld OK" else "tripod"}")
            Drive.ND -> toast(if (prefs.ndTotalMs > 0) "ND: total ${ndLabel(prefs.ndTotalMs)} – set it on the ND TOTAL wheel" else "ND ${prefs.ndStops} stops: ${1 shl prefs.ndStops} frames averaged · turn the ND TOTAL wheel to set a time")
            Drive.TRAILS -> toast("Light trails: lights draw lines for ${prefs.trailsSec} s. Use a tripod")
            Drive.MULTI -> toast("Multiple exposure: ${prefs.multiFrames} frames, ${Blend.values()[prefs.multiBlend].label}. Press the shutter for each frame.")
            Drive.NIGHT -> toast("Night: ${prefs.nightSec} s of light" + if (prefs.nightAlign) ", handheld" else (if (prefs.nightStars) ", stars followed" else "") + ". Use a tripod and M mode")
            Drive.TRIGGER -> toast("Trigger: press the shutter to start watching, again to stop")
            Drive.LOWNOISE -> toast("Low noise: ${prefs.lowFrames} frames averaged into one clean RAW, handheld")
            Drive.DETAIL -> toast("High resolution: ${prefs.detailFrames} frames, twice the width and height. Hold the phone in your hands")
            else -> toast(Help.driveShort[d] ?: d.long)
        }
    }
    private val TIMERS = listOf(0, 2, 3, 5, 10)
    /** List of self-timer times. */
    private fun pickTimer() = dropdown(timerBtn, TIMERS.map { if (it == 0) "Timer off" else "$it seconds" }, TIMERS.indexOf(prefs.timer)) {
        prefs.timer = TIMERS[it]; updateTopBar(); toast(if (prefs.timer == 0) "Timer off" else "The photo is taken ${prefs.timer} seconds after you press the shutter") }
    /** List of file formats. */
    private fun pickFormat() = dropdown(fmtBtn, Format.values().map { it.label }, prefs.format.ordinal) {
        if (prefs.format != Format.values()[it]) { prefs.format = Format.values()[it]; updateTopBar(); cam.close(); openedFormat = null; maybeOpen() }
        toast(Help.format[prefs.format] ?: "") }
    /** List of photo shapes, and whether files are cut to them. */
    private fun pickRatio() {
        val items = Ratio.values().map { it.label } + (if (prefs.cropOn) "✂ Crop files: ON" else "✂ Crop files: OFF (frame lines only)")
        dropdown(ratioBtn, items) { i ->
            if (i == Ratio.values().size) toggleCrop() else { prefs.ratio = Ratio.values()[i]; updateTopBar(); overlay.invalidate()
                toast("${prefs.ratio.label}: " + if (prefs.cropOn) "photos are cropped to this shape" else "frame lines only, the whole picture is saved") } }
    }
    /** Menu of focus modes and areas. */
    private fun pickFocus() {
        val ln = lenses.getOrNull(lensIdx) ?: return
        if (!ln.canFocus) { toast("Fixed-focus lens"); return }
        val fm = cam.focusMode
        val area = listOf("Center area", "Wide area (auto)", "Face priority").mapIndexed { i, s -> Mi(s, i == prefs.focusArea) { setFocusArea(i); toast(Help.area[i]) } }
        themedMenu(afBtn, listOf(
            Mi("AF-C  continuous", fm == 0, sub = area) { if (cam.focusMode != 0) setFocusMode(0); toast(Help.focus[0]) },
            Mi("AF-S  single", fm == 1) { setFocusMode(1); toast(Help.focus[1]) },
            Mi("AF-T  tracking", fm == 3, sub = listOf(
                Mi("Normal", !prefs.trackSticky) { prefs.trackSticky = false; cam.analyzer.sticky = false },
                Mi("Persistent", prefs.trackSticky) { prefs.trackSticky = true; cam.analyzer.sticky = true; toast("Persistent: holds on through blur, turns and things passing in front") })) { if (cam.focusMode != 3) setFocusMode(3); toast(Help.focus[3]) },
            Mi("MF  manual", fm == 2, divider = true) { setFocusMode(2); pill(mfInfo(), long = true) },
        ), title = "Focus mode")
    }
    /** Menu of the ways to measure light. */
    private fun pickMetering() {
        fun setM(it: Int) {
            prefs.metering = it; cam.metering = it; cam.updatePreview(); applyAids()
            if (it == 2 && prefs.spotLinked && !cam.manualFocus && overlay.focusPoint == null) placeFocus(overlay.width / 2f, overlay.height / 2f)
            syncSpotLink(); toast(Help.metering[it])
        }
        val link = listOf(
            Mi("Linked to the AF point", prefs.spotLinked) { prefs.spotLinked = true; setM(2) },
            Mi("Separate AE point", !prefs.spotLinked) { prefs.spotLinked = false; setM(2); toast("Drag the ☀ circle to set the exposure; tap to focus") })
        themedMenu(mtrBtn, listOf(
            Mi("Matrix (evaluative)", prefs.metering == 0) { setM(0) },
            Mi("Center-weighted average", prefs.metering == 1) { setM(1) },
            Mi("Spot", prefs.metering == 2, sub = link) { if (prefs.metering != 2) setM(2) },
        ), title = "Exposure metering")
    }

    /** Colour looks (filters): live in the preview, baked into JPEGs, written as Lightroom settings into DNGs. */
    private class FilterChoice(val name: String, val look: Look, val lut: String, val about: String)
    /** Is this the filter now? */
    private fun FilterChoice.inUse() = if (lut.isNotEmpty()) prefs.activeLut == lut else prefs.activeLut.isEmpty() && prefs.look == look
    /** Natural first, then the visible looks and personal LUTs (and whichever is in use). */
    private fun filterChoices(): List<FilterChoice> =
        (Look.values().map { FilterChoice(it.label, it, "", if (it.isNone) "Standard: no filter, the camera's own colours" else "${it.label}: ${it.about}") } +
            CubeLut.names(this).map { FilterChoice(it, Look.NATURAL, it, "$it: your own filter. In JPGs, not in RAW files") })
            .filter { it.look.isNone && it.lut.isEmpty() || it.inUse() || !prefs.isHidden(if (it.lut.isNotEmpty()) "lut:${it.lut}" else it.look.name) }
    /** Uses a film look or LUT for preview and photos. */
    private fun useFilter(f: FilterChoice) { if (f.lut.isEmpty()) prefs.look = f.look; prefs.activeLut = f.lut; applyAids() }

    /** Filters in a row across the short side; stays open while trying them, closes with the button or a tap outside. */
    private fun pickLook() {
        if (filterStrip.visibility == View.VISIBLE) { closeFilters(); return }
        val live = prefs.filterPreviews && !prefs.eco
        val items = filterChoices().map { f -> FilterStrip.Item(f.name, f.lut.isNotEmpty(), f.inUse(),
            { if (f.lut.isNotEmpty()) CubeLut.load(this, f.lut)?.table else if (f.look.isNone) null else f.look.table }) { useFilter(f); toast(f.about) } }
        filterStrip.show(listOf(FilterStrip.Item("Effects…", false, false, { null }, picture = false) { pickFx() }) + items + FilterStrip.Item("Manage…", false, false, { null }, picture = false) {
            closeFilters(); startActivity(Intent(this, SettingsActivity::class.java).putExtra("page", "Filters & LUTs")) })
        wbPanel.visibility = View.GONE
        filterStrip.visibility = View.VISIBLE
        if (!live) return
        if (cam.analysisRunning) { cam.analyzer.thumbZoom = overlay.zoom; cam.analyzer.thumbSink = { px, s -> filterStrip.feed(px, s) } }
        else Thread {
            // Phones that can't run the extra live picture: the last photo shows the filters instead.
            val u = GalleryStore.list(this).firstOrNull()?.display ?: return@Thread
            val b = Thumbs.decode(this, u, 160) ?: return@Thread
            val k = minOf(b.width, b.height); val sq = android.graphics.Bitmap.createScaledBitmap(android.graphics.Bitmap.createBitmap(b, (b.width - k) / 2, (b.height - k) / 2, k, k), 72, 72, true)
            val px = IntArray(72 * 72); sq.getPixels(px, 0, 72, 0, 0, 72, 72); filterStrip.feed(px, 72)
        }.start()
    }
    /** Grain, halation and the rest, on top of the filter. */
    private fun pickFx() {
        val own = if (prefs.activeLut.isNotEmpty()) Look.NATURAL else prefs.look
        fun set(f: () -> Unit) { f(); prefs.fxOn = true; applyAids() }
        fun amount(t: String, cur: Int, film: Int, put: (Int) -> Unit) = Mi(t, prefs.fxOn && (cur > 1 || cur == 0 && film > 0),
            sub = FilmFx.LEVELS.mapIndexed { i, n -> Mi(if (i == 0) "$n (${if (film == 0) "none" else "$film %"})" else n, i == cur) { set { put(i) } } })
        themedMenu(lookBtn, listOf(
            amount("Grain", prefs.fxGrain, own.grain) { prefs.fxGrain = it }, amount("Halation", prefs.fxHalation, own.halation) { prefs.fxHalation = it },
            amount("Glow", prefs.fxGlow, own.glow) { prefs.fxGlow = it }, amount("Vignette", prefs.fxVignette, own.vignette) { prefs.fxVignette = it },
            Mi("Light leak", prefs.fxOn && prefs.fxLeak > 0, sub = listOf("Off", "Soft", "Strong").mapIndexed { i, n -> Mi(n, i == prefs.fxLeak) { set { prefs.fxLeak = i } } }),
            Mi("Dust and scratches", prefs.fxOn && prefs.fxDust > 0, sub = listOf("Off", "A little", "A lot").mapIndexed { i, n -> Mi(n, i == prefs.fxDust) { set { prefs.fxDust = i } } }),
            Mi("Date stamp", prefs.fxOn && prefs.fxDate) { val on = !(prefs.fxOn && prefs.fxDate); set { prefs.fxDate = on }; toast(if (on) "Orange date in the corner of the photo" else "Date stamp off") },
            Mi(if (prefs.fxOn) "All effects off" else "Effects on", divider = true) { prefs.fxOn = !prefs.fxOn; applyAids(); toast(if (prefs.fxOn) "Film effects on" else "Film effects off: colours only") }), title = "Film effects")
    }

    /** Hides the filter strip and stops making pictures for it. */
    private fun closeFilters() { cam.analyzer.thumbSink = null; if (::filterStrip.isInitialized) filterStrip.visibility = View.GONE }

    /** Menu of saved setups. */
    private fun pickPreset() {
        val names = Presets.names(this)
        val items = names + listOf("＋ Save current setup as preset…", "Manage presets…")
        dropdown(presetBtn, items, title = "Presets") { i ->
            when {
                i < names.size -> applyPreset(names[i])
                i == names.size -> savePresetDialog()
                else -> startActivity(Intent(this, SettingsActivity::class.java).putExtra("section", "presets"))
            }
        }
    }
    /** Asks for a name and saves the whole setup. */
    private fun savePresetDialog() {
        val e = themedEdit(this, hint = "e.g. Night tripod, Street 35mm")
        themedDialog(this, "Save preset", content = e, ok = "Save") { val n = e.text.toString().trim(); if (n.isNotEmpty()) { Presets.save(this, n); toast("Saved “$n”") } }
    }
    /** Loads a saved setup and brings camera and buttons in line. */
    private fun applyPreset(name: String) {
        val oldFormat = prefs.format; val oldLens = prefs.lensKey
        if (!Presets.apply(this, name)) return
        lenses.indexOfFirst { it.key == prefs.lensKey }.takeIf { it >= 0 }?.let { lensIdx = it }
        if (oldFormat != prefs.format || oldLens != prefs.lensKey) { cam.close(); openedFormat = null }
        loadPrefsIntoUi(); maybeOpen()
        lenses.getOrNull(lensIdx)?.let { setupWheels(it) }
        refreshInfo(); toast("Preset “$name”")
    }

    // ---------------- back to the default setup ----------------

    private var beforeReset: Map<String, Any?>? = null

    /** Whether a series, merge, timer or trigger is running. */
    private fun shootingNow() = seqRunning || intervalRunning || countdown != null || trigArmed

    /** Reset button: shooting settings back to normal, peaking and guides off. The old setup is kept for undoReset. */
    private fun resetSetup() {
        if (shootingNow()) { toast("Stop shooting first"); return }
        endPick()
        val f = prefs.format
        val before = prefs.resetShooting()
        // A second tap on an already reset camera keeps the first undo.
        if (beforeReset == null || before != defaultsSeen) beforeReset = before
        reloadSetup(f)
        defaultsSeen = prefs.shootingNow()
        toast("Settings reset – hold the button to undo")
    }
    private var defaultsSeen: Map<String, Any?>? = null

    /** Holding the reset button: brings the setup from before the reset back. */
    private fun undoReset() {
        val b = beforeReset ?: run { toast("Nothing to undo"); return }
        if (shootingNow()) { toast("Stop shooting first"); return }
        endPick()
        val f = prefs.format
        prefs.restoreShooting(b); prefs.format = f; beforeReset = null; defaultsSeen = null
        reloadSetup(f); toast("Settings restored")
    }

    /** Shooting settings were replaced as a whole: drop everything tied to the old ones and load the new ones. */
    private fun reloadSetup(oldFormat: Format) {
        if (multiSession != null) { multiSession = null; ghost.visibility = View.GONE }
        wbPanel.visibility = View.GONE
        magPinned = false; magnify(false)
        stopTracking()
        overlay.focusPoint = null; overlay.exposePoint = null; mfPoint = null;
        if (oldFormat != prefs.format) { cam.close(); openedFormat = null }
        loadPrefsIntoUi(); maybeOpen()
        setZoom(prefs.zoom, snap = false)
        val ln = lenses.getOrNull(lensIdx)
        if (ln?.canFocus == true && cam.focusMode == 1) placeFocus(overlay.width / 2f, overlay.height / 2f) else cam.resetFocus()
        syncSpotLink(); refreshInfo(); nameAf()
    }

    /** Does what a volume key or gesture is set to. */
    private fun perform(a: Action) {
        if (tutorial != null) return
        when (a) {
            Action.NONE -> {}
            Action.SHUTTER -> onShutter()
            Action.NEXT_LENS -> switchLens(1)
            Action.PREV_LENS -> switchLens(-1)
            Action.EV_UP, Action.EV_DOWN -> {
                val i = (evWheel.index + if (a == Action.EV_UP) 1 else -1).coerceIn(0, evThirdValues.size - 1)
                evWheel.setIndex(i); prefs.evThirds = evThirdValues[i]; applyEv(); refreshInfo(); toast("EV " + evLabel(prefs.evThirds))
            }
            Action.TOGGLE_ZEBRA -> { prefs.zebra = !prefs.zebra; applyAids() }
            Action.TOGGLE_FALSE_COLOR -> { prefs.falseColor = !prefs.falseColor; applyAids() }
            Action.TOGGLE_PEAKING -> { prefs.peaking = !prefs.peaking; applyAids() }
            Action.TOGGLE_FOCUS -> toggleFocus()
            Action.CYCLE_METERING -> cycleMetering()
            Action.RESET_ZOOM -> setZoom(1f, false)
            Action.CYCLE_GUIDE -> cycleGuide()
            Action.CYCLE_MODE -> { cycleMode(); toast("Mode " + prefs.mode.label) }
            Action.CYCLE_DRIVE -> cycleDrive()
            Action.CYCLE_RATIO -> { cycleRatio(); toast(prefs.ratio.label) }
            Action.TOGGLE_CROP -> toggleCrop()
            Action.TOGGLE_TIMER -> { prefs.timer = if (prefs.timer == 0) 2 else 0; updateTopBar() }
            Action.OPEN_GALLERY -> startActivity(Intent(this, GalleryActivity::class.java))
            Action.TOGGLE_HISTOGRAM -> { prefs.histogram = !prefs.histogram; applyAids() }
            Action.TOGGLE_LEVEL -> { prefs.level = !prefs.level; applyAids() }
        }
    }

    // ---------------- sleep during intervals ----------------

    private val sleepRunnable = Runnable { if (intervalRunning || trigArmed) sleep() }

    /** Starts the countdown to the dark screen during a timelapse. */
    private fun armSleep() {
        main.removeCallbacks(sleepRunnable)
        if ((intervalRunning || trigArmed) && prefs.sleepAfterSec > 0 && !sleeping) main.postDelayed(sleepRunnable, prefs.sleepAfterSec * 1000L)
    }

    /** Black screen while a timelapse goes on. */
    private fun sleep() {
        if (sleeping) return
        sleeping = true
        wbPanel.visibility = View.GONE
        sleepView.reset(); sleepView.text = overlay.intervalText ?: ""
        sleepView.visibility = View.VISIBLE
        sleepLight(false)
        texture.sleeping = true
        cam.analyzer.paused = !trigArmed      // the trigger still needs to watch the preview
        sensorManager?.unregisterListener(levelListener)
        if (Build.VERSION.SDK_INT >= 30) window.decorView.windowInsetsController?.let {
            it.hide(WindowInsets.Type.systemBars())
            it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        } else @Suppress("DEPRECATION") { window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY }
    }

    private val dimAgain = Runnable { if (sleeping) sleepLight(false) }
    /** Dark while nobody looks; [touched] = readable for some seconds, so the wake-up slider can be found. */
    private fun sleepLight(touched: Boolean) {
        main.removeCallbacks(dimAgain); sleepView.lit = touched
        window.attributes = window.attributes.apply { screenBrightness = if (touched) 0.5f else 0.05f }
        if (touched) main.postDelayed(dimAgain, 6000)
    }

    /** Screen back on after a swipe. */
    private fun wake() {
        main.removeCallbacks(sleepRunnable); main.removeCallbacks(dimAgain)
        if (!sleeping) return
        sleeping = false
        sleepView.visibility = View.GONE
        window.attributes = window.attributes.apply { screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE }
        texture.sleeping = false
        cam.analyzer.paused = false
        listenLevel(); armIdle()
        if (Build.VERSION.SDK_INT >= 30) window.decorView.windowInsetsController?.show(WindowInsets.Type.systemBars())
        else @Suppress("DEPRECATION") { window.decorView.systemUiVisibility = 0 }
    }

    // ---------------- battery saving ----------------

    private var ecoApplied = false
    private var idlePaused = false
    private var pausedView: TextView? = null
    private val idleRunnable = Runnable { idlePause() }

    /**
     * Battery saving without dimming: 60 Hz screen, a smaller and slower preview, less analysis, a slower level,
     * no live filter pictures, and the camera pauses when nobody touches the phone. Photos stay the same.
     */
    private fun applyEco() {
        val on = prefs.eco
        cam.eco = on; cam.analyzer.minGapMs = if (on) 250 else 60
        window.attributes = window.attributes.apply { preferredRefreshRate = if (on) 60f else 0f }
        ecoBtn.visibility = if (on) View.VISIBLE else View.GONE
        nameAf(); overlay.invalidate()
        if (on != ecoApplied) {
            ecoApplied = on; closeFilters(); listenLevel()
            // The preview size only changes when the camera reopens.
            if (openedFormat != null && !seqRunning && !intervalRunning) { cam.close(); openedFormat = null; maybeOpen() }
        }
        armIdle()
    }
    /** Starts the accelerometer for the level, slower in battery saving. */
    private fun listenLevel() {
        sensorManager?.unregisterListener(levelListener)
        sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let { sensorManager?.registerListener(levelListener, it, if (prefs.eco) SensorManager.SENSOR_DELAY_NORMAL else SensorManager.SENSOR_DELAY_UI) }
    }
    /** Starts the countdown to pausing the camera in battery saving. */
    private fun armIdle() {
        main.removeCallbacks(idleRunnable)
        if (resumed && prefs.eco && prefs.ecoPauseSec > 0 && !idlePaused) main.postDelayed(idleRunnable, prefs.ecoPauseSec * 1000L)
    }
    /** Closes the camera because nobody has touched the phone. */
    private fun idlePause() {
        if (!resumed || !prefs.eco || idlePaused) return
        if (tutorial != null || shootingNow() || shutter.busy || multiSession != null || overlay.focusTracking) { armIdle(); return }
        idlePaused = true; endPick(); closeFilters()
        pinching = false; pinchMm = 0f; cam.close(); openedFormat = null
        sensorManager?.unregisterListener(levelListener); main.removeCallbacks(statusTick); stopLocation()
        // Black needs no power on OLED, and the phone may now switch its screen off by itself.
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val v = pausedView ?: TextView(this).apply { setBackgroundColor(Color.BLACK); setTextColor(Tok.FAINT); textSize = Tok.BODY; gravity = Gravity.CENTER
            text = "Camera paused to save battery\n\nTap to continue"; isClickable = true; setOnClickListener { idleResume() } }.also { pausedView = it; addContentView(it, ViewGroup.LayoutParams(-1, -1)) }
        v.visibility = View.VISIBLE
    }
    /** Opens the camera again after a touch. */
    private fun idleResume() {
        if (!idlePaused) return
        idlePaused = false; pausedView?.visibility = View.GONE
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        listenLevel(); main.post(statusTick); startLocation(); maybeOpen(); armIdle()
    }

    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN || e.actionMasked == MotionEvent.ACTION_UP) armIdle()
        if (!sleeping && (intervalRunning || trigArmed) && e.actionMasked == MotionEvent.ACTION_DOWN) armSleep()
        return super.dispatchTouchEvent(e)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() { val t = tutorial; if (t != null) t.back() else if (filterStrip.visibility == View.VISIBLE) closeFilters() else if (pickHi != null) endPick() else if (!sleeping) @Suppress("DEPRECATION") super.onBackPressed() }

    // ---------------- hardware keys ----------------

    private val longHandled = HashSet<Int>()
    private var wokeByKey = 0
    private val pendingSingle = HashMap<Int, Runnable>()

    /** The three hotkeys (short, long, double) behind a key. */
    private fun keyHotkeys(code: Int): Triple<Hotkey, Hotkey, Hotkey>? = when (code) {
        KeyEvent.KEYCODE_VOLUME_UP -> Triple(Hotkey.VOL_UP, Hotkey.VOL_UP_LONG, Hotkey.VOL_UP_DOUBLE)
        KeyEvent.KEYCODE_VOLUME_DOWN -> Triple(Hotkey.VOL_DOWN, Hotkey.VOL_DOWN_LONG, Hotkey.VOL_DOWN_DOUBLE)
        KeyEvent.KEYCODE_CAMERA, KeyEvent.KEYCODE_FOCUS -> Triple(Hotkey.VOL_UP, Hotkey.VOL_UP_LONG, Hotkey.VOL_UP_DOUBLE)
        else -> null
    }

    override fun onKeyDown(code: Int, e: KeyEvent): Boolean {
        if (sleeping && keyHotkeys(code) != null) return true
        if (keyHotkeys(code) == null) return super.onKeyDown(code, e)
        if (idlePaused) { idleResume(); wokeByKey = code; return true }
        armIdle()
        if (e.repeatCount == 0) e.startTracking()
        return true
    }

    override fun onKeyLongPress(code: Int, e: KeyEvent): Boolean {
        val k = keyHotkeys(code) ?: return super.onKeyLongPress(code, e)
        if (sleeping || wokeByKey == code) return true
        longHandled.add(code); perform(prefs.hotkey(k.second)); return true
    }

    override fun onKeyUp(code: Int, e: KeyEvent): Boolean {
        val k = keyHotkeys(code) ?: return super.onKeyUp(code, e)
        if (sleeping) return true
        if (wokeByKey == code) { wokeByKey = 0; longHandled.remove(code); return true }
        if (longHandled.remove(code)) return true
        val dbl = prefs.hotkey(k.third)
        if (dbl == Action.NONE) { perform(prefs.hotkey(k.first)); return true }
        val p = pendingSingle.remove(code)
        if (p != null) { main.removeCallbacks(p); perform(dbl) }
        else {
            val r = Runnable { pendingSingle.remove(code); perform(prefs.hotkey(k.first)) }
            pendingSingle[code] = r; main.postDelayed(r, 320)
        }
        return true
    }

    // ---------------- level ----------------

    private val levelListener = object : SensorEventListener {
        override fun onSensorChanged(e: SensorEvent) {
            gx = gx * 0.85f + e.values[0] * 0.15f; gy = gy * 0.85f + e.values[1] * 0.15f
            overlay.rollDeg = Math.toDegrees(atan2(-gx.toDouble(), gy.toDouble())).toFloat()
            if (prefs.level) overlay.invalidate()
        }
        override fun onAccuracyChanged(s: Sensor?, a: Int) {}
    }
}
