# Every setting

All switches and choices of the settings, in the order of the app. Made by `python3 tools/make_settings.py` from the code: don't edit this file.
Harder settings have a **?** in the app; its text is in the last column. The camera screen itself is explained in the [user guide](USER_GUIDE.md).

## Camera & controls

Zoom, focus, timer, zebra, peaking, guides, volume keys and gestures.

### Shooting

| Setting | Choices | What it does | More |
|---|---|---|---|
| **Pinch zoom** | This lens only · Switch lenses · Continuous | Continuous: through all lenses without stopping | This lens only: two fingers crop the picture of the lens in use. Switch lenses: the phone changes to the next real lens as soon as it fits. The picture waits for a moment while the lens starts. Continuous: the zoom follows your fingers through all lenses without stopping. The next lens opens the moment its focal length is reached; until it is ready, the last picture keeps growing or shrinking with your fingers. When you zoom out, a blurred continuation of the picture fills the border (not while saving battery). Crops fill the screen, so the bright-line frame isn't used. |
| **Zero shutter lag** | on / off | RAW frames are kept ready all the time, so you get the moment you pressed. Uses more battery | A photo normally starts after you press, a little late for fast moments. With this on, the phone keeps the last RAW frames in memory and saves the one from the press. It works with the exposure of the live picture. With RAW+JPG the JPG is taken right after the RAW. The sensor works harder, so the battery drains faster. |
| **Optical image stabilization (OIS)** | on / off | Turn off on a tripod | The lens moves a little to cancel the shake of your hands. On a tripod it can cause slight blur, so turn it off there. Some phones don't let apps switch it on every lens. Then the phone decides by itself. |
| **Self-timer** | list |  |  |

### Focus

| Setting | Choices | What it does | More |
|---|---|---|---|
| **AF tracking (AF-T)** | Normal · Persistent | Persistent holds on through blur, turns and things passing in front | AF-T follows the subject you tapped. Normal lets go when it isn't sure any more. Persistent keeps looking for the subject when it turns, blurs or is hidden for a moment, but may hold on to the wrong thing. |
| **Focus magnifier** | list |  | How much closer the focus zoom looks. It enlarges the middle of the picture, or the place you focused on, so you can judge the focus. 5× shows one fifth of the width of the picture. A small window at the top left shows which part you are looking at. The photo itself is not cropped. |
| **MF assist** | on / off | Magnifies the preview while you turn the focus wheel in MF |  |

### On-screen guides

| Setting | Choices | What it does | More |
|---|---|---|---|
| **Focus peaking level** | Low · Medium · High |  | Peaking colours the edges that are in focus. High marks more edges, also slightly soft ones. Low marks only the sharpest. |
| **Focus peaking colour** | list |  |  |
| **Exposure scope** | Off | In the corner of the picture. Also under the Hist button | Four ways to see brightness and colour while you shoot. The Hist button on the camera screen changes them too. • Histogram: how much of the picture is dark or bright, for red, green, blue and brightness • Waveform: where in the picture it is dark or bright, from left to right • RGB parade: the same for red, green and blue side by side. Shows colour casts • Vectorscope: which colours there are and how strong. Shows whether skin looks natural They describe the live picture before a film look, not the RAW data. |
| **RAW clipping check** | on / off | After each shot: clipped % per colour and highlight headroom, from the real RAW data | The histogram on screen describes a JPG. This reads the real RAW data after the shot and says how much is burnt out in each colour, and how much brighter you could have gone. |
| **AF points** | on / off | Wide area: a group of green squares on the subject in focus | In AF-C with Wide area, a small group of green squares marks the subject in focus, like the AF points of a camera. Android doesn't tell apps which points the phone used, so the app measures sharpness in the live picture and shows the main group, preferring the middle. Without detail, like on a plain wall, nothing is shown. To see every sharp edge, use Peaking. |
| **Electronic level** | on / off |  |  |
| **Composition guide** | list |  |  |

## Shooting modes

HDR, low noise, high resolution, ND, light trails, bracketing, timelapse.

### Single and continuous shooting

| Setting | Choices | What it does | More |
|---|---|---|---|
| **Continuous shooting speed** | list | Max · %.0f/s | How many photos per second while you hold the shutter. Maximum is as fast as this lens can deliver the chosen file type, which the phone itself reports. Long shutter speeds slow it down. RAW alone is much faster than RAW+JPG on many phones. The photos go to memory first and are written while you go on. After a long burst you see how many are left to save. |
| **RAW only in continuous shooting** | on / off | With RAW+JPG, bursts leave the JPG out. Faster on most phones |  |
| **Return to Single** | on / off | After a slow mode has finished (ND, trails, night, timelapse, focus bracketing, trigger, multiple exposure). Fast ones stay on: HDR, low noise, high resolution, AEB | Slow modes are usually needed once. After the photo is finished the drive mode goes back to Single, so your next photo isn't a two-minute exposure by accident. |

### HDR merge

| Setting | Choices | What it does | More |
|---|---|---|---|
| **Maximum bracket step** | 1 EV · 2 EV · 3 EV | Smaller steps: more frames, smoother tones |  |
| **Highlight and shadow blending** | Smooth · Normal · Cleanest | Where bright frames give way to darker ones | Every tone comes from the frames that show it best. Smooth changes over early and softly. Cleanest uses the bright frames as long as possible, for the least noise. |
| **Software dual gain** | on / off | Bright frames use a higher ISO when they reach the time limit: cleaner shadows | Some sensors read each pixel twice, with low and high gain, and join both: bright parts keep detail and shadows get cleaner. Samsung keeps this for its own camera app. This does something similar with two kinds of frames: low ISO for bright parts, high ISO for dark parts. |
| **Slowest handheld shutter** | list |  |  |
| **Baseline exposure** | As metered · −1 EV · Expose for highlights | How bright the merged RAW opens; the file holds everything | How bright the merged RAW looks when you open it. Nothing is lost either way: all tones are in the file and can be moved with the exposure and highlight sliders. |
| **Keep source frames** | on / off | Saves them as RAW files too |  |

### Merged files

| Setting | Choices | What it does | More |
|---|---|---|---|
| **Bit depth** | list |  | How finely brightness is stored in merged files. 16 bit keeps everything the merge gained. 14 bit is enough for almost all photos. 12 bit makes the smallest files and still beats a single phone photo. Single photos always keep every bit the sensor gives. |
| **Local alignment** | on / off | Lines up every part of the picture on its own: better with hand shake and movement. Off: whole frames only | Hands don't only shift the phone, they also turn it. Local alignment measures the shift in hundreds of small areas. Modes that want motion blur, like ND and light trails, only take out the movement of the camera itself. |

### HDR merge – frames

| Setting | Choices | What it does | More |
|---|---|---|---|
| **Frames** | list |  |  |
| **Align frames (handheld)** | on / off | Turn off on a tripod | Shifts the frames so they fit on top of each other when your hands move. On a tripod turn it off: it's faster and as sharp as it can be. |
| **Deghosting** | Off · Normal · Strong | Moving things are taken from one frame instead of smearing | When something moves between the frames, it would smear or appear twice (a ghost). With deghosting, that part is taken from a single frame. Strong catches more movement, but leaves more noise there. |

### ND / long exposure

| Setting | Choices | What it does | More |
|---|---|---|---|
| **Total exposure time** | list |  |  |
| **ND density (when total time is off)** | list |  | ND filters are measured in stops. Each stop doubles the exposure time. 6 stops turns 1/60 s into about 1 s. |

### Light trails

| Setting | Choices | What it does | More |
|---|---|---|---|
| **Duration** | list |  |  |
| **Trail brightness** | Soft · Normal · Bright | Soft keeps the colour of strong headlights |  |
| **Automatic sub-exposure** | on / off | Frames as long as the lens allows, up to 1 s, at a low ISO: lines without gaps. Off: shutter and ISO from the wheels | Many short frames at a high ISO leave gaps in light trails and turn lamps white. Longer frames at a low ISO give the same brightness with closed, coloured lines. |

### Low noise

| Setting | Choices | What it does | More |
|---|---|---|---|
| **Frames** | list |  |  |

### High resolution

| Setting | Choices | What it does | More |
|---|---|---|---|
| **Frames** | list |  |  |
| **Sharpening** | Off · Normal · Strong | Brings back the edge contrast that is lost when frames are joined |  |

### Multiple exposure

| Setting | Choices | What it does | More |
|---|---|---|---|
| **Frames** | list |  |  |
| **Blend** | list |  |  |

### Night sky stack

| Setting | Choices | What it does | More |
|---|---|---|---|
| **Total time** | list |  |  |
| **Align frames (handheld)** | on / off | Off on a tripod | Shifts the frames so they fit on top of each other when your hands move. On a tripod turn it off: it's faster and as sharp as it can be. |
| **Star alignment** | on / off | On a tripod: stars stay points while the ground stays sharp. Planes and satellites are removed | The sky turns, so stars become short lines after some seconds. The app finds the stars in every frame and lines the sky up on them, while the ground is averaged as it stands. It needs a tripod and at least a few bright stars. |

### Motion / lightning trigger

| Setting | Choices | What it does | More |
|---|---|---|---|
| **Trigger on** | Motion · Lightning / flash · Both |  |  |
| **Sensitivity** | Low · Medium · High |  |  |
| **Shots per trigger** | 1 · 3 · 5 |  |  |

### Exposure bracketing

| Setting | Choices | What it does | More |
|---|---|---|---|
| **Frames** | list |  |  |
| **Step** | 1/3 EV · 2/3 EV · 1 EV · 1 1/3 EV · 1 2/3 EV · 2 EV · 3 EV |  |  |
| **Merge into one HDR DNG** | on / off | The single frames are kept too | Combines the dark and bright frames into one RAW file that has detail in both bright and dark areas. |

### Focus bracketing

| Setting | Choices | What it does | More |
|---|---|---|---|
| **Focus step** | list |  | How far the focus moves between two photos, in dioptres (dpt). Close-ups need small steps, landscapes work with large ones. If sharp bands with soft gaps appear, choose a smaller step. |
| **Direction** | Toward infinity · Toward close |  |  |
| **Merge into one focus-stacked DNG** | on / off | Sharp from front to back. The single frames are kept too | Takes the sharpest parts from every frame and puts them into one RAW photo. |

### Interval shooting / timelapse

| Setting | Choices | What it does | More |
|---|---|---|---|
| **Make a video** | Off · Full HD · 4K | An MP4 in Movies when the timelapse ends. The photos are kept | When the timelapse ends or you stop it, the phone turns the photos into an MP4 in the Movies folder. 4K needs JPG photos. The photos themselves stay. |
| **Video frame rate** | list |  |  |
| **Smooth exposure (holy grail)** | on / off | Exposure changes at most 1/6 stop per frame: sunsets without flicker or jumps | At sunset the light changes a lot, and normal metering makes a timelapse flicker. This lets the brightness change only a little from photo to photo. |
| **Sleep screen while shooting** | list |  |  |

## Filters & presets

Visible and hidden filters, your own LUTs, saved camera setups.

### Filter button

| Setting | Choices | What it does | More |
|---|---|---|---|
| **Live previews** | on / off | A small live picture in every filter square. Off: names only, less work for the phone | Shows the live picture in every filter square, so you can compare them before picking. The phone has to colour the picture once per filter, which uses a little battery. |
| **Filter** | list |  |  |

### Film effects

| Setting | Choices | What it does | More |
|---|---|---|---|
| **Film effects** | on / off | Grain, glow and the rest, on top of the filter. Also under Effects… in the filter strip |  |
| **Light leak** | Off · Soft · Strong | Warm light from one side, different in every photo |  |
| **Dust and scratches** | Off · A little · A lot | Only in the photo, not on the live picture |  |
| **Date stamp** | on / off | Orange date in the corner of the photo |  |

### Personal filters

| Setting | Choices | What it does | More |
|---|---|---|---|
| **Add a LUT** | button | Any .cube (1D or 3D, every size), .3dl or HaldCLUT picture. Converted for the app by itself | A LUT is a ready-made colour recipe, saved as a file. Photographers and film makers share them, free or paid, for looks like film or cinema. Pick one from your phone and it appears among your filters. It colours the live picture and JPGs. RAW files stay untouched, because they can't hold a LUT. Every size works: .cube with 1D or 3D tables, .3dl, and HaldCLUT pictures. The app converts them. If the name says the LUT is for log footage, it asks for the kind and converts the photo to match. |
| **About the film LUTs** | button | Who made them, and their licence |  |

## Photos & gallery

RAW and JPEG, crop, save folder, copyright, geotagging, Lightroom.

### Image

| Setting | Choices | What it does | More |
|---|---|---|---|
| **File format** | list |  |  |
| **Aspect ratio** | list |  |  |
| **Crop to aspect ratio** | on / off | DNG keeps every pixel with an editable Lightroom crop. JPG is really cropped. | On: files are cropped to the chosen ratio. JPGs are really cut. DNGs keep every pixel and carry the crop as a setting, so Lightroom can undo it. Off: you only see frame lines on the screen. |
| **JPEG noise reduction and sharpening** | Off · Light · Phone default | RAW is never processed | Phones smooth noise and sharpen JPGs. Off keeps the natural grain and fine detail. Phone default looks cleaner, but can look artificial. |

### Files

| Setting | Choices | What it does | More |
|---|---|---|---|
| **Pack RAW files** | on / off | Same pixels, about a third smaller. Off: plain 16-bit files. Bursts are never packed, to stay fast | Works like a ZIP file made for photos: the file gets smaller, but nothing is lost. When it is opened, every pixel comes back exactly as it was. Neighbouring pixels are almost equal, so only the small difference is written instead of the full number, and common differences get the shortest codes. That saves about a third. Unlike a ZIP you don't have to unpack anything: Lightroom, Snapseed and other RAW apps read the file directly. Switch it off only if an older program can't open it. |
| **Full-size preview in RAW files** | on / off | Sharp in the phone's own gallery, about 3–5 MB more per DNG. Not in continuous shooting | Most galleries can't develop RAW data. They show a JPEG that is stored inside the DNG. With this on, that JPEG has the full resolution, so zooming in looks sharp. The RAW data is the same either way; Lightroom and other RAW editors always use it. |
| **Save folder** | button | Custom folder: |  |
| **Gallery folder name** | text |  |  |
| **File name prefix** | text |  |  |

### Metadata

| Setting | Choices | What it does | More |
|---|---|---|---|
| **Geotagging (GPS)** | on / off | Writes the place into the photo's EXIF data |  |

### Gallery

| Setting | Choices | What it does | More |
|---|---|---|---|
| **Send to Lightroom** | DNG · JPG · Both |  |  |
| **Gallery previews** | button |  |  |

## App, sound & battery

Colour, app style, sound, vibration, battery saving, self-test, reset.

### Colour and style

| Setting | Choices | What it does | More |
|---|---|---|---|
| **App style** | list | Corners of buttons, menus, cards and the crop frame |  |
| **Bright-line crop frame (Dazz style)** | on / off | On: frame inside the full view. Off: the preview zooms in to the crop. | How a crop looks while shooting. On: you see the full picture with a frame inside, so you notice what is just outside. Off: the picture is enlarged to the crop. |
| **Crop steps in the lens strip** | on / off | Scroll past a lens into 28, 35, 50, 85… crops of it |  |

### Sound and vibration

| Setting | Choices | What it does | More |
|---|---|---|---|
| **Vibration** | on / off | Clicks on wheels, buttons and the shutter |  |
| **Sound** | on / off | Shutter and timer sounds (style below) |  |
| **Shutter sound** | list |  |  |

### Battery saving

| Setting | Choices | What it does | More |
|---|---|---|---|
| **Battery saving mode** | on / off | Screen at 60 Hz, a smaller and slower preview, less analysis, no live filter previews. Brightness and your photos stay the same. A small battery button at the top right of the camera turns it off | What it changes: • the screen refreshes 60 times a second instead of 120 • the live picture is a bit smaller and slower • histogram and other scopes are coarser, they and the level update less often • filter squares show names only • the border stays dark while a wider lens opens • GPS is checked less often • the camera pauses when nobody touches the phone Photos keep their full quality. |
| **Ask when the phone saves power** | on / off | When the app starts while the phone's own power saving is on, it offers battery saving mode |  |
| **Pause the camera when idle** | list |  |  |

### Tools

| Setting | Choices | What it does | More |
|---|---|---|---|
| **Run self-test** | button | Tests every lens, RAW files, merges, speed and memory, then gives a report to share |  |
| **Error log** | button |  |  |
| **Camera capability report** | button | What your phone lets apps do, per lens |  |
| **Reset all settings** | button | Presets are kept |  |
