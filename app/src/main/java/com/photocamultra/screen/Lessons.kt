package com.photocamultra

import android.content.Context
import android.graphics.*
import android.view.View
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin

/**
 * The tutorial folder of the settings: topics → parts, each with a text and, where it helps, a drawing (GuidePic).
 * Written for beginners: what it is, when to use it, how to do it. To add something, add a part here; the page builds itself.
 */
object Lessons {
    /** [q] and [a]: "Check your understanding" at the end of the part; the answer stays hidden until it is asked for. */
    class Part(val title: String, val text: String, val pic: Int = 0, val q: String, val a: String)
    /** A field of the tutorial with its parts. */
    class Topic(val name: String, val sub: String, val parts: List<Part>)

    val topics = listOf(
        Topic("Exposure", "Shutter, ISO, brightness and the modes P, S, ISO, M", listOf(
            Part("Shutter speed", "How long the sensor collects light. 1/1000 s is very short, 1 s is long.\n\n• Short (1/500 and faster): freezes movement. Sport, children, birds.\n• Long (1/15 and slower): moving things blur. Good for water and lights, but your hands blur the picture too.\n\nRule of thumb by hand: not longer than 1 / focal length. With the 111 mm lens, use 1/125 or faster.\n\nMany phones allow less than half a second for one exposure. Longer times are marked ˢ on the wheel: the app adds up several frames.", GuidePic.SHUTTER,
                q = "You photograph a running dog and it comes out blurred. What do you change?",
                a = "Use a shorter shutter speed, 1/500 s or faster. The dog then moves too little during the exposure to blur."),
            Part("ISO", "How strongly the signal is amplified. It makes the picture brighter without more light.\n\n• Low (50–200): clean picture. Use it whenever there is enough light.\n• High (800 and up): bright in the dark, but with noise, small coloured dots.\n\nA slightly noisy photo is better than a blurred one: noise can be removed later, blur can't.", GuidePic.ISO,
                q = "A room is dim. At ISO 100 your hand-held photo is blurred, at ISO 1600 it is sharp but noisy. Which one do you keep?",
                a = "The sharp, noisy one. Noise can be reduced later, but blur can't be repaired."),
            Part("P, S, ISO, M", "They decide who chooses shutter and ISO.\n\n• P (Program): the phone chooses both. Start here.\n• S (Shutter priority): you choose the shutter speed, the phone the ISO. For movement.\n• ISO (ISO priority): you choose the ISO, the phone the shutter speed. For clean pictures.\n• M (Manual): you choose both. For night, studio, and series that must all look the same.", GuidePic.MODES,
                q = "You want sharp photos of children playing, and the phone may choose the rest. Which mode?",
                a = "S (Shutter priority). You set a short time such as 1/500 s, and the phone chooses the ISO to match."),
            Part("EV: brighter or darker", "In P, S and ISO the EV wheel tells the phone to go brighter (+) or darker (−) than it thinks is right. One step of 1.0 is twice or half the light.\n\n• Snow, beach, white walls: +0.7 to +1.3, or they turn grey.\n• Black clothes, stage, night: −0.7 to −1.3, or they turn grey too.\n• Sunset: −0.7 for deeper colours.\n\nDouble-tap the wheel to go back to 0.", GuidePic.EV,
                q = "Snow looks grey in your photo. Do you turn EV up or down?",
                a = "Up, by about +0.7 to +1.3. The phone tries to make everything middle grey, so white scenes need more light than it thinks."))),
        Topic("Focus", "AF-C, AF-S, AF-T, MF, focus areas, magnifier, peaking", listOf(
            Part("Focus modes", "• AF-S (single): focuses once where you tap and holds. For things that stay still.\n• AF-C (continuous): keeps focusing. For people and everything that moves.\n• AF-T (tracking): tap a subject; the box and the focus follow it.\n• MF (manual): you turn the focus wheel. For night sky, close-ups and tripod work.", GuidePic.AFMODES,
                q = "A cyclist rides towards you. Why is AF-S a bad choice, and what is better?",
                a = "AF-S focuses once and holds, so the cyclist soon leaves the sharp distance. AF-C keeps focusing, and AF-T also follows him across the picture."),
            Part("Focus areas in AF-C", "• Center area: the middle of the picture.\n• Wide area: the phone chooses. A group of green squares marks the subject in focus.\n• Face priority: a coloured box shows the face in focus.\n• Spot: tap the picture. The button shows AF-C Spot until you remove the point with the ×.", GuidePic.AREAS,
                q = "In Wide area the phone keeps choosing a branch in front of the bird. What can you do?",
                a = "Use Spot: tap the bird, and the focus works on that point only. The × removes the point again."),
            Part("Focus magnifier", "Hold the focus zoom button to look closer. It follows the box, the tracked subject or the face. In MF it shows the middle; double-tap the picture to look somewhere else.\n\nThe small window shows which part you are seeing.", GuidePic.MAGNIFY,
                q = "You focus by hand on a flower at the edge of the picture, but the magnifier shows the middle. How do you look at the flower?",
                a = "Double-tap the picture where the flower is."),
            Part("Focus peaking", "Colours the edges that are in focus. Turn on Peak, choose MF and turn the wheel until the coloured edges lie on your subject.\n\nIf everything is coloured, set the peaking level to Low in the settings.", GuidePic.PEAKING,
                q = "You turn the MF wheel and the coloured edges move from the fence to the face behind it. What does that tell you?",
                a = "The focus has moved from the fence to the face. The colour shows which edges are sharp now, so stop there if the face is your subject."),
            Part("Why some distances can't be focused", "Every lens has a closest distance. To focus nearer, its glass has to move further forward, and there is only so much room in a phone. Long lenses need more movement, so they can't get as close as wide ones.\n\nMF can end earlier than autofocus: apps may only set the range the phone maker allows for the lens.\n\nFor close-ups use the wide or ultrawide lens and crop.", GuidePic.CLOSEST,
                q = "You are 10 cm from a coin and the long lens can't focus on it. What do you do?",
                a = "Change to the wide or ultrawide lens, which can focus closer, and crop. Or move further away with the long lens."))),
        Topic("Metering and colour", "How the phone measures light, and white balance", listOf(
            Part("Exposure metering", "Metering is how the camera measures the light to choose the brightness.\n\n• Matrix: looks at the whole picture. Right most of the time.\n• Center-weighted: the middle counts most. For a person in front of a bright background.\n• Spot: one small point. For a singer on a dark stage or the moon.\n\nSpot can be linked to the focus point, or have its own circle that you drag.", GuidePic.METER,
                q = "A singer in a spotlight stands on a black stage and her face is burnt out. Which metering helps, and why?",
                a = "Spot metering on her face. Matrix also counts the black stage and makes the whole picture too bright."),
            Part("White balance", "Light has a colour: candles are orange, shade is blue. White balance corrects it so white looks white.\n\n• AWB: automatic, good most of the time.\n• Fixed value in kelvin (K): for a series that should look the same, or to keep a warm mood.\n\nHigher K makes the photo warmer, lower K cooler. In RAW files you can change it later without loss.", GuidePic.WB,
                q = "Your photo by candlelight looks very orange. Do you choose a higher or a lower kelvin value to make it more neutral?",
                a = "A lower one, for example 2500 K. Lower K makes the photo cooler, higher K warmer."))),
        Topic("Exposure tools", "Zebra, false colour, histogram, waveform, vectorscope: see problems before you shoot", listOf(
            Part("Zebra", "Moving stripes on everything that is almost pure white. There the photo is about to lose detail.\n\nHow to use it:\n1. Turn on Zebra.\n2. Look for stripes on clouds, faces, white clothes.\n3. Turn EV down until they are gone from the important parts.\n\nLamps and the sun may keep their stripes; they are white anyway.", GuidePic.ZEBRA,
                q = "Stripes cover the sun and also the bride's dress. What do you do?",
                a = "Turn EV down until the stripes leave the dress, because its detail matters. The sun may keep them."),
            Part("False colour (FC)", "Paints the picture by brightness instead of colour.\n\n• Violet, blue: very dark, no detail left\n• Green: middle grey, a normal brightness for grass or a grey wall\n• Pink: right for light skin\n• Yellow, orange: bright\n• Red: burnt out\n\nHow to use it: point at a face and change EV until the skin turns pink. Dark skin sits between green and pink.", GuidePic.FC,
                q = "With FC on, a light-skinned face is yellow. Is the exposure right?",
                a = "No, it is too bright. Turn EV down until the skin turns pink."),
            Part("Histogram", "A small hill diagram: dark tones on the left, bright ones on the right. The height says how much of the picture has that brightness.\n\n• Pressed against the left edge: shadows are black.\n• Pressed against the right edge: highlights are burnt out.\n• There is no perfect shape. A night photo belongs on the left, snow on the right.\n\nThe colours show red, green and blue, the white line is brightness. If only one colour touches the right edge, only that one is burnt out; in a sunset it is often red.\n\nFor RAW: as far right as possible without touching the edge gives the cleanest file.", GuidePic.HISTOGRAM,
                q = "The hill is pressed against the right edge. What has happened, and what do you change?",
                a = "The highlights are burnt out. Turn EV down until the hill no longer touches the right edge."),
            Part("Waveform", "Like a histogram that also tells where. Left to right is left to right in the picture; height is brightness: black at the bottom, white at the top.\n\n• Dots along the top line, red: burnt out. Look at the same place in the picture.\n• Dots along the bottom: black without detail.\n• A light face lies at about 60–70 % of the height.\n\nTo choose it, tap Hist.", GuidePic.WAVE,
                q = "In the waveform only the right third touches the top. What is burnt out?",
                a = "Something in the right third of the picture, for example a window or the sky. The rest is fine."),
            Part("RGB parade", "Three waveforms side by side: red, green, blue. It shows colour casts that the eye gets used to.\n\n• Something grey or white: all three have the same height.\n• Red higher than blue: the picture is warm.\n• Blue higher than red: it is cool.\n\nPoint at a white sheet and turn the white balance until the three are level.", GuidePic.PARADE,
                q = "You photograph a white wall and blue stands higher than red. What do you do?",
                a = "The picture is too cool. Choose a higher kelvin value until the three are level."),
            Part("Vectorscope", "Shows only colour, no brightness. The direction from the middle is the hue, the distance is how strong it is. Grey things sit in the middle.\n\n• The small boxes mark strong red, yellow, green, cyan, blue and magenta.\n• The line shows where skin lies. This is true for every skin tone.\n• A cloud that sits beside the middle means a colour cast.", GuidePic.VECTOR,
                q = "In a portrait the skin lies clearly on the green side of the line. What is wrong?",
                a = "The picture has a green cast, often from lamps or leaves. Move the tint of the white balance away from green."),
            Part("RAW clipping check", "The histogram describes the JPEG. After each shot the app also reads the real RAW data and tells how much is burnt out per colour, and how much brighter you could have gone. Turn it on under Camera & controls.", GuidePic.RAWCLIP,
                q = "The histogram touches the right edge, but the RAW check reports nothing burnt out. Which one do you believe if you shoot RAW?",
                a = "The RAW check. The histogram describes the finished JPEG, and a RAW often still holds detail that the JPEG has lost."))),
        Topic("Composition guides", "Thirds, golden ratio, diagonals, level", listOf(
            Part("Rule of thirds", "Two lines each way. Put your subject on a crossing, not in the middle, and the horizon on a line.\n\n• Interesting sky: horizon on the lower line.\n• Interesting ground: horizon on the upper line.\n• Leave more room on the side a person looks or walks to.", GuidePic.THIRDS,
                q = "The sky is dramatic and the ground is dull. Where do you put the horizon?",
                a = "On the lower line. The sky then fills two thirds of the picture."),
            Part("Golden ratio and spiral", "Like thirds, but a little closer to the middle. The spiral leads the eye in a curve to one point: put the most important thing where it tightens. Good for flowers, stairs, coasts and portraits.\n\nSpirals 1 to 4 start in different corners.", GuidePic.SPIRAL,
                q = "You use the spiral for a portrait. Where should the eye be?",
                a = "Where the spiral tightens. All of the curve leads there."),
            Part("Diagonals and triangles", "Lines from corner to corner bring movement. Lay streets, fences, arms or shadows along them. The triangles help with several subjects: one in each field.", GuidePic.DIAGONAL,
                q = "A photo of a street taken straight on looks static. How can you bring in movement?",
                a = "Change your position so that the street runs along a diagonal, from one corner towards the other."),
            Part("Center cross and square", "For symmetry: doors, reflections, food from above. Make both halves exactly equal; almost equal looks like a mistake.", GuidePic.CENTER,
                q = "When may the subject go exactly in the middle?",
                a = "When the scene is symmetrical, such as a door or a reflection. Then both halves must match exactly."),
            Part("Electronic level", "The line turns green when the phone is straight. Use it for sea, buildings and tables.", GuidePic.LEVEL,
                q = "You photograph the sea and the level line is not green. What will be wrong with the photo?",
                a = "The horizon will be tilted. Turn the phone until the line is green."))),
        Topic("Several frames, one photo", "HDR, low noise, high resolution, bracketing", listOf(
            Part("HDR merge", "For scenes with very bright and very dark parts: a window in a room, a sunset. Dark frames keep the sky, bright ones clean the shadows, and one RAW holds everything.\n\nTap Highlights and Shadows and choose both on the live picture. Hold still for a second.", GuidePic.HDR,
                q = "Why is HDR merge a poor choice for a dancing couple?",
                a = "It needs several frames, and the couple moves between them. Use it for scenes that keep still."),
            Part("Low noise", "The same picture several times, averaged. Noise is random, so it cancels out; the scene stays. 4 frames halve the noise, 16 bring it down to a quarter.\n\nFor rooms, evenings and museums, by hand.", GuidePic.AVERAGE,
                q = "How much less noise do 16 frames have, compared with a single one?",
                a = "About a quarter of the noise. Four times as many frames halve it: 4 frames give half, 16 give a quarter."),
            Part("High-res", "Your hands always shake a little, so each frame sees the scene slightly shifted. Together they show detail between the pixels: twice the width and height.\n\nHold the phone in your hands, not on a tripod. Best in good light with a still subject.", GuidePic.HIRES,
                q = "Why does High-res work better in your hands than on a tripod?",
                a = "It needs the small shifts from your hands to see detail between the pixels. On a tripod every frame shows the same thing."),
            Part("Exposure bracketing (AEB)", "The same photo at different brightnesses, saved one by one, and merged if you like. Use it when you want to choose later. 3 frames with 2 EV steps suit most scenes.", GuidePic.BRACKET,
                q = "You take 3 frames with 2 EV steps. How do they differ in brightness?",
                a = "One is normal, one is 2 EV darker (a quarter of the light) and one 2 EV brighter (four times the light)."),
            Part("Focus bracketing", "Close-ups are sharp only in a thin slice. Here the focus moves step by step, and the sharp parts are put together. Use a tripod and small steps for flowers, insects and products.", GuidePic.STACK,
                q = "In a close-up only the front leg of a beetle is sharp. Which mode helps, and what do you need?",
                a = "Focus bracketing with a tripod and small steps. The beetle must also stay still."),
            Part("Multiple exposure", "Several photos on top of each other. Lighten works well on dark backgrounds, darken on bright ones. Try a portrait over leaves.", GuidePic.MULTI,
                q = "You lay a person over a black background with city lights. Lighten or darken?",
                a = "Lighten. It keeps the brighter pixel each time, so the lights show up on the dark parts."))),
        Topic("Long exposure and night", "ND, light trails, stars", listOf(
            Part("ND: long exposure by day", "Works like a dark filter in front of the lens. Many frames are averaged into one long exposure.\n\n• Waterfall: 0.5–1 s\n• Sea, clouds: 10–60 s\n• Empty a busy square: 1–3 min\n\nUse a tripod, or lean the phone against something.", GuidePic.ND,
                q = "You want an empty square, but people keep walking through it. What do you set?",
                a = "ND with 1 to 3 minutes, on a tripod. People who keep moving are averaged away; someone who stands still will remain visible."),
            Part("Light trails", "Cars become lines of light.\n\n1. Tripod or a firm place, when it is really dark.\n2. Choose 20–60 s.\n3. Press when cars are coming.\n\nSettings: Soft keeps the colours of headlights, Bright shows more of the surroundings.", GuidePic.TRAILS,
                q = "Your light trails are short pieces instead of long lines. What do you change?",
                a = "Use a longer time, such as 60 s, and press when cars are coming, so they cross the whole picture."),
            Part("Night sky", "1. Tripod, no moon, far from city lights.\n2. MF with the wheel at infinity (∞).\n3. M mode, ISO about 1600, shutter 10–15 s. That sets how bright the photo becomes.\n4. Night mode, total time 1–4 min, stars: follow. That sets how clean it becomes.\n\nOne frame lasts only as long as your lens allows, often less than half a second. The app takes as many as fit into the total time and adds them up. The line at the top shows how many.\n\nIt lines up the stars and averages the ground on its own. Dark frames with a covered lens remove glow and hot pixels.", GuidePic.STARS,
                q = "Why does the app need many frames of the stars instead of one exposure of several minutes?",
                a = "The Earth turns, so in one long exposure the stars become lines. The app lines up many short frames and the stars stay points."))),
        Topic("Action and time", "Bursts, timelapse, triggers", listOf(
            Part("Continuous shooting", "Hold the shutter button. The speed can be set under Shooting modes. With RAW+JPG only the RAW files are saved, which is much faster; the JPGs can be made from them afterwards. For jumps, animals and laughing children: use AF-C or AF-T, and S mode with 1/500 or faster.", GuidePic.BURST,
                q = "You shoot a burst of a jump and every frame is blurred. What did you forget?",
                a = "A short shutter speed. A burst takes more photos, but doesn't freeze movement. Use S mode with 1/500 s or faster."),
            Part("Zero shutter lag", "Normally a photo starts a moment after you press. With this option the app keeps the last frames ready and saves the one from the press itself. It uses more battery.", GuidePic.ZSL,
                q = "What is the price for getting the exact moment you pressed?",
                a = "More battery use, because the app keeps taking and holding frames before you press."),
            Part("Timelapse", "A photo every few seconds becomes a film in which time runs fast.\n\n• Fast clouds: every 2–5 s\n• Sunset: every 5–10 s\n• Stars, shadows: every 20–30 s\n\n10 seconds of film need about 250 photos. At one every 5 s that is 21 minutes. The MP4 is made by itself.", GuidePic.TIMELAPSE,
                q = "You want 10 seconds of film from a sunset with a photo every 10 s. How long must the phone stand there?",
                a = "About 42 minutes: 250 photos × 10 s = 2500 s."),
            Part("Motion and lightning trigger", "The phone watches and shoots by itself. Put it on a tripod, press the shutter to start watching and again to stop. Sensitivity High also reacts to leaves in the wind.", GuidePic.TRIGGER,
                q = "The motion trigger keeps shooting although no animal is there. What is the likely reason?",
                a = "Leaves or grass moving in the wind. Choose a lower sensitivity, or point the phone at a calmer background."))),
        Topic("Lenses and zoom", "Focal length, crop, pinch", listOf(
            Part("Focal length", "The number in millimetres says how much you see.\n\n• 13 mm: very wide. Rooms, architecture, big skies. Go close.\n• 24 mm: the main lens, best quality. Streets, everyday.\n• 67 mm: people and details.\n• 111 mm: far things, calm backgrounds.\n\nNumbers with a dot are real lenses. The others are crops: part of the picture of the lens before.", GuidePic.LENSES,
                q = "Which is the better portrait lens, 13 mm or 67 mm, and why?",
                a = "67 mm. You stand further away, so the face keeps its natural shape. With 13 mm you must go very close, and the nose looks too big."),
            Part("Zooming", "Slide the numbers, or pinch the picture. With Pinch zoom set to Continuous, the next lens takes over the moment its focal length is reached. In between, the exact number gets its own circle.\n\nCrops lose resolution. If you can, walk closer or use the next lens.", GuidePic.ZOOMING,
                q = "50 mm has no dot below its number. What does that mean for the quality?",
                a = "It is a crop of the lens before, so the photo has less resolution. Walking closer with the real lens gives more detail."))),
        Topic("Files, films and gallery", "RAW or JPEG, film looks, Lightroom", listOf(
            Part("RAW and JPEG", "• JPEG: finished picture, small, ready to share.\n• RAW (DNG): everything the sensor saw. Looks plain at first, but brightness, colours and white balance can be changed much further.\n\nRAW+JPEG gives you both.", GuidePic.RAW,
                q = "You want to brighten dark shadows a lot at home. Which file do you use?",
                a = "The RAW. It holds many more brightness steps, so shadows can be raised much further before they break up."),
            Part("Pack RAW files", "Works like a ZIP file made for photos: smaller, but every pixel comes back exactly as it was. Unlike a ZIP you don't have to unpack it; RAW apps open it directly.", GuidePic.PACK,
                q = "Does packing a RAW file cost picture quality?",
                a = "No. Every pixel comes back exactly as it was; only the file is smaller."),
            Part("Film looks", "The round button at the lower right. Tap for the live strip, or hold and slide up. Effects… adds grain, halation, glow and more.\n\nA JPEG has the film in it. A RAW keeps its own colours, and the film is stored as Lightroom settings that you can change or remove.", GuidePic.FILMS,
                q = "You chose a film and later don't like it. Can you get rid of it?",
                a = "In the RAW, yes: the film is only stored as settings there. In the JPEG it is part of the picture."),
            Part("Gallery", "Tap the small picture. Pinch to zoom, hold to compare with the original, hold a thumbnail to select several. Lightroom sends the photo there, crop included. Make JPG develops a full-size JPG from photos that only have a RAW file.", GuidePic.GALLERY,
                q = "How do you see what the film or edit has changed in a photo?",
                a = "Hold the picture. The original shows for as long as you hold it."),
            Part("Presets", "The bookmark at the top saves your whole setup, for example Night tripod or Street. One tap brings it back.", GuidePic.PRESETS,
                q = "You often switch between tripod nights and street photos. How do you save time?",
                a = "Save each setup as a preset with the bookmark at the top. One tap then brings back all its settings."))))
}

/** Drawings of the tutorial, in a field of 320 × 140 units. */
class GuidePic(ctx: Context, private val kind: Int) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val t = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFE0E0E0.toInt(); textAlign = Paint.Align.CENTER; textSize = 9.5f }
    private val path = Path(); private val A get() = Theme.accent
    override fun onMeasure(w: Int, h: Int) { val x = MeasureSpec.getSize(w); setMeasuredDimension(x, (x * 140f / 320f).toInt()) }

    /** Paint for filled shapes. */
    private fun fill(c: Int) = p.apply { style = Paint.Style.FILL; color = c; shader = null }
    /** Paint for lines. */
    private fun line(c: Int, w: Float = 1.5f) = p.apply { style = Paint.Style.STROKE; color = c; strokeWidth = w; shader = null }
    /** Text centred on a point. */
    private fun Canvas.say(s: String, x: Float, y: Float, c: Int = 0xFFE0E0E0.toInt()) { t.color = c; drawText(s, x, y, t) }
    /** A grey of this brightness. */
    private fun grey(v: Int) = Color.rgb(v, v, v)
    /** Hills, sky and sun; [k] = brightness. */
    private fun Canvas.scene(l: Float, tp: Float, r: Float, b: Float, k: Float = 1f, sun: Boolean = true) {
        fun d(c: Int) = Color.rgb((Color.red(c) * k).toInt().coerceIn(0, 255), (Color.green(c) * k).toInt().coerceIn(0, 255), (Color.blue(c) * k).toInt().coerceIn(0, 255))
        save(); clipRect(l, tp, r, b); val w = r - l; val h = b - tp
        drawRect(l, tp, r, b, fill(d(0xFF8FBCE6.toInt()))); if (sun) drawCircle(l + w * .72f, tp + h * .28f, h * .10f, fill(d(0xFFFFF1B8.toInt())))
        path.reset(); path.moveTo(l, tp + h * .72f); path.lineTo(l + w * .30f, tp + h * .36f); path.lineTo(l + w * .52f, tp + h * .66f); path.lineTo(l + w * .70f, tp + h * .50f); path.lineTo(r, tp + h * .74f); path.lineTo(r, b); path.lineTo(l, b); path.close(); drawPath(path, fill(d(0xFF6D7F8E.toInt())))
        drawRect(l, tp + h * .74f, r, b, fill(d(0xFF5C8A4A.toInt()))); restore() }
    /** An empty rectangle. */
    private fun Canvas.frame(l: Float, tp: Float, r: Float, b: Float, c: Int = 0xFF9E9E9E.toInt(), w: Float = 1.2f) = drawRect(l, tp, r, b, line(c, w))
    /** An arrow to the right. */
    private fun Canvas.arrow(x0: Float, y: Float, x1: Float) { drawLine(x0, y, x1, y, line(A, 2f)); drawLine(x1, y, x1 - 5f, y - 4f, p); drawLine(x1, y, x1 - 5f, y + 4f, p) }
    /** Coloured noise. */
    private fun Canvas.speck(l: Float, tp: Float, r: Float, b: Float, n: Int, a: Int, seed: Long = 1) { val q = java.util.Random(seed); repeat(n) { val c = intArrayOf(0xFF6060, 0x60FF80, 0x7090FF, 0xFFFFFF, 0x000000)[q.nextInt(5)]
        val x = l + q.nextFloat() * (r - l - 1.4f); val y = tp + q.nextFloat() * (b - tp - 1.4f); drawRect(x, y, x + 1.4f, y + 1.4f, fill((a shl 24) or c)) } }
    /** A running person. */
    private fun Canvas.runner(x: Float, y: Float, c: Int) { drawCircle(x, y - 17f, 5f, fill(c)); drawLine(x, y - 11f, x - 3f, y + 3f, line(c, 4f)); drawLine(x - 3f, y + 3f, x + 8f, y + 12f, p); drawLine(x - 3f, y + 3f, x - 12f, y + 13f, p); drawLine(x, y - 8f, x + 10f, y - 2f, p); drawLine(x, y - 8f, x - 10f, y - 3f, p) }

    override fun onDraw(c: Canvas) {
        val u = width / 320f; c.save(); c.scale(u, u); val W = 0xFFE8E8E8.toInt()
        when (kind) {
            SHUTTER -> { c.frame(20f, 14f, 150f, 104f); c.runner(85f, 64f, W); c.say("1/1000 s: frozen", 85f, 122f)
                c.frame(170f, 14f, 300f, 104f); for (i in 0..9) c.runner(205f + i * 6f, 64f, Color.argb(30 + i * 7, 232, 232, 232)); c.say("1/10 s: blurred", 235f, 122f) }
            ISO -> { c.scene(20f, 14f, 150f, 104f); c.say("ISO 50: clean", 85f, 122f); c.scene(170f, 14f, 300f, 104f); c.speck(170f, 14f, 300f, 104f, 1500, 110); c.say("ISO 3200: noisy", 235f, 122f) }
            MODES -> { val m = listOf("P", "S", "ISO", "M"); val sh = listOf(false, true, false, true); val iso = listOf(false, false, true, true)
                c.say("Shutter", 40f, 62f); c.say("ISO", 40f, 100f)
                for (i in 0..3) { val x = 100f + i * 56f; t.textSize = 13f; c.say(m[i], x, 24f, W); t.textSize = 9.5f
                    for ((y, on) in listOf(59f to sh[i], 97f to iso[i])) { if (on) c.drawRect(x - 22f, y - 13f, x + 22f, y + 13f, fill(A)) else c.frame(x - 22f, y - 13f, x + 22f, y + 13f, 0xFF6E6E6E.toInt()); c.say(if (on) "you" else "auto", x, y + 3.5f, if (on) 0xFF111111.toInt() else 0xFF9E9E9E.toInt()) } }
                c.say("You set the coloured ones", 184f, 130f) }
            EV -> for ((i, k) in listOf(.45f, 1f, 1.55f).withIndex()) { val x = 14f + i * 100f; c.scene(x, 20f, x + 92f, 100f, k); c.say(listOf("EV −1", "EV 0", "EV +1")[i], x + 46f, 120f) }
            AREAS -> { for (i in 0..2) { val x = 14f + i * 100f; c.drawRect(x, 14f, x + 92f, 100f, fill(0xFF26292B.toInt())); c.drawCircle(x + 46f, 50f, 15f, fill(0xFFC9A48C.toInt())); c.drawRect(x + 24f, 70f, x + 68f, 100f, fill(0xFF4F6E8C.toInt())); c.frame(x, 14f, x + 92f, 100f) }
                c.drawRect(48f, 45f, 72f, 69f, line(W, 1.6f)); c.say("Center", 60f, 118f)
                for (a in listOf(150f to 42f, 160f to 36f, 170f to 42f, 150f to 54f, 170f to 54f, 160f to 62f, 146f to 76f, 174f to 76f)) c.drawRect(a.first - 3f, a.second - 3f, a.first + 3f, a.second + 3f, line(0xFF69F0AE.toInt(), 1.4f)); c.say("Wide", 160f, 118f)
                c.drawRect(241f, 31f, 279f, 69f, line(A, 2.2f)); c.say("Face", 260f, 118f) }
            PEAKING -> { c.drawRect(20f, 12f, 300f, 108f, fill(0xFF1C1F21.toInt())); for (i in 3 downTo 0) c.drawCircle(90f, 60f, 26f + i * 3f, fill(Color.argb(40, 150, 110, 90))); c.drawCircle(90f, 60f, 22f, fill(Color.argb(150, 150, 110, 90)))
                for (k in 0..7) { val a = k * PI / 4; c.drawCircle(225f + 20f * cos(a).toFloat(), 60f + 20f * sin(a).toFloat(), 11f, fill(0xFFE3C16B.toInt())); c.drawCircle(225f + 20f * cos(a).toFloat(), 60f + 20f * sin(a).toFloat(), 11f, line(0xFFFF1744.toInt(), 1.8f)) }; c.drawCircle(225f, 60f, 13f, fill(0xFF7A5230.toInt())); c.drawCircle(225f, 60f, 13f, line(0xFFFF1744.toInt(), 1.8f)); c.say("not in focus", 90f, 124f); c.say("in focus: coloured edges", 225f, 124f) }
            METER -> for (i in 0..2) { val x = 14f + i * 100f; c.scene(x, 14f, x + 92f, 100f, .55f)
                when (i) { 0 -> { for (a in 0..4) for (b in 0..3) c.drawRect(x + 4f + a * 17f, 18f + b * 20f, x + 19f + a * 17f, 36f + b * 20f, fill(Theme.a(0x55))) }; 1 -> { c.drawCircle(x + 46f, 57f, 34f, fill(Theme.a(0x30))); c.drawCircle(x + 46f, 57f, 20f, fill(Theme.a(0x70))) }; else -> { c.drawCircle(x + 46f, 57f, 7f, fill(Theme.a(0xB0))); c.drawCircle(x + 46f, 57f, 9f, line(A, 1.6f)) } }
                c.say(listOf("Matrix", "Center-weighted", "Spot")[i], x + 46f, 118f) }
            WB -> { p.style = Paint.Style.FILL; p.color = Color.WHITE; p.shader = LinearGradient(20f, 0f, 300f, 0f, intArrayOf(0xFFFF9A3C.toInt(), 0xFFFFD9A8.toInt(), 0xFFFFFFFF.toInt(), 0xFFCFE1FF.toInt(), 0xFF8FB6FF.toInt()), null, Shader.TileMode.CLAMP); c.drawRect(20f, 40f, 300f, 76f, p); p.shader = null
                for ((x, a) in listOf(38f to ("Candle" to "2000 K"), 108f to ("Lamp" to "3200 K"), 172f to ("Sun" to "5500 K"), 228f to ("Cloudy" to "6500 K"), 284f to ("Shade" to "8000 K"))) { c.say(a.first, x, 30f); c.say(a.second, x, 92f) }; c.say("Colour of the light", 160f, 116f, 0xFF9E9E9E.toInt()) }
            ZEBRA -> { c.scene(40f, 10f, 280f, 116f, 1.25f, false); c.save(); path.reset(); path.addOval(120f, 16f, 250f, 58f, Path.Direction.CW); c.drawPath(path, fill(0xFFFFFFFF.toInt())); c.clipPath(path); for (i in 0..30) c.drawLine(90f + i * 9f, 70f, 140f + i * 9f, 10f, line(0xFF000000.toInt(), 2.6f)); c.restore(); c.say("Stripes: this cloud has lost its detail", 160f, 132f) }
            FC -> { val s = listOf(0xFF7B1FA2 to "0", 0xFF1E3CFF to "2", 0xFF29B6F6 to "10", 0xFF4A4A4A to "20", 0xFF3CB043 to "42", 0xFF8A8A8A to "52", 0xFFFF8FB1 to "58", 0xFFB0B0B0 to "68", 0xFFFFF176 to "85", 0xFFFFC107 to "93", 0xFFFF6F00 to "97", 0xFFE53935 to "99")
                val w = 288f / s.size; for ((i, a) in s.withIndex()) { c.drawRect(16f + i * w, 40f, 16f + (i + 1) * w, 80f, fill(a.first.toInt())); c.say(a.second, 16f + i * w + w / 2, 93f) }
                c.say("dark", 30f, 32f); c.say("mid-grey", 16f + 4.5f * w, 32f); c.say("light skin", 16f + 6.5f * w, 32f); c.say("burnt", 294f, 32f); c.say("brightness in %", 160f, 114f, 0xFF9E9E9E.toInt()) }
            HISTOGRAM -> for (i in 0..2) { val x = 14f + i * 100f; c.drawRect(x, 20f, x + 92f, 96f, fill(0xFF1B1B1B.toInt())); path.reset(); path.moveTo(x, 96f)
                for (k in 0..46) { val a = k / 46f; val m = listOf(.02f, .48f, .98f)[i]; val s = listOf(.16f, .20f, .16f)[i]; path.lineTo(x + a * 92f, 96f - 66f * exp(-(a - m) * (a - m) / (2 * s * s))) }; path.lineTo(x + 92f, 96f); path.close(); c.drawPath(path, fill(if (i == 1) A else 0xFFBDBDBD.toInt())); c.frame(x, 20f, x + 92f, 96f)
                c.say(listOf("too dark", "balanced", "burnt out")[i], x + 46f, 114f) }
            WAVE, PARADE -> { c.scene(14f, 22f, 134f, 100f, 1.02f); c.arrow(142f, 61f, 160f); c.drawRect(170f, 22f, 306f, 100f, fill(0xFF1B1B1B.toInt()))
                // The waveform of just that scene: bright sky, sun at the right, grey hills, green meadow.
                val q = java.util.Random(5); val cols = if (kind == WAVE) listOf(0xFFE4FFEE.toInt()) else listOf(0xFFFF6464.toInt(), 0xFF64F078.toInt(), 0xFF6E9BFF.toInt())
                val n = cols.size; val wd = 136f / n - (if (n > 1) 3f else 0f)
                for ((k, col) in cols.withIndex()) { val x0 = 170f + k * 136f / n + (if (n > 1) 1.5f else 0f)
                    val lv = if (n == 1) floatArrayOf(.72f, .48f, .49f) else listOf(floatArrayOf(.57f, .43f, .36f), floatArrayOf(.74f, .50f, .55f), floatArrayOf(.92f, .56f, .29f))[k]
                    repeat(if (n == 1) 1500 else 650) { val a = q.nextFloat(); val layer = q.nextInt(3); val sun = layer == 0 && a in .66f.. .78f; val y = (if (sun) (if (n == 3 && k == 2) .74f else .985f) else lv[layer]) + q.nextGaussian().toFloat() * .018f
                        val gone = layer == 1 && (a < .06f || a > .97f); if (!gone) { val px = x0 + a * wd; val py = 100f - y.coerceIn(0f, 1f) * 78f; c.drawRect(px, py, px + 1.3f, py + 1.3f, fill(if (y > .97f && k != 2) 0xFFFF4040.toInt() else (col and 0xFFFFFF) or 0xA0000000.toInt())) } } }
                for (f in 1..3) c.drawLine(170f, 22f + f * 19.5f, 306f, 22f + f * 19.5f, line(0x30FFFFFF, .7f))
                c.say("picture", 74f, 118f); c.say(if (n == 1) "waveform: the sun is burnt out" else "red · green · blue", 238f, 118f) }
            VECTOR -> { val cx = 92f; val cy = 62f; val r = 54f; c.drawCircle(cx, cy, r, fill(0xFF1B1B1B.toInt())); c.drawCircle(cx, cy, r, line(0x60FFFFFF, 1f)); c.drawLine(cx - r, cy, cx + r, cy, line(0x30FFFFFF, .8f)); c.drawLine(cx, cy - r, cx, cy + r, p)
                for ((nm, col) in listOf("R" to 0xFFE53935, "Y" to 0xFFFFEB3B, "G" to 0xFF43A047, "C" to 0xFF26C6DA, "B" to 0xFF1E5BFF, "M" to 0xFFD93BD9)) { val v = col.toInt(); val rr = Color.red(v) / 255f; val g = Color.green(v) / 255f; val b = Color.blue(v) / 255f
                    val u = (-.1146f * rr - .3854f * g + .5f * b); val w = (.5f * rr - .4542f * g - .0458f * b); val l = Math.hypot(u.toDouble(), w.toDouble()).toFloat(); val x = cx + u / l * r * .82f; val y = cy - w / l * r * .82f
                    c.drawRect(x - 4f, y - 4f, x + 4f, y + 4f, line(v, 1.4f)); c.say(nm, x + (if (x > cx) -9f else 9f), y + 3.5f) }
                c.drawLine(cx, cy, cx - .545f * r, cy - .839f * r, line(0xFFFFFFFF.toInt(), 1.4f)); val q = java.util.Random(3)
                repeat(260) { val d = 6f + 16f * q.nextFloat(); val s = q.nextGaussian().toFloat() * 1.9f; c.drawCircle(cx - .545f * d + .839f * s, cy - .839f * d - .545f * s, .9f, fill(0xB0E0A37E.toInt())) }
                c.say("skin line", cx - 22f, 132f); c.drawCircle(232f, 44f, 20f, fill(0xFFC9A48C.toInt())); c.drawRect(202f, 72f, 262f, 104f, fill(0xFF7D8790.toInt())); c.say("skin on the line: natural", 232f, 122f) }
            CENTER -> { // a door in a wall, mirrored left and right
                c.drawRect(24f, 8f, 150f, 114f, fill(0xFF8A7A66.toInt())); c.drawRect(24f, 98f, 150f, 114f, fill(0xFF55504A.toInt())); for (x in listOf(38f, 116f)) { c.drawRect(x, 34f, x + 20f, 62f, fill(0xFF9CC3DD.toInt())); c.drawLine(x + 10f, 34f, x + 10f, 62f, line(0xFFE8E8E8.toInt(), 1.4f)); c.drawRect(x, 34f, x + 20f, 62f, p) }
                c.drawRect(72f, 40f, 102f, 98f, fill(0xFF6E2F2A.toInt())); c.drawArc(72f, 25f, 102f, 55f, 180f, 180f, true, fill(0xFF6E2F2A.toInt())); c.drawCircle(97f, 70f, 1.6f, fill(0xFFFFE082.toInt()))
                c.drawLine(87f, 8f, 87f, 114f, line(A, 1.4f)); c.drawLine(24f, 61f, 150f, 61f, p); c.say("Center cross", 87f, 130f)
                // a plate from above in the square
                c.drawRect(170f, 8f, 296f, 114f, fill(0xFF6B4A35.toInt())); c.drawCircle(233f, 61f, 36f, fill(0xFFF2F2F2.toInt())); c.drawCircle(233f, 61f, 27f, line(0xFFCFCFCF.toInt(), 1.2f)); for (k in 0..5) { val a = k * PI / 3; c.drawCircle(233f + 14f * cos(a).toFloat(), 61f + 14f * sin(a).toFloat(), 6f, fill(if (k % 2 == 0) 0xFFD84B3A.toInt() else 0xFF69A84F.toInt())) }; c.drawCircle(233f, 61f, 6f, fill(0xFFF2C14E.toInt()))
                c.drawRect(188f, 16f, 278f, 106f, line(A, 1.6f)); c.say("Center square", 233f, 130f) }
            LEVEL -> for (i in 0..1) { val l = 24f + i * 146f; c.save(); c.clipRect(l, 8f, l + 126f, 108f); if (i == 0) c.rotate(7f, l + 63f, 58f)
                c.drawRect(l - 20f, -20f, l + 146f, 62f, fill(0xFFF0B27A.toInt())); c.drawCircle(l + 84f, 46f, 11f, fill(0xFFFFF1B8.toInt())); c.drawRect(l - 20f, 62f, l + 146f, 130f, fill(0xFF35617F.toInt())); c.drawRect(l + 28f, 50f, l + 44f, 62f, fill(0xFF2B2B2B.toInt())); c.drawLine(l + 36f, 34f, l + 36f, 50f, line(0xFF2B2B2B.toInt(), 1.6f)); c.restore()
                val col = if (i == 0) 0xFFFFFFFF.toInt() else 0xFF69F0AE.toInt(); c.save(); if (i == 0) c.rotate(7f, l + 63f, 80f); c.drawLine(l + 20f, 80f, l + 52f, 80f, line(col, 2.4f)); c.drawLine(l + 74f, 80f, l + 106f, 80f, p); c.restore()
                c.frame(l, 8f, l + 126f, 108f); c.say(if (i == 0) "tilted: the sea runs out" else "straight: the line is green", l + 63f, 126f) }
            THIRDS -> { c.scene(70f, 8f, 250f, 126f, 1f, false); c.drawCircle(130f, 80f, 6f, fill(0xFFC62828.toInt())); c.drawRect(126f, 86f, 134f, 104f, fill(0xFFC62828.toInt())); for (i in 1..2) { c.drawLine(70f + i * 60f, 8f, 70f + i * 60f, 126f, line(0xCCFFFFFF.toInt(), 1f)); c.drawLine(70f, 8f + i * 39.3f, 250f, 8f + i * 39.3f, p) }; c.drawCircle(130f, 86.6f, 12f, line(A, 1.8f)) }
            SPIRAL -> { // A golden rectangle: cut off a square, the rest is a golden rectangle again. A quarter circle in every square makes the spiral.
                var x = 65f; var y = 5f; var w = 190f; var h = 190f / 1.618f; c.frame(x, y, x + w, y + h); path.reset()
                for (k in 0..8) { val s = min(w, h); val mx: Float; val my: Float
                    when (k % 4) { 0 -> { mx = x + s; my = y + s; x += s; w -= s; if (k < 5) c.drawLine(x, y, x, y + h, line(0x40FFFFFF, 1f)) }
                        1 -> { mx = x; my = y + s; y += s; h -= s; if (k < 5) c.drawLine(x, y, x + w, y, line(0x40FFFFFF, 1f)) }
                        2 -> { mx = x + w - s; my = y; w -= s; if (k < 5) c.drawLine(x + w, y, x + w, y + h, line(0x40FFFFFF, 1f)) }
                        else -> { mx = x + s; my = y + h - s; h -= s; if (k < 5) c.drawLine(x, y + h, x + w, y + h, line(0x40FFFFFF, 1f)) } }
                    path.arcTo(mx - s, my - s, mx + s, my + s, 180f + 90f * (k % 4), 90f, k == 0) }
                c.drawPath(path, line(A, 2.2f)); c.drawCircle(x + w / 2, y + h / 2, 4.5f, fill(W)); c.say("The subject goes where the spiral tightens", 160f, 136f) }
            DIAGONAL -> { c.drawRect(65f, 10f, 255f, 126f, fill(0xFF2A3A44.toInt())); path.reset(); path.moveTo(65f, 126f); path.lineTo(110f, 126f); path.lineTo(255f, 14f); path.lineTo(255f, 10f); path.close(); c.drawPath(path, fill(0xFF6B6B6B.toInt())); c.drawLine(65f, 126f, 255f, 10f, line(A, 1.6f)); c.drawLine(65f, 10f, 137f, 82f, line(0xCCFFFFFF.toInt(), 1f)); c.drawLine(255f, 126f, 183f, 54f, p); c.frame(65f, 10f, 255f, 126f) }
            HDR -> { for ((i, k) in listOf(.4f, .9f, 1.7f).withIndex()) { c.scene(12f + i * 48f, 36f, 56f + i * 48f, 92f, k); }; c.arrow(162f, 64f, 186f); c.scene(196f, 18f, 308f, 104f, 1.05f); c.say("dark · normal · bright", 80f, 112f); c.say("everything visible", 252f, 122f) }
            AVERAGE -> { for (i in 0..2) { c.scene(12f + i * 48f, 36f, 56f + i * 48f, 92f); c.speck(12f + i * 48f, 36f, 56f + i * 48f, 92f, 330, 120, i + 1L) }; c.arrow(162f, 64f, 186f); c.scene(196f, 18f, 308f, 104f); c.say("noisy frames", 80f, 112f); c.say("averaged: clean", 252f, 122f) }
            HIRES -> { fun disc(l: Float, n: Int) { val s = 96f / n; for (y in 0 until n) for (x in 0 until n) { val a = (x + .5f) / n - .5f; val b = (y + .5f) / n - .5f; val r = Math.hypot(a.toDouble(), b.toDouble()); val on = r < .42 && r > .22 || r < .10; c.drawRect(l + x * s, 12f + y * s, l + (x + 1) * s + .2f, 12f + (y + 1) * s + .2f, fill(if (on) W else 0xFF2B3136.toInt())) } }
                disc(32f, 12); c.arrow(142f, 60f, 176f); disc(192f, 24); c.say("one frame", 80f, 124f); c.say("High-res", 240f, 124f) }
            STACK -> { for (i in 0..2) { for (k in 0..2) { val x = 22f + i * 48f + k * 12f; c.drawOval(x - 5f, 44f, x + 5f, 80f, if (k == i) fill(A) else fill(0xFF55585A.toInt())) } }; c.arrow(164f, 62f, 190f); for (k in 0..2) c.drawOval(216f + k * 26f, 34f, 236f + k * 26f, 90f, fill(A)); c.say("focus moves back", 82f, 104f); c.say("all sharp", 252f, 112f) }
            ND -> { for (i in 0..1) { val l = 20f + i * 150f; c.drawRect(l, 14f, l + 130f, 104f, fill(0xFF36454F.toInt())); val q = java.util.Random(4)
                if (i == 0) repeat(70) { val x = l + 45f + q.nextFloat() * 40f; val y = 18f + q.nextFloat() * 80f; c.drawLine(x, y, x + q.nextFloat() * 5f - 2.5f, y + 5f, line(0xFFDDE8EE.toInt(), 1.6f)) } else for (k in 0..19) c.drawLine(l + 46f + k * 2f, 16f, l + 44f + k * 2.2f, 100f, line(Color.argb(90 + (k * 37) % 90, 225, 236, 242), 2.6f)); c.frame(l, 14f, l + 130f, 104f) }; c.say("1/250 s", 85f, 122f); c.say("ND, 1 s", 235f, 122f) }
            TRAILS -> { c.drawRect(40f, 10f, 280f, 116f, fill(0xFF0D1220.toInt())); path.reset(); path.moveTo(60f, 116f); path.lineTo(155f, 48f); path.lineTo(170f, 48f); path.lineTo(270f, 116f); path.close(); c.drawPath(path, fill(0xFF1D222C.toInt()))
                for (k in 0..3) { path.reset(); path.moveTo(75f + k * 14f, 116f); path.quadTo(140f + k * 4f, 66f, 157f + k, 48f); c.drawPath(path, line(0xFFFFE9B0.toInt(), 1.8f)); path.reset(); path.moveTo(205f + k * 14f, 116f); path.quadTo(176f + k * 4f, 66f, 164f + k, 48f); c.drawPath(path, line(0xFFFF4B3A.toInt(), 1.8f)) }; c.say("30 s: cars become lines", 160f, 132f) }
            STARS -> for (i in 0..1) { val l = 20f + i * 150f; c.save(); c.clipRect(l, 14f, l + 130f, 104f); c.drawRect(l, 14f, l + 130f, 104f, fill(0xFF0B1024.toInt())); val q = java.util.Random(7)
                repeat(34) { val a = q.nextFloat() * 6.28f; val r = 10f + q.nextFloat() * 95f; val cx = l + 40f; val cy = 90f; if (i == 0) c.drawArc(cx - r, cy - r, cx + r, cy + r, Math.toDegrees(a.toDouble()).toFloat(), 14f, false, line(0xFFDDE6FF.toInt(), 1.1f)) else c.drawCircle(cx + r * cos(a), cy + r * sin(a), 1.2f, fill(0xFFFFFFFF.toInt())) }
                path.reset(); path.moveTo(l, 104f); path.lineTo(l, 88f); path.lineTo(l + 50f, 76f); path.lineTo(l + 130f, 92f); path.lineTo(l + 130f, 104f); path.close(); c.drawPath(path, fill(0xFF05070C.toInt())); c.restore(); c.frame(l, 14f, l + 130f, 104f); c.say(if (i == 0) "stars as short lines" else "stars followed: points", l + 65f, 122f) }
            TIMELAPSE -> { for (i in 0..3) { val l = 14f + i * 76f; c.scene(l, 24f, l + 64f, 78f, 1f - i * .2f, false); c.drawCircle(l + 10f + i * 13f, 34f + i * 8f, 5f, fill(0xFFFFE082.toInt())); c.say(listOf("18:00", "18:05", "18:10", "18:15")[i], l + 32f, 94f); if (i < 3) c.drawCircle(l + 70f, 51f, 1.5f, fill(A)) }; c.say("a photo every few seconds → film", 160f, 118f) }
            LENSES -> { c.scene(50f, 8f, 270f, 124f); for ((i, a) in listOf("13" to 1f, "24" to .54f, "67" to .22f, "111" to .12f).withIndex()) { val w = 110f * a.second; val h = 58f * a.second; c.drawRect(160f - w * 1f, 66f - h, 160f + w, 66f + h, line(if (i == 0) W else A, 1.6f)); if (i < 3) c.say(a.first, 160f - w + 11f, 66f - h + 11f, W) else c.say(a.first, 160f, 84f, W) } }
            AFMODES -> { val nm = listOf("AF-S: once", "AF-C: always", "AF-T: follows", "MF: you")
                for (i in 0..3) { val x = 8f + i * 77f; c.frame(x, 14f, x + 70f, 96f); val g = 0xFF69F0AE.toInt()
                    when (i) { 0 -> { c.drawCircle(x + 35f, 55f, 10f, fill(0xFFE3C16B.toInt())); c.drawRect(x + 19f, 39f, x + 51f, 71f, line(g, 1.8f)) }
                        1 -> { for (k in 0..2) c.runner(x + 18f + k * 16f, 56f, Color.argb(70 + 90 * k, 232, 232, 232)); c.drawRect(x + 36f, 30f, x + 66f, 74f, line(g, 1.8f)) }
                        2 -> { path.reset(); path.moveTo(x + 10f, 80f); path.quadTo(x + 20f, 30f, x + 50f, 42f); c.drawPath(path, line(0x80FFFFFF.toInt(), 1.2f)); c.drawCircle(x + 50f, 42f, 7f, fill(0xFFE3C16B.toInt())); c.drawRect(x + 38f, 30f, x + 62f, 54f, line(A, 2f)) }
                        else -> { for (k in 0..8) c.drawLine(x + 7f + k * 7f, 84f, x + 7f + k * 7f, if (k == 4) 66f else 76f, line(if (k == 4) A else W, if (k == 4) 2.2f else 1.2f)); c.say("50 cm", x + 35f, 56f, A) } }
                    c.say(nm[i], x + 35f, 114f) } }
            MAGNIFY -> { c.scene(20f, 14f, 140f, 104f); c.drawCircle(98f, 60f, 5f, fill(0xFFC62828.toInt())); c.drawRect(82f, 48f, 114f, 72f, line(A, 1.8f)); c.arrow(146f, 59f, 168f)
                c.save(); c.clipRect(180f, 14f, 300f, 104f); c.drawRect(180f, 14f, 300f, 104f, fill(0xFF8FBCE6.toInt())); c.drawRect(180f, 80f, 300f, 104f, fill(0xFF5C8A4A.toInt())); c.drawCircle(240f, 59f, 19f, fill(0xFFC62828.toInt())); c.restore(); c.frame(180f, 14f, 300f, 104f, A, 1.8f)
                c.drawRect(184f, 18f, 212f, 39f, fill(0xFF26292B.toInt())); c.frame(184f, 18f, 212f, 39f); c.drawRect(198f, 26f, 206f, 32f, line(A, 1.4f)); c.say("whole picture", 80f, 122f); c.say("focus zoom", 240f, 122f) }
            CLOSEST -> for ((i, a) in listOf("13" to "5 cm", "24" to "10 cm", "67" to "40 cm", "111" to "80 cm").withIndex()) { val y = 24f + i * 26f; val r = floatArrayOf(.10f, .17f, .52f, .97f)[i]; c.say("${a.first} mm", 28f, y + 3.5f)
                c.drawRect(52f, y - 7f, 52f + 200f * r, y + 7f, fill(0x40FF5252)); c.drawRect(52f + 200f * r, y - 7f, 268f, y + 7f, fill(0x5069F0AE)); c.drawLine(52f + 200f * r, y - 9f, 52f + 200f * r, y + 9f, line(A, 2f)); c.say(a.second, 292f, y + 3.5f); if (i == 3) c.say("red: too close · for example on a Galaxy S25 Ultra", 160f, 128f, 0xFF9E9E9E.toInt()) }
            RAWCLIP -> { c.scene(20f, 16f, 134f, 100f, 1.3f); c.say("the photo", 77f, 118f); for ((k, a) in listOf(0xFFE53935 to .62f, 0xFF43A047 to .81f, 0xFF1E88E5 to .70f).withIndex()) { val y = 34f + k * 21f
                    c.drawRect(164f, y - 6f, 294f, y + 6f, fill(0xFF26292B.toInt())); c.drawRect(164f, y - 6f, 164f + 130f * a.second, y + 6f, fill(a.first.toInt())) }; c.drawLine(294f, 22f, 294f, 90f, line(W, 1.6f)); c.say("limit of the sensor", 250f, 104f); c.say("room left: +0.3 EV", 229f, 122f, A) }
            BRACKET -> { for ((i, k) in listOf(.35f, 1f, 1.7f).withIndex()) { val x = 14f + i * 100f; c.scene(x, 20f, x + 92f, 90f, k); c.frame(x, 20f, x + 92f, 90f); c.say(listOf("−2 EV", "0", "+2 EV")[i], x + 46f, 108f) }; c.say("three files, choose later", 160f, 128f, 0xFF9E9E9E.toInt()) }
            MULTI -> { val leaf = { l: Float, a: Int -> val q = java.util.Random(9); c.save(); c.clipRect(l, 24f, l + 84f, 94f); repeat(26) { val x = l + q.nextFloat() * 84f; val y = 24f + q.nextFloat() * 70f; c.save(); c.rotate(q.nextFloat() * 180f, x, y); c.drawOval(x - 9f, y - 3.5f, x + 9f, y + 3.5f, fill((a shl 24) or 0x7DBB5A)); c.restore() }; c.restore() }
                val head = { l: Float, a: Int -> c.drawCircle(l + 42f, 50f, 16f, fill((a shl 24) or 0xC9A48C)); c.drawRect(l + 20f, 72f, l + 64f, 94f, fill((a shl 24) or 0x4F6E8C)) }
                for (i in 0..2) { val l = 14f + i * 104f; c.drawRect(l, 24f, l + 84f, 94f, fill(0xFF14181B.toInt())); if (i != 1) head(l, 255); if (i != 0) leaf(l, if (i == 1) 255 else 170); c.frame(l, 24f, l + 84f, 94f) }
                t.textSize = 16f; c.say("+", 108f, 64f, A); c.say("=", 212f, 64f, A); t.textSize = 9.5f; c.say("one photo made of two", 160f, 116f) }
            BURST -> { for (i in 0..5) { val l = 12f + i * 50f; c.frame(l, 24f, l + 45f, 84f); val y = floatArrayOf(68f, 60f, 51f, 49f, 58f, 68f)[i]; c.runner(l + 23f, y, if (i == 3) A else W) }; c.drawLine(12f, 98f, 307f, 98f, line(0xFF9E9E9E.toInt())); c.say("hold the shutter: many photos, keep the best", 160f, 116f) }
            ZSL -> { c.drawLine(20f, 60f, 300f, 60f, line(0xFF9E9E9E.toInt())); for (i in 0..9) { val x = 34f + i * 27f; c.drawRect(x - 9f, 48f, x + 9f, 72f, if (i == 6) fill(A) else fill(if (i < 6) 0xFF55585A.toInt() else 0xFF26292B.toInt())) }
                c.drawLine(196f, 22f, 196f, 44f, line(W, 2f)); c.drawLine(196f, 44f, 191f, 38f, p); c.drawLine(196f, 44f, 201f, 38f, p); c.say("you press", 196f, 16f); c.say("frames kept ready", 100f, 92f); c.say("saved: this very moment", 210f, 92f, A) }
            TRIGGER -> { for (i in 0..1) { val l = 20f + i * 150f; c.save(); c.clipRect(l, 14f, l + 130f, 104f); c.drawRect(l, 14f, l + 130f, 104f, fill(0xFF1A2030.toInt())); c.drawRect(l, 88f, l + 130f, 104f, fill(0xFF0B0E14.toInt()))
                    if (i == 1) { path.reset(); path.moveTo(l + 70f, 14f); path.lineTo(l + 56f, 40f); path.lineTo(l + 72f, 46f); path.lineTo(l + 52f, 88f); c.drawPath(path, line(0xFFE8ECFF.toInt(), 2.6f)) }; c.restore(); c.frame(l, 14f, l + 130f, 104f, if (i == 1) A else 0xFF9E9E9E.toInt()) }
                c.say("watching …", 85f, 122f); c.say("something changes: photo", 235f, 122f, A) }
            ZOOMING -> { val v = listOf("13", "24", "50", "67", "111"); c.drawLine(24f, 60f, 296f, 60f, line(0xFF55585A.toInt(), 1.2f)); for ((i, m) in v.withIndex()) { val x = 40f + i * 60f; if (i == 2) { c.drawCircle(x, 60f, 17f, fill(0xFF14181B.toInt())); c.drawCircle(x, 60f, 17f, line(A, 1.8f)) } else c.drawCircle(x, 60f, 14f, fill(0xFF1B1B1B.toInt()))
                    c.say(m, x, 63.5f, if (i == 2) A else W); if (i != 2) c.drawCircle(x, 72f, 1.6f, fill(W)) }; c.say("dot = a real lens", 70f, 104f); c.say("no dot = crop", 160f, 30f, A); c.say("pinch or slide", 250f, 104f) }
            PACK -> { for (i in 0..1) { val l = if (i == 0) 50f else 196f; val h = if (i == 0) 84f else 50f; c.drawRect(l, 104f - h, l + 74f, 104f, fill(if (i == 0) 0xFF55585A.toInt() else 0xFF4F7A5A.toInt())); c.frame(l, 104f - h, l + 74f, 104f); c.say("DNG", l + 37f, 104f - h / 2 + 3.5f, W); c.say(if (i == 0) "24 MB" else "about 14 MB", l + 37f, 120f) }
                c.arrow(134f, 70f, 184f); c.say("same pixels", 159f, 60f) }
            FILMS -> { val m = listOf(floatArrayOf(1f, 1f, 1f), floatArrayOf(1.1f, .98f, .78f), floatArrayOf(.86f, 1f, 1.12f), floatArrayOf(-1f, 0f, 0f)); for (i in 0..3) { val l = 10f + i * 76f; c.scene(l, 26f, l + 70f, 86f); if (i > 0) { val o = m[i]
                        if (o[0] < 0) { val cm = android.graphics.ColorMatrix().apply { setSaturation(0f) }; val lay = Paint().apply { colorFilter = android.graphics.ColorMatrixColorFilter(cm) }; c.saveLayer(l, 26f, l + 70f, 86f, lay); c.scene(l, 26f, l + 70f, 86f); c.restore() }
                        else c.drawRect(l, 26f, l + 70f, 86f, fill(if (i == 1) 0x48FFB050 else 0x404070FF)) }; c.frame(l, 26f, l + 70f, 86f, if (i == 1) A else 0xFF9E9E9E.toInt(), if (i == 1) 2f else 1.2f); c.say(listOf("Standard", "warm", "cool", "black & white")[i], l + 35f, 104f) } }
            GALLERY -> { for (y in 0..1) for (x in 0..2) { val l = 24f + x * 42f; val u0 = 18f + y * 44f; c.scene(l, u0, l + 38f, u0 + 40f, .7f + .15f * (x + y)); if (x == 1 && y == 0) { c.frame(l, u0, l + 38f, u0 + 40f, A, 2.4f); c.drawCircle(l + 31f, u0 + 8f, 5f, fill(A)) } }
                c.arrow(158f, 60f, 180f); c.scene(190f, 18f, 300f, 102f); c.say("hold: select several", 86f, 122f); c.say("hold: see the original", 245f, 122f) }
            PRESETS -> { for ((i, a) in listOf("Night tripod" to "M · ISO 1600 · 10 s", "Street" to "S · 1/500 · AF-C", "Portrait" to "67 mm · Face").withIndex()) { val y = 14f + i * 38f; c.drawRect(60f, y, 260f, y + 32f, fill(if (i == 1) A else 0xFF26292B.toInt())); val ink = if (i == 1) 0xFF111111.toInt() else W
                    path.reset(); path.moveTo(72f, y + 7f); path.lineTo(82f, y + 7f); path.lineTo(82f, y + 24f); path.lineTo(77f, y + 19f); path.lineTo(72f, y + 24f); path.close(); c.drawPath(path, line(ink, 1.5f)); c.say(a.first, 125f, y + 19.5f, ink); c.say(a.second, 210f, y + 19.5f, ink) } }
            RAW -> { for (i in 0..1) { val l = 24f; val y = 30f + i * 46f; val n = if (i == 0) 8 else 32; val w = 272f / n; for (k in 0 until n) c.drawRect(l + k * w, y, l + (k + 1) * w + .3f, y + 24f, fill(grey(k * 255 / (n - 1)))); }; c.say("JPEG: few steps, done", 160f, 24f); c.say("RAW: many steps, room for editing", 160f, 118f) }
        }
        c.restore()
    }
    companion object { const val SHUTTER = 1; const val ISO = 2; const val MODES = 3; const val EV = 4; const val AREAS = 5; const val PEAKING = 6; const val METER = 7; const val WB = 8; const val ZEBRA = 9; const val FC = 10; const val HISTOGRAM = 11
        const val THIRDS = 12; const val SPIRAL = 13; const val DIAGONAL = 14; const val HDR = 15; const val AVERAGE = 16; const val HIRES = 17; const val STACK = 18; const val ND = 19; const val TRAILS = 20; const val STARS = 21; const val TIMELAPSE = 22; const val LENSES = 23; const val RAW = 24
        const val WAVE = 25; const val PARADE = 26; const val VECTOR = 27; const val CENTER = 28; const val LEVEL = 29
        const val AFMODES = 30; const val MAGNIFY = 31; const val CLOSEST = 32; const val RAWCLIP = 33; const val BRACKET = 34; const val MULTI = 35; const val BURST = 36; const val ZSL = 37; const val TRIGGER = 38; const val ZOOMING = 39; const val PACK = 40; const val FILMS = 41; const val GALLERY = 42; const val PRESETS = 43 }
}
