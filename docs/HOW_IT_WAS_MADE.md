# How PhotoCam Ultra was made

This guide explains every part of the app well enough to build it again from an empty folder: what the problem was, the idea that solves
it, where the code is and what went wrong on the way. Names in `code style` are classes and functions; all of them are listed with links
in [REFERENCE.md](REFERENCE.md).

1. [Tools and links](#1-tools-and-links)
2. [An Android app without Gradle](#2-an-android-app-without-gradle)
3. [In which order to build it again](#3-in-which-order-to-build-it-again)
4. [The camera](#4-the-camera)
5. [Exposure and metering](#5-exposure-and-metering)
6. [Focus](#6-focus)
7. [The live picture](#7-the-live-picture)
8. [Lenses and zoom](#8-lenses-and-zoom)
9. [Writing DNG files](#9-writing-dng-files)
10. [Merging frames](#10-merging-frames)
11. [Film looks, effects and LUTs](#11-film-looks-effects-and-luts)
12. [Timelapse, triggers and bursts](#12-timelapse-triggers-and-bursts)
13. [Screens, gallery and settings](#13-screens-gallery-and-settings)
14. [When something goes wrong](#14-when-something-goes-wrong)
15. [Testing](#15-testing)
16. [Papers and specifications](#16-papers-and-specifications)

---

## 1. Tools and links

The app itself uses **no libraries** except the Kotlin standard library: everything else comes with Android. That keeps the APK under 1 MB
and means nothing breaks when a library is given up.

| Tool | Version | What for | Link |
|---|---|---|---|
| JDK | 17 | runs the compiler and the Android tools | [adoptium.net](https://adoptium.net) |
| Kotlin | 2.1.21 | the language; `kotlinc` for the build without Gradle | [releases](https://github.com/JetBrains/kotlin/releases/tag/v2.1.21) |
| Android SDK platform | 35 | `android.jar`, the interface to Android | [command line tools](https://developer.android.com/tools/help) |
| Android build tools | 35.0.0 | `aapt2`, `d8` / R8, `zipalign`, `apksigner` | [aapt2](https://developer.android.com/tools/aapt2) |
| Gradle + Android plugin | 8.14.3 / 8.10.1 | only for Android Studio and the automatic build | [building from the command line](https://developer.android.com/build/building-cmdline) |
| Python 3 with NumPy, SciPy, OpenCV | any recent | only to make film tables again | [numpy](https://numpy.org), [scipy](https://scipy.org), [opencv](https://opencv.org) |

Parts of Android the app is built on:

| Part | Used in | Link |
|---|---|---|
| Camera2 | `CameraController`, `Lenses` | [guide](https://developer.android.com/media/camera/camera2/capture-sessions-requests) |
| Several streams at once | `createSession` | [guide](https://developer.android.com/media/camera/camera2/multiple-camera-streams-simultaneously) |
| Lenses behind one camera | `Lenses` | [guide](https://developer.android.com/media/camera/camera2/multi-camera) |
| OpenGL ES 2 | `GlPreview` | [guide](https://developer.android.com/develop/ui/views/graphics/opengl) |
| MediaCodec, MediaMuxer | `TimelapseVideo` | [reference](https://developer.android.com/reference/android/media/MediaCodec) |
| MediaStore | `Storage` | [guide](https://developer.android.com/training/data-storage/shared/media) |
| FaceDetector | `Faces` | [reference](https://developer.android.com/reference/android/media/FaceDetector) |
| SharedMemory | `Frames` | [reference](https://developer.android.com/reference/android/os/SharedMemory) |

---

## 2. An Android app without Gradle

An APK is a ZIP file with a compiled manifest, resources and machine code for Android. [`build.sh`](../build.sh) makes one in five steps:

1. **Resources.** `aapt2 compile` turns the XML files into a binary form, `aapt2 link` joins them with the manifest into a first APK.
   The film tables go in as assets (`-A`).
2. **Kotlin.** `kotlinc -classpath android.jar` compiles all files at once into `classes.jar`.
3. **R8** removes what isn't used, optimises the rest and writes `classes.dex`. This matters for speed: small functions called for every
   pixel are built into their loops. `tools/r8.pro` lists what Android starts by name and must keep. Names are not scrambled, so crash
   reports stay readable.
4. **Package.** The dex file is added to the APK, `zipalign` puts files on 4-byte boundaries.
5. **Sign.** `apksigner` signs with a private key. Android only installs an update that has the same signature as the installed app.

Two names look alike but are different things:

- the **package** `com.photocamultra` is where the code lives;
- the **app id** `com.rawlab.camera` is the app's identity on phones, from its first name. It never changes, or phones would see a different
  app and updates and settings would be lost. For your own version choose your own: `APP_ID=org.example.mycamera ./build.sh`.

**Lesson learned:** `kotlinc … | grep` hides the compiler's exit code. The script therefore searches the log for `error:` and stops by itself.

---

## 3. In which order to build it again

Each step gives an app that works, so you always have something to try.

1. **Skeleton**: manifest, one Activity, camera permission, `build.sh`.
2. **Preview**: open the first camera, show it in a `GlPreview`.
3. **One photo**: JPEG through an `ImageReader`, saved with MediaStore.
4. **RAW**: `RAW_SENSOR` stream and `DngWriter`. Check the file in a RAW editor before going on.
5. **Exposure**: P, S, ISO, M; the wheels.
6. **Focus**: AF-S by tapping, then AF-C, MF, tracking.
7. **Helpers**: histogram, zebra, false colour, peaking.
8. **All lenses** and the lens strip.
9. **Merging**: first a plain average of equal frames, then alignment, then different exposures.
10. **Colour**: one LUT in the shader and in the JPEG, then films and effects.
11. **Everything else**: gallery, presets, timelapse, tutorial, error reports.

Decide the four directions first (see "Directions" in [ARCHITECTURE.md](ARCHITECTURE.md)): the sensor lies sideways in the phone, the screen
stands upright, the photo is turned as the phone was held, and front cameras are mirrored. Most early faults came from mixing them up.

---

## 4. The camera

*Code: `CameraController`, `Lenses`, `Frames`*

**Streams.** One Camera2 session delivers up to four pictures of the same moment: the preview (to OpenGL), a small YUV picture for analysis,
the RAW and a JPEG. Not every phone can do all four. `createSession` tries, and when Android refuses, it tries again without the analysis
stream and then without the JPEG.

**One photo.** `capture` sends a request with a fixed exposure. RAW, JPEG and the result (exposure, colour, focus) arrive separately and in
any order. A `Pending` object waits for them; `onImage` matches them by time stamp and `tryComplete` saves when all are there.

**Series.** Two ways, because they need different things:
- *One after the other* (`next`): each frame waits for the one before. For focus steps, where the lens has to move.
- *Pipelined* (`pumpFast`): 3–6 requests are always queued, so the sensor never waits. For merges and bursts.

**Memory is the hard part.** A 50 MP RAW frame takes 100 MB and the camera only lends out a few buffers. Rules that came out of crashes:
- Copy each frame into `SharedMemory` at once (`FramePool`) and give the camera's buffer back. That memory lies outside the app's heap limit.
- `drain` never asks for more images than were lent out (this was the crash "maxImages has already been acquired").
- When memory is full, slow down (`next` waits) instead of failing.

**Finding the lenses.** `Lenses` goes through all cameras and, for each logical camera, through the physical ones behind it. The focal length
as people know it is `real focal length × 43.27 / diagonal of the sensor` (43.27 mm is the diagonal of 35 mm film). Cameras that only measure depth are left out.

**Zero shutter lag** (`instantFrame`). With the option on, RAW runs along with the preview and `ring` keeps the last three frames. When the
shutter is pressed, the newest one becomes the photo, but only if its exposure is what the photo would have got and focus is at rest.

---

## 5. Exposure and metering

*Code: `CameraController.planned`, `aeRegions`, `Analyzer`*

**P** lets the phone meter and reads shutter and ISO from the results. **S** and **ISO** keep the product of time and ISO: if the phone would
take 1/100 s at ISO 200 and you want 1/400 s, ISO becomes 800. If that is more than the sensor offers, the error is shown in stops. **M**
switches the phone's metering off (`CONTROL_AE_MODE_OFF`).

**Android 16** can meter with a fixed ISO or shutter itself. The app uses that where it exists (`priorityFor`), so the live picture equals the
photo. The setting isn't in the SDK the app is built with, so its key is made by name.

**Metering areas.** Matrix sends no area. Center-weighted sends a box of 40 % of the width, spot one of 6 % (`rectAt`). Front cameras are
shown mirrored, so the place has to be mirrored back (`toSensor`).

**White balance in kelvin.** The phone has no such setting. The app reads the amplification the phone uses for daylight (`calibrateWb`), and
scales red and blue by how much a black body of the wanted temperature differs from daylight. The colour of a temperature comes from
[Tanner Helland's formula](https://tannerhelland.com/2012/09/18/convert-temperature-rgb-algorithm-code.html).

**Scopes** (`Scopes`). A small upright picture of 128×128 pixels is taken from the analysis stream about 12 times a second and turned as the phone is held. The *histogram* counts 64 steps per colour. *Waveform* and *RGB parade*
count, for every column of the picture, how often each brightness occurs. The *vectorscope* counts the two colour differences of Rec. 709; the skin line lies at 123°, because skin of every tone has nearly the same hue.

**Zebra and false colour.** Zebra and false colour are done in the shader, per
pixel of the live picture. False colours follow brightness in percent: green 42–52 (middle grey), pink 58–68 (light skin), red from 99.

**RAW clipping check** (`rawStats`). The histogram describes a JPEG. After a single photo the app reads every fourth Bayer block of the real
RAW, counts burnt-out pixels per colour and says how much brighter the photo could have been: the distance of the 99.9th percentile to white.

---

## 6. Focus

*Code: `CameraController.tapFocus`, `spotAf`, `Tracker`, `Faces`, `Analyzer`*

**The Samsung problem.** Camera2 lets an app set a focus area in continuous mode. Samsung phones respect it for a moment and then focus on the
middle again. The way round (`spotAf`, `kickAf`): single focus runs (`AF_MODE_AUTO` + trigger), which do respect the area.
`Analyzer.SpotWatch` watches the picture there and starts a new run when it has changed and is calm again. Brightness changes alone don't count,
because each patch is divided by its mean.

**Tracking, AF-T** (`Tracker`). Template matching on a picture about 320 pixels wide:
1. The tapped patch of 32×32 pixels is stored with mean 0 and length 1. The product of two such patches is their *normalised cross-correlation*:
   1 means equal, whatever the brightness.
2. Every frame: a wide search on the half-size picture around the expected place (last place plus speed), then ±3 pixels at full size, in three
   sizes.
3. Two templates: the first look never changes, so the box can't creep onto the background; the second slowly learns how the subject turns.
4. When the match gets poor the subject counts as lost, and the whole frame is searched for its first look.

**Faces.** Some cameras report faces (`STATISTICS_FACES`). If a lens hasn't reported one yet, `FaceFinder` searches itself with Android's old
`FaceDetector` a few times a second, once small and fast, once finer for distant faces; in between the `Tracker` follows the main face. The main
face is the one with the best mix of size, certainty and closeness to the middle, with a bonus for the present one, so the box doesn't jump
between two people.

**AF points.** Android doesn't say where the phone focused. `Analyzer.dots` measures instead: on a 13×9 grid it compares the steepest edge with
the contrast in that place. A sharp edge climbs within a pixel or two, a blurred one slowly. Showing all sharp places was a mess, so only the
strongest connected group is drawn, at most nine points. Two tricks against flicker: a point that is on goes off a little later than it came
on, and the present group gets a bonus.

**Focus peaking** is in the shader: brightness differences to the neighbours above a limit are coloured.

**Focus zoom** enlarges the texture in the shader (`uMag`), so it costs nothing. `FocusMap` draws the small map; it gets its own picture from the
analysis stream, mirrored for front cameras.

**Manual focus.** Focus is set in dioptres (1 / metres): 0 is infinity, 10 is 10 cm. The wheel shows distance, depth of field and hyperfocal
distance, worked out from focal length, aperture and a circle of confusion of 1/1500 of the sensor's diagonal.

---

## 7. The live picture

*Code: `GlPreview`, `OverlayView`, `FilterStrip`*

The camera writes into a `SurfaceTexture`; a fragment shader draws it and does everything that depends on single pixels: LUT, zebra, false colour,
peaking, grain, halation, glow, vignette. That is why these follow the picture without delay. OpenGL ES 2 has no 3D textures, so a LUT with
33 steps is stored as 33 squares side by side; two lookups are mixed along blue (`lut3`).

`OverlayView` lies on top and draws lines and text: frame, guides, level, focus box, faces, histogram.

**Filter strip.** Each square needs the live picture in its own colours. The analyzer makes one picture of 96×96 pixels, and only the squares on
screen are coloured, about 25 times a second, on their own thread. If the thread is still busy, a frame is skipped.

**Battery saving** makes the preview smaller and slower, analyses less and closes the camera when nobody touches the phone.

---

## 8. Lenses and zoom

*Code: `MainActivity.pinchTo`, `pinchGoOn`, `GlPreview.zoomTo`, `LensStrip` in `Views`*

A phone zooms by cropping and by changing lenses. `CONTROL_ZOOM_RATIO` should do both, but on the S25 Ultra it only cropped for other apps. So the
app changes lenses itself:

1. The fingers give a focal length (`pinchMm`).
2. As soon as it reaches the next lens, that lens is opened.
3. Until its first picture arrives, the last picture of the old lens keeps growing with the fingers.
4. `onCameraReady` checks whether it is still the right lens; the fingers may have moved on.

Only one lens opens at a time.

**Changing lenses fast.** Closing one camera and opening the next is slow. Phones often combine their back lenses into one logical camera; its lenses are then
chosen with `setPhysicalCameraId` for each stream. When the next lens is part of the camera that is already open, `CameraController.open` keeps it open and only makes a new
session. `Lens.twin` finds such a way even for lenses that are also listed on their own.

**Stabilisation.** The logical main camera of some phones doesn't let apps switch it. The lens behind it does, so with stabilisation off the app opens that one (`Lens.steady`).

---

## 9. Writing DNG files

*Code: `DngWriter`, `LJpeg`, `Storage` (`DngXmp`, `PreviewImages`), `RawLook`*

Android has a `DngCreator`, but it failed on the S25 Ultra and can't write merged pictures. A DNG is a TIFF file with extra tags; the
[specification](https://helpx.adobe.com/camera-raw/digital-negative.html) is public.

**Layout.** The first directory holds a JPEG preview and the tags for the whole file; a sub-directory holds the Bayer data. All tags are written in
rising order; places are counted first and filled in afterwards.

| Tag | Meaning | From Camera2 |
|---|---|---|
| 50714, 50717 | black and white level | `SENSOR_DYNAMIC_BLACK_LEVEL`, `…WHITE_LEVEL` |
| 33421, 33422 | order of the colour filters | `SENSOR_INFO_COLOR_FILTER_ARRANGEMENT` |
| 50721, 50722 | colour matrices for two lights | `SENSOR_COLOR_TRANSFORM1/2` |
| 50728 | white balance of this photo | `SENSOR_NEUTRAL_COLOR_POINT` |
| 50730 | how much brighter to open it | from the merge |
| 51009 | lens shading, as a GainMap | `STATISTICS_LENS_SHADING_CORRECTION_MAP` |
| 51041 | noise profile | `SENSOR_NOISE_PROFILE` |

**Packing without loss** (`LJpeg`). Neighbouring pixels of the same colour are almost equal. Two Bayer columns are stored as two components, so each
pixel is predicted from the nearest one of its own colour; only the difference is written, and frequent differences get short codes (Huffman).
That is *lossless JPEG*, annex H of the [JPEG standard](https://www.w3.org/Graphics/JPEG/itu-t81.pdf). Tiles of 512×512 are packed independently, so all
cores can work.

**Crop and film in Lightroom.** Both are written as XMP settings, so they can be changed or removed there. The film's name goes into the app's own field
`photocam:Film`; writing plain text into `crs:Look` made Lightroom ignore all settings, because that field is a structure.

**JPG from RAW** (`Develop`). Merged photos and RAW-only bursts have no JPG from the camera. `RawFile.read` reads the app's own DNGs back, plain or packed
(`LJpeg.decode`). Every pixel then goes through: black level, lens shading, white balance; the two missing colours with the 5 × 5 filters of
[Malvar, He and Cutler](https://www.microsoft.com/en-us/research/publication/high-quality-linear-interpolation-for-demosaicing-of-bayer-patterned-color-images/);
noise reduction that compares neighbours with the noise this sensor should have (colour: 9 × 9 pixels plus smoothed 4 × 4 blocks where it is very noisy, brightness: 5 × 5);
sharpening of what stands out from the noise; the camera's colour matrix and the contrast curve of `RawLook`. Values below black are kept until the end, because cutting them
first would tint the shadows. The film look and crop are added by the same code that shares photos (`PhotoEdit.cook`).

**Previews.** Phone galleries can't develop RAW and only show the JPEG inside. `RawLook` develops merges for that: white balance, colour matrix,
contrast curve.

---

## 10. Merging frames

*Code: `MergeSession`, `Stackers`, `Align`, `MergePlan`. More detail: [MERGING.md](MERGING.md)*

All merging happens on the RAW values, before any colour is worked out, and the result is a normal Bayer DNG.

### Lining up (`Align`)

1. Every 2×2 block becomes one brightness value; from that a pyramid at 1/2, 1/8 and 1/16 size.
2. `global` finds one shift for the frame: it compares the smallest pictures at every shift up to ±160 pixels, refines the best three, and always tries
   "no shift" too. Several candidates, because a fence or tiles fit at many places.
3. `tiles` lets every 64×64 block move a little from there. A tile may only leave the common shift for a *clear* gain, since noise alone always finds a
   slightly better place. A tile that disagrees with its neighbours is replaced by their middle value.
4. For the double-size mode the shift is refined to a fraction of a pixel with
   [Lucas–Kanade](https://ri.cmu.edu/?p=15101): from the slope of the brightness and the remaining difference one can work out how far to move.
5. Where movement must stay blurred (ND, light trails), `rigid` takes only the shift, turn and size change that explain most tiles.

Shifts are rounded to even pixels, so red stays on red.

### HDR and low noise (`HdrStacker`)

Frames are divided by their exposure and averaged, but not equally: each counts by `1 / noise`, which follows from the noise profile. Pixels near white
fade out, burnt-out ones don't count. *Deghosting*: if a pixel differs from the reference by more than the noise explains, its weight goes to zero, so
a moving person comes from one frame. The idea of merging aligned RAW bursts is described in Google's
[HDR+ paper](https://research.google/pubs/burst-photography-for-high-dynamic-range-and-low-light-imaging-on-mobile-cameras/).

Low noise adds three things, because averaging can remove noise but never blur. `lowPlan` (MainActivity) keeps each shutter at half of 1 / focal length.
`Sharp` measures every frame, across and down separately, since a hand shakes in one direction: the sharpest of the first three becomes the
reference, smeared ones count less. And because frames can only be moved by even pixels, `quadsFit` lets the frames count most that already lie right.

`MergePlan.frames` chooses the exposures: from the highlight to the shadow exposure in steps of at most 2 EV. A frame that would be too long for a hand
is taken several times instead.

**Software dual gain.** At a high ISO the noise of the sensor's electronics counts less. So the repeated bright frames use a higher ISO: they burn out
early, but bright parts come from the dark frames anyway.

### Light trails (`TrailStacker`)

"Brightest value wins" has a fault: a light crossing from one frame to the next leaves half its light in each, which shows as a gap. The
cure is to compare *pairs* of neighbouring frames, minus what is always there. Where nothing moves, the average is used, because "brightest wins" would
collect the noise. Even more important is the exposure: frames as long as the lens allows, up to 1 s, at a low ISO.

### Night sky (`StarStacker`, `Stars`)

1. Find points of light with a dark ring around them.
2. Match them with the first frame: all pairs vote for a shift, the winner is refined to a turn plus shift.
3. Stack twice: once turned with the stars, once unmoved.
4. Every tile collects evidence for "sky" or "ground"; the border is the cheapest path from left to right (dynamic programming).
5. In the sky the brightest value of every pixel is left out. That removes planes and satellites.

**Short longest shutter.** Android tells apps the longest single exposure of each lens; on a Galaxy S25 Ultra it is 1/6 to 1/3 s. `nightPlan` therefore fills the chosen total time with such frames. One of
them alone is too dark to find stars in, so `MergeSession.bundle` first adds up about two seconds of frames, in which the sky hardly moves. The average of all frames is then as clean as a long exposure but still as
dark as a short one, so the result is made brighter by *wanted time / frame time*. Two stops of that go into the DNG tag BaselineExposure instead of the pixels, so lamps and bright stars can still be recovered.

### Focus stacking (`FocusStacker`)

Each frame is split into layers of detail, a [Laplacian pyramid](https://persci.mit.edu/pub_abstracts/pyramid83_abs.html). For every layer and place the
sharpest frame wins; then the layers are added up again. Cutting out whole areas would leave visible borders. Focus changes the picture size a little, so
`scaleShift` corrects that first. The four Bayer colours are handled as four pictures, so the result is still RAW.

### High resolution (`DetailStacker`)

A Bayer sensor sees each colour only at some pixels. Hands shake, so each frame sees the scene a fraction of a pixel further, and together the frames fill
the gaps. Every pixel of the double-size picture is a weighted mean of nearby samples of its own colour from all frames. This follows
[Handheld Multi-Frame Super-Resolution](https://arxiv.org/abs/1905.03277), in a simpler form. Two things made the difference between soft and sharp: the
sharpest of the first three frames is the reference (pressing the shutter shakes the first one), and the result is sharpened between pixels of the
same colour.

---

## 11. Film looks, effects and LUTs

*Code: `Looks`, `FilmFx`, `Luts`, `tools/bake_films.py`. More detail: [FILM.md](FILM.md), authors: [CREDITS.md](../CREDITS.md)*

**A look is a table.** A 3D LUT says for 33×33×33 colours what they become; colours in between are interpolated. For JPEGs `FilmPrint` uses tetrahedra,
which need four points instead of eight and keep greys grey.

**Where the tables come from.** Pictures from [cyangraphics/clut](https://github.com/cyangraphics/clut) hold such a table as an image
([HaldCLUT](https://www.quelsolaar.com/technology/clut.html)). `bake_films.py` smooths each one (the originals show steps in skies), mixes it with the plain
picture, resizes it and packs the differences. All films together take well under 1 MB.

**Films in Lightroom.** DNGs can't hold a LUT without a profile. `Look.Fit` therefore measures the table: greys give the three tone curves, samples of
eight colours give the hue, saturation and luminance settings. Close, not exact.

**Effects a table can't do** (`FilmFx`):
- *Grain*: softened random points, strongest in the mid-tones, with a size on the film, not in pixels.
- *Halation*: the red ring around lamps. Very bright parts are blurred and added to red.
- *Glow*: the same with a wider blur and all colours.
- *Light leak, dust, date*: drawn from a random seed stored with the photo, so it always looks the same.

The shader has a cheaper version of the same formulas. Change both together.

**Importing LUTs** (`CubeLut.read`): `.cube` with 1D or 3D tables, `.3dl`, and HaldCLUT pictures are all turned into one kind of table. For LUTs made for log
footage the photo is converted first (`forInput`).

---

## 12. Timelapse, triggers and bursts

**Bursts.** The highest speed is what the phone reports for the chosen file type (`Lens.maxFps`). Frames go into memory at sensor speed and are written by
several threads. Burst DNGs aren't packed, because writing speed counts.

**Timelapse video** (`TimelapseVideo`). Photos are decoded, scaled and passed to the phone's H.264 or H.265 encoder with `MediaCodec`, then put into an MP4 with
`MediaMuxer`. Encoders may refuse a size only when started, so the function tries sizes and encoders until one works. *Smooth exposure* lets the
brightness change by at most 1/6 stop per photo.

**Motion and lightning trigger** (`Analyzer.motionSink`). The picture is divided into 16×12 blocks. Enough changed blocks mean motion, a jump of the overall
brightness means lightning.

**ND and long exposures** average many frames, so nothing burns out. `expS` in the file is the whole time.

---

## 13. Screens, gallery and settings

**No XML layouts.** All screens are built in code (`buildUi`). Wheels, lens strip, menus and dialogs in `Views` are drawn on a `Canvas`. `Theme` holds colour, corners and
the direction of the phone, so text and icons turn while the screen itself stays.

**Settings.** One field in `Prefs` with a default, one line in `SettingsActivity.content`, one explanation in `Help`. That is all a new setting needs.
**Presets** are a copy of all shooting settings as JSON.

**Gallery** (`GalleryActivity`, `PhotoEdit`). The app remembers for each photo what was applied and keeps the camera's own JPEG privately. That is how a held photo can
show the original, and why photos can be shared with or without crop and film. `CleanupJob` is woken when photos are deleted elsewhere.

**Tutorial.** `Lessons` holds texts, drawings (`GuidePic`) and questions. The tour stores your own setup first and brings it back at the end, even if the app is
closed in between.

---

## 14. When something goes wrong

*Code: `Crash`*

An error handler for all threads writes a report and shows it in a process of its own, so it works even when the app is broken. Errors on background threads don't
end the app. Problems the app has dealt with itself go into the same log (`Crash.note`). Nothing is sent anywhere: the app has no internet permission.

`SelfTestActivity` tries every lens, checks the files with a second, independent reader and measures speed. `Lenses.report` lists what a phone lets apps do. Both are the
quickest way to understand a phone you don't have.

---

## 15. Testing

- **Merges run on a computer.** `tools/tests/run.sh` makes scenes with known brightness, adds realistic noise, movement and shake, merges them and compares with the truth.
- **Old Android versions.** `tools/check_compat.py` reads the compiled code and finds every call that is newer than Android 10 and not behind a version check.
- **Emulator.** With `-camera-back virtualscene` its camera looks into a furnished room. RAW has to be switched on, see [RELEASING.md](RELEASING.md).
- **GitHub** builds every change and runs these checks (`.github/workflows/build.yml`).
- **A real phone** is still needed for focus, speed and lens changes. Those can't be judged on an emulator.

---

## 16. Papers and specifications

- [Digital Negative (DNG) specification](https://helpx.adobe.com/camera-raw/digital-negative.html), Adobe
- [JPEG, ITU-T T.81](https://www.w3.org/Graphics/JPEG/itu-t81.pdf); annex H is the lossless mode
- [Burst photography for high dynamic range and low-light imaging on mobile cameras](https://research.google/pubs/burst-photography-for-high-dynamic-range-and-low-light-imaging-on-mobile-cameras/), Hasinoff et al., 2016
- [Handheld Multi-Frame Super-Resolution](https://arxiv.org/abs/1905.03277), Wronski et al., 2019
- [Handheld Mobile Photography in Very Low Light](https://arxiv.org/abs/1910.11336), Liba et al., 2019
- [An Iterative Image Registration Technique](https://ri.cmu.edu/?p=15101), Lucas and Kanade, 1981
- [The Laplacian Pyramid as a Compact Image Code](https://persci.mit.edu/pub_abstracts/pyramid83_abs.html), Burt and Adelson, 1983
- [Hald CLUT](https://www.quelsolaar.com/technology/clut.html), Eskil Steenberg
- [Kelvin to RGB](https://tannerhelland.com/2012/09/18/convert-temperature-rgb-algorithm-code.html), Tanner Helland
