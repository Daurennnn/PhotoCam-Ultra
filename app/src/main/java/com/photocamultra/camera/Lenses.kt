package com.photocamultra

import android.graphics.ImageFormat
import android.graphics.Rect
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraCharacteristics.*
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.os.Build
import android.util.Range
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.roundToInt

/** One real lens as the phone describes it, with the limits the app needs. physicalId is set when it is reached through a multi-camera. */
class Lens(val openId: String, val physicalId: String?, val chars: CameraCharacteristics, val listed: Boolean) {
    val facing: Int = chars[LENS_FACING] ?: CameraMetadata.LENS_FACING_BACK
    val caps: Set<Int> = chars[REQUEST_AVAILABLE_CAPABILITIES]?.toSet() ?: emptySet()
    val manual = CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR in caps
    val raw = CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_RAW in caps
    val focal: Float = chars[LENS_INFO_AVAILABLE_FOCAL_LENGTHS]?.firstOrNull() ?: 0f
    val aperture: Float = chars[LENS_INFO_AVAILABLE_APERTURES]?.firstOrNull() ?: 0f
    /** 35 mm-equivalent focal length (computed, then snapped to the maker's figure where known). */
    var eq: Float = chars[SENSOR_INFO_PHYSICAL_SIZE]?.let {
        if (focal > 0) focal * 43.27f / hypot(it.width, it.height) else 0f
    } ?: 0f
    val isoMin: Int = chars[SENSOR_INFO_SENSITIVITY_RANGE]?.lower ?: 100
    val isoMax: Int = chars[SENSOR_INFO_SENSITIVITY_RANGE]?.upper ?: 1600
    /** Highest ISO made by real amplification in the sensor; above it the numbers are only multiplied. */
    val isoGain: Int = minOf(chars[SENSOR_MAX_ANALOG_SENSITIVITY] ?: isoMax, isoMax)
    val expMin: Long = chars[SENSOR_INFO_EXPOSURE_TIME_RANGE]?.lower ?: 100_000L
    val expMax: Long = chars[SENSOR_INFO_EXPOSURE_TIME_RANGE]?.upper ?: 100_000_000L
    val minFocus: Float = chars[LENS_INFO_MINIMUM_FOCUS_DISTANCE] ?: 0f
    val afModes: Set<Int> = chars[CONTROL_AF_AVAILABLE_MODES]?.toSet() ?: emptySet()
    val aeCompMin: Int = chars[CONTROL_AE_COMPENSATION_RANGE]?.lower ?: 0
    val aeCompMax: Int = chars[CONTROL_AE_COMPENSATION_RANGE]?.upper ?: 0
    val aeCompStep: Float = chars[CONTROL_AE_COMPENSATION_STEP]?.toFloat()?.takeIf { it > 0f } ?: (1f / 3f)   // 0 or 0/0 on cameras without compensation
    val front get() = facing == CameraMetadata.LENS_FACING_FRONT
    /** Best face finder the camera has: 2 full, 1 simple, 0 none. */
    val faceMode: Int = chars[STATISTICS_INFO_AVAILABLE_FACE_DETECT_MODES]?.maxOrNull() ?: 0
    val maxAfRegions: Int = chars[CONTROL_MAX_REGIONS_AF] ?: 0
    val maxAeRegions: Int = chars[CONTROL_MAX_REGIONS_AE] ?: 0
    val oisModes: Set<Int> = chars[LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION]?.toSet() ?: emptySet()
    val nrModes: Set<Int> = chars[NOISE_REDUCTION_AVAILABLE_NOISE_REDUCTION_MODES]?.toSet() ?: emptySet()
    val edgeModes: Set<Int> = chars[EDGE_AVAILABLE_EDGE_MODES]?.toSet() ?: emptySet()
    val shadingModes: Set<Int> = chars[STATISTICS_INFO_AVAILABLE_LENS_SHADING_MAP_MODES]?.toSet() ?: emptySet()
    val active: Rect = chars[SENSOR_INFO_ACTIVE_ARRAY_SIZE] ?: Rect(0, 0, 4000, 3000)
    val sensorOrientation: Int = chars[SENSOR_ORIENTATION] ?: 90
    /** Preview frame-rate range: keep at least 15 fps so the camera reacts quickly to the shutter. */
    val fpsRange: Range<Int>? = chars[CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES]?.filter { it.upper <= 30 }?.let { rs ->
        // At least 24 fps: phase-detect AF and AE converge per frame, so 15 fps focuses half as fast.
        rs.filter { it.lower >= 24 }.minWithOrNull(compareBy<Range<Int>>({ it.lower }, { -it.upper }))
            ?: rs.maxWithOrNull(compareBy<Range<Int>>({ it.lower }, { it.upper }))
    }

    /** Android 16: metering with a fixed ISO (1) or shutter (2); empty when the phone doesn't offer it. */
    val aePriorities: Set<Int> = if (Build.VERSION.SDK_INT < 36) emptySet() else
        runCatching { chars[CameraCharacteristics.Key("android.control.aeAvailablePriorityModes", IntArray::class.java)]?.toSet() }.getOrNull() ?: emptySet()

    /** Most photos per second the camera promises for a file format: shortest frame time plus the pause after each photo. */
    fun maxFps(raw: Boolean, jpeg: Boolean): Double = runCatching {
        val map = chars[SCALER_STREAM_CONFIGURATION_MAP]!!; var frame = 0L; var stall = 0L
        for (f in listOfNotNull(if (raw && this.raw) ImageFormat.RAW_SENSOR else null, if (jpeg || !this.raw) ImageFormat.JPEG else null)) {
            val s = map.getOutputSizes(f)!!.maxByOrNull { it.width * it.height }!!
            frame = maxOf(frame, map.getOutputMinFrameDuration(f, s)); stall = maxOf(stall, map.getOutputStallDuration(f, s)) }
        if (frame + stall <= 0) 30.0 else 1e9 / (frame + stall)
    }.getOrDefault(10.0)

    /** Battery saving: about 15–24 frames a second. */
    val ecoFps: Range<Int>? = chars[CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES]?.filter { it.upper in 15..24 }?.maxWithOrNull(compareBy<Range<Int>>({ -it.upper }, { it.lower }))

    /** Zoom range of a camera that stands for several lenses; below 1 = it reaches the wider one. */
    val zoomRatios: Range<Float>? = if (Build.VERSION.SDK_INT >= 30) runCatching { chars[CONTROL_ZOOM_RATIO_RANGE] }.getOrNull() else null

    /** The same lens reached on its own, when only that way its stabilisation can be switched (main camera of Samsung's multi-cameras). */
    var steady: Lens? = null
    /** The same lens as part of a multi-camera that other lenses here are reached through too: changing to it needs no closing and opening. */
    var twin: Lens? = null
    val key: String get() = openId + "/" + (physicalId ?: "")
    val canFocus: Boolean get() = minFocus > 0f
    /**
     * How the lens reports focus distance: 2 = calibrated dioptres, 1 = approximate, 0 = uncalibrated
     * (only 0 = infinity … minFocus = closest; the numbers are not real distances).
     */
    val focusCal: Int = chars[LENS_INFO_FOCUS_DISTANCE_CALIBRATION] ?: 0

    /** Focus distance for display: metres when the lens reports real distances, otherwise position between ∞ and closest. */
    fun distLabel(d: Float, compact: Boolean = false): String {
        if (d <= 0.001f) return "∞"
        if (focusCal == 0 || minFocus <= 0f) {
            val pct = (d / minFocus * 100).roundToInt().coerceIn(1, 100)
            return if (pct >= 100) "closest" else if (compact) "$pct%" else "$pct% to closest"
        }
        val m = 1f / d
        val t = if (m >= 10f) "${m.roundToInt()} m" else if (m >= 1f) String.format(Locale.US, "%.1f m", m) else "${(m * 100).roundToInt()} cm"
        return if (focusCal == 1) "≈$t" else t
    }
    /** Overrides the automatic label (e.g. a second front camera). */
    var name: String? = null
    val label: String
        get() = name ?: if (facing == CameraMetadata.LENS_FACING_FRONT) "Front"
        else if (eq > 0) "${eq.roundToInt()}mm" else "Cam $openId"
    val megapixels: Float get() = chars[SENSOR_INFO_PIXEL_ARRAY_SIZE]?.let { it.width * it.height / 1e6f } ?: 0f

    /** Can show a preview: leaves out depth, infrared and secure (face unlock) sensors that some phones list as cameras. */
    val usable: Boolean get() = runCatching {
        chars[SCALER_STREAM_CONFIGURATION_MAP]?.getOutputSizes(android.graphics.SurfaceTexture::class.java)?.isNotEmpty() == true &&
            CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_SECURE_IMAGE_DATA !in caps && chars[SENSOR_INFO_COLOR_FILTER_ARRANGEMENT] != 6 /* NIR */
    }.getOrDefault(false)

    /** One line about this lens for the capability report. */
    fun describe(): String = buildString {
        append(label)
        append(if (physicalId != null) "  (id $openId → $physicalId)" else "  (id $openId)")
        if (!listed) append(" hidden")
        if (raw) append(" · RAW") else append(" · no RAW")
        if (!manual) append(" · auto only")
    }
}

/** Finds the lenses of a phone: every camera, and the single lenses behind multi-cameras. */
object Lenses {
    /** [cache] remembers which hidden camera numbers exist, so later starts skip asking for all 64. */
    fun enumerate(m: CameraManager, cache: android.content.SharedPreferences? = null): List<Lens> {
        val listed = try { m.cameraIdList.toList() } catch (e: Exception) { emptyList() }
        val chars = LinkedHashMap<String, CameraCharacteristics>()
        for (id in listed) runCatching { chars[id] = m.getCameraCharacteristics(id) }

        val physOfListed = HashMap<String, String>()
        for (id in listed) {
            val c = chars[id] ?: continue
            for (p in c.physicalCameraIds) if (p !in listed) physOfListed.putIfAbsent(p, id)
        }

        val out = ArrayList<Lens>()
        for (id in listed) chars[id]?.let { out.add(Lens(id, null, it, true)) }
        for ((p, logical) in physOfListed) {
            runCatching { out.add(Lens(logical, p, m.getCameraCharacteristics(p), true)) }
        }
        // Probe hidden ids (some Samsung firmware exposes extra lenses this way).
        val known = cache?.getString("build", null)?.takeIf { it == Build.FINGERPRINT }?.let { cache.getString("hidden", "")!!.split(',').filter { s -> s.isNotEmpty() } }
        val found = ArrayList<String>()
        for (id in known ?: (0..63).map { it.toString() }) {
            if (id in listed || id in physOfListed) continue
            val c = try { m.getCameraCharacteristics(id) } catch (e: Exception) { null } ?: continue
            out.add(Lens(id, null, c, false)); found.add(id)
        }
        if (cache != null && known == null) cache.edit().putString("build", Build.FINGERPRINT).putString("hidden", found.joinToString(",")).apply()

        // Remove duplicates: same facing and focal length (keep the first, i.e. directly listed ones).
        val result = ArrayList<Lens>()
        for (l in out) {
            if (!l.usable) continue
            val dup = result.firstOrNull { it.facing == l.facing && kotlin.math.abs(it.eq - l.eq) < 1f &&
                    it.chars[SENSOR_INFO_PIXEL_ARRAY_SIZE] == l.chars[SENSOR_INFO_PIXEL_ARRAY_SIZE] }
            if (dup == null) result.add(l) else if (dup.oisModes.size < 2 && l.oisModes.size > 1 && l.physicalId != null && l.raw == dup.raw && l.manual == dup.manual) { l.eq = dup.eq; dup.steady = l }
        }
        // A lens that is listed on its own, but is also part of a camera through which others are reached.
        for (o in result.filter { it.physicalId != null }.map { it.openId }.toSet()) { val phys = chars[o]?.physicalCameraIds ?: continue
            for (l in result) if (l.physicalId == null && l.openId != o && l.openId in phys) runCatching { val t = Lens(o, l.openId, l.chars, true); if (t.raw == l.raw) l.twin = t } }
        nameLenses(result)
        for (l in result) l.twin?.let { it.eq = l.eq; it.name = l.name }
        for (l in result) l.steady?.let { it.eq = l.eq; it.name = l.name }
        return result.sortedWith(compareBy({ if (it.facing == CameraMetadata.LENS_FACING_FRONT) 1 else 0 }, { it.eq }, { -it.megapixels }))
    }

    /** Samsung's published focal lengths (the sensor-size maths lands a few mm off), and distinct front-camera names. */
    private val KNOWN = mapOf(
        "SM-S938" to Pair(floatArrayOf(13f, 24f, 67f, 111f), 26f),   // Galaxy S25 Ultra
        "SM-S928" to Pair(floatArrayOf(13f, 24f, 67f, 111f), 26f),   // Galaxy S24 Ultra
        "SM-S918" to Pair(floatArrayOf(13f, 23f, 69f, 230f), 26f)    // Galaxy S23 Ultra
    )

    /** Names lenses by focal length (Ultrawide, Wide, Tele …). */
    private fun nameLenses(ls: List<Lens>) {
        val known = KNOWN.entries.firstOrNull { Build.MODEL.startsWith(it.key) }?.value
        if (known != null) for (l in ls) {
            if (l.eq <= 0f) continue
            if (l.facing == CameraMetadata.LENS_FACING_BACK) {
                known.first.minByOrNull { kotlin.math.abs(it - l.eq) }?.let { if (kotlin.math.abs(it - l.eq) / it < 0.2f) l.eq = it }
            } else if (l.facing == CameraMetadata.LENS_FACING_FRONT && kotlin.math.abs(known.second - l.eq) / known.second < 0.25f) l.eq = known.second
        }
        val fronts = ls.filter { it.facing == CameraMetadata.LENS_FACING_FRONT }.sortedByDescending { it.megapixels }
        if (fronts.size > 1) fronts.forEachIndexed { i, l ->
            l.name = (if (i == 0) "Front" else "Front ${i + 1}") + String.format(Locale.US, " %.0fMP", l.megapixels)
        }
    }

    /** Name of Android's hardware level. */
    private fun hwLevel(v: Int?) = when (v) {
        CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_LEGACY -> "LEGACY"
        CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED -> "LIMITED"
        CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_FULL -> "FULL"
        CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_3 -> "LEVEL_3"
        CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_EXTERNAL -> "EXTERNAL"
        null -> "?"
        else -> v.toString()
    }

    /** Name of a camera capability. */
    private fun capName(c: Int) = when (c) {
        0 -> "BACKWARD_COMPATIBLE"; 1 -> "MANUAL_SENSOR"; 2 -> "MANUAL_POST_PROCESSING"; 3 -> "RAW"
        4 -> "PRIVATE_REPROCESSING"; 5 -> "READ_SENSOR_SETTINGS"; 6 -> "BURST_CAPTURE"; 7 -> "YUV_REPROCESSING"
        8 -> "DEPTH_OUTPUT"; 9 -> "HIGH_SPEED_VIDEO"; 10 -> "MOTION_TRACKING"; 11 -> "LOGICAL_MULTI_CAMERA"
        12 -> "MONOCHROME"; 13 -> "SECURE_IMAGE_DATA"; 14 -> "SYSTEM_CAMERA"; 15 -> "OFFLINE_PROCESSING"
        16 -> "ULTRA_HIGH_RESOLUTION_SENSOR"; 17 -> "REMOSAIC_REPROCESSING"; 18 -> "DYNAMIC_RANGE_TEN_BIT"
        19 -> "STREAM_USE_CASE"; 20 -> "COLOR_SPACE_PROFILES"
        else -> "CAP_$c"
    }

    /** Name of the Bayer pattern. */
    private fun cfa(v: Int?) = when (v) { 0 -> "RGGB"; 1 -> "GRBG"; 2 -> "GBRG"; 3 -> "BGGR"; 4 -> "RGB"; 5 -> "MONO"; 6 -> "NIR"; else -> "?" }

    /**
     * Dual gain (Samsung: Smart-ISO Pro, also DCG): the sensor reads every pixel with two gains and joins them to 12 bits
     * or more. Apps can't switch it on with the standard camera interface; it shows only in RAW values above 10 bits.
     */
    fun dualGain(c: CameraCharacteristics, bits: Int): String {
        val names = (c.keys.map { it.name } + c.availableCaptureRequestKeys.map { it.name }).filter { Regex("dcg|dual.?gain|smart.?iso|conversion.?gain|ssm|12.?bit", RegexOption.IGNORE_CASE).containsMatchIn(it) && !it.startsWith("android.") }
        return "Dual gain: " + (if (bits > 10) "RAW has $bits bits, so the camera may be using it" else "not given to apps (RAW has $bits bits)") + if (names.isNotEmpty()) " · maker's own keys: $names" else ""
    }

    /** The capability report: what the phone lets apps do, per lens. */
    fun report(m: CameraManager): String = buildString {
        appendLine("PhotoCam Ultra capability report")
        appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE}), Android ${Build.VERSION.RELEASE} / SDK ${Build.VERSION.SDK_INT}")
        appendLine("Build: ${Build.DISPLAY}")
        val listed = try { m.cameraIdList.toList() } catch (e: Exception) { emptyList() }
        appendLine("Listed camera IDs: $listed")
        if (CameraController.lastTimes.isNotEmpty()) appendLine("Lens changes: " + CameraController.lastTimes.joinToString(" · "))
        val all = LinkedHashMap<String, CameraCharacteristics>()
        for (i in 0..63) {
            val id = i.toString()
            runCatching { all[id] = m.getCameraCharacteristics(id) }
        }
        for (id in listed) if (id !in all) runCatching { all[id] = m.getCameraCharacteristics(id) }
        val extra = all.keys.filter { it !in listed }
        appendLine("IDs with readable characteristics but not listed: $extra")
        appendLine()
        for ((id, c) in all) {
            val lens = Lens(id, null, c, id in listed)
            val caps = lens.caps
            append("== Camera $id")
            append(if (id in listed) " (listed)" else " (not listed / physical or hidden)")
            if (c.physicalCameraIds.isNotEmpty()) append(", logical → physical ${c.physicalCameraIds}")
            appendLine(" ==")
            appendLine("Facing: " + when (lens.facing) { 0 -> "front"; 1 -> "back"; else -> "external" } +
                    " · Hardware level: " + hwLevel(c[INFO_SUPPORTED_HARDWARE_LEVEL]))
            appendLine("Capabilities: " + caps.sorted().joinToString { capName(it) })
            val ss = c[SENSOR_INFO_PHYSICAL_SIZE]
            appendLine(String.format(Locale.US, "Lens: %.2f mm (≈%.0f mm eq) · f/%.2f · sensor %s mm · orientation %d°",
                lens.focal, lens.eq, lens.aperture, ss?.let { String.format(Locale.US, "%.2f×%.2f", it.width, it.height) } ?: "?",
                lens.sensorOrientation))
            appendLine("Pixel array: ${c[SENSOR_INFO_PIXEL_ARRAY_SIZE]} · Active: ${lens.active.width()}x${lens.active.height()}")
            appendLine("Exposure: ${fmtShutter(lens.expMin)} … ${fmtShutter(lens.expMax)}  (${lens.expMin} ns … ${lens.expMax} ns)")
            appendLine("Max frame duration: ${c[SENSOR_INFO_MAX_FRAME_DURATION]?.let { fmtShutter(it) } ?: "?"}")
            appendLine("ISO: ${lens.isoMin} … ${lens.isoMax} · analog max ${c[SENSOR_MAX_ANALOG_SENSITIVITY] ?: "?"}")
            val wl = c[SENSOR_INFO_WHITE_LEVEL]
            val bits = if (wl != null && wl > 0) ceil(ln(wl + 1.0) / ln(2.0)).toInt() else 0
            appendLine(dualGain(c, bits))
            appendLine(String.format(Locale.US, "Fastest burst: RAW %.1f/s · RAW+JPG %.1f/s · JPG %.1f/s", lens.maxFps(true, false), lens.maxFps(true, true), lens.maxFps(false, true)))
            appendLine("Fixed-ISO / fixed-shutter metering (Android 16): " + if (lens.aePriorities.any { it > 0 }) "yes" else "no")
            appendLine("RAW: white level ${wl ?: "?"} (≈$bits-bit) · black ${c[SENSOR_BLACK_LEVEL_PATTERN]} · CFA ${cfa(c[SENSOR_INFO_COLOR_FILTER_ARRANGEMENT])}")
            lens.zoomRatios?.let { appendLine("Zoom range: ${it.lower}× … ${it.upper}×" + if (c.physicalCameraIds.size > 1) " across ${c.physicalCameraIds.size} lenses (used for continuous zoom)" else "") }
            val map = c[SCALER_STREAM_CONFIGURATION_MAP]
            if (map != null) {
                fun sizes(f: Int) = runCatching { map.getOutputSizes(f)?.sortedByDescending { it.width * it.height }?.take(4)?.joinToString() }.getOrNull() ?: "none"
                appendLine("RAW_SENSOR sizes: ${sizes(ImageFormat.RAW_SENSOR)}")
                appendLine("RAW10: ${sizes(ImageFormat.RAW10)} · RAW12: ${sizes(ImageFormat.RAW12)}")
                appendLine("JPEG sizes: ${sizes(ImageFormat.JPEG)}")
                appendLine("YUV sizes: ${sizes(ImageFormat.YUV_420_888)}")
                runCatching {
                    val raws = map.getOutputSizes(ImageFormat.RAW_SENSOR)
                    val big = raws?.maxByOrNull { it.width * it.height }
                    if (big != null) appendLine("RAW min frame duration @ $big: ${fmtShutter(map.getOutputMinFrameDuration(ImageFormat.RAW_SENSOR, big))}")
                }
            }
            if (Build.VERSION.SDK_INT >= 31) {
                val mr = c[SCALER_STREAM_CONFIGURATION_MAP_MAXIMUM_RESOLUTION]
                appendLine("Max-resolution mode RAW: " + (mr?.let { runCatching { it.getOutputSizes(ImageFormat.RAW_SENSOR)?.joinToString() }.getOrNull() } ?: "not offered"))
            }
            appendLine("Focus distance calibration: " + when (lens.focusCal) { 2 -> "calibrated"; 1 -> "approximate"; else -> "uncalibrated (relative units)" })
            appendLine(String.format(Locale.US, "Min focus: %.2f dpt (%s) · AF modes %s", lens.minFocus,
                if (lens.minFocus > 0) String.format(Locale.US, "%.1f cm", 100f / lens.minFocus) else "fixed", lens.afModes.sorted()))
            appendLine("AE comp: ${lens.aeCompMin}..${lens.aeCompMax} × ${c[CONTROL_AE_COMPENSATION_STEP]} · FPS ranges ${c[CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES]?.joinToString()}")
            appendLine("OIS modes ${lens.oisModes.sorted()} · NR modes ${lens.nrModes.sorted()} · Edge ${lens.edgeModes.sorted()} · Shading map ${lens.shadingModes.sorted()}")
            appendLine("Max regions AE/AWB/AF: ${c[CONTROL_MAX_REGIONS_AE]}/${c[CONTROL_MAX_REGIONS_AWB]}/${c[CONTROL_MAX_REGIONS_AF]}")
            val vendor = c.keys.map { it.name }.filter { !it.startsWith("android.") }
            appendLine("Vendor characteristic keys (${vendor.size}): " + vendor.take(80).joinToString())
            val vreq = c.availableCaptureRequestKeys.map { it.name }.filter { !it.startsWith("android.") }
            appendLine("Vendor request keys (${vreq.size}): " + vreq.take(80).joinToString())
            appendLine()
        }
    }
}

/** Nanoseconds as 1/250 or 2 s. */
fun fmtShutter(ns: Long): String {
    val s = ns / 1e9
    return if (s >= 0.3) {
        val v = String.format(Locale.US, if (s >= 10) "%.0f" else "%.1f", s)
        v.removeSuffix(".0") + "\""
    } else {
        val d = 1.0 / s
        "1/" + if (d >= 10) d.roundToInt().toString() else String.format(Locale.US, "%.1f", d).removeSuffix(".0")
    }
}
