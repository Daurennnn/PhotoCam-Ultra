package com.photocamultra

import android.content.Context
import android.graphics.*
import android.view.View
import android.widget.HorizontalScrollView
import android.widget.LinearLayout

/** One square of the filter strip: the live picture with the filter on it and a small title. */
class FilterTile(ctx: Context, private val title: String, private val personal: Boolean) : View(ctx) {
    var selectedTile = false; set(v) { field = v; invalidate() }
    private var bmp: Bitmap? = null
    private val clip = Path(); private val r = RectF(); private val src = Rect()
    private val p = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val bg = Paint(Paint.ANTI_ALIAS_FLAG); private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val shade = Paint().apply { color = 0x99000000.toInt() }
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL) }
    private val dots = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x99FFFFFF.toInt(); style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND
        strokeWidth = ctx.dp(1.2f); pathEffect = DashPathEffect(floatArrayOf(0.01f, ctx.dp(3f)), 0f) }
    private val line = Path()
    init { squishy(0.95f); contentDescription = title }

    /** New live picture for the squares: [side]×[side] pixels. */
    fun setPicture(px: IntArray?, side: Int) {
        if (px == null) { bmp = null } else {
            val b = bmp?.takeIf { it.width == side } ?: Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888).also { bmp = it }
            b.setPixels(px, 0, side, 0, 0, side, side)
        }
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        val s = minOf(width, height).toFloat(); val rad = Theme.r(dp(12f)); val e = dp(1.5f)
        r.set(e, e, s - e, s - e)
        bg.color = Theme.alpha(Theme.surface2, 0xF2); c.drawRoundRect(r, rad, rad, bg)
        val b = bmp
        c.save(); clip.reset(); clip.addRoundRect(r, rad, rad, Path.Direction.CW); c.clipPath(clip)
        if (b != null) { src.set(0, 0, b.width, b.height); c.drawBitmap(b, src, r, p) }
        // The picture sits like the preview; only the title turns with the phone.
        c.rotate(Theme.uiRot.toFloat(), s / 2, s / 2)
        val bar = dp(19f)
        if (b != null) c.drawRect(0f, s - bar, s, s, shade)
        txt.color = if (selectedTile) Theme.accent else Color.WHITE
        txt.textSize = dp(10.5f); val room = s - dp(8f)
        val tw = txt.measureText(title); if (tw > room) txt.textSize = (txt.textSize * room / tw).coerceAtLeast(dp(8f))
        var t = title; while (t.length > 2 && txt.measureText(t) > room) t = t.dropLast(2) + "…"
        val y = if (b != null) s - bar / 2 - (txt.ascent() + txt.descent()) / 2 else s / 2 - (txt.ascent() + txt.descent()) / 2
        c.drawText(t, s / 2, y, txt)
        if (personal) { val w = txt.measureText(t) / 2; line.reset(); line.moveTo(s / 2 - w, y + dp(3.4f)); line.lineTo(s / 2 + w, y + dp(3.4f)); c.drawPath(line, dots) }
        c.restore()
        ring.strokeWidth = dp(if (selectedTile) 2.2f else 1f); ring.color = if (selectedTile) Theme.accent else 0x40FFFFFF
        c.drawRoundRect(r, rad, rad, ring)
    }
}

/** The filters in a row across the short side of the phone, above the lens numbers. */
class FilterStrip(ctx: Context) : HorizontalScrollView(ctx) {
    /** [table] = 33³ colours (null = natural colours); asked for on a background thread, only when the square comes into view. */
    class Item(val title: String, val personal: Boolean, val selected: Boolean, val table: () -> IntArray?, val picture: Boolean = true, val onPick: () -> Unit)
    private val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dp(8f).toInt(), 0, dp(8f).toInt(), 0) }
    private var items = listOf<Item>()
    /** First and last square on screen, plus one on each side. */
    @Volatile private var seen = 0..6
    @Volatile private var lastPx: IntArray? = null; private var lastSide = 0
    private val work = java.util.concurrent.Executors.newSingleThreadExecutor()
    private val behind = java.util.concurrent.atomic.AtomicInteger(0)
    private var tiles = listOf<FilterTile>()
    init { isHorizontalScrollBarEnabled = false; addView(row); isFillViewport = false }

    /** Fills the strip with these filters. */
    fun show(list: List<Item>) {
        items = list; row.removeAllViews()
        val side = dp(72f).toInt()
        tiles = list.map { it2 -> FilterTile(context, it2.title, it2.personal).apply {
            selectedTile = it2.selected
            setOnClickListener { if (it2.picture) tiles.forEach { t -> t.selectedTile = t === this }; it2.onPick() } } }
        tiles.forEachIndexed { i, it -> row.addView(it, LinearLayout.LayoutParams(side, side).apply { rightMargin = dp(6f).toInt() })
            // A line between "Standard" (no filter) and the films.
            if (list[i].title == Look.NATURAL.label) row.addView(View(context).apply { setBackgroundColor(Theme.a(0x90)) }, LinearLayout.LayoutParams(dp(1.5f).toInt().coerceAtLeast(2), dp(46f).toInt()).apply { leftMargin = dp(3f).toInt(); rightMargin = dp(9f).toInt(); gravity = android.view.Gravity.CENTER_VERTICAL }) }
        see()
        val sel = list.indexOfFirst { it.selected }
        scrollTo(0, 0)
        // The strip has no size yet when it opens for the first time: move to the filter in use once it has.
        if (sel > 2) { val go = Runnable { scrollTo((sel - 1) * (side + dp(6f).toInt()), 0) }
            row.addOnLayoutChangeListener(object : OnLayoutChangeListener { override fun onLayoutChange(v: View?, a: Int, b: Int, c: Int, d: Int, e: Int, f: Int, g: Int, h: Int) { row.removeOnLayoutChangeListener(this); post(go) } }) }
    }

    /** Any thread: colours the small picture once per filter and hands the results to the tiles. */
    fun feed(px: IntArray, side: Int) {
        lastPx = px; lastSide = side
        if (behind.get() > 0) return            // still busy with the last one: skip, never queue up
        behind.incrementAndGet(); work.execute { try { colour(px, side, seen, items) } finally { behind.decrementAndGet() }
            if (again) { again = false; post { lastPx?.let { feed(it, lastSide) } } } }
    }
    /** Scrolled while busy: once more with the squares now on screen. */
    @Volatile private var again = false
    /** Only the squares on screen are coloured, so the number of films doesn't matter. */
    private fun colour(px: IntArray, side: Int, range: IntRange, list: List<Item>) {
        val out = range.mapNotNull { i -> list.getOrNull(i)?.takeIf { it.picture }?.let { i to (it.table()?.let { t -> IntArray(px.size) { k -> lookUp(t, px[k]) } } ?: px) } }
        post { if (list === items) for ((i, p) in out) tiles[i].setPicture(p, side) }
    }
    /** Tells which filters are visible, so only those get a live picture. */
    private fun see() { val one = dp(72f) + dp(6f); val a = ((scrollX - dp(8f)) / one).toInt(); seen = (a - 1).coerceAtLeast(0)..(a + (width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels) / one.toInt() + 2) }
    override fun onScrollChanged(l: Int, t: Int, ol: Int, ot: Int) { super.onScrollChanged(l, t, ol, ot)
        val old = seen; see(); val p = lastPx
        if (p != null && (seen.first < old.first || seen.last > old.last)) { if (behind.get() > 0) again = true else feed(p, lastSide) } }          // new squares get their picture at once
    /** Turns the names with the phone. */
    fun turn() = tiles.forEach { it.invalidate() }

    companion object {
        fun lookUp(t: IntArray, p: Int): Int {
            val ri = (((p shr 16) and 255) * 32 + 127) / 255; val gi = (((p shr 8) and 255) * 32 + 127) / 255; val bi = ((p and 255) * 32 + 127) / 255
            return (p and 0xFF000000.toInt()) or t[(bi * 33 + gi) * 33 + ri]
        }
    }
}

/** Small battery shown while battery saving is on; tap to turn it off. */
class EcoButton(ctx: Context) : View(ctx) {
    private val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x99000000.toInt() }
    private val st = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = ctx.dp(1.5f); color = 0xFF69F0AE.toInt() }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF69F0AE.toInt() }
    private val r = RectF()
    init { squishy(); contentDescription = "Turn off battery saving" }
    override fun onDraw(c: Canvas) {
        val cx = width / 2f; val cy = height / 2f
        c.drawCircle(cx, cy, minOf(cx, cy) * 30 / Tok.TOUCH, bg)
        val w = dp(6.5f); val h = dp(4f)
        r.set(cx - w, cy - h, cx + w - dp(1f), cy + h); c.drawRoundRect(r, dp(1.5f), dp(1.5f), st)
        c.drawRect(cx + w, cy - dp(1.6f), cx + w + dp(1.6f), cy + dp(1.6f), fill)
        c.drawRect(cx - w + dp(1.8f), cy - h + dp(1.8f), cx - w + dp(5f), cy + h - dp(1.8f), fill)
    }
}

/** Small round button at the top right in AF-C Wide: shows or hides the AF points. Crossed out while they are hidden. */
class DotButton(ctx: Context) : View(ctx) {
    var on = true; set(v) { field = v; contentDescription = if (v) "Hide AF points" else "Show AF points"; invalidate() }
    private val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x99000000.toInt() }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = ctx.dp(1.6f); strokeCap = Paint.Cap.ROUND }
    init { squishy() }
    override fun onDraw(c: Canvas) {
        val cx = width / 2f; val cy = height / 2f
        c.drawCircle(cx, cy, minOf(cx, cy) * 30 / Tok.TOUCH, bg)
        p.color = if (on) 0xFF69F0AE.toInt() else 0xFFB0B0B0.toInt(); val s = dp(1.5f); val g = dp(5f)
        for (y in -1..1) for (x in -1..1) c.drawRect(cx + x * g - s, cy + y * g - s, cx + x * g + s, cy + y * g + s, p)
        if (!on) { p.color = 0xFFFFFFFF.toInt(); val d = dp(8f); c.drawLine(cx - d, cy - d, cx + d, cy + d, p) }
    }
}
