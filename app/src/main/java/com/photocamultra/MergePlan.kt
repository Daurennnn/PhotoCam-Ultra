package com.photocamultra

import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Clean Merge exposures. The highlight and shadow exposures are picked by eye on the preview (EV against the meter,
 * in thirds); the merge shoots from one to the other. Shadows always stay above highlights.
 */
object MergePlan {
    const val LIMIT = 15            // ±5 EV
    const val GAP = 1               // shadows at least 1/3 EV above highlights
    const val AUTO = 99             // highlight exposure worked out from the preview

    /** Highlight exposures that can be chosen with this shadow exposure. */
    fun highlightRange(shadow: Int): List<Int> = (-LIMIT..(shadow - GAP).coerceIn(-LIMIT, LIMIT)).toList()
    /** Shadow exposures that can be chosen with this highlight exposure. */
    fun shadowRange(highlight: Int): List<Int> = ((highlight + GAP).coerceIn(-LIMIT, LIMIT)..LIMIT).toList()

    /**
     * (exposure ns, ISO) of every frame, the one nearest the metered exposure first (it is the reference).
     * Steps are at most 2 EV. A frame that would be too long (hand shake, or the lens limit) is shot several times at
     * the longest allowed time instead, which gathers the same light. [frames] 0 = as many as needed, at least 4.
     *
     * [isoMax] > 0 turns on "dual gain": those repeated frames use a higher ISO, up to [isoMax]. The sensor's own noise
     * counts less at high ISO, so shadows get cleaner; highlights burn out there, but come from the darker frames.
     * It is the same idea as a sensor reading every pixel with two gains, done with two kinds of frames.
     */
    fun frames(exp: Long, iso: Int, hi: Int, lo: Int, expMin: Long, expMax: Long, isoMin: Int, handheld: Boolean, frames: Int,
               stepEv: Int = 2, handNs: Long = HAND_NS, isoMax: Int = 0): List<Pair<Long, Int>> {
        val a = hi / 3.0; val b = max(lo, hi + GAP) / 3.0
        val k = ceil((b - a) / stepEv.coerceAtLeast(1) - 1e-6).toInt().coerceAtLeast(1)
        val base = exp.coerceIn(expMin, expMax)
        val cap = if (handheld) max(base, min(handNs, expMax)) else expMax
        val reps = LinkedHashMap<Pair<Long, Int>, Int>()
        val evs = (0..k).map { a + (b - a) * it / k }.sortedBy { kotlin.math.abs(it) }
        for (ev in evs) {
            val want = exp * 2.0.pow(ev)
            val key: Pair<Long, Int>; var n = 1
            if (want < expMin) key = expMin to (iso * want / expMin).roundToInt().coerceAtLeast(isoMin)
            else if (want > cap) { n = ceil(want / cap - 0.05).toInt().coerceIn(1, 32)
                key = cap to (if (isoMax > iso) min(isoMax.toDouble(), iso * min(want / cap, 8.0)).roundToInt() else iso) }
            else key = want.toLong() to iso
            reps[key] = max(reps[key] ?: 0, n)
        }
        val out = ArrayList<Pair<Long, Int>>(reps.keys)
        reps.forEach { (f, n) -> repeat(n - 1) { out.add(f) } }
        val total = if (frames > 0) max(frames, reps.size) else out.size.coerceIn(4, 64)
        val once = out.toList(); var i = 0
        while (out.size < total) out.add(once[i++ % once.size])
        return out.take(total)
    }
    private const val HAND_NS = 66_666_667L

    /** Exposure and ISO for the preview that show [product] (ns × ISO); stays at 30 fps when it can. */
    fun preview(product: Double, wantNs: Double, expMin: Long, isoMin: Int, isoMax: Int): Pair<Long, Int> {
        var e = min(wantNs, FAST).coerceAtLeast(expMin.toDouble())
        if (product / e > isoMax) e = min(product / isoMax, SLOW)
        if (product / e < isoMin) e = max(product / isoMin, expMin.toDouble())
        return e.toLong() to (product / e).roundToInt().coerceIn(isoMin, isoMax)
    }
    private const val FAST = 33_333_333.0
    private const val SLOW = 200_000_000.0
}
