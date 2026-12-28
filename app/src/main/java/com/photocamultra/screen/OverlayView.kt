package com.photocamultra

import android.content.Context
import android.graphics.*
import android.view.View
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Draws on top of the preview: crop / zoom frame, guides, level, histogram, focus box, progress. */
class OverlayView(ctx: Context) : View(ctx) {
    var guide = Guide.THIRDS
    var guideAlpha = 140
    var ratio = Ratio.R4_3
    var zoom = 1f
    var zoomLabel = ""
    var showHist = true
    var showLevel = true
    /** A focus point or the focus zoom has come or gone: the AF points and their button depend on both. */
    var onFocusShown: (() -> Unit)? = null
    var focusPoint: PointF? = null; set(v) { val was = field == null; field = v; if (was != (v == null)) onFocusShown?.invoke() }
    /** true while the focus square is being dragged */
    var focusDragging = false
    /** Separate spot-metering point (null = metering follows the focus square). */
    var exposePoint: PointF? = null
    var exposeDragging = false
    private val ep = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = 0xFFFFFFFF.toInt() }
    private val epFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x33FFFFFF }
    /** Where the square is drawn; it glides toward focusPoint. */
    private var shownPt: PointF? = null
    /** true = spot metering: the square also meters */
    var focusMeters = false
    /** AF-T: the square follows the subject; grey when the subject was lost. */
    var focusTracking = false
    /** Show a small × on the focus square (AF-C / AF-T) to remove it. */
    var focusClearable = false
    /** Shown under the focus square for a moment after a tap: how long focusing took. */
    var afTime: String? = null
    /** Battery · free space · shots left · format, top-right. */
    var statusText: String? = null
    var statusWarn = false
    /** Space kept clear at the top right for the battery-saving button (upright phone). */
    var statusRight = 0f
    /** Second line under the status: notes for the current drive mode (ND frames, battery estimate, focus range). */
    var noteText: String? = null
    var noteWarn = false
    private val rawP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xE6FFFFFF.toInt(); setShadowLayer(dp(2f), 0f, 0f, 0xCC000000.toInt()) }
    /** Shortens text with "…" to fit a width (keeps notes clear of the histogram). */
    private fun fit(t: String, p: Paint, maxW: Float): String {
        if (p.measureText(t) <= maxW) return t
        var e = t.length; while (e > 1 && p.measureText(t, 0, e) + p.measureText("…") > maxW) e--
        return t.substring(0, e).trimEnd() + "…"
    }
    private val stP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xD9FFFFFF.toInt(); textSize = dp(10.5f); textAlign = Paint.Align.RIGHT; setShadowLayer(dp(2f), 0f, 0f, 0xCC000000.toInt()) }
    /** AF-C center area with no point: dim brackets in the middle. */
    var centerHint = false
    private val xp = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = dp(1.8f); color = Color.WHITE; strokeCap = Paint.Cap.ROUND }
    private val xBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xB3000000.toInt() }
    /** AF-S: small precise spot. */
    var focusSmall = false
    /** Box drawn in the theme colour (AF-C and AF-S only). */
    var focusColored = true
    /** Rotation of the read-outs so they stay upright: 0, 90, 180 or 270 (follows the phone). */
    var hudRot = 0; set(v) { if (field != v) { field = v; invalidate() } }
    /** Side of the focus square on the screen. */
    private fun squareSize() = dp(if (focusDragging) 40f else if (focusSmall) 18f else 34f)
    /** Where the × sits (top-right corner of the square), or null. */
    private fun xCenter(): PointF? { val p = shownPt ?: focusPoint ?: return null; if (!focusClearable) return null; val s = squareSize(); return PointF(p.x + s, p.y - s) }
    /** Whether a touch hits the × that removes the focus point. */
    fun hitClear(x: Float, y: Float): Boolean = xCenter()?.let { abs(x - it.x) < dp(22f) && abs(y - it.y) < dp(22f) } ?: false
    var focusLost = false
    /** Wide AF area: places in focus on the screen, x, y pairs. */
    var afDots: FloatArray? = null; set(v) { if (field == null && v == null) return; field = v; invalidate() }
    private val dotP = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = context.dp(1.4f); color = 0xFF69F0AE.toInt() }
    /** Face priority: faces as shares of the whole picture, the one in focus first. */
    var faces: List<RectF> = emptyList(); set(v) { if (field.isEmpty() && v.isEmpty()) return; field = v; invalidate() }
    private val faceNow = ArrayList<RectF>(); private val faceP = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    /** Coloured square for the face in focus, thin white ones for the others; they glide to new places. */
    private fun drawFaces(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); val old = faceNow.toList(); faceNow.clear(); var moving = false
        faces.forEachIndexed { i, f ->
            // Enlarged preview: only the crop is on screen.
            val z = if (cropFrame) 1f else zoom.coerceAtLeast(1f)
            val mx = if (z > 1f) cropX else 0f; val my = if (z > 1f) cropY else 0f
            fun px(v: Float): Float { return (0.5f + (v - 0.5f - mx) * z) * w }
            fun py(v: Float): Float { return (0.5f + (v - 0.5f - my) * z) * h }
            // A square around the face that glides to its new place instead of jumping.
            val cx = (px(f.left) + px(f.right)) / 2; val cy = (py(f.top) + py(f.bottom)) / 2; val s = max(px(f.right) - px(f.left), py(f.bottom) - py(f.top)) / 2
            val to = RectF(cx - s, cy - s, cx + s, cy + s)
            old.minByOrNull { abs(it.centerX() - cx) + abs(it.centerY() - cy) }?.takeIf { abs(it.centerX() - cx) < s * 1.5f && abs(it.centerY() - cy) < s * 1.5f }?.let { o -> val k = 0.35f
                val m = RectF(o.left + (to.left - o.left) * k, o.top + (to.top - o.top) * k, o.right + (to.right - o.right) * k, o.bottom + (to.bottom - o.bottom) * k); if (abs(m.left - to.left) + abs(m.top - to.top) > 1f) moving = true; to.set(m) }
            faceNow.add(to)
            faceP.color = if (i == 0) Theme.accent else 0x99FFFFFF.toInt(); faceP.strokeWidth = dp(if (i == 0) 2f else 1.2f)
            c.drawRoundRect(to, Theme.r(dp(10f)), Theme.r(dp(10f)), faceP)
        }
        if (moving) postInvalidateOnAnimation()
    }
    private val fpFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Theme.a(0x22) }
    private val fpDot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Theme.accent }
    var focusTime = 0L
    var rollDeg = 0f
    var nativeAspect = 4f / 3f
    /** Height of the zoom label: under the status and its notes, never on top of them. */
    private fun zoomY(): Float = statusText?.let { dp(43f) + dp(14.5f) * (it.count { q -> q == '\n' } + (noteText?.let { n -> 1 + n.count { q -> q == '\n' } } ?: 0)) } ?: dp(22f)
    /** Height of the top bar drawn over the preview; keeps the histogram and status text below it. */
    var topInset = 0f
    var magLabel: String? = null; set(v) { val was = field == null; field = v; if (was != (v == null)) onFocusShown?.invoke() }
    /** Dazz-style frame (true) or the preview itself is zoomed (false). */
    var cropFrame = true
    private var rawHist: IntArray? = null
    private var rawText: String? = null
    private var rawUntil = 0L

    /** Shows the RAW histogram (stops below clipping) and clipping text for a few seconds after a shot. */
    fun showRaw(text: String, h: IntArray) { rawText = text; rawHist = h; rawUntil = System.currentTimeMillis() + 4500; invalidate(); postInvalidateDelayed(4600) }

    // Long exposure ring (img-3 style) and interval progress
    var exposureEnd = 0L
    var exposureTotal = 0L
    var intervalText: String? = null
    var intervalProgress = -1f

    private val gp = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = dp(1f); color = Color.WHITE }
    private val mask = Paint().apply { color = 0xB4000000.toInt() }
    private val frame = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = dp(2f); color = Color.WHITE }
    private val hb = Paint().apply { color = 0x88000000.toInt() }
    private val hp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xDDFFFFFF.toInt(); style = Paint.Style.FILL }
    private val clip = Paint().apply { color = 0xFFE53935.toInt() }
    private val lp = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = dp(1.5f); style = Paint.Style.STROKE }
    private val fp = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = dp(1.5f); color = Theme.accent }
    private val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = dp(10f); textAlign = Paint.Align.CENTER }
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = dp(14f); textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD }
    private val ringBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = dp(5f); color = 0x66FFFFFF }
    private val ringFg = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = dp(5f); color = Color.WHITE; strokeCap = Paint.Cap.ROUND }
    private val bigNum = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = dp(30f); textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD
        setShadowLayer(dp(3f), 0f, 0f, Color.BLACK) }
    private val barBg = Paint().apply { color = 0x55FFFFFF }
    private val barFg = Paint().apply { color = Theme.accent }
    private val small = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = dp(12f); textAlign = Paint.Align.CENTER
        setShadowLayer(dp(3f), 0f, 0f, Color.BLACK) }
    private val crop = RectF()

    private val scopes = ScopePaint(ctx)
    /** The scope in the corner, a new one about 12 times a second. */
    /** Mode, shutter, ISO … while the phone is held sideways; null = shown by the screen itself. */
    var infoText: String? = null
    var scope: ScopePic? = null; set(v) { field = v; if (showHist) invalidate() }

    /** Crop rectangle in view coordinates (ratio frame, then zoom). The sensor's long side runs along the view height. */
    fun cropRect(out: RectF) {
        val w = width.toFloat(); val h = height.toFloat()
        val native = h / w
        val r = ratio.value
        var cw: Float; var ch: Float
        if (r >= native) { ch = h; cw = h / r } else { cw = w; ch = w * r }
        if (cropFrame) { cw /= zoom; ch /= zoom }
        out.set((w - cw) / 2, (h - ch) / 2, (w + cw) / 2, (h + ch) / 2)
        // Moved off the middle; with the enlarged preview it is the picture that moved, the frame stays.
        if (cropFrame || zoom <= 1.01f) out.offset(cropX * w, cropY * h)
    }
    /** Middle of the crop against the middle of the picture, as a share of the view's size. */
    var cropX = 0f; var cropY = 0f
    /** Keeps the crop inside the picture. */
    fun clampCrop() {
        val native = if (width > 0) height.toFloat() / width else nativeAspect; val r = ratio.value; val z = zoom.coerceAtLeast(1f)
        val cw = (if (r >= native) native / r else 1f) / z; val ch = (if (r >= native) 1f else r / native) / z
        // Enlarged preview: the screen always shows the full shape, so it must stay inside as a whole.
        val mx = if (cropFrame || z <= 1.01f) (1 - cw) / 2 else (1 - 1 / z) / 2; val my = if (cropFrame || z <= 1.01f) (1 - ch) / 2 else (1 - 1 / z) / 2
        cropX = cropX.coerceIn(-mx, mx); cropY = cropY.coerceIn(-my, my)
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        cropRect(crop)
        // Focus zoom shows a small part of the picture: crop, guides and focus boxes would be in the wrong place.
        val near = magLabel != null
        val cropped = crop.width() < w - 1f || crop.height() < h - 1f
        if (cropped && !near) {
            val path = Path().apply {
                fillType = Path.FillType.EVEN_ODD
                addRect(0f, 0f, w, h, Path.Direction.CW)
                addRoundRect(crop, Theme.r(dp(16f)), Theme.r(dp(16f)), Path.Direction.CW)
            }
            c.drawPath(path, mask)
            frame.alpha = if (zoom > 1.01f) 255 else 150
            c.drawRoundRect(crop, Theme.r(dp(16f)), Theme.r(dp(16f)), frame)
            if (cropFrame && zoom > 1.01f && zoomLabel.isNotEmpty()) c.drawText(zoomLabel, crop.centerX(), crop.top - dp(10f), label)
        }

        if (!cropFrame && zoom > 1.01f && zoomLabel.isNotEmpty() && hudRot == 0) c.drawText(zoomLabel, w / 2, topInset + zoomY(), label)
        gp.alpha = guideAlpha
        if (!near) { c.save(); c.clipRect(crop)
        drawGuide(c, crop)
        c.restore() }

        if (showLevel && magLabel == null) drawLevel(c, w, h)
        // Read-outs (histogram, status, notes, labels) turn with the phone, so they're upright in landscape too.
        c.save()
        var hw = w; var hh = h; var top = topInset
        if (hudRot != 0) {
            c.rotate(hudRot.toFloat(), w / 2, h / 2)
            if (hudRot % 180 != 0) { hw = h; hh = w }
            c.translate((w - hw) / 2, (h - hh) / 2); top = dp(6f)
        }
        magLabel?.let { c.drawText(it, hw / 2, top + dp(54f), label) }
        infoText?.let { t -> val full = label.textSize; label.textSize = dp(13f).coerceAtMost(dp(13f) * (hw - dp(24f)) / label.apply { textSize = dp(13f) }.measureText(t)); c.drawText(t, hw / 2, hh - dp(12f), label); label.textSize = full }
        if (!cropFrame && zoom > 1.01f && zoomLabel.isNotEmpty() && hudRot != 0) c.drawText(zoomLabel, hw / 2, top + zoomY(), label)
        if (showHist && magLabel == null) {
            // Narrow previews: the histogram goes below the status lines instead of under them.
            val box = if (hudRot == 0) crop else RectF(0f, 0f, hw, hh)
            drawHist(c, box, if (hw < dp(320f) && statusText != null) max(top, box.top) + dp(20f) + dp(14.5f) * (noteText?.count { it == '\n' } ?: 0) else top, hw)
        }
        statusText?.let { stP.color = if (statusWarn) 0xFFFF8A65.toInt() else 0xD9FFFFFF.toInt(); // Smaller, then shortened, on narrow previews.
            val rs = if (hudRot == 0) statusRight else 0f; val full = stP.textSize; val room = hw - dp(24f) - rs
            stP.textSize = (full * room / stP.measureText(it)).coerceIn(dp(8f), full)
            c.drawText(fit(it, stP, room), hw - dp(12f) - rs, top + dp(16f), stP); stP.textSize = full }
        noteText?.let { stP.color = if (noteWarn) 0xFFFF8A65.toInt() else Theme.soft
            it.split('\n').forEachIndexed { i, line -> c.drawText(fit(line, stP, if (hw < dp(320f)) hw - dp(24f) else hw * 0.58f), hw - dp(12f) - (if (hudRot == 0) statusRight else 0f), top + dp(31f + 14.5f * i), stP) } }
        intervalText?.let { t ->
            val y = top + dp(4f)
            if (intervalProgress >= 0f) {
                c.drawRect(0f, y, hw, y + dp(3f), barBg)
                c.drawRect(0f, y, hw * intervalProgress.coerceIn(0f, 1f), y + dp(3f), barFg)
            }
            // Under the status and note lines, so nothing overlaps.
            c.drawText(t, hw / 2, y + dp(34f) + dp(14.5f) * (noteText?.let { n -> n.count { it == '\n' } + 1 } ?: 0), small)
        }
        c.restore()

        // Floating focus / spot square: stays where you put it, drag to move.
        val target = focusPoint
        if (target == null) shownPt = null
        else {
            val cur = shownPt
            if (cur == null || focusDragging) shownPt = PointF(target.x, target.y)
            else {
                cur.x += (target.x - cur.x) * 0.22f; cur.y += (target.y - cur.y) * 0.22f
                if (abs(target.x - cur.x) > 0.5f || abs(target.y - cur.y) > 0.5f) postInvalidateOnAnimation() else cur.set(target.x, target.y)
            }
        }
        if (!near) shownPt?.let { p ->
            val s = squareSize()
            val k = s * 0.45f
            fp.strokeWidth = dp(if (focusDragging) 2.5f else 2f)
            // Theme colour only for AF-C / AF-S; white otherwise (AF-T, manual-focus spot box), grey when tracking is lost.
            fp.color = if (focusTracking && focusLost) 0xFF9E9E9E.toInt() else if (focusColored) Theme.accent else Color.WHITE
            if (focusDragging) c.drawRect(p.x - s, p.y - s, p.x + s, p.y + s, fpFill)
            // corner brackets
            for (sx in intArrayOf(-1, 1)) for (sy in intArrayOf(-1, 1)) {
                val cx = p.x + sx * s; val cy = p.y + sy * s
                c.drawLine(cx, cy, cx - sx * k, cy, fp); c.drawLine(cx, cy, cx, cy - sy * k, fp)
            }
            if (focusMeters) { fpDot.color = fp.color; c.drawCircle(p.x, p.y, dp(3f), fpDot) }
            if (focusClearable && !focusDragging) {
                val xc = PointF(p.x + s, p.y - s); val r = dp(9f); val k2 = dp(3.5f)
                c.drawCircle(xc.x, xc.y, r, xBg)
                c.drawLine(xc.x - k2, xc.y - k2, xc.x + k2, xc.y + k2, xp); c.drawLine(xc.x - k2, xc.y + k2, xc.x + k2, xc.y - k2, xp)
            }
            c.save(); c.rotate(hudRot.toFloat(), p.x, p.y)
            afTime?.let { if (!focusTracking) c.drawText(it, p.x, p.y + s + dp(14f), tp) }
            if (focusTracking) c.drawText(if (focusLost) "lost – tap again" else "tracking", p.x, p.y + s + dp(14f), tp)
            c.restore()
        }

        if (!near && focusPoint == null && faces.isNotEmpty()) drawFaces(c)
        if (!near && focusPoint == null) afDots?.let { d -> val s = dp(4f); for (i in d.indices step 2) if (d[i] in 0f..w && d[i + 1] in 0f..h) c.drawRect(d[i] - s, d[i + 1] - s, d[i] + s, d[i + 1] + s, dotP) }
        if (centerHint && focusPoint == null && !near) {
            val s = dp(30f); val k = s * 0.4f; val cx = w / 2; val cy = h / 2
            fp.strokeWidth = dp(1.5f); fp.color = 0x80FFFFFF.toInt()
            for (sx in intArrayOf(-1, 1)) for (sy in intArrayOf(-1, 1)) {
                val x0 = cx + sx * s; val y0 = cy + sy * s
                c.drawLine(x0, y0, x0 - sx * k, y0, fp); c.drawLine(x0, y0, x0, y0 - sy * k, fp)
            }
        }

        // Separate exposure (spot metering) point: a circle with a sun mark.
        if (!near) exposePoint?.let { p ->
            val r = dp(if (exposeDragging) 30f else 22f)
            ep.strokeWidth = dp(if (exposeDragging) 2.5f else 1.8f)
            if (exposeDragging) c.drawCircle(p.x, p.y, r, epFill)
            c.drawCircle(p.x, p.y, r, ep)
            c.drawCircle(p.x, p.y, dp(4f), ep)
            for (i in 0 until 8) {
                val a = Math.PI * i / 4; val ca = Math.cos(a).toFloat(); val sa = Math.sin(a).toFloat()
                c.drawLine(p.x + ca * dp(7f), p.y + sa * dp(7f), p.x + ca * dp(10f), p.y + sa * dp(10f), ep)
            }
            c.save(); c.rotate(hudRot.toFloat(), p.x, p.y); c.drawText("exposure", p.x, p.y + r + dp(13f), tp); c.restore()
        }

        // Long exposure: number above a progress ring, in the middle of the frame.
        val now = System.currentTimeMillis()
        if (exposureEnd > now && exposureTotal > 0) {
            val left = exposureEnd - now
            val frac = 1f - left.toFloat() / exposureTotal
            val r = dp(34f); val cx = w / 2; val cy = h / 2 + dp(20f)
            c.drawText(((left + 999) / 1000).toString(), cx, cy - r - dp(16f), bigNum)
            c.drawCircle(cx, cy, r, ringBg)
            c.drawArc(cx - r, cy - r, cx + r, cy + r, -90f, 360f * frac, false, ringFg)
            postInvalidateOnAnimation()
        }

    }

    /** Electronic level: a line that turns green when the phone is straight. */
    private fun drawLevel(c: Canvas, w: Float, h: Float) {
        val dev = rollDeg - Math.round(rollDeg / 90f) * 90f
        val ok = abs(dev) < 0.5f
        lp.color = if (ok) 0xFF00E676.toInt() else 0xCCFFFFFF.toInt()
        val cx = w / 2; val cy = h / 2; val len = min(w, h) * 0.22f
        c.save()
        c.rotate(-rollDeg, cx, cy)
        c.drawLine(cx - len, cy, cx - dp(10f), cy, lp)
        c.drawLine(cx + dp(10f), cy, cx + len, cy, lp)
        c.restore()
        if (!ok) c.drawText(String.format(Locale.US, "%.1f°", dev), cx, cy - dp(10f), tp)
    }

    /** Scope in the corner of the frame; for a few seconds after a photo the histogram of its RAW data. */
    private fun drawHist(c: Canvas, r: RectF, topInset: Float, width: Float) {
        val rawNow = System.currentTimeMillis() < rawUntil && rawHist != null
        val x0 = max(dp(8f), r.left + dp(8f)); val y0 = max(topInset + dp(8f), r.top + dp(8f)) + (if (intervalText != null) dp(24f) else 0f)
        if (!rawNow) { scope?.let { scopes.draw(c, it, x0, y0) }; return }
        val hs = rawHist ?: return
        val hw = dp(110f); val hh = dp(48f); val y1 = y0 + hh
        c.drawRect(x0, y1 - hh, x0 + hw, y1, hb)
        var mx = 1
        for (v in hs) mx = max(mx, v)
        val path = Path(); path.moveTo(x0, y1)
        for (i in hs.indices) path.lineTo(x0 + hw * i / (hs.size - 1), y1 - kotlin.math.sqrt(hs[i].toFloat() / mx) * hh)
        path.lineTo(x0 + hw, y1); path.close()
        c.drawPath(path, hp)
        if (hs.last() > 0) c.drawRect(x0 + hw - dp(3f), y1 - hh, x0 + hw, y1, clip)
        run {
            c.drawText("RAW · stops below clipping", x0 + hw / 2, y1 + dp(12f), tp)
            rawText?.let { rawP.textSize = dp(10f); c.drawText(fit(it, rawP, width * 0.62f), x0, y1 + dp(26f), rawP) }
        }
    }

    /** One guide line, dark below and light above, so it shows on every background. */
    private fun l(c: Canvas, r: RectF, x0: Float, y0: Float, x1: Float, y1: Float) =
        c.drawLine(r.left + x0 * r.width(), r.top + y0 * r.height(), r.left + x1 * r.width(), r.top + y1 * r.height(), gp)

    /** The chosen composition guide inside the frame. */
    private fun drawGuide(c: Canvas, r: RectF) {
        when (guide) {
            Guide.NONE -> {}
            Guide.THIRDS -> thirds(c, r)
            Guide.THIRDS_DIAG -> { thirds(c, r); l(c, r, 0f, 0f, 1f, 1f); l(c, r, 1f, 0f, 0f, 1f) }
            Guide.PHI -> { val a = 0.382f; val b = 0.618f; l(c, r, a, 0f, a, 1f); l(c, r, b, 0f, b, 1f); l(c, r, 0f, a, 1f, a); l(c, r, 0f, b, 1f, b) }
            Guide.GRID4 -> for (i in 1..3) { val f = i / 4f; l(c, r, f, 0f, f, 1f); l(c, r, 0f, f, 1f, f) }
            Guide.DIAGONALS -> {
                l(c, r, 0f, 0f, 1f, 1f); l(c, r, 1f, 0f, 0f, 1f)
                val s = min(r.width(), r.height())
                c.drawLine(r.left, r.top, r.left + s, r.top + s, gp); c.drawLine(r.right, r.top, r.right - s, r.top + s, gp)
                c.drawLine(r.left, r.bottom, r.left + s, r.bottom - s, gp); c.drawLine(r.right, r.bottom, r.right - s, r.bottom - s, gp)
            }
            Guide.SPIRAL1 -> spiral(c, r, false, false)
            Guide.SPIRAL2 -> spiral(c, r, true, false)
            Guide.SPIRAL3 -> spiral(c, r, false, true)
            Guide.SPIRAL4 -> spiral(c, r, true, true)
            Guide.TRIANGLES -> triangles(c, r, false)
            Guide.TRIANGLES_M -> triangles(c, r, true)
            Guide.ARMATURE -> {
                l(c, r, 0f, 0f, 1f, 1f); l(c, r, 1f, 0f, 0f, 1f)
                l(c, r, 0f, 0f, 1f, 0.5f); l(c, r, 0f, 0f, 0.5f, 1f)
                l(c, r, 1f, 0f, 0f, 0.5f); l(c, r, 1f, 0f, 0.5f, 1f)
                l(c, r, 0f, 1f, 1f, 0.5f); l(c, r, 0f, 1f, 0.5f, 0f)
                l(c, r, 1f, 1f, 0f, 0.5f); l(c, r, 1f, 1f, 0.5f, 0f)
                l(c, r, 0.5f, 0f, 1f, 0.5f); l(c, r, 1f, 0.5f, 0.5f, 1f)
                l(c, r, 0.5f, 1f, 0f, 0.5f); l(c, r, 0f, 0.5f, 0.5f, 0f)
            }
            Guide.CENTER -> { val s = dp(18f); val cx = r.centerX(); val cy = r.centerY()
                c.drawLine(cx - s, cy, cx + s, cy, gp); c.drawLine(cx, cy - s, cx, cy + s, gp) }
            Guide.SQUARE -> { val s = min(r.width(), r.height()) / 2; c.drawRect(r.centerX() - s, r.centerY() - s, r.centerX() + s, r.centerY() + s, gp) }
        }
    }

    /** Two lines each way. */
    private fun thirds(c: Canvas, r: RectF) {
        val a = 1f / 3; val b = 2f / 3
        l(c, r, a, 0f, a, 1f); l(c, r, b, 0f, b, 1f); l(c, r, 0f, a, 1f, a); l(c, r, 0f, b, 1f, b)
    }

    /** A diagonal and the perpendiculars from the other corners. */
    private fun triangles(c: Canvas, r: RectF, mirror: Boolean) {
        val ax: Float; val ay: Float; val bx: Float; val by: Float
        if (!mirror) { ax = r.left; ay = r.top; bx = r.right; by = r.bottom } else { ax = r.right; ay = r.top; bx = r.left; by = r.bottom }
        c.drawLine(ax, ay, bx, by, gp)
        val dx = bx - ax; val dy = by - ay; val len2 = dx * dx + dy * dy
        val others = if (!mirror) listOf(PointF(r.right, r.top), PointF(r.left, r.bottom)) else listOf(PointF(r.left, r.top), PointF(r.right, r.bottom))
        for (p in others) {
            val t = ((p.x - ax) * dx + (p.y - ay) * dy) / len2
            c.drawLine(p.x, p.y, ax + t * dx, ay + t * dy, gp)
        }
    }

    /** Golden spiral. The first (largest) square is cut across the frame's LONG side, so it isn't squeezed. */
    private fun spiral(c: Canvas, r: RectF, flipX: Boolean, flipY: Boolean) {
        c.save()
        c.scale(if (flipX) -1f else 1f, if (flipY) -1f else 1f, r.centerX(), r.centerY())
        var x = r.left; var y = r.top; var w = r.width(); var h = r.height()
        val k = 0.618f
        val start = if (h > w) 1 else 0
        val oval = RectF()
        for (i in 0 until 12) {
            when ((i + start) % 4) {
                0 -> { val s = w * k; oval.set(x, y, x + 2 * s, y + 2 * h); c.drawArc(oval, 180f, 90f, false, gp)
                    c.drawLine(x + s, y, x + s, y + h, gp); x += s; w -= s }
                1 -> { val s = h * k; oval.set(x - w, y, x + w, y + 2 * s); c.drawArc(oval, 270f, 90f, false, gp)
                    c.drawLine(x, y + s, x + w, y + s, gp); y += s; h -= s }
                2 -> { val s = w * k; val cx = x + w - s; oval.set(cx - s, y - h, cx + s, y + h); c.drawArc(oval, 0f, 90f, false, gp)
                    c.drawLine(cx, y, cx, y + h, gp); w -= s }
                3 -> { val s = h * k; val cy = y + h - s; oval.set(x, cy - s, x + 2 * w, cy + s); c.drawArc(oval, 90f, 90f, false, gp)
                    c.drawLine(x, cy, x + w, cy, gp); h -= s }
            }
        }
        c.restore()
    }
}
