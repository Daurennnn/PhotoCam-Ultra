package com.photocamultra

import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.util.LruCache
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.*
import java.util.concurrent.Executors
import kotlin.math.abs

private val thumbCache = LruCache<String, Bitmap>(120)
private val loader = Executors.newFixedThreadPool(2)

/** What the gallery grid shows. */
enum class GalleryFilter(val label: String, private val test: (GalleryEntry) -> Boolean) {
    ALL("All", { true }), RAW("RAW", { it.dng != null }), JPG("JPG", { it.jpg != null }),
    EDITED("Cropped / filtered", { it.crop || it.look.isNotEmpty() || it.lut.isNotEmpty() || it.fx.isNotEmpty() }), MERGED("Merged", { it.info.contains(" frames ·") });
    /** The photos this filter shows. */
    fun pick(l: List<GalleryEntry>) = l.filter(test)
    companion object { fun of(i: Int) = values().getOrElse(i) { ALL } }
}

/** Grid of the photos taken with the app: filter by kind, hold to select one, keep holding and drag to select many. */
class GalleryActivity : Activity() {
    private lateinit var grid: GridView
    private lateinit var none: ScreenState
    private lateinit var title: TextView
    private lateinit var close: TextView
    private lateinit var phoneBtn: TextView
    private lateinit var allBtn: TextView
    private lateinit var chips: LinearLayout
    private lateinit var bar: LinearLayout
    private var items: List<GalleryEntry> = emptyList()
    private var filter = GalleryFilter.ALL
    private val main = Handler(Looper.getMainLooper())
    /** Names of the selected photos; empty = not selecting. */
    private val picked = LinkedHashSet<String>()
    private var sizeToken = 0

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Theme.load(this)
        filter = GalleryFilter.of(b?.getInt("f") ?: 0); b?.getStringArrayList("sel")?.let { picked.addAll(it) }
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Tok.BG) }
        fun text(t: String, size: Float, color: Int = Color.WHITE, f: (() -> Unit)? = null) = TextView(this).apply {
            text = t; textSize = size; setTextColor(color); maxLines = 1; gravity = Gravity.CENTER
            if (f != null) { look(Variant.ICON); setOnClickListener { f() } } }
        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(14f).toInt(), dp(14f).toInt(), dp(10f).toInt(), dp(6f).toInt()) }
        close = text("‹", 30f) { if (picked.isNotEmpty()) endSelect() else finish() }.apply { minWidth = dp(38f).toInt(); minHeight = dp(44f).toInt() }
        title = text("Gallery", 24f).apply { gravity = Gravity.START; typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL); ellipsize = android.text.TextUtils.TruncateAt.END }
        fun pill(t: String, f: () -> Unit) = uiButton(this, t, Variant.SECONDARY) { f() }.apply { setTextColor(Tok.accent) }
        phoneBtn = pill("Phone gallery  ↗") { PhotoActions.openPhoneGallery(this, GalleryStore.list(this).firstOrNull()) }
        allBtn = pill("Select all") { if (picked.size == items.size) picked.clear() else items.forEach { picked.add(it.name) }; selectionChanged() }
        head.addView(close); head.addView(title, LinearLayout.LayoutParams(0, -2, 1f)); head.addView(phoneBtn); head.addView(allBtn)
        root.addView(head)
        chips = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dp(12f).toInt(), 0, dp(12f).toInt(), dp(4f).toInt()) }
        root.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(chips) })
        grid = GridView(this).apply {
            horizontalSpacing = dp(2f).toInt(); verticalSpacing = dp(2f).toInt(); stretchMode = GridView.STRETCH_COLUMN_WIDTH
            numColumns = (resources.configuration.screenWidthDp / 125).coerceIn(3, 8)
            setOnItemClickListener { _, _, pos, _ -> if (picked.isNotEmpty()) toggle(pos)
                else startActivity(Intent(this@GalleryActivity, ViewerActivity::class.java).putExtra("i", pos).putExtra("f", filter.ordinal)) }
            setOnItemLongClickListener { v, _, pos, _ -> v.buzz(android.view.HapticFeedbackConstants.LONG_PRESS); toggle(pos); startSweep(pos); true }
            setOnTouchListener { _, e -> sweepTouch(e) }
        }
        grid.selector = Skin(this, Variant.ICON); grid.isDrawSelectorOnTop = true; none = ScreenState(this)
        root.addView(FrameLayout(this).apply { addView(grid, FrameLayout.LayoutParams(-1, -1)); addView(none, FrameLayout.LayoutParams(-1, -1)) }, LinearLayout.LayoutParams(-1, 0, 1f))
        bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setBackgroundColor(Theme.surface) }
        for ((t, f) in listOf<Pair<String, () -> Unit>>("Share" to { PhotoActions.share(this, chosen()) }, "Lightroom" to { PhotoActions.lightroom(this, chosen()) },
            "Make JPG" to { PhotoActions.makeJpg(this, chosen()) { reload() } },
            "Delete" to { PhotoActions.confirmDelete(this, chosen()) { gone -> gone.forEach { picked.remove(it.name) }; reload() } }))
            bar.addView(uiButton(this, t, if (t == "Delete") Variant.DANGER else Variant.ICON) { f() }.apply { textSize = Tok.BODY }, LinearLayout.LayoutParams(0, dp(56f).toInt(), 1f))
        root.addView(bar)
        setContentView(root)
        grid.adapter = adapter
    }
    override fun onSaveInstanceState(o: Bundle) { super.onSaveInstanceState(o); o.putInt("f", filter.ordinal); if (picked.size < 2000) o.putStringArrayList("sel", ArrayList(picked)) }

    override fun onResume() {
        super.onResume()
        reload()
        Thread { if (runCatching { Cleanup.sweep(this) }.getOrDefault(0) > 0) main.post { reload() } }.start()
    }
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() { if (picked.isNotEmpty()) endSelect() else @Suppress("DEPRECATION") super.onBackPressed() }
    @Deprecated("Deprecated in Java")
    override fun onActivityResult(req: Int, res: Int, data: Intent?) { super.onActivityResult(req, res, data); PhotoActions.onResult(this, req, res) }

    /** The selected photos. */
    private fun chosen() = items.filter { it.name in picked }
    /** Selects or deselects a photo. */
    private fun toggle(pos: Int) { val n = items.getOrNull(pos)?.name ?: return; if (!picked.remove(n)) picked.add(n); selectionChanged() }

    // ---------------- hold and drag over the photos to select them ----------------

    private var sweepFrom = -1; private var sweepTo = -1; private var sweepOn = true; private var sweepY = 0f; private var sweepX = 0f
    /** What was selected before the finger started. */
    private var before: Set<String> = emptySet()
    /** The photo that was held is the start; whatever happened to it happens to all others the finger passes. */
    private fun startSweep(pos: Int) { val n = items.getOrNull(pos)?.name ?: return; sweepFrom = pos; sweepTo = pos; sweepOn = n in picked; before = picked.toSet().let { if (sweepOn) it - n else it + n }; val now = android.os.SystemClock.uptimeMillis()
        grid.post { val c = MotionEvent.obtain(now, now, MotionEvent.ACTION_CANCEL, 0f, 0f, 0); grid.onTouchEvent(c); c.recycle() } }          // the grid itself must not scroll now
    /** Follows the finger; near the upper or lower edge the grid moves along. */
    private fun sweepTouch(e: MotionEvent): Boolean {
        if (sweepFrom < 0) return false
        when (e.actionMasked) {
            MotionEvent.ACTION_MOVE -> { sweepX = e.x; sweepY = e.y; sweepAt(); main.removeCallbacks(sweepScroll); if (edgeSpeed() != 0) main.post(sweepScroll) }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { sweepFrom = -1; main.removeCallbacks(sweepScroll) }
        }
        return true
    }
    /** Pixels per step the grid moves while the finger is near an edge, faster the nearer it is. */
    private fun edgeSpeed(): Int { val z = dp(64f); return if (sweepY < z) -((z - sweepY) / z * dp(16f)).toInt().coerceIn(1, dp(16f).toInt()) else if (sweepY > grid.height - z) ((sweepY - grid.height + z) / z * dp(16f)).toInt().coerceIn(1, dp(16f).toInt()) else 0 }
    private val sweepScroll = object : Runnable { override fun run() { val v = edgeSpeed(); if (sweepFrom < 0 || v == 0) return; grid.scrollListBy(v); sweepAt(); main.postDelayed(this, 16) } }
    /** Selects everything between the first photo and the one under the finger. Going back takes photos away again. */
    private fun sweepAt() {
        var p = grid.pointToPosition(sweepX.toInt().coerceIn(1, grid.width - 2), sweepY.toInt().coerceIn(1, grid.height - 2))
        if (p < 0) { val l = grid.getChildAt(grid.childCount - 1) ?: return; if (sweepY > l.top && grid.lastVisiblePosition == items.size - 1) p = items.size - 1 else return }
        if (p == sweepTo) return; sweepTo = p; grid.buzz(android.view.HapticFeedbackConstants.CLOCK_TICK)
        picked.clear(); picked.addAll(before); for (i in minOf(sweepFrom, p)..maxOf(sweepFrom, p)) items.getOrNull(i)?.name?.let { if (sweepOn) picked.add(it) else picked.remove(it) }
        selectionChanged()
    }

    /** Nothing selected any more. */
    private fun endSelect() { picked.clear(); selectionChanged() }

    /** Updates title, buttons and marks after selecting. */
    private fun selectionChanged() {
        val on = picked.isNotEmpty()
        close.text = if (on) "✕" else "‹"; close.textSize = if (on) 20f else 30f
        phoneBtn.visibility = if (on) View.GONE else View.VISIBLE; allBtn.visibility = if (on) View.VISIBLE else View.GONE
        allBtn.text = if (picked.size == items.size) "Select none" else "Select all"
        bar.visibility = if (on) View.VISIBLE else View.GONE
        title.text = if (on) "${picked.size} selected" else "Gallery"; title.textSize = if (on) 18f else 24f
        adapter.notifyDataSetChanged()
        val token = ++sizeToken; if (!on) return
        // Total size of what is selected.
        val list = chosen(); loader.execute {
            var sum = 0L
            for (e in list) { if (token != sizeToken) return@execute
                for (u in e.uris) sum += runCatching { contentResolver.openFileDescriptor(u, "r")?.use { it.statSize } ?: 0L }.getOrDefault(0L) }
            main.post { if (token == sizeToken) title.text = "${list.size} selected · " + (if (sum >= 1_000_000_000) String.format(java.util.Locale.US, "%.1f GB", sum / 1e9) else "${sum / 1_000_000} MB") }
        }
    }

    /** Reads the list again and fills the grid and the filter buttons. */
    private fun reload() {
        val all = GalleryStore.list(this)
        chips.removeAllViews()
        for (f in GalleryFilter.values()) {
            val n = f.pick(all).size; if (n == 0 && f != GalleryFilter.ALL && f != filter) continue
            chips.addView(uiButton(this, "${f.label}  $n", Variant.CHOICE, f == filter) { filter = f; picked.clear(); reload(); grid.setSelection(0) }, LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(6f).toInt() })
        }
        items = filter.pick(all)
        val names = items.mapTo(HashSet()) { it.name }; picked.retainAll(names)
        selectionChanged()
        if (items.isNotEmpty()) none.hide() else if (all.isEmpty()) none.empty("No photos yet", "Photos you take with this app appear here. They are also in your phone's gallery.", "Take a photo") { finish() }
        else none.empty("Nothing here", "None of your photos are of this kind.", "Show all") { filter = GalleryFilter.ALL; reload() }
    }

    private val adapter = object : BaseAdapter() {
        override fun getCount() = items.size
        override fun getItem(p: Int) = items[p]
        override fun getItemId(p: Int) = p.toLong()
        override fun getView(p: Int, cv: View?, parent: ViewGroup): View {
            val size = parent.width / grid.numColumns.coerceAtLeast(1)
            val box = (cv as? FrameLayout) ?: FrameLayout(this@GalleryActivity).apply {
                addView(ImageView(context).apply { scaleType = ImageView.ScaleType.CENTER_CROP; setBackgroundColor(0xFF1A1A1A.toInt()) }, FrameLayout.LayoutParams(-1, -1))
                addView(TextView(context).apply { textSize = 9f; setTextColor(Color.WHITE); setBackgroundColor(0x88000000.toInt()); setPadding(6, 2, 6, 2) },
                    FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.END))
                addView(TextView(context).apply { textSize = Tok.LABEL; gravity = Gravity.CENTER; setTextColor(Tok.ON_ACCENT) },
                    FrameLayout.LayoutParams(dp(24f).toInt(), dp(24f).toInt(), Gravity.TOP or Gravity.END).apply { val m = dp(6f).toInt(); setMargins(m, m, m, m) })
            }
            box.layoutParams = AbsListView.LayoutParams(-1, size)
            val iv = box.getChildAt(0) as ImageView; val tv = box.getChildAt(1) as TextView; val mark = box.getChildAt(2) as TextView
            val e = items[p]; val sel = e.name in picked
            tv.text = listOfNotNull(if (e.dng != null) "RAW" else null, if (e.jpg != null) "JPG" else null).joinToString("+")
            mark.visibility = if (picked.isNotEmpty()) View.VISIBLE else View.GONE
            mark.text = if (sel) "✓" else ""
            mark.background = android.graphics.drawable.GradientDrawable().apply { shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor(if (sel) Theme.accent else 0x66000000); setStroke(dp(1.5f).toInt(), if (sel) Theme.accent else Color.WHITE) }
            box.isSelected = sel; box.contentDescription = "${e.name}, ${tv.text}"
            iv.alpha = if (sel) 0.55f else 1f
            val key = e.display.toString()
            iv.tag = key
            val c = thumbCache.get(key)
            iv.setImageBitmap(c); iv.background = if (c != null) null else TileState(this@GalleryActivity, e.display == null)
            if (c == null) e.display?.let { u -> loader.execute {
                val bmp = Thumbs.decode(this@GalleryActivity, u, 320)
                if (bmp != null) thumbCache.put(key, bmp)
                main.post { if (iv.tag == key) { iv.setImageBitmap(bmp); iv.background = if (bmp != null) null else TileState(this@GalleryActivity, true) } }
            } }
            return box
        }
    }
}

/** One photo on the whole screen: swipe, zoom, compare, share, delete. */
class ViewerActivity : Activity() {
    private var items: MutableList<GalleryEntry> = mutableListOf()
    private var idx = 0
    private lateinit var image: ZoomView
    private lateinit var wait: ScreenState
    private lateinit var uncropBtn: TextView
    private lateinit var caption: TextView
    private lateinit var prefs: Prefs
    private val main = Handler(Looper.getMainLooper())

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Theme.load(this)
        prefs = Prefs(this)
        items = GalleryFilter.of(intent.getIntExtra("f", 0)).pick(GalleryStore.list(this)).toMutableList()
        idx = intent.getIntExtra("i", 0).coerceIn(0, maxOf(0, items.size - 1))
        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        image = ZoomView(this)
        caption = TextView(this).apply { setTextColor(Color.WHITE); textSize = Tok.CAPTION; setShadowLayer(4f, 0f, 0f, Color.BLACK)
            setPadding(dp(14f).toInt(), dp(14f).toInt(), dp(14f).toInt(), dp(14f).toInt()) }
        val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setBackgroundColor(0xAA000000.toInt()) }
        fun btn(t: String, f: () -> Unit) = uiButton(this, t, Variant.ICON) { f() }
        uncropBtn = btn("Uncropped") {}
        uncropBtn.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> if (edit?.first == idx && edit?.third == true) { v.isPressed = true; v.buzz(android.view.HapticFeedbackConstants.CLOCK_TICK); holdCrop = true; compare() }
                    else pill("This photo isn't cropped")
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { v.isPressed = false; if (holdCrop) { holdCrop = false; compare() } }
            }
            true
        }
        listOf(btn("Share") { shareDialog() }, btn("Lightroom") { items.getOrNull(idx)?.let { PhotoActions.lightroom(this, listOf(it)) } }, uncropBtn,
            btn("Make JPG") { items.getOrNull(idx)?.let { e -> PhotoActions.makeJpg(this, listOf(e)) { n -> val at = items.indexOfFirst { it.name == n.name }; if (at >= 0) { items[at] = n; if (at == idx) show(idx) } } } }.also { jpgBtn = it }, btn("Delete") { confirmDelete() })
            .forEach { bar.addView(it, LinearLayout.LayoutParams(-2, dp(56f).toInt(), 1f)) }
        root.addView(image, FrameLayout.LayoutParams(-1, -1)); wait = ScreenState(this); root.addView(wait, FrameLayout.LayoutParams(-1, -1))
        root.addView(caption, FrameLayout.LayoutParams(-1, -2, Gravity.TOP))
        root.addView(bar, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        setContentView(root)
        image.onSwipe = { dx, dy ->
            if (dy > dp(120f) && dy > abs(dx)) finish()
        }
        image.onTurn = { d -> show(idx + d) }
        // Hold the photo: without its colour adjustment, until released.
        image.onHold = { on ->
            val ed = edit?.takeIf { it.first == idx }?.second
            if (on && ed?.canUncolour != true) pill(if (ed?.coloured == true) "The original colours weren't kept for this photo (taken before 0.60)" else "No colour adjustment on this photo")
            else if (on || holdColour) { if (on) image.buzz(android.view.HapticFeedbackConstants.LONG_PRESS); holdColour = on; compare() }
        }
        show(idx)
    }

    // ---------------- comparing with the original ----------------

    /** Photo index, its edits, and whether it can be shown uncropped. Read in the background. */
    private var edit: Triple<Int, PhotoEdit, Boolean>? = null
    /** Only for photos without a JPG. */
    private var jpgBtn: View? = null
    private val worker = Executors.newSingleThreadExecutor()
    private var holdColour = false; private var holdCrop = false
    private val variants = HashMap<Pair<Boolean, Boolean>, Bitmap>()        // (colour, crop) of the photo on screen

    /** Reads what crop and colour belong to the photo, in the background. */
    private fun prepareEdit(e: GalleryEntry) {
        val at = idx; variants.clear(); edit = null; holdColour = false; holdCrop = false
        uncropBtn.alpha = 0.35f
        worker.execute {
            if (idx != at) return@execute
            val ed = PhotoEdit(this, e); ed.coloured; val un = ed.canUncrop
            main.post { if (idx == at) { edit = Triple(at, ed, un); uncropBtn.alpha = if (un) 1f else 0.35f } }
            if (un) variant(at, ed, colour = true, crop = false)
            if (ed.canUncolour) variant(at, ed, colour = false, crop = true)
        }
    }
    /** Worker thread: makes one version and shows it if it is being held for. */
    private fun variant(at: Int, ed: PhotoEdit, colour: Boolean, crop: Boolean) {
        if (idx != at) return
        val b = runCatching { ed.view(colour, crop) }.getOrNull() ?: return
        main.post { if (idx == at) { variants[colour to crop] = b; compare(request = false) } }
    }
    /** Shows the original while the photo is held. */
    private fun compare(request: Boolean = true) {
        val key = !holdColour to !holdCrop
        if (key == (true to true)) { image.compare = null; return }
        val v = variants[key]
        if (v != null) { image.compare = v; return }
        val ed = edit ?: return
        if (request) { val at = idx; worker.execute { variant(at, ed.second, key.first, key.second) } }
    }
    override fun onDestroy() { super.onDestroy(); worker.shutdown(); pics.shutdown() }

    // ---------------- sharing ----------------

    /** Share window for the photo on screen. */
    private fun shareDialog() { items.getOrNull(idx)?.let { PhotoActions.share(this, listOf(it)) } }

    /** Shows photo number [i]. */
    private fun show(i: Int) {
        if (items.isEmpty()) { finish(); return }
        idx = i.coerceIn(0, items.size - 1)
        val e = items[idx]; jpgBtn?.visibility = if (e.jpg == null && e.dng != null) View.VISIBLE else View.GONE
        caption.text = "${idx + 1}/${items.size}  ${e.name}\n${e.info}" + (if (e.dng != null && e.jpg == null) "\nRAW only" else "")
        intent.putExtra("i", idx)          // stay on this photo when the screen turns
        // At once what is there already, then the sharp one, then the two neighbours for the next swipe.
        image.setPhoto(near[e.name] ?: e.display?.let { thumbCache.get(it.toString()) }); prepareEdit(e)
        image.hasPrev = idx > 0; image.hasNext = idx < items.size - 1; image.prev = side(idx - 1); image.next = side(idx + 1)
        val want = idx; val list = items.toList(); wait.hide(); var there = near[e.name] != null || e.display?.let { thumbCache.get(it.toString()) } != null
        main.postDelayed({ if (idx == want && !there && !isDestroyed) wait.loading("Loading") }, 350)
        if (!pics.isShutdown) pics.execute {
            if (idx != want || isDestroyed) return@execute
            val u = e.display; val bmp = if (u == null) null else Thumbs.decode(this, u, 2400)
            main.post {
                if (idx != want || isDestroyed || items.getOrNull(idx) !== e) return@post
                there = true; if (bmp != null) { image.sharpen(bmp); wait.hide() } else { image.setPhoto(null); if (u == null) wait.error("No preview", "This shot has no preview (taken before 0.4). The DNG is fine: open it in Lightroom.") else wait.error("This photo can't be shown", "The file was moved, deleted or is damaged.") }
                compare(request = false)
            }
            for (k in listOf(want + 1, want - 1)) { val q = list.getOrNull(k) ?: continue; val v = q.display ?: continue; if (idx != want) return@execute; if (near[q.name] != null) continue
                val x = Thumbs.decode(this, v, 1400) ?: continue; near.put(q.name, x); main.post { if (idx == want && !isDestroyed) { image.prev = side(idx - 1); image.next = side(idx + 1) } } }
        }
    }
    /** Photos near the one on screen, a bit smaller. */
    private val near = LruCache<String, Bitmap>(4); private val pics = Executors.newSingleThreadExecutor()
    /** Photo number [i] as far as it is loaded. */
    private fun side(i: Int): Bitmap? = items.getOrNull(i)?.let { near[it.name] ?: it.display?.let { u -> thumbCache.get(u.toString()) } }

    /** Asks first, then deletes files and list entries. */
    private fun confirmDelete() {
        val e = items.getOrNull(idx) ?: return
        PhotoActions.confirmDelete(this, listOf(e)) { gone -> if (e in gone) { items.remove(e); show(idx) } }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        super.onActivityResult(req, res, data)
        PhotoActions.onResult(this, req, res)
    }
}

/** Sharing and deleting, for one photo or many. */
object PhotoActions {
    private val main = Handler(Looper.getMainLooper())
    private var busy = false

    /** Which version (with crop + colour, or the original) and which file type to send. */
    fun share(a: Activity, list: List<GalleryEntry>) {
        if (list.isEmpty()) return
        if (list.size > 100) { a.pill("Up to 100 photos at a time"); return }
        Thread {
            val eds = list.map { PhotoEdit(a, it).apply { cropped; coloured } }
            main.post { if (!a.isFinishing && !a.isDestroyed) dialog(a, eds) }
        }.start()
    }

    /** Asks for version and file type, then prepares the files. */
    private fun dialog(a: Activity, eds: List<PhotoEdit>) {
        fun dp(v: Float) = a.dp(v)
        val many = eds.size > 1; val crop = eds.any { it.cropped }; val col = eds.any { it.coloured }; val hasEdits = crop || col
        val noRaw = eds.count { it.e.dng == null }
        val what = listOfNotNull(if (crop) "crop" else null, if (col) "colour" else null).joinToString(" + ")
        var version = 0; var type = if (noRaw == 0 && eds.all { it.e.jpg == null }) 0 else 1
        val box = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
        val note = TextView(a).apply { textSize = Tok.LABEL; setTextColor(Tok.FAINT); setPadding(0, dp(12f).toInt(), 0, 0) }
        fun refresh() {
            note.text = when {
                type == 1 -> if (hasEdits && version == 0) (if (many) "Finished JPEGs" else "A finished JPEG") + " with the $what applied." else (if (many) "JPEGs" else "The JPEG") + " straight from the camera" + (if (hasEdits) ", without the $what." else ".")
                !hasEdits || version == 1 -> "The full RAW frame" + (if (hasEdits) ", without the $what." else ".")
                else -> "RAW with " + listOfNotNull(if (crop) "the crop applied" else null,
                    if (eds.any { it.lutOnly }) "colour only where it isn't a LUT (a RAW file can't hold one)" else if (col) "the colour as Lightroom settings" else null).joinToString(" and ") + "."
            } + (if (type == 0 && noRaw > 0) "\n$noRaw without a RAW file will be left out." else "")
        }
        fun pick(names: List<String>, enabled: List<Boolean>, cur: Int, set: (Int) -> Unit) {
            val row = LinearLayout(a).apply { orientation = LinearLayout.HORIZONTAL }
            val bs = names.mapIndexed { i, n -> TextView(a).apply { text = n; textSize = Tok.BODY; gravity = Gravity.CENTER; maxLines = 2; minHeight = dp(46f).toInt()
                setPadding(dp(6f).toInt(), dp(6f).toInt(), dp(6f).toInt(), dp(6f).toInt()); alpha = if (enabled[i]) 1f else 0.35f } }
            fun paint(sel: Int) = bs.forEachIndexed { i, b -> b.setTextColor(if (i == sel) 0xFF111111.toInt() else Color.WHITE)
                b.background = android.graphics.drawable.GradientDrawable().apply { setColor(if (i == sel) Theme.accent else Theme.surface2); cornerRadius = Theme.r(dp(12f)) } }
            bs.forEachIndexed { i, b -> if (enabled[i]) b.setOnClickListener { set(i); paint(i); refresh() }
                row.addView(b, LinearLayout.LayoutParams(0, -1, 1f).apply { if (i > 0) leftMargin = dp(8f).toInt() }) }
            paint(cur); box.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10f).toInt() })
        }
        if (hasEdits) pick(listOf("With $what", "Original"), listOf(true, true), 0) { version = it }
        pick(listOf("RAW", "JPEG"), listOf(noRaw < eds.size, true), type) { type = it }
        refresh(); box.addView(note)
        themedDialog(a, if (many) "Share ${eds.size} photos" else "Share photo", content = box, ok = "Share") {
            prepare(a, if (type == 0) eds.filter { it.e.dng != null } else eds, version == 0, type == 0) }
    }

    /** Makes the files to share, with or without crop and colours. */
    private fun prepare(a: Activity, eds: List<PhotoEdit>, edited: Boolean, raw: Boolean) {
        if (busy) { a.pill("Still preparing the last photos"); return }
        busy = true; a.pill("Preparing…", long = true)
        Thread {
            val out = ArrayList<Uri>(); var err: Throwable? = null
            val dir = ShareProvider.fresh(a)
            eds.forEachIndexed { i, ed ->
                if (eds.size > 1) main.post { if (!a.isDestroyed) a.pill("Preparing ${i + 1} of ${eds.size}…", long = true) }
                try { out.addAll(ed.files(edited, raw, !raw, dir)) } catch (t: Throwable) { err = t }
            }
            main.post { busy = false
                if (a.isFinishing || a.isDestroyed) return@post
                val bad = eds.size - out.size
                if (bad > 0) a.pill(if (out.isEmpty()) "Couldn't prepare: ${err?.message ?: "file missing"}" else "$bad couldn't be prepared: ${err?.message ?: ""}")
                send(a, out, null, if (raw) "image/x-adobe-dng" else "image/jpeg") }
        }.start()
    }

    /** Develops JPGs from photos that only have a RAW file. [each] gets every finished entry. */
    fun makeJpg(a: Activity, list: List<GalleryEntry>, each: (GalleryEntry) -> Unit) {
        val todo = list.filter { it.jpg == null && it.dng != null }
        if (todo.isEmpty()) { a.pill("These photos already have a JPG"); return }
        var left = todo.size; var bad = 0; a.pill(if (left == 1) "Making the JPG…" else "Making $left JPGs. You can go on using the app", long = true)
        for (e in todo) Develop.queue(a, e) { n, err ->
            left--; if (err != null) bad++
            if (a.isDestroyed) return@queue
            n?.let(each)
            if (left == 0) a.pill(if (bad == 0) (if (todo.size == 1) "JPG saved" else "${todo.size} JPGs saved") else "$bad couldn't be made: $err")
        }
    }

    /** Sends photos to Lightroom. */
    fun lightroom(a: Activity, list: List<GalleryEntry>) {
        val mode = Prefs(a).lrSend
        val uris = list.flatMap { e -> when (mode) { 0 -> listOfNotNull(e.dng ?: e.jpg); 1 -> listOfNotNull(e.jpg ?: e.dng); else -> listOfNotNull(e.jpg, e.dng) } }.map { Uri.parse(it) }
        if (uris.size > 200) { a.pill("Up to 200 files at a time"); return }
        send(a, uris, "com.adobe.lrmobile", "image/*")
    }

    /** Opens Android's share window, or one app directly. */
    private fun send(a: Activity, uris: List<Uri>, pkg: String?, mime: String) {
        if (uris.isEmpty()) return
        val it = if (uris.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
            else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
        it.type = mime
        it.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val clip = ClipData.newRawUri("", uris[0]); uris.drop(1).forEach { u -> clip.addItem(ClipData.Item(u)) }
        it.clipData = clip
        try {
            if (pkg != null) { it.setPackage(pkg); a.startActivity(it) } else a.startActivity(Intent.createChooser(it, "Send"))
        } catch (ex: ActivityNotFoundException) { a.pill(if (pkg != null) "Lightroom isn't installed." else "No app can take this file.") }
          catch (ex: RuntimeException) { a.pill("Too many photos for one go. Try fewer.") }
    }

    // ---- delete
    private const val REQ = 20
    private var waiting: Triple<Activity, List<GalleryEntry>, (List<GalleryEntry>) -> Unit>? = null

    /** Asks first, then deletes. */
    fun confirmDelete(a: Activity, list: List<GalleryEntry>, done: (List<GalleryEntry>) -> Unit) {
        if (list.isEmpty()) return
        val n = list.sumOf { it.uris.size }
        themedDialog(a, if (list.size == 1) "Delete this photo?" else "Delete ${list.size} photos?",
            "Deletes $n file(s)" + (if (list.size == 1) ": ${list[0].name}" else "") + ". This can't be undone.", ok = "Delete", danger = true) { delete(a, list, done) }
    }

    /** Deletes in the background; asks Android for files that belong to an earlier installation. */
    private fun delete(a: Activity, list: List<GalleryEntry>, done: (List<GalleryEntry>) -> Unit) {
        if (list.size > 5) a.pill("Deleting…", long = true)
        Thread {
            val gone = ArrayList<GalleryEntry>(); val held = ArrayList<GalleryEntry>(); val blocked = ArrayList<Uri>()
            for (e in list) {
                val before = blocked.size
                for (u in e.uris) try {
                    if (DocumentsContract.isDocumentUri(a, u) && u.authority != MediaStore.AUTHORITY) DocumentsContract.deleteDocument(a.contentResolver, u)
                    else a.contentResolver.delete(u, null, null)
                } catch (ex: SecurityException) { blocked.add(u) } catch (ex: Exception) { }
                if (blocked.size > before) held.add(e) else gone.add(e)
            }
            gone.forEach { forget(a, it) }
            main.post {
                if (gone.isNotEmpty()) done(gone)
                if (held.isEmpty()) return@post
                // Files saved before a reinstall belong to someone else: Android asks the person.
                if (Build.VERSION.SDK_INT >= 30) {
                    waiting = Triple(a, held, done)
                    a.startIntentSenderForResult(MediaStore.createDeleteRequest(a.contentResolver, blocked).intentSender, REQ, null, 0, 0, 0)
                } else a.pill("Android didn't allow deleting ${held.size} photo(s). Delete them in the phone's gallery.")
            }
        }.start()
    }
    /** Answer of Android's delete question. */
    fun onResult(a: Activity, req: Int, res: Int) {
        if (req != REQ) return
        val w = waiting ?: return; waiting = null
        if (res == Activity.RESULT_OK && w.first === a) { w.second.forEach { forget(a, it) }; w.third(w.second) }
    }
    /** Takes a photo out of the list and removes its preview. */
    private fun forget(a: Activity, e: GalleryEntry) { GalleryStore.remove(a, e.time, e.name); Previews.delete(e) }

    // ---- the phone's own gallery

    /** Opens the app's album in the phone's gallery; if that isn't possible the newest photo there, or just the gallery. */
    fun openPhoneGallery(a: Activity, newest: GalleryEntry?) {
        val uri = newest?.let { it.jpg ?: it.dng }?.let { Uri.parse(it) }
        val images = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val bucket = uri?.takeIf { it.authority == MediaStore.AUTHORITY }?.let { u -> runCatching {
            a.contentResolver.query(u, arrayOf(MediaStore.Images.Media.BUCKET_ID), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null } }.getOrNull() }
        val tries = ArrayList<Intent>()
        if (bucket != null) {
            val album = Intent(Intent.ACTION_VIEW).setDataAndType(images.buildUpon().appendQueryParameter("bucketId", bucket).build(), "vnd.android.cursor.dir/image")
            tries.add(Intent(album).setPackage("com.sec.android.gallery3d")); tries.add(album)
        } else Prefs(a).treeUri?.let { t -> val tree = Uri.parse(t)
            tries.add(Intent(Intent.ACTION_VIEW).setDataAndType(DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree)), DocumentsContract.Document.MIME_TYPE_DIR).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) }
        if (uri != null) tries.add(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "image/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        tries.add(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_GALLERY))
        for (t in tries) try { a.startActivity(t); return } catch (_: ActivityNotFoundException) {} catch (_: SecurityException) {}
        a.pill("No gallery app found")
    }
}

/** Shows and shares the capability report. */
class ReportActivity : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Theme.load(this)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Tok.BG) }
        root.addView(screenHeader("Capability report", "What this phone lets apps do, per lens"))
        val text = TextView(this).apply {
            setTextColor(0xFFDDDDDD.toInt()); textSize = Tok.CAPTION; typeface = android.graphics.Typeface.MONOSPACE; setTextIsSelectable(true)
            setPadding(dp(12f).toInt(), dp(12f).toInt(), dp(12f).toInt(), dp(12f).toInt()); setText("Reading camera info…")
        }
        val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        var report = ""
        fun btn(t: String, f: () -> Unit) = uiButton(this, t, Variant.ICON) { f() }.apply { textSize = Tok.ACTION }
        bar.addView(btn("Copy") {
            getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("PhotoCam Ultra report", report))
            pill("Copied")
        }, LinearLayout.LayoutParams(0, -2, 1f))
        bar.addView(btn("Share") {
            startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, report), "Share report"))
        }, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(bar)
        root.addView(ScrollView(this).apply { addView(text) }, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        Thread {
            report = try { Lenses.report(getSystemService(android.hardware.camera2.CameraManager::class.java)) } catch (e: Exception) { "Error: $e" }
            runOnUiThread { text.text = report }
        }.start()
    }
}
