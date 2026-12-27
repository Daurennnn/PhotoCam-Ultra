package com.photocamultra

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.*
import java.util.Locale
import kotlin.math.PI
import kotlin.math.sin

/**
 * Sony infrared remote signal made from audio. Two IR LEDs wired the opposite way round between the
 * left and right channels of a headphone plug each light on one half of a 20 kHz wave, giving the
 * 40 kHz carrier the camera expects.
 */
object SonyIr {
    const val SHUTTER = 0xB4B8F      // "shutter" on Sony Alpha / NEX remotes (RMT-DSLR1), 20-bit SIRC
    const val SHUTTER_2S = 0xECB8F   // "2 sec" button
    private const val SR = 48000
    private const val CARRIER = 20000.0

    /** 16-bit stereo PCM: the code sent [repeats] times in 45 ms frames, as a real remote does. */
    fun pcm(code: Int, repeats: Int = 3): ShortArray {
        val marks = ArrayList<Pair<Int, Boolean>>()            // (microseconds, carrier on?)
        for (r in 0 until repeats) {
            var frame = 0
            fun add(us: Int, on: Boolean) { marks.add(us to on); frame += us }
            add(2400, true); add(600, false)                   // header
            for (bit in 19 downTo 0) { add(if ((code shr bit) and 1 == 1) 1200 else 600, true); add(600, false) }
            add((45000 - frame).coerceAtLeast(600), false)     // pad to 45 ms
        }
        val total = (marks.sumOf { it.first.toLong() } * SR / 1_000_000L).toInt() + SR / 50
        val out = ShortArray(total * 2)
        var n = 0
        for ((us, on) in marks) {
            val len = (us.toLong() * SR / 1_000_000L).toInt()
            for (i in 0 until len) {
                val v = if (on) (sin(2 * PI * CARRIER * (n + i) / SR) * 32767).toInt() else 0
                out[2 * (n + i)] = v.toShort()              // left
                out[2 * (n + i) + 1] = (-v).toShort()       // right, inverted: drives the second LED
            }
            n += len
        }
        return out
    }

    /** Plays an infrared code as sound, for an LED in the headphone socket. */
    fun play(code: Int) {
        val data = pcm(code)
        val track = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setAudioFormat(AudioFormat.Builder().setSampleRate(SR).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build())
            .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(data.size * 2).build()
        track.write(data, 0, data.size)
        track.play()
        Handler(Looper.getMainLooper()).postDelayed({ runCatching { track.stop(); track.release() } }, data.size / 2 * 1000L / SR + 200)
    }
}

/** Timer for an old Sony camera, released through an infrared LED on the headphone output. Separate from the phone's own camera. */
class NexActivity : Activity() {
    private val main = Handler(Looper.getMainLooper())
    private lateinit var sp: android.content.SharedPreferences
    private lateinit var status: TextView
    private lateinit var outputInfo: TextView
    private lateinit var progress: ProgressBar
    private lateinit var startBtn: TextView
    private lateinit var sleepView: SleepView
    private var running = false
    private var startAt = 0L
    private var fired = 0
    private var total = 0
    private var savedVolume = -1

    private var interval: Int get() = sp.getInt("nexInt", 5); set(v) = sp.edit().putInt("nexInt", v).apply()
    private var durationMin: Int get() = sp.getInt("nexDur", 30); set(v) = sp.edit().putInt("nexDur", v).apply()
    private var delaySec: Int get() = sp.getInt("nexDelay", 5); set(v) = sp.edit().putInt("nexDelay", v).apply()
    private var use2s: Boolean get() = sp.getBoolean("nex2s", false); set(v) = sp.edit().putBoolean("nex2s", v).apply()
    private var sleepAfter: Int get() = sp.getInt("nexSleep", 15); set(v) = sp.edit().putInt("nexSleep", v).apply()

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Theme.load(this)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        volumeControlStream = AudioManager.STREAM_MUSIC
        sp = getSharedPreferences("nex", Context.MODE_PRIVATE)
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16f).toInt(), 0, dp(16f).toInt(), dp(30f).toInt()) }
        list.addView(screenHeader("NEX-5N timelapse", "Infrared remote through a USB-C headphone adapter"),
            LinearLayout.LayoutParams(-1, -2).apply { leftMargin = -dp(16f).toInt() })

        outputInfo = TextView(this).apply { textSize = 13f; setPadding(0, dp(12f).toInt(), 0, 0) }
        list.addView(outputInfo)

        fun card(): LinearLayout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply { setColor(0xFF181818.toInt()); cornerRadius = Theme.r(dp(16f)) }
            setPadding(dp(14f).toInt(), dp(8f).toInt(), dp(14f).toInt(), dp(8f).toInt()) }
        fun chipRow(c: LinearLayout, title: String, values: List<Int>, names: List<String>, get: () -> Int, set: (Int) -> Unit) {
            val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(8f).toInt(), 0, dp(8f).toInt()) }
            r.addView(TextView(this).apply { text = title; textSize = 15f; setTextColor(Color.WHITE) }, LinearLayout.LayoutParams(0, -2, 1f))
            val chip = TextView(this).apply { textSize = 14f; setTextColor(Theme.accent); background = GradientDrawable().apply { setColor(0xFF262212.toInt()); cornerRadius = Theme.r(dp(12f)) }
                setPadding(dp(12f).toInt(), dp(6f).toInt(), dp(12f).toInt(), dp(6f).toInt()) }
            fun refresh() { chip.text = names.getOrElse(values.indexOf(get())) { get().toString() } + "  ▾"; updateSummary() }
            chip.setOnClickListener { dropdown(chip, names, values.indexOf(get())) { set(values[it]); refresh() } }
            refresh(); r.addView(chip); c.addView(r)
        }

        list.addView(TextView(this).apply { text = "TIMELAPSE"; textSize = 11.5f; setTextColor(Theme.accent); setPadding(dp(4f).toInt(), dp(18f).toInt(), 0, dp(6f).toInt()) })
        val c1 = card()
        val iv = listOf(2, 3, 4, 5, 8, 10, 15, 20, 30, 45, 60, 90, 120, 300, 600)
        chipRow(c1, "Every", iv, iv.map { if (it < 60) "$it s" else "${it / 60} min" }, { interval }) { interval = it }
        val du = listOf(5, 10, 15, 30, 45, 60, 90, 120, 180, 240, 360, 480, 0)
        chipRow(c1, "For", du, du.map { if (it == 0) "until stopped" else if (it < 60) "$it min" else "${it / 60} h${if (it % 60 != 0) " ${it % 60} min" else ""}" }, { durationMin }) { durationMin = it }
        val dl = listOf(0, 3, 5, 10, 30, 60)
        chipRow(c1, "Start after", dl, dl.map { if (it == 0) "now" else "$it s" }, { delaySec }) { delaySec = it }
        chipRow(c1, "Signal", listOf(0, 1), listOf("Shutter", "2-sec delay"), { if (use2s) 1 else 0 }) { use2s = it == 1 }
        val sl = listOf(0, 10, 15, 30, 60)
        chipRow(c1, "Sleep screen", sl, sl.map { if (it == 0) "never" else "after $it s" }, { sleepAfter }) { sleepAfter = it }
        list.addView(c1)

        status = TextView(this).apply { textSize = 14f; setTextColor(Color.WHITE); setPadding(dp(4f).toInt(), dp(14f).toInt(), 0, dp(6f).toInt()) }
        list.addView(status)
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 1000; progressTintList = android.content.res.ColorStateList.valueOf(Theme.accent) }
        list.addView(progress)

        val btns = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(12f).toInt(), 0, 0) }
        fun btn(t: String, primary: Boolean, f: () -> Unit) = TextView(this).apply {
            text = t; textSize = 15f; gravity = Gravity.CENTER; typeface = Typeface.DEFAULT_BOLD
            setTextColor(if (primary) 0xFF111111.toInt() else Color.WHITE)
            background = GradientDrawable().apply { setColor(if (primary) Theme.accent else 0xFF2A2A2A.toInt()); cornerRadius = Theme.r(dp(14f)) }
            setPadding(0, dp(14f).toInt(), 0, dp(14f).toInt()); setOnClickListener { f() }; squishy()
        }
        btns.addView(btn("Test shot", false) { fire(); toast("Signal sent – did the camera take a picture?") }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(8f).toInt() })
        startBtn = btn("Start", true) { if (running) stop("Stopped") else start() }
        btns.addView(startBtn, LinearLayout.LayoutParams(0, -2, 1.4f))
        list.addView(btns)

        list.addView(TextView(this).apply { text = "HOW TO SET UP"; textSize = 11.5f; setTextColor(Theme.accent); setPadding(dp(4f).toInt(), dp(22f).toInt(), 0, dp(6f).toInt()) })
        list.addView(card().apply { addView(TextView(this@NexActivity).apply {
            textSize = 13.5f; setTextColor(0xFFDDDDDD.toInt()); setLineSpacing(0f, 1.25f)
            text = """
                The IR plug (about $5):
                • 2 infrared LEDs, 940 nm, 5 mm
                • a 3.5 mm stereo (TRS) plug or an old headphone cable
                • a USB-C to 3.5 mm headphone adapter (Samsung's own works best)

                Wiring: connect both LEDs between Left (tip) and Right (ring), the opposite way round to each other: LED 1 long leg to Left, LED 2 long leg to Right. Leave the sleeve (ground) unconnected.

                Camera: Drive mode → Remote Cdr. Set Power Save to 30 min. Use manual focus so it doesn't hunt between shots.

                Phone: plug the adapter in, point the LEDs at the round sensor on the front of the camera, within about 1 m. Press Test shot. Media volume is turned up to maximum while this screen is open.

                If Test shot does nothing: try the other adapter, check that the volume reached maximum, and bring the LEDs closer.
            """.trimIndent()
        }) })

        val scroll = ScrollView(this).apply { setBackgroundColor(0xFF0B0B0B.toInt()); addView(list) }
        val root = FrameLayout(this)
        root.addView(scroll)
        sleepView = SleepView(this).apply { visibility = View.GONE; onWake = { wake(); armSleep() } }
        root.addView(sleepView, ViewGroup.LayoutParams(-1, -1))
        setContentView(root)
        updateSummary()
    }

    override fun onResume() {
        super.onResume()
        val am = getSystemService(AudioManager::class.java)
        if (savedVolume < 0) savedVolume = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        runCatching { am.setStreamVolume(AudioManager.STREAM_MUSIC, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC), 0) }
        val outs = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        val plug = outs.firstOrNull { it.type in setOf(AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET) }
        outputInfo.text = if (plug != null) "✓ Headphone adapter connected: ${plug.productName}" else "⚠ No headphone adapter found – the signal would play from the speaker"
        outputInfo.setTextColor(if (plug != null) 0xFF66BB6A.toInt() else 0xFFFFB74D.toInt())
        val vol = am.getStreamVolume(AudioManager.STREAM_MUSIC); val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        if (vol < max) outputInfo.append("\n⚠ Media volume is at $vol / $max – raise it to maximum (the phone may ask you to confirm)")
    }

    override fun onPause() {
        super.onPause()
        if (!running && savedVolume >= 0) {
            runCatching { getSystemService(AudioManager::class.java).setStreamVolume(AudioManager.STREAM_MUSIC, savedVolume, 0) }
            savedVolume = -1
        }
    }

    override fun onDestroy() { super.onDestroy(); main.removeCallbacksAndMessages(null) }

    private fun toast(s: String) = pill(s)

    /** Sends the infrared code of the Sony remote. */
    private fun fire() = runCatching { SonyIr.play(if (use2s) SonyIr.SHUTTER_2S else SonyIr.SHUTTER) }.onFailure { toast("Audio error: ${it.message}") }

    private fun updateSummary() {
        if (!::status.isInitialized || running) return
        val shots = if (durationMin == 0) "until stopped" else "${durationMin * 60 / interval + 1} shots"
        val video = if (durationMin == 0) "" else String.format(Locale.US, " → %.1f s of video at 25 fps", (durationMin * 60 / interval + 1) / 25.0)
        status.text = "Every ${if (interval < 60) "$interval s" else "${interval / 60} min"} · $shots$video"
        progress.progress = 0
    }

    private fun fmt(ms: Long): String { val t = ms / 1000; return if (t >= 3600) String.format(Locale.US, "%d:%02d:%02d", t / 3600, t / 60 % 60, t % 60) else String.format(Locale.US, "%d:%02d", t / 60, t % 60) }

    private fun start() {
        running = true; fired = 0
        total = if (durationMin == 0) Int.MAX_VALUE else durationMin * 60 / interval + 1
        startAt = SystemClock.elapsedRealtime() + delaySec * 1000L
        startBtn.text = "Stop"
        main.post(tick); armSleep()
    }

    private fun stop(msg: String) {
        running = false; main.removeCallbacks(tick); main.removeCallbacks(sleepRunnable); wake()
        startBtn.text = "Start"; status.text = "$msg · $fired shots"
    }

    /** Fires on schedule from the start time, so timing never drifts. */
    private val tick: Runnable = object : Runnable { override fun run() {
        if (!running) return
        val now = SystemClock.elapsedRealtime()
        val nextAt = startAt + fired.toLong() * interval * 1000L
        if (now >= nextAt) {
            fire(); fired++
            if (fired >= total) { stop("Finished"); return }
        }
        val next = startAt + fired.toLong() * interval * 1000L
        val sb = StringBuilder()
        if (now < startAt) sb.append("Starting in ${(startAt - now + 999) / 1000} s")
        else {
            sb.append("Shot $fired${if (total != Int.MAX_VALUE) " / $total" else ""} · next in ${((next - now).coerceAtLeast(0) + 999) / 1000} s")
            if (total != Int.MAX_VALUE) {
                val end = startAt + (total - 1).toLong() * interval * 1000L
                sb.append(" · ${fmt(end - now)} left")
                progress.progress = (1000L * fired / total).toInt()
            } else sb.append(" · ${fmt(now - startAt)} elapsed")
        }
        status.text = sb.toString()
        if (sleeping) sleepView.text = sb.toString().replace(" · ", "\n")
        main.postDelayed(this, 100)
    } }

    // ---- sleep screen ----
    private var sleeping = false
    private val sleepRunnable = Runnable { if (running) sleep() }
    private fun armSleep() { main.removeCallbacks(sleepRunnable); if (running && sleepAfter > 0 && !sleeping) main.postDelayed(sleepRunnable, sleepAfter * 1000L) }
    private fun sleep() {
        sleeping = true; sleepView.reset(); sleepView.visibility = View.VISIBLE
        window.attributes = window.attributes.apply { screenBrightness = 0.01f }
    }
    private fun wake() {
        if (!sleeping) return
        sleeping = false; sleepView.visibility = View.GONE
        window.attributes = window.attributes.apply { screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE }
    }
    override fun dispatchTouchEvent(e: android.view.MotionEvent): Boolean {
        if (!sleeping && running && e.actionMasked == android.view.MotionEvent.ACTION_DOWN) armSleep()
        return super.dispatchTouchEvent(e)
    }
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() { if (sleeping) return; if (running) { toast("Stop the timelapse first"); return }; @Suppress("DEPRECATION") super.onBackPressed() }
}
