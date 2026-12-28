# Capture

## Sessions
Preview, analysis (small YUV), RAW and JPG run together. Phones that can't do all four step down in `createSession`: first
without analysis, then without JPG, and at last without RAW (then JPGs are saved).

## Exposure modes
P uses the phone's metering. S and ISO compute the missing value from it (`planned`). On Android 16 phones that offer it,
the camera meters with the fixed ISO or shutter itself (`priorityFor`), so the live picture equals the photo. That is
switched off whenever the exposure wouldn't fit into a 24–30 fps preview. The key isn't in SDK 35 and is made by its name.

## Fast capture (`pumpFast`)
Merges and bursts keep 3–6 requests queued. Rules that matter for speed:
- frames without JPG use the RAW stream's own shortest frame time (`rawMinFrame`)
- images are copied to shared memory at once (`FramePool`), so the camera's few buffers are free again
- when that memory is full, the burst slows to the speed of writing instead of failing
- burst DNGs aren't packed

`Lens.maxFps` = what the phone promises (shortest frame time + stall). The burst choices in the settings come from it.

## No shutter delay
Off by default. The preview also feeds the RAW stream; `ring` holds the last three frames with their results.
`instantFrame` uses one only if its exposure is what a photo would get and focus is at rest; otherwise a normal photo is
taken. Before any other capture the RAW stream is taken out of the preview again.

## Dual gain
The S25 Ultra's main sensor can read every pixel with two gains (Samsung: Smart-ISO Pro). Samsung doesn't offer that to
apps: RAW arrives with 10 bits. The capability report shows bits, and any maker's key that looks related.
`dualGain` in the HDR settings is a stand-in done with frames: see MergePlan.frames.
If a phone does deliver more than 10 bits, nothing has to change: black and white level are read from every frame.

## Known limits of the S25 Ultra
- DngCreator fails, hence the own DngWriter.
- The 111 mm lens takes manual focus only down to about 80 cm (`probeFocusRoutes`).

## Changing lenses (CameraController.open)
Opening a camera takes longest. Lenses with the same `openId` are parts of one multi-camera (24, 67 and 111 mm on the S25 Ultra): the camera stays open and only gets a new
session. A lens that is listed on its own, but is also part of that camera, is reached there too (`Lens.twin`); if the phone refuses, it is opened on its own from then on.
Until the first picture arrives, the last one glides to the new focal length (`GlPreview.zoomTo`). The times of the last changes are at the top of the capability report.

## When the camera fails
- another app takes it: a message, and `watch` opens it again when Android says it is free
- the camera or Android's camera service reports an error: two more tries, then a message
- the live picture stops for 8 s although nothing is being taken (`watchdog`): the camera is started again, three times at most
All of this is noted in the error log.

## Continuous zoom (MainActivity: pinchTo, pinchGoOn)
The next lens is opened the moment the pinch reaches its focal length. Until its first picture arrives, the last picture of the old
lens is enlarged or reduced with the fingers (`shownEq`, GlPreview.zoomTo). One lens opens at a time; onCameraReady checks whether it
is still the right one. (0.65 used the phone's all-lens camera with CONTROL_ZOOM_RATIO; the S25 Ultra only cropped there.)

Zooming out past the edge of the old lens would leave an empty border. `EdgeBlur` makes a copy of the picture 72 points wide and blurs it; the shader in `GlPreview` continues the
picture mirrored beyond its edge and lets it melt into that copy within a few percent. When the wider lens delivers its first picture, the border fades into it in 0.2 s. Skipped while saving
battery (the app's own mode or the phone's).

## Autofocus on a point (CameraController.spotAf)
Samsung ignores AF regions in continuous mode after a moment and focuses on the middle. So AF-C Spot, AF-T and faces use single AF runs
(CONTROL_AF_MODE_AUTO + trigger), started again when the point moves or when Analyzer.SpotWatch sees that the picture there changed.

## AF points (Analyzer.dots)
Android doesn't report the AF points in use. The squares in AF-C Wide are measured: steepest edge against local contrast on a 13 × 9 grid.

## Camera buffers
An ImageReader lends out nine frames. `hand` copies each photo into `savePool` at once and gives the frame back; `drain` never throws when
all are out; `next` waits when `saveMax` photos are still being written.

## Errors (Crash.kt)
CrashActivity runs in its own process. Threads made with Crash.thread go on after an error; other background threads end alone.
Only an error on the main thread restarts the app.

## Face priority (CameraController.readFaces)
The camera reports faces (STATISTICS_FACES). The main one (large, sure, central, with a bonus for the current one) becomes the AF area
and gets the coloured box; others get a thin white one. Boxes are drawn in OverlayView.drawFaces.
Until a lens has reported its first face, FaceFinder (Faces.kt) searches in the analysis picture itself: android.media.FaceDetector a few times a
second, Tracker in between. As soon as the camera reports a face, the own search stops for that lens.

## AF points in Wide (Analyzer.dots)
Android doesn't report the points used. Sharpness per grid cell, every frame; of the cells above the limit only the strongest connected group
(weighted towards the middle, with a bonus for the group shown so far) is drawn, nine points at most.

## Preview inside a DNG (PreviewImages.forDng)
Phone galleries show only this JPEG. Full size by default (`bigPreview`), small in bursts. Merges without a camera JPEG are drawn by
RawLook: white balance, the camera's colour matrix, contrast curve; half the RAW's width and height.
