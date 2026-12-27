package com.photocamultra

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.provider.MediaStore
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Turns the photos of a timelapse into an MP4 in Movies/<folder>. Slow: call off the main thread. */
object TimelapseVideo {
    /** Best picture of a timelapse photo: its JPG, or for RAW-only photos the camera's own picture kept inside the app. */
    fun source(e: GalleryEntry, large: Boolean): Uri? = (e.jpg ?: e.orig?.takeIf { large && !e.crop && e.look.isEmpty() && e.lut.isEmpty() && e.fx.isEmpty() } ?: e.prev ?: e.dng)?.let { Uri.parse(it) }

    /** [short] = short side of the video (1080 or 2160). Returns the video, or throws with a reason. */
    fun make(ctx: Context, photos: List<Uri>, short: Int, fps: Int, folder: String, name: String, progress: (Int) -> Unit): Uri {
        require(photos.size >= 2) { "too few photos" }
        val (pw, ph) = size(ctx, photos[0]) ?: throw IllegalStateException("the first photo can't be read")
        val list = MediaCodecList(MediaCodecList.REGULAR_CODECS)
        // Never larger than the photos, and only sizes the phone can encode; steps down until one fits.
        var w = 0; var h = 0; var codec: MediaCodec? = null; var fmt: MediaFormat? = null
        search@ for (s in listOf(short, 1440, 1080, 720, 480).filter { it <= short }) {
            val k = min(1f, s / min(pw, ph).toFloat())
            w = ((pw * k) / 16).toInt() * 16; h = ((ph * k) / 16).toInt() * 16
            if (w < 64 || h < 64) continue
            for (mime in if (s > 1080) listOf("video/hevc", "video/avc") else listOf("video/avc", "video/hevc")) {
                val f = MediaFormat.createVideoFormat(mime, w, h).apply {
                    setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
                    setInteger(MediaFormat.KEY_BIT_RATE, (w.toLong() * h * fps * 0.16).toLong().coerceIn(2_000_000, 100_000_000).toInt())
                    setInteger(MediaFormat.KEY_FRAME_RATE, fps); setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
                    setInteger(MediaFormat.KEY_COLOR_STANDARD, MediaFormat.COLOR_STANDARD_BT709); setInteger(MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED); setInteger(MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_SDR_VIDEO) }
                // Several encoders may exist; some refuse a size only when started.
                for (ci in list.codecInfos) if (ci.isEncoder && ci.supportedTypes.any { it.equals(mime, true) } && runCatching { ci.getCapabilitiesForType(mime).videoCapabilities.isSizeSupported(w, h) }.getOrDefault(false)) {
                    val c = runCatching { MediaCodec.createByCodecName(ci.name) }.getOrNull() ?: continue
                    if (runCatching { c.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE); c.start() }.isSuccess) { codec = c; fmt = f; break@search }
                    c.release() } }
        }
        val c = codec ?: throw IllegalStateException("this phone has no fitting video encoder")
        val v = ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, "$name.mp4"); put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
            put(MediaStore.MediaColumns.RELATIVE_PATH, "Movies/$folder"); put(MediaStore.MediaColumns.IS_PENDING, 1) }
        val r = ctx.contentResolver; val uri = r.insert(MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), v) ?: throw IllegalStateException("can't create the file")
        try {
            r.openFileDescriptor(uri, "rw")!!.use { fd ->
                val mux = MediaMuxer(fd.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4); var track = -1; var i = 0; var sent = 0; var ended = false; val info = MediaCodec.BufferInfo(); val px = IntArray(w * h)
                try {
                    while (true) {
                        if (!ended) { val b = c.dequeueInputBuffer(10_000)
                            if (b >= 0) {
                                var bmp: Bitmap? = null
                                while (i < photos.size && bmp == null) bmp = frame(ctx, photos[i++], w, h)      // unreadable photos are skipped
                                if (bmp == null) { c.queueInputBuffer(b, 0, 0, sent * 1_000_000L / fps, MediaCodec.BUFFER_FLAG_END_OF_STREAM); ended = true }
                                else { bmp.getPixels(px, 0, w, 0, 0, w, h); bmp.recycle()
                                    fill(c.getInputImage(b)!!, px, w, h)
                                    c.queueInputBuffer(b, 0, w * h * 3 / 2, sent * 1_000_000L / fps, 0); sent++; progress(i) } } }
                        val o = c.dequeueOutputBuffer(info, 10_000)
                        if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) { track = mux.addTrack(c.outputFormat); mux.start() }
                        else if (o >= 0) {
                            if (info.size > 0 && track >= 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) mux.writeSampleData(track, c.getOutputBuffer(o)!!, info)
                            c.releaseOutputBuffer(o, false)
                            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                        }
                    }
                    mux.stop()
                } finally { runCatching { mux.release() } }
            }
            v.clear(); v.put(MediaStore.MediaColumns.IS_PENDING, 0); r.update(uri, v, null, null)
            return uri
        } catch (t: Throwable) { runCatching { r.delete(uri, null, null) }; throw t }
        finally { runCatching { c.stop() }; c.release() }
    }

    /** Decoder for one photo. */
    private fun src(ctx: Context, u: Uri) = if (u.scheme == "file") ImageDecoder.createSource(File(u.path!!)) else ImageDecoder.createSource(ctx.contentResolver, u)
    /** Width and height of a photo without reading all of it. */
    private fun size(ctx: Context, u: Uri): Pair<Int, Int>? = runCatching { var s = 0 to 0
        ImageDecoder.decodeBitmap(src(ctx, u)) { d, i, _ -> s = i.size.width to i.size.height; d.setTargetSampleSize(max(1, max(i.size.width, i.size.height) / 200)); d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE }; s }.getOrNull()

    /** The photo filling w×h (the middle of it, when the shape differs). */
    private fun frame(ctx: Context, u: Uri, w: Int, h: Int): Bitmap? = runCatching {
        val b = ImageDecoder.decodeBitmap(src(ctx, u)) { d, i, _ -> val k = max(w / i.size.width.toFloat(), h / i.size.height.toFloat())
            d.setTargetSize(max(w, (i.size.width * k).roundToInt()), max(h, (i.size.height * k).roundToInt())); d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE }
        if (b.width == w && b.height == h) b else Bitmap.createBitmap(b, (b.width - w) / 2, (b.height - h) / 2, w, h) }.getOrNull()

    /** RGB → BT.709 video levels, into whatever layout the encoder uses. */
    private fun fill(img: android.media.Image, px: IntArray, w: Int, h: Int) {
        val (yp, up, vp) = img.planes; val yb = yp.buffer; val ub = up.buffer; val vb = vp.buffer
        Par.rows(h / 2) { a, b -> for (j in a until b) for (i in 0 until w / 2) { var rs = 0; var gs = 0; var bs = 0
            for (q in 0..3) { val x = i * 2 + (q and 1); val y = j * 2 + (q shr 1); val c = px[y * w + x]; val r = c shr 16 and 255; val g = c shr 8 and 255; val l = c and 255; rs += r; gs += g; bs += l
                yb.put(y * yp.rowStride + x * yp.pixelStride, (16 + (47 * r + 157 * g + 16 * l + 128 shr 8)).toByte()) }
            ub.put(j * up.rowStride + i * up.pixelStride, (128 + (-26 * rs - 86 * gs + 112 * bs + 512 shr 10)).toByte())
            vb.put(j * vp.rowStride + i * vp.pixelStride, (128 + (112 * rs - 102 * gs - 10 * bs + 512 shr 10)).toByte()) } }
    }
}
