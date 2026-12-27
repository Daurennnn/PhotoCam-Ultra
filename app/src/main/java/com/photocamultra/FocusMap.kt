package com.photocamultra

import android.content.Context
import android.graphics.*
import android.view.View

/** Small whole picture shown while the focus zoom is on, with a frame around the part that fills the screen. */
class FocusMap(ctx: Context) : View(ctx) {
    private var bmp: Bitmap? = null
    private val part = RectF(0f, 0f, 1f, 1f)
    private val r = RectF(); private val f = RectF(); private val clip = Path()
    private val p = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xCC141414.toInt() }
    private val dim = Paint().apply { color = 0x80000000.toInt() }
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = ctx.dp(1f); color = 0x80FFFFFF.toInt() }
    private val mark = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = ctx.dp(1.8f) }

    /** Visible part as fractions of the whole picture (0..1, y down). */
    fun setPart(left: Float, top: Float, w: Float, h: Float) { part.set(left, top, left + w, top + h); invalidate() }
    /** Forgets the old picture, so it doesn't flash up next time. */
    fun clear() { bmp = null; invalidate() }
    /** New small picture of the whole view, upright pixels. */
    fun setPicture(px: IntArray, w: Int, h: Int) {
        val b = bmp?.takeIf { it.width == w && it.height == h } ?: Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { bmp = it }
        b.setPixels(px, 0, w, 0, 0, w, h); invalidate()
    }

    override fun onDraw(c: Canvas) {
        val e = dp(1f); r.set(e, e, width - e, height - e); val rad = Theme.r(dp(8f))
        c.drawRoundRect(r, rad, rad, bg)
        f.set(r.left + part.left * r.width(), r.top + part.top * r.height(), r.left + part.right * r.width(), r.top + part.bottom * r.height())
        c.save(); clip.reset(); clip.addRoundRect(r, rad, rad, Path.Direction.CW); c.clipPath(clip)
        bmp?.let { c.drawBitmap(it, null, r, p) }
        // Everything outside the visible part is darker.
        c.drawRect(r.left, r.top, r.right, f.top, dim); c.drawRect(r.left, f.bottom, r.right, r.bottom, dim)
        c.drawRect(r.left, f.top, f.left, f.bottom, dim); c.drawRect(f.right, f.top, r.right, f.bottom, dim)
        c.restore()
        c.drawRoundRect(r, rad, rad, edge)
        mark.color = Theme.accent; val k = minOf(Theme.r(dp(2.5f)), f.width() / 3)
        c.drawRoundRect(f, k, k, mark)
    }

    companion object {
        /** The part of the frame on screen: [zoom] = crop zoom of the preview, [mag] = focus zoom around view point (mx, my). Same maths as GlPreview. */
        fun part(zoom: Float, mag: Float, mx: Float, my: Float, midX: Float = 0f, midY: Float = 0f): FloatArray {
            val z = zoom.coerceAtLeast(1f); val s = 1f / (z * mag.coerceAtLeast(1f))
            return floatArrayOf(0.5f + midX + (mx - 0.5f) / z - mx * s, 0.5f + midY + (my - 0.5f) / z - my * s, s, s)
        }
    }
}
