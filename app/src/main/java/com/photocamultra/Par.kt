package com.photocamultra

import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/**
 * Splits pixel work over all processor cores.
 *
 * `Par.rows(height) { from, to -> … }` runs the block for slices of rows and returns when every row is done.
 * The calling thread works too and never waits for a helper that hasn't started, so calls may be nested or come from
 * several threads at once without locking up. Slices must not write to the same array elements.
 */
object Par {
    val cores = Runtime.getRuntime().availableProcessors().coerceIn(1, 8)
    private val pool = Executors.newFixedThreadPool(cores) { r -> Thread(r, "photocam-par").apply { isDaemon = true } }

    /** Splits [count] rows over all processor cores and waits until they are done. Small jobs stay on the calling thread. */
    fun rows(count: Int, minRows: Int = 8, f: (Int, Int) -> Unit) {
        if (count <= 0) return
        val step = maxOf(minRows, (count + cores * 4 - 1) / (cores * 4))
        val slices = (count + step - 1) / step
        if (slices == 1 || cores == 1) { f(0, count); return }
        val next = AtomicInteger(0); val left = CountDownLatch(slices); val fail = AtomicReference<Throwable>()
        val work = Runnable {
            while (true) {
                val i = next.getAndIncrement(); if (i >= slices) break
                try { if (fail.get() == null) f(i * step, minOf(count, (i + 1) * step)) }
                catch (t: Throwable) { fail.compareAndSet(null, t) }
                finally { left.countDown() }
            }
        }
        repeat(minOf(cores, slices) - 1) { pool.execute(work) }
        work.run(); left.await()
        fail.get()?.let { throw it }
    }
}
