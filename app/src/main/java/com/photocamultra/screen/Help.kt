package com.photocamultra

import android.content.Context
import android.graphics.*
import android.graphics.drawable.Drawable
import android.view.MotionEvent
import android.view.View
import kotlin.math.cos
import kotlin.math.sin

/** Plain explanations behind the small question marks, and the short messages when something is picked. */
object Help {
    val drive = mapOf(
        Drive.SINGLE to "One photo each time you press the shutter. Hold the shutter for a burst.\n\nBest settings\n• Mode: P for most photos\n• Moving people or sport: S mode, 1/500 s or shorter\n• Still scene with little light: ISO mode at ISO 100–400 and a tripod\n• Format: RAW+JPG",
        Drive.AEB to "Takes the same photo several times, darker and brighter. Use it when the scene has both very bright and very dark parts. The frames can also be merged into one HDR photo.\n\nBest settings\n• Step: 2 EV for a window or a sunset, 1 EV for softer light\n• M or ISO mode with a low ISO, 50–100\n• Tripod, or a bright scene so every frame stays short\n• White balance fixed, not auto, if you merge by yourself",
        Drive.FOCUS to "Takes several photos while the focus moves step by step. Merged, they give one photo that is sharp from front to back. Good for close-ups and products. Keep the phone still.\n\nBest settings\n• Tripod and timer 2 s\n• ISO 50–100, M mode, so all frames are equally bright\n• Small focus steps for close-ups, larger ones for landscapes\n• No wind, nothing that moves",
        Drive.INTERVAL to "Takes a photo every few seconds for as long as you choose: clouds, sunsets, traffic. Put the phone on a tripod.\n\nBest settings\n• Tripod, MF focus, white balance fixed\n• By day: M mode, ISO 50–100. Sunset: P mode with Smooth exposure on\n• Clouds: every 2–5 s. Sunset: 5–10 s. Stars: 20–30 s\n• Charger or full battery",
        Drive.CLEAN to "Combines frames taken from a dark to a bright exposure into one RAW photo. Bright areas keep detail and shadows stay clean. Tap Highlights and Shadows to choose both exposures on the live picture.\n\nBest settings\n• P mode, ISO as low as possible\n• Highlights: tap the brightest place that must keep detail. Shadows: tap the darkest place you want to see\n• Deghost normal; strong when people or leaves move\n• Tripod if the shadow frames are longer than about 1/15 s",
        Drive.ND to "Works like a dark filter on the lens: many frames are averaged into one long exposure. Water turns smooth and moving people fade, even in daylight.\n\nBest settings\n• Tripod, ISO 50, S or M mode\n• Waterfall: 1–2 s. Sea: 10–30 s. Making people disappear: 1–2 min\n• Choose the longest shutter that isn't too bright: fewer gaps between the frames\n• Tripod setting on, OIS off",
        Drive.TRAILS to "Cars, trains and stars draw lines of light. The app takes frames as long as the lens allows, up to about one second, at a low ISO: so the lines have no gaps and keep their colour. Use a tripod, and shoot when it is dark.\n\nBest settings\n• Tripod, after sunset\n• Main lens, ISO 50–100, Automatic sub-exposure on\n• Cars: 20–60 s, light normal. Many headlights: light soft\n• Timer 2 s, focus fixed with MF",
        Drive.MULTI to "Several photos on top of each other in one picture. Press the shutter once for each; the last one is shown faintly to help you line up.\n\nBest settings\n• M mode, so every photo has the same brightness\n• Dark background: Lighten. Bright background: Darken. Soft mixture: Average\n• First a clear outline (a person against the sky), then a texture such as leaves",
        Drive.NIGHT to "Collects light for as long as you choose. Phones allow only short single exposures, often less than half a second, so the app takes many frames in a row and puts them together. On a tripod it follows the stars while the ground stays sharp.\n\nUse M mode: the shutter speed sets how bright the photo becomes, the total time how clean. Focus at infinity.\n\nDark frames: a few frames with the lens covered. The app subtracts them, which removes glow and hot pixels.\n\nBest settings\n• Tripod, main lens, MF at infinity, timer 2 s\n• M mode. Milky Way: ISO 1600–3200, shutter 10–20 s, total 1–4 min\n• City: ISO 100–400, shutter 1–4 s, total 5–15 s, stars off\n• Without a tripod: Handheld, 5 s at most, and lean on something",
        Drive.TRIGGER to "The phone watches the scene and shoots by itself when something moves or lightning flashes. Press the shutter to start watching.\n\nBest settings\n• Tripod, MF focus on the place where it will happen\n• Animals, people: S mode, 1/500 s or shorter, sensitivity medium\n• Lightning at night: M mode, ISO 100, the longest shutter, focus at infinity\n• Sensitivity low when trees move in the wind",
        Drive.LOWNOISE to "Takes several frames with the same exposure and averages them into one RAW photo at normal size. Noise drops a lot, colours in the shadows get cleaner. It takes a second or two and works handheld. Moving things are kept from one frame, so they don't smear.\n\nBest settings\n• P mode: the app then picks a short shutter by itself, so your hand doesn't blur the photo\n• 8 frames by day, 16 at night\n• Main lens at 1×. Zoom enlarges every shake\n• Choosing the shutter yourself: S mode, 1/50 s or shorter at 1×, 1/250 s at 5×\n• A high ISO is fine here, averaging removes its noise. Blur can't be removed\n• Hold the phone with both hands until all frames are taken\n• Very dark: use a tripod with M mode, ISO 100–400",
        Drive.DETAIL to "Takes several frames while your hands shake a little. Each one sees the scene slightly shifted, and together they give a RAW photo with twice the width and height and finer detail. Hold the phone in your hands: on a tripod there is nothing to gain. Moving things keep normal detail.\n\nBest settings\n• Good light, 1/100 s or shorter: P mode takes care of it\n• Main lens at 1×, 12–16 frames\n• In your hands, held calmly. Not on a tripod\n• Subjects that stand still: buildings, landscapes, paintings\n• In little light use Low noise instead")
    /** One line for the message after picking. */
    val driveShort = mapOf(Drive.SINGLE to "Single: one photo per press, hold for a burst", Drive.AEB to "Bracketing: the same photo at several brightnesses",
        Drive.FOCUS to "Focus bracketing: several photos with the focus moving through the scene", Drive.INTERVAL to "Timelapse: a photo every few seconds until the time is up")
    val mode = mapOf(ExpMode.P to "P: the phone sets shutter and ISO. Use EV for brighter or darker", ExpMode.S to "S: you set the shutter speed, the phone sets ISO",
        ExpMode.ISO to "ISO: you set the ISO, the phone sets the shutter speed", ExpMode.M to "M: you set both shutter and ISO")
    /** P, S, ISO and M behind their question marks. */
    val modeHelp = mapOf(
        ExpMode.P to "The phone chooses shutter speed and ISO. You make the photo brighter or darker with EV.\n\nBest settings\n• For almost everything: family, travel, street\n• Very bright background: EV −0.7 to −1, or spot metering on the subject\n• Snow or white walls: EV +0.7 to +1\n• With Low noise, High resolution and HDR it is the best choice",
        ExpMode.S to "You choose the shutter speed, the phone chooses the ISO. Short times freeze movement, long ones blur it.\n\nBest settings\n• Sport, children, animals: 1/500 to 1/2000 s\n• People who walk or talk: 1/125 to 1/250 s\n• Handheld without movement: 1/50 s at 1×, 1/250 s at 5×\n• Panning along with a car: 1/30 to 1/60 s\n• Flowing water: 1/4 s or longer, on a tripod",
        ExpMode.ISO to "You choose the ISO, the phone chooses the shutter speed. A low ISO gives clean photos but needs more light or time.\n\nBest settings\n• Sun: ISO 50–100\n• Cloudy or indoors by a window: ISO 200–400\n• Evening, handheld: ISO 800–3200\n• On a tripod: always ISO 50–100\nLook at the shutter speed: longer than 1/50 s at 1× gets blurred in the hand.",
        ExpMode.M to "You choose both shutter speed and ISO, and nothing changes between photos.\n\nBest settings\n• First the shutter: short for movement, long for a tripod\n• Then the lowest ISO that gives enough brightness; the histogram should not touch the right edge\n• Night sky: 10–20 s, ISO 1600–3200, tripod\n• Fireworks: 1–2 s, ISO 50–100, tripod\n• Panoramas, stacks and timelapse: M keeps all photos equal")
    val metering = listOf("Matrix metering: exposure from the whole frame", "Center-weighted metering: the middle of the frame counts most", "Spot metering: exposure from one small point")
    val focus = listOf("AF-C: keeps focusing all the time", "AF-S: focuses once where you tap and holds", "MF: turn the FOCUS wheel. Double-tap the picture to look closer", "AF-T: tap a subject and the focus follows it")
    val area = listOf("Center area: focuses on the middle", "Wide area: the phone chooses what to focus on", "Face priority: the face in the coloured box is in focus, other faces get a white one")
    val format = mapOf(Format.RAW_JPG to "RAW+JPG: a RAW to edit and a ready JPG", Format.RAW to "RAW: everything the sensor saw, for editing", Format.JPG to "JPG: ready to share, small file")
    const val ZEBRA = "Zebra: stripes on areas that are almost pure white"
    const val FC = "False colour: blue dark · green mid-grey · red clipping"
    const val PEAK = "Peaking: coloured edges show what is in focus"

    /** Settings, by "section|title" or title. */
    private val settings = mapOf(
        "Add a LUT" to "A LUT is a ready-made colour recipe, saved as a file. Photographers and film makers share them, free or paid, for looks like film or cinema.\n\nPick one from your phone and it appears among your filters. It colours the live picture and JPGs. RAW files stay untouched, because they can't hold a LUT.\n\nEvery size works: .cube with 1D or 3D tables, .3dl, and HaldCLUT pictures. The app converts them. If the name says the LUT is for log footage, it asks for the kind and converts the photo to match.",
        "Live previews" to "Shows the live picture in every filter square, so you can compare them before picking. The phone has to colour the picture once per filter, which uses a little battery.",
        "Battery saving mode" to "What it changes:\n• the screen refreshes 60 times a second instead of 120\n• the live picture is a bit smaller and slower\n• histogram and other scopes are coarser, they and the level update less often\n• filter squares show names only\n• the border stays dark while a wider lens opens\n• GPS is checked less often\n• the camera pauses when nobody touches the phone\n\nPhotos keep their full quality.",
        "Pinch zoom" to "This lens only: two fingers crop the picture of the lens in use.\n\nSwitch lenses: the phone changes to the next real lens as soon as it fits. The picture waits for a moment while the lens starts.\n\nContinuous: the zoom follows your fingers through all lenses without stopping. The next lens opens the moment its focal length is reached; until it is ready, the last picture keeps growing or shrinking with your fingers. When you zoom out, a blurred continuation of the picture fills the border (not while saving battery). Crops fill the screen, so the bright-line frame isn't used.",
        "Zero shutter lag" to "A photo normally starts after you press, a little late for fast moments. With this on, the phone keeps the last RAW frames in memory and saves the one from the press.\n\nIt works with the exposure of the live picture. With RAW+JPG the JPG is taken right after the RAW. The sensor works harder, so the battery drains faster.",
        "Continuous shooting speed" to "How many photos per second while you hold the shutter. Maximum is as fast as this lens can deliver the chosen file type, which the phone itself reports. Long shutter speeds slow it down. RAW alone is much faster than RAW+JPG on many phones.\n\nThe photos go to memory first and are written while you go on. After a long burst you see how many are left to save.",
        "Highlight and shadow blending" to "Every tone comes from the frames that show it best. Smooth changes over early and softly. Cleanest uses the bright frames as long as possible, for the least noise.",
        "Software dual gain" to "Some sensors read each pixel twice, with low and high gain, and join both: bright parts keep detail and shadows get cleaner. Samsung keeps this for its own camera app.\n\nThis does something similar with two kinds of frames: low ISO for bright parts, high ISO for dark parts.",
        "Baseline exposure" to "How bright the merged RAW looks when you open it. Nothing is lost either way: all tones are in the file and can be moved with the exposure and highlight sliders.",
        "Bit depth" to "How finely brightness is stored in merged files. 16 bit keeps everything the merge gained. 14 bit is enough for almost all photos. 12 bit makes the smallest files and still beats a single phone photo.\n\nSingle photos always keep every bit the sensor gives.",
        "Local alignment" to "Hands don't only shift the phone, they also turn it. Local alignment measures the shift in hundreds of small areas. Modes that want motion blur, like ND and light trails, only take out the movement of the camera itself.",
        "Automatic sub-exposure" to "Many short frames at a high ISO leave gaps in light trails and turn lamps white. Longer frames at a low ISO give the same brightness with closed, coloured lines.",
        "Night sky stack|Total time" to "How long light is collected. The app fills this time with frames as long as the lens allows and adds them up. Twice the time gives about 30 % less noise.\n\nFor a city at night 5–15 s are enough. For the Milky Way take 1–4 minutes and a tripod.",
        "Star alignment" to "The sky turns, so stars become short lines after some seconds. The app finds the stars in every frame and lines the sky up on them, while the ground is averaged as it stands. It needs a tripod and at least a few bright stars.",
        "Low noise|Frames" to "Noise is random, so it averages out. 4 frames halve it, 16 bring it down to a quarter. More frames take longer and need steadier hands.",
        "High resolution|Sharpening" to "Joining shifted frames makes edges a little soft. This works on the finished RAW and puts the lost contrast back, without touching flat areas such as sky.",
        "Return to Single" to "Slow modes are usually needed once. After the photo is finished the drive mode goes back to Single, so your next photo isn't a two-minute exposure by accident.",
        "Full-size preview in RAW files" to "Most galleries can't develop RAW data. They show a JPEG that is stored inside the DNG. With this on, that JPEG has the full resolution, so zooming in looks sharp. The RAW data is the same either way; Lightroom and other RAW editors always use it.",
        "Pack RAW files" to "Works like a ZIP file made for photos: the file gets smaller, but nothing is lost. When it is opened, every pixel comes back exactly as it was.\n\nNeighbouring pixels are almost equal, so only the small difference is written instead of the full number, and common differences get the shortest codes. That saves about a third.\n\nUnlike a ZIP you don't have to unpack anything: Lightroom, Snapseed and other RAW apps read the file directly. Switch it off only if an older program can't open it.",
        "Halation" to "On film, very bright light goes through the layers, bounces back and leaves a red-orange ring around lamps and shiny edges. Night 800T shows it strongly.",
        "Grain" to "Film grain is part of the picture, strongest in the mid-tones. It is added to the JPG; RAW files get it as a Lightroom setting.",
        "Make a video" to "When the timelapse ends or you stop it, the phone turns the photos into an MP4 in the Movies folder. 4K needs JPG photos. The photos themselves stay.",
        "Optical image stabilization (OIS)" to "The lens moves a little to cancel the shake of your hands. On a tripod it can cause slight blur, so turn it off there.\n\nSome phones don't let apps switch it on every lens. Then the phone decides by itself.",
        "AF points" to "In AF-C with Wide area, a small group of green squares marks the subject in focus, like the AF points of a camera. Android doesn't tell apps which points the phone used, so the app measures sharpness in the live picture and shows the main group, preferring the middle. Without detail, like on a plain wall, nothing is shown. To see every sharp edge, use Peaking.",
        "AF tracking (AF-T)" to "AF-T follows the subject you tapped. Normal lets go when it isn't sure any more. Persistent keeps looking for the subject when it turns, blurs or is hidden for a moment, but may hold on to the wrong thing.",
        "Focus magnifier" to "How much closer the focus zoom looks. It enlarges the middle of the picture, or the place you focused on, so you can judge the focus.\n\n5× shows one fifth of the width of the picture. A small window at the top left shows which part you are looking at. The photo itself is not cropped.",
        "Exposure scope" to "Four ways to see brightness and colour while you shoot. The Hist button on the camera screen changes them too.\n\n• Histogram: how much of the picture is dark or bright, for red, green, blue and brightness\n• Waveform: where in the picture it is dark or bright, from left to right\n• RGB parade: the same for red, green and blue side by side. Shows colour casts\n• Vectorscope: which colours there are and how strong. Shows whether skin looks natural\n\nThey describe the live picture before a film look, not the RAW data.",
        "Zebra threshold" to "Zebra stripes appear on areas brighter than this. 95% warns just before bright areas lose detail. Around 70% is useful for bright skin.",
        "Focus peaking level" to "Peaking colours the edges that are in focus. High marks more edges, also slightly soft ones. Low marks only the sharpest.",
        "RAW clipping check" to "The histogram on screen describes a JPG. This reads the real RAW data after the shot and says how much is burnt out in each colour, and how much brighter you could have gone.",
        "JPEG noise reduction and sharpening" to "Phones smooth noise and sharpen JPGs. Off keeps the natural grain and fine detail. Phone default looks cleaner, but can look artificial.",
        "Crop to aspect ratio" to "On: files are cropped to the chosen ratio. JPGs are really cut. DNGs keep every pixel and carry the crop as a setting, so Lightroom can undo it.\n\nOff: you only see frame lines on the screen.",
        "Bright-line crop frame (Dazz style)" to "How a crop looks while shooting. On: you see the full picture with a frame inside, so you notice what is just outside. Off: the picture is enlarged to the crop.",
        "HDR merge – frames|Frames" to "How many photos are combined. More frames mean cleaner shadows but a longer wait and more risk of movement. Auto takes as many as your highlight and shadow choices need.",
        "Align frames (handheld)" to "Shifts the frames so they fit on top of each other when your hands move. On a tripod turn it off: it's faster and as sharp as it can be.",
        "Deghosting" to "When something moves between the frames, it would smear or appear twice (a ghost). With deghosting, that part is taken from a single frame. Strong catches more movement, but leaves more noise there.",
        "ND / long exposure|Total exposure time" to "The photo looks like one exposure of this length. Longer = smoother water and clouds. The phone shoots many short frames and averages them.",
        "ND density (when total time is off)" to "ND filters are measured in stops. Each stop doubles the exposure time. 6 stops turns 1/60 s into about 1 s.",
        "Multiple exposure|Blend" to "How the photos are put together.\n• Average: every photo counts the same\n• Add: the light adds up and the picture gets brighter\n• Lighten: the brighter one wins, good on dark backgrounds\n• Darken: the darker one wins, good on bright backgrounds",
        "Exposure bracketing|Step" to "How much brighter or darker each next frame is. 1 EV means twice the light. For very contrasty scenes use 2 EV or more.",
        "Merge into one HDR DNG" to "Combines the dark and bright frames into one RAW file that has detail in both bright and dark areas.",
        "Focus step" to "How far the focus moves between two photos, in dioptres (dpt). Close-ups need small steps, landscapes work with large ones. If sharp bands with soft gaps appear, choose a smaller step.",
        "Merge into one focus-stacked DNG" to "Takes the sharpest parts from every frame and puts them into one RAW photo.",
        "Smooth exposure (holy grail)" to "At sunset the light changes a lot, and normal metering makes a timelapse flicker. This lets the brightness change only a little from photo to photo.",
        "Interval" to "Time from one photo to the next. Fast clouds: 2–5 s. Sunset: 5–10 s. Stars or shadows: 20–30 s. A finished video usually shows 25 photos per second.",
        "Motion / lightning trigger|Sensitivity" to "High reacts to small movements and weak flashes, but also to leaves in the wind. Low needs a clear change.")
    /** Explanation of a setting, looked up by its title, or by section and title when a title appears twice. */
    fun setting(section: String, title: String): String? = settings["$section|$title"] ?: settings[title]
}

/** The line "Best settings" stands out as a heading. */
private fun withHeading(text: String): CharSequence { val h = "Best settings\n"; val i = text.indexOf(h); if (i < 0) return text
    return android.text.SpannableString(text).apply { val e = i + h.length - 1; setSpan(android.text.style.StyleSpan(Typeface.BOLD), i, e, 0); setSpan(android.text.style.ForegroundColorSpan(Theme.accent), i, e, 0) } }

/** Explanation window: closes with Okay or a tap anywhere outside it. */
fun helpDialog(ctx: Context, title: String, text: String) {
    val scroll = android.widget.ScrollView(ctx).apply {
        isVerticalScrollBarEnabled = false
        addView(android.widget.TextView(ctx).apply { this.text = withHeading(text); textSize = Tok.BODY; setTextColor(Tok.MUTED); setLineSpacing(0f, 1.12f) })
    }
    themedDialog(ctx, title, content = scroll, ok = "Okay", cancel = false) {}
}

/** Small round question mark. */
class HelpMark(ctx: Context) : Drawable() {
    private val s = ctx.dp(20f)
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = ctx.dp(1.2f); color = 0x80FFFFFF.toInt() }
    private val t = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xB3FFFFFF.toInt(); textSize = ctx.dp(12f); textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD }
    override fun getIntrinsicWidth() = s.toInt()
    override fun getIntrinsicHeight() = s.toInt()
    override fun draw(c: Canvas) { val x = bounds.exactCenterX(); val y = bounds.exactCenterY()
        c.drawCircle(x, y, s / 2 - ring.strokeWidth, ring); c.drawText("?", x, y - (t.ascent() + t.descent()) / 2, t) }
    override fun setAlpha(a: Int) {}
    override fun setColorFilter(f: ColorFilter?) {}
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/** Simple line picture for every drive mode. */
class DriveIcon(ctx: Context, private val d: Drive, color: Int) : Drawable() {
    private val u = ctx.dp(1f)
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = ctx.dp(1.5f); strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; this.color = color }
    private val f = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
    override fun getIntrinsicWidth() = (22 * u).toInt()
    override fun getIntrinsicHeight() = (22 * u).toInt()
    override fun draw(c: Canvas) {
        c.save(); c.translate(bounds.exactCenterX(), bounds.exactCenterY()); c.scale(u, u)
        p.strokeWidth = 1.5f
        fun rr(l: Float, t: Float, r: Float, b: Float, q: Paint = p) = c.drawRoundRect(l, t, r, b, 1.6f, 1.6f, q)
        fun ln(a: Float, b: Float, x: Float, y: Float) = c.drawLine(a, b, x, y, p)
        val a0 = p.alpha
        when (d) {
            Drive.SINGLE -> rr(-8f, -6f, 8f, 6f)
            Drive.AEB -> { // dark, middle, bright frame
                rr(-9.5f, -5f, -4f, 5f, f); f.alpha = 110; rr(-2.8f, -5f, 2.8f, 5f, f); f.alpha = 255; rr(-2.8f, -5f, 2.8f, 5f); rr(4f, -5f, 9.5f, 5f) }
            Drive.FOCUS -> { // three focus planes
                for (i in 0..2) { p.alpha = if (i == 1) a0 else a0 / 2; c.drawOval(-9f + i * 5.5f, -7f, -2f + i * 5.5f, 7f, p) }; p.alpha = a0 }
            Drive.INTERVAL -> { c.drawCircle(0f, 0f, 8f, p); ln(0f, 0f, 0f, -5f); ln(0f, 0f, 3.6f, 2f) }
            Drive.CLEAN -> { // stacked frames into one
                p.alpha = a0 / 2; rr(-9f, -8f, 4f, 2f); p.alpha = a0 * 3 / 4; rr(-6.5f, -5.5f, 6.5f, 4.5f); p.alpha = a0; f.alpha = 70; rr(-4f, -3f, 9f, 7f, f); f.alpha = 255; rr(-4f, -3f, 9f, 7f) }
            Drive.ND -> { // half dark filter
                c.drawCircle(0f, 0f, 8f, p); c.drawArc(-8f, -8f, 8f, 8f, 90f, 180f, true, f) }
            Drive.TRAILS -> { val q = Path(); for (i in 0..2) { q.reset(); q.moveTo(-9f, 7f - i * 4.5f); q.cubicTo(-2f, 7f - i * 4.5f, 1f, -1f - i * 2.5f, 9f, -3f - i * 2f); p.alpha = a0 - i * a0 / 4; c.drawPath(q, p) }; p.alpha = a0 }
            Drive.MULTI -> { c.drawCircle(-3.2f, 0f, 6f, p); c.drawCircle(3.2f, 0f, 6f, p) }
            Drive.NIGHT -> { val q = Path().apply { addCircle(-1f, 1f, 7f, Path.Direction.CW) }; val o = Path().apply { addCircle(3f, -1.5f, 6.2f, Path.Direction.CW) }
                q.op(o, Path.Op.DIFFERENCE); c.drawPath(q, p); c.drawCircle(6f, -5f, 1.1f, f); c.drawCircle(8f, 1f, .8f, f) }
            Drive.LOWNOISE -> { // noise settling into a smooth line
                val q = Path().apply { moveTo(-9f, 1f); lineTo(-7f, -5f); lineTo(-5f, 5f); lineTo(-3f, -4f); lineTo(-1f, 3f); lineTo(1f, -1.5f); lineTo(3f, 0f); lineTo(9f, 0f) }; c.drawPath(q, p) }
            Drive.DETAIL -> { // coarse grid, one cell finer
                rr(-8f, -8f, 8f, 8f); ln(0f, -8f, 0f, 8f); ln(-8f, 0f, 8f, 0f); ln(4f, -8f, 4f, 0f); ln(0f, -4f, 8f, -4f) }
            Drive.TRIGGER -> { val q = Path().apply { moveTo(2f, -9f); lineTo(-5f, 1.5f); lineTo(0f, 1.5f); lineTo(-2f, 9f); lineTo(5.5f, -2.5f); lineTo(.5f, -2.5f); close() }; c.drawPath(q, p) }
        }
        c.restore()
    }
    override fun setAlpha(a: Int) {}
    override fun setColorFilter(x: ColorFilter?) {}
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/** Arrow in the top middle of the button area: hides the two button rows, so the wheels get their space. A small tab above the edge. */
class MenuTab(ctx: Context) : View(ctx) {
    var closed = false; set(v) { field = v; contentDescription = if (v) "Show buttons" else "Hide buttons" }
    /** 0 = buttons shown (arrow down), 1 = hidden (arrow up); in between the arrow folds over. */
    var turn = 0f; set(v) { field = v; invalidate() }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; strokeWidth = ctx.dp(1.8f) }
    private val path = Path()
    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val cx = w / 2; val r = Theme.r(dp(10f))
        path.reset(); path.addRoundRect(0f, 0f, w, dp(OUT + 2f), floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f), Path.Direction.CW); c.drawPath(path, fill)
        p.color = Theme.accent; val y = dp(8.5f); val s = dp(5.5f); val k = dp(2.6f) * (1 - 2 * turn)
        path.reset(); path.moveTo(cx - s, y - k); path.lineTo(cx, y + k); path.lineTo(cx + s, y - k); c.drawPath(path, p)
    }
    companion object { const val OUT = 14f }
}
