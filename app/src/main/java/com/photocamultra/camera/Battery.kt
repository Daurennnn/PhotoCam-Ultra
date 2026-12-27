package com.photocamultra

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Battery estimate for long captures. Learns this phone's real current draw while the camera runs
 * (preview vs. shooting) and turns a planned duration into "78% → ~71%".
 */
object Battery {
    var pct = -1; private set
    var charging = false; private set
    private var capUah = 5_000_000.0           // learnt from the charge counter; S25 Ultra is 5000 mAh
    // Average draw in µA. Starting guesses for a camera app on this class of phone.
    private var idleUa = 550_000.0
    private var busyUa = 1_000_000.0
    private var idleN = 0; private var busyN = 0

    /** Reads level and charging state; while [busy], learns how much shooting costs. */
    fun sample(ctx: Context, busy: Boolean) {
        val i = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return
        val l = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1); val s = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        pct = if (l >= 0) l * 100 / s else -1
        charging = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
        val bm = ctx.getSystemService(BatteryManager::class.java) ?: return
        val cc = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER)
        if (cc > 0 && pct in 10..100) capUah = (cc / (pct / 100.0)).coerceIn(2_000_000.0, 8_000_000.0)
        if (charging) return
        var cur = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW).toDouble()
        if (cur == 0.0 || cur == Int.MIN_VALUE.toDouble()) return
        cur = abs(cur)
        if (cur < 10_000) cur *= 1000            // some phones report mA instead of µA
        if (cur !in 50_000.0..6_000_000.0) return
        if (busy) { busyUa = if (busyN == 0) cur else busyUa * 0.8 + cur * 0.2; busyN++ }
        else { idleUa = if (idleN == 0) cur else idleUa * 0.8 + cur * 0.2; idleN++ }
        if (busyN == 0 && idleN > 0) busyUa = maxOf(busyUa, idleUa * 1.8)
    }

    /** Percent used over [sec]: shooting = burst+merge, otherwise preview (sleep = dark screen, lighter). */
    fun use(sec: Double, shooting: Boolean, sleep: Boolean = false): Double {
        val ua = if (shooting) busyUa else if (sleep) idleUa * 0.7 else idleUa
        return ua * sec / 3600.0 / capUah * 100.0
    }

    /** "78% → ~71%", or a warning when it won't last. */
    fun note(usedPct: Double): String {
        if (pct < 0) return ""
        if (charging) return "charging"
        val left = pct - usedPct
        if (left < 2) return "battery low – needs ~${usedPct.roundToInt()}%, have $pct%"
        return "$pct% → ~${left.roundToInt().coerceAtLeast(0)}%"
    }
}
