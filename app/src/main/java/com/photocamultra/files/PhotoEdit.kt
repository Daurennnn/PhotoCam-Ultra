package com.photocamultra

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.File
import java.io.FileInputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import kotlin.math.max
import kotlin.math.roundToInt

/** Reads and changes the settings part of our own DNGs in place, without loading the pixels into memory. */
class DngEdit(private val ch: FileChannel) {
    private val bo: ByteOrder
    private val ifd0: Int
    /** Bytes from this place of the file. */
    private fun read(off: Long, n: Int): ByteBuffer {
        val b = ByteBuffer.allocate(n); while (b.hasRemaining()) if (ch.read(b, off + b.position()) < 0) break
        b.flip(); return b.order(if (off == 0L) ByteOrder.LITTLE_ENDIAN else bo)
    }
    init {
        val h = ByteBuffer.allocate(8); ch.read(h, 0); h.flip()
        bo = if (h.get(0) == 'I'.code.toByte()) ByteOrder.LITTLE_ENDIAN else ByteOrder.BIG_ENDIAN
        h.order(bo); require(h.getShort(2).toInt() == 42) { "Not a DNG file" }
        ifd0 = h.getInt(4)
    }
    /** All tags of a directory. */
    private fun entries(ifd: Int): MutableList<ByteBuffer> {
        val n = read(ifd.toLong(), 2).order(bo).getShort(0).toInt() and 0xFFFF
        val b = read(ifd + 2L, 12 * n)
        return MutableList(n) { i -> val a = ByteArray(12); b.position(12 * i); b.get(a); ByteBuffer.wrap(a).order(bo) }
    }
    /** Number of a tag. */
    private fun tag(e: ByteBuffer) = e.getShort(0).toInt() and 0xFFFF
    /** The tag with this number. */
    private fun MutableList<ByteBuffer>.at(t: Int) = firstOrNull { tag(it) == t }
    /** First value of a tag. */
    private fun num(e: ByteBuffer) = if (e.getShort(2).toInt() == 3) e.getShort(8).toInt() and 0xFFFF else e.getInt(8)
    /** Where the next directory starts. */
    private fun next(ifd: Int): Int { val n = read(ifd.toLong(), 2).order(bo).getShort(0).toInt() and 0xFFFF; return read(ifd + 2L + 12 * n, 4).order(bo).getInt(0) }

    val orientation: Int get() = entries(ifd0).at(274)?.let { num(it) } ?: 1

    /** The Lightroom settings in the file. */
    fun xmp(): String? = entries(ifd0).at(700)?.let { e -> val n = e.getInt(4); if (n <= 4) null else String(read(e.getInt(8).toLong(), n).array(), Charsets.UTF_8) }

    /** The JPEG stored in the DNG (whole frame, in the raw data's own orientation). */
    fun preview(): ByteArray? { val l = entries(ifd0); val o = l.at(273) ?: return null; val n = l.at(279) ?: return null
        if (l.at(259)?.let { num(it) } != 7) return null
        return read(num(o).toLong(), num(n)).array() }

    /** Tag of the raw directory that holds the frame of the photo. */
    private fun cropEntry(t: Int): ByteBuffer? = entries(ifd0).at(330)?.let { entries(it.getInt(8)).at(t) }?.takeIf { it.getShort(2).toInt() == 4 && it.getInt(4) == 2 }

    /**
     * Writes new settings (null = none) and, when given, a new embedded preview; [crop] = fractions left, top, right,
     * bottom that become the photo's real frame in every RAW app. The sensor data itself is never changed.
     */
    fun write(xmp: String?, preview: Triple<ByteArray, Int, Int>?, crop: DoubleArray?) {
        val l = entries(ifd0).filter { tag(it) != 700 }.toMutableList()
        var end = ch.size(); fun even() { if (end % 2 == 1L) end++ }
        fun put(b: ByteArray): Int { even(); val at = end; val bb = ByteBuffer.wrap(b); while (bb.hasRemaining()) ch.write(bb, at + bb.position()); end = at + b.size; return at.toInt() }
        fun set(t: Int, v: Int) { l.at(t)?.let { if (it.getShort(2).toInt() == 3) { it.putInt(8, 0); it.putShort(8, v.toShort()) } else it.putInt(8, v) } }
        if (preview != null && l.at(273) != null && l.at(279) != null) {
            val at = put(preview.first); set(273, at); set(279, preview.first.size)
            set(256, preview.second); set(257, preview.third); set(278, preview.third)
        }
        if (xmp != null) { val d = xmp.toByteArray(Charsets.UTF_8); val at = put(d)
            l.add(ByteBuffer.wrap(ByteArray(12)).order(bo).apply { putShort(700.toShort()); putShort(1); putInt(d.size); putInt(at) }) }
        if (crop != null) { val eo = cropEntry(50719); val es = cropEntry(50720)
            if (eo != null && es != null) {
                val o = read(eo.getInt(8).toLong(), 8); val s = read(es.getInt(8).toLong(), 8); o.order(bo); s.order(bo)
                val w = s.getInt(0); val h = s.getInt(4)
                fun ev(v: Double) = v.roundToInt() and 1.inv()
                val x = ev(crop[0] * w); val y = ev(crop[1] * h)
                val cw = ev((crop[2] - crop[0]) * w).coerceIn(2, w - x); val chh = ev((crop[3] - crop[1]) * h).coerceIn(2, h - y)
                fun two(off: Int, a: Int, b: Int) { ch.write(ByteBuffer.allocate(8).order(bo).putInt(a).putInt(b).apply { flip() }, off.toLong()) }
                two(eo.getInt(8), o.getInt(0) + x, o.getInt(4) + y); two(es.getInt(8), cw, chh)
            } }
        l.sortBy { tag(it) }
        val nx = next(ifd0)
        val out = ByteBuffer.allocate(2 + 12 * l.size + 4).order(bo).putShort(l.size.toShort())
        for (e in l) out.put(e.array()); out.putInt(nx)
        val at = put(out.array())
        ch.write(ByteBuffer.allocate(4).order(bo).putInt(at).apply { flip() }, 4L)
    }

    companion object {
        /** Crop in Lightroom settings as fractions left, top, right, bottom; null = not cropped. */
        fun cropOf(xmp: String?): DoubleArray? {
            if (xmp == null || !xmp.contains("crs:HasCrop=\"True\"")) return null
            fun a(k: String) = Regex("crs:Crop$k=\"([0-9.]+)\"").find(xmp)?.groupValues?.get(1)?.toDoubleOrNull()
            return doubleArrayOf(a("Left") ?: return null, a("Top") ?: return null, a("Right") ?: return null, a("Bottom") ?: return null)
        }
        fun hasLook(xmp: String?) = xmp != null && (xmp.contains("photocam:Film=\"") || xmp.contains("rawlab:Film=\"") || xmp.contains("crs:Look=\""))
        fun withoutCrop(xmp: String): String = xmp.replace(Regex("crs:(HasCrop|Crop[A-Za-z]+)=\"[^\"]*\" ?"), "")
        fun <T> open(ctx: Context, uri: Uri, f: (DngEdit) -> T): T? = runCatching {
            ctx.contentResolver.openFileDescriptor(uri, "r")!!.use { p -> FileInputStream(p.fileDescriptor).channel.use { f(DngEdit(it)) } } }.getOrNull()
    }
}

/** Crop and colour of a gallery photo: shows it without them and prepares files for sharing. All slow: call off the main thread. */
class PhotoEdit(private val ctx: Context, val e: GalleryEntry) {
    private val orig: File? = e.orig?.let { File(Uri.parse(it).path ?: "") }?.takeIf { it.exists() }
    private val dngXmp: String? by lazy { e.dng?.let { d -> DngEdit.open(ctx, Uri.parse(d)) { it.xmp() } } }
    /** From the entry; photos taken before 0.60 have only what is written in their DNG. */
    val cropped: Boolean by lazy { if (e.orig != null) e.crop else DngEdit.cropOf(dngXmp) != null }
    val coloured: Boolean by lazy { if (e.orig != null) e.look.isNotEmpty() || e.lut.isNotEmpty() || e.fx.isNotEmpty() else DngEdit.hasLook(dngXmp) }
    val canUncolour: Boolean get() = coloured && orig != null
    val canUncrop: Boolean by lazy { cropped && (orig != null || embedded() != null) }
    /** The LUT is part of JPEGs only; RAW settings can't hold one. */
    val lutOnly: Boolean get() = e.lut.isNotEmpty()

    /** The preview picture inside the DNG. */
    private fun embedded(): Bitmap? = e.dng?.let { d -> DngEdit.open(ctx, Uri.parse(d)) { x ->
        x.preview()?.let { j -> BitmapFactory.decodeByteArray(j, 0, j.size) }?.let { PreviewImages.upright(it, x.orientation) } } }

    /** The film look that was used, if any. */
    private fun look(): Look? = Look.of(e.look.ifEmpty { null })
    /** The imported LUT that was used, if it is still there. */
    private fun cube(): CubeLut? = if (e.lut.isNotEmpty()) CubeLut.load(ctx, e.lut) else look()?.takeIf { !it.isNone }?.cube
    /** Crop, colours and effects into a picture. */
    private fun bake(b: Bitmap, cropped: Boolean) = FilmFx.bake(b, cube(), FilmFx.parse(e.fx), if (e.crop && !cropped) Crop.rect(b.width, b.height, e.ratio, e.zoom, e.cx, e.cy) else null)

    /** Screen version without the colour and / or the crop; null when that can't be shown. */
    fun view(colour: Boolean, crop: Boolean): Bitmap? {
        val o = orig ?: return if (!crop && colour) embedded() else null
        var b = Thumbs.decode(ctx, Uri.fromFile(o), 1600) ?: return null
        if (crop && e.crop) { val r = Crop.rect(b.width, b.height, e.ratio, e.zoom, e.cx, e.cy); b = Bitmap.createBitmap(b, r[0], r[1], r[2], r[3]) }
        if (colour && coloured) { b = b.copy(Bitmap.Config.ARGB_8888, true); bake(b, crop && e.crop) }
        return b
    }

    /** Full-size JPEG with the colour and crop applied, made from the camera's own JPEG. */
    private fun cookedJpeg(): ByteArray? = whole()?.let { cook(it) }
    /** The whole frame as JPEG: the camera's own, or developed from the RAW when only a small preview exists (merged photos, RAW-only bursts). */
    private fun whole(): ByteArray? {
        val o = orig; val small = o == null || android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true; BitmapFactory.decodeFile(o.path, this) }.let { it.outWidth.toLong() * it.outHeight < 6_000_000 }
        if (small && e.jpg == null && e.dng != null) runCatching { return Develop.jpeg(ctx, Uri.parse(e.dng), Prefs(ctx).jpegQuality) }
        return o?.readBytes()
    }
    /** Look, effects and crop of this photo put into the JPEG [o] of its whole frame. */
    fun cook(o: ByteArray): ByteArray? {
        val prefs = Prefs(ctx)
        if (e.lut.isNotEmpty() && cube() == null) return null                 // the LUT was deleted meanwhile
        val tag = jpegTag(o); val fx = FilmFx.parse(e.fx); val lut = cube()
        var j = if (lut == null && fx == null) o else JpegCrop.keepExif(ctx, o, FilmFx.jpeg(o, prefs.jpegQuality, lut, fx, tag, if (e.crop) { w, h -> cropInJpeg(w, h, tag, e.ratio, e.zoom, e.cx, e.cy) } else null))
        if (e.crop) j = JpegCrop.crop(ctx, j, e.ratio, e.zoom, prefs.jpegQuality, e.cx, e.cy)
        return JpegMeta.tag(ctx, j, prefs.author, prefs.copyright)
    }

    /** Files to send. Already finished files are sent as they are; anything else is processed into the share folder first. */
    fun files(edited: Boolean, raw: Boolean, jpeg: Boolean, dir: File): List<Uri> {
        val out = ArrayList<Uri>()
        val anyEdit = cropped || coloured
        val suffix = if (edited || !anyEdit) "" else "_original"
        fun save(name: String, b: ByteArray): Uri { val f = File(dir, name); f.writeBytes(b); return ShareProvider.uri(f) }
        fun bytes(u: String) = ctx.contentResolver.openInputStream(Uri.parse(u))?.use { it.readBytes() }
        if (jpeg) {
            val saved = e.jpg?.let { Uri.parse(it) }
            out.add(when {
                (edited || !anyEdit) && saved != null -> saved
                edited -> save("${e.name}.jpg", cookedJpeg() ?: bytes(e.prev ?: throw IllegalStateException("No JPEG for this photo"))!!)
                orig != null -> save("${e.name}$suffix.jpg", JpegMeta.tag(ctx, whole()!!, Prefs(ctx).author, Prefs(ctx).copyright))
                else -> (embedded() ?: throw IllegalStateException("The original JPEG wasn't kept for this photo")).let { b ->
                    val o = java.io.ByteArrayOutputStream(); b.compress(Bitmap.CompressFormat.JPEG, 95, o); save("${e.name}$suffix.jpg", o.toByteArray()) }
            })
        }
        if (raw) {
            val src = Uri.parse(e.dng ?: throw IllegalStateException("This photo has no RAW file"))
            if (!anyEdit) out.add(src) else {
                val f = File(dir, "${e.name}$suffix.dng")
                ctx.contentResolver.openInputStream(src)!!.use { i -> f.outputStream().use { i.copyTo(it, 1 shl 18) } }
                RandomAccessFile(f, "rw").use { r ->
                    val d = DngEdit(r.channel); val x = d.xmp()
                    val jpg = if (edited) (cookedJpeg() ?: e.jpg?.let { bytes(it) }) else orig?.readBytes()
                    val prev = jpg?.let { PreviewImages.forDng(it, d.orientation, if (Prefs(ctx).bigPreview) PreviewImages.FULL else PreviewImages.SMALL) }
                    if (edited) d.write(x?.let { DngEdit.withoutCrop(it) }, prev, DngEdit.cropOf(x)) else d.write(null, prev, null)
                }
                out.add(ShareProvider.uri(f))
            }
        }
        return out
    }
}

/** Hands prepared files to the app the person picks in the share sheet (read-only, only while shared). */
class ShareProvider : ContentProvider() {
    companion object {
        /** Differs per app id, so a changed version of the app can be installed next to the official one. */
        private val AUTH get() = Look.app!!.packageName + ".share"
        private fun dir(ctx: Context) = File(ctx.cacheDir, "share").apply { mkdirs() }
        /** A new folder for one share; files from more than an hour ago are removed. */
        fun fresh(ctx: Context): File {
            val now = System.currentTimeMillis()
            dir(ctx).listFiles()?.forEach { if (now - it.lastModified() > 3_600_000L) it.deleteRecursively() }
            return File(dir(ctx), now.toString()).apply { mkdirs() }
        }
        fun uri(f: File): Uri = Uri.Builder().scheme("content").authority(AUTH).appendPath(f.parentFile!!.name).appendPath(f.name).build()
    }
    /** The private file behind a share address. */
    private fun file(u: Uri): File? {
        val root = dir(context ?: return null).canonicalFile; val p = u.pathSegments
        if (p.size != 2) return null
        val f = File(File(root, p[0]), p[1]).canonicalFile
        return f.takeIf { it.isFile && it.parentFile?.parentFile == root }
    }
    override fun onCreate() = true
    override fun getType(u: Uri) = if (u.lastPathSegment?.endsWith(".dng") == true) "image/x-adobe-dng" else "image/jpeg"
    override fun openFile(u: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw SecurityException("Read only")
        return ParcelFileDescriptor.open(file(u) ?: throw java.io.FileNotFoundException(u.toString()), ParcelFileDescriptor.MODE_READ_ONLY)
    }
    override fun query(u: Uri, proj: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor {
        val cols = proj ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        val c = MatrixCursor(cols); val f = file(u) ?: return c
        c.addRow(cols.map { when (it) { OpenableColumns.DISPLAY_NAME -> f.name; OpenableColumns.SIZE -> f.length(); "mime_type" -> getType(u); else -> null } })
        return c
    }
    override fun insert(u: Uri, v: ContentValues?): Uri? = null
    override fun delete(u: Uri, s: String?, a: Array<out String>?) = 0
    override fun update(u: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0
}
