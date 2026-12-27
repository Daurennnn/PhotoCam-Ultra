package com.photocamultra

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaActionSound
import android.media.SoundPool
import android.os.Handler
import android.os.Looper
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random

/**
 * Shutter sounds synthesised on the device (no recordings): an SLR-style two-curtain "ka-chunk",
 * with the first and second curtain split for long exposures, and a quiet leaf-shutter tick.
 */
object Sounds {
    const val MECHANICAL = 0; const val LEAF = 1; const val SYSTEM = 2; const val OFF = 3
    val NAMES = listOf("Mechanical SLR", "Leaf shutter (quiet)", "Phone default", "Off")

    private const val SR = 48000
    private var pool: SoundPool? = null
    private var full = 0; private var open = 0; private var close = 0; private var leaf = 0
    private val system = MediaActionSound()
    private val main = Handler(Looper.getMainLooper())

    /** Makes the sound files once and loads them. */
    fun init(ctx: Context) {
        if (pool != null) return
        system.load(MediaActionSound.SHUTTER_CLICK)
        val p = SoundPool.Builder().setMaxStreams(4).setAudioAttributes(
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build()
        val dir = File(ctx.cacheDir, "snd").apply { mkdirs() }
        fun file(name: String, gen: () -> FloatArray): String {
            val f = File(dir, "$name-v2.wav")
            if (!f.exists()) wav(f, gen())
            return f.path
        }
        open = p.load(file("open") { mix(0.0 to clack(1.0, 1), 0.012 to thunk(0.55, 120.0)) }, 1)
        close = p.load(file("close") { mix(0.0 to clack(0.85, 2), 0.030 to thunk(0.45, 140.0), 0.052 to clack(0.22, 3)) }, 1)
        full = p.load(file("full") {
            mix(0.0 to clack(1.0, 1), 0.012 to thunk(0.5, 120.0), 0.058 to clack(0.85, 2), 0.085 to thunk(0.4, 140.0), 0.11 to clack(0.2, 3))
        }, 1)
        leaf = p.load(file("leaf") { tick() }, 1)
        pool = p
    }

    /** Called when the exposure starts. For long mechanical exposures the closing curtain plays at the end. */
    /** Settings → Sound on/off (the chosen sound style is kept). */
    @JvmStatic var enabled = true

    fun shutter(style: Int, expNs: Long) {
        if (!enabled) return
        val p = pool
        when (style) {
            OFF -> {}
            SYSTEM -> runCatching { system.play(MediaActionSound.SHUTTER_CLICK) }
            LEAF -> p?.play(leaf, 1f, 1f, 1, 0, 1f)
            else -> if (p != null) {
                if (expNs >= 250_000_000L) {
                    p.play(open, 1f, 1f, 1, 0, 1f)
                    main.postDelayed({ p.play(close, 1f, 1f, 1, 0, 1f) }, expNs / 1_000_000)
                } else p.play(full, 1f, 1f, 1, 0, 1f)
            }
        }
    }

    // ---- synthesis ----

    /** A short noise burst: the shutter blades. */
    private fun clack(gain: Double, seed: Int): FloatArray {
        val n = (SR * 0.045).toInt(); val out = FloatArray(n); val rnd = Random(seed * 7919)
        var lp = 0.0; var prev = 0.0
        val f1 = 2900.0 + seed * 260; val f2 = 5100.0 + seed * 180; val fb = 210.0 + seed * 25
        for (i in 0 until n) {
            val t = i.toDouble() / SR
            val att = if (t < 0.0004) t / 0.0004 else 1.0
            val noise = rnd.nextDouble(-1.0, 1.0)
            lp += 0.35 * (noise - lp)
            val hp = lp - prev; prev = lp                     // brighten the noise a little
            val v = (0.9 * hp + 0.35 * lp) * exp(-t / 0.0035) +
                    0.32 * sin(2 * PI * f1 * t) * exp(-t / 0.0055) +
                    0.16 * sin(2 * PI * f2 * t) * exp(-t / 0.003) +
                    0.45 * sin(2 * PI * fb * t) * exp(-t / 0.012)
            out[i] = (v * att * gain).toFloat()
        }
        return out
    }

    /** A low, dying tone: the mirror. */
    private fun thunk(gain: Double, f: Double): FloatArray {
        val n = (SR * 0.05).toInt()
        return FloatArray(n) { i -> val t = i.toDouble() / SR
            ((sin(2 * PI * f * t) + 0.35 * sin(2 * PI * f * 2.7 * t)) * exp(-t / 0.011) * gain * (if (t < 0.001) t / 0.001 else 1.0)).toFloat() }
    }

    /** Tick of the self-timer. */
    private fun tick(): FloatArray {
        val n = (SR * 0.02).toInt(); val rnd = Random(99); var lp = 0.0
        return FloatArray(n) { i -> val t = i.toDouble() / SR
            lp += 0.5 * (rnd.nextDouble(-1.0, 1.0) - lp)
            ((lp * exp(-t / 0.0012) + 0.25 * sin(2 * PI * 4400 * t) * exp(-t / 0.002)) * 0.45).toFloat() }
    }

    /** Adds sounds together at different strengths. */
    private fun mix(vararg parts: Pair<Double, FloatArray>): FloatArray {
        val len = parts.maxOf { (SR * it.first).toInt() + it.second.size }
        val out = FloatArray(len)
        for ((at, s) in parts) { val o = (SR * at).toInt(); for (i in s.indices) out[o + i] += s[i] }
        val peak = max(1e-6f, out.maxOf { abs(it) })
        for (i in out.indices) out[i] = out[i] / peak * 0.9f
        return out
    }

    /** Writes samples as a WAV file. */
    private fun wav(f: File, s: FloatArray) {
        val data = ByteBuffer.allocate(s.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        s.forEach { data.putShort((it.coerceIn(-1f, 1f) * 32767).toInt().toShort()) }
        val h = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        h.put("RIFF".toByteArray()).putInt(36 + s.size * 2).put("WAVE".toByteArray())
        h.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(SR).putInt(SR * 2).putShort(2).putShort(16)
        h.put("data".toByteArray()).putInt(s.size * 2)
        FileOutputStream(f).use { it.write(h.array()); it.write(data.array()) }
    }
}
