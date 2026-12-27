package com.photocamultra

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.media.ExifInterface
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

/*
 * Files: saving to the gallery or a chosen folder, the list of photos taken with the app, crop maths, EXIF, Lightroom
 * settings in DNGs (XMP) and small preview pictures.
 */

class Buf(size: Int) : ByteArrayOutputStream(size) {
    /** The bytes without copying; only the first [len] are valid. */
    fun data(): ByteArray = buf
    /** How many bytes were written. */
    fun len(): Int = count
}

/** One photo in the app's gallery: its files, and what crop, look and effects were applied. */
class GalleryEntry(val time: Long, val jpg: String?, val dng: String?, val name: String, val info: String, val prev: String? = null,
                   /** The camera's own JPEG (whole frame, no look), kept inside the app; and what was applied to the photo. */
                   val orig: String? = null, val crop: Boolean = false, val ratio: Float = 0f, val zoom: Float = 1f,
                   val look: String = "", val lut: String = "",
                   /** Middle of the crop against the middle of the upright photo, as a share of its width and height. */
                   val cx: Float = 0f, val cy: Float = 0f,
                   /** Film effects (FilmFx as text), "" = none. */
                   val fx: String = "") {
    /** For the list file. */
    fun toJson() = JSONObject().put("t", time).put("j", jpg ?: "").put("d", dng ?: "").put("n", name).put("i", info).put("p", prev ?: "").apply {
        if (orig != null) put("o", orig)
        if (orig != null || crop || look.isNotEmpty() || lut.isNotEmpty() || fx.isNotEmpty()) put("c", crop).put("cr", ratio.toDouble()).put("cz", zoom.toDouble()).put("lk", look).put("lt", lut).put("ox", cx.toDouble()).put("oy", cy.toDouble()).put("fx", fx) }
    val uris: List<Uri> get() = listOfNotNull(jpg, dng).map { Uri.parse(it) }
    /** What to show in the app: the JPG, else the private preview, else the DNG. */
    val display: Uri? get() = (jpg ?: prev ?: dng)?.let { Uri.parse(it) }
    companion object {
        fun from(o: JSONObject) = GalleryEntry(o.optLong("t"), o.optString("j").ifEmpty { null },
            o.optString("d").ifEmpty { null }, o.optString("n"), o.optString("i"), o.optString("p").ifEmpty { null },
            o.optString("o").ifEmpty { null }, o.optBoolean("c"), o.optDouble("cr", 0.0).toFloat(), o.optDouble("cz", 1.0).toFloat(), o.optString("lk"), o.optString("lt"), o.optDouble("ox", 0.0).toFloat(), o.optDouble("oy", 0.0).toFloat(), o.optString("fx"))
    }
}

/** The list of photos the app has taken, in a small file of its own. */
object GalleryStore {
    /** Where the list is kept. */
    private fun file(ctx: Context) = File(ctx.filesDir, "shots.json")
    private var cache: ArrayList<GalleryEntry>? = null

    /** All photos, newest first. */
    @Synchronized fun list(ctx: Context): MutableList<GalleryEntry> {
        cache?.let { return ArrayList(it) }
        // The list, or the copy from the time before if it was damaged (phone switched off while writing).
        for (f in listOf(file(ctx), File(ctx.filesDir, "shots.bak"))) if (f.exists()) try {
            val a = JSONArray(f.readText())
            return MutableList(a.length()) { GalleryEntry.from(a.getJSONObject(it)) }.also { cache = ArrayList(it) }
        } catch (e: Exception) { Crash.note("gallery list ${f.name} damaged", e) }
        return mutableListOf()
    }

    /** Saves the whole list. */
    @Synchronized private fun write(ctx: Context, l: List<GalleryEntry>) {
        val a = JSONArray(); l.take(3000).forEach { a.put(it.toJson()) }
        // Written to a new file first and forced onto the storage, so the list is never half written.
        val t = File(ctx.filesDir, "shots.new"); java.io.FileOutputStream(t).use { o -> o.write(a.toString().toByteArray()); o.fd.sync() }
        val f = file(ctx); if (f.exists()) f.renameTo(File(ctx.filesDir, "shots.bak")); t.renameTo(f)
        cache = ArrayList(l.take(3000))
    }

    /** Puts a new photo on top. */
    @Synchronized fun add(ctx: Context, e: GalleryEntry) { val l = list(ctx); l.add(0, e); write(ctx, l) }
    /** The same photo, now with a JPG; null when it was deleted meanwhile. */
    @Synchronized fun withJpeg(ctx: Context, e: GalleryEntry, jpg: String): GalleryEntry? {
        val l = list(ctx); val i = l.indexOfFirst { it.time == e.time && it.name == e.name }; if (i < 0) return null
        val o = l[i]; val n = GalleryEntry(o.time, jpg, o.dng, o.name, o.info, o.prev, o.orig, o.crop, o.ratio, o.zoom, o.look, o.lut, o.cx, o.cy, o.fx); l[i] = n; write(ctx, l); return n
    }
    /** Takes a photo out of the list. Its files stay. */
    @Synchronized fun remove(ctx: Context, time: Long, name: String) {
        write(ctx, list(ctx).filterNot { it.time == time && it.name == name })
    }
}

/** Writes photos to the phone's gallery (MediaStore) or a folder the user picked. */
class Storage(private val ctx: Context, private val prefs: Prefs) {
    /** Writes bytes to the chosen folder (SAF tree) or to Pictures/<folder> in the phone gallery. */
    fun write(name: String, mime: String, put: (java.io.OutputStream) -> Unit): Uri {
        val tree = prefs.treeUri
        val r = ctx.contentResolver
        if (tree != null) {
            val t = Uri.parse(tree)
            val parent = DocumentsContract.buildDocumentUriUsingTree(t, DocumentsContract.getTreeDocumentId(t))
            val uri = DocumentsContract.createDocument(r, parent, mime, name)
                ?: throw IllegalStateException("Could not create $name in the chosen folder")
            r.openOutputStream(uri)!!.use { put(it) }
            return uri
        }
        val v = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/" + prefs.folderName)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = r.insert(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), v)
            ?: throw IllegalStateException("Could not create $name")
        // A photo that couldn't be written completely (storage full) must not stay behind as a broken file.
        try { (r.openOutputStream(uri) ?: throw IllegalStateException("Could not write $name")).use { put(it) } } catch (e: Exception) { runCatching { r.delete(uri, null, null) }; throw e }
        v.clear(); v.put(MediaStore.MediaColumns.IS_PENDING, 0)
        r.update(uri, v, null, null)
        return uri
    }
}

/** Turns ratio and zoom into a rectangle on the sensor. */
object Crop {
    /** Turns an offset with the picture, clockwise. */
    fun turn(x: Float, y: Float, deg: Int): Pair<Float, Float> = when (((deg % 360) + 360) % 360) { 90 -> -y to x; 180 -> -x to -y; 270 -> y to -x; else -> x to y }

    /**
     * Crop keeping the long side, for a long:short ratio. Returns (x, y, w, h) in the given frame. [ox], [oy] move it
     * off the middle (share of the frame's width and height), never past the edge.
     */
    fun rect(w: Int, h: Int, ratio: Float, zoom: Float = 1f, ox: Float = 0f, oy: Float = 0f): IntArray {
        val landscape = w >= h
        val long = if (landscape) w else h
        val short = if (landscape) h else w
        var nl = long; var ns = short
        if (ratio >= long.toFloat() / short) ns = (long / ratio).roundToInt() else nl = (short * ratio).roundToInt()
        if (zoom > 1f) { nl = (nl / zoom).roundToInt(); ns = (ns / zoom).roundToInt() }
        ns = ns and 1.inv(); nl = nl and 1.inv()
        val cw = if (landscape) nl else ns
        val ch = if (landscape) ns else nl
        return intArrayOf(((w - cw) / 2 + (ox * w).roundToInt()).coerceIn(0, w - cw), ((h - ch) / 2 + (oy * h).roundToInt()).coerceIn(0, h - ch), cw, ch)
    }
}

/** The part of a stored JPEG that the crop keeps; its pixels may be saved turned, with an orientation [tag]. [ox], [oy] as in the upright photo. */
fun cropInJpeg(w: Int, h: Int, tag: Int, ratio: Float, zoom: Float, ox: Float, oy: Float): IntArray {
    val (px, py) = Crop.turn(ox, oy, 360 - when (tag) { 6 -> 90; 3 -> 180; 8 -> 270; else -> 0 })
    return Crop.rect(w, h, ratio, zoom, px, py)
}
/** EXIF orientation of a JPEG, 1 = upright. */
fun jpegTag(j: ByteArray): Int = runCatching { ExifInterface(java.io.ByteArrayInputStream(j)).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) }.getOrDefault(1)

/** Rewrites DefaultCropOrigin/DefaultCropSize in a DNG made by DngCreator. Raw data stays untouched. */
object DngPatch {
    /** Writes the crop into the DNG's own tags. False when it has none. */
    fun setCrop(b: ByteArray, ratio: Float, zoom: Float = 1f): Boolean {
        val le = b[0] == 'I'.code.toByte()
        fun u16(o: Int) = if (le) (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8)
            else ((b[o].toInt() and 0xFF) shl 8) or (b[o + 1].toInt() and 0xFF)
        fun u32(o: Int): Long = if (le) (u16(o).toLong() or (u16(o + 2).toLong() shl 16)) else ((u16(o).toLong() shl 16) or u16(o + 2).toLong())
        fun w16(o: Int, v: Int) { if (le) { b[o] = v.toByte(); b[o + 1] = (v shr 8).toByte() } else { b[o] = (v shr 8).toByte(); b[o + 1] = v.toByte() } }
        fun w32(o: Int, v: Long) { if (le) { w16(o, (v and 0xFFFF).toInt()); w16(o + 2, (v shr 16).toInt()) } else { w16(o, (v shr 16).toInt()); w16(o + 2, (v and 0xFFFF).toInt()) } }
        fun size(t: Int) = when (t) { 3 -> 2; 4 -> 4; 5 -> 8; else -> 0 }

        var ifd = u32(4).toInt()
        // If IFD0 is a thumbnail, follow the first SubIFD.
        fun find(ifdOff: Int, tag: Int): Int {
            val n = u16(ifdOff)
            for (i in 0 until n) { val e = ifdOff + 2 + 12 * i; if (u16(e) == tag) return e }
            return -1
        }
        val sub = find(ifd, 254)
        if (sub >= 0 && u32(sub + 8) == 1L) {
            val s = find(ifd, 330); if (s < 0) return false
            ifd = u32(s + 8).toInt()
        }
        fun read(e: Int): DoubleArray {
            val t = u16(e + 2); val n = u32(e + 4).toInt(); val sz = size(t)
            val off = if (sz * n <= 4) e + 8 else u32(e + 8).toInt()
            return DoubleArray(n) { i ->
                when (t) { 3 -> u16(off + 2 * i).toDouble(); 4 -> u32(off + 4 * i).toDouble()
                    5 -> u32(off + 8 * i).toDouble() / max(1L, u32(off + 8 * i + 4)); else -> 0.0 }
            }
        }
        fun write(e: Int, v: IntArray) {
            val t = u16(e + 2); val n = u32(e + 4).toInt(); val sz = size(t)
            val off = if (sz * n <= 4) e + 8 else u32(e + 8).toInt()
            for (i in 0 until minOf(n, v.size)) when (t) {
                3 -> w16(off + 2 * i, v[i]); 4 -> w32(off + 4 * i, v[i].toLong())
                5 -> { w32(off + 8 * i, v[i].toLong()); w32(off + 8 * i + 4, 1L) }
            }
        }
        val eo = find(ifd, 50719); val es = find(ifd, 50720)
        if (eo < 0 || es < 0) return false
        val o = read(eo); val s = read(es)
        val cw = s[0].toInt(); val ch = s[1].toInt()
        val r = Crop.rect(cw, ch, ratio, zoom)
        write(eo, intArrayOf(o[0].toInt() + r[0], o[1].toInt() + r[1]))
        write(es, intArrayOf(r[2], r[3]))
        return true
    }
}

/** Own temporary file for every call: several photos of a burst are written at the same time. */
private fun temp(ctx: Context) = File.createTempFile("photocam", ".jpg", ctx.cacheDir)

/** Cuts a JPEG to its crop and keeps the metadata. */
object JpegCrop {
    private val TAGS = arrayOf(
        ExifInterface.TAG_ORIENTATION, ExifInterface.TAG_DATETIME, ExifInterface.TAG_DATETIME_ORIGINAL,
        ExifInterface.TAG_DATETIME_DIGITIZED, ExifInterface.TAG_MAKE, ExifInterface.TAG_MODEL,
        ExifInterface.TAG_EXPOSURE_TIME, ExifInterface.TAG_F_NUMBER, ExifInterface.TAG_ISO_SPEED_RATINGS,
        ExifInterface.TAG_FOCAL_LENGTH, ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM, ExifInterface.TAG_WHITE_BALANCE,
        ExifInterface.TAG_EXPOSURE_BIAS_VALUE, ExifInterface.TAG_SUBSEC_TIME, ExifInterface.TAG_SUBSEC_TIME_ORIGINAL,
        ExifInterface.TAG_OFFSET_TIME, ExifInterface.TAG_OFFSET_TIME_ORIGINAL, ExifInterface.TAG_APERTURE_VALUE,
        ExifInterface.TAG_SHUTTER_SPEED_VALUE, ExifInterface.TAG_EXPOSURE_PROGRAM, ExifInterface.TAG_SOFTWARE,
        ExifInterface.TAG_GPS_LATITUDE, ExifInterface.TAG_GPS_LATITUDE_REF, ExifInterface.TAG_GPS_LONGITUDE,
        ExifInterface.TAG_GPS_LONGITUDE_REF, ExifInterface.TAG_GPS_ALTITUDE, ExifInterface.TAG_GPS_ALTITUDE_REF,
        ExifInterface.TAG_GPS_TIMESTAMP, ExifInterface.TAG_GPS_DATESTAMP, ExifInterface.TAG_GPS_PROCESSING_METHOD
    )

    /** [ox], [oy]: where the crop sits in the upright photo (see Crop.rect). */
    fun crop(ctx: Context, jpeg: ByteArray, ratio: Float, zoom: Float, quality: Int, ox: Float = 0f, oy: Float = 0f): ByteArray {
        val src = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size) ?: return jpeg
        val r = cropInJpeg(src.width, src.height, jpegTag(jpeg), ratio, zoom, ox, oy)
        val cropped = Bitmap.createBitmap(src, r[0], r[1], r[2], r[3])
        val out = ByteArrayOutputStream(jpeg.size)
        cropped.compress(Bitmap.CompressFormat.JPEG, quality, out)
        if (cropped !== src) cropped.recycle(); src.recycle()
        val fin = temp(ctx); val fout = temp(ctx)
        fin.writeBytes(jpeg); fout.writeBytes(out.toByteArray())
        val a = ExifInterface(fin.path); val b = ExifInterface(fout.path)
        for (t in TAGS) a.getAttribute(t)?.let { b.setAttribute(t, it) }
        b.saveAttributes()
        val res = fout.readBytes(); fin.delete(); fout.delete()
        return res
    }

    /** Copies the EXIF of [original] onto [edited] (a re-encoded version of it). */
    fun keepExif(ctx: Context, original: ByteArray, edited: ByteArray): ByteArray = try {
        val fin = temp(ctx); val fout = temp(ctx)
        fin.writeBytes(original); fout.writeBytes(edited)
        val a = ExifInterface(fin.path); val b = ExifInterface(fout.path)
        for (t in TAGS) a.getAttribute(t)?.let { b.setAttribute(t, it) }
        b.saveAttributes()
        fout.readBytes().also { fin.delete(); fout.delete() }
    } catch (e: Exception) { edited }
}

/** The camera's own JPGs, kept privately so a photo can be shown without crop and colour. */
object Previews {
    /** Small upright JPEG kept inside the app so RAW-only shots can be shown in the gallery. */
    fun save(ctx: Context, name: String, jpeg: ByteArray): String? = try {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size, o)
        var sample = 1
        while (max(o.outWidth, o.outHeight) / (sample * 2) >= 1600) sample *= 2
        val bmp = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size, BitmapFactory.Options().apply { inSampleSize = sample })!!
        val exif = ExifInterface(java.io.ByteArrayInputStream(jpeg))
        val deg = when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)) { 6 -> 90; 3 -> 180; 8 -> 270; else -> 0 }
        val up = if (deg != 0) Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, android.graphics.Matrix().apply { postRotate(deg.toFloat()) }, true) else bmp
        val dir = File(ctx.filesDir, "previews").apply { mkdirs() }
        val f = File(dir, "$name.jpg")
        f.outputStream().use { up.compress(Bitmap.CompressFormat.JPEG, 85, it) }
        if (up !== bmp) up.recycle(); bmp.recycle()
        Uri.fromFile(f).toString()
    } catch (e: Exception) { null }

    /** Keeps the camera's untouched JPEG beside the preview, for comparing and sharing. */
    fun saveOriginal(ctx: Context, name: String, jpeg: ByteArray): String? = runCatching {
        val f = File(File(ctx.filesDir, "previews").apply { mkdirs() }, "${name}_orig.jpg"); f.writeBytes(jpeg); Uri.fromFile(f).toString() }.getOrNull()

    /** Removes the private preview and original. */
    fun delete(e: GalleryEntry) { listOfNotNull(e.prev, e.orig).forEach { runCatching { File(Uri.parse(it).path!!).delete() } } }
}

/** Small pictures for the gallery grid. */
object Thumbs {
    /** Reads a photo at about the size needed. */
    fun decode(ctx: Context, uri: Uri, maxSide: Int): Bitmap? = try {
        val src = if (uri.scheme == "file") ImageDecoder.createSource(File(uri.path!!)) else ImageDecoder.createSource(ctx.contentResolver, uri)
        ImageDecoder.decodeBitmap(src) { d, info, _ ->
            val s = max(info.size.width, info.size.height)
            d.setTargetSampleSize(max(1, s / maxSide))
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
    } catch (e: Exception) { null }
}

/**
 * Embeds an editable Lightroom / Camera Raw crop (XMP crs:Crop*) in a DNG. The full image stays
 * available: Lightroom opens the photo with the crop applied, and the crop tool can widen it again.
 */
object DngXmp {
    /** A crop as Lightroom settings. */
    fun cropXmp(w: Int, h: Int, ratio: Float, zoom: Float): String = build(w, h, ratio, zoom, true, Look.NATURAL)

    /** Lightroom settings: optional editable crop and colour look. */
    fun build(w: Int, h: Int, ratio: Float, zoom: Float, crop: Boolean, look: Look, ox: Float = 0f, oy: Float = 0f, fx: FilmFx? = null): String {
        fun f(v: Double) = String.format(java.util.Locale.US, "%.6f", v)
        val cropAttrs = if (!crop) "" else {
            val r = Crop.rect(w, h, ratio, zoom, ox, oy)
            val left = r[0].toDouble() / w; val top = r[1].toDouble() / h
            val right = (r[0] + r[2]).toDouble() / w; val bottom = (r[1] + r[3]).toDouble() / h
            "crs:HasCrop=\"True\" crs:CropTop=\"${f(top)}\" crs:CropLeft=\"${f(left)}\" " +
            "crs:CropBottom=\"${f(bottom)}\" crs:CropRight=\"${f(right)}\" crs:CropAngle=\"0\" crs:CropConstrainToWarp=\"0\" "
        }
        val el = look.crsElements()
        return "<?xpacket begin=\"\uFEFF\" id=\"W5M0MpCehiHzreSzNTczkc9d\"?>\n" +
            "<x:xmpmeta xmlns:x=\"adobe:ns:meta/\"><rdf:RDF xmlns:rdf=\"http://www.w3.org/1999/02/22-rdf-syntax-ns#\">" +
            "<rdf:Description rdf:about=\"\" xmlns:crs=\"http://ns.adobe.com/camera-raw-settings/1.0/\" xmlns:photocam=\"https://github.com/Daurennnn/PhotoCam-Ultra/ns/1.0/\" " +
            "crs:HasSettings=\"True\" " + cropAttrs + look.crsAttrs(fx) + " crs:AlreadyApplied=\"False\"" +
            (if (el.isEmpty()) "/>" else ">$el</rdf:Description>") +
            "</rdf:RDF></x:xmpmeta>\n<?xpacket end=\"w\"?>"
    }

    /** Returns a new file: original bytes + XMP data + a copy of IFD0 with tag 700 (XMP) added. */
    fun embed(b: ByteArray, len: Int, xmp: String): ByteArray {
        val le = b[0] == 'I'.code.toByte()
        fun u16(o: Int) = if (le) (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8) else ((b[o].toInt() and 0xFF) shl 8) or (b[o + 1].toInt() and 0xFF)
        fun u32(o: Int): Long = if (le) (u16(o).toLong() or (u16(o + 2).toLong() shl 16)) else ((u16(o).toLong() shl 16) or u16(o + 2).toLong())
        val bo = if (le) java.nio.ByteOrder.LITTLE_ENDIAN else java.nio.ByteOrder.BIG_ENDIAN
        val ifd = u32(4).toInt()
        val n = u16(ifd)
        val entries = ArrayList<Pair<Int, ByteArray>>()
        for (i in 0 until n) { val e = ifd + 2 + 12 * i; val tag = u16(e); if (tag != 700) entries.add(tag to b.copyOfRange(e, e + 12)) }
        val next = u32(ifd + 2 + 12 * n)
        val data = xmp.toByteArray(Charsets.UTF_8)
        var xmpOff = len; if (xmpOff % 2 == 1) xmpOff++
        var ifdOff = xmpOff + data.size; if (ifdOff % 2 == 1) ifdOff++
        entries.add(700 to java.nio.ByteBuffer.allocate(12).order(bo).putShort(700.toShort()).putShort(1).putInt(data.size).putInt(xmpOff).array())
        entries.sortBy { it.first }
        val total = ifdOff + 2 + 12 * entries.size + 4
        val out = ByteArray(total)
        System.arraycopy(b, 0, out, 0, len)
        System.arraycopy(data, 0, out, xmpOff, data.size)
        val ib = java.nio.ByteBuffer.wrap(out).order(bo)
        ib.putInt(4, ifdOff)
        ib.putShort(ifdOff, entries.size.toShort())
        entries.forEachIndexed { i, (_, raw) -> System.arraycopy(raw, 0, out, ifdOff + 2 + 12 * i, 12) }
        ib.putInt(ifdOff + 2 + 12 * entries.size, next.toInt())
        return out
    }
}

/** Makes the JPEG previews that are stored inside DNGs. */
object PreviewImages {
    /** Turns a picture as its EXIF orientation says. */
    fun upright(b: Bitmap, exifOri: Int): Bitmap = rotate(b, deg(exifOri))
    /** EXIF orientation to degrees. */
    private fun deg(exifOri: Int) = when (exifOri) { 6 -> 90; 3 -> 180; 8 -> 270; else -> 0 }
    /** The picture turned. */
    private fun rotate(b: Bitmap, d: Int): Bitmap = if (d % 360 == 0) b else
        Bitmap.createBitmap(b, 0, 0, b.width, b.height, android.graphics.Matrix().apply { postRotate(d.toFloat()) }, true)

    const val SMALL = 1440
    const val FULL = 100_000
    /**
     * JPEG for the DNG's embedded preview, in the raw data's own (unrotated) orientation. Phone galleries show this picture
     * and not the RAW data, so its size decides how sharp a DNG looks there. [maxSide] FULL = as large as the camera's JPEG.
     */
    fun forDng(cameraJpeg: ByteArray, dngOrientation: Int, maxSide: Int = SMALL): Triple<ByteArray, Int, Int>? =
        (if (maxSide > SMALL) make(cameraJpeg, dngOrientation, maxSide) else null) ?: make(cameraJpeg, dngOrientation, SMALL)

    /** Smaller JPEG, turned back to how the RAW data lies. */
    private fun make(cameraJpeg: ByteArray, dngOrientation: Int, maxSide: Int): Triple<ByteArray, Int, Int>? { return try {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(cameraJpeg, 0, cameraJpeg.size, o)
        val turned = ExifInterface(java.io.ByteArrayInputStream(cameraJpeg)).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)
        // Full size and already lying like the RAW data: use the camera's file as it is.
        if (maxSide == FULL && deg(turned) == deg(dngOrientation)) return Triple(cameraJpeg, o.outWidth, o.outHeight)
        var sample = 1
        while (max(o.outWidth, o.outHeight) / (sample * 2) >= maxSide) sample *= 2
        val bmp = BitmapFactory.decodeByteArray(cameraJpeg, 0, cameraJpeg.size, BitmapFactory.Options().apply { inSampleSize = sample })!!
        val upright = rotate(bmp, deg(turned))
        val stored = rotate(upright, 360 - deg(dngOrientation))
        val out = ByteArrayOutputStream(); stored.compress(Bitmap.CompressFormat.JPEG, if (maxSide == FULL) 90 else 82, out)
        Triple(out.toByteArray(), stored.width, stored.height)
    } catch (e: Throwable) { null }          // also out of memory: then the small one is tried
    }

    /** [w, h, argb…] in raw orientation → (JPEG in raw orientation for the DNG, upright JPEG for the gallery). */
    fun fromArgb(a: IntArray, dngOrientation: Int): Pair<Triple<ByteArray, Int, Int>, ByteArray> {
        val w = a[0]; val h = a[1]
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        bmp.setPixels(a, 2, w, 0, 0, w, h)
        val o1 = ByteArrayOutputStream(); bmp.compress(Bitmap.CompressFormat.JPEG, 85, o1)
        val up = rotate(bmp, deg(dngOrientation))
        val o2 = ByteArrayOutputStream(); up.compress(Bitmap.CompressFormat.JPEG, 85, o2)
        return Triple(o1.toByteArray(), w, h) to o2.toByteArray()
    }
}

/** Writes artist and copyright into a JPEG (the place is written by the camera). */
object JpegMeta {
    /** Adds author / copyright to a JPEG (GPS is already written by the camera). */
    fun tag(ctx: Context, jpeg: ByteArray, artist: String, copyright: String): ByteArray {
        if (artist.isBlank() && copyright.isBlank()) return jpeg
        return try {
            val f = temp(ctx); f.writeBytes(jpeg)
            val e = ExifInterface(f.path)
            if (artist.isNotBlank()) e.setAttribute(ExifInterface.TAG_ARTIST, artist)
            if (copyright.isNotBlank()) e.setAttribute(ExifInterface.TAG_COPYRIGHT, copyright)
            e.saveAttributes()
            f.readBytes().also { f.delete() }
        } catch (ex: Exception) { jpeg }
    }
}
