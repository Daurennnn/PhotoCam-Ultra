package com.photocamultra

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.widget.*
import java.io.File

/**
 * Errors: a report is written and shown at once (CrashActivity runs in its own small process, so it works even when the
 * app itself is gone). An error on a background thread doesn't end the app: the camera pauses behind the report and
 * starts again when the report is closed. Only an error on the screen's own thread has to restart the app.
 */
object Crash {
    @Volatile private var app: Context? = null
    private val times = ArrayDeque<Long>()
    /** The newest report. */
    fun file(ctx: Context) = File(ctx.filesDir, "last_crash.txt")

    /** Shown wherever the app ran out of the memory Android gives it. */
    const val RAM = "RAM limit exceeded"
    /** Memory held back, so there is still room to write the report when the rest is full. */
    @Volatile private var reserve: ByteArray? = null
    /** Whether [e], or what caused it, is a full memory. */
    fun outOfMemory(e: Throwable?) = generateSequence(e) { it.cause }.take(8).any { it is OutOfMemoryError }
    /** How full the app's memory is, for the report. */
    private fun memory() = Runtime.getRuntime().let { "Memory: ${(it.totalMemory() - it.freeMemory()) shr 20} of ${it.maxMemory() shr 20} MB" }

    /** Catches errors on every thread from now on. */
    fun install(ctx: Context) {
        app = ctx.applicationContext
        if (reserve == null) reserve = runCatching { ByteArray(4 shl 20) }.getOrNull()
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        if (prev is Handler) return
        Thread.setDefaultUncaughtExceptionHandler(Handler(prev))
    }

    // ---- history: Settings, Error log ----
    /** Folder of all reports. */
    fun dir(ctx: Context) = File(ctx.filesDir, "errors").apply { mkdirs() }
    /** Newest first. The file name is the time in milliseconds. */
    fun history(ctx: Context): List<File> = dir(ctx).listFiles()?.filter { it.name.endsWith(".txt") }?.sortedByDescending { it.name } ?: emptyList()
    /** Adds a report to the log and drops the oldest beyond 50. */
    private fun keep(ctx: Context, text: String) = runCatching { File(dir(ctx), "${System.currentTimeMillis()}.txt").writeText(text.take(20_000)); history(ctx).drop(50).forEach { it.delete() } }
    /** A problem the app has dealt with itself (a photo that couldn't be saved …): only written to the log. */
    fun note(what: String, e: Throwable) {
        android.util.Log.e("PhotoCam", what, e); val ctx = app ?: return
        if (outOfMemory(e)) android.os.Handler(android.os.Looper.getMainLooper()).post { runCatching { Toast.makeText(ctx, RAM, Toast.LENGTH_LONG).show() } }
        val v = runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull()
        keep(ctx, "PhotoCam Ultra $v · ${Build.MODEL} · Android ${Build.VERSION.RELEASE}\nHandled: $what\n${memory()}\n\n" + e.stackTraceToString())
    }

    /** Writes the report and opens it. False when errors come too fast to go on. */
    fun report(t: Thread, e: Throwable): Boolean {
        android.util.Log.e("PhotoCam", "error on ${t.name}", e)
        val ctx = app ?: return false
        val mem = runCatching { memory() }.getOrDefault("")
        if (outOfMemory(e)) reserve = null
        runCatching {
            val v = ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName
            val text = "PhotoCam Ultra $v · ${Build.MODEL} · Android ${Build.VERSION.RELEASE}\nThread: ${t.name}\n$mem\n\n" + e.stackTraceToString()
            file(ctx).writeText(text); keep(ctx, text)
        }
        val now = System.currentTimeMillis()
        synchronized(times) { times.addLast(now); while (times.isNotEmpty() && now - times.first() > 20_000) times.removeFirst(); if (times.size > 4) return false }
        return runCatching { ctx.startActivity(Intent(ctx, CrashActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) }.isSuccess
    }

    /** A thread with a message queue that goes on after an error in one of its messages. */
    fun thread(name: String): android.os.HandlerThread {
        val t = android.os.HandlerThread(name).apply { start() }
        android.os.Handler(t.looper).post { while (true) { try { android.os.Looper.loop(); break } catch (e: Throwable) { if (!report(Thread.currentThread(), e)) throw e } } }
        return t
    }

    /** Takes over when a thread dies: writes the report, then shows it from a process of its own. */
    private class Handler(val prev: Thread.UncaughtExceptionHandler?) : Thread.UncaughtExceptionHandler {
        override fun uncaughtException(t: Thread, e: Throwable) {
            val shown = report(t, e)
            if (t !== android.os.Looper.getMainLooper().thread && shown) return          // the thread ends, the app stays
            if (shown) { android.os.Process.killProcess(android.os.Process.myPid()); System.exit(10) } else prev?.uncaughtException(t, e)
        }
    }
}

/** Shows the error with buttons to go back, copy and share. */
class CrashActivity : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Theme.load(this)
        val f = Crash.file(this)
        val text = runCatching { f.readText() }.getOrDefault("(no details)")
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Tok.PANEL); setPadding(dp(16f).toInt(), dp(24f).toInt(), dp(16f).toInt(), dp(16f).toInt()) }
        val ram = "java.lang.OutOfMemoryError" in text
        root.addView(TextView(this).apply { setText(if (ram) Crash.RAM else "Something went wrong"); textSize = 22f; setTextColor(Color.WHITE) })
        root.addView(TextView(this).apply { setText((if (ram) "PhotoCam used up all the memory Android allows one app and had to stop. Let a merge finish before the next one, or use fewer frames or a lower resolution. " else "") + "Photos already saved are safe. To get this fixed, copy or share the report and put it into an issue at github.com/Daurennnn/PhotoCam-Ultra. It holds no photos and no location."); textSize = Tok.LABEL; setTextColor(Tok.FAINT); setPadding(0, dp(6f).toInt(), 0, dp(12f).toInt()) })
        val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun btn(t: String, f: () -> Unit) = uiButton(this, t, Variant.PRIMARY) { f() }
        bar.addView(btn("Share") { startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "Send crash report")) },
            LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(6f).toInt() })
        bar.addView(btn("Copy") { getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("crash", text)); pill("Copied") },
            LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(6f).toInt(); rightMargin = dp(6f).toInt() })
        bar.addView(btn("Back to camera") { back() },
            LinearLayout.LayoutParams(0, -2, 1.3f).apply { leftMargin = dp(6f).toInt() })
        root.addView(bar)
        root.addView(ScrollView(this).apply { addView(TextView(this@CrashActivity).apply {
            setText(text); textSize = 11f; setTextColor(0xFFDDDDDD.toInt()); typeface = Typeface.MONOSPACE; setTextIsSelectable(true); setPadding(0, dp(14f).toInt(), 0, 0) }) },
            LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
    }
    /** Returns to the camera. */
    private fun back() { Crash.file(this).delete(); startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)); finish() }
    @Deprecated("Deprecated in Java") override fun onBackPressed() = back()
}


/** All error reports so far; tap one to read, share or delete it. */
class ErrorLogActivity : Activity() {
    private var open: File? = null
    override fun onCreate(b: Bundle?) { super.onCreate(b); Theme.load(this); show() }
    /** Date and time of a report. */
    private fun name(f: File) = java.text.SimpleDateFormat("d MMM yyyy, HH:mm:ss", java.util.Locale.US).format(java.util.Date(f.name.removeSuffix(".txt").toLongOrNull() ?: 0L))
    /** A text for this screen. */
    private fun text(t: String, size: Float, color: Int) = TextView(this).apply { text = t; textSize = size; setTextColor(color) }
    /** A box for this screen. */
    private fun card() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; val p = dp(14f).toInt(); setPadding(p, p, p, p); background = android.graphics.drawable.GradientDrawable().apply { setColor(Theme.surface); cornerRadius = Theme.r(dp(14f)) } }
    /** A button for this screen. */
    private fun button(t: String, f: () -> Unit) = uiButton(this, t, Variant.PRIMARY) { f() }
    /** Sends the report. */
    private fun share(t: String) = startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, t), "Send error report"))

    /** Fills the list. */
    private fun show() {
        val f = open; val list = Crash.history(this)
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; val p = dp(14f).toInt(); setPadding(p, dp(6f).toInt(), p, dp(40f).toInt()) }
        fun add(v: android.view.View) = col.addView(v, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8f).toInt() })
        if (f != null) {
            val t = runCatching { f.readText() }.getOrDefault("(can't be read)")
            val bar = LinearLayout(this); listOf(button("Share") { share(t) }, button("Copy") { getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("error", t)); pill("Copied") }, button("Delete") { f.delete(); open = null; show() })
                .forEachIndexed { i, v -> bar.addView(v, LinearLayout.LayoutParams(0, -2, 1f).apply { if (i > 0) leftMargin = dp(8f).toInt() }) }
            add(bar); add(text(t, 11f, 0xFFDDDDDD.toInt()).apply { typeface = Typeface.MONOSPACE; setTextIsSelectable(true) })
        } else {
            if (list.isEmpty()) add(text("No errors so far.", 15f, 0xFF9E9E9E.toInt()))
            for (x in list) { val lines = runCatching { x.readLines() }.getOrDefault(emptyList())
                add(card().apply { look(Variant.CARD); setOnClickListener { open = x; show() }
                    addView(text(name(x), 15f, Color.WHITE)); addView(text(lines.drop(1).firstOrNull { it.isNotBlank() && !it.startsWith("Thread:") } ?: "", 12.5f, 0xFFB0B0B0.toInt()).apply { maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END; setPadding(0, dp(3f).toInt(), 0, 0) })
                    addView(text(lines.firstOrNull()?.substringBefore(" · ") ?: "", 11.5f, 0xFF7E7E7E.toInt()).apply { setPadding(0, dp(2f).toInt(), 0, 0) }) }) }
            if (list.isNotEmpty()) { add(button("Share all") { share(list.joinToString("\n\n==========\n\n") { name(it) + "\n" + runCatching { it.readText() }.getOrDefault("") }.take(90_000)) })
                add(text("Delete all", 14.5f, Tok.DANGER).apply { gravity = Gravity.CENTER; setPadding(0, dp(12f).toInt(), 0, dp(12f).toInt()); setOnClickListener { themedDialog(this@ErrorLogActivity, "Delete all reports?", ok = "Delete", danger = true) { list.forEach { it.delete() }; show() } } }) }
        }
        setContentView(LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Tok.PANEL)
            addView(screenHeader(if (f != null) name(f) else "Error log", if (f != null) null else "The last 50 problems, newest first. Reports stay on this phone unless you share them.")); addView(ScrollView(context).apply { addView(col) }, LinearLayout.LayoutParams(-1, 0, 1f)) })
    }
    @Deprecated("Deprecated in Java") override fun onBackPressed() { if (open != null) { open = null; show() } else @Suppress("DEPRECATION") super.onBackPressed() }
}
