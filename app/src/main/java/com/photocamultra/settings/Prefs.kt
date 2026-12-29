package com.photocamultra

import android.content.Context
import android.content.SharedPreferences
import android.hardware.camera2.CameraMetadata

/** Exposure modes: who chooses shutter and ISO. */
enum class ExpMode(val label: String) { P("P"), S("S"), ISO("ISO"), M("M") }

/** Drive modes: what one press of the shutter does. */
enum class Drive(val label: String, val long: String) {
    SINGLE("Single", "Single"), AEB("AEB", "Auto exposure bracketing (AEB)"), FOCUS("Focus", "Focus bracketing"),
    INTERVAL("Interval", "Interval shooting / timelapse"), CLEAN("HDR", "HDR merge (Clean Merge)"),
    ND("ND", "ND / long exposure (stacked)"), TRAILS("Trails", "Light trails"), MULTI("Multi", "Multiple exposure"),
    NIGHT("Night", "Night sky stack"), TRIGGER("Trigger", "Motion / lightning trigger"),
    LOWNOISE("Low noise", "Low noise (multi-frame)"), DETAIL("High-res", "High resolution (multi-shot)")
}

/** Which files a photo becomes. */
enum class Format(val label: String, val raw: Boolean, val jpeg: Boolean) {
    RAW_JPG("RAW+JPG", true, true), RAW("RAW", true, false), JPG("JPG", false, true)
}

/** Shape of the photo, long side to short side. */
enum class Ratio(val label: String, val long: Int, val short: Int) {
    R4_3("4:3", 4, 3), R3_2("3:2", 3, 2), R5_4("5:4", 5, 4), R1_1("1:1", 1, 1),
    R16_9("16:9", 16, 9), R2_1("2:1", 2, 1), XPAN("65:24", 65, 24);

    val value: Float get() = long.toFloat() / short
}

/** Composition guides. */
enum class Guide(val label: String) {
    NONE("Off"), THIRDS("Thirds"), THIRDS_DIAG("Thirds + diagonals"), PHI("Golden ratio"),
    GRID4("4×4 grid"), DIAGONALS("Diagonals"), SPIRAL1("Golden spiral 1"), SPIRAL2("Golden spiral 2"),
    SPIRAL3("Golden spiral 3"), SPIRAL4("Golden spiral 4"), TRIANGLES("Golden triangles 1"),
    TRIANGLES_M("Golden triangles 2"), ARMATURE("Dynamic symmetry"), CENTER("Center cross"), SQUARE("Center square")
}

/** What a volume key or gesture can do. */
enum class Action(val label: String) {
    NONE("None"), SHUTTER("Shutter"), NEXT_LENS("Next lens"), PREV_LENS("Previous lens"),
    EV_UP("EV +1/3"), EV_DOWN("EV −1/3"), TOGGLE_ZEBRA("Zebra on/off"), TOGGLE_FALSE_COLOR("False color on/off"),
    TOGGLE_PEAKING("Peaking on/off"), TOGGLE_FOCUS("Focus mode AF-C / AF-S / MF"), CYCLE_METERING("Next metering mode"), RESET_ZOOM("Reset crop zoom"), CYCLE_GUIDE("Next guide"), CYCLE_MODE("Next mode"),
    CYCLE_DRIVE("Next drive mode"), CYCLE_RATIO("Next ratio"), TOGGLE_CROP("Crop on/off"), TOGGLE_TIMER("Self-timer on/off"),
    OPEN_GALLERY("Open gallery"), TOGGLE_HISTOGRAM("Scope on/off"), TOGGLE_LEVEL("Level on/off")
}

/** Defaults: only the volume keys fire the shutter; every other gesture is off until set in Settings → Hotkeys. */
enum class Hotkey(val label: String, val def: Action) {
    VOL_UP("Volume up", Action.SHUTTER),
    VOL_DOWN("Volume down", Action.SHUTTER),
    VOL_UP_LONG("Volume up – long press", Action.NONE),
    VOL_DOWN_LONG("Volume down – long press", Action.NONE),
    VOL_UP_DOUBLE("Volume up – double press", Action.NONE),
    VOL_DOWN_DOUBLE("Volume down – double press", Action.NONE),
    DOUBLE_TAP("Double-tap viewfinder", Action.NONE),
    SWIPE_LEFT("Swipe left", Action.NONE),
    SWIPE_RIGHT("Swipe right", Action.NONE),
    SWIPE_UP("Swipe up", Action.NONE),
    SWIPE_DOWN("Swipe down", Action.NONE)
}

val AWB_MODES = listOf(
    CameraMetadata.CONTROL_AWB_MODE_AUTO to "AWB",
    CameraMetadata.CONTROL_AWB_MODE_DAYLIGHT to "Day",
    CameraMetadata.CONTROL_AWB_MODE_CLOUDY_DAYLIGHT to "Cloud",
    CameraMetadata.CONTROL_AWB_MODE_SHADE to "Shade",
    CameraMetadata.CONTROL_AWB_MODE_INCANDESCENT to "Tung",
    CameraMetadata.CONTROL_AWB_MODE_FLUORESCENT to "Fluo"
)

val PEAK_COLORS = listOf(0xFFFF1744.toInt() to "Red", 0xFF00E676.toInt() to "Green", 0xFF2979FF.toInt() to "Blue",
    0xFFFFEA00.toInt() to "Yellow", 0xFFFFFFFF.toInt() to "White")

/**
 * The file with the settings. Up to 0.69 the app was called RAW Lab and the files had its name: the first start of a newer
 * version copies the old file over and deletes it.
 */
fun settingsFile(ctx: Context, name: String = "photocam", old: String = "rawlab"): SharedPreferences {
    val dir = java.io.File(ctx.dataDir, "shared_prefs"); val sp = ctx.getSharedPreferences(name, Context.MODE_PRIVATE)
    if (!java.io.File(dir, "$old.xml").exists() || java.io.File(dir, "$name.xml").exists()) return sp
    val ok = sp.edit().apply { for ((k, v) in ctx.getSharedPreferences(old, Context.MODE_PRIVATE).all) when (v) {
        is Int -> putInt(k, v); is Long -> putLong(k, v); is Float -> putFloat(k, v); is Boolean -> putBoolean(k, v); is String -> putString(k, v)
        is Set<*> -> putStringSet(k, v.filterIsInstance<String>().toSet()) } }.commit()
    if (ok) ctx.deleteSharedPreferences(old)
    return sp
}

/**
 * All settings. A field here = one stored value with its default. Three lists decide what happens to it elsewhere:
 * [shooting] (put back by the reset button), Presets.EXCLUDE (not part of a saved setup), and Help (explanation).
 */
class Prefs(ctx: Context) {
    private val sp = settingsFile(ctx)
    init { Look.app = ctx.applicationContext; if (java.io.File(ctx.dataDir, "shared_prefs/nex.xml").exists()) ctx.deleteSharedPreferences("nex") }          // left by a function that is gone

    /** Reads a number. */
    private fun gi(k: String, d: Int) = sp.getInt(k, d)
    /** Stores a number. */
    private fun si(k: String, v: Int) = sp.edit().putInt(k, v).apply()
    /** Reads on / off. */
    private fun gb(k: String, d: Boolean) = sp.getBoolean(k, d)
    /** Stores on / off. */
    private fun sb(k: String, v: Boolean) = sp.edit().putBoolean(k, v).apply()
    /** Reads text. */
    private fun gs(k: String, d: String?) = sp.getString(k, d)
    /** Stores text. */
    private fun ss(k: String, v: String?) = sp.edit().putString(k, v).apply()
    /** Reads one of several choices by name; an unknown name gives the default. */
    private inline fun <reified E : Enum<E>> ge(k: String, d: E): E =
        gs(k, null)?.let { n -> enumValues<E>().firstOrNull { it.name == n } } ?: d

    var format: Format get() = ge("format", Format.RAW_JPG); set(v) = ss("format", v.name)
    var jpegQuality: Int get() = gi("jpegQ", 95); set(v) = si("jpegQ", v)
    var jpegProc: Int get() = gi("jpegProc", 0); set(v) = si("jpegProc", v)
    var ratio: Ratio get() = ge("ratio", Ratio.R4_3); set(v) = ss("ratio", v.name)
    var cropOn: Boolean get() = gb("cropOn", false); set(v) = sb("cropOn", v)
    var folderName: String get() = gs("folder", "PhotoCam Ultra") ?: "PhotoCam Ultra"; set(v) = ss("folder", v)
    var treeUri: String? get() = gs("tree", null); set(v) = ss("tree", v)
    var prefix: String get() = gs("prefix", "PCU") ?: "PCU"; set(v) = ss("prefix", v)
    var shutterSound: Boolean get() = gb("sound", true); set(v) = sb("sound", v)
    var soundStyle: Int get() = gi("soundStyle", if (shutterSound) Sounds.MECHANICAL else Sounds.OFF); set(v) = si("soundStyle", v)
    var haptics: Boolean get() = gb("haptics", true); set(v) = sb("haptics", v)

    var mode: ExpMode get() = ge("mode", ExpMode.P); set(v) = ss("mode", v.name)
    var drive: Drive get() = ge("drive", Drive.SINGLE); set(v) = ss("drive", v.name)
    var timer: Int get() = gi("timer", 0); set(v) = si("timer", v)
    var iso: Int get() = gi("iso", 100); set(v) = si("iso", v)
    var expNs: Long get() = sp.getLong("exp", 8_000_000L); set(v) = sp.edit().putLong("exp", v).apply()
    var evThirds: Int get() = gi("ev", 0); set(v) = si("ev", v)
    /** 0 = AF-C, 1 = AF-S, 2 = MF */
    var focusMode: Int get() = gi("focusMode", 0); set(v) = si("focusMode", v)
    var manualFocus: Boolean get() = focusMode == 2; set(v) { focusMode = if (v) 2 else 0 }
    /** 0 = matrix (whole frame), 1 = center-weighted, 2 = spot */
    var metering: Int get() = gi("metering", 0); set(v) = si("metering", v)
    /** Focus area: 0 = wide (camera decides), 1 = zone, 2 = spot */
    /** AF-C area when no focus point is set: 0 = center, 1 = matrix (camera decides), 2 = face priority */
    var look: Look get() = gs("lookName", null)?.let { Look.of(it) } ?: Look.ofOldNumber(gi("look", 0)); set(v) = ss("lookName", v.name)
    // Film effects (FilmFx): 0 as the film, 1 off, 2 light, 3 medium, 4 strong; leak and dust: 0 off, 1, 2
    var fxOn: Boolean get() = gb("fxOn", true); set(v) = sb("fxOn", v)
    var fxGrain: Int get() = gi("fxGrain", 0); set(v) = si("fxGrain", v)
    var fxHalation: Int get() = gi("fxHalation", 0); set(v) = si("fxHalation", v)
    var fxGlow: Int get() = gi("fxGlow", 0); set(v) = si("fxGlow", v)
    var fxVignette: Int get() = gi("fxVignette", 0); set(v) = si("fxVignette", v)
    var fxLeak: Int get() = gi("fxLeak", 0); set(v) = si("fxLeak", v)
    var fxDust: Int get() = gi("fxDust", 0); set(v) = si("fxDust", v)
    var fxDate: Boolean get() = gb("fxDate", false); set(v) = sb("fxDate", v)

    var trackSticky: Boolean get() = gb("trackSticky", false); set(v) = sb("trackSticky", v)
    var soundOn: Boolean get() = gb("soundOn", true); set(v) = sb("soundOn", v)
    var aebMerge: Boolean get() = gb("aebMerge", true); set(v) = sb("aebMerge", v)
    var fbMerge: Boolean get() = gb("fbMerge", true); set(v) = sb("fbMerge", v)
    var themeColor: Int get() = gi("themeColor", 0); set(v) = si("themeColor", v)
    /** MF: zoom in automatically while turning the focus wheel. */
    /** Imported LUT in use ("" = none; then the look applies). */
    var activeLut: String get() = gs("activeLut", "") ?: ""; set(v) = ss("activeLut", v)
    /** Built-in looks hidden from the filter button (names, comma-separated). */
    var hiddenLooks: Set<String> get() = (gs("hiddenLooks", "") ?: "").split(',').filter { it.isNotBlank() }.toSet(); set(v) = ss("hiddenLooks", v.joinToString(","))
    /** Filters kept off the filter button: built-in looks by name, personal LUTs as "lut:name". */
    fun isHidden(id: String) = id in hiddenLooks
    /** Hides a filter from the strip or shows it again. */
    fun setHidden(id: String, hidden: Boolean) { hiddenLooks = if (hidden) hiddenLooks + id else hiddenLooks - id }
    var mfMagnify: Boolean get() = gb("mfMagnify", false); set(v) = sb("mfMagnify", v)
    var corners: Int get() = gi("corners", Theme.CORNER_DEFAULT); set(v) = si("corners", v)
    var focusArea: Int get() = gi("afcArea", 1); set(v) = si("afcArea", v)
    /** Spot metering follows the focus point (true) or has its own point (false). */
    var spotLinked: Boolean get() = gb("spotLinked", true); set(v) = sb("spotLinked", v)
    var facePriority: Boolean get() = gb("facePrio", true); set(v) = sb("facePrio", v)
    var zoom: Float get() = sp.getFloat("zoom", 1f); set(v) = sp.edit().putFloat("zoom", v).apply()
    var wbManual: Boolean get() = gb("wbManual", false); set(v) = sb("wbManual", v)
    var wbKelvin: Int get() = gi("wbK", 5500); set(v) = si("wbK", v)
    var wbTint: Int get() = gi("wbT", 0); set(v) = si("wbT", v)
    var focusD: Float get() = sp.getFloat("focusD", 0f); set(v) = sp.edit().putFloat("focusD", v).apply()
    var awb: Int get() = gi("awb", CameraMetadata.CONTROL_AWB_MODE_AUTO); set(v) = si("awb", v)
    var ois: Boolean get() = gb("ois", true); set(v) = sb("ois", v)
    var lensKey: String? get() = gs("lens", null); set(v) = ss("lens", v)

    var zebra: Boolean get() = gb("zebra", false); set(v) = sb("zebra", v)
    var zebraPct: Int get() = gi("zebraPct", 95); set(v) = si("zebraPct", v)
    var falseColor: Boolean get() = gb("fc", false); set(v) = sb("fc", v)
    var peaking: Boolean get() = gb("peak", true); set(v) = sb("peak", v)
    var peakAlways: Boolean get() = gb("peakAlways", false); set(v) = sb("peakAlways", v)
    var peakSens: Int get() = gi("peakSens", 1); set(v) = si("peakSens", v)
    var peakColor: Int get() = gi("peakColor", 0); set(v) = si("peakColor", v)
    /** Whether the scope chosen in [scope] is shown. */
    var histogram: Boolean get() = gb("hist", true); set(v) = sb("hist", v)
    var scope: Scope get() = Scope.values().getOrElse(gi("scope", 0)) { Scope.HISTOGRAM }; set(v) = si("scope", v.ordinal)
    var level: Boolean get() = gb("level", true); set(v) = sb("level", v)
    var guide: Guide get() = ge("guide", Guide.THIRDS); set(v) = ss("guide", v.name)
    var guideOpacity: Int get() = gi("guideOp", 55); set(v) = si("guideOp", v)

    var aebFrames: Int get() = gi("aebN", 3); set(v) = si("aebN", v)
    var aebStepThirds: Int get() = gi("aebStep", 3); set(v) = si("aebStep", v)
    var fbCount: Int get() = gi("fbN", 10); set(v) = si("fbN", v)
    var fbStepCenti: Int get() = gi("fbStep", 10); set(v) = si("fbStep", v)
    var fbTowardNear: Boolean get() = gb("fbNear", false); set(v) = sb("fbNear", v)
    var intervalSec: Int get() = gi("intSec", 5); set(v) = si("intSec", v)
    /** Seconds of inactivity before the screen sleeps during an interval; 0 = never. */
    var sleepAfterSec: Int get() = gi("sleepAfter", 15); set(v) = si("sleepAfter", v)
    var durationMin: Int get() = gi("durMin", 10); set(v) = si("durMin", v)

    var lrSend: Int get() = gi("lrSend", 0); set(v) = si("lrSend", v)
    /** Show crop focal lengths (28, 35, 50…) between the real lenses in the lens strip. */
    var cropInStrip: Boolean get() = gb("cropStrip", true); set(v) = sb("cropStrip", v)
    /** true = Dazz-style frame inside the full view; false = the preview zooms in to the crop. */
    var cropFrame: Boolean get() = gb("cropFrame", true); set(v) = sb("cropFrame", v)

    var tutorialSeen: Boolean get() = gb("tutorialSeen", false); set(v) = sb("tutorialSeen", v)
    /** Focus zoom: how many times closer. */
    var focusZoom: Int get() = gi("focusZoom", 5); set(v) = si("focusZoom", v)
    /** The two button rows under the picture are hidden, so the wheels are bigger. */
    var menuHidden: Boolean get() = gb("menuHidden", false); set(v) = sb("menuHidden", v)
    /** Pinch moves on to the next real lens instead of only cropping. */
    val pinchLens: Boolean get() = pinchMode > 0
    /** Pinch zoom: 0 crops the lens in use, 1 changes to the next lens, 2 runs through all lenses without stopping. */
    var pinchMode: Int get() = gi("pinchZoom", 2); set(v) = si("pinchZoom", v)
    /** Crops are shown as a frame in the whole picture (Dazz style). Continuous zoom always enlarges the picture instead. */
    val framed: Boolean get() = cropFrame && pinchMode != 2
    /** Live picture in every square of the filter strip. */
    var filterPreviews: Boolean get() = gb("filterPrev", true); set(v) = sb("filterPrev", v)
    var eco: Boolean get() = gb("eco", false); set(v) = sb("eco", v)
    /** Offer battery saving at the start when the phone itself is saving power. */
    var ecoAsk: Boolean get() = gb("ecoAsk", true); set(v) = sb("ecoAsk", v)
    /** Battery saving: seconds without a touch before the camera pauses; 0 = never. */
    var ecoPauseSec: Int get() = gi("ecoPause", 60); set(v) = si("ecoPause", v)

    // Merge modes
    var mergeFrames: Int get() = gi("mergeN", 8); set(v) = si("mergeN", v)
    var mergeEvThirds: Int get() = gi("mergeEv", -3); set(v) = si("mergeEv", v)
    /** Clean Merge exposures in thirds of a stop against the meter; highlights MergePlan.AUTO = from the preview. */
    var drHiEv: Int get() = gi("drHiEv", gi("drHigh", -1).let { if (it < 0) MergePlan.AUTO else -3 * it }); set(v) = si("drHiEv", v)
    var drLoEv: Int get() = gi("drLoEv", (3 * gi("drShadow", 0)).coerceAtLeast(3)); set(v) = si("drLoEv", v)
    /** Clean Merge frames: 0 = worked out from the two settings above. */
    var drFrames: Int get() = gi("drFrames", 0); set(v) = si("drFrames", v)
    var mergeAlign: Boolean get() = gb("mergeAlign", true); set(v) = sb("mergeAlign", v)
    var mergeGhost: Int get() = gi("mergeGhost", 1); set(v) = si("mergeGhost", v)
    var ndStops: Int get() = gi("ndStops", 4); set(v) = si("ndStops", v)
    /** ND by total time in seconds; 0 = by stops. */
    /** ND total time in ms (0 = use stops). Set on the ND TOTAL wheel. */
    var ndTotalMs: Int get() = gi("ndTotalMs", gi("ndTotal", 0) * 1000); set(v) = si("ndTotalMs", v)
    var trailsSec: Int get() = gi("trailsSec", 30); set(v) = si("trailsSec", v)
    var multiFrames: Int get() = gi("multiN", 2); set(v) = si("multiN", v)
    var multiBlend: Int get() = gi("multiBlend", 0); set(v) = si("multiBlend", v)
    /** Night: seconds of light collected in all; the app fills them with frames as long as the lens allows. */
    var nightSec: Int get() = gi("nightSec", 15); set(v) = si("nightSec", v)
    var nightAlign: Boolean get() = gb("nightAlign", false); set(v) = sb("nightAlign", v)
    /** 0 = motion, 1 = lightning / flash, 2 = both */
    var trigType: Int get() = gi("trigType", 0); set(v) = si("trigType", v)
    var trigSens: Int get() = gi("trigSens", 1); set(v) = si("trigSens", v)
    var trigShots: Int get() = gi("trigShots", 1); set(v) = si("trigShots", v)
    /** Holy-grail timelapse: exposure changes at most 1/6 stop per frame. */
    var tlSmooth: Boolean get() = gb("tlSmooth", true); set(v) = sb("tlSmooth", v)
    var rawReadout: Boolean get() = gb("rawReadout", true); set(v) = sb("rawReadout", v)

    // HDR merge: Clean Merge and exposure bracketing (see MergeOpts, MergePlan)
    /** Bits per pixel of every merged file: 16, 14 or 12. */
    var mergeBits: Int get() = gi("mergeBits", 16); set(v) = si("mergeBits", v)
    /** Lining up: true = tile by tile, false = whole frames only. */
    var mergeFine: Boolean get() = gb("mergeFine", true); set(v) = sb("mergeFine", v)
    /** 0 smooth, 1 normal, 2 cleanest. */
    var hdrBlend: Int get() = gi("hdrBlend", 1); set(v) = si("hdrBlend", v)
    /** Largest exposure step between two frames, in EV. */
    var hdrStep: Int get() = gi("hdrStep", 2); set(v) = si("hdrStep", v)
    /** Longest single frame when handheld: 1/x s. */
    var hdrHand: Int get() = gi("hdrHand", 15); set(v) = si("hdrHand", v)
    /** Bright frames at the time limit use a higher ISO instead of more frames at the lowest one. */
    var dualGain: Boolean get() = gb("dualGain", true); set(v) = sb("dualGain", v)
    /** Merged file opens: 0 as metered, 1 one stop darker, 2 with all highlights visible. */
    var hdrOpen: Int get() = gi("hdrOpen", 0); set(v) = si("hdrOpen", v)
    var hdrKeep: Boolean get() = gb("hdrKeep", false); set(v) = sb("hdrKeep", v)

    /** Light trails: how bright moving lights get (0 soft, 1 normal, 2 bright) and frame time from the app or the wheels. */
    var trailLight: Int get() = gi("trailLight", 1); set(v) = si("trailLight", v)
    var trailAuto: Boolean get() = gb("trailAuto", true); set(v) = sb("trailAuto", v)
    var nightStars: Boolean get() = gb("nightStars", true); set(v) = sb("nightStars", v)
    var detailFrames: Int get() = gi("detailN", 12); set(v) = si("detailN", v)
    /** Timelapse video: 0 off, 1 Full HD, 2 4K. */
    var tlVideo: Int get() = gi("tlVideo", 1); set(v) = si("tlVideo", v)
    var tlFps: Int get() = gi("tlFps", 25); set(v) = si("tlFps", v)

    /** Burst: photos per second, 0 = as fast as the phone can. */
    var burstFps: Int get() = gi("burstFps", 0); set(v) = si("burstFps", v)
    /** Burst leaves the JPG out when RAW is on, which most phones can shoot faster. */
    /** After a RAW-only burst: make the JPGs from the RAW files. */
    var burstJpg: Boolean get() = gb("burstJpg", false); set(v) = sb("burstJpg", v)
    var burstRawOnly: Boolean get() = gb("burstRawOnly", true); set(v) = sb("burstRawOnly", v)
    /** RAW frames are kept ready all the time, so the photo is from the moment of the press. */
    var instant: Boolean get() = gb("instant", false); set(v) = sb("instant", v)
    /** Wide AF area: show the places in focus. */
    var afDots: Boolean get() = gb("afDots", true); set(v) = sb("afDots", v)
    /** DNGs carry a full-size JPEG, for galleries that show only that. */
    var bigPreview: Boolean get() = gb("bigPreview", true); set(v) = sb("bigPreview", v)
    /** RAW files packed without loss. */
    var rawPacked: Boolean get() = gb("rawPacked", true); set(v) = sb("rawPacked", v)
    /** Slow drive modes go back to Single once their photo is finished. */
    var backToSingle: Boolean get() = gb("backSingle", true); set(v) = sb("backSingle", v)
    var lowFrames: Int get() = gi("lowN", 8); set(v) = si("lowN", v)
    /** High resolution: 0 off, 1 normal, 2 strong. */
    var detailSharp: Int get() = gi("detailSharp", 1); set(v) = si("detailSharp", v)

    // Metadata
    var author: String get() = gs("author", "") ?: ""; set(v) = ss("author", v)
    var copyright: String get() = gs("copyright", "") ?: ""; set(v) = ss("copyright", v)
    var saveLocation: Boolean get() = gb("gps", false); set(v) = sb("gps", v)

    /** What a key or gesture does. */
    fun hotkey(h: Hotkey): Action = ge("hk_" + h.name, h.def)
    /** Gives a key or gesture an action. */
    fun setHotkey(h: Hotkey, a: Action) = ss("hk_" + h.name, a.name)

    /** Everything set from the camera screen. Lens, theme, sounds, storage, hotkeys and presets are not part of it. */
    private val shooting = listOf("mode", "drive", "timer", "format", "ratio", "cropOn", "zoom", "iso", "exp", "ev",
        "focusMode", "focusD", "afcArea", "trackSticky", "metering", "spotLinked", "awb", "wbManual", "wbK", "wbT", "look", "lookName", "activeLut", "fxOn", "fxGrain", "fxHalation", "fxGlow", "fxVignette", "fxLeak", "fxDust", "fxDate",
        "zebra", "fc", "peak", "hist", "scope", "level", "guide",
        "aebN", "aebStep", "aebMerge", "fbN", "fbStep", "fbNear", "fbMerge", "intSec", "durMin", "sleepAfter", "tlSmooth",
        "drHiEv", "drLoEv", "drHigh", "drShadow", "drFrames", "mergeAlign", "mergeGhost", "ndStops", "ndTotalMs", "ndTotal",
        "trailsSec", "multiN", "multiBlend", "nightSec", "nightAlign", "trigType", "trigSens", "trigShots",
        "trailLight", "trailAuto", "nightStars", "detailN", "lowN", "detailSharp", "tlVideo", "tlFps")

    /** The shooting settings that differ from the defaults. */
    fun shootingNow(): Map<String, Any?> = sp.all.filterKeys { it in shooting }

    /** What a reset leaves alone: the file format decides what is saved, not how the camera is set. */
    private val keptByReset = listOf("format")
    /** Back to the default shooting setup (P, single, AF-C, matrix, ±0 EV, AWB…); returns what was set, for undo. */
    fun resetShooting(): Map<String, Any?> {
        val before = shootingNow()
        sp.edit().apply { (shooting - keptByReset).forEach { remove(it) }
            putInt("focusMode", 0); putBoolean("peak", false); putString("guide", Guide.NONE.name) }.apply()
        return before
    }
    /** Puts shooting settings back. */
    fun restoreShooting(old: Map<String, Any?>) = sp.edit().apply {
        shooting.forEach { remove(it) }
        for ((k, v) in old) when (v) { is Int -> putInt(k, v); is Long -> putLong(k, v); is Float -> putFloat(k, v)
            is Boolean -> putBoolean(k, v); is String -> putString(k, v) }
    }.apply()

    // The own setup while the tour runs, on disk, so it survives even if the app is closed in the middle.
    private val kept = settingsFile(ctx, "photocam_tour", "rawlab_tour")
    /** Puts the own setup aside while the tour runs. */
    fun stash() { if (kept.contains("on")) return
        kept.edit().apply { clear(); putBoolean("on", true); putBoolean("menuHidden", menuHidden); shootingNow().forEach { (k, v) -> when (v) { is Int -> putInt(k, v); is Long -> putLong(k, v); is Float -> putFloat(k, v); is Boolean -> putBoolean(k, v); is String -> putString(k, v) } } }.commit() }
    /** Brings the own setup back after the tour. */
    fun unstash() { if (!kept.contains("on")) return
        menuHidden = kept.getBoolean("menuHidden", false); restoreShooting(kept.all.filterKeys { it != "on" && it != "menuHidden" }); kept.edit().clear().commit() }

    /** Everything back to the first start; presets stay. */
    fun resetAll() = sp.edit().clear().apply()
}
