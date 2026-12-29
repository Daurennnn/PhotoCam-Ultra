package com.photocamultra

import android.content.Context
import android.graphics.*
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.widget.OverScroller
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Screen units (dp) to pixels. */
fun Context.dp(v: Float): Float = v * resources.displayMetrics.density
/** Screen units (dp) to pixels. */
fun View.dp(v: Float): Float = context.dp(v)

/** All vibration goes through here (Settings → Vibration). */
object Haptics { @JvmStatic var on = true }
/** A short vibration, unless it is switched off. */
fun View.buzz(c: Int): Boolean = if (Haptics.on) performHapticFeedback(c) else false

/** Horizontal ruler-style scroll wheel. */
class WheelView(ctx: Context) : View(ctx) {
    var title = ""
    var labels: List<String> = emptyList()
        set(v) { field = v; index = index.coerceIn(0, max(0, v.size - 1)); pos = index * spacing; invalidate() }
    var majorEvery = 3
    var index = 0; private set
    var onChange: ((Int) -> Unit)? = null
    /** true while a finger is on the wheel */
    var onTouchState: ((Boolean) -> Unit)? = null
    var haptics = true
    /** Double-tap returns here (e.g. EV ±0). null = no default, double-tap does nothing. */
    var defaultIndex: Int? = null
    private var downX = 0f; private var downT = 0L; private var lastTapT = 0L

    /** Bigger steps, marks and numbers on tall wheels (button rows hidden). */
    private var k = 1f
    private var spacing = dp(14f)
    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        k = (h / dp(56f)).coerceIn(1f, 1.55f); spacing = dp(14f) * (1 + (k - 1) * 0.6f); scroller.forceFinished(true); pos = index * spacing
    }
    private var pos = 0f
    private val scroller = OverScroller(ctx)
    private var vt: VelocityTracker? = null
    private var lastX = 0f
    private val tick = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x99FFFFFF.toInt(); strokeWidth = dp(1.2f) }
    private val major = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt(); strokeWidth = dp(1.6f) }
    private val mark = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Theme.accent; strokeWidth = dp(2.5f) }
    private val big = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Theme.accent; textSize = dp(17f); textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD }
    private val small = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xAAFFFFFF.toInt(); textSize = dp(9.5f); textAlign = Paint.Align.CENTER }
    private val ttl = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Theme.alpha(Theme.soft, 0xCC); textSize = dp(10f) }

    /** Moves to a value without animation and without telling the listener. */
    fun setIndex(i: Int) {
        index = i.coerceIn(0, max(0, labels.size - 1)); pos = index * spacing; scroller.forceFinished(true); invalidate()
    }

    private val maxPos get() = max(0f, (labels.size - 1) * spacing)

    /** Position under the middle mark after a movement; ticks when it changes. */
    private fun updateIndex() {
        val i = (pos / spacing).roundToInt().coerceIn(0, max(0, labels.size - 1))
        if (i != index) {
            index = i
            if (haptics) buzz(HapticFeedbackConstants.CLOCK_TICK)
            onChange?.invoke(i)
        }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (!isEnabled || labels.isEmpty()) return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                onTouchState?.invoke(true)
                scroller.forceFinished(true); lastX = e.x; downX = e.x; downT = System.currentTimeMillis()
                vt?.recycle(); vt = VelocityTracker.obtain(); vt?.addMovement(e)
            }
            MotionEvent.ACTION_MOVE -> {
                vt?.addMovement(e)
                pos = (pos - (e.x - lastX)).coerceIn(0f, maxPos); lastX = e.x
                updateIndex(); invalidate()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                onTouchState?.invoke(false)
                val tap = e.actionMasked == MotionEvent.ACTION_UP && abs(e.x - downX) < dp(8f) && System.currentTimeMillis() - downT < 250
                val def = defaultIndex
                if (tap && def != null) {
                    val now = System.currentTimeMillis()
                    if (now - lastTapT < 320) {
                        lastTapT = 0L; vt?.recycle(); vt = null
                        val d = def.coerceIn(0, max(0, labels.size - 1))
                        scroller.forceFinished(true); pos = d * spacing
                        if (d != index) { index = d; onChange?.invoke(d) }
                        if (haptics) buzz(HapticFeedbackConstants.CONFIRM); invalidate(); return true
                    }
                    lastTapT = now
                }
                vt?.addMovement(e); vt?.computeCurrentVelocity(1000)
                val v = vt?.xVelocity ?: 0f
                vt?.recycle(); vt = null
                if (abs(v) > dp(300f)) {
                    scroller.fling(pos.toInt(), 0, (-v * 0.6f).toInt(), 0, 0, maxPos.toInt(), 0, 0)
                } else snap()
                postInvalidateOnAnimation()
            }
        }
        return true
    }

    /** Glides to the nearest value. */
    private fun snap() {
        val target = ((pos / spacing).roundToInt() * spacing).toInt()
        scroller.startScroll(pos.toInt(), 0, target - pos.toInt(), 0, 120)
    }

    override fun computeScroll() {
        if (scroller.computeScrollOffset()) {
            pos = scroller.currX.toFloat().coerceIn(0f, maxPos)
            updateIndex()
            if (scroller.isFinished) {
                if (abs(pos - index * spacing) > 0.5f) snap()
            }
            postInvalidateOnAnimation()
        }
    }

    /** For screen readers: works like a slider, one step per swipe up or down. */
    override fun onInitializeAccessibilityNodeInfo(n: android.view.accessibility.AccessibilityNodeInfo) { super.onInitializeAccessibilityNodeInfo(n); n.className = "android.widget.SeekBar"
        n.contentDescription = "$title, ${labels.getOrNull(index) ?: ""}"; if (index < labels.size - 1) n.addAction(android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD); if (index > 0) n.addAction(android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD) }
    override fun performAccessibilityAction(a: Int, b: android.os.Bundle?): Boolean { val s = when (a) { android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_FORWARD -> 1; android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD -> -1; else -> return super.performAccessibilityAction(a, b) }
        val i = (index + s).coerceIn(0, max(0, labels.size - 1)); if (i == index || !isEnabled) return false; setIndex(i); onChange?.invoke(i); announceForAccessibility(labels[i]); return true }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); val cx = w / 2
        val alphaMul = if (isEnabled) 1f else 0.35f
        tick.alpha = (153 * alphaMul).toInt(); major.alpha = (255 * alphaMul).toInt()
        val base = h - dp(6f)
        // Short wheels (three on screen): the title moves down into the label row, the big value shrinks,
        // and no small label is drawn where it would touch the title or the big value.
        val compact = h < dp(50f)
        big.textSize = if (compact) min(dp(17f), h * 0.36f) else dp(17f) * k
        small.textSize = dp(9.5f) * (1 + (k - 1) * 0.6f)
        val cur = labels.getOrNull(index) ?: ""
        val bigHalf = big.measureText(cur) / 2 + dp(8f)
        val titleMax = cx - bigHalf - dp(6f)
        val shownTitle = fitText(title, ttl, titleMax - dp(8f))
        val titleEnd = dp(8f) + ttl.measureText(shownTitle)
        val labelY = base - dp(15f) * k
        val titleY = if (compact) labelY else dp(12f)
        val first = max(0, ((pos - cx) / spacing).toInt() - 1)
        val last = min(labels.size - 1, ((pos + cx) / spacing).toInt() + 1)
        var lastRight = -1f
        for (i in first..last) {
            val x = cx + i * spacing - pos
            val isMajor = i % majorEvery == 0
            c.drawLine(x, base, x, base - dp(if (isMajor) 12f else 7f) * k, if (isMajor) major else tick)
            if (isMajor && i < labels.size) {
                val half = small.measureText(labels[i]) / 2
                val clearOfBig = abs(x - cx) > bigHalf + half
                val clearOfTitle = !compact || x - half > titleEnd + dp(6f)
                if (clearOfBig && clearOfTitle && x - half > lastRight + dp(4f)) { c.drawText(labels[i], x, labelY, small); lastRight = x + half }
            }
        }
        c.drawLine(cx, base + dp(2f), cx, base - dp(16f) * k, mark)
        if (labels.isNotEmpty()) {
            big.alpha = (255 * alphaMul).toInt()
            c.drawText(cur, cx, base - dp(if (compact) 17f else 19f) * k, big)
        }
        c.drawText(shownTitle, dp(8f), titleY, ttl)
    }
}

/** Shortens text with "…" to fit a width. */
fun fitText(t: String, p: Paint, maxW: Float): String {
    if (maxW <= 0f) return ""
    if (p.measureText(t) <= maxW) return t
    var e = t.length; while (e > 1 && p.measureText(t, 0, e) + p.measureText("…") > maxW) e--
    return t.substring(0, e).trimEnd() + "…"
}

/** The shutter: tap, or hold for a burst. The ring around it shows progress. */
class ShutterButton(ctx: Context) : View(ctx) {
    init { contentDescription = "Shutter" }
    /** True while a sequence / exposure runs: the inner disc dims and a progress arc shows on the ring. */
    var busy = false; set(v) { field = v; invalidate() }
    /** 0..1 progress shown on the ring while busy; negative = no arc. */
    var progress = -1f; set(v) { field = v; invalidate() }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Color.WHITE; strokeWidth = dp(4f) }
    private val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Theme.accent; strokeWidth = dp(4f); strokeCap = Paint.Cap.ROUND }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    /** Fires on touch-down, not on release, so the shot isn't delayed by the tap. */
    var onPress: (() -> Unit)? = null
    /** Held down ~0.45 s (after onPress) / let go after a hold. */
    var onHold: (() -> Unit)? = null
    var onRelease: (() -> Unit)? = null
    private var held = false
    private val hold = Runnable { held = true; onHold?.invoke() }
    init { squishy(0.93f); isClickable = true }
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { isPressed = true; buzz(HapticFeedbackConstants.VIRTUAL_KEY); onPress?.invoke(); postDelayed(hold, 450) }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { isPressed = false; removeCallbacks(hold); if (held) { held = false; onRelease?.invoke() } }
        }
        return true
    }
    override fun onDraw(c: Canvas) {
        val cx = width / 2f; val cy = height / 2f; val r = min(cx, cy) - dp(4f)
        ring.alpha = if (busy && progress >= 0f) 90 else 255
        c.drawCircle(cx, cy, r, ring)
        if (busy && progress >= 0f) c.drawArc(cx - r, cy - r, cx + r, cy + r, -90f, 360f * progress.coerceIn(0f, 1f), false, arc)
        fill.alpha = if (busy) 110 else if (isPressed) 200 else 255
        c.drawCircle(cx, cy, r - dp(7f), fill)
    }
    override fun drawableStateChanged() { super.drawableStateChanged(); invalidate() }
}

/** Gentle press feedback: scales the view down a little while pressed. */
fun View.squishy(scale: Float = 0.92f) {
    val sla = android.animation.StateListAnimator()
    /** Shrinks or grows the button smoothly. */
    fun anim(s: Float, d: Long) = android.animation.ObjectAnimator.ofPropertyValuesHolder(this,
        android.animation.PropertyValuesHolder.ofFloat(View.SCALE_X, s),
        android.animation.PropertyValuesHolder.ofFloat(View.SCALE_Y, s)).setDuration(d)
    sla.addState(intArrayOf(android.R.attr.state_pressed), anim(scale, 70))
    sla.addState(intArrayOf(), anim(1f, 140))
    stateListAnimator = sla
}

/**
 * White balance pad: x = temperature (2000–10000 K), y = tint (green at top, magenta at bottom).
 */
class WbPadView(ctx: Context) : View(ctx) {
    init { contentDescription = "White balance pad: temperature and tint" }
    var kelvin = 5500; private set
    var tint = 0; private set
    var onChange: ((Int, Int) -> Unit)? = null
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = dp(3f); color = Color.WHITE }
    private val dotFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x55FFFFFF }
    private val grid = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x44FFFFFF; strokeWidth = dp(1f) }
    private val border = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = dp(1.5f); color = 0xCCFFFFFF.toInt() }
    private var hShader: Shader? = null; private var vShader: Shader? = null
    private val hp = Paint(Paint.ANTI_ALIAS_FLAG); private val vp = Paint(Paint.ANTI_ALIAS_FLAG)

    companion object {
        const val KMIN = 2000; const val KMAX = 10000
        // Mired scale feels even across the range.
        fun kToX(k: Int): Float = ((1e6f / KMIN - 1e6f / k) / (1e6f / KMIN - 1e6f / KMAX)).coerceIn(0f, 1f)
        fun xToK(x: Float): Int = (1e6f / (1e6f / KMIN - x * (1e6f / KMIN - 1e6f / KMAX))).toInt()
    }

    /** Shows these values without telling the listener. */
    fun set(k: Int, t: Int) { kelvin = k; tint = t; invalidate() }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        hShader = LinearGradient(0f, 0f, w.toFloat(), 0f, intArrayOf(0xFF2962FF.toInt(), 0xFF9E9E9E.toInt(), 0xFFFFA000.toInt()), null, Shader.TileMode.CLAMP)
        vShader = LinearGradient(0f, 0f, 0f, h.toFloat(), intArrayOf(0x8800C853.toInt(), 0x00000000, 0x88D500F9.toInt()), null, Shader.TileMode.CLAMP)
        hp.shader = hShader; vp.shader = vShader
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); val rad = Theme.r(dp(12f))
        c.drawRoundRect(0f, 0f, w, h, rad, rad, hp)
        c.drawRoundRect(0f, 0f, w, h, rad, rad, vp)
        for (i in 1..2) { c.drawLine(w * i / 3, 0f, w * i / 3, h, grid); c.drawLine(0f, h * i / 3, w, h * i / 3, grid) }
        c.drawRoundRect(0f, 0f, w, h, rad, rad, border)
        val x = kToX(kelvin) * w; val y = (tint + 100) / 200f * h
        c.drawCircle(x, y, dp(11f), dotFill); c.drawCircle(x, y, dp(11f), dot)
    }

    private var lastUpT = 0L; private var resetting = false

    override fun onTouchEvent(e: MotionEvent): Boolean {
        parent?.requestDisallowInterceptTouchEvent(true)
        // Double-tap: tint back to neutral (temperature stays).
        if (e.actionMasked == MotionEvent.ACTION_DOWN && System.currentTimeMillis() - lastUpT < 320) {
            resetting = true; if (tint != 0) { tint = 0; invalidate(); onChange?.invoke(kelvin, 0) }
            buzz(HapticFeedbackConstants.CONFIRM); return true
        }
        if (e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL) {
            lastUpT = if (resetting) 0L else System.currentTimeMillis()
            if (resetting) { resetting = false; return true }
        }
        if (resetting) return true
        val nx = (e.x / width).coerceIn(0f, 1f); val ny = (e.y / height).coerceIn(0f, 1f)
        var k = xToK(nx); k = (k / 50) * 50
        var t = (ny * 200 - 100).roundToInt()
        if (abs(t) < 4) t = 0
        if (k != kelvin || t != tint) { kelvin = k; tint = t; invalidate(); onChange?.invoke(k, t) }
        return true
    }
}

/**
 * Black "sleep" screen for long timelapses: OLED pixels off, tiny dim status text that moves
 * now and then (no burn-in), and a small slide-to-wake control. All other touches are swallowed.
 */
class SleepView(ctx: Context) : View(ctx) {
    var text = ""; set(v) { field = v; invalidate() }
    var onWake: (() -> Unit)? = null
    /** Any touch of the dark screen. */
    var onTouched: (() -> Unit)? = null
    /** Just touched: everything at full strength. */
    var lit = false; set(v) { field = v; invalidate() }
    private val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val track = Paint(Paint.ANTI_ALIAS_FLAG)
    private val hint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = dp(20f); textAlign = Paint.Align.CENTER; typeface = Typeface.create("sans-serif-medium", Typeface.BOLD) }
    private var knobX = 0f
    private var dragging = false
    private var shift = 0
    private val tw get() = min(dp(320f), width - dp(40f))
    private val th get() = dp(68f)
    /** Left edge of the wake-up slider. */
    private fun trackLeft() = (width - tw) / 2
    /** Top edge of the wake-up slider. It moves a little each time, so nothing burns into the screen. */
    private fun trackTop() = height - dp(150f) - shift * dp(6f)

    init { contentDescription = "Screen is resting. Slide to wake" }

    /** Slider back to the start. */
    fun reset() { knobX = 0f; dragging = false; shift = (shift + 1) % 5; invalidate() }

    override fun onDraw(c: Canvas) {
        c.drawColor(Color.BLACK)
        val lines = text.split("\n"); tp.color = if (lit) Color.WHITE else 0xFFCCCCCC.toInt(); tp.textSize = dp(20f)
        val wide = lines.maxOf { tp.measureText(it) }; if (wide > width - dp(32f)) tp.textSize *= (width - dp(32f)) / wide
        val y = height * (0.28f + shift * 0.05f)
        lines.forEachIndexed { i, line -> c.drawText(line, width / 2f, y + i * dp(30f), tp) }
        val l = trackLeft(); val t = trackTop(); val m = dp(1.5f)
        track.style = Paint.Style.FILL; track.color = if (lit) 0xFF3A3A3A.toInt() else 0xFF242424.toInt(); c.drawRoundRect(l, t, l + tw, t + th, th / 2, th / 2, track)
        track.style = Paint.Style.STROKE; track.strokeWidth = dp(2.5f); track.color = Theme.accent; c.drawRoundRect(l + m, t + m, l + tw - m, t + th - m, th / 2, th / 2, track)
        hint.color = Color.WHITE; hint.alpha = (255 * (1 - knobX / (tw - th) * 1.6f)).toInt().coerceIn(0, 255)
        c.drawText("Slide to wake", l + th + (tw - th) / 2 - dp(6f), t + th / 2 - (hint.ascent() + hint.descent()) / 2, hint)
        // Knob with an arrow in the theme colour.
        val x = l + th / 2 + knobX; val cy = t + th / 2; val a = dp(8f)
        track.style = Paint.Style.FILL; c.drawCircle(x, cy, th / 2 - dp(8f), track)
        track.style = Paint.Style.STROKE; track.strokeWidth = dp(3.5f); track.strokeCap = Paint.Cap.ROUND; track.color = 0xFF141414.toInt()
        c.drawLine(x - a * 0.5f, cy - a, x + a * 0.5f, cy, track); c.drawLine(x + a * 0.5f, cy, x - a * 0.5f, cy + a, track)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val l = trackLeft(); val t = trackTop(); val maxX = tw - th
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { onTouched?.invoke(); dragging = e.y in (t - dp(24f))..(t + th + dp(24f)) && e.x in (l - dp(16f))..(l + th + dp(40f)) }
            MotionEvent.ACTION_MOVE -> if (dragging) { knobX = (e.x - l - th / 2).coerceIn(0f, maxX); invalidate() }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (dragging && knobX > maxX * 0.8f) { buzz(HapticFeedbackConstants.CONFIRM); onWake?.invoke() }
                knobX = 0f; dragging = false; invalidate()
            }
        }
        return true   // swallow everything
    }
}

/** One row of a themed menu. sub = a small side menu that opens next to this row. */
class Mi(val text: String, val selected: Boolean = false, val sub: List<Mi>? = null,
         val divider: Boolean = false, val color: Int? = null, val icon: Drive? = null, val help: String? = null, val onPick: (() -> Unit)? = null)

/** "●  Name" with the dot and the text in [color] (theme colour picker). */
fun colorDotText(name: String, color: Int, dotSize: Float = 1.25f): CharSequence = android.text.SpannableStringBuilder().apply {
    append("●"); setSpan(android.text.style.RelativeSizeSpan(dotSize), 0, 1, 0)
    append("  ").append(name)
    setSpan(android.text.style.ForegroundColorSpan(color), 0, length, 0)
}

/** App accent colour (settings → Theme colour). Read once per screen; screens recreate when it changes. */
object Theme {
    val NAMES = listOf("Amber", "White", "Red", "Orange", "Green", "Teal", "Blue", "Violet", "Pink")
    val COLORS = intArrayOf(0xFFFFD54F.toInt(), 0xFFF5F5F5.toInt(), 0xFFFF5252.toInt(), 0xFFFF9E40.toInt(), 0xFF69F0AE.toInt(),
        0xFF4DD0E1.toInt(), 0xFF64B5F6.toInt(), 0xFFB39DDB.toInt(), 0xFFF48FB1.toInt())
    @JvmStatic var accent = COLORS[0]
    val CORNER_NAMES = listOf("Rounded", "Slightly rounded", "Straight")
    private val CORNER_F = floatArrayOf(1f, 0.4f, 0f)
    /** Style used until another one is picked: straight. */
    const val CORNER_DEFAULT = 2
    /** Corner style factor: 1 rounded, 0.4 slightly rounded, 0 straight. */
    @JvmStatic var corner = CORNER_F[CORNER_DEFAULT]
    fun load(ctx: Context) {
        val sp = settingsFile(ctx)
        accent = COLORS.getOrElse(sp.getInt("themeColor", 0)) { COLORS[0] }
        corner = CORNER_F.getOrElse(sp.getInt("corners", CORNER_DEFAULT)) { CORNER_F[CORNER_DEFAULT] }
    }
    /** How far on-screen text is turned to stay upright with the phone: 0, 90, 180 or 270 (camera screen). */
    @JvmStatic var uiRot = 0; set(v) { if (field != v) { field = v; rotListeners.toList().forEach { it(v) } } }
    /** Open menus etc. that turn live with the phone. */
    val rotListeners = java.util.concurrent.CopyOnWriteArrayList<(Int) -> Unit>()
    /** A corner radius after the corner style. */
    fun r(px: Float) = px * corner
    /** Colour between two colours. */
    private fun mix(a: Int, b: Int, t: Float): Int {
        fun ch(s: Int) = (((a shr s) and 255) * (1 - t) + ((b shr s) and 255) * t).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }
    /** Dark surfaces with a hint of the theme colour: cards, menus, dialogs. */
    val surface get() = mix(0xFF121212.toInt(), accent, 0.06f)
    /** A step lighter: chips and values on cards. */
    val surface2 get() = mix(0xFF1E1E1E.toInt(), accent, 0.12f)
    /** Softer accent for secondary labels (wheel titles, notes). */
    val soft get() = mix(0xFFFFFFFF.toInt(), accent, 0.45f)
    /** Same colour with alpha. */
    fun alpha(c: Int, a: Int) = (c and 0x00FFFFFF) or (a shl 24)
    /** Accent with a given alpha (0–255). */
    fun a(alpha: Int) = (accent and 0x00FFFFFF) or (alpha shl 24)
}
val ACCENT: Int get() = Theme.accent

/** Background of menus: colour, border, corners. */
private fun menuCardBase(ctx: Context): android.graphics.drawable.GradientDrawable =
    android.graphics.drawable.GradientDrawable().apply {
        setColor(Theme.surface); cornerRadius = Theme.r(ctx.dp(16f)); setStroke(ctx.dp(1f).toInt(), Theme.a(0x40))
    }
/** Menu card background; with bar = a bold theme-coloured line down the left side. */
private fun menuCard(ctx: Context, bar: Boolean = false): android.graphics.drawable.Drawable {
    val base = menuCardBase(ctx)
    if (!bar) return base
    val line = android.graphics.drawable.GradientDrawable().apply { setColor(Theme.accent); cornerRadius = Theme.r(ctx.dp(2f)) }
    return android.graphics.drawable.LayerDrawable(arrayOf(base, line)).apply {
        setLayerGravity(1, android.view.Gravity.LEFT or android.view.Gravity.FILL_VERTICAL)
        setLayerWidth(1, ctx.dp(4f).toInt())
        val inset = maxOf(ctx.dp(6f), Theme.r(ctx.dp(16f)) * 0.7f).toInt()
        setLayerInset(1, ctx.dp(5f).toInt(), inset, 0, inset)
    }
}


/**
 * Menu in the app's own style: dark rounded card, white rows, the selected row in the accent colour, no bullets.
 * A row with a sub-menu opens it beside the row (straight away if that row is already selected).
 * Both cards live in one full-screen transparent window; tapping outside closes everything.
 */
fun themedMenu(anchor: View, items: List<Mi>, title: String? = null, keepClear: View? = null): android.widget.PopupWindow {
    val ctx = anchor.context
    val root = android.widget.FrameLayout(ctx)
    val pw = android.widget.PopupWindow(root, android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT, true)
    pw.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(0)); pw.isClippingEnabled = false
    pw.animationStyle = 0
    root.setOnClickListener { pw.dismiss() }
    var rot = Theme.uiRot
    val gap = ctx.dp(6f).toInt(); val edge = ctx.dp(8f).toInt()

    val col = android.widget.LinearLayout(ctx).apply {
        orientation = android.widget.LinearLayout.VERTICAL
        val v = ctx.dp(6f).toInt(); setPadding(0, v, 0, v)
    }
    val card = android.widget.ScrollView(ctx).apply {
        background = menuCard(ctx, bar = true); addView(col); isVerticalScrollBarEnabled = false; elevation = ctx.dp(10f); clipToOutline = true
        isClickable = true
    }
    if (title != null) col.addView(android.widget.TextView(ctx).apply {
        text = title.uppercase(); textSize = Tok.CAPTION; letterSpacing = 0.12f; setTextColor(0x99FFFFFF.toInt())
        setPadding(ctx.dp(20f).toInt(), ctx.dp(8f).toInt(), ctx.dp(20f).toInt(), ctx.dp(6f).toInt())
    })
    // Card and side menu sit side by side in one box: the side menu always to the right of the card,
    // its top never above the card's top.
    val box = android.widget.LinearLayout(ctx).apply { orientation = android.widget.LinearLayout.HORIZONTAL; clipChildren = false; clipToPadding = false }
    var subCard: View? = null
    var boxX = 0; var boxY = 0; var cardW = 0; var cardH = 0
    val rows = ArrayList<android.widget.TextView>()
    var placeFn: () -> Unit = {}

    /** Opens a submenu to the right of its row. */
    fun openSub(row: View, sub: List<Mi>) {
        subCard?.let { box.removeView(it) }
        val sc = android.widget.LinearLayout(ctx).apply {
            orientation = android.widget.LinearLayout.VERTICAL; background = menuCard(ctx, bar = true); elevation = ctx.dp(14f); clipToOutline = true
            val v = ctx.dp(6f).toInt(); setPadding(0, v, 0, v); isClickable = true
        }
        sub.forEachIndexed { n, m ->
            if (m.divider || n == 1 && splitFirst(sub)) sc.addView(divider(ctx), dividerLp(ctx))
            sc.addView(menuRow(ctx, m).apply { minWidth = ctx.dp(120f).toInt(); setOnClickListener { pw.dismiss(); m.onPick?.invoke() } })
        }
        sc.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
        val top = (row.top - card.scrollY - ctx.dp(6f).toInt()).coerceAtLeast(0)
        val lp = android.widget.LinearLayout.LayoutParams(sc.measuredWidth, sc.measuredHeight).apply { topMargin = top }
        // Always to the right of the card. The card moves left to make room; if both together are wider than the screen, they overlap a little.
        val over = if (rot % 180 != 0) 0 else cardW + gap + sc.measuredWidth - (root.width - 2 * edge)
        lp.leftMargin = gap - over.coerceAtLeast(0); box.addView(sc, lp)
        val before = boxX
        subCard = sc
        placeFn()
        if (rot == 0 && box.visibility == View.VISIBLE && before != boxX) { box.translationX = (before - boxX).toFloat(); box.animate().translationX(0f).setDuration(140).start() }
    }
    items.forEachIndexed { n, m ->
        if (m.divider || n == 1 && splitFirst(items)) col.addView(divider(ctx), dividerLp(ctx))
        val tv = menuRow(ctx, m)
        tv.setOnClickListener { v ->
            if (m.sub != null) {
                m.onPick?.invoke()
                rows.forEach { r -> r.setTextColor(Color.WHITE); r.typeface = Typeface.DEFAULT }
                tv.setTextColor(ACCENT); tv.typeface = Typeface.DEFAULT_BOLD
                openSub(v, m.sub)
            } else { pw.dismiss(); m.onPick?.invoke() }
        }
        rows += tv; col.addView(tv)
    }
    box.addView(card)
    root.addView(box, android.widget.FrameLayout.LayoutParams(-2, -2))
    /**
     * Next to the button in any orientation: the turned menu's on-screen rectangle (width and height swap at
     * 90°/270°) goes below the button, or above it when there's no room, kept inside the screen.
     */
    fun place() {
        if (cardW == 0) return
        box.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
        val bw = box.measuredWidth; val bh = box.measuredHeight
        val vw = if (rot % 180 != 0) bh else bw; val vh = if (rot % 180 != 0) bw else bh
        val rootLoc = IntArray(2); root.getLocationOnScreen(rootLoc)
        val a = IntArray(2); anchor.getLocationOnScreen(a)
        val ax = a[0] - rootLoc[0]; val ay = a[1] - rootLoc[1]
        val below = ay + anchor.height + ctx.dp(4f).toInt()
        val vy = if (below + vh <= root.height - edge) below else (ay - ctx.dp(4f).toInt() - vh).coerceAtLeast(edge)
        val vx = (ax + anchor.width / 2 - (if (rot == 0) cardW else vw) / 2).coerceIn(edge, (root.width - vw - edge).coerceAtLeast(edge))
        boxX = vx + vw / 2 - bw / 2; boxY = vy + vh / 2 - bh / 2
        box.rotation = rot.toFloat()
        box.layoutParams = android.widget.FrameLayout.LayoutParams(bw, bh).apply { leftMargin = boxX; topMargin = boxY }
    }
    placeFn = { place() }
    // Turn with the phone while open.
    val onRot: (Int) -> Unit = { r -> root.post { rot = r; place() } }
    Theme.rotListeners.add(onRot)
    pw.setOnDismissListener { Theme.rotListeners.remove(onRot) }
    box.visibility = View.INVISIBLE
    pw.showAtLocation(anchor.rootView, android.view.Gravity.NO_GRAVITY, 0, 0)
    root.post {
        val rootLoc = IntArray(2); root.getLocationOnScreen(rootLoc)
        val maxH = (root.height * (if (rot % 180 != 0) 0.45f else 0.6f)).toInt()
        card.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
        cardH = minOf(card.measuredHeight, maxH); cardW = card.measuredWidth
        // Stay above [keepClear] (the lens numbers): a long list scrolls instead of covering them.
        if (keepClear != null && keepClear.isShown) {
            val k = IntArray(2); keepClear.getLocationOnScreen(k); val a = IntArray(2); anchor.getLocationOnScreen(a)
            val room = k[1] - a[1] - anchor.height - ctx.dp(10f).toInt()
            if (room > ctx.dp(96f)) { if (rot % 180 == 0) cardH = minOf(cardH, room) else cardW = minOf(cardW, room) }
        }
        // Fixed width: rows/dividers are match-parent and would otherwise stretch the card across the screen.
        card.layoutParams = android.widget.LinearLayout.LayoutParams(cardW, cardH)
        place()
        box.visibility = View.VISIBLE
        items.indexOfFirst { it.selected && it.sub != null }.takeIf { it >= 0 }?.let { i ->
            val r = rows[i]; card.postDelayed({ if (pw.isShowing) openSub(r, items[i].sub!!) }, 60)
        }
    }
    return pw
}

/** The neutral choice at the top of a list (off, automatic, standard …) is set apart from the real options by a line. */
private val NEUTRAL = Regex("(off|none|never|auto|automatic|standard|single|timer off|as metered|not? .*)([ –(:].*)?", RegexOption.IGNORE_CASE)
/** Puts a dividing line after a neutral first choice (Off, None, Auto, Standard …). */
private fun splitFirst(items: List<Mi>) = items.size > 2 && NEUTRAL.matches(items[0].text) && !items[1].divider

/** Thin line between menu entries. */
private fun divider(ctx: Context) = View(ctx).apply { setBackgroundColor(Theme.a(0x30)) }
/** Size and margins of that line. */
private fun dividerLp(ctx: Context) = android.widget.LinearLayout.LayoutParams(-1, ctx.dp(1f).toInt()).apply {
    val m = ctx.dp(14f).toInt(); setMargins(m, ctx.dp(4f).toInt(), m, ctx.dp(4f).toInt()) }

/** One line of a menu, with icon, text and mark. */
private fun menuRow(ctx: Context, m: Mi) = android.widget.TextView(ctx).apply {
    text = if (m.color != null) (if (m.selected) android.text.SpannableStringBuilder(colorDotText(m.text, m.color)).append("   ✓") else colorDotText(m.text, m.color))
           else if (m.sub != null) m.text + "  ›" else m.text
    textSize = Tok.ACTION; setTextColor(if (m.color != null) m.color else if (m.selected) ACCENT else Color.WHITE)
    typeface = if (m.selected) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
    minWidth = ctx.dp(150f).toInt(); minHeight = ctx.dp(Tok.TOUCH).toInt(); gravity = android.view.Gravity.CENTER_VERTICAL; isSelected = m.selected; isFocusable = true; foreground = Skin(ctx, Variant.ICON)
    setPadding(ctx.dp(20f).toInt(), ctx.dp(11f).toInt(), ctx.dp(24f).toInt(), ctx.dp(11f).toInt())
    background = android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(Theme.a(0x33)), null,
        android.graphics.drawable.ColorDrawable(Color.WHITE))
    if (m.icon != null || m.help != null) {
        setCompoundDrawablesWithIntrinsicBounds(m.icon?.let { DriveIcon(ctx, it, if (m.selected) ACCENT else Color.WHITE) }, null, m.help?.let { HelpMark(ctx) }, null)
        compoundDrawablePadding = ctx.dp(13f).toInt()
        setPadding(ctx.dp(16f).toInt(), ctx.dp(11f).toInt(), ctx.dp(14f).toInt(), ctx.dp(11f).toInt())
    }
    // The question mark has its own touch area at the end of the row.
    if (m.help != null) { var down = false; setOnTouchListener { v, e ->
        val on = e.x > v.width - ctx.dp(46f)
        when (e.actionMasked) {
            android.view.MotionEvent.ACTION_DOWN -> { down = on; on }
            android.view.MotionEvent.ACTION_UP -> { if (down && on) helpDialog(ctx, m.text, m.help); down.also { down = false } }
            else -> down
        } } }
}

/** Simple list in the themed style. checked = the selected row (-1 = none). */
fun dropdown(anchor: View, items: List<String>, checked: Int = -1, title: String? = null, keepClear: View? = null, onPick: (Int) -> Unit) {
    themedMenu(anchor, items.mapIndexed { i, s -> Mi(s, i == checked) { onPick(i) } }, title, keepClear)
}

/**
 * Horizontal lens strip: drag or fling to scroll, snaps to a lens, selects it when it settles.
 * Tapping a lens also selects it. The selected lens sits in the middle inside a yellow circle.
 */
class LensScroller(ctx: Context) : View(ctx) {
    var labels: List<String> = emptyList(); set(v) { if (v == field) return; field = v; index = index.coerceIn(0, max(0, v.size - 1)); pos = index * spacing; invalidate() }
    // Where every number is drawn now (distance from the middle, size 0..1). It glides to its place, so a new number spreads the others apart.
    private class Spot(var x: Float, var s: Float)
    private val spots = HashMap<String, Spot>(); private var keys: List<String> = emptyList(); private var lastDraw = 0L
    /** New list at once, with [at] in the middle; [k] names the entries, so the ones that stay move instead of jumping. */
    fun setItems(l: List<String>, crop: List<Boolean>, k: List<String>, at: Int) {
        if (l == labels && k == keys && at == index) return
        val fresh = keys.isEmpty() || k.count { it in keys } < k.size / 2
        crops = crop; keys = k; index = at.coerceIn(0, max(0, l.size - 1)); labels = l; if (fresh) spots.clear()
        setIndex(index)
    }
    /** true = crop step (drawn smaller and dimmer than a real lens) */
    var crops: List<Boolean> = emptyList()
    /** Finger down or still gliding: don't move the strip from outside. */
    val busy: Boolean get() = touching || !scroller.isFinished
    private var touching = false
    var index = 0; private set
    var onSelect: ((Int) -> Unit)? = null
    /** Called live while scrolling, every time the centred item changes. */
    var onScrub: ((Int) -> Unit)? = null
    /** Space kept clear on the right (for the look button). */
    var rightReserve = 0f
    /** Same on the left (for the reset button). */
    var leftReserve = 0f
    private val spacing = dp(54f)
    private var pos = 0f
    private val scroller = OverScroller(ctx)
    private var vt: VelocityTracker? = null
    private var lastX = 0f; private var downX = 0f
    private var moved = false
    private var shown = -1
    private val pill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Theme.alpha(Theme.surface, 0x99) }
    private val sel = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xCC000000.toInt() }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = dp(1.5f); color = Theme.accent }
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = dp(12f); textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD }
    private val txtCrop = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xB3FFFFFF.toInt(); textSize = dp(11f); textAlign = Paint.Align.CENTER }
    private val txtSel = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Theme.accent; textSize = dp(13f); textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD }
    private val maxPos get() = max(0f, (labels.size - 1) * spacing)

    /** Moves to a value without animation and without telling the listener. */
    fun setIndex(i: Int) { index = i.coerceIn(0, max(0, labels.size - 1)); shown = index; pos = index * spacing; scroller.forceFinished(true); invalidate() }

    /** The number closest to the middle. */
    private fun nearest() = (pos / spacing).roundToInt().coerceIn(0, max(0, labels.size - 1))

    /** Glides to the nearest number, then selects it. */
    private fun settle() {
        val i = nearest()
        val target = (i * spacing).toInt()
        if (abs(pos - target) > 0.5f) { scroller.startScroll(pos.toInt(), 0, target - pos.toInt(), 0, 160); postInvalidateOnAnimation(); return }
        if (i != shown) { shown = i; buzz(HapticFeedbackConstants.CLOCK_TICK); onSelect?.invoke(i) }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (labels.size < 2) return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { touching = true; parent?.requestDisallowInterceptTouchEvent(true); scroller.forceFinished(true); lastX = e.x; downX = e.x; moved = false
                vt?.recycle(); vt = VelocityTracker.obtain(); vt?.addMovement(e) }
            MotionEvent.ACTION_MOVE -> { vt?.addMovement(e); if (abs(e.x - downX) > dp(6f)) moved = true
                pos = (pos - (e.x - lastX)).coerceIn(0f, maxPos); lastX = e.x
                val i = nearest(); if (i != index) { index = i; buzz(HapticFeedbackConstants.CLOCK_TICK); onScrub?.invoke(i) }
                invalidate() }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                touching = false
                vt?.addMovement(e); vt?.computeCurrentVelocity(1000); val v = vt?.xVelocity ?: 0f; vt?.recycle(); vt = null
                if (!moved) {
                    // Tap: select the lens under the finger.
                    val i = ((pos + e.x - width / 2f) / spacing).roundToInt().coerceIn(0, labels.size - 1)
                    index = i; scroller.startScroll(pos.toInt(), 0, (i * spacing - pos).toInt(), 0, 200)
                } else if (abs(v) > dp(400f)) {
                    // Fling moves at most one or two lenses so it stays controllable.
                    val steps = if (abs(v) > dp(2200f)) 2 else 1
                    val i = (nearest() + if (v < 0) steps else -steps).coerceIn(0, labels.size - 1)
                    index = i; scroller.startScroll(pos.toInt(), 0, (i * spacing - pos).toInt(), 0, 220)
                } else settle()
                postInvalidateOnAnimation()
            }
        }
        return true
    }

    override fun computeScroll() {
        if (scroller.computeScrollOffset()) {
            pos = scroller.currX.toFloat().coerceIn(0f, maxPos)
            val ni = nearest(); if (ni != index) { index = ni; onScrub?.invoke(ni) }
            if (scroller.isFinished) settle()
            postInvalidateOnAnimation()
        }
    }

    /** For screen readers: works like a slider, one step per swipe up or down. */
    override fun onInitializeAccessibilityNodeInfo(n: android.view.accessibility.AccessibilityNodeInfo) { super.onInitializeAccessibilityNodeInfo(n); n.className = "android.widget.SeekBar"
        n.contentDescription = "Focal length in millimetres, ${labels.getOrNull(index) ?: ""}"; if (index < labels.size - 1) n.addAction(android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD); if (index > 0) n.addAction(android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD) }
    override fun performAccessibilityAction(a: Int, b: android.os.Bundle?): Boolean { val s = when (a) { android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_FORWARD -> 1; android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD -> -1; else -> return super.performAccessibilityAction(a, b) }
        val i = (index + s).coerceIn(0, max(0, labels.size - 1)); if (i == index || !isEnabled) return false; setIndex(i); onSelect?.invoke(i); announceForAccessibility(labels[i]); return true }

    override fun onDraw(c: Canvas) {
        if (labels.size < 2) return
        val cx = width / 2f; val cy = height / 2f
        // No band behind the numbers; they fade out toward the edges (and well before the look button on the right).
        val fade = dp(48f); val now = android.os.SystemClock.uptimeMillis(); val dt = (now - lastDraw).coerceIn(8, 40); lastDraw = now
        val ease = if (busy) 1f else 1f - Math.exp(-dt / 45.0).toFloat(); var moving = false
        for (i in labels.indices) {
            val goal = i * spacing - pos; val key = keys.getOrNull(i) ?: "$i"
            // A new number grows out of the gap between its neighbours.
            val sp = spots.getOrPut(key) { if (keys.isEmpty() || spots.isEmpty() || busy) Spot(goal, 1f) else Spot(if (key == "now") 0f else goal, 0.3f) }
            sp.x += (goal - sp.x) * ease; sp.s += (1f - sp.s) * ease
            if (abs(goal - sp.x) > 0.4f || sp.s < 0.99f) moving = true else { sp.x = goal; sp.s = 1f }
            val x = cx + sp.x
            val a = (if (i == index) 1f else (minOf(x - max(leftReserve, dp(6f)), width - rightReserve - x) / fade).coerceIn(0f, 1f)) * sp.s
            if (a <= 0.01f) continue
            if (i == index) { c.drawCircle(x, cy, dp(20f) * sp.s, sel); c.drawCircle(x, cy, dp(20f) * sp.s, ring) }
            val isCrop = crops.getOrElse(i) { false }
            val p = if (i == index) txtSel else if (isCrop) txtCrop else txt
            val old = p.alpha; p.alpha = (old * a).toInt()
            c.save(); c.rotate(Theme.uiRot.toFloat(), x, cy); c.drawText(labels[i], x, cy + p.textSize / 3, p); c.restore()
            if (!isCrop) c.drawCircle(x, cy + dp(12f), dp(1.8f), p)
            p.alpha = old
        }
        if (spots.size > labels.size) spots.keys.retainAll(keys.toSet())
        if (moving) postInvalidateOnAnimation()
    }
}

/** Round flip button (front / back camera) with a simple two-arrow glyph. */
class FlipButton(ctx: Context) : View(ctx) {
    init { contentDescription = "Front or back camera" }
    private val bgP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF262626.toInt() }
    private val st = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = dp(2.2f); color = Color.WHITE; strokeCap = Paint.Cap.ROUND }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    var turns = 0f
    init { isClickable = true; squishy(0.9f) }
    override fun onDraw(c: Canvas) {
        val cx = width / 2f; val cy = height / 2f; val r = min(cx, cy)
        c.drawCircle(cx, cy, r, bgP)
        c.save(); c.rotate(turns, cx, cy)
        val a = r * 0.48f
        val oval = RectF(cx - a, cy - a, cx + a, cy + a)
        c.drawArc(oval, 200f, 130f, false, st)
        c.drawArc(oval, 20f, 130f, false, st)
        fun head(angle: Double) {
            val x = cx + a * kotlin.math.cos(Math.toRadians(angle)).toFloat(); val y = cy + a * kotlin.math.sin(Math.toRadians(angle)).toFloat()
            val p = Path(); val s = dp(4.5f)
            val tx = -kotlin.math.sin(Math.toRadians(angle)).toFloat(); val ty = kotlin.math.cos(Math.toRadians(angle)).toFloat()
            p.moveTo(x + tx * s, y + ty * s); p.lineTo(x - ty * s, y + tx * s); p.lineTo(x + ty * s, y - tx * s); p.close()
            c.drawPath(p, fill)
        }
        head(330.0); head(150.0)
        c.restore()
    }
}

/** Back to the default shooting setup. */
class ResetButton(ctx: Context) : View(ctx) {
    private val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x99000000.toInt() }
    private val st = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = ctx.dp(1.8f); color = Color.WHITE; strokeCap = Paint.Cap.ROUND }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val head = Path()
    init { squishy() }
    override fun onDraw(c: Canvas) {
        val cx = width / 2f; val cy = height / 2f; val r = min(cx, cy) * 38 / Tok.TOUCH          // the rest is only for the finger
        c.drawCircle(cx, cy, r, bg)
        // Circle arrow turning back (anticlockwise), ending at the upper left.
        val a = r * 0.42f; val s = r * 0.24f
        c.drawArc(cx - a, cy - a, cx + a, cy + a, 225f, 285f, false, st)
        val hx = cx - a * 0.7071f; val hy = cy - a * 0.7071f
        c.save(); c.rotate(135f, hx, hy)          // tangent at that point, pointing down-left
        head.reset(); head.moveTo(hx + s * 1.1f, hy); head.lineTo(hx - s * 0.5f, hy - s); head.lineTo(hx - s * 0.5f, hy + s); head.close()
        c.drawPath(head, fill); c.restore()
    }
}

/** Round "colour looks" button: a dotted circle, a ring and a solid circle overlapping. */
class LookButton(ctx: Context) : View(ctx) {
    init { contentDescription = "Film looks and effects" }
    var active = false; set(v) { field = v; invalidate() }
    private val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x99000000.toInt() }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = ctx.dp(1.8f) }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)
    init { squishy() }
    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        c.drawCircle(w / 2, h / 2, minOf(w, h) / 2, bg)
        val col = if (active) Theme.accent else Color.WHITE
        val r = minOf(w, h) * 0.16f
        val cx = w / 2; val cy = h / 2
        // solid (right), dotted (left-bottom), ring (top)
        fill.color = (col and 0x00FFFFFF) or 0x99000000.toInt(); c.drawCircle(cx + r * 0.75f, cy + r * 0.45f, r, fill)
        dot.color = col
        val dx = cx - r * 0.75f; val dy = cy + r * 0.45f; val step = r / 2.6f
        var yy = dy - r; while (yy <= dy + r) { var xx = dx - r; while (xx <= dx + r) {
            if ((xx - dx) * (xx - dx) + (yy - dy) * (yy - dy) <= r * r) c.drawCircle(xx, yy, step * 0.32f, dot); xx += step }; yy += step }
        ring.color = col; c.drawCircle(cx, cy - r * 0.6f, r * 0.85f, ring)
    }
}

// ---------------- shared look for messages, dialogs and screen headers ----------------

/** Short message in the app's style: a dark pill with a thin accent edge, near the top. Replaces Android toasts. */
fun android.app.Activity.pill(text: String, long: Boolean = false) {
    val decor = window.decorView as? android.view.ViewGroup ?: return
    (decor.findViewWithTag<View>("photocam-pill"))?.let { decor.removeView(it) }
    val t = android.widget.TextView(this).apply {
        tag = "photocam-pill"; this.text = text; textSize = Tok.LABEL; setTextColor(Color.WHITE); gravity = android.view.Gravity.CENTER
        maxWidth = (resources.displayMetrics.widthPixels * 0.86f).toInt()
        background = android.graphics.drawable.GradientDrawable().apply { setColor(Theme.alpha(Theme.surface, 0xF2)); cornerRadius = Theme.r(dp(20f)); setStroke(dp(1f).toInt(), Theme.a(0x66)) }
        setPadding(dp(16f).toInt(), dp(10f).toInt(), dp(16f).toInt(), dp(10f).toInt()); elevation = dp(8f); alpha = 0f; accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
    }
    val turned = Theme.uiRot != 0 && this is MainActivity
    if (turned) t.maxWidth = (resources.displayMetrics.heightPixels * 0.6f).toInt()
    decor.addView(t, if (turned) android.widget.FrameLayout.LayoutParams(-2, -2, android.view.Gravity.CENTER)
        else android.widget.FrameLayout.LayoutParams(-2, -2, android.view.Gravity.TOP or android.view.Gravity.CENTER_HORIZONTAL).apply {
        topMargin = (resources.displayMetrics.heightPixels * 0.2f).toInt() })
    if (turned) t.rotation = Theme.uiRot.toFloat()
    t.animate().alpha(1f).setDuration(140).start()
    t.postDelayed({ t.animate().alpha(0f).setDuration(220).withEndAction { decor.removeView(t) }.start() }, if (long || text.length > 70) 3600L else 2200L)
}

/** Text field styled for the dark dialogs. */
fun themedEdit(ctx: Context, value: String = "", hint: String? = null): UiInput = UiInput(ctx).apply { setText(value); this.hint = hint }

/** Dialog in the app's style: dark rounded card, white title, accent (or red) action and a plain Cancel. */
fun themedDialog(ctx: Context, title: String, message: String? = null, content: View? = null, ok: String = "OK",
                 danger: Boolean = false, cancel: Boolean = true, onOk: () -> Unit) {
    val d = android.app.Dialog(ctx)
    val col = android.widget.LinearLayout(ctx).apply {
        orientation = android.widget.LinearLayout.VERTICAL
        background = android.graphics.drawable.GradientDrawable().apply { setColor(Theme.surface); cornerRadius = Theme.r(ctx.dp(22f)); setStroke(ctx.dp(1f).toInt(), Theme.a(0x40)) }
        val p = ctx.dp(22f).toInt(); setPadding(p, p, p, ctx.dp(10f).toInt())
    }
    col.addView(android.widget.TextView(ctx).apply { text = title; textSize = Tok.TITLE; setTextColor(Color.WHITE); typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL) })
    message?.let { m -> col.addView(android.widget.TextView(ctx).apply { text = m; textSize = Tok.BODY; setTextColor(Tok.MUTED); setPadding(0, ctx.dp(10f).toInt(), 0, 0) }) }
    content?.let { col.addView(it, android.widget.LinearLayout.LayoutParams(-1, if (it is android.widget.ScrollView) 0 else -2, if (it is android.widget.ScrollView) 1f else 0f).apply { topMargin = ctx.dp(12f).toInt() }) }
    val row = android.widget.LinearLayout(ctx).apply { orientation = android.widget.LinearLayout.HORIZONTAL; gravity = android.view.Gravity.END }
    // A text field says below it what is wrong with the text; the window stays open until it is right.
    (content as? UiInput)?.let { f -> val why = android.widget.TextView(ctx).apply { textSize = Tok.CAPTION; setTextColor(Tok.DANGER); visibility = View.GONE; setPadding(0, ctx.dp(Tok.XS).toInt(), 0, 0) }; f.onProblem = { w -> why.text = w ?: ""; why.visibility = if (w == null) View.GONE else View.VISIBLE }; col.addView(why) }
    if (cancel) row.addView(uiButton(ctx, "Cancel", Variant.GHOST) { d.dismiss() }.apply { setTextColor(Tok.TEXT) })
    row.addView(uiButton(ctx, ok, if (danger) Variant.DANGER else Variant.PRIMARY) { if ((content as? UiInput)?.valid() != false) { d.dismiss(); onOk() } }.apply { if (!danger) { val h = ctx.dp(20f).toInt(); setPadding(h, 0, h, 0) } }, android.widget.LinearLayout.LayoutParams(-2, -2).apply { leftMargin = ctx.dp(Tok.XS).toInt() })
    col.addView(row, android.widget.LinearLayout.LayoutParams(-1, -2).apply { topMargin = ctx.dp(10f).toInt() })
    d.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
    if (ctx is MainActivity && Theme.uiRot != 0) col.rotation = Theme.uiRot.toFloat()
    d.setContentView(col); d.setCanceledOnTouchOutside(true)
    d.window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(0))
    d.window?.setLayout((ctx.resources.displayMetrics.widthPixels * 0.88f).toInt(), android.view.ViewGroup.LayoutParams.WRAP_CONTENT)
    d.show()
}

/** Screen header used by every secondary screen: back arrow and title (same as Settings). */
fun android.app.Activity.screenHeader(title: String, sub: String? = null): View {
    val col = android.widget.LinearLayout(this).apply { orientation = android.widget.LinearLayout.VERTICAL; setPadding(dp(14f).toInt(), dp(18f).toInt(), dp(14f).toInt(), dp(6f).toInt()) }
    val bar = android.widget.LinearLayout(this).apply { orientation = android.widget.LinearLayout.HORIZONTAL; gravity = android.view.Gravity.CENTER_VERTICAL }
    bar.addView(android.widget.TextView(this).apply { text = "‹"; textSize = 30f; look(Variant.ICON); contentDescription = "Back"; setOnClickListener { finish() } })
    bar.addView(android.widget.TextView(this).apply { text = title; textSize = Tok.HEADLINE; setTextColor(Color.WHITE); typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL) })
    col.addView(bar)
    sub?.let { s -> col.addView(android.widget.TextView(this).apply { text = s; textSize = Tok.LABEL; setTextColor(Tok.FAINT); setPadding(dp(4f).toInt(), 0, 0, dp(4f).toInt()) }) }
    return col
}

/** Bookmark outline: the shooting-presets button. */
class PresetIcon(ctx: Context) : View(ctx) {
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Color.WHITE; strokeCap = Paint.Cap.ROUND; strokeWidth = 28f }
    private val tag = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Color.WHITE; strokeJoin = Paint.Join.ROUND; strokeWidth = 26f }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val path = Path()
    init { squishy(); contentDescription = "Presets" }
    // A plain View would take all the height it's offered in the top bar: keep it button-sized.
    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(resolveSize(dp(Tok.TOUCH).toInt(), w), resolveSize(dp(Tok.TOUCH).toInt(), h))
    /** Three sliders with a bookmark over the right end of the upper two. Drawn on a 440 × 410 grid. */
    override fun onDraw(c: Canvas) {
        val k = min(dp(24f), min(width * 0.8f, height * 0.7f)) / 440f
        c.save(); c.translate(width / 2f - 220f * k, height / 2f - 205f * k); c.scale(k, k)
        c.drawLine(14f, 110f, 210f, 110f, line)
        c.drawLine(14f, 236f, 64f, 236f, line); c.drawLine(142f, 236f, 214f, 236f, line)
        c.drawRoundRect(118f, 188f, 166f, 284f, 24f, 24f, fill)
        c.drawLine(14f, 360f, 180f, 360f, line); c.drawLine(266f, 360f, 388f, 360f, line)
        c.drawRoundRect(238f, 312f, 286f, 408f, 24f, 24f, fill)
        path.reset(); path.moveTo(272f, 14f); path.lineTo(424f, 14f); path.lineTo(424f, 286f); path.lineTo(348f, 188f); path.lineTo(272f, 286f); path.close()
        c.drawPath(path, tag)
        c.restore()
    }
}

/**
 * Options of a held button, listed along the long side of the phone from the top bar down, beside the finger.
 * Labels stay upright: a normal list in portrait, a ruler (staggered when the names are long) in landscape.
 */
class ScrubList(ctx: Context) : View(ctx) {
    private var items = listOf<String>()
    private var from = 0f; private var side0 = 0f; private var pitch = 1f; private var up = false
    var index = 0; set(v) { field = v; invalidate() }
    /** A line sets the first option (standard, none) apart from the others. */
    var split = false
    private val card = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = ctx.dp(15f); textAlign = Paint.Align.CENTER }
    private val bold = Typeface.create("sans-serif-medium", Typeface.BOLD)
    private val plain = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    private val r = RectF()

    /** From [start] away to [end]; [up] = towards the top. [sideEdge]: where the card starts (its right edge when up). */
    fun open(labels: List<String>, sel: Int, start: Float, end: Float, sideEdge: Float, up: Boolean) {
        items = labels; this.up = up; from = start; side0 = sideEdge
        pitch = min(dp(46f), kotlin.math.abs(end - start) / labels.size.coerceAtLeast(1))
        index = sel; visibility = VISIBLE; invalidate()
    }

    /** Option level with [y]; a little stickiness around [now] stops flicker. Back at the button: [start] (no change). */
    fun indexAt(y: Float, now: Int, start: Int): Int {
        val d = if (up) from - y else y - from
        if (d < 0) return start
        val f = d / pitch
        if (now != start && f > now - 0.12f && f < now + 1.12f) return now
        return f.toInt().coerceIn(0, items.size - 1)
    }

    override fun onDraw(c: Canvas) {
        if (items.isEmpty()) return
        val side = Theme.uiRot % 180 != 0
        text.typeface = bold
        val wide = items.maxOf { text.measureText(it) } + dp(20f)
        // More options than fit: the list is drawn larger than the finger steps and glides past the picked one.
        val step = max(pitch, dp(27f)); val dir = if (up) -1f else 1f
        val lanes = if (side) kotlin.math.ceil(wide / step).toInt().coerceIn(1, 3) else 1
        val laneW = if (side) dp(38f) else (wide + dp(16f)).coerceIn(dp(84f), width * 0.55f)
        val len = pitch * items.size; val cw = laneW * lanes
        val left = if (up) (side0 - cw).coerceAtLeast(dp(6f)) else side0
        r.set(left, if (up) from - len else from, left + cw, if (up) from else from + len)
        card.style = Paint.Style.FILL; card.color = Theme.alpha(Theme.surface, 0xE6)
        val rad = Theme.r(dp(16f)); c.drawRoundRect(r, rad, rad, card)
        card.style = Paint.Style.STROKE; card.strokeWidth = dp(1f); card.color = Theme.a(0x55); c.drawRoundRect(r, rad, rad, card)
        card.style = Paint.Style.FILL
        c.save(); c.clipRect(r)
        val mid = from + dir * pitch * (index + 0.5f)
        // Line between the first option and the others; with several columns also beside it.
        if (split) { card.color = 0x80FFFFFF.toInt(); val ly = mid + dir * step * (lanes * 0.5f - index); val g = dp(0.75f)
            c.drawRect(r.left + dp(8f), ly - g, left + laneW - (if (lanes > 1) 0f else dp(8f)), ly + g, card)
            if (lanes > 1) c.drawRect(left + laneW - g, if (up) ly else r.top + dp(8f), left + laneW + g, if (up) r.bottom - dp(8f) else ly, card) }
        for (i in items.indices) {
            val on = i == index
            val cx = left + laneW * (i % lanes + 0.5f); val cy = mid + dir * step * (i - index)
            if (cy < r.top - step || cy > r.bottom + step) continue
            text.typeface = if (on) bold else plain
            var t = items[i]; val room = if (side) dp(120f) else laneW - dp(20f)
            while (t.length > 2 && text.measureText(t) > room) t = t.dropLast(2) + "…"
            val hw = if (side) dp(15f) else laneW / 2 - dp(6f)
            val hh = if (side) max(text.measureText(t) / 2 + dp(9f), dp(18f)) else min(step / 2 - dp(2f), dp(18f))
            // Pills at the ends stay inside the card.
            val y = if (side || on) cy.coerceIn(min(r.top + hh + dp(4f), cy + step), max(r.bottom - hh - dp(4f), cy - step)) else cy
            if (on) { card.color = Theme.accent; val q = Theme.r(dp(14f)); c.drawRoundRect(cx - hw, y - hh, cx + hw, y + hh, q, q, card) }
            text.color = if (on) 0xFF141414.toInt() else 0xD9FFFFFF.toInt()
            c.save(); c.rotate(Theme.uiRot.toFloat(), cx, y)
            c.drawText(t, cx, y - (text.ascent() + text.descent()) / 2, text)
            c.restore()
        }
        c.restore()
    }
}

/** Zoom-assist button: a ring with a small focus frame inside. */
class AssistButton(ctx: Context) : View(ctx) {
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = ctx.dp(1.8f) }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x80FFFFFF.toInt(); textSize = ctx.dp(9f); textAlign = Paint.Align.CENTER }
    init { squishy(); contentDescription = "Focus zoom: hold to look closer" }
    override fun onDraw(c: Canvas) {
        val cx = width / 2f; val cy = height / 2f; val r = dp(21f)
        c.drawText("focus zoom", cx, cy + r + dp(11.5f), label)
        fill.color = if (isPressed) Theme.a(0x55) else 0xFF262626.toInt(); c.drawCircle(cx, cy, r, fill)
        ring.color = Theme.accent; c.drawCircle(cx, cy, r, ring)
        // focus-frame corners
        val s = r * 0.42f; val k = s * 0.45f; ring.color = Color.WHITE
        for (sx in intArrayOf(-1, 1)) for (sy in intArrayOf(-1, 1)) {
            val x0 = cx + sx * s; val y0 = cy + sy * s
            c.drawLine(x0, y0, x0 - sx * k, y0, ring); c.drawLine(x0, y0, x0, y0 - sy * k, ring)
        }
        c.drawCircle(cx, cy, dp(1.6f), ring)
    }
    override fun setPressed(p: Boolean) { super.setPressed(p); invalidate() }
}

/** Text with an optional faint dotted underline (marks personal filters). */
class DottedText(ctx: Context) : android.widget.TextView(ctx) {
    var dotted = false; set(v) { field = v; invalidate() }
    private val dots = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x80FFFFFF.toInt(); strokeCap = Paint.Cap.ROUND; style = Paint.Style.STROKE
        strokeWidth = ctx.dp(1.4f); pathEffect = DashPathEffect(floatArrayOf(0.01f, ctx.dp(3.6f)), 0f) }
    private val path = Path()
    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        val l = layout ?: return
        if (!dotted) return
        for (i in 0 until l.lineCount) {
            val y = totalPaddingTop + l.getLineBaseline(i) + dp(4.5f)
            path.reset(); path.moveTo(totalPaddingLeft + l.getLineLeft(i), y); path.lineTo(totalPaddingLeft + l.getLineRight(i), y)
            c.drawPath(path, dots)
        }
    }
}

/**
 * Photo with pinch zoom, double-tap zoom and panning. At normal size it follows the finger sideways, with the photos before and after it beside it,
 * and glides to the next one or back. A flick down and a long press are reported to the owner.
 */
class ZoomView(ctx: Context) : View(ctx) {
    var onSwipe: ((dx: Float, dy: Float) -> Unit)? = null
    var onHold: ((Boolean) -> Unit)? = null
    private var bmp: Bitmap? = null
    /** Shown instead of the photo while something is held; same place and zoom when it has the same shape. */
    var compare: Bitmap? = null; set(v) { field = v; invalidate() }
    /** The photos to the left and right, as far as they are loaded, and whether there are any. */
    var prev: Bitmap? = null; set(v) { field = v; if (slide != 0f) invalidate() }
    var next: Bitmap? = null; set(v) { field = v; if (slide != 0f) invalidate() }
    var hasPrev = false; var hasNext = false
    /** The neighbour has arrived in the middle: -1 = the one before, 1 = the one after. */
    var onTurn: ((Int) -> Unit)? = null
    private var slide = 0f; private var way = 0; private var speed = 0f; private var glide: android.animation.ValueAnimator? = null
    private val gap get() = dp(18f)
    /** Glides to the neighbour or back to the middle, whichever the finger meant. */
    private fun settle() {
        val far = width + gap; val to = if ((slide < -width * .28f || speed < -dp(500f)) && slide < 0 && speed < dp(300f) && hasNext) -far else if ((slide > width * .28f || speed > dp(500f)) && slide > 0 && speed > -dp(300f) && hasPrev) far else 0f
        if (slide == to) return
        glide = android.animation.ValueAnimator.ofFloat(slide, to).apply {
            duration = (260 * abs(to - slide) / far + 90).toLong().coerceAtMost(300); interpolator = android.view.animation.DecelerateInterpolator(1.6f)
            addUpdateListener { slide = it.animatedValue as Float; invalidate() }
            addListener(object : android.animation.AnimatorListenerAdapter() { override fun onAnimationEnd(a: android.animation.Animator) { glide = null; slide = 0f; if (to != 0f) onTurn?.invoke(if (to < 0) 1 else -1); invalidate() } })
            start()
        }
    }
    private var scale = 1f; private var tx = 0f; private var ty = 0f
    private val m = Matrix(); private val p = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private var holding = false
    private val MAX = 12f

    /** Shows a photo, fitted to the screen. */
    fun setPhoto(b: Bitmap?) { bmp = b; compare = null; scale = 1f; tx = 0f; ty = 0f; invalidate() }

    /** A sharper copy of the same photo: zoom and place stay. */
    fun sharpen(b: Bitmap) { val o = bmp; if (o == null || abs(o.width.toFloat() / o.height - b.width.toFloat() / b.height) > 0.02f) setPhoto(b) else { bmp = b; invalidate() } }

    /** Places the picture so that all of it is visible. */
    private fun fit(b: Bitmap) = min(width / b.width.toFloat(), height / b.height.toFloat())
    /** Keeps the photo from being pushed off the screen. */
    private fun clamp() {
        val b = bmp ?: return; val f = fit(b) * scale
        val ox = max(0f, (b.width * f - width) / 2); val oy = max(0f, (b.height * f - height) / 2)
        tx = tx.coerceIn(-ox, ox); ty = ty.coerceIn(-oy, oy)
    }
    /** Zooms so that the point under the fingers stays there. */
    private fun zoomTo(s: Float, fx: Float, fy: Float) {
        val n = s.coerceIn(1f, MAX); val k = n / scale
        val cx = fx - width / 2f; val cy = fy - height / 2f          // the point under the fingers stays put
        tx = cx - (cx - tx) * k; ty = cy - (cy - ty) * k; scale = n; clamp(); invalidate()
    }
    private val sd = android.view.ScaleGestureDetector(ctx, object : android.view.ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(d: android.view.ScaleGestureDetector): Boolean { if (!holding) zoomTo(scale * d.scaleFactor, d.focusX, d.focusY); return true }
    }).apply { isQuickScaleEnabled = false }
    private val gd = android.view.GestureDetector(ctx, object : android.view.GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent) = true
        override fun onDoubleTap(e: MotionEvent): Boolean { if (scale > 1.05f) zoomTo(1f, e.x, e.y) else zoomTo(3f, e.x, e.y); return true }
        override fun onScroll(a: MotionEvent?, e: MotionEvent, dx: Float, dy: Float): Boolean {
            if (scale > 1f && !sd.isInProgress) { tx -= dx; ty -= dy; clamp(); invalidate() }
            else if (!multi && !holding && scale <= 1.02f && a != null) {
                if (way == 0) way = if (abs(e.x - a.x) > abs(e.y - a.y)) 1 else 2
                // At the first and last photo it gives way only a little.
                if (way == 1) { val stiff = if (slide - dx > 0 && !hasPrev || slide - dx < 0 && !hasNext) .25f else 1f; slide = (slide - dx * stiff).coerceIn(-width - gap, width + gap); invalidate() }
            }
            return true
        }
        override fun onFling(a: MotionEvent?, e: MotionEvent, vx: Float, vy: Float): Boolean {
            if (way == 1) speed = vx else if (scale <= 1.02f && a != null && !multi) onSwipe?.invoke(e.x - a.x, e.y - a.y)
            return true
        }
        override fun onLongPress(e: MotionEvent) { if (!multi) { holding = true; onHold?.invoke(true) } }
    })
    private var multi = false
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN) { multi = false; way = 0; speed = 0f; glide?.end() }
        if (e.pointerCount > 1) multi = true
        sd.onTouchEvent(e); gd.onTouchEvent(e)
        if (way == 1 && (e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL || e.pointerCount > 1)) { way = 2; settle() }
        if (holding && (e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL)) { holding = false; onHold?.invoke(false) }
        return true
    }
    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { clamp() }
    /** The view goes away: a running glide must not turn the page any more. */
    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); onTurn = null; glide?.cancel() }
    override fun onDraw(c: Canvas) {
        if (slide != 0f) {
            val side = if (slide < 0) next else prev
            if (side != null) { val f = fit(side); m.setScale(f, f); m.postTranslate((width - side.width * f) / 2 + slide + (if (slide < 0) width + gap else -width - gap), (height - side.height * f) / 2); c.drawBitmap(side, m, p) }
            c.translate(slide, 0f)
        }
        val main = bmp ?: return; val b = compare ?: main
        val same = abs(b.width.toFloat() / b.height - main.width.toFloat() / main.height) < 0.02f
        val f = fit(b) * (if (same) scale else 1f)
        m.setScale(f, f)
        m.postTranslate((width - b.width * f) / 2 + (if (same) tx else 0f), (height - b.height * f) / 2 + (if (same) ty else 0f))
        c.drawBitmap(b, m, p)
    }
}
