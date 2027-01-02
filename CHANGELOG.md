# Changelog

What changed for people who use the app. Newest first. Before 0.69 the app was called RAW Lab, in 0.69 and 0.70 PhotoCam Pro.

## 0.82

- **Stacked modes keep the focus**: High res, Low noise and the other merged modes no longer move the lens when shooting with autofocus (it could jump to 10 m). The autofocus is now held for the series instead of setting the distance by hand

## 0.81

- **New icon**: a lens glass in a gold ring
- **RAM limit exceeded**: when the app runs out of memory it now says so, and the report shows how full the memory was. A new merge waits while the last one still needs the memory

## 0.80

- **First start**: focus and other camera settings work right away. Before, they could be unavailable until the app was opened a second time, because the cameras were read before you had allowed the camera

## 0.79

- **Low noise keeps the detail**: in P mode every frame gets a much shorter shutter (zoom counted), with more ISO, slightly darker frames and up to twice as many of them instead. The sharpest of the first frames leads, blurred ones and those that don't fit exactly count less
- **Low noise and Night sky show the merged photo** in the gallery. Before, the picture shown was the camera's JPEG of the first frame, with its blur and noise
- **Best settings** behind the ? of every drive mode, and a ? with best settings for P, S, ISO and M
- **Wake-up slider** of the resting screen: much larger, white text in 20 dp, outline in the theme colour. Touching the dark screen makes it readable for some seconds
- **Finer histogram, waveform, RGB parade and vectorscope**: twice the detail in both directions, the histogram shows all 256 levels, and they follow the picture faster. While the app saves battery they stay as light as before
- **Reset** keeps the file format (RAW stays RAW) and puts focus on AF-C. Before, it switched to RAW+JPG and AF-S
- Holding the filter button: a line sets Standard apart from the films

## 0.78

- **Easier to hit**: the buttons of the camera screen look the same but take a finger on a larger area; menus, filters of the gallery, settings and dialogs are 48 dp high
- **Easier to read**: all texts of buttons, pages and menus reach the contrast of WCAG AA in every theme colour; fewer text sizes and greys
- **Clear states**: no camera or no permission is said on the preview, with a button that helps; the empty gallery and empty filters have a way on; photos that are loading pulse, photos that can't be read say so
- One main button per window stands out; choices, disabled and selected buttons look the same everywhere
- Keyboard, S Pen and screen readers: visible focus on all buttons, "selected" and "loading" are spoken
- For developers: a design system shared with GradeIt, see docs/DESIGN.md

## 0.77

- The blurred border while zooming out is now shown in the phone's power saving too; only the app's own battery saving mode turns it off
- When the app starts while the phone is saving power, it offers its battery saving mode. "Don't ask again" and Settings → Battery switch the question off
- Gallery: photos follow the finger when you swipe and glide to the next one
- Gallery: hold a photo and drag over others to select them all; at the edge the list scrolls along. Dragging back takes them away again
- Fixed: the focal length at the top was printed over the line with battery and free space

## 0.76

- Zooming out past a lens: until the wider lens opens, a soft blurred continuation of the picture fills the border instead of black, and it melts into the new picture. Off in battery saving mode and in the phone's own power saving

## 0.75

- The crash report says where to send it: an issue in this repository
- Fixed: the app could close without a message when the lens was changed at an unlucky moment

## 0.74

- Changing lenses: the camera stays open when the next lens belongs to the same multi-camera. The capability report shows how long the last changes took.
- When another app takes the camera, it comes back by itself. After an error of the camera or a stopped live picture it is started again.
- Phones that can't deliver RAW next to the live picture get JPGs instead of an error.
- The gallery list can't be lost any more when the phone switches off while saving. Photos that don't fit on a full storage leave no broken files.
- The code is sorted into folders, every function is explained, and there is a list of all settings.

## 0.73

- Make JPG: develops a full-size JPG from photos that only have a RAW file (merged photos, fast bursts), with the film look and crop. In the gallery, for one or many photos; after bursts also by itself, if you switch it on.
- Sharing a merged photo or burst photo as JPEG sends the full size instead of a small preview.
- Stabilisation can be switched off on more lenses, also on the main lens of phones that hide it (not confirmed on a real phone yet).
- Held sideways, lens numbers and the line with shutter and ISO turn too.
- A button for Android's quick settings.
- Drawings for the last 14 tutorial parts.
- Screen readers: wheels, lens numbers and drawn buttons are named and can be changed by swiping.

## 0.72

- Hist button: histogram with red, green and blue, waveform, RGB parade or vectorscope, each explained in the tutorial.
- Tutorial: drawings for center cross, square and level.
- Removed: the infrared timelapse for old Sony NEX cameras.
- The button for the AF points only appears where they can be shown: in AF-C Wide, not during focus zoom or with a point of your own.
- Night mode: you choose the total time, the app fills it with frames as long as the lens allows and makes the photo as bright as the chosen shutter speed. Before, photos stayed dark on phones with a short longest exposure.
- Texts corrected: real exposure limits of phones, light trails, image stabilisation, burst speed.
- Tutorial: a real golden spiral.

## 0.71

- New name: PhotoCam Ultra. Photos go to Pictures/PhotoCam Ultra and start with `PCU_`. Settings are kept, older photos stay where they are.
- Fixed: the settings could crash when another page was opened while the old one was still scrolling.

## 0.70

- New name everywhere: source folder, photo folder (Pictures/PhotoCam Pro) and file names (`PCP_…`). Settings are taken over; older photos stay where they are.
- Open source: user guide, a guide on how everything was made, a code reference, automatic builds and tests.

## 0.69

- Renamed from RAW Lab to PhotoCam Pro.

## 0.68

- Tutorial: "Check your understanding" with a hidden answer in all 40 lessons.
- Front camera: the map of the focus zoom and the filter previews are mirrored like the live picture.

## 0.67

- The face box is back, and works on lenses that don't report faces.
- AF points: faster, no flicker, one group on the subject, with a button to hide them.
- "Standard" instead of "Natural"; neutral choices are separated in menus.
- Error log.

## 0.66

- Focus really stays on the chosen point, the tracked subject or the face.
- Continuous zoom changes lenses in the middle of a pinch.
- Errors are shown without closing the app.
- Tutorial with drawings, ten films, filter list in a window.

## 0.65

- Real film LUTs, import of every common LUT type, Low noise mode, sharper High resolution.
- Exact focal lengths in the lens strip, full-size previews in DNGs, photography terms.

## 0.64

- New merge engine: alignment in small tiles, packed DNGs, 12, 14 or 16 bit.
- Light trails without gaps, stars that stay points, focus stacking in layers, High resolution.
- Bursts at sensor speed, zero shutter lag, timelapse video, film effects.
