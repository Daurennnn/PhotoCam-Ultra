package com.photocamultra

import java.io.ByteArrayOutputStream

/**
 * Lossless JPEG (the kind DNG uses, "compression 7"): every pixel is kept exactly, files get about 30–50 % smaller.
 * decode() reads only what encode() writes. Two neighbouring Bayer columns are stored as two components, so each pixel is predicted
 * from the nearest one of its own colour; the differences are Huffman coded with a table made for each tile.
 */
object LJpeg {
    /** [px] = w×h Bayer values (w even). */
    fun encode(px: ShortArray, w: Int, h: Int): ByteArray {
        // Differences to the left neighbour of the same colour; first column to the pixel two rows' predictor (= above).
        val n = w * h; val diff = IntArray(n); val freq = IntArray(18)
        for (y in 0 until h) { val r = y * w
            for (x in 0 until w) { val v = px[r + x].toInt() and 0xFFFF
                val p = if (x >= 2) px[r + x - 2].toInt() and 0xFFFF else if (y > 0) px[r - w + x].toInt() and 0xFFFF else 32768
                val d = (v - p).toShort().toInt(); diff[r + x] = d; freq[bits(d)]++ } }
        val (len, order) = lengths(freq)
        val code = IntArray(17); val size = IntArray(17); var c = 0; var k = 0
        for (l in 1..16) { repeat(len[l]) { code[order[k]] = c; size[order[k]] = l; c++; k++ }; c = c shl 1 }
        var out = ByteArray(n + n / 2 + 1024); var o = 0
        fun b(v: Int) { out[o++] = v.toByte() }
        fun s(v: Int) { b(v shr 8); b(v) }
        s(0xFFD8)
        s(0xFFC4); s(3 + 16 + order.size); b(0); for (l in 1..16) b(len[l]); for (v in order) b(v)
        s(0xFFC3); s(14); b(16); s(h); s(w / 2); b(2); b(1); b(0x11); b(0); b(2); b(0x11); b(0)
        s(0xFFDA); s(10); b(2); b(1); b(0); b(2); b(0); b(1); b(0); b(0)          // predictor 1 (left)
        var acc = 0L; var nb = 0
        for (i in 0 until n) {
            if (o + 16 > out.size) out = out.copyOf(out.size * 3 / 2)
            val d = diff[i]; val t = bits(d)
            acc = (acc shl size[t]) or code[t].toLong(); nb += size[t]
            if (t in 1..15) { acc = (acc shl t) or ((if (d < 0) d - 1 else d) and ((1 shl t) - 1)).toLong(); nb += t }
            while (nb >= 8) { nb -= 8; val v = (acc shr nb).toInt() and 0xFF; out[o++] = v.toByte(); if (v == 0xFF) out[o++] = 0 }
        }
        if (nb > 0) { val v = ((acc shl (8 - nb)).toInt() or ((1 shl (8 - nb)) - 1)) and 0xFF; out[o++] = v.toByte(); if (v == 0xFF) out[o++] = 0 }
        if (o + 2 > out.size) out = out.copyOf(o + 2)
        s(0xFFD9)
        return out.copyOf(o)
    }
    /** The reverse of [encode]: one tile of [w] × [h] values into [px]. */
    fun decode(j: ByteArray, px: ShortArray, w: Int, h: Int) {
        fun u16(o: Int) = ((j[o].toInt() and 255) shl 8) or (j[o + 1].toInt() and 255)
        var o = 2; val look = ShortArray(1 shl 16)                       // next 16 bits → symbol · 32 + code length
        while (true) { val m = u16(o); val n = u16(o + 2)
            if (m == 0xFFC4) { var at = 0; var s = o + 4 + 17; for (l in 1..16) repeat(j[o + 4 + l].toInt() and 255) { val e = ((j[s++].toInt() shl 5) or l).toShort(); val c = 1 shl (16 - l); java.util.Arrays.fill(look, at, at + c, e); at += c } }
            o += 2 + n; if (m == 0xFFDA) break }
        var acc = 0L; var nb = 0
        for (y in 0 until h) { val r = y * w
            for (x in 0 until w) {
                while (nb <= 40) { val v = if (o < j.size) j[o++].toInt() and 255 else 0; if (v == 0xFF) { if (o < j.size && j[o].toInt() == 0) o++ else o = j.size }; acc = (acc shl 8) or v.toLong(); nb += 8 }
                val e = look[(acc shr (nb - 16)).toInt() and 0xFFFF].toInt(); nb -= e and 31; val t = e shr 5
                val d = if (t == 0) 0 else if (t == 16) 32768 else { nb -= t; val v = (acc shr nb).toInt() and ((1 shl t) - 1); if (v < (1 shl (t - 1))) v - (1 shl t) + 1 else v }
                val p = if (x >= 2) px[r + x - 2].toInt() else if (y > 0) px[r - w + x].toInt() else 32768
                px[r + x] = (p + d).toShort() } }
    }
    /** Number of bits of a difference: 0 → 0, ±1 → 1, … −32768 → 16. */
    private fun bits(d: Int) = 32 - Integer.numberOfLeadingZeros(if (d < 0) -d else d)

    /** Huffman code lengths, at most 16 bits, following the JPEG standard (annex K.2). Returns (count per length, symbols by length). */
    private fun lengths(freq0: IntArray): Pair<IntArray, IntArray> {
        val f = freq0.copyOf(18); f[17] = 1                        // reserves the all-ones code
        val size = IntArray(18); val other = IntArray(18) { -1 }
        while (true) {
            var c1 = -1; var c2 = -1
            for (i in 0..17) if (f[i] > 0 && (c1 < 0 || f[i] <= f[c1])) c1 = i
            for (i in 0..17) if (f[i] > 0 && i != c1 && (c2 < 0 || f[i] <= f[c2])) c2 = i
            if (c2 < 0) break
            f[c1] += f[c2]; f[c2] = 0
            var a = c1; size[a]++; while (other[a] >= 0) { a = other[a]; size[a]++ }
            other[a] = c2; a = c2; size[a]++; while (other[a] >= 0) { a = other[a]; size[a]++ }
        }
        val cnt = IntArray(33); for (i in 0..17) if (size[i] > 0) cnt[size[i]]++
        for (l in 32 downTo 17) while (cnt[l] > 0) { var j = l - 2; while (cnt[j] == 0) j--; cnt[l] -= 2; cnt[l - 1]++; cnt[j + 1] += 2; cnt[j]-- }
        var l = 16; while (cnt[l] == 0) l--; cnt[l]--
        val order = (0..16).filter { size[it] > 0 }.sortedBy { size[it] }.toIntArray()
        return cnt.copyOf(17) to order
    }
}
