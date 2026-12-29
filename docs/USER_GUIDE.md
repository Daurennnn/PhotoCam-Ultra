# How to use PhotoCam Ultra

The app has a tour (at the first start) and a tutorial with drawings and questions (Settings → Tutorial). This guide is for reading beside it and for looking things up.

- [Install](#install)
- [The camera screen](#the-camera-screen)
- [Your first photos](#your-first-photos)
- [Exposure](#exposure)
- [Focus](#focus)
- [Helpers on the picture](#helpers-on-the-picture)
- [Zoom and lenses](#zoom-and-lenses)
- [Film looks](#film-looks)
- [Drive modes: what one press does](#drive-modes-what-one-press-does)
- [Recipes](#recipes)
- [Files, gallery and Lightroom](#files-gallery-and-lightroom)
- [Presets, keys and battery](#presets-keys-and-battery)
- [When something doesn't work](#when-something-doesnt-work)

## Install

You need Android 10 or later. RAW, manual settings and merging also need a phone that offers them to apps; Settings → App, sound & battery → *Camera capability report* tells
you per lens.

1. Open the [`apk` folder](../apk), tap the newest version and choose *Download raw file*.
2. Open it. Android asks once whether your browser or file app may install apps.
3. Allow the camera. Location is only asked for if you switch on geotagging.

The app has no internet permission. It can't send anything anywhere.

## The camera screen

![The camera screen with numbers](images/camera_screen.png)

| | What | Tap | Hold |
|---|---|---|---|
| 1 | **Exposure mode** P, S, ISO, M | list | slide down to switch |
| 2 | **Drive mode**: single, HDR, night … | list | slide down to switch |
| 3 | **Self-timer, file format, shape** | list | |
| 4 | **Presets**: your saved setups | list | |
| 5 | **Settings** | open | |
| 6 | **AF points** on or off (only in AF-C Wide) | switch | |
| 7 | **Reset** the camera settings: P, single photo, AF-C, 1×. The file format stays | reset | undo |
| 8 | **Lens strip**: numbers are focal lengths in mm, a dot marks a real lens | choose | slide |
| 9 | **Filters** | live strip | slide up to try them one by one |
| 10 | **Small arrow**: hides the button rows | fold | |
| 11 | **Focus, metering, guide, white balance** | list | |
| 12 | **Zebra, false colour, peaking** on / off, **Hist**: histogram, waveform, RGB parade, vectorscope | switch / list | |
| 13 | **Wheel**: brightness, ISO, shutter or focus | double-tap: back to 0 | turn |
| 14 | **Last photo** | gallery | |
| 15 | **Shutter** | photo | burst |
| 16 | **Focus zoom** | | look closer |
| 17 | **Front / back camera** | switch | |

Lists and wheels run along the long side of the phone, so your thumb has room.

## Your first photos

1. Leave the mode on **P** and the drive mode on **Single**.
2. Point, wait for the green squares or the face box, press the shutter.
3. Too dark or too bright? Turn the **EV** wheel: + is brighter, − is darker.
4. Tap the small picture to see the photo.

With the format **RAW+JPG** you get a JPG to share and a RAW to edit.

## Exposure

| Mode | You set | The phone sets | Good for |
|---|---|---|---|
| **P** | brightness (EV) | shutter, ISO | everyday |
| **S** | shutter speed | ISO | movement: 1/500 s freezes, 1/15 s blurs |
| **ISO** | ISO | shutter speed | clean pictures at a low ISO |
| **M** | both | nothing | night, studio, series |

Shutter speeds marked **ˢ** are longer than the lens allows in one go. The app takes several frames and adds them up.

**Metering** decides where brightness is measured. *Matrix*: the whole picture. *Center-weighted*: mostly the middle. *Spot*: one small circle that you place.

**White balance.** AWB is right most of the time. A fixed kelvin value keeps a series the same: higher is warmer, lower is cooler.

## Focus

| Mode | What it does |
|---|---|
| **AF-C** | keeps focusing. Areas: *Center*, *Wide* (green squares mark the subject), *Face* (coloured box). Tap the picture for *Spot*; the × removes it |
| **AF-S** | focuses once where you tap and holds |
| **AF-T** | tap a subject, box and focus follow it |
| **MF** | turn the focus wheel. Double-tap the picture to look closer |

Hold **focus zoom** to check the focus. The small map shows which part you see. It follows the face or the tracked subject.

## Helpers on the picture

| | Shows |
|---|---|
| **Zebra** | stripes where the picture is almost pure white |
| **False colour (FC)** | brightness as colours: blue dark, green middle grey, pink right for light skin, red burnt out |
| **Peaking** | coloured edges on what is in focus |
| **Histogram** | dark tones left, bright right, for red, green, blue and brightness; pressed against the right edge means burnt out |
| **Waveform** | where in the picture it is dark or bright: left to right as in the picture, bright at the top |
| **RGB parade** | the same for red, green and blue; a grey wall gives three equal heights |
| **Vectorscope** | colours by direction and strength; skin lies along the line |
| **Guide** | thirds, golden ratio, spiral, diagonals and more |
| **Level** | a line that turns green when the phone is straight |

| False colour | Zebra |
|---|---|
| ![False colour](images/false_colour.png) | ![Zebra](images/zebra.png) |

## Zoom and lenses

Slide the numbers or pinch. Settings → Camera & controls → *Pinch zoom* offers three ways: *This lens only*, *Switch lenses* and *Continuous* through all lenses. Between two
lenses the picture is cropped; the exact focal length gets its own circle.

## Film looks

Tap the filter button for a live strip, or hold it and slide up. **Standard** means no filter. **Effects…** adds grain, halation (red glow around lamps), glow, vignette, light leaks,
dust and a date. Under Settings → Filters & presets you can hide films and add your own LUTs: `.cube`, `.3dl` or HaldCLUT pictures.

![Filter strip](images/filters.png)

The JPG has the film in it. The RAW keeps its own colours, and the film is stored as Lightroom settings you can change or remove.

## Drive modes: what one press does

![Drive modes](images/drive_modes.png)

| Mode | What you get | Tripod |
|---|---|---|
| **Single** | one photo; hold for a burst | |
| **Bracketing (AEB)** | the same photo at several brightnesses, merged if you like | |
| **HDR merge** | one RAW with detail in bright and dark parts. Choose *Highlights* and *Shadows* on the live picture | |
| **Low noise** | several equal frames averaged: 4 halve the noise, 16 bring it down to a quarter. Use P mode: the app then keeps every frame short, so nothing blurs | |
| **High resolution** | twice the width and height from the small shake of your hands | no! |
| **ND / long exposure** | smooth water, empty squares, even by day | yes |
| **Light trails** | cars become lines | yes |
| **Night sky** | stars stay points while the ground stays sharp | yes |
| **Multiple exposure** | several photos in one | |
| **Focus bracketing** | sharp from front to back, for close-ups | yes |
| **Timelapse** | a photo every few seconds, and a video at the end | yes |
| **Motion / lightning trigger** | the phone shoots when something moves or flashes | yes |

The **?** beside every mode, and beside P, S, ISO and M, explains it and lists the settings that give the best results.

Pressing the shutter during a series stops it. A merge that is stopped early uses the frames taken so far. After slow modes the app returns to Single.

## Recipes

**Sunset.** HDR merge. Highlights so low that the sun has colour, Shadows so high that the ground is visible. Hold still for a second.

**Waterfall by day.** Tripod, ND, total time 1 s.

**City at night with cars.** Tripod, really dark, Light trails, 30 s. Press when cars are coming.

**Milky Way.** Tripod, no moon, MF at ∞, M mode with ISO about 1600 and 10–15 s, Night sky with a total time of 1–4 minutes and *Stars: follow*. Take *Dark frames* with the lens covered. The shutter speed
sets how bright the photo becomes, the total time how clean. Phones allow only short single exposures (a Galaxy S25 Ultra 1/6 s on its main lens), so the app adds up as many as fit into the total time.

**Children and animals.** S mode at 1/500 s, AF-C Face or AF-T, hold the shutter for a burst.

**Portrait.** 67 mm or longer, AF-C Face, Portra 400.

**A flower, sharp from front to back.** Tripod, focus on the nearest petal, Focus bracketing with small steps towards infinity.

**Clouds as a film.** Tripod, Timelapse, a photo every 3 s. 250 photos give 10 seconds of video at 25 per second.

## Files, gallery and Lightroom

- Photos are in **Pictures/PhotoCam Ultra**, videos in **Movies/PhotoCam Ultra**. Both the folder and the start of the file names can be changed under Settings → Photos & gallery.
- **RAW files are DNG.** Lightroom, Snapseed, darktable, RawTherapee and others open them. *Pack RAW files* makes them about a third smaller without losing anything.
- **Cropping** cuts JPGs. DNGs keep every pixel and carry the crop as a setting.
- **Make JPG** in the gallery develops a full-size JPG from photos that only have a RAW file: merged photos and fast bursts. For bursts it can happen by itself: Settings → Shooting modes → *Make the JPGs afterwards*.
- **In the gallery:** pinch to zoom, hold the photo to see the original, hold a thumbnail to select it, and drag on without lifting to select all photos in between. Share with or without crop and film, or send to Lightroom.
- **Many phone galleries show only a preview** of a RAW file. *Full-size preview in RAW files* makes it sharp.

## Presets, keys and battery

- **Presets** (the bookmark) save the whole camera setup under a name.
- **Volume keys, double-tap and swipes** can do other things: Settings → Camera & controls.
- **Battery saving** makes the preview smaller and slower and pauses the camera when nobody touches the phone. Your photos don't change. While it's on, a small battery at the
  top right switches it off.

## When something doesn't work

| | |
|---|---|
| **AF-C is grey** | this lens has a fixed focus |
| **No RAW** | the phone doesn't offer RAW for this lens; the line at the top says so |
| **Merge modes refuse** | they need RAW: choose RAW or RAW+JPG |
| **HDR shows doubled edges** | something moved: Settings → Shooting modes → *Deghosting* → Strong |
| **Light trails have gaps** | leave *Automatic sub-exposure* on |
| **Close things don't get sharp** | long lenses can't focus as near as wide ones: use a wider lens and crop |
| **Bursts are slow** | RAW alone is much faster than RAW+JPG: Settings → Shooting modes → *RAW only in continuous shooting*. The JPGs can be made afterwards |
| **It is slow** | switch off live filter previews, or use battery saving |
| **An error appeared** | Settings → App, sound & battery → *Error log*, then [report it](https://github.com/Daurennnn/PhotoCam-Ultra/issues) |
