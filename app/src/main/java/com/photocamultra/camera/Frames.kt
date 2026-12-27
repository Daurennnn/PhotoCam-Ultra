package com.photocamultra

import android.media.Image
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentLinkedQueue

/** RAW pixels in some memory: a camera Image, or a copy of one. [free] gives the memory back; call it exactly once. */
class RawPx(val w: Int, val h: Int, val stride: Int, val buf: ByteBuffer, private val release: () -> Unit) {
    /** Memory goes back to the pool. */
    fun free() = release()
    companion object { fun of(i: Image) = RawPx(i.width, i.height, i.planes[0].rowStride, i.planes[0].buffer) { i.close() } }
}

/**
 * Frame buffers in shared memory: outside the app's own (Java) heap, which is limited to a few hundred MB, and reused
 * from frame to frame. Used by merges and by bursts, which shoot faster than files can be written.
 */
class FramePool(@Volatile var max: Int) {
    /** One piece of shared memory for a frame. */
    class Slot(val mem: android.os.SharedMemory?, val buf: ByteBuffer)
    private val free = ConcurrentLinkedQueue<Slot>()
    private val all = ArrayList<Slot>()
    @Volatile private var closed = false
    val used: Int get() = synchronized(all) { all.size } - free.size

    /** A buffer for [need] bytes, or null when none can be had right now. */
    fun poll(need: Int): Slot? {
        free.poll()?.let { if (it.buf.capacity() >= need) return it }
        synchronized(all) {
            if (closed || all.size >= max) return null
            return try { val sm = android.os.SharedMemory.create("photocam-frame", need); Slot(sm, sm.mapReadWrite()).also { all.add(it) } }
                catch (t: Throwable) { max = all.size; null }                       // the phone has no more to give
        }
    }
    /** Hands a slot back for the next frame. */
    fun give(s: Slot) { if (!closed) free.offer(s) }
    /** Gives everything back. */
    fun close() { synchronized(all) { closed = true; free.clear()
        for (s in all) runCatching { s.mem?.let { android.os.SharedMemory.unmap(s.buf); it.close() } }; all.clear() } }

    companion object {
        /** Copies a frame without gaps between its rows. */
        fun copy(p: RawPx, dst: ByteBuffer) {
            val row = p.w * 2; val need = row * p.h; val src = p.buf.duplicate()
            dst.clear(); dst.order(ByteOrder.LITTLE_ENDIAN)
            if (p.stride == row) { src.position(0); src.limit(minOf(src.capacity(), need)); dst.put(src) }
            else for (y in 0 until p.h) { src.limit(minOf(src.capacity(), y * p.stride + row)); src.position(y * p.stride); dst.put(src) }
            dst.flip()
        }
        /** How many frames of this size may wait in memory: 40 % of what is free now, at most 3 GB. */
        fun budget(ctx: android.content.Context, frameBytes: Long): Int = runCatching {
            val mi = android.app.ActivityManager.MemoryInfo(); ctx.getSystemService(android.app.ActivityManager::class.java).getMemoryInfo(mi)
            (minOf((mi.availMem - mi.threshold).coerceAtLeast(0) * 4 / 10, 3_000_000_000L) / frameBytes).toInt().coerceIn(4, 120) }.getOrDefault(4)
    }
}
