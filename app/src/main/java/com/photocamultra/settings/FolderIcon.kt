package com.photocamultra

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import kotlin.math.cos
import kotlin.math.sin

/** Icon of a settings folder. Plain beside its card; in the strip the open folder's icon sits on its own colour. */
class FolderIcon(ctx: Context, private val kind: Int, private val color: Int) : View(ctx) {
    /** This folder is open. */
    var now = false
    /** 0 = home page, 1 = strip. */
    var t = 0f; set(v) { field = v; invalidate() }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val f = Paint(Paint.ANTI_ALIAS_FLAG); private val r = RectF(); private val path = Path()
    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val cx = w / 2; val u = w / 28f; val k = 1f - 0.30f * t
        c.save(); c.scale(k, k, cx, cx)                  // smaller in the strip; the touch area keeps its size
        // Home: a square in the folder's colour. Strip: only the open one keeps it.
        val a = if (now) 1f else 1f - t
        r.set(dp(3f), dp(3f), w - dp(3f), w - dp(3f)); f.style = Paint.Style.FILL; f.color = color; f.alpha = (255 * a).toInt(); val q = Theme.r(dp(12f)); if (a > 0) c.drawRoundRect(r, q, q, f)
        p.color = Color.WHITE; f.color = Color.WHITE; f.alpha = 255
        // Drawn solid and made transparent as a whole: single see-through lines would show where they cross.
        val dim = if (now) 255 else (255 - 85 * t).toInt(); c.saveLayerAlpha(0f, 0f, w, w, dim); c.translate(cx, cx); c.scale(u, u); p.strokeWidth = 1.5f
        when (kind) {
            CAMERA -> { path.reset(); path.moveTo(-8f, -4f); path.lineTo(-4.2f, -4f); path.lineTo(-2.8f, -6.4f); path.lineTo(2.8f, -6.4f); path.lineTo(4.2f, -4f); path.lineTo(8f, -4f); path.lineTo(8f, 6f); path.lineTo(-8f, 6f); path.close(); c.drawPath(path, p); c.drawCircle(0f, .8f, 3.2f, p) }
            MODES -> { c.drawRect(-8f, -7f, 3f, 1.5f, p)
                p.color = 0xFFC4C4C4.toInt(); path.reset(); path.moveTo(5.5f, -4.5f); path.lineTo(5.5f, 4f); path.lineTo(-5.5f, 4f); path.moveTo(8f, -2f); path.lineTo(8f, 6.5f); path.lineTo(-3f, 6.5f); c.drawPath(path, p) }
            FILM -> { c.drawRect(-8f, -6f, 8f, 6f, p); for (i in 0..4) { val x = -6.4f + i * 3.2f; c.drawRect(x - .7f, -4.7f, x + .7f, -3.4f, f); c.drawRect(x - .7f, 3.4f, x + .7f, 4.7f, f) }; c.drawLine(-8f, -2.2f, 8f, -2.2f, p); c.drawLine(-8f, 2.2f, 8f, 2.2f, p) }
            PHOTO -> { c.drawRect(-8f, -6.5f, 8f, 6.5f, p); c.drawCircle(4f, -2.8f, 1.5f, p); path.reset(); path.moveTo(-7.4f, 4.5f); path.lineTo(-2.6f, -1.6f); path.lineTo(1.4f, 3f); path.lineTo(3.6f, .8f); path.lineTo(7.4f, 4.6f); c.drawPath(path, p) }
            GEAR -> { c.drawCircle(0f, 0f, 5f, p); c.drawCircle(0f, 0f, 1.9f, p); for (i in 0..7) { val k = i * Math.PI / 4; val s = sin(k).toFloat(); val o = cos(k).toFloat(); c.drawLine(o * 5.4f, s * 5.4f, o * 7.8f, s * 7.8f, p) } }
            TOUR -> { c.drawCircle(0f, 0f, 7.5f, p); path.reset(); path.moveTo(-2.2f, -3.6f); path.lineTo(4f, 0f); path.lineTo(-2.2f, 3.6f); path.close(); c.drawPath(path, f) }
        }
        c.restore(); c.restore()
    }
    companion object { const val CAMERA = 0; const val MODES = 1; const val FILM = 2; const val PHOTO = 3; const val GEAR = 4; const val TOUR = 5 }
}
