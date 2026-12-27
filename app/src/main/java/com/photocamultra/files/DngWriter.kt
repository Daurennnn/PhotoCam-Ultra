package com.photocamultra

import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.params.ColorSpaceTransform
import android.media.Image
import android.os.Build
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToLong

/**
 * PhotoCam Ultra's DNG writer. Layout:
 *   IFD0  = small JPEG preview + whole-file tags (colour, orientation, make/model, XMP, GPS…)
 *   SubIFD = the untouched Bayer data (plain 16-bit, or losslessly packed in tiles, see LJpeg) with its levels, CFA,
 *            crop and lens-shading GainMap
 *   EXIF / GPS IFDs.
 * The preview lets Samsung Gallery and other apps show the RAW file.
 */
object DngWriter {
    /** What the file says about its pixels: levels, colour matrices, white balance, exposure, place, preview. */
    data class Params(
        val w: Int, val h: Int, val black: DoubleArray, val white: Long, val cfa: IntArray,
        val cm1: DoubleArray?, val cm2: DoubleArray?, val fm1: DoubleArray?, val fm2: DoubleArray?,
        val cal1: DoubleArray?, val cal2: DoubleArray?, val ill1: Int, val ill2: Int?, val neutral: List<Double>,
        val orientation: Int, val cropRatio: Float?, val zoom: Float, val lensEq: Float, val make: String, val model: String,
        val expS: Double?, val fNum: Double?, val iso: Int?, val focal: Double?, val gainMap: ByteArray?,
        val preview: ByteArray? = null, val previewW: Int = 0, val previewH: Int = 0,
        val artist: String? = null, val copyright: String? = null,
        /** latitude, longitude, altitude (m) */
        val gps: DoubleArray? = null,
        val baselineExposure: Double = 0.0,
        val noiseProfile: DoubleArray? = null,
        /** Lightroom settings (crop, look), see DngXmp. */
        val xmp: String? = null
    )

    /** A finished file as a list of pieces, written one after the other (no second copy of a big file in memory). */
    class File(private val parts: List<ByteArray>) {
        val len: Int = parts.sumOf { it.size }
        fun writeTo(o: java.io.OutputStream) = parts.forEach { o.write(it) }
        fun bytes(): ByteArray { val b = ByteArray(len); var p = 0; for (x in parts) { System.arraycopy(x, 0, b, p, x.size); p += x.size }; return b }
    }

    /** One TIFF tag with its data. */
    private class Entry(val tag: Int, val type: Int, val count: Int, var data: ByteArray)

    /** Little-endian buffer. */
    private fun le(n: Int) = ByteBuffer.allocate(n).order(ByteOrder.LITTLE_ENDIAN)
    /** 16-bit numbers as bytes. */
    private fun shorts(vararg v: Int) = le(2 * v.size).apply { v.forEach { putShort(it.toShort()) } }.array()
    /** 32-bit numbers as bytes. */
    private fun longs(vararg v: Long) = le(4 * v.size).apply { v.forEach { putInt(it.toInt()) } }.array()
    /** Text as bytes, ended by zero. */
    private fun ascii(s: String) = (s + "\u0000").toByteArray(Charsets.UTF_8)
    /** Fractions, as TIFF stores numbers with decimals. */
    private fun rats(signed: Boolean, vararg v: Double, den: Long = 10000L) = le(8 * v.size).apply {
        v.forEach { x ->
            val num = if (signed) (x * den).roundToLong() else abs(x * den).roundToLong()
            putInt(num.toInt()); putInt(den.toInt())
        }
    }.array()
    /** 64-bit decimals as bytes. */
    private fun doubles(vararg v: Double) = le(8 * v.size).apply { v.forEach { putDouble(it) } }.array()

    /** Camera2 colour matrix, row by row; null when the phone left it empty. */
    private fun matrix(t: ColorSpaceTransform?): DoubleArray? {
        t ?: return null
        val m = DoubleArray(9) { i -> t.getElement(i % 3, i / 3).toDouble() }
        return if (m.all { it == 0.0 }) null else m
    }

    private val SRGB_XYZ_TO_RGB = doubleArrayOf(3.2406, -1.5372, -0.4986, -0.9689, 1.8758, 0.0415, 0.0557, -0.2040, 1.0570)

    /** Everything needed to describe a frame from this lens, except the pixels. */
    fun paramsFor(w: Int, h: Int, chars: CameraCharacteristics, fallback: CameraCharacteristics?, r: CaptureResult,
                  orientation: Int, lensEq: Float): Params {
        fun <T> ch(k: CameraCharacteristics.Key<T>): T? = chars.get(k) ?: fallback?.get(k)
        val dyn = r.get(CaptureResult.SENSOR_DYNAMIC_BLACK_LEVEL)
        val pat = ch(CameraCharacteristics.SENSOR_BLACK_LEVEL_PATTERN)
        val black = DoubleArray(4) { i -> dyn?.getOrNull(i)?.toDouble() ?: pat?.getOffsetForIndex(i % 2, i / 2)?.toDouble() ?: 64.0 }
        val white = (r.get(CaptureResult.SENSOR_DYNAMIC_WHITE_LEVEL) ?: ch(CameraCharacteristics.SENSOR_INFO_WHITE_LEVEL) ?: 1023).toLong()
        val cfa = when (ch(CameraCharacteristics.SENSOR_INFO_COLOR_FILTER_ARRANGEMENT) ?: 0) {
            1 -> intArrayOf(1, 0, 2, 1); 2 -> intArrayOf(1, 2, 0, 1); 3 -> intArrayOf(2, 1, 1, 0); else -> intArrayOf(0, 1, 1, 2)
        }
        val cm1 = matrix(chars.get(CameraCharacteristics.SENSOR_COLOR_TRANSFORM1)) ?: matrix(fallback?.get(CameraCharacteristics.SENSOR_COLOR_TRANSFORM1))
        val cm2 = matrix(chars.get(CameraCharacteristics.SENSOR_COLOR_TRANSFORM2)) ?: matrix(fallback?.get(CameraCharacteristics.SENSOR_COLOR_TRANSFORM2))
        val fm1 = matrix(chars.get(CameraCharacteristics.SENSOR_FORWARD_MATRIX1)) ?: matrix(fallback?.get(CameraCharacteristics.SENSOR_FORWARD_MATRIX1))
        val fm2 = matrix(chars.get(CameraCharacteristics.SENSOR_FORWARD_MATRIX2)) ?: matrix(fallback?.get(CameraCharacteristics.SENSOR_FORWARD_MATRIX2))
        val cal1 = matrix(chars.get(CameraCharacteristics.SENSOR_CALIBRATION_TRANSFORM1))
        val cal2 = matrix(chars.get(CameraCharacteristics.SENSOR_CALIBRATION_TRANSFORM2))
        val ill1 = (ch(CameraCharacteristics.SENSOR_REFERENCE_ILLUMINANT1) ?: 21).toInt()
        val ill2 = ch(CameraCharacteristics.SENSOR_REFERENCE_ILLUMINANT2)?.toInt()
        val neutral = r.get(CaptureResult.SENSOR_NEUTRAL_COLOR_POINT)?.map { it.toDouble() }
            ?: r.get(CaptureResult.COLOR_CORRECTION_GAINS)?.let { g -> val gg = (g.greenEven + g.greenOdd) / 2.0; listOf(gg / g.red, 1.0, gg / g.blue) }
            ?: listOf(0.5, 1.0, 0.5)
        val np = r.get(CaptureResult.SENSOR_NOISE_PROFILE)?.let { a -> DoubleArray(a.size * 2) { i -> if (i % 2 == 0) a[i / 2].first else a[i / 2].second } }
        return Params(w, h, black, white, cfa, cm1, cm2, fm1, fm2, cal1, cal2, ill1, ill2, neutral,
            orientation, null, 1f, lensEq, Build.MANUFACTURER, Build.MODEL,
            r.get(CaptureResult.SENSOR_EXPOSURE_TIME)?.let { it / 1e9 }, r.get(CaptureResult.LENS_APERTURE)?.toDouble(),
            r.get(CaptureResult.SENSOR_SENSITIVITY), r.get(CaptureResult.LENS_FOCAL_LENGTH)?.toDouble(), gainMap(r, w, h, cfa),
            noiseProfile = np)
    }

    /** A frame straight from the camera. */
    fun write(img: Image, p: Params, compress: Boolean): File = write(img.planes[0].buffer, img.planes[0].rowStride, p, compress)
    /** A frame from memory; [stride] = bytes per row. */
    fun write(buf: ByteBuffer, stride: Int, p: Params, compress: Boolean): File = encode(p, compress) { y, row ->
        val b = buf.duplicate().order(ByteOrder.LITTLE_ENDIAN); b.position(y * stride); b.asShortBuffer().let { it.get(row, 0, minOf(row.size, it.remaining())) } }

    /** Degrees, minutes, seconds. */
    private fun dms(v: Double): DoubleArray {
        val a = abs(v); val d = floor(a); val m = floor((a - d) * 60); val s = ((a - d) * 60 - m) * 60
        return doubleArrayOf(d, m, s)
    }

    /** Tile side of compressed files; every tile is packed on its own, so all cores can work at once. */
    private const val TILE = 512

    /** Builds the file. [readRow] gives one row of Bayer values and is called from several threads. */
    fun encode(p0: Params, compress: Boolean, readRow: (Int, ShortArray) -> Unit): File {
        val w = p0.w; val h = p0.h; val cfa = p0.cfa
        val tx = (w + TILE - 1) / TILE; val ty = (h + TILE - 1) / TILE
        val tiles = if (compress) packTiles(w, h, tx, ty, readRow) else null
        val cm1 = p0.cm1; val cm2 = p0.cm2; val ill2 = p0.ill2
        val ifd0 = ArrayList<Entry>(); val raw = ArrayList<Entry>(); val exif = ArrayList<Entry>(); val gps = ArrayList<Entry>()
        fun add(l: MutableList<Entry>, tag: Int, type: Int, count: Int, data: ByteArray) = l.add(Entry(tag, type, count, data))
        val now = SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).format(Date())
        val hasPreview = p0.preview != null && p0.previewW > 0

        // ---- IFD0: preview (if any) + file-wide tags
        add(ifd0, 254, 4, 1, longs(if (hasPreview) 1 else 0))
        if (hasPreview) {
            add(ifd0, 256, 4, 1, longs(p0.previewW.toLong()))
            add(ifd0, 257, 4, 1, longs(p0.previewH.toLong()))
            add(ifd0, 258, 3, 3, shorts(8, 8, 8))
            add(ifd0, 259, 3, 1, shorts(7))
            add(ifd0, 262, 3, 1, shorts(6))
            add(ifd0, 273, 4, 1, longs(0))      // patched: preview data offset
            add(ifd0, 277, 3, 1, shorts(3))
            add(ifd0, 278, 4, 1, longs(p0.previewH.toLong()))
            add(ifd0, 279, 4, 1, longs(p0.preview!!.size.toLong()))
            add(ifd0, 284, 3, 1, shorts(1))
            add(ifd0, 50970, 4, 1, longs(2))    // PreviewColorSpace = sRGB
        }
        add(ifd0, 271, 2, 0, ascii(p0.make))
        add(ifd0, 272, 2, 0, ascii(p0.model))
        add(ifd0, 274, 3, 1, shorts(p0.orientation))
        add(ifd0, 305, 2, 0, ascii("PhotoCam Ultra"))
        add(ifd0, 306, 2, 0, ascii(now))
        p0.artist?.takeIf { it.isNotBlank() }?.let { add(ifd0, 315, 2, 0, ascii(it)) }
        p0.copyright?.takeIf { it.isNotBlank() }?.let { add(ifd0, 33432, 2, 0, ascii(it)) }
        add(ifd0, 330, 4, 1, longs(0))          // patched: SubIFD offset
        p0.xmp?.let { x -> x.toByteArray(Charsets.UTF_8).let { add(ifd0, 700, 1, it.size, it) } }
        add(ifd0, 34665, 4, 1, longs(0))        // patched: EXIF offset
        if (p0.gps != null) add(ifd0, 34853, 4, 1, longs(0)) // patched: GPS offset
        add(ifd0, 50706, 1, 4, byteArrayOf(1, 4, 0, 0))
        add(ifd0, 50707, 1, 4, byteArrayOf(1, 1, 0, 0))
        add(ifd0, 50708, 2, 0, ascii("${p0.make} ${p0.model} RAW Lab"))
        add(ifd0, 50721, 10, 9, rats(true, *(cm1 ?: SRGB_XYZ_TO_RGB)))
        if (cm1 != null && cm2 != null && ill2 != null) add(ifd0, 50722, 10, 9, rats(true, *cm2))
        p0.cal1?.let { add(ifd0, 50723, 10, 9, rats(true, *it)) }
        if (p0.cal2 != null && cm2 != null && ill2 != null) add(ifd0, 50724, 10, 9, rats(true, *p0.cal2))
        add(ifd0, 50728, 5, 3, rats(false, *p0.neutral.toDoubleArray()))
        if (p0.baselineExposure != 0.0) add(ifd0, 50730, 10, 1, rats(true, p0.baselineExposure))
        add(ifd0, 50778, 3, 1, shorts(if (cm1 != null) p0.ill1 else 21))
        if (cm1 != null && cm2 != null && ill2 != null) add(ifd0, 50779, 3, 1, shorts(ill2))
        if (cm1 != null && p0.fm1 != null) add(ifd0, 50964, 10, 9, rats(true, *p0.fm1))
        if (cm1 != null && cm2 != null && p0.fm2 != null && ill2 != null) add(ifd0, 50965, 10, 9, rats(true, *p0.fm2))

        // ---- Raw SubIFD
        add(raw, 254, 4, 1, longs(0))
        add(raw, 256, 4, 1, longs(w.toLong()))
        add(raw, 257, 4, 1, longs(h.toLong()))
        add(raw, 258, 3, 1, shorts(16))
        add(raw, 259, 3, 1, shorts(if (tiles != null) 7 else 1))
        add(raw, 262, 3, 1, shorts(32803))
        add(raw, 277, 3, 1, shorts(1))
        if (tiles == null) {
            add(raw, 273, 4, 1, longs(0))       // patched: raw data offset
            add(raw, 278, 4, 1, longs(h.toLong()))
            add(raw, 279, 4, 1, longs(w.toLong() * h * 2))
        } else {
            add(raw, 322, 4, 1, longs(TILE.toLong())); add(raw, 323, 4, 1, longs(TILE.toLong()))
            add(raw, 324, 4, tiles.size, ByteArray(4 * tiles.size))   // patched: tile offsets
            add(raw, 325, 4, tiles.size, longs(*LongArray(tiles.size) { tiles[it].size.toLong() }))
        }
        add(raw, 284, 3, 1, shorts(1))
        add(raw, 33421, 3, 2, shorts(2, 2))
        add(raw, 33422, 1, 4, ByteArray(4) { cfa[it].toByte() })
        add(raw, 50713, 3, 2, shorts(2, 2))
        add(raw, 50714, 5, 4, rats(false, *p0.black))
        add(raw, 50717, 4, 1, longs(p0.white))
        val crop = if (p0.cropRatio != null) Crop.rect(w, h, p0.cropRatio, p0.zoom) else intArrayOf(0, 0, w, h)
        add(raw, 50719, 4, 2, longs(crop[0].toLong(), crop[1].toLong()))
        add(raw, 50720, 4, 2, longs(crop[2].toLong(), crop[3].toLong()))
        p0.noiseProfile?.takeIf { it.isNotEmpty() }?.let { add(raw, 51041, 12, it.size, doubles(*it)) }
        p0.gainMap?.let { add(raw, 51009, 7, it.size, it) }

        // ---- EXIF
        p0.expS?.let { add(exif, 33434, 5, 1, if (it < 1) le(8).putInt(1).putInt((1.0 / it).roundToLong().coerceAtLeast(1).toInt()).array() else rats(false, it)) }
        p0.fNum?.let { add(exif, 33437, 5, 1, rats(false, it)) }
        p0.iso?.let { add(exif, 34855, 3, 1, shorts(it.coerceIn(1, 65535))) }
        add(exif, 36864, 7, 4, "0230".toByteArray())
        add(exif, 36867, 2, 0, ascii(now))
        p0.focal?.let { add(exif, 37386, 5, 1, rats(false, it)) }
        if (p0.lensEq > 0) add(exif, 41989, 3, 1, shorts((p0.lensEq * p0.zoom).toInt()))

        // ---- GPS
        p0.gps?.let { g ->
            add(gps, 0, 1, 4, byteArrayOf(2, 3, 0, 0))
            add(gps, 1, 2, 0, ascii(if (g[0] >= 0) "N" else "S"))
            add(gps, 2, 5, 3, rats(false, *dms(g[0]), den = 1000))
            add(gps, 3, 2, 0, ascii(if (g[1] >= 0) "E" else "W"))
            add(gps, 4, 5, 3, rats(false, *dms(g[1]), den = 1000))
            if (g.size > 2 && !g[2].isNaN()) { add(gps, 5, 1, 1, byteArrayOf(if (g[2] < 0) 1 else 0)); add(gps, 6, 5, 1, rats(false, abs(g[2]), den = 100)) }
        }

        val all = listOf(ifd0, raw, exif, gps).filter { it.isNotEmpty() }
        all.forEach { l -> l.sortBy { it.tag } }
        fun counted(e: Entry) = if (e.type == 2 || e.type == 1 || e.type == 7) e.data.size else e.count
        fun ifdSize(l: List<Entry>) = 2 + 12 * l.size + 4
        val ifdOffs = HashMap<List<Entry>, Int>()
        var p = 8
        for (l in all) { ifdOffs[l] = p; p += ifdSize(l) }
        val offs = HashMap<Entry, Int>()
        for (l in all) for (e in l) if (e.data.size > 4) { if (p % 2 == 1) p++; offs[e] = p; p += e.data.size }
        if (p % 2 == 1) p++
        val previewOff = p
        if (hasPreview) { p += p0.preview!!.size; if (p % 2 == 1) p++ }
        val rawOff = p
        if (hasPreview) ifd0.first { it.tag == 273 }.data = longs(previewOff.toLong())
        if (tiles == null) raw.first { it.tag == 273 }.data = longs(rawOff.toLong())
        else { var at = rawOff.toLong(); raw.first { it.tag == 324 }.data = longs(*LongArray(tiles.size) { i -> at.also { at += tiles[i].size } }) }
        ifd0.first { it.tag == 330 }.data = longs(ifdOffs[raw]!!.toLong())
        ifd0.first { it.tag == 34665 }.data = longs(ifdOffs[exif]!!.toLong())
        if (p0.gps != null) ifd0.first { it.tag == 34853 }.data = longs(ifdOffs[gps]!!.toLong())

        val out = Buf(rawOff + 16)
        out.write(le(8).put('I'.code.toByte()).put('I'.code.toByte()).putShort(42).putInt(8).array())
        for (l in all) {
            val b = le(ifdSize(l))
            b.putShort(l.size.toShort())
            for (e in l) {
                b.putShort(e.tag.toShort()); b.putShort(e.type.toShort()); b.putInt(counted(e))
                if (e.data.size <= 4) { b.put(e.data); repeat(4 - e.data.size) { b.put(0) } } else b.putInt(offs[e]!!)
            }
            b.putInt(0)
            out.write(b.array())
        }
        for (l in all) for (e in l) offs[e]?.let { o -> while (out.len() < o) out.write(0); out.write(e.data) }
        while (out.len() < previewOff) out.write(0)
        if (hasPreview) out.write(p0.preview!!)
        while (out.len() < rawOff) out.write(0)
        val head = out.toByteArray()
        if (tiles != null) return File(listOf(head) + tiles)
        val data = ByteArray(w * h * 2)
        Par.rows(h, 32) { a, b -> val row = ShortArray(w); val sb = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
            for (y in a until b) { readRow(y, row); sb.position(y * w); sb.put(row, 0, w) } }
        return File(listOf(head, data))
    }

    /** Packs all tiles with LJpeg, on all cores. */
    private fun packTiles(w: Int, h: Int, tx: Int, ty: Int, readRow: (Int, ShortArray) -> Unit): Array<ByteArray> {
        val out = arrayOfNulls<ByteArray>(tx * ty); val strip = ShortArray(w * TILE)
        for (j in 0 until ty) {
            val rows = minOf(TILE, h - j * TILE)
            Par.rows(rows, 8) { a, b -> val row = ShortArray(w); for (y in a until b) { readRow(j * TILE + y, row); System.arraycopy(row, 0, strip, y * w, w) } }
            Par.rows(tx, 1) { a, b -> val t = ShortArray(TILE * TILE); for (i in a until b) {
                // Tiles always have full size: past the edge the last pixels of the same colour are repeated.
                val x0 = i * TILE; val cw = minOf(TILE, w - x0)
                for (y in 0 until TILE) { val sy = if (y < rows) y else rows - 2 + ((y - rows) and 1); System.arraycopy(strip, sy * w + x0, t, y * TILE, cw)
                    for (x in cw until TILE) t[y * TILE + x] = t[y * TILE + x - 2] }
                out[j * tx + i] = LJpeg.encode(t, TILE, TILE) } }
        }
        return out.requireNoNulls()
    }

    /** The lens-shading table of a frame, made to fit a result of another size. */
    fun resizeGainMap(m: ByteArray, w: Int, h: Int): ByteArray { val b = m.copyOf(); val bb = ByteBuffer.wrap(b).order(ByteOrder.BIG_ENDIAN); var o = 4
        repeat(bb.getInt(0)) { val n = bb.getInt(o + 12); bb.putInt(o + 16 + 8, h); bb.putInt(o + 16 + 12, w); o += 16 + n }; return b }

    /** OpcodeList2 with one GainMap per Bayer position, from the lens shading map. Big-endian per DNG spec. */
    private fun gainMap(r: CaptureResult, w: Int, h: Int, cfa: IntArray): ByteArray? {
        val map = r.get(CaptureResult.STATISTICS_LENS_SHADING_CORRECTION_MAP) ?: return null
        val rows = map.rowCount; val cols = map.columnCount
        if (rows < 2 || cols < 2) return null
        val redRow = if (cfa[0] == 0 || cfa[1] == 0) 0 else 1
        val o = ByteArrayOutputStream()
        val be = { n: Int -> ByteBuffer.allocate(n).order(ByteOrder.BIG_ENDIAN) }
        o.write(be(4).putInt(4).array())
        for (pos in 0 until 4) {
            val ry = pos / 2; val rx = pos % 2
            val channel = when (cfa[pos]) { 0 -> 0; 2 -> 3; else -> if (ry == redRow) 1 else 2 }
            val params = be(76 + rows * cols * 4)
            params.putInt(ry).putInt(rx).putInt(h).putInt(w)
            params.putInt(0).putInt(1).putInt(2).putInt(2)
            params.putInt(rows).putInt(cols)
            params.putDouble(1.0 / (rows - 1)).putDouble(1.0 / (cols - 1)).putDouble(0.0).putDouble(0.0)
            params.putInt(1)
            for (y in 0 until rows) for (x in 0 until cols) params.putFloat(map.getGainFactor(channel, x, y))
            val pa = params.array()
            o.write(be(16).putInt(9).putInt(0x01030000).putInt(1).putInt(pa.size).array())
            o.write(pa)
        }
        return o.toByteArray()
    }
}
