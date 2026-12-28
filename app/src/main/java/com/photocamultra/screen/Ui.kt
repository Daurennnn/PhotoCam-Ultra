package com.photocamultra

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.*
import android.graphics.drawable.Drawable
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.max
import kotlin.math.min

// Design system: tokens and the parts made from them. This file is the same in PhotoCam Ultra and GradeIt, only the package differs. See docs/DESIGN.md.

/** Design tokens: every colour, size and distance a part may use. Accent colour and corner style come from [Theme], which the person can change. */
object Tok {
    // Distances in dp, steps of 4.
    const val XS = 4f; const val S = 8f; const val M = 12f; const val L = 16f; const val XL = 24f
    /** Smallest area for a finger (Android's recommendation; WCAG 2.2 AA asks for 24). */ const val TOUCH = 48f
    /** Height a button seems to have; the rest up to [TOUCH] is invisible. */ const val CONTROL = 38f
    // Text sizes in sp.
    const val CAPTION = 12f; const val LABEL = 13f; const val BODY = 14f; const val ACTION = 15f; const val SUBTITLE = 16f; const val TITLE = 19f; const val HEADLINE = 25f
    // Corners in dp before the corner style.
    const val R_CONTROL = 10f; const val R_CARD = 14f; const val R_SHEET = 22f
    // Colours. "muted" is readable (4.5 : 1) on every surface, "faint" only on bg and surface.
    const val BG = 0xFF0B0B0B.toInt(); const val PANEL = 0xFF0E0E0E.toInt(); const val TEXT = 0xFFFFFFFF.toInt(); const val MUTED = 0xFFB4B4B4.toInt(); const val FAINT = 0xFF9A9A9A.toInt()
    const val ON_ACCENT = 0xFF111111.toInt(); const val DANGER = 0xFFFF8A80.toInt(); const val FOCUS = 0xFFFFFFFF.toInt()
    /** Border of text fields: 3 : 1 against surface. */ const val OUTLINE = 0xFF8C8C8C.toInt()
    /** Text of parts that are switched off. */ const val OFF = 0x66FFFFFF
    /** Layers over a part that is pressed or hovered. */ const val PRESS = 0x2EFFFFFF; const val HOVER = 0x17FFFFFF
    val surface get() = Theme.surface; val raised get() = Theme.surface2; val accent get() = Theme.accent
}

/** What a part is for. The look of each is in [Skin]. */
enum class Variant {
    /** The one main action of a window. */ PRIMARY,
    /** Ordinary button; selected = accent border. */ SECONDARY,
    /** Text only, in the accent colour. */ GHOST,
    /** Text only, for deleting. */ DANGER,
    /** One of several choices; selected = filled. */ CHOICE,
    /** A sign without a box: back, undo, more. */ ICON,
    /** Tool in a bar; selected = accent and underlined. */ TAB,
    /** Item of the main navigation; selected = accent. */ NAV,
    /** Row or tile that can be tapped. */ CARD,
    /** Text field. */ FIELD
}

/** Background of all parts. Draws fill, press, hover, focus ring, error border, selection and the loading ring from the state of the view. */
class Skin(private val ctx: Context, private val v: Variant, private val tall: Float = Tok.CONTROL) : Drawable() {
    /** Waiting for something: a turning ring in the middle. */ var busy = false; set(x) { field = x; invalidateSelf() }
    /** Text colour and name for screen readers from before the ring. */ var before: Pair<ColorStateList, CharSequence?>? = null
    /** Something is wrong here. */ var fault = false; set(x) { field = x; invalidateSelf() }
    /** Another fill than the one of the variant, 0 = none. */ var fill = 0
    /** Corners in pixels that don't follow the app style, below 0 = they do. */ var corner = -1f
    private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val r = RectF()
    /** Whether the view is in this state now. */
    private fun has(s: Int) = state.contains(s)
    override fun isStateful() = true
    override fun onStateChange(s: IntArray): Boolean { invalidateSelf(); return true }
    override fun draw(c: Canvas) {
        val on = has(android.R.attr.state_selected); val live = has(android.R.attr.state_enabled); val d = ctx.dp(1f); r.set(bounds)
        val box = v == Variant.PRIMARY || v == Variant.SECONDARY || v == Variant.CHOICE || v == Variant.GHOST || v == Variant.DANGER; if (box && tall > 0) { val cut = (r.height() - ctx.dp(tall)) / 2; if (cut > 0) r.inset(0f, cut) }
        val q = if (corner >= 0) corner else Theme.r(ctx.dp(if (v == Variant.CARD) Tok.R_CARD else Tok.R_CONTROL)); p.style = Paint.Style.FILL
        val base = when (v) { Variant.PRIMARY -> Tok.accent; Variant.SECONDARY -> Tok.raised; Variant.CHOICE -> if (on) Tok.accent else Tok.raised; Variant.CARD -> Tok.surface; Variant.FIELD -> Tok.BG; else -> 0 }.let { if (fill != 0) fill else it }
        if (base != 0) { p.color = base; if (!live) p.alpha = p.alpha * 45 / 100; c.drawRoundRect(r, q, q, p) }
        if (live && !busy) { val over = if (has(android.R.attr.state_pressed)) Tok.PRESS else if (has(android.R.attr.state_hovered)) Tok.HOVER else 0; if (over != 0) { p.color = if (base == Tok.accent) over and 0xFFFFFF.inv() else over; c.drawRoundRect(r, q, q, p) } }
        p.style = Paint.Style.STROKE
        /** A border inside the box. */
        fun line(col: Int, w: Float, inside: Float = 0f) { p.color = col; p.strokeWidth = w; val i = inside + w / 2; val a = max(0f, q - i); c.drawRoundRect(r.left + i, r.top + i, r.right - i, r.bottom - i, a, a, p) }
        val focus = has(android.R.attr.state_focused)
        if (fault) line(Tok.DANGER, d * 2) else if (v == Variant.FIELD) line(if (focus) Tok.accent else Tok.OUTLINE, if (focus) d * 2 else d) else if (on && (v == Variant.SECONDARY || v == Variant.CARD)) line(Tok.accent, d * 1.5f)
        if (on && v == Variant.TAB) { p.style = Paint.Style.FILL; p.color = Tok.accent; val w = min(r.width(), ctx.dp(26f)) / 2; c.drawRect(r.centerX() - w, r.bottom - d * 2, r.centerX() + w, r.bottom, p); p.style = Paint.Style.STROKE }
        // Android sets "focused" for keyboard, S Pen buttons and TV remotes, never after a touch.
        if (focus && v != Variant.FIELD) { line(Tok.FOCUS, d * 2); line(0xFF000000.toInt(), d, d * 2) }
        if (busy) { val s = ctx.dp(8f); val run = android.animation.ValueAnimator.areAnimatorsEnabled(); p.color = if (base == Tok.accent) Tok.ON_ACCENT else Tok.accent; p.strokeWidth = d * 2; p.strokeCap = Paint.Cap.ROUND; c.drawArc(r.centerX() - s, r.centerY() - s, r.centerX() + s, r.centerY() + s, if (run) (SystemClock.uptimeMillis() % 900) * .4f else 0f, 270f, false, p); if (run) scheduleSelf(tick, SystemClock.uptimeMillis() + 16) }
    }
    private val tick = Runnable { invalidateSelf() }
    override fun setAlpha(a: Int) {}
    override fun setColorFilter(f: ColorFilter?) {}
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/** Text colours of a variant for all its states. */
private fun inks(v: Variant): ColorStateList {
    val off = intArrayOf(-android.R.attr.state_enabled); val on = intArrayOf(android.R.attr.state_selected); val any = intArrayOf()
    val (sel, plain) = when (v) { Variant.PRIMARY -> Tok.ON_ACCENT to Tok.ON_ACCENT; Variant.SECONDARY -> Tok.accent to Tok.TEXT; Variant.CHOICE -> Tok.ON_ACCENT to Tok.TEXT; Variant.GHOST -> Tok.accent to Tok.accent; Variant.DANGER -> Tok.DANGER to Tok.DANGER
        Variant.TAB, Variant.NAV -> Tok.accent to Tok.MUTED; else -> Tok.accent to Tok.TEXT }
    return ColorStateList(arrayOf(off, on, any), intArrayOf(if (v == Variant.PRIMARY) 0x99111111.toInt() else Tok.OFF, sel, plain))
}

/** What the view is, for screen readers; "selected" and "disabled" they read from the view itself. */
private class Role(private val name: String, private val kind: String?) : View.AccessibilityDelegate() {
    override fun onInitializeAccessibilityNodeInfo(h: View, i: AccessibilityNodeInfo) { super.onInitializeAccessibilityNodeInfo(h, i); i.className = name; if (kind != null) i.extras.putCharSequence("AccessibilityNodeInfo.roleDescription", kind) }
}

/** Gives any view the look, the states, the touch size and the role of a variant. Text and behaviour stay as they are. */
fun <T : View> T.look(v: Variant, on: Boolean = false, tall: Float = Tok.CONTROL): T {
    background = Skin(context, v, tall); isSelected = on; isFocusable = true
    if (v != Variant.CARD && v != Variant.FIELD) { minimumHeight = dp(Tok.TOUCH).toInt(); minimumWidth = dp(Tok.TOUCH).toInt() }
    if (v != Variant.FIELD) accessibilityDelegate = Role("android.widget.Button", if (v == Variant.TAB || v == Variant.NAV) "tab" else null)
    if (this is TextView && v != Variant.CARD && v != Variant.FIELD) { minHeight = dp(Tok.TOUCH).toInt(); minWidth = dp(Tok.TOUCH).toInt(); gravity = Gravity.CENTER; setTextColor(inks(v)); val h = dp(if (v == Variant.ICON || v == Variant.TAB) 2f else Tok.M).toInt(); setPadding(h, 0, h, 0) }
    if (v != Variant.FIELD) squishy(if (v == Variant.CARD) .98f else .94f)
    return this
}
/** A button with a text. */
fun uiButton(ctx: Context, text: CharSequence, v: Variant = Variant.SECONDARY, on: Boolean = false, f: ((View) -> Unit)? = null): TextView = TextView(ctx).apply {
    this.text = text; maxLines = 1; textSize = if (v == Variant.PRIMARY || v == Variant.GHOST || v == Variant.DANGER) Tok.ACTION else Tok.LABEL; if (v == Variant.PRIMARY) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    look(v, on); if (f != null) setOnClickListener(f) }

/** Loading: the text makes way for a turning ring and taps do nothing until it is over. */
fun TextView.busy(on: Boolean) { val s = background as? Skin ?: return; if (s.busy == on) return; s.busy = on; isClickable = !on
    if (on) { s.before = textColors to contentDescription; setTextColor(0); contentDescription = "$text, loading" } else s.before?.let { (c, d) -> setTextColor(c); contentDescription = d } }
/** Error: a red border; screen readers say why. null = all right again. */
fun View.fault(why: String?) { (background as? Skin)?.fault = why != null; if (this !is EditText) contentDescription = why; if (why != null) announceForAccessibility(why) }

/** Text field. [check] says what is wrong with a text, or null; windows ask it before they close. */
class UiInput(ctx: Context) : EditText(ctx) {
    var check: ((String) -> String?)? = null
    /** Called with the message, or null when it is gone. */ var onProblem: ((String?) -> Unit)? = null
    init { look(Variant.FIELD); setSingleLine(); setTextColor(ColorStateList(arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf()), intArrayOf(Tok.OFF, Tok.TEXT))); setHintTextColor(Tok.FAINT); textSize = Tok.SUBTITLE; minHeight = dp(Tok.TOUCH).toInt(); setPadding(dp(Tok.M).toInt(), dp(Tok.S).toInt(), dp(Tok.M).toInt(), dp(Tok.S).toInt()); highlightColor = Theme.a(0x55)
        addTextChangedListener(object : android.text.TextWatcher { override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}; override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}; override fun afterTextChanged(s: android.text.Editable?) { show(null) } }) }
    /** Whether the text is all right; otherwise shows why not. */
    fun valid(): Boolean { val w = check?.invoke(text.toString()); show(w); return w == null }
    /** Shows or removes a message. */
    private fun show(w: String?) { fault(w); onProblem?.invoke(w) }
    override fun onInitializeAccessibilityNodeInfo(i: AccessibilityNodeInfo) { super.onInitializeAccessibilityNodeInfo(i); check?.invoke(text.toString())?.let { if ((background as? Skin)?.fault == true) { i.isContentInvalid = true; i.error = it } } }
}

/** What a picture tile shows while there is no picture: a slow pulse while loading, a sign when it can't be read. */
class TileState(private val ctx: Context, private val broken: Boolean) : Drawable() {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tick = Runnable { invalidateSelf() }
    override fun draw(c: Canvas) { val b = bounds; c.drawColor(Tok.surface)
        if (!broken) { if (!android.animation.ValueAnimator.areAnimatorsEnabled()) return; val k = Math.sin(SystemClock.uptimeMillis() % 1600 / 1600.0 * 2 * Math.PI) * .5 + .5; p.color = Tok.raised; p.alpha = (k * 255).toInt(); c.drawRect(b, p); scheduleSelf(tick, SystemClock.uptimeMillis() + 50); return }
        val s = ctx.dp(11f); val x = b.exactCenterX(); val y = b.exactCenterY() - ctx.dp(9f); p.style = Paint.Style.STROKE; p.strokeWidth = ctx.dp(1.6f); p.color = Tok.MUTED; c.drawCircle(x, y, s, p); c.drawLine(x, y - s * .5f, x, y + s * .12f, p); p.style = Paint.Style.FILL; c.drawCircle(x, y + s * .5f, ctx.dp(1.2f), p); p.textSize = ctx.dp(Tok.CAPTION); p.textAlign = Paint.Align.CENTER; c.drawText("Can't be read", x, y + s + ctx.dp(16f), p) }
    override fun setAlpha(a: Int) {}
    override fun setColorFilter(f: ColorFilter?) {}
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.OPAQUE
}

/** A whole area without content: loading, empty or an error, each with a title, a sentence and, if something can be done, a button. */
class ScreenState(ctx: Context) : LinearLayout(ctx) {
    private val ring = View(ctx).apply { background = Skin(ctx, Variant.ICON).apply { busy = true } }; private val title = TextView(ctx).apply { textSize = Tok.SUBTITLE; setTextColor(Tok.TEXT); gravity = Gravity.CENTER; typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL) }
    private val text = TextView(ctx).apply { textSize = Tok.BODY; setTextColor(Tok.MUTED); gravity = Gravity.CENTER; setLineSpacing(0f, 1.15f) }; private var button: View? = null
    init { orientation = VERTICAL; gravity = Gravity.CENTER; val p = dp(40f).toInt(); setPadding(p, 0, p, 0); addView(ring, LayoutParams(dp(Tok.TOUCH).toInt(), dp(Tok.TOUCH).toInt())); addView(title); addView(text, LayoutParams(-2, -2).apply { topMargin = dp(Tok.S).toInt() }); accessibilityLiveRegion = ACCESSIBILITY_LIVE_REGION_POLITE; visibility = GONE }
    /** Shows one state. */
    private fun put(t: String, s: String, spin: Boolean, action: String?, v: Variant, f: (() -> Unit)?) { visibility = VISIBLE; ring.visibility = if (spin) VISIBLE else GONE; title.text = t; text.text = s; text.visibility = if (s.isEmpty()) GONE else VISIBLE; button?.let { removeView(it) }; button = null
        if (action != null && f != null) { val b = uiButton(context, action, v) { f() }; button = b; addView(b, LayoutParams(-2, -2).apply { topMargin = dp(Tok.M).toInt() }) } }
    /** Something is on its way. */
    fun loading(t: String) = put(t, "", true, null, Variant.PRIMARY, null)
    /** Nothing here yet, and what to do about it. */
    fun empty(t: String, s: String, action: String? = null, f: (() -> Unit)? = null) = put(t, s, false, action, Variant.PRIMARY, f)
    /** It didn't work, why, and the way on. */
    fun error(t: String, s: String, action: String? = null, f: (() -> Unit)? = null) = put(t, s, false, action, Variant.SECONDARY, f)
    /** There is content now. */
    fun hide() { visibility = GONE }
}

/** Every part in every state on one page, for checking changes. Not in any menu: adb shell am start -n <package>/.UiSheetActivity (as root). */
class UiSheetActivity : android.app.Activity() {
    override fun onCreate(b: android.os.Bundle?) { super.onCreate(b); Theme.load(this); val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; val p = dp(Tok.L).toInt(); setPadding(p, p, p, p) }
        /** A view held in one state, as the drawing sees it. */
        fun hold(v: TextView, s: Int): TextView = v.apply { val k = background as Skin; if (s != 0) { background = null; background = object : Drawable() { override fun draw(c: Canvas) { k.bounds = bounds; k.state = v.drawableState + s; k.draw(c) }; override fun setAlpha(a: Int) {}; override fun setColorFilter(f: ColorFilter?) {}; @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT } } }
        for (v in Variant.values()) { col.addView(TextView(this).apply { text = v.name.lowercase(); textSize = Tok.CAPTION; setTextColor(Tok.FAINT); setPadding(0, dp(Tok.S).toInt(), 0, 0) }); var row = LinearLayout(this); var n = 0
            fun add(t: String, f: (TextView) -> Unit) { if (n++ % 4 == 0) { row = LinearLayout(this); col.addView(row) }; val x: TextView = if (v == Variant.FIELD) UiInput(this).apply { setText(t) } else uiButton(this, t, v).apply { if (v == Variant.CARD) { minHeight = dp(Tok.TOUCH).toInt(); gravity = Gravity.CENTER } }; x.textSize = Tok.LABEL; row.addView(x, LinearLayout.LayoutParams(0, -2, 1f).apply { val m = dp(3f).toInt(); setMargins(m, 0, m, dp(Tok.XS).toInt()) }); f(x) }
            add("Default") {}; add("Pressed") { hold(it, android.R.attr.state_pressed) }; add("Hover") { hold(it, android.R.attr.state_hovered) }; add("Focus") { hold(it, android.R.attr.state_focused) }; if (v != Variant.PRIMARY && v != Variant.GHOST && v != Variant.DANGER && v != Variant.FIELD) add("Selected") { it.isSelected = true }; add("Disabled") { it.isEnabled = false }; add("Loading") { it.busy(true) }; add("Error") { (it.background as Skin).fault = true } }
        col.addView(ScreenState(this).apply { empty("Empty", "Says what belongs here and what to do.", "Main action") {} }, LinearLayout.LayoutParams(-1, dp(170f).toInt()))
        setContentView(android.widget.ScrollView(this).apply { setBackgroundColor(Tok.PANEL); fitsSystemWindows = true; addView(col) }) }
}
