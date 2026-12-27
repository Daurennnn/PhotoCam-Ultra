package com.photocamultra

import android.content.Context
import android.graphics.*
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/** One page of the tutorial; [targets] are the buttons it is about (none = just the text). */
class TutorialStep(val title: String, val text: String, val targets: () -> List<View> = { emptyList() })

/** Short tour over the camera screen: the button in question stays lit, a card explains it. */
class TutorialView(ctx: Context, private val steps: List<TutorialStep>, private val onEnd: () -> Unit) : FrameLayout(ctx) {
    private var at = 0
    private val holes = ArrayList<RectF>()
    /** All lights together: the card stays clear of it. */
    private val hole = RectF()
    private val path = Path()
    private val dim = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xC4000000.toInt() }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = ctx.dp(2f); color = Theme.accent }
    private val title = TextView(ctx).apply { textSize = 18f; setTextColor(Color.WHITE); typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL) }
    private val body = TextView(ctx).apply { textSize = 14.5f; setTextColor(0xFFC8C8C8.toInt()); setLineSpacing(0f, 1.12f); setPadding(0, dp(8f).toInt(), 0, dp(14f).toInt()) }
    private val count = TextView(ctx).apply { textSize = 12.5f; setTextColor(0xFF9E9E9E.toInt()) }
    private val skip = button("Skip", false) { end() }
    private val back = button("Previous", false) { go(at - 1) }
    private val next = button("Next", true) { if (at == steps.size - 1) end() else go(at + 1) }
    private val card = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL; isClickable = true
        background = android.graphics.drawable.GradientDrawable().apply { setColor(Theme.surface); cornerRadius = Theme.r(dp(20f)); setStroke(dp(1f).toInt(), Theme.a(0x55)) }
        val p = dp(20f).toInt(); setPadding(p, dp(16f).toInt(), p, dp(14f).toInt())
        addView(LinearLayout(ctx).apply { gravity = Gravity.CENTER_VERTICAL; addView(title, LinearLayout.LayoutParams(0, -2, 1f)); addView(count) })
        addView(body)
        addView(LinearLayout(ctx).apply { gravity = Gravity.CENTER_VERTICAL
            addView(skip); addView(View(ctx), LinearLayout.LayoutParams(0, 1, 1f)); addView(back)
            addView(next, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = dp(8f).toInt() }) })
    }
    private val onRot: (Int) -> Unit = { post { place() } }

    init {
        setWillNotDraw(false)
        addView(card, LayoutParams(-2, -2)); card.visibility = INVISIBLE
        addOnLayoutChangeListener { _, l, t, r, b, ol, ot, or, ob -> if (r - l != or - ol || b - t != ob - ot) post { place() } }
        go(0)
    }

    /** A button of the tour card. */
    private fun button(t: String, main: Boolean, f: () -> Unit) = TextView(context).apply {
        text = t; textSize = 14.5f; gravity = Gravity.CENTER; setTextColor(if (main) 0xFF111111.toInt() else Color.WHITE)
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL); minHeight = dp(42f).toInt()
        setPadding(dp(if (main) 20f else 12f).toInt(), 0, dp(if (main) 20f else 12f).toInt(), 0)
        if (main) background = android.graphics.drawable.GradientDrawable().apply { setColor(Theme.accent); cornerRadius = Theme.r(dp(14f)) }
        setOnClickListener { f() }; squishy()
    }

    /** Shows step [i] and lights up its buttons. */
    private fun go(i: Int) {
        at = i.coerceIn(0, steps.size - 1); val s = steps[at]
        title.text = s.title; body.text = s.text; count.text = "${at + 1} / ${steps.size}"
        back.visibility = if (at == 0) GONE else VISIBLE
        skip.visibility = if (at == steps.size - 1) INVISIBLE else VISIBLE
        next.text = if (at == steps.size - 1) "Done" else "Next"
        post { place() }
    }
    /** Closes the tour. */
    private fun end() { Theme.rotListeners.remove(onRot); (parent as? ViewGroup)?.removeView(this); onEnd() }
    /** Back key: one page back, or out of the tour on the first page. */
    fun back() { if (at > 0) go(at - 1) else end() }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); Theme.rotListeners.add(onRot) }
    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); Theme.rotListeners.remove(onRot) }

    /** Where a view sits, without its own turning (buttons turn with the phone, their place doesn't). */
    private fun boxOf(v: View): RectF {
        var x = 0f; var y = 0f; var c: View? = v
        while (c != null && c !== parent) { x += c.left + c.translationX; y += c.top + c.translationY
            val p = c.parent as? View; if (p != null && p !== parent) { x -= p.scrollX; y -= p.scrollY }; c = p }
        return RectF(x - left, y - top, x - left + v.width, y - top + v.height)
    }

    /** Lights the target and puts the card, upright for the person, on the side with more room. */
    private fun place() {
        if (width == 0) return
        // Buttons side by side share one light; ones further apart get their own.
        holes.clear()
        for (v in steps[at].targets()) if (v.isShown && v.width > 0) {
            val b = boxOf(v); b.inset(-dp(5f), -dp(5f))
            while (true) { val near = holes.firstOrNull { RectF.intersects(it, b) } ?: break; b.union(near); holes.remove(near) }
            holes.add(b)
        }
        val e = dp(3f)
        for (b in holes) b.set(maxOf(b.left, e), maxOf(b.top, e), minOf(b.right, width - e), minOf(b.bottom, height - e))
        hole.setEmpty(); holes.forEach { hole.union(it) }
        val rot = Theme.uiRot; val side = rot % 180 != 0
        val cw = minOf(dp(340f), (if (side) height * 0.6f else width - dp(28f))).toInt()
        card.measure(MeasureSpec.makeMeasureSpec(cw, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
        val ch = card.measuredHeight; val vh = if (side) cw else ch                 // height it takes on the screen
        val m = dp(14f)
        val cy = when {
            hole.isEmpty -> height / 2f
            hole.top > height - hole.bottom -> (hole.top - m - vh / 2f).coerceAtMost(height * 0.5f + vh * 0.25f)     // above
            else -> (hole.bottom + m + vh / 2f).coerceAtLeast(height * 0.5f - vh * 0.25f)                              // below
        }.coerceIn(vh / 2f + m, maxOf(vh / 2f + m, height - vh / 2f - m))
        val x = (this.width - cw) / 2; val y = (cy - ch / 2f).toInt()
        card.layoutParams = LayoutParams(cw, ch).apply { leftMargin = x; topMargin = y }
        card.rotation = rot.toFloat(); card.visibility = VISIBLE
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        path.reset(); path.fillType = Path.FillType.EVEN_ODD
        path.addRect(0f, 0f, width.toFloat(), height.toFloat(), Path.Direction.CW)
        val r = Theme.r(dp(14f)); holes.forEach { path.addRoundRect(it, r, r, Path.Direction.CW) }
        c.drawPath(path, dim)
        holes.forEach { c.drawRoundRect(it, r, r, ring) }
    }
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent) = true          // the camera behind doesn't react
}
