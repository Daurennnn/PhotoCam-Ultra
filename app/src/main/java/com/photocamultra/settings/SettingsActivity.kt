package com.photocamultra

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.*
import java.util.Locale

/**
 * Settings. groups = the folders; each is made of one or more parts, filled in content(). To add an option, put a
 * toggle / choice / number there with a Prefs field; its question mark comes from Help.settings (same title).
 */
class SettingsActivity : Activity() {
    private lateinit var prefs: Prefs
    private lateinit var list: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var header: LinearLayout
    /** Headings of the page being shown, for the jump buttons. */
    private val sections = ArrayList<Pair<String, View>>()
    private var card: LinearLayout? = null
    private val refreshers = ArrayList<() -> Unit>()
    /** null = the list of folders; otherwise the folder being shown. */
    private var page: String? = null
    private var themeAtCreate = 0

    override fun onResume() { super.onResume(); Theme.load(this); if (Theme.accent != themeAtCreate || Theme.corner != cornerAtCreate) recreate() }
    private var cornerAtCreate = 1f

    private val ACCENT get() = Theme.accent
    private val CARD get() = Theme.surface
    private val SUB = 0xFF8A8A8A.toInt()

    /**
     * Layout: a strip of folder icons on the left and the content on the right.
     *  - No folder open: large icons beside the list of folders.
     *  - Folder open: the icons shrink into a narrow strip (about a tenth of the width) and the options take the rest.
     *    Tapping an icon changes the folder.
     */
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Theme.load(this)
        prefs = Prefs(this)
        themeAtCreate = Theme.accent; cornerAtCreate = Theme.corner
        page = b?.getString("page") ?: intent.getStringExtra("page") ?: when (intent.getStringExtra("section")) { "presets" -> "Presets"; "drive" -> "Drive modes"; else -> null }
        if (b?.getBoolean("home") == true) page = null
        topic = b?.getInt("topic", -1) ?: -1
        fromHome = b?.getBoolean("fromHome") ?: (page == null)
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12f).toInt(), 0, dp(12f).toInt(), dp(48f).toInt()) }
        scroll = ScrollView(this).apply { addView(list); isVerticalScrollBarEnabled = false }
        // Title and jump buttons stay in place, the options scroll under them.
        header = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12f).toInt(), 0, dp(12f).toInt(), dp(6f).toInt()) }
        lines = Lines(); pane = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; addView(header); addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f)) }
        strip = FrameLayout(this).apply { setBackgroundColor(0xFF151515.toInt()) }
        icons = groups.map { g -> FolderIcon(this, g.kind, g.color).apply { contentDescription = g.name; setOnClickListener { open(g.pages[0]) } } }
        val side = dp(56f).toInt()
        val root = FrameLayout(this).apply { setBackgroundColor(0xFF0B0B0B.toInt())
            addView(lines, FrameLayout.LayoutParams(-1, -1)); addView(pane, FrameLayout.LayoutParams(-1, -1)); addView(strip, FrameLayout.LayoutParams(1, -1))
            icons.forEach { addView(it, FrameLayout.LayoutParams(side, side)) } }
        setContentView(root)
        root.addOnLayoutChangeListener { _, l, t, r, bt, ol, ot, or, ob -> if (r - l != or - ol || bt - t != ob - ot) root.post { arrange(shown) } }
        // Cards get their final height late (text wraps once the width is known), so the icons follow every layout.
        for (v in listOf<View>(list, header)) v.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> if (page == null) arrange(shown) }
        shown = if (page == null) 0f else 1f
        build(); arrange(shown)
    }
    /** Home page: the borders of every card run on to the left edge of the screen, so each icon has its own field. */
    private inner class Lines : View(this) {
        private val p = android.graphics.Paint()
        override fun onDraw(c: android.graphics.Canvas) {
            if (cards.isEmpty() || shown >= 1f) return
            val th = dp(1.5f).coerceAtLeast(2f); val off = (header.height - scroll.scrollY).toFloat(); val end = (list.paddingLeft + scroll.paddingLeft) + Theme.r(dp(16f))
            p.color = Theme.surface2; p.alpha = (255 * (1f - shown)).toInt(); c.clipRect(0f, header.height.toFloat(), width.toFloat(), height.toFloat())
            // Sliding out to the left while a folder opens.
            for (v in cards) { val x = end * (1f - shown); c.drawRect(0f, off + v.top, x, off + v.top + th, p); c.drawRect(0f, off + v.bottom - th, x, off + v.bottom, p) }
        }
    }
    private lateinit var lines: Lines
    private lateinit var pane: LinearLayout; private lateinit var strip: FrameLayout; private var icons = listOf<FolderIcon>()
    /** Folder cards of the home page, in the order of the icons. */
    private val cards = ArrayList<View>()
    /** 0 = home, 1 = inside a folder; in between while it changes. */
    private var shown = 0f
    private var fromHome = true
    private var anim: android.animation.ValueAnimator? = null

    override fun onSaveInstanceState(o: Bundle) { super.onSaveInstanceState(o); o.putString("page", page); o.putInt("topic", topic); o.putBoolean("home", page == null); o.putBoolean("fromHome", fromHome) }

    /** Another folder, or null for the list of folders. */
    private fun open(p: String?) {
        if (p == page) { if (topic >= 0) showTopic(-1); return }
        topic = -1; page = p; header.removeAllViews(); list.removeAllViews(); sections.clear(); refreshers.clear(); cards.clear(); scroll.setOnScrollChangeListener(null)
        build(); scroll.scrollTo(0, 0)
        pane.alpha = 0f; pane.animate().alpha(1f).setDuration(180).start()
        val to = if (p == null) 0f else 1f
        anim?.cancel()
        if (to == shown) { arrange(shown); return }
        anim = android.animation.ValueAnimator.ofFloat(shown, to).apply { duration = 230; interpolator = android.view.animation.DecelerateInterpolator(1.6f)
            addUpdateListener { shown = it.animatedValue as Float; arrange(shown) }; start() }
    }
    /** Same folder again after a change that adds or removes options. */
    private fun rebuild() { val y = scroll.scrollY; scroll.setOnScrollChangeListener(null); header.removeAllViews(); list.removeAllViews(); sections.clear(); refreshers.clear(); cards.clear(); build(); scroll.post { scroll.scrollTo(0, y) } }

    /** Puts strip, icons and content where they belong for [t] (0 = home, 1 = folder). */
    private fun arrange(t: Float) {
        val w = (pane.parent as View).width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels          // right from the first layout
        val big = dp(74f); val small = maxOf(w * 0.10f, dp(46f)); val sw = big + (small - big) * t
        // Only real changes: this also runs from inside a layout.
        if (scroll.paddingLeft != sw.toInt()) { scroll.setPadding(sw.toInt(), 0, 0, 0); scroll.post { scroll.requestLayout() } }
        val hp = (dp(6f) + sw * t).toInt(); if (header.paddingLeft != hp) header.setPadding(hp, 0, dp(12f).toInt(), dp(6f).toInt())      // the title starts at the edge of the screen, or beside the strip
        if (strip.layoutParams.width != small.toInt()) strip.layoutParams = strip.layoutParams.apply { width = small.toInt() }
        lines.invalidate(); strip.alpha = t; strip.visibility = if (t == 0f) View.INVISIBLE else View.VISIBLE
        val group = groups.indexOfFirst { it.name == page || page in it.pages }
        icons.forEachIndexed { i, v ->
            val card = cards.getOrNull(i); val half = dp(28f)
            // Beside its card at home (moving with the list), one under the other in the strip.
            val yHome = if (card != null && card.height > 0) header.height + card.top + card.height / 2f - scroll.scrollY else homeY.getOrElse(i) { dp(110f) + i * dp(88f) }
            if (card != null && card.height > 0) { while (homeY.size <= i) homeY.add(0f); homeY[i] = yHome }
            val yPage = dp(44f) + i * minOf(dp(58f), (((pane.parent as View).height - dp(60f)) / groups.size).coerceAtLeast(dp(40f)))
            v.translationX = sw / 2 - half; v.translationY = yHome + (yPage - yHome) * t - half
            v.now = i == group; v.t = t
            v.alpha = if (i >= groups.size) 1f - t else if (t < 0.5f && yHome < header.height + dp(6f)) 0f else 1f
            v.visibility = if (v.alpha == 0f) View.INVISIBLE else View.VISIBLE
        }
    }
    private val homeY = ArrayList<Float>()

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() { if (topic >= 0) showTopic(-1) else if (page != null && fromHome) open(null) else @Suppress("DEPRECATION") super.onBackPressed() }

    /** Rounded background. */
    private fun bg(color: Int, radius: Float) = GradientDrawable().apply { setColor(color); cornerRadius = Theme.r(dp(radius)) }

    /** Heading of the page that is open. */
    private fun title() {
        val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(18f).toInt(), 0, dp(6f).toInt()) }
        bar.addView(TextView(this).apply { text = "‹"; textSize = 30f; setTextColor(Color.WHITE); setPadding(dp(4f).toInt(), 0, dp(14f).toInt(), dp(4f).toInt())
            setOnClickListener { if (topic >= 0) showTopic(-1) else if (page != null && fromHome) open(null) else finish() }; squishy() })
        bar.addView(TextView(this).apply { text = if (topic >= 0) Lessons.topics[topic].name else page?.let { pageName(it) } ?: "Settings"; textSize = if (page == null) 26f else 22f; setTextColor(Color.WHITE); typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL) })
        header.addView(bar)
    }

    /** A folder of the main page: its name, what is inside, and the pages it is made of. */
    private class Group(val name: String, val sub: String, val pages: List<String>, val kind: Int, val color: Int)
    private val groups = listOf(
        Group("Camera & controls", "Zoom, focus, timer, zebra, peaking, guides, volume keys and gestures", listOf("Capture & aids", "Hotkeys"), FolderIcon.CAMERA, 0xFFC9403C.toInt()),
        Group("Shooting modes", "HDR, low noise, high resolution, ND, light trails, bracketing, timelapse", listOf("Drive modes"), FolderIcon.MODES, 0xFF8A5CC2.toInt()),
        Group("Filters & presets", "Visible and hidden filters, your own LUTs, saved camera setups", listOf("Filters & LUTs", "Presets"), FolderIcon.FILM, 0xFF3E9C68.toInt()),
        Group("Photos & gallery", "RAW and JPEG, crop, save folder, copyright, geotagging, Lightroom", listOf("Image & files", "Gallery"), FolderIcon.PHOTO, 0xFF3B7BC8.toInt()),
        Group("App, sound & battery", "Colour, app style, sound, vibration, battery saving, self-test, reset", listOf("Interface & appearance", "Battery", "Tools"), FolderIcon.GEAR, 0xFFBE8F2E.toInt()),
        Group("Tutorial", "Every mode and tool explained with pictures, and the tour", listOf("Guide"), FolderIcon.TOUR, 0xFF7A7A7A.toInt()))
    /** Shown name of a page. */
    private fun pageName(p: String) = (groups.firstOrNull { it.name == p || p in it.pages })?.name ?: p

    /** Row of buttons under the title, one per heading; the one being read is lit. */
    private fun jumpBar() {
        if (sections.size < 3) return
        // Its own copy: the page can still be gliding when another one has already replaced the headings.
        val heads = sections.toList()
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val bar = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(row) }
        var lit = -1
        val chips = heads.mapIndexed { i, (name, v) -> TextView(this).apply {
            text = SHORT[name] ?: name; textSize = 13f; maxLines = 1
            setPadding(dp(12f).toInt(), dp(7f).toInt(), dp(12f).toInt(), dp(7f).toInt()); squishy()
            setOnClickListener { scroll.smoothScrollTo(0, (v.top - dp(4f)).toInt().coerceAtLeast(0)) }
            row.addView(this, LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(6f).toInt() }) } }
        fun light() {
            val y = scroll.scrollY; val end = y > 0 && y + scroll.height >= list.height - dp(2f)
            val i = if (end) heads.lastIndex else heads.indexOfLast { it.second.top <= y + dp(40f) }.coerceAtLeast(0)
            if (i == lit) return; lit = i
            chips.forEachIndexed { n, c -> c.setTextColor(if (n == i) 0xFF111111.toInt() else Color.WHITE); c.background = bg(if (n == i) ACCENT else Theme.surface2, 14f) }
            bar.smoothScrollTo((chips[i].left - dp(40f)).toInt().coerceAtLeast(0), 0)
        }
        light(); scroll.post { light() }          // again once the headings have their places
        scroll.setOnScrollChangeListener { _, _, _, _, _ -> light() }
        header.addView(bar, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4f).toInt() })
    }

    companion object {
        private val SHORT = mapOf("HDR merge – frames" to "HDR frames", "ND / long exposure" to "ND", "Light trails" to "Trails", "Multiple exposure" to "Multi",
            "Night sky stack" to "Night", "Motion / lightning trigger" to "Trigger", "Exposure bracketing" to "AEB", "Focus bracketing" to "Focus",
            "Interval shooting / timelapse" to "Timelapse", "HDR merge" to "HDR", "Single and continuous shooting" to "Burst", "Film effects" to "Effects", "Merged files" to "Merged", "Volume keys and gestures" to "Keys and gestures", "Sound and vibration" to "Sound", "Battery saving" to "Battery",
            "Visible and hidden" to "Visible / hidden", "Personal filters" to "Your filters", "On-screen guides" to "Guides")
        /** Heading with the options of a drive mode (null = nothing to set). */
        fun sectionOf(d: Drive): String? = when (d) {
            Drive.CLEAN -> "HDR merge – frames"; Drive.ND -> "ND / long exposure"; Drive.TRAILS -> "Light trails"; Drive.MULTI -> "Multiple exposure"
            Drive.NIGHT -> "Night sky stack"; Drive.TRIGGER -> "Motion / lightning trigger"; Drive.AEB -> "Exposure bracketing"; Drive.FOCUS -> "Focus bracketing"
            Drive.INTERVAL -> "Interval shooting / timelapse"; Drive.DETAIL -> "High resolution"; Drive.LOWNOISE -> "Low noise"; Drive.SINGLE -> "Single and continuous shooting" }
    }

    /** A row on the main settings page that opens a group of settings on its own page. */
    private fun folder(title: String, sub: String, onOpen: () -> Unit = { open(groups.first { it.name == title }.pages[0]) }) {
        val c = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; background = bg(CARD, 16f)
            setPadding(dp(18f).toInt(), dp(16f).toInt(), dp(14f).toInt(), dp(16f).toInt())
            setOnClickListener { onOpen() }
            squishy()
        }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(TextView(this).apply { text = pageName(title); textSize = 16f; setTextColor(Color.WHITE) })
        col.addView(TextView(this).apply { text = sub; textSize = 12.5f; setTextColor(SUB); setPadding(0, dp(3f).toInt(), 0, 0) })
        c.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
        c.addView(TextView(this).apply { text = "›"; textSize = 24f; setTextColor(ACCENT); setPadding(dp(10f).toInt(), 0, 0, dp(3f).toInt()) })
        list.addView(c, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10f).toInt() }); cards.add(c)
    }

    /** "PhotoCam Ultra 0.43 · build 43", read from the installed app so it is always right. */
    private fun versionLabel(): String = runCatching {
        val pi = packageManager.getPackageInfo(packageName, 0)
        "PhotoCam Ultra ${pi.versionName} · build ${pi.longVersionCode}"
    }.getOrDefault("PhotoCam Ultra")

    private var sectionName = ""
    /** Starts a new card with a heading; it also gets a jump button. */
    private fun section(t: String): View {
        sectionName = t
        val h = TextView(this).apply {
            text = t.uppercase(Locale.US); textSize = 11.5f; setTextColor(ACCENT); letterSpacing = 0.12f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setPadding(dp(6f).toInt(), dp(22f).toInt(), 0, dp(8f).toInt())
        }
        list.addView(h); sections.add(t to h)
        card = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = bg(CARD, 18f); clipToOutline = true }
        list.addView(card)
        return h
    }

    /** One row: title + optional subtitle on the left, a value or control on the right. */
    private fun row(title: String, sub: String? = null, right: View? = null, onClick: ((View) -> Unit)? = null): LinearLayout {
        val c = card!!
        if (c.childCount > 0) c.addView(View(this).apply { setBackgroundColor(Theme.surface2) },
            LinearLayout.LayoutParams(-1, dp(0.8f).toInt()).apply { leftMargin = dp(16f).toInt() })
        val r = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16f).toInt(), dp(13f).toInt(), dp(14f).toInt(), dp(13f).toInt())
            if (onClick != null) { setBackgroundResource(android.R.drawable.list_selector_background); setOnClickListener { onClick(right ?: it) } }
        }
        val left = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        left.addView(TextView(this).apply { text = title; textSize = 15f; setTextColor(Color.WHITE) })
        if (sub != null) left.addView(TextView(this).apply { text = sub; textSize = 12f; setTextColor(SUB); setPadding(0, dp(2f).toInt(), 0, 0) })
        r.addView(left, LinearLayout.LayoutParams(0, -2, 1f))
        Help.setting(sectionName, title)?.let { h ->
            r.addView(ImageView(this).apply { setImageDrawable(HelpMark(this@SettingsActivity)); scaleType = ImageView.ScaleType.CENTER; contentDescription = "What is this?"
                setOnClickListener { helpDialog(this@SettingsActivity, title, h) }; squishy() }, LinearLayout.LayoutParams(dp(40f).toInt(), dp(40f).toInt())) }
        if (right != null) r.addView(right)
        c.addView(r)
        return r
    }

    /** Small box with the current value. */
    private fun valueChip(): TextView = TextView(this).apply {
        textSize = 13.5f; setTextColor(ACCENT); maxLines = 1
        background = bg(Theme.surface2, 12f)
        setPadding(dp(10f).toInt(), dp(5f).toInt(), dp(10f).toInt(), dp(5f).toInt())
    }

    /** Short version on the page: the first five; everything else is one tap away. */
    private fun filterLists() {
        section("Visible and hidden"); val c = card!!
        fun fill() { c.removeAllViews()
            val all = Look.values().filter { !it.isNone }.map { it.name to it.label } + CubeLut.names(this).map { "lut:$it" to it }
            val seen = all.filter { !prefs.isHidden(it.first) }
            for ((_, n) in seen.take(5)) c.addView(TextView(this).apply { text = n; textSize = 14.5f; setTextColor(Color.WHITE); gravity = Gravity.CENTER_VERTICAL; minHeight = dp(40f).toInt(); setPadding(dp(16f).toInt(), 0, dp(16f).toInt(), 0) })
            c.addView(TextView(this).apply { text = "Show all  (${seen.size} visible, ${all.size - seen.size} hidden)  ›"; textSize = 14.5f; setTextColor(ACCENT); gravity = Gravity.CENTER_VERTICAL; minHeight = dp(48f).toInt(); setPadding(dp(16f).toInt(), 0, dp(16f).toInt(), 0)
                setBackgroundResource(android.R.drawable.list_selector_background); setOnClickListener { allFilters { fill() } } }) }
        fill()
    }
    /** The whole list in a window that leaves a small margin; closed with the cross, a tap outside or back. */
    private fun allFilters(done: () -> Unit) {
        val d = android.app.Dialog(this); d.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = GradientDrawable().apply { setColor(Theme.surface); cornerRadius = Theme.r(dp(20f)); setStroke(dp(1f).toInt(), Theme.a(0x40)) } }
        box.addView(LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(18f).toInt(), dp(8f).toInt(), dp(6f).toInt(), dp(4f).toInt())
            addView(TextView(context).apply { text = "Filters"; textSize = 19f; setTextColor(Color.WHITE); typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL) }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(TextView(context).apply { text = "✕"; textSize = 20f; gravity = Gravity.CENTER; setTextColor(Color.WHITE); contentDescription = "Close"; setOnClickListener { d.dismiss() }; squishy() }, LinearLayout.LayoutParams(dp(48f).toInt(), dp(48f).toInt())) })
        val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }; filterTable(inner) {}
        box.addView(ScrollView(this).apply { addView(inner) }, LinearLayout.LayoutParams(-1, 0, 1f))
        d.setContentView(box); d.setCanceledOnTouchOutside(true); d.setOnDismissListener { done() }
        d.window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(0)); d.show()
        val m = resources.displayMetrics; d.window?.setLayout(m.widthPixels - dp(24f).toInt(), (m.heightPixels * 0.90f).toInt())
    }

    /** Two lists side by side: filters on the camera's filter button (left) and hidden ones (right). Tap one to move it. */
    private fun filterTable(c: LinearLayout, changed: () -> Unit) {
        val cols = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val left = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val right = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        cols.addView(left, LinearLayout.LayoutParams(0, -2, 1f))
        cols.addView(View(this).apply { setBackgroundColor(Theme.surface2) }, LinearLayout.LayoutParams(dp(1f).toInt(), -1))
        cols.addView(right, LinearLayout.LayoutParams(0, -2, 1f))
        c.addView(cols)

        fun fill() {
            left.removeAllViews(); right.removeAllViews()
            // id, name, about, personal
            val all = Look.values().filter { !it.isNone }.map { listOf(it.name, it.label, it.about, "") } +
                CubeLut.names(this).map { n -> listOf("lut:$n", n, CubeLut.load(this, n)?.let { "Your LUT, ${it.n}³ points" } ?: "This LUT can't be read", "1") }
            for ((col, hidden) in listOf(left to false, right to true)) {
                val items = all.filter { prefs.isHidden(it[0]) == hidden }
                col.addView(TextView(this).apply {
                    text = if (hidden) "Hidden  ${items.size}" else "Visible  ${items.size}"
                    textSize = 13f; setTextColor(if (hidden) SUB else ACCENT); typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                    setPadding(dp(14f).toInt(), dp(13f).toInt(), dp(8f).toInt(), dp(7f).toInt()) })
                for ((id, name, about, personal) in items) col.addView(DottedText(this).apply {
                    text = name; dotted = personal.isNotEmpty(); textSize = 14.5f; maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END
                    setTextColor(if (hidden) 0xFFB0B0B0.toInt() else Color.WHITE)
                    gravity = Gravity.CENTER_VERTICAL; minHeight = dp(46f).toInt()
                    setPadding(dp(14f).toInt(), dp(8f).toInt(), dp(8f).toInt(), dp(8f).toInt())
                    setBackgroundResource(android.R.drawable.list_selector_background)
                    setOnClickListener { v ->
                        val items2 = arrayListOf(
                            Mi(if (hidden) "‹  Move to Visible" else "Move to Hidden  ›") { prefs.setHidden(id, !hidden); fill(); changed() },
                            Mi("About") { pill("$name: $about", long = true) })
                        if (personal.isNotEmpty()) items2.add(Mi("Delete…", divider = true, color = 0xFFFF6E6E.toInt()) {
                            themedDialog(this@SettingsActivity, "Delete “$name”?", "The LUT file is removed from the app.", ok = "Delete", danger = true) {
                                CubeLut.delete(this@SettingsActivity, name); if (prefs.activeLut == name) prefs.activeLut = ""; recreate() } })
                        themedMenu(v, items2, title = name)
                    }
                }, LinearLayout.LayoutParams(-1, -2))
                if (items.isEmpty()) col.addView(TextView(this).apply { text = "None"; textSize = 13.5f; setTextColor(SUB); setPadding(dp(14f).toInt(), dp(8f).toInt(), 0, dp(14f).toInt()) })
            }
        }
        fill()
        // Legend
        val legend = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(14f).toInt(), dp(12f).toInt(), dp(10f).toInt(), dp(8f).toInt()) }
        legend.addView(DottedText(this).apply { text = "Name"; dotted = true; textSize = 12.5f; setTextColor(Color.WHITE); setPadding(0, 0, 0, dp(6f).toInt()) })
        legend.addView(TextView(this).apply { text = "  personal filter you added.  Tap a filter to move it."; textSize = 12.5f; setTextColor(SUB); setPadding(0, 0, 0, dp(6f).toInt()) },
            LinearLayout.LayoutParams(0, -2, 1f))
        c.addView(legend)
    }

    /** Updates the values shown, after one of them changed another. */
    private fun refreshAll() = refreshers.forEach { it() }

    /** A setting with a list of values. */
    private fun choice(title: String, opts: List<String>, sub: String? = null, cur: () -> Int, set: (Int) -> Unit) {
        val chip = valueChip()
        val refresh = { chip.text = opts.getOrElse(cur()) { "?" }.substringBefore(" (").substringBefore(" –") + "  ▾" }
        refresh(); refreshers.add(refresh)
        row(title, sub, chip) { dropdown(chip, opts, cur()) { set(it); refreshAll() } }
    }

    /** A setting that is on or off. */
    private fun toggle(title: String, sub: String? = null, get: () -> Boolean, set: (Boolean) -> Unit) {
        val sw = Switch(this).apply {
            isChecked = get()
            thumbTintList = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(ACCENT, 0xFFBDBDBD.toInt()))
            trackTintList = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(Theme.a(0x88), 0xFF424242.toInt()))
            setOnCheckedChangeListener { _, v -> set(v) }
        }
        refreshers.add { if (sw.isChecked != get()) sw.isChecked = get() }
        row(title, sub, sw) { sw.toggle() }
    }

    /** Free text (names, © …), no character filtering. */
    private fun freeText(title: String, sub: String?, get: () -> String, set: (String) -> Unit) {
        val chip = valueChip()
        val refresh = { chip.text = get().ifBlank { "—" } }; refresh(); refreshers.add(refresh)
        row(title, sub, chip) {
            val e = EditText(this).apply { setText(get()); setSingleLine(); setSelection(get().length) }
            dialog(title, e) { set(e.text.toString().trim()); refreshAll() }
        }
    }

    /** A setting that is typed. */
    private fun text(title: String, sub: String? = null, get: () -> String, set: (String) -> Unit) {
        val chip = valueChip()
        val refresh = { chip.text = get() }; refresh(); refreshers.add(refresh)
        row(title, sub, chip) {
            val e = EditText(this).apply { setText(get()); setSingleLine(); setSelection(get().length) }
            dialog(title, e) { val s = e.text.toString().trim().replace(Regex("[^A-Za-z0-9 _.-]"), ""); if (s.isNotEmpty()) set(s); refreshAll() }
        }
    }

    /** Slider dialog for small ranges, typed number for large ones. */
    private fun number(title: String, unit: String, sub: String? = null, get: () -> Int, set: (Int) -> Unit, min: Int, max: Int, step: Int = 1) {
        val chip = valueChip()
        val refresh = { chip.text = "${get()} $unit".trim() }; refresh(); refreshers.add(refresh)
        row(title, sub, chip) {
            if ((max - min) / step <= 200) {
                val label = TextView(this).apply { textSize = 28f; setTextColor(ACCENT); gravity = Gravity.CENTER }
                val sb = SeekBar(this).apply {
                    this.max = (max - min) / step; progress = (get() - min) / step
                    progressTintList = ColorStateList.valueOf(ACCENT); thumbTintList = ColorStateList.valueOf(ACCENT)
                }
                fun upd() { label.text = "${min + sb.progress * step} $unit".trim() }
                upd()
                sb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(s: SeekBar?, p: Int, u: Boolean) = upd()
                    override fun onStartTrackingTouch(s: SeekBar?) {}
                    override fun onStopTrackingTouch(s: SeekBar?) {}
                })
                val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; addView(label); addView(sb) }
                dialog(title, box) { set(min + sb.progress * step); refreshAll() }
            } else {
                val e = EditText(this).apply { setText(get().toString()); inputType = InputType.TYPE_CLASS_NUMBER; setSingleLine(); setSelection(text.length) }
                dialog("$title ($min–$max $unit)", e) { e.text.toString().toIntOrNull()?.let { set(it.coerceIn(min, max)) }; refreshAll() }
            }
        }
    }

    /** A row that opens or starts something. */
    private fun action(title: String, sub: () -> String, onClick: (View) -> Unit) {
        val chip = TextView(this).apply { text = "›"; textSize = 22f; setTextColor(SUB) }
        val r = row(title, sub(), chip, onClick)
        val subView = (r.getChildAt(0) as LinearLayout).getChildAt(1) as TextView
        refreshers.add { subView.text = sub() }
    }

    /** Window with own content and OK. */
    private fun dialog(title: String, content: View, ok: () -> Unit) {
        (content as? android.widget.EditText)?.apply { setTextColor(Color.WHITE); setHintTextColor(0xFF777777.toInt())
            backgroundTintList = android.content.res.ColorStateList.valueOf(Theme.accent) }
        themedDialog(this, title, content = content) { ok() }
    }

    /** Fills the page: folders, one folder, or the tutorial. */
    private fun build() {
        title()
        val p = page
        if (p == null) { home(); return }
        val g = groups.firstOrNull { it.name == p || p in it.pages } ?: return
        if (g.name == "Tutorial") { if (topic < 0) guideHome() else guideTopic(Lessons.topics[topic]); return }
        var start: View? = null
        for (part in g.pages) { val n = sections.size; content(part); if (part == p && n > 0) start = sections.getOrNull(n)?.second }
        jumpBar()
        // Opened for one part or heading: go straight to it.
        val at = intent.getStringExtra("at"); intent.removeExtra("at")
        val to = sections.firstOrNull { it.first == at }?.second ?: start
        if (to != null) scroll.post { scroll.scrollTo(0, (to.top - dp(4f)).toInt().coerceAtLeast(0)) }
    }

    // ---------------- tutorial folder ----------------

    /** Topic of the tutorial being read; -1 = the list of topics. */
    private var topic = -1
    /** Opens topic [i], or the list with -1. */
    private fun showTopic(i: Int) { topic = i; rebuild(); scroll.scrollTo(0, 0); scroll.post { scroll.scrollTo(0, 0) }; pane.alpha = 0f; pane.animate().alpha(1f).setDuration(180).start() }

    /** The tutorial's list of topics. */
    private fun guideHome() {
        list.addView(TextView(this).apply { text = "▶  Start the tour"; textSize = 16f; gravity = Gravity.CENTER; setTextColor(0xFF111111.toInt()); typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            background = bg(ACCENT, 14f); setPadding(0, dp(14f).toInt(), 0, dp(14f).toInt()); setOnClickListener { askTour() }; squishy() }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6f).toInt() })
        list.addView(TextView(this).apply { text = "A one-minute walk over the camera screen. Your own setup comes back afterwards."; textSize = 12.5f; setTextColor(SUB); setPadding(dp(4f).toInt(), dp(8f).toInt(), 0, dp(6f).toInt()) })
        Lessons.topics.forEachIndexed { i, tp -> val c = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; background = bg(CARD, 16f); clipToOutline = true; setOnClickListener { showTopic(i) }; squishy() }
            tp.parts.firstOrNull { it.pic != 0 }?.let { c.addView(GuidePic(this, it.pic), LinearLayout.LayoutParams(dp(112f).toInt(), -2).apply { leftMargin = dp(8f).toInt() }) }
            c.addView(LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12f).toInt(), dp(13f).toInt(), dp(12f).toInt(), dp(13f).toInt())
                addView(TextView(context).apply { text = tp.name; textSize = 15.5f; setTextColor(Color.WHITE) }); addView(TextView(context).apply { text = tp.sub; textSize = 12f; setTextColor(SUB); setPadding(0, dp(2f).toInt(), 0, 0) }) }, LinearLayout.LayoutParams(0, -2, 1f))
            list.addView(c, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8f).toInt() }) }
    }
    /** One topic with all its parts. */
    private fun guideTopic(tp: Lessons.Topic) {
        for (q in tp.parts) { val c = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = bg(CARD, 16f); clipToOutline = true; val s = dp(14f).toInt(); setPadding(s, s, s, s) }
            c.addView(TextView(this).apply { text = q.title; textSize = 16.5f; setTextColor(ACCENT); typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL) })
            if (q.pic != 0) c.addView(GuidePic(this, q.pic), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10f).toInt() })
            c.addView(TextView(this).apply { text = q.text; textSize = 14f; setTextColor(0xFFD0D0D0.toInt()); setLineSpacing(0f, 1.15f); setPadding(0, dp(8f).toInt(), 0, 0) })
            check(c, q)
            list.addView(c, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10f).toInt() }); sections.add(q.title.substringBefore(":").substringBefore(" (") to c) }
        val n = Lessons.topics.indexOf(tp) + 1
        if (n < Lessons.topics.size) list.addView(TextView(this).apply { text = "Next: ${Lessons.topics[n].name}  ›"; textSize = 15f; gravity = Gravity.CENTER; setTextColor(Color.WHITE); background = bg(Theme.surface2, 14f); setPadding(0, dp(13f).toInt(), 0, dp(13f).toInt()); setOnClickListener { showTopic(n) }; squishy() },
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14f).toInt() })
        jumpBar()
    }

    /** "Check your understanding": a tap opens the question, a second one shows the answer. */
    private fun check(c: LinearLayout, q: Lessons.Part) {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        val answer = TextView(this).apply { text = q.a; textSize = 14f; setTextColor(0xFFD0D0D0.toInt()); setLineSpacing(0f, 1.15f); visibility = View.GONE; setPadding(0, dp(10f).toInt(), 0, 0) }
        val show = TextView(this).apply { text = "Show answer"; textSize = 14f; gravity = Gravity.CENTER; setTextColor(ACCENT); background = bg(Theme.surface2, 12f); setPadding(0, dp(11f).toInt(), 0, dp(11f).toInt()); squishy() }
        fun reveal(on: Boolean) { answer.visibility = if (on) View.VISIBLE else View.GONE; show.visibility = if (on) View.GONE else View.VISIBLE; if (on) { answer.alpha = 0f; answer.animate().alpha(1f).setDuration(180).start() } }
        show.setOnClickListener { reveal(true) }
        box.addView(TextView(this).apply { text = q.q; textSize = 14.5f; setTextColor(Color.WHITE); setLineSpacing(0f, 1.15f); setPadding(0, 0, 0, dp(2f).toInt()) })
        box.addView(show, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10f).toInt() }); box.addView(answer)
        val arrow = TextView(this).apply { text = "›"; textSize = 20f; setTextColor(ACCENT) }
        c.addView(View(this).apply { setBackgroundColor(0x22FFFFFF) }, LinearLayout.LayoutParams(-1, dp(1f).toInt().coerceAtLeast(1)).apply { topMargin = dp(14f).toInt() })
        c.addView(LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(12f).toInt(), 0, dp(8f).toInt())
            addView(TextView(context).apply { text = "Check your understanding"; textSize = 14f; setTextColor(ACCENT) }, LinearLayout.LayoutParams(0, -2, 1f)); addView(arrow)
            // Closing hides the answer again, so the question can be asked afresh.
            setOnClickListener { val open = box.visibility != View.VISIBLE; box.visibility = if (open) View.VISIBLE else View.GONE; arrow.animate().rotation(if (open) 90f else 0f).setDuration(160).start(); reveal(false) } })
        c.addView(box)
    }

    /** Asks before starting the tour, because it changes the camera screen for a moment. */
    private fun askTour() = themedDialog(this, "Start the tutorial?", "Settings close and the tour runs on the camera screen. It takes about a minute.", ok = "Start") { tour() }
    /** Starts the tour over the camera screen. */
    private fun tour() { prefs.tutorialSeen = false
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)); finish() }

    /** The list of folders. */
    private fun home() {
        groups.forEach { folder(it.name, it.sub) }
        scroll.setOnScrollChangeListener { _, _, _, _, _ -> if (page == null) arrange(shown) }
        list.post { arrange(shown) }
        list.addView(TextView(this).apply { text = versionLabel(); textSize = 12f; setTextColor(SUB); gravity = Gravity.CENTER
            setPadding(0, dp(28f).toInt(), 0, dp(8f).toInt()); translationX = -dp(74f) / 2 })          // middle of the screen, not of the list
    }

    /** The lens used last on the camera screen. */
    private fun currentLens(): Lens? = runCatching { val m = getSystemService(android.hardware.camera2.CameraManager::class.java)
        val k = prefs.lensKey?.split('/') ?: listOf(m.cameraIdList[0], ""); val phys = k.getOrNull(1)?.ifEmpty { null }
        Lens(k[0], phys, m.getCameraCharacteristics(phys ?: k[0]), true) }.getOrNull()

    /** All settings of one part. New settings go here. */
    private fun content(part: String) {
        when (part) {
            "Interface & appearance" -> {
        section("Colour and style")
        run {
            // Each colour shown in itself, with a dot.
            val chip = valueChip()
            chip.text = colorDotText(Theme.NAMES[prefs.themeColor.coerceIn(0, Theme.NAMES.size - 1)], Theme.COLORS[prefs.themeColor.coerceIn(0, Theme.COLORS.size - 1)])
            row("Theme colour", "Accent colour for buttons, wheels and menus", chip) {
                themedMenu(chip, Theme.NAMES.indices.map { i -> Mi(Theme.NAMES[i], i == prefs.themeColor, color = Theme.COLORS[i]) {
                    if (i != prefs.themeColor) { prefs.themeColor = i; Theme.load(this); recreate() } } })
            }
        }
        choice("App style", Theme.CORNER_NAMES, "Corners of buttons, menus, cards and the crop frame", { prefs.corners }) {
            if (it != prefs.corners) { prefs.corners = it; Theme.load(this); recreate() } }
        toggle("Bright-line crop frame (Dazz style)", "On: frame inside the full view. Off: the preview zooms in to the crop.", { prefs.cropFrame }) { prefs.cropFrame = it }
        toggle("Crop steps in the lens strip", "Scroll past a lens into 28, 35, 50, 85… crops of it", { prefs.cropInStrip }) { prefs.cropInStrip = it }
        section("Sound and vibration")
        toggle("Vibration", "Clicks on wheels, buttons and the shutter", { prefs.haptics }) { prefs.haptics = it; Haptics.on = it }
        toggle("Sound", "Shutter and timer sounds (style below)", { prefs.soundOn }) { prefs.soundOn = it; Sounds.enabled = it }
        choice("Shutter sound", Sounds.NAMES, cur = { prefs.soundStyle }) { prefs.soundStyle = it; if (it != Sounds.OFF) { Sounds.init(this); Sounds.shutter(it, 0) } }

            }
            "Filters & LUTs" -> {
        section("Filter button")
        toggle("Live previews", "A small live picture in every filter square. Off: names only, less work for the phone", { prefs.filterPreviews }) { prefs.filterPreviews = it }
        choice("Filter", Look.values().map { it.label } + CubeLut.names(this).map { "LUT · $it" },
            "Also on the round button at the bottom-right of the preview. RAW stays untouched: DNGs get built-in looks as a Lightroom setting; LUTs go into JPGs and previews",
            { if (prefs.activeLut.isNotEmpty()) Look.values().size + CubeLut.names(this).indexOf(prefs.activeLut).coerceAtLeast(0) else prefs.look.ordinal }) {
            if (it < Look.values().size) { prefs.look = Look.values()[it]; prefs.activeLut = "" } else prefs.activeLut = CubeLut.names(this)[it - Look.values().size] }
        section("Film effects")
        toggle("Film effects", "Grain, glow and the rest, on top of the filter. Also under Effects… in the filter strip", { prefs.fxOn }) { prefs.fxOn = it }
        val own = if (prefs.activeLut.isEmpty()) prefs.look else Look.NATURAL
        fun fxRow(t: String, sub: String, film: Int, g: () -> Int, s: (Int) -> Unit) = choice(t, FilmFx.LEVELS, "$sub. This filter: ${if (film == 0) "none" else "$film %"}", g, s)
        fxRow("Grain", "The texture of film", own.grain, { prefs.fxGrain }) { prefs.fxGrain = it }
        fxRow("Halation", "Red glow around lamps and bright edges", own.halation, { prefs.fxHalation }) { prefs.fxHalation = it }
        fxRow("Glow", "Soft light around everything bright", own.glow, { prefs.fxGlow }) { prefs.fxGlow = it }
        fxRow("Vignette", "Darker corners", own.vignette, { prefs.fxVignette }) { prefs.fxVignette = it }
        choice("Light leak", listOf("Off", "Soft", "Strong"), "Warm light from one side, different in every photo", { prefs.fxLeak }) { prefs.fxLeak = it }
        choice("Dust and scratches", listOf("Off", "A little", "A lot"), "Only in the photo, not on the live picture", { prefs.fxDust }) { prefs.fxDust = it }
        toggle("Date stamp", "Orange date in the corner of the photo", { prefs.fxDate }) { prefs.fxDate = it }
        filterLists()
        section("Personal filters")
        action("Add a LUT", { "Any .cube (1D or 3D, every size), .3dl or HaldCLUT picture. Converted for the app by itself" }) {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), 20) }
        action("About the film LUTs", { "Who made them, and their licence" }) { helpDialog(this, "Film LUTs", Look.CREDITS) }
            }
            "Image & files" -> {
        section("Image")
        choice("File format", Format.values().map { it.label }, cur = { prefs.format.ordinal }) { prefs.format = Format.values()[it] }
        choice("Aspect ratio", Ratio.values().map { it.label }, cur = { prefs.ratio.ordinal }) { prefs.ratio = Ratio.values()[it] }
        toggle("Crop to aspect ratio", "DNG keeps every pixel with an editable Lightroom crop. JPG is really cropped.", { prefs.cropOn }) { prefs.cropOn = it }
        choice("JPEG noise reduction and sharpening", listOf("Off", "Light", "Phone default"), "RAW is never processed", { prefs.jpegProc }) { prefs.jpegProc = it }
        number("JPEG quality", "%", null, { prefs.jpegQuality }, { prefs.jpegQuality = it }, 60, 100)
        section("Files")
        toggle("Pack RAW files", "Same pixels, about a third smaller. Off: plain 16-bit files. Bursts are never packed, to stay fast", { prefs.rawPacked }) { prefs.rawPacked = it }
        toggle("Full-size preview in RAW files", "Sharp in the phone's own gallery, about 3–5 MB more per DNG. Not in continuous shooting", { prefs.bigPreview }) { prefs.bigPreview = it }
        action("Save folder", { prefs.treeUri?.let { "Custom folder: " + Uri.parse(it).lastPathSegment } ?: "Phone gallery · Pictures/${prefs.folderName}" }) { v ->
            dropdown(v, listOf("Phone gallery (Pictures/${prefs.folderName})", "Choose a folder…"), if (prefs.treeUri == null) 0 else 1) { i ->
                if (i == 0) { prefs.treeUri = null; refreshAll() } else startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), 10)
            }
        }
        text("Gallery folder name", null, { prefs.folderName }) { prefs.folderName = it }
        text("File name prefix", null, { prefs.prefix }) { prefs.prefix = it }

        section("Metadata")
        freeText("Author", "Written into every photo", { prefs.author }) { prefs.author = it }
        freeText("Copyright", "Empty = “© year author”", { prefs.copyright }) { prefs.copyright = it }
        toggle("Geotagging (GPS)", "Writes the place into the photo's EXIF data", { prefs.saveLocation }) { on ->
            prefs.saveLocation = on
            if (on && checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) != android.content.pm.PackageManager.PERMISSION_GRANTED)
                requestPermissions(arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION), 30)
        }

            }
            "Presets" -> {
        section("Presets")
        val presetsBox = card!!
        fun fillPresets() {
            presetsBox.removeAllViews(); card = presetsBox
            val names = Presets.names(this)
            if (names.isEmpty()) row("No presets yet", "Set up the camera, then tap the presets button at the top of the camera")
            names.forEach { n ->
                val chip = TextView(this).apply { text = "⋯"; textSize = 20f; setTextColor(SUB); setPadding(dp(10f).toInt(), 0, dp(4f).toInt(), 0) }
                row(n, "Tap to edit", chip) { v ->
                    dropdown(v, listOf("Update with current setup", "Rename…", "Move up", "Move down", "Delete")) { i ->
                        when (i) {
                            0 -> { Presets.save(this, n); pill("Updated “$n”") }
                            1 -> { val e = EditText(this).apply { setText(n); setSingleLine() }
                                dialog("Rename preset", e) { val t = e.text.toString().trim(); if (t.isNotEmpty()) { Presets.rename(this, n, t); fillPresets() } } }
                            2 -> { Presets.move(this, n, true); fillPresets() }
                            3 -> { Presets.move(this, n, false); fillPresets() }
                            4 -> themedDialog(this, "Delete “$n”?", ok = "Delete", danger = true) { Presets.delete(this, n); fillPresets() }
                        }
                    }
                }
            }
        }
        fillPresets()

            }
            "Battery" -> {
        section("Battery saving")
        toggle("Battery saving mode", "Screen at 60 Hz, a smaller and slower preview, less analysis, no live filter previews. Brightness and your photos stay the same. A small battery button at the top right of the camera turns it off", { prefs.eco }) { prefs.eco = it }
        toggle("Ask when the phone saves power", "When the app starts while the phone's own power saving is on, it offers battery saving mode", { prefs.ecoAsk }) { prefs.ecoAsk = it }
        val ps = listOf(0, 30, 60, 120, 300)
        choice("Pause the camera when idle", ps.map { if (it == 0) "Never" else if (it < 60) "After $it s" else "After ${it / 60} min" },
            "In battery saving mode, when nobody touches the phone. Never while shooting", { ps.indexOf(prefs.ecoPauseSec).coerceAtLeast(0) }) { prefs.ecoPauseSec = ps[it] }
            }
            "Capture & aids" -> {
        section("Shooting")
        choice("Pinch zoom", listOf("This lens only", "Switch lenses", "Continuous"), "Continuous: through all lenses without stopping", { prefs.pinchMode }) { prefs.pinchMode = it }
        toggle("Zero shutter lag", "RAW frames are kept ready all the time, so you get the moment you pressed. Uses more battery", { prefs.instant }) { prefs.instant = it }
        toggle("Optical image stabilization (OIS)", if (currentLens()?.let { it.oisModes.size > 1 || it.steady != null } == false) "The lens in use doesn't let apps switch it: the phone decides" else "Turn off on a tripod", { prefs.ois }) { prefs.ois = it }
        val timers = listOf(0, 2, 3, 5, 10)
        choice("Self-timer", timers.map { if (it == 0) "Off" else "$it s" }, cur = { timers.indexOf(prefs.timer).coerceAtLeast(0) }) { prefs.timer = timers[it] }

        section("Focus")
        choice("AF tracking (AF-T)", listOf("Normal", "Persistent"), "Persistent holds on through blur, turns and things passing in front", { if (prefs.trackSticky) 1 else 0 }) { prefs.trackSticky = it == 1 }

        val fz = listOf(2, 3, 4, 5, 6, 8, 10)
        choice("Focus magnifier", fz.map { "$it×" }, "Magnification of the focus zoom button", { fz.indexOf(prefs.focusZoom).coerceAtLeast(0) }) { prefs.focusZoom = fz[it] }
        toggle("MF assist", "Magnifies the preview while you turn the focus wheel in MF", { prefs.mfMagnify }) { prefs.mfMagnify = it }

        section("On-screen guides")
        number("Zebra threshold", "%", null, { prefs.zebraPct }, { prefs.zebraPct = it }, 70, 100)
        choice("Focus peaking level", listOf("Low", "Medium", "High"), cur = { prefs.peakSens }) { prefs.peakSens = it }
        choice("Focus peaking colour", PEAK_COLORS.map { it.second }, cur = { prefs.peakColor }) { prefs.peakColor = it }
        choice("Exposure scope", listOf("Off") + Scope.values().map { it.label }, "In the corner of the picture. Also under the Hist button", { if (prefs.histogram) prefs.scope.ordinal + 1 else 0 }) { if (it == 0) prefs.histogram = false else { prefs.histogram = true; prefs.scope = Scope.values()[it - 1] } }
        toggle("RAW clipping check", "After each shot: clipped % per colour and highlight headroom, from the real RAW data", { prefs.rawReadout }) { prefs.rawReadout = it }
        toggle("AF points", "Wide area: a group of green squares on the subject in focus", { prefs.afDots }) { prefs.afDots = it }
        toggle("Electronic level", null, { prefs.level }) { prefs.level = it }
        choice("Composition guide", Guide.values().map { it.label }, cur = { prefs.guide.ordinal }) { prefs.guide = Guide.values()[it] }
        number("Guide opacity", "%", null, { prefs.guideOpacity }, { prefs.guideOpacity = it }, 10, 100, 5)

            }
            "Drive modes" -> {
        section("Single and continuous shooting")
        run {
            val ln = currentLens(); val rawOn = prefs.format.raw && ln?.raw == true
            val top = ln?.maxFps(rawOn, !rawOn || prefs.format.jpeg && !prefs.burstRawOnly) ?: 10.0
            val sp = listOf(0) + listOf(60, 30, 25, 20, 15, 10, 8, 5, 3, 2, 1).filter { it < top - 0.5 }
            choice("Continuous shooting speed", sp.map { if (it == 0) String.format(Locale.US, "Max · %.0f/s", top) else "$it/s" },
                "Frames per second (fps). The limit is what this phone allows for ${if (rawOn) (if (prefs.format.jpeg && !prefs.burstRawOnly) "RAW+JPG" else "RAW") else "JPG"} with the ${ln?.label ?: "current"} lens",
                { sp.indexOf(prefs.burstFps).coerceAtLeast(0) }) { prefs.burstFps = sp[it] }
        }
        toggle("RAW only in continuous shooting", "With RAW+JPG, bursts leave the JPG out. Faster on most phones", { prefs.burstRawOnly }) { prefs.burstRawOnly = it; list.post { rebuild() } }
        if (prefs.burstRawOnly && prefs.format == Format.RAW_JPG) toggle("Make the JPGs afterwards", "Developed from the RAW files, a few seconds per photo, while the app is open. Or select photos in the gallery and tap Make JPG", { prefs.burstJpg }) { prefs.burstJpg = it }

        toggle("Return to Single", "After a slow mode has finished (ND, trails, night, timelapse, focus bracketing, trigger, multiple exposure). Fast ones stay on: HDR, low noise, high resolution, AEB", { prefs.backToSingle }) { prefs.backToSingle = it }

        section("HDR merge")
        // Highlights stay darker than shadows, whichever is changed.
        fun evText(t: Int) = if (t == 0) "±0 EV" else String.format(Locale.US, "%+.1f EV", t / 3f)
        val lo = { prefs.drLoEv.coerceIn(-MergePlan.LIMIT + MergePlan.GAP, MergePlan.LIMIT) }
        val hiChip = valueChip(); val loChip = valueChip()
        val fillEv = { hiChip.text = (if (prefs.drHiEv == MergePlan.AUTO) "Auto" else evText(prefs.drHiEv)) + "  ▾"; loChip.text = evText(lo()) + "  ▾" }
        fillEv(); refreshers.add(fillEv)
        row("Highlights exposure", "The darkest frame. Also on the camera screen, with a live picture", hiChip) {
            val v = listOf(MergePlan.AUTO) + MergePlan.highlightRange(lo()); dropdown(hiChip, v.map { if (it == MergePlan.AUTO) "Auto" else evText(it) }, v.indexOf(prefs.drHiEv)) { prefs.drHiEv = v[it]; refreshAll() } }
        row("Shadows exposure", "The brightest frame, always above the highlights", loChip) {
            val v = MergePlan.shadowRange(if (prefs.drHiEv == MergePlan.AUTO) -MergePlan.LIMIT else prefs.drHiEv); dropdown(loChip, v.map { evText(it) }, v.indexOf(lo())) { prefs.drLoEv = v[it]; refreshAll() } }
        choice("Maximum bracket step", listOf("1 EV", "2 EV", "3 EV"), "Smaller steps: more frames, smoother tones", { prefs.hdrStep - 1 }) { prefs.hdrStep = it + 1 }
        choice("Highlight and shadow blending", listOf("Smooth", "Normal", "Cleanest"), "Where bright frames give way to darker ones", { prefs.hdrBlend }) { prefs.hdrBlend = it }
        toggle("Software dual gain", "Bright frames use a higher ISO when they reach the time limit: cleaner shadows", { prefs.dualGain }) { prefs.dualGain = it }
        val hh = listOf(60, 30, 15, 8, 4)
        choice("Slowest handheld shutter", hh.map { "1/$it s" }, "Longer collects more light but can blur", { hh.indexOf(prefs.hdrHand).coerceAtLeast(0) }) { prefs.hdrHand = hh[it] }
        choice("Baseline exposure", listOf("As metered", "−1 EV", "Expose for highlights"), "How bright the merged RAW opens; the file holds everything", { prefs.hdrOpen }) { prefs.hdrOpen = it }
        toggle("Keep source frames", "Saves them as RAW files too", { prefs.hdrKeep }) { prefs.hdrKeep = it }

        section("Merged files")
        val bits = listOf(16, 14, 12)
        choice("Bit depth", bits.map { "$it bit" }, "For every merged RAW. 16 keeps all tones, 12 makes smaller files", { bits.indexOf(prefs.mergeBits).coerceAtLeast(0) }) { prefs.mergeBits = bits[it] }
        toggle("Local alignment", "Lines up every part of the picture on its own: better with hand shake and movement. Off: whole frames only", { prefs.mergeFine }) { prefs.mergeFine = it }

        section("HDR merge – frames")
        val fr = listOf(0, 4, 8, 16, 32, 64)
        choice("Frames", fr.map { if (it == 0) "Auto" else "$it frames" }, "The highlight and shadow exposures are chosen on the camera screen, with a live preview", { fr.indexOf(prefs.drFrames).coerceAtLeast(0) }) { prefs.drFrames = fr[it] }
        toggle("Align frames (handheld)", "Turn off on a tripod", { prefs.mergeAlign }) { prefs.mergeAlign = it }
        choice("Deghosting", listOf("Off", "Normal", "Strong"), "Moving things are taken from one frame instead of smearing", { prefs.mergeGhost }) { prefs.mergeGhost = it }

        section("ND / long exposure")
        val ndt = MainActivity.ND_TOTALS
        choice("Total exposure time", ndt.map { if (it == 0) "Off – use stops" else MainActivity.ndLabel(it) },
            "Also on the ND TOTAL wheel on the main screen. Shoots for this long, like one long exposure",
            { ndt.indexOf(prefs.ndTotalMs).coerceAtLeast(0) }) { prefs.ndTotalMs = ndt[it] }
        choice("ND density (when total time is off)", (1..8).map { "$it stops · ${1 shl it} frames" }, "Averages frames: smooth water, fewer people, lower noise", { prefs.ndStops - 1 }) { prefs.ndStops = it + 1 }

        section("Light trails")
        val ts = listOf(5, 10, 20, 30, 60, 120, 300, 600)
        choice("Duration", ts.map { if (it < 60) "$it s" else "${it / 60} min" }, "How long the lights draw their lines", { ts.indexOf(prefs.trailsSec).coerceAtLeast(0) }) { prefs.trailsSec = ts[it] }

        choice("Trail brightness", listOf("Soft", "Normal", "Bright"), "Soft keeps the colour of strong headlights", { prefs.trailLight }) { prefs.trailLight = it }
        toggle("Automatic sub-exposure", "Frames as long as the lens allows, up to 1 s, at a low ISO: lines without gaps. Off: shutter and ISO from the wheels", { prefs.trailAuto }) { prefs.trailAuto = it }

        section("Low noise")
        val lf = listOf(4, 8, 16, 32)
        choice("Frames", lf.map { "$it frames" }, "Averaged into one RAW: twice the frames, about 30 % less noise", { lf.indexOf(prefs.lowFrames).coerceAtLeast(0) }) { prefs.lowFrames = lf[it] }

        section("High resolution")
        val df = listOf(8, 12, 16, 20)
        choice("Frames", df.map { "$it frames" }, "Twice the width and height from hand shake. More frames: finer detail, longer wait", { df.indexOf(prefs.detailFrames).coerceAtLeast(0) }) { prefs.detailFrames = df[it] }
        choice("Sharpening", listOf("Off", "Normal", "Strong"), "Brings back the edge contrast that is lost when frames are joined", { prefs.detailSharp }) { prefs.detailSharp = it }

        section("Multiple exposure")
        choice("Frames", (2..9).map { "$it frames" }, "Press the shutter once per frame", { prefs.multiFrames - 2 }) { prefs.multiFrames = it + 2 }
        choice("Blend", Blend.values().map { it.label }, null, { prefs.multiBlend }) { prefs.multiBlend = it }

        section("Night sky stack")
        val nf = MainActivity.NIGHT_SEC; val most = currentLens()?.expMax
        choice("Total time", nf.map { if (it < 60) "$it s" else "${it / 60} min" }, "Filled with short frames" + (most?.let { ". The lens in use allows ${fmtShutter(it)} at most for one" } ?: ""), { nf.indexOf(prefs.nightSec).coerceAtLeast(0) }) { prefs.nightSec = nf[it] }
        toggle("Align frames (handheld)", "Off on a tripod", { prefs.nightAlign }) { prefs.nightAlign = it }
        toggle("Star alignment", "On a tripod: stars stay points while the ground stays sharp. Planes and satellites are removed", { prefs.nightStars }) { prefs.nightStars = it }

        section("Motion / lightning trigger")
        choice("Trigger on", listOf("Motion", "Lightning / flash", "Both"), null, { prefs.trigType }) { prefs.trigType = it }
        choice("Sensitivity", listOf("Low", "Medium", "High"), null, { prefs.trigSens }) { prefs.trigSens = it }
        choice("Shots per trigger", listOf("1", "3", "5"), null, { listOf(1, 3, 5).indexOf(prefs.trigShots).coerceAtLeast(0) }) { prefs.trigShots = listOf(1, 3, 5)[it] }

        section("Exposure bracketing")
        val frames = listOf(3, 5, 7, 9)
        choice("Frames", frames.map { "$it frames" }, cur = { frames.indexOf(prefs.aebFrames).coerceAtLeast(0) }) { prefs.aebFrames = frames[it] }
        val st = listOf(1, 2, 3, 4, 5, 6, 9)
        choice("Step", listOf("1/3 EV", "2/3 EV", "1 EV", "1 1/3 EV", "1 2/3 EV", "2 EV", "3 EV"), cur = { st.indexOf(prefs.aebStepThirds).coerceAtLeast(0) }) { prefs.aebStepThirds = st[it] }

        toggle("Merge into one HDR DNG", "The single frames are kept too", { prefs.aebMerge }) { prefs.aebMerge = it }

        section("Focus bracketing")
        number("Frames", "", "Starts at the current focus", { prefs.fbCount }, { prefs.fbCount = it }, 2, 200)
        val steps = listOf(1, 2, 5, 10, 20, 50, 100)
        choice("Focus step", steps.map { String.format(Locale.US, "%.2f dpt", it / 100f) + if (it <= 2) " (fine, macro)" else if (it >= 50) " (coarse)" else "" },
            "Smaller = finer steps", { steps.indexOf(prefs.fbStepCenti).coerceAtLeast(0) }) { prefs.fbStepCenti = steps[it] }
        choice("Direction", listOf("Toward infinity", "Toward close"), cur = { if (prefs.fbTowardNear) 1 else 0 }) { prefs.fbTowardNear = it == 1 }

        toggle("Merge into one focus-stacked DNG", "Sharp from front to back. The single frames are kept too", { prefs.fbMerge }) { prefs.fbMerge = it }

        section("Interval shooting / timelapse")
        number("Interval", "s", null, { prefs.intervalSec }, { prefs.intervalSec = it }, 1, 3600)
        number("Shooting time", "min", "0 = until you stop it", { prefs.durationMin }, { prefs.durationMin = it }, 0, 1440)
        choice("Make a video", listOf("Off", "Full HD", "4K"), "An MP4 in Movies when the timelapse ends. The photos are kept", { prefs.tlVideo }) { prefs.tlVideo = it }
        val vf = listOf(24, 25, 30, 60)
        choice("Video frame rate", vf.map { "$it fps" }, cur = { vf.indexOf(prefs.tlFps).coerceAtLeast(0) }) { prefs.tlFps = vf[it] }
        toggle("Smooth exposure (holy grail)", "Exposure changes at most 1/6 stop per frame: sunsets without flicker or jumps", { prefs.tlSmooth }) { prefs.tlSmooth = it }
        val sl = listOf(0, 10, 15, 30, 60, 120)
        choice("Sleep screen while shooting", sl.map { if (it == 0) "Never" else "After $it s" }, "Black screen, slide to wake", { sl.indexOf(prefs.sleepAfterSec).coerceAtLeast(0) }) { prefs.sleepAfterSec = sl[it] }

            }
            "Hotkeys" -> {
        section("Volume keys and gestures")
        for (h in Hotkey.values()) choice(h.label, Action.values().map { it.label }, cur = { prefs.hotkey(h).ordinal }) { prefs.setHotkey(h, Action.values()[it]) }

            }
            "Gallery" -> {
        section("Gallery")
        choice("Send to Lightroom", listOf("DNG", "JPG", "Both"), cur = { prefs.lrSend }) { prefs.lrSend = it }
        action("Gallery previews", {
            val (n, b) = Cleanup.previewUsage(this)
            String.format(Locale.US, "%d files · %.1f MB · cleaned automatically", n, b / 1048576.0)
        }) { v ->
            dropdown(v, listOf("Clean up now", "Delete all previews")) { i ->
                Thread { if (i == 0) Cleanup.sweep(this) else Cleanup.clearAllPreviews(this); runOnUiThread { refreshAll() } }.start()
            }
        }

            }
            "Tools" -> {
        section("Tools")
        action("Run self-test", { "Tests every lens, RAW files, merges, speed and memory, then gives a report to share" }) {
            startActivity(Intent(this, SelfTestActivity::class.java)) }
        action("Error log", { Crash.history(this).size.let { if (it == 0) "No errors so far" else if (it == 1) "1 report" else "$it reports" } }) { startActivity(Intent(this, ErrorLogActivity::class.java)) }
        action("Camera capability report", { "What your phone lets apps do, per lens" }) { startActivity(Intent(this, ReportActivity::class.java)) }
        action("Reset all settings", { "Presets are kept" }) {
            themedDialog(this, "Reset all settings?", "Presets are kept.", ok = "Reset", danger = true) { prefs.resetAll(); refreshAll() }
        }            }
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        super.onActivityResult(req, res, data)
        val uri = data?.data
        if (req == 20 && res == RESULT_OK && uri != null) {
            pill("Reading the LUT…")
            Thread {
                val r = runCatching { CubeLut.open(this, uri) }
                fun keep(l: CubeLut, input: Int) = Thread { val e = runCatching { CubeLut.save(this, CubeLut.forInput(l, input)) }.exceptionOrNull()
                    runOnUiThread { if (e == null) { pill("Added “${l.name}”"); if (!isFinishing) rebuild() } else pill("Couldn't add this LUT: ${e.message}") } }.start()
                runOnUiThread { val l = r.getOrNull()
                    if (l == null) { pill("Couldn't add this LUT: ${r.exceptionOrNull()?.message}", long = true); return@runOnUiThread }
                    val guess = CubeLut.looksLog(l.name)
                    if (guess == null) keep(l, 0) else if (!isFinishing) {
                        // Made for flat film footage, by its name: ask, because it would look far too hard on a normal photo.
                        var pick = guess; val box = RadioGroup(this).apply { CubeLut.INPUTS.forEachIndexed { i, t -> addView(RadioButton(this@SettingsActivity).apply { id = i + 1; text = t; textSize = 15f; setTextColor(Color.WHITE); buttonTintList = ColorStateList.valueOf(ACCENT); minHeight = dp(42f).toInt() }) }
                            check(guess + 1); setOnCheckedChangeListener { _, id -> pick = id - 1 } }
                        themedDialog(this, "Which footage is it made for?", "Cinema LUTs often expect flat log footage. The photo is converted to it first.", content = box, ok = "Add") { keep(l, pick) } }
                }
            }.start()
        }
        if (req == 10 && res == RESULT_OK && uri != null) {
            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            prefs.treeUri = uri.toString()
            refreshAll()
        }
    }
}
