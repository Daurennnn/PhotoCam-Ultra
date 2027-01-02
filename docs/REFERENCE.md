# Code reference

Every class and function, with the explanation from the code and a link to it. Made by `python3 tools/make_reference.py`: don't edit
this file, improve the comment in the code instead. For the ideas behind it, read [HOW_IT_WAS_MADE.md](HOW_IT_WAS_MADE.md).

- **Camera screen (screen/)**: [MainActivity](#mainactivitykt) · [OverlayView](#overlayviewkt) · [GlPreview](#glpreviewkt) · [EdgeBlur](#edgeblurkt) · [Ui](#uikt) · [Views](#viewskt) · [FocusMap](#focusmapkt) · [FilterStrip](#filterstripkt) · [Tutorial](#tutorialkt) · [Lessons](#lessonskt) · [Help](#helpkt) · [ShortcutTile](#shortcuttilekt)
- **Camera (camera/)**: [CameraController](#cameracontrollerkt) · [Lenses](#lenseskt) · [Frames](#frameskt) · [Analyzer](#analyzerkt) · [Scopes](#scopeskt) · [Tracker](#trackerkt) · [Faces](#faceskt) · [Sounds](#soundskt) · [Battery](#batterykt)
- **Merging (merging/)**: [MergePlan](#mergeplankt) · [Merge](#mergekt) · [Stackers](#stackerskt) · [Align](#alignkt) · [Par](#parkt)
- **Colour (colour/)**: [Looks](#lookskt) · [FilmFx](#filmfxkt) · [Luts](#lutskt)
- **Files (files/)**: [DngWriter](#dngwriterkt) · [LJpeg](#ljpegkt) · [Storage](#storagekt) · [PhotoEdit](#photoeditkt) · [Develop](#developkt) · [TimelapseVideo](#timelapsevideokt) · [Cleanup](#cleanupkt)
- **Settings (settings/)**: [Prefs](#prefskt) · [Presets](#presetskt) · [SettingsActivity](#settingsactivitykt) · [FolderIcon](#foldericonkt)
- **Other screens (pages/)**: [GalleryActivity](#galleryactivitykt) · [SelfTestActivity](#selftestactivitykt) · [Crash](#crashkt)

# Camera screen (screen/)

## MainActivity.kt

- [`class MainActivity : Activity(), CameraController.Listener`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L43): The camera screen. One large class, in this order (search for the "// ----" headings): lifecycle · UI (buildUi) · wheels · info and status line · listener (answers from the camera) · tutorial · shooting · burst · location · quick settings of the drive modes (buildModePanel) · Clean Merge exposures (startPick) · focus square and tracking · exposure circle · focus zoom · merges (runMerge) · trigger · timelapse and its video · focus bracket · controls · lenses and pinch zoom · menus · filters and effects · presets · reset · sleep and battery saving · keys. It decides *what* to shoot and hands ready exposures (ShotSpec) to CameraController, which decides *how*. Settings live in Prefs and are read again in onResume (loadPrefsIntoUi), so other screens only write Prefs. More: docs/ARCHITECTURE.md
  - [`findLenses()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L170): Asks the phone for its cameras, in the background. Only once the camera is allowed: without the permission Android leaves out some facts (how close a lens focuses, among others), and every lens would pass for fixed focus until the next start.
  - [`askCamera()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L227): Says that the camera may not be used and leads to where that can be changed.
  - [`maybeOpen()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L233): Opens the chosen lens once permission, preview surface and activity are all ready; does nothing otherwise.
  - [`fitPreview(aspect: Float)`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L254): Preview as wide as the screen, or narrower on short screens (16:9 phones, foldables, tablets), so the buttons, wheels and shutter below it always fit.
  - [`rowHeight(v: View): Int`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L277): Height one button row takes when shown.
  - [`applyMenu(animated: Boolean = false)`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L280): Shows or hides the two button rows. [animated]: they fold away while the wheels grow into their place.
  - [`placeMenuTab()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L306): A small tab standing out above the black area, the same whether the buttons are shown or hidden.
  - [`tv(text: String, size: Float = 13f, onClick: (() -> Unit)? = null): TextView`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L311): A text button in the style of the camera screen.
  - [`row(vararg v: View): LinearLayout`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L320): Views side by side with equal width.
  - [`buildUi()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L326): Builds the whole camera screen in code: preview, overlay, bars, button rows, wheels, shutter row.
  - [`nameAf()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L564): Focus button text: in AF-C the area, or "Spot" while a point is set on the picture.
  - [`markAf()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L578): Focus button: tinted for everything but AF-C.
  - [`mark(v: TextView, on: Boolean, enabled: Boolean = true)`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L580): Shows a button as on (tinted, outlined), off or not available.
  - [`loadPrefsIntoUi()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L589): Copies the stored settings into the controller, wheels and buttons. Called at the start and after anything replaced the settings.
  - [`updateTopBar()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L608): Texts of the top bar: mode, drive, timer, format, ratio.
  - [`applyAids()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L627): Passes zebra, false colour, peaking, histogram, level and guides on to preview, overlay and analyzer.
  - [`setupWheels(ln: Lens)`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L668): Fills the wheels with the ISO, shutter and focus values this lens really has.
  - [`evLabel(t: Int): String`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L705): Thirds of a stop as text: 2 → +0.7.
  - [`nearestL(l: List<Long>, v: Long)`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L707): Position of the closest shutter time.
  - [`nearestI(l: List<Int>, v: Int)`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L709): Position of the closest ISO.
  - [`applyEv()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L712): Exposure compensation from the wheel to the camera.
  - [`layoutWheels(ln: Lens, force: Boolean = false)`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L719): Shows the wheels that fit the exposure mode: EV in P, shutter in S, ISO in ISO, both in M, plus focus in MF.
  - [`refreshInfo()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L753): The line above the buttons: mode, shutter, ISO, focal length, aperture.
  - [`updateStatus()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L774): The line at the top of the picture: battery, free space, photos left, format.
  - [`offerEco()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L818): The phone is saving power: offers the app's own battery saving.
  - [`startTutorial()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L829): Shown once, after the first start (the camera must be running), and again from the settings.
  - [`flash()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L903): Short dark blink of the preview when a photo is taken.
  - [`refreshThumb(e: GalleryEntry? = null)`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L933): Shows the newest photo in the gallery button.
  - [`toast(s: String)`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L940): Short message on the camera screen.
  - [`onShutter()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L945): The shutter was pressed: stops whatever is running, or starts the self-timer or the drive mode.
  - [`startBurst()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L966): Holding the shutter: continuous shooting until it is let go.
  - [`stopBurst()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L981): Shutter let go: no more new photos, those in memory are still written.
  - [`cancelAll()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L998): Stops whatever is running. A merge that is stopped early uses the frames taken so far.
  - [`startLocation()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L1032): Starts listening for the place, only while geotagging is on.
  - [`stopLocation()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L1048): Stops listening for the place.
  - [`currentLocation(): android.location.Location?`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L1051): The last known place if it is fresh enough to be written into a photo.
  - [`meta(merge: MergeSession? = null): ShotMeta`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L1058): Everything the file will need, frozen at the moment of the press: orientation, crop, look, effects, place, format.
  - [`launch(specs: List<ShotSpec>, merge: MergeSession? = null, feedback: Boolean = true)`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L1076): Hands a list of exposures to the camera, with shutter sound and blink.
  - [`chip(label: String, value: String, onClick: (View) -> Unit): TextView`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L1089): A small button with a name and its value, for the panel of a drive mode.
  - [`opt(label: String, values: List<T>, names: List<String>, cur: T, set: (T) -> Unit)`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L1094): A chip that opens a list of values.
  - [`optInfo(label: String, name: String): String?`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L1102): One-line explanation shown when an option in the mode panel is picked.
  - [`onOff(label: String, cur: Boolean, set: (Boolean) -> Unit)`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L1122): A chip that switches between on and off.
  - [`setNote(key: String, text: String?, warn: Boolean = false)`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L1129): A small line under the status: battery estimate, number of frames, focus range. [key] tells the notes apart.
  - [`autoHighlightStops(): Int`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L1142): Highlight stops to protect when set to auto: from how much of the preview is at or near white.
  - [`drHi(): Int`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L1154): Highlight exposure in use, in thirds of a stop (auto: from the preview); always below the shadow one.
  - [`drLo(): Int`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L1157): Shadow exposure in use, in thirds of a stop.
  - [`drFrames(ln: Lens, exp: Long, iso: Int)`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L1160): The frames an HDR merge would take now (MergePlan.frames with the settings).
  - [`refreshDrNote()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L1165): Updates the note with number of frames and time of an HDR merge.
  - [`refreshTrailNote()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L1176): Updates the note with frames and time of light trails.
  - [`now()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L1188): Milliseconds now.
  - [`pickButton(t: String, main: Boolean, f: () -> Unit): TextView`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L1205): Button of the bar shown while an HDR exposure is chosen on the live picture.
  - [`startPick(highlights: Boolean)`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L1209): Preview shows the exposure being chosen; the wheel only offers values that keep shadows above highlights.
  - [`endPick()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L1226): Ends choosing a highlight or shadow exposure; the preview is metered normally again.
  - [`batteryNote(used: () -> Double)`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L1234): Shows what a long series will cost; [used] works it out in percent.
  - [`refreshBatteryNote()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L1240): Updates that estimate from the present battery level.
  - [`buildModePanel()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L1249): The row of chips for the chosen drive mode.
  - [`focusAt(x: Float, y: Float, trigger: Boolean = true)`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L1375): View position → camera frame position (accounts for the zoomed preview when the Dazz frame is off).
  - [`whole(x: Float, y: Float): Pair<Float, Float>`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L1381): Screen position → place in the whole picture (0..1), also while the preview is enlarged to a crop.
  - [`placeFx()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L1385): Vignette and light leak belong to the photo, not to the screen: they follow the crop frame.
  - [`applyCropStyle()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L1389): Crop shown as a bright-line frame, or as an enlarged preview.
  - [`longPress()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L1397): Long press on the picture: removes the focus point (AF-S: back to the middle).
  - [`separateSpot()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L1404): Metering spot has its own circle: when set so, and always in MF (there is no focus box to link it to).
  - [`exposeAt(p: PointF)`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L1411): Tells the camera where to meter in spot metering.
  - [`placeExposure(x: Float, y: Float)`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L1417): Moves the circle of spot metering, when it isn't linked to focus.
  - [`syncSpotLink()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L1424): Show/hide the separate exposure circle to match the metering mode and the link setting.
  - [`placeFocus(x: Float, y: Float)`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L1442): Sets the focus point and starts focusing there.
  - [`viewToFrame(x: Float, y: Float): Pair<Float, Float>`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L1457): View point → analysis-frame point (sensor orientation), the inverse of what tapFocus does.
  - [`frameToView(fx: Float, fy: Float): PointF`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L1463): Place in the analysis frame (sensor direction, 0..1) → pixel on the screen, with lens direction, mirroring and crop zoom.
  - [`startTracking(x: Float, y: Float)`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L1471): AF-T: starts following the subject at this place.
  - [`stopTracking()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L1479): Ends AF-T tracking.
  - [`onTracked(fx: Float, fy: Float, ok: Boolean)`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L1485): New place of the tracked subject: moves the box, the focus area and the focus zoom.
  - [`dragFocus(e: MotionEvent): Boolean`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L1499): Grab the square and move it; focus (and spot metering) follow while dragging. Returns true if it handled the touch.
  - [`lookFor(x: Float, y: Float): Pair<Float, Float>`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L1563): Magnifier setting that puts a place of the screen in the middle of the enlarged picture. The preview enlarges around a fixed point, which by itself would leave a subject near the edge near the edge.
  - [`lookAt(x: Float, y: Float)`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L1567): Points the focus zoom at a place on the screen.
  - [`showFocusMap()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L1571): The whole picture in a corner, with the enlarged part framed.
  - [`partOnMap()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L1579): Updates the frame in the small map that shows which part is enlarged.
  - [`faceAt(): PointF?`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L1582): Middle of the face in focus (face priority) on the screen.
  - [`hideFocusMap()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L1600): Hides the small map and stops making pictures for it.
  - [`placeFocusMap()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L1602): Top left as the person holds the phone, below the top bar and clear of the lens numbers.
  - [`magnify(on: Boolean, auto: Boolean = false)`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L1611): Focus zoom on or off. [auto]: it follows the focus point, the tracked subject or the face.
  - [`updateDof()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L1625): Near / far limits of acceptable sharpness and the hyperfocal distance, shown on the focus wheel.
  - [`ndFrames(totalMs: Int, exp: Long): Int`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L1651): Frames a timed ND will get: back-to-back frames, at most ~24 per second (burst rate).
  - [`newMerge(mode: MergeMode, total: Int, align: Boolean, blend: Blend, baselineEv: Double, label: String, dark: ShortArray? = null, group: Int = 1, gain: Double = 1.0):  …`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L1679): Creates a MergeSession with the settings, progress display and saving of the result.
  - [`stackedLong(ln: Lens, exp: Long, iso: Int)`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L1696): An exposure longer than the lens allows: n frames back to back, added together into one 16-bit DNG.
  - [`armTrigger()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L1714): Motion / lightning trigger: starts watching.
  - [`disarmTrigger()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L1724): Motion / lightning trigger: stops watching.
  - [`onMotion(changed: Float, jump: Float)`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L1731): Called for every analysed frame while the trigger watches: shoots when enough blocks changed or the light jumped.
  - [`smoothInterval(ln: Lens, exp: Long, iso: Int): Pair<Long, Int>`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L1756): Smooths exposure between timelapse frames (max 1/6 stop per frame) so sunsets don't flicker or jump.
  - [`canMerge(ln: Lens): Boolean`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L1769): Whether this lens can deliver what merging needs (RAW and manual exposure), with a message if not.
  - [`runMerge(ln: Lens, exp: Long, iso: Int)`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L1783): Chooses the exposures of the merging drive modes and starts them.
  - [`steady(ln: Lens, exp: Long, iso: Int, k: Double): Pair<Long, Int>`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L1852): P mode, frames that will be averaged: a shutter short enough for a hand (1 / (focal length × [k])), with more ISO instead. The noise averages out again, blur in every single frame wouldn't. Chosen shutter speeds (S, M) and ISO stay as they are.
  - [`class LowPlan(val exp: Long, val iso: Int, val frames: Int, val lift: Double)`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L1860): Frames of a low noise photo: shutter and ISO of each, how many, and how many stops darker than metered they are (made up for when the RAW opens).
  - [`lowPlan(ln: Lens, exp: Long, iso: Int): LowPlan`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L1866): Low noise in P mode. Blur by a shaking hand can't be taken out of a photo any more, noise can: so the shutter gets half the time of the usual rule for hands (1 / focal length, zoom counted), the ISO goes as high as the sensor really amplifies, then the frames may be up to two stops darker, and only what is still missing makes the shutter longer. Up to twice as many frames collect the light that short ones lose.
  - [`backToSingle()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L1879): Slow modes are for one photo: when it is taken, the next press is a normal one again (Settings: Return to Single).
  - [`trailFrame(ln: Lens, exp: Long, iso: Int): Pair<Long, Int>`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L1890): Shutter and ISO of one light-trails frame. Many short frames at high ISO leave gaps in the lines and burn the lights out, so the same brightness is reached with about 1 s at a low ISO: a passing light then crosses a pixel in a fraction of the frame and stays coloured. "Light" darkens the whole a little more or less.
  - [`class NightPlan(val exp: Long, val iso: Int, val frames: Int, val group: Int, val lift: Double)`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L1902): Frames of a night photo: shutter and ISO of each, how many, how many are bundled for finding stars, and stops still missing to the chosen exposure.
  - [`nightPlan(ln: Lens): NightPlan`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L1907): Phones allow only short single exposures (a Galaxy S25 Ultra 1/6 s on its main lens). So the total time is filled with frames as long as the lens allows, but no longer than stars stay round, and the photo is brought to the brightness of the chosen shutter speed.
  - [`refreshNightNote()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L1917): What a night photo will consist of, under the status line.
  - [`darkKeyFor(ln: Lens, exp: Long, iso: Int)`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L1926): Dark frames only fit the same lens, shutter and ISO: this names the combination.
  - [`takeDark()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L1929): Frames with the lens covered: they show only the sensor's own glow and hot pixels, for this exact shutter and ISO.
  - [`updateGhost()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L1943): Shows the previous multiple-exposure frame faintly over the preview.
  - [`runDrive()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L1954): Starts the chosen drive mode with the planned exposure.
  - [`fmtDur(ms: Long): String`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2001): Milliseconds as "1:20" or "3 s".
  - [`tlEnd()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2033): Timelapse over: once the last photo is written, make the video. Runs on even if the camera screen is left.
  - [`aeb(ln: Lens, exp: Long, iso: Int): List<ShotSpec>`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2071): The exposures of a bracketing series, normal one first.
  - [`fmtDist(d: Float): String`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2093): Dioptres as a distance: 2 → 50 cm, 0 → ∞.
  - [`refreshFbNote()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2096): "1.2 m → 35 cm" for the planned focus bracket, from the current focus; notes when the lens limit is reached early.
  - [`beyondManual(ln: Lens)`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2122): Autofocus can take some lenses (this phone's 111 mm) closer than their manual focus range: the camera clamps hand-set focus at the stated minimum, so a bracket can't start at such a subject.
  - [`offerCloseLens(ln: Lens, target: Float)`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2128): This lens can't be focused by hand as close as the subject: offer the next wider lens that can, cropped to the same framing (fewer pixels, same picture), keeping the focus bracket setup.
  - [`launchFocusBracket(ln: Lens, exp: Long, iso: Int)`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2148): Starts focus bracketing, with merging if set.
  - [`focusBracket(ln: Lens, exp: Long, iso: Int): List<ShotSpec>`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2157): The focus positions of a series, from the present focus in even dioptre steps.
  - [`cycleMode()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2171): Hotkey: next exposure mode.
  - [`cycleDrive()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2179): Hotkey: next drive mode.
  - [`cycleTimer()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2187): Hotkey: next self-timer.
  - [`cycleFormat()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2189): Hotkey: next file format. The camera has to start again, because it sends other pictures then.
  - [`cycleRatio()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2191): Hotkey: next photo shape.
  - [`toggleCrop()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2193): Cut files to the chosen shape, or only show the frame.
  - [`cycleGuide()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2195): Hotkey: next composition guide.
  - [`pickScope()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2197): Menu of the Hist button: histogram, waveform, RGB parade, vectorscope or nothing.
  - [`pickGuide()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2200): Menu of the Guide button.
  - [`applyUiRotation()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2206): Phone turned: icons and labels turn to stay upright (the screen layout itself stays put, like a camera). Read-outs in the preview, menus, messages and dialogs follow too.
  - [`infoTurned()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2218): Held sideways, the info line is drawn along the long side with the other read-outs instead of under the lens numbers.
  - [`toggleWbPanel()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2221): Opens or closes the white balance panel.
  - [`updateWbLabel()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2227): Text of the white balance button.
  - [`setWbPreset(mode: Int)`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2232): Automatic white balance or one of the camera's presets.
  - [`setWbManual()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2237): White balance from the kelvin and tint wheels.
  - [`cycleMetering()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2246): Hotkey: next way of measuring light.
  - [`setZoom(z: Float, snap: Boolean, fromStrip: Boolean = false)`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2253): Crop zoom of the present lens. [snap]: rests on whole steps, [fromStrip]: the lens strip already shows it.
  - [`updateZoomLabel()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2269): Text and frame of the present crop.
  - [`toggleFocus()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2275): Hotkey: between autofocus and manual focus.
  - [`mfInfo(): String`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2278): Distances the focus wheel reaches on this lens, and why it ends there.
  - [`setFocusArea(a: Int)`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2287): AF-C area (center / matrix / face priority): drops any tapped point and uses the area.
  - [`clearFocusPoint()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2295): Remove the focus point: AF-C/AF-T go back to the chosen area, AF-S always keeps a point (back to center).
  - [`setFocusMode(next: Int)`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2303): Changes between AF-C, AF-S, MF and AF-T and tidies up what the old one left (point, tracking, magnifier).
  - [`sameFacing(): List<Int>`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2330): Lenses facing the same way as the current one, in focal-length order.
  - [`class StripItem(val lens: Int, val zoom: Float, val crop: Boolean, val label: String, val mm: Float = 0f)`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2336): One stop on the lens strip: a real lens (zoom 1) or a crop of the widest lens that covers it.
  - [`updateLensStrip()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2343): Fills the lens strip with the lenses and the crop steps between them.
  - [`syncStrip()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2365): Moves the lens strip to the lens and crop in use.
  - [`pickStripItem(it: StripItem)`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2382): A number in the lens strip was chosen: opens the lens or sets the crop.
  - [`switchLens(d: Int)`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2388): Next / previous lens on the same side (used by swipe and key hotkeys).
  - [`pinchLenses()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2406): The lenses a pinch may change to, by focal length.
  - [`pinchStart()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2410): Two fingers on the picture: remembers the zoom to start from.
  - [`turnFaces()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2418): The app's own face search needs the picture upright, however the phone is held.
  - [`pinchTarget(): Int`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2421): The lens that fits the focal length reached by pinching: the longest one that is not too tight.
  - [`pinchTo(factor: Float)`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2423): Continuous zoom: new focal length from the fingers; opens the next lens when its own is reached.
  - [`pinchGoOn()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2442): Continuous zoom, a lens has just started: is it still the right one?
  - [`pinchLens()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2444): Pinch zoom "Switch lenses": changes when the next real lens fits.
  - [`pinchEnd()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2451): Fingers lifted: rests on the exact focal length and shows it in the strip.
  - [`openLens(i: Int, zoom: Float = 1f)`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2460): Changes to lens number [i] with this crop zoom.
  - [`flip()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2488): Front ↔ back camera; the back one returns to the lens used last.
  - [`pickLens()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2500): List of all lenses.
  - [`dropdown(anchor: View, items: List<String>, checked: Int = -1, title: String? = null, onPick: (Int) -> Unit)`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2505): Lists on the camera screen never cover the lens numbers.
  - [`pickMode()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2509): List of exposure modes.
  - [`tellMode()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2512): Short message that explains the exposure mode.
  - [`setExpMode(m: ExpMode)`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2514): Changes P, S, ISO or M and shows the wheels for it.
  - [`holdScrub(v: View, labels: () -> List<String>, cur: () -> Int, up: Boolean = false, live: ((Int) -> Unit)? = null, split: Boolean = false, apply: (Int) -> Unit)`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2527): Press and hold (~0.3 s), then slide along the long side of the phone, away from the top bar: the options are listed beside the finger and the one level with it is picked on release. Back on the bar = no change. A quick tap is left to the view's normal click (the dropdown). [split]: a line sets the first option (none, standard) apart.
  - [`pickDrive()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2564): Menu of drive modes, with help and a way to their settings.
  - [`setDrive(d: Drive)`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2567): Changes the drive mode, builds its panel and explains it.
  - [`pickTimer()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2584): List of self-timer times.
  - [`pickFormat()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2587): List of file formats.
  - [`pickRatio()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2591): List of photo shapes, and whether files are cut to them.
  - [`pickFocus()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2598): Menu of focus modes and areas.
  - [`pickMetering()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2613): Menu of the ways to measure light.
  - [`class FilterChoice(val name: String, val look: Look, val lut: String, val about: String)`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2630): Colour looks (filters): live in the preview, baked into JPEGs, written as Lightroom settings into DNGs.
  - [`FilterChoice.inUse()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2632): Is this the filter now?
  - [`filterChoices(): List<FilterChoice>`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2634): Natural first, then the visible looks and personal LUTs (and whichever is in use).
  - [`useFilter(f: FilterChoice)`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2639): Uses a film look or LUT for preview and photos.
  - [`pickLook()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2642): Filters in a row across the short side; stays open while trying them, closes with the button or a tap outside.
  - [`pickFx()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2662): Grain, halation and the rest, on top of the filter.
  - [`closeFilters()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2677): Hides the filter strip and stops making pictures for it.
  - [`pickPreset()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2680): Menu of saved setups.
  - [`savePresetDialog()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2692): Asks for a name and saves the whole setup.
  - [`applyPreset(name: String)`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2697): Loads a saved setup and brings camera and buttons in line.
  - [`shootingNow()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2712): Whether a series, merge, timer or trigger is running.
  - [`resetSetup()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2715): Reset button: shooting settings back to normal, peaking and guides off. The old setup is kept for undoReset.
  - [`undoReset()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2729): Holding the reset button: brings the setup from before the reset back.
  - [`reloadSetup(oldFormat: Format)`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2739): Shooting settings were replaced as a whole: drop everything tied to the old ones and load the new ones.
  - [`perform(a: Action)`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2754): Does what a volume key or gesture is set to.
  - [`armSleep()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2788): Starts the countdown to the dark screen during a timelapse.
  - [`sleep()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2794): Black screen while a timelapse goes on.
  - [`sleepLight(touched: Boolean)`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2813): Dark while nobody looks; [touched] = readable for some seconds, so the wake-up slider can be found.
  - [`wake()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2820): Screen back on after a swipe.
  - [`applyEco()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2844): Battery saving without dimming: 60 Hz screen, a smaller and slower preview, less analysis, a slower level, no live filter pictures, and the camera pauses when nobody touches the phone. Photos stay the same.
  - [`listenLevel()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2858): Starts the accelerometer for the level, slower in battery saving.
  - [`armIdle()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2863): Starts the countdown to pausing the camera in battery saving.
  - [`idlePause()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2868): Closes the camera because nobody has touched the phone.
  - [`idleResume()`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2881): Opens the camera again after a touch.
  - [`keyHotkeys(code: Int): Triple<Hotkey, Hotkey, Hotkey>?`](../app/src/main/java/com/photocamultra/screen/MainActivity.kt#L2904): The three hotkeys (short, long, double) behind a key.

## OverlayView.kt

- [`class OverlayView(ctx: Context) : View(ctx)`](../app/src/main/java/com/photocamultra/screen/OverlayView.kt#L12): Draws on top of the preview: crop / zoom frame, guides, level, histogram, focus box, progress.
  - [`fit(t: String, p: Paint, maxW: Float): String`](../app/src/main/java/com/photocamultra/screen/OverlayView.kt#L50): Shortens text with "…" to fit a width (keeps notes clear of the histogram).
  - [`squareSize()`](../app/src/main/java/com/photocamultra/screen/OverlayView.kt#L67): Side of the focus square on the screen.
  - [`xCenter(): PointF?`](../app/src/main/java/com/photocamultra/screen/OverlayView.kt#L69): Where the × sits (top-right corner of the square), or null.
  - [`hitClear(x: Float, y: Float): Boolean`](../app/src/main/java/com/photocamultra/screen/OverlayView.kt#L71): Whether a touch hits the × that removes the focus point.
  - [`drawFaces(c: Canvas)`](../app/src/main/java/com/photocamultra/screen/OverlayView.kt#L80): Coloured square for the face in focus, thin white ones for the others; they glide to new places.
  - [`zoomY(): Float`](../app/src/main/java/com/photocamultra/screen/OverlayView.kt#L105): Height of the zoom label: under the status and its notes, never on top of them.
  - [`showRaw(text: String, h: IntArray)`](../app/src/main/java/com/photocamultra/screen/OverlayView.kt#L116): Shows the RAW histogram (stops below clipping) and clipping text for a few seconds after a shot.
  - [`cropRect(out: RectF)`](../app/src/main/java/com/photocamultra/screen/OverlayView.kt#L151): Crop rectangle in view coordinates (ratio frame, then zoom). The sensor's long side runs along the view height.
  - [`clampCrop()`](../app/src/main/java/com/photocamultra/screen/OverlayView.kt#L165): Keeps the crop inside the picture.
  - [`drawLevel(c: Canvas, w: Float, h: Float)`](../app/src/main/java/com/photocamultra/screen/OverlayView.kt#L306): Electronic level: a line that turns green when the phone is straight.
  - [`drawHist(c: Canvas, r: RectF, topInset: Float, width: Float)`](../app/src/main/java/com/photocamultra/screen/OverlayView.kt#L320): Scope in the corner of the frame; for a few seconds after a photo the histogram of its RAW data.
  - [`l(c: Canvas, r: RectF, x0: Float, y0: Float, x1: Float, y1: Float)`](../app/src/main/java/com/photocamultra/screen/OverlayView.kt#L341): One guide line, dark below and light above, so it shows on every background.
  - [`drawGuide(c: Canvas, r: RectF)`](../app/src/main/java/com/photocamultra/screen/OverlayView.kt#L345): The chosen composition guide inside the frame.
  - [`thirds(c: Canvas, r: RectF)`](../app/src/main/java/com/photocamultra/screen/OverlayView.kt#L380): Two lines each way.
  - [`triangles(c: Canvas, r: RectF, mirror: Boolean)`](../app/src/main/java/com/photocamultra/screen/OverlayView.kt#L386): A diagonal and the perpendiculars from the other corners.
  - [`spiral(c: Canvas, r: RectF, flipX: Boolean, flipY: Boolean)`](../app/src/main/java/com/photocamultra/screen/OverlayView.kt#L399): Golden spiral. The first (largest) square is cut across the frame's LONG side, so it isn't squeezed.

## GlPreview.kt

- [`class GlPreview(ctx: Context) : GLSurfaceView(ctx), GLSurfaceView.Renderer, SurfaceTexture.OnFrameAvailableListener`](../app/src/main/java/com/photocamultra/screen/GlPreview.kt#L22): Camera preview drawn with OpenGL so zebra, false color and peaking are computed per pixel on the live preview itself: full resolution, no lag, no drift.
  - [`zoomTo(z: Float)`](../app/src/main/java/com/photocamultra/screen/GlPreview.kt#L66): The next lens needs a moment to start. Its zoom is only used from its first picture on, so the view doesn't jump.
  - [`newCamera()`](../app/src/main/java/com/photocamultra/screen/GlPreview.kt#L68): Another lens is starting: its zoom waits for its first picture, so the view doesn't jump.
  - [`shader(type: Int, src: String): Int`](../app/src/main/java/com/photocamultra/screen/GlPreview.kt#L190): Compiles a shader and logs its error, if any.

## EdgeBlur.kt

- [`class EdgeBlur`](../app/src/main/java/com/photocamultra/screen/EdgeBlur.kt#L12): A strongly blurred, very small copy of the live picture. [GlPreview] fills the border with it while a wider lens is still starting. Only made while there is a border, and only [SIDE] points wide, so it costs next to nothing. Used on the drawing thread only.
  - [`lost()`](../app/src/main/java/com/photocamultra/screen/EdgeBlur.kt#L18): The graphics memory was cleared by Android: everything has to be made again.
  - [`make(camera: Int, m: FloatArray, viewW: Int, viewH: Int, quad: FloatBuffer)`](../app/src/main/java/com/photocamultra/screen/EdgeBlur.kt#L21): Copies the camera picture [camera] small and blurs it. [m] turns it upright, [viewW] × [viewH] is the screen area drawn to afterwards.
  - [`room(nw: Int, nh: Int)`](../app/src/main/java/com/photocamultra/screen/EdgeBlur.kt#L37): Two pictures of this size, to blur from one into the other.
  - [`draw(p: Int, quad: FloatBuffer)`](../app/src/main/java/com/photocamultra/screen/EdgeBlur.kt#L49): Fills the target with one shader.
  - [`program(fs: String): Int`](../app/src/main/java/com/photocamultra/screen/EdgeBlur.kt#L57): Compiles one shader pair and logs its error, if any.

## Ui.kt

- [`object Tok`](../app/src/main/java/com/photocamultra/screen/Ui.kt#L20): Design tokens: every colour, size and distance a part may use. Accent colour and corner style come from [Theme], which the person can change.
- [`class Variant`](../app/src/main/java/com/photocamultra/screen/Ui.kt#L39): What a part is for. The look of each is in [Skin].
- [`class Skin(private val ctx: Context, private val v: Variant, private val tall: Float = Tok.CONTROL) : Drawable()`](../app/src/main/java/com/photocamultra/screen/Ui.kt#L53): Background of all parts. Draws fill, press, hover, focus ring, error border, selection and the loading ring from the state of the view.
  - [`has(s: Int)`](../app/src/main/java/com/photocamultra/screen/Ui.kt#L61): Whether the view is in this state now.
    - [`line(col: Int, w: Float, inside: Float = 0f)`](../app/src/main/java/com/photocamultra/screen/Ui.kt#L73): A border inside the box.
- [`inks(v: Variant): ColorStateList`](../app/src/main/java/com/photocamultra/screen/Ui.kt#L88): Text colours of a variant for all its states.
- [`class Role(private val name: String, private val kind: String?) : View.AccessibilityDelegate()`](../app/src/main/java/com/photocamultra/screen/Ui.kt#L96): What the view is, for screen readers; "selected" and "disabled" they read from the view itself.
- [`T.look(v: Variant, on: Boolean = false, tall: Float = Tok.CONTROL): T`](../app/src/main/java/com/photocamultra/screen/Ui.kt#L101): Gives any view the look, the states, the touch size and the role of a variant. Text and behaviour stay as they are.
- [`uiButton(ctx: Context, text: CharSequence, v: Variant = Variant.SECONDARY, on: Boolean = false, f: ((View) -> Unit)? = null): TextView`](../app/src/main/java/com/photocamultra/screen/Ui.kt#L110): A button with a text.
- [`TextView.busy(on: Boolean)`](../app/src/main/java/com/photocamultra/screen/Ui.kt#L115): Loading: the text makes way for a turning ring and taps do nothing until it is over.
- [`View.fault(why: String?)`](../app/src/main/java/com/photocamultra/screen/Ui.kt#L118): Error: a red border; screen readers say why. null = all right again.
- [`class UiInput(ctx: Context) : EditText(ctx)`](../app/src/main/java/com/photocamultra/screen/Ui.kt#L121): Text field. [check] says what is wrong with a text, or null; windows ask it before they close.
  - [`valid(): Boolean`](../app/src/main/java/com/photocamultra/screen/Ui.kt#L127): Whether the text is all right; otherwise shows why not.
  - [`show(w: String?)`](../app/src/main/java/com/photocamultra/screen/Ui.kt#L129): Shows or removes a message.
- [`class TileState(private val ctx: Context, private val broken: Boolean) : Drawable()`](../app/src/main/java/com/photocamultra/screen/Ui.kt#L134): What a picture tile shows while there is no picture: a slow pulse while loading, a sign when it can't be read.
- [`class ScreenState(ctx: Context) : LinearLayout(ctx)`](../app/src/main/java/com/photocamultra/screen/Ui.kt#L146): A whole area without content: loading, empty or an error, each with a title, a sentence and, if something can be done, a button.
  - [`put(t: String, s: String, spin: Boolean, action: String?, v: Variant, f: (() -> Unit)?)`](../app/src/main/java/com/photocamultra/screen/Ui.kt#L151): Shows one state.
  - [`loading(t: String)`](../app/src/main/java/com/photocamultra/screen/Ui.kt#L154): Something is on its way.
  - [`empty(t: String, s: String, action: String? = null, f: (() -> Unit)? = null)`](../app/src/main/java/com/photocamultra/screen/Ui.kt#L156): Nothing here yet, and what to do about it.
  - [`error(t: String, s: String, action: String? = null, f: (() -> Unit)? = null)`](../app/src/main/java/com/photocamultra/screen/Ui.kt#L158): It didn't work, why, and the way on.
  - [`hide()`](../app/src/main/java/com/photocamultra/screen/Ui.kt#L160): There is content now.
- [`class UiSheetActivity : android.app.Activity()`](../app/src/main/java/com/photocamultra/screen/Ui.kt#L164): Every part in every state on one page, for checking changes. Not in any menu: adb shell am start -n &lt;package>/.UiSheetActivity (as root).
    - [`hold(v: TextView, s: Int): TextView`](../app/src/main/java/com/photocamultra/screen/Ui.kt#L167): A view held in one state, as the drawing sees it.

## Views.kt

- [`Context.dp(v: Float): Float`](../app/src/main/java/com/photocamultra/screen/Views.kt#L16): Screen units (dp) to pixels.
- [`View.dp(v: Float): Float`](../app/src/main/java/com/photocamultra/screen/Views.kt#L18): Screen units (dp) to pixels.
- [`object Haptics`](../app/src/main/java/com/photocamultra/screen/Views.kt#L21): All vibration goes through here (Settings → Vibration).
- [`View.buzz(c: Int): Boolean`](../app/src/main/java/com/photocamultra/screen/Views.kt#L23): A short vibration, unless it is switched off.
- [`class WheelView(ctx: Context) : View(ctx)`](../app/src/main/java/com/photocamultra/screen/Views.kt#L26): Horizontal ruler-style scroll wheel.
  - [`setIndex(i: Int)`](../app/src/main/java/com/photocamultra/screen/Views.kt#L58): Moves to a value without animation and without telling the listener.
  - [`updateIndex()`](../app/src/main/java/com/photocamultra/screen/Views.kt#L65): Position under the middle mark after a movement; ticks when it changes.
  - [`snap()`](../app/src/main/java/com/photocamultra/screen/Views.kt#L116): Glides to the nearest value.
  - [`onInitializeAccessibilityNodeInfo(n: android.view.accessibility.AccessibilityNodeInfo)`](../app/src/main/java/com/photocamultra/screen/Views.kt#L133): For screen readers: works like a slider, one step per swipe up or down.
- [`fitText(t: String, p: Paint, maxW: Float): String`](../app/src/main/java/com/photocamultra/screen/Views.kt#L179): Shortens text with "…" to fit a width.
- [`class ShutterButton(ctx: Context) : View(ctx)`](../app/src/main/java/com/photocamultra/screen/Views.kt#L187): The shutter: tap, or hold for a burst. The ring around it shows progress.
- [`View.squishy(scale: Float = 0.92f)`](../app/src/main/java/com/photocamultra/screen/Views.kt#L223): Gentle press feedback: scales the view down a little while pressed.
  - [`anim(s: Float, d: Long)`](../app/src/main/java/com/photocamultra/screen/Views.kt#L226): Shrinks or grows the button smoothly.
- [`class WbPadView(ctx: Context) : View(ctx)`](../app/src/main/java/com/photocamultra/screen/Views.kt#L237): White balance pad: x = temperature (2000–10000 K), y = tint (green at top, magenta at bottom).
    - [`kToX(k: Int): Float`](../app/src/main/java/com/photocamultra/screen/Views.kt#L252): Mired scale feels even across the range.
  - [`set(k: Int, t: Int)`](../app/src/main/java/com/photocamultra/screen/Views.kt#L257): Shows these values without telling the listener.
- [`class SleepView(ctx: Context) : View(ctx)`](../app/src/main/java/com/photocamultra/screen/Views.kt#L302): Black "sleep" screen for long timelapses: OLED pixels off, tiny dim status text that moves now and then (no burn-in), and a small slide-to-wake control. All other touches are swallowed.
  - [`trackLeft()`](../app/src/main/java/com/photocamultra/screen/Views.kt#L318): Left edge of the wake-up slider.
  - [`trackTop()`](../app/src/main/java/com/photocamultra/screen/Views.kt#L320): Top edge of the wake-up slider. It moves a little each time, so nothing burns into the screen.
  - [`reset()`](../app/src/main/java/com/photocamultra/screen/Views.kt#L325): Slider back to the start.
- [`class Mi(val text: String, val selected: Boolean = false, val sub: List<Mi>? = null,`](../app/src/main/java/com/photocamultra/screen/Views.kt#L360): One row of a themed menu. sub = a small side menu that opens next to this row.
- [`colorDotText(name: String, color: Int, dotSize: Float = 1.25f): CharSequence`](../app/src/main/java/com/photocamultra/screen/Views.kt#L364): "● Name" with the dot and the text in [color] (theme colour picker).
- [`object Theme`](../app/src/main/java/com/photocamultra/screen/Views.kt#L371): App accent colour (settings → Theme colour). Read once per screen; screens recreate when it changes.
  - [`load(ctx: Context)`](../app/src/main/java/com/photocamultra/screen/Views.kt#L382): Corner style factor: 1 rounded, 0.4 slightly rounded, 0 straight.
  - [`r(px: Float)`](../app/src/main/java/com/photocamultra/screen/Views.kt#L392): A corner radius after the corner style.
  - [`mix(a: Int, b: Int, t: Float): Int`](../app/src/main/java/com/photocamultra/screen/Views.kt#L394): Colour between two colours.
  - [`alpha(c: Int, a: Int)`](../app/src/main/java/com/photocamultra/screen/Views.kt#L405): Same colour with alpha.
  - [`a(alpha: Int)`](../app/src/main/java/com/photocamultra/screen/Views.kt#L407): Accent with a given alpha (0–255).
- [`menuCardBase(ctx: Context): android.graphics.drawable.GradientDrawable`](../app/src/main/java/com/photocamultra/screen/Views.kt#L412): Background of menus: colour, border, corners.
- [`menuCard(ctx: Context, bar: Boolean = false): android.graphics.drawable.Drawable`](../app/src/main/java/com/photocamultra/screen/Views.kt#L417): Menu card background; with bar = a bold theme-coloured line down the left side.
- [`themedMenu(anchor: View, items: List<Mi>, title: String? = null, keepClear: View? = null): android.widget.PopupWindow`](../app/src/main/java/com/photocamultra/screen/Views.kt#L435): Menu in the app's own style: dark rounded card, white rows, the selected row in the accent colour, no bullets. A row with a sub-menu opens it beside the row (straight away if that row is already selected). Both cards live in one full-screen transparent window; tapping outside closes everything.
  - [`openSub(row: View, sub: List<Mi>)`](../app/src/main/java/com/photocamultra/screen/Views.kt#L466): Opens a submenu to the right of its row.
  - [`place()`](../app/src/main/java/com/photocamultra/screen/Views.kt#L506): Next to the button in any orientation: the turned menu's on-screen rectangle (width and height swap at 90°/270°) goes below the button, or above it when there's no room, kept inside the screen.
- [`splitFirst(items: List<Mi>)`](../app/src/main/java/com/photocamultra/screen/Views.kt#L553): Puts a dividing line after a neutral first choice (Off, None, Auto, Standard …).
- [`divider(ctx: Context)`](../app/src/main/java/com/photocamultra/screen/Views.kt#L556): Thin line between menu entries.
- [`dividerLp(ctx: Context)`](../app/src/main/java/com/photocamultra/screen/Views.kt#L558): Size and margins of that line.
- [`menuRow(ctx: Context, m: Mi)`](../app/src/main/java/com/photocamultra/screen/Views.kt#L562): One line of a menu, with icon, text and mark.
- [`dropdown(anchor: View, items: List<String>, checked: Int = -1, title: String? = null, keepClear: View? = null, onPick: (Int) -> Unit)`](../app/src/main/java/com/photocamultra/screen/Views.kt#L587): Simple list in the themed style. checked = the selected row (-1 = none).
- [`class LensScroller(ctx: Context) : View(ctx)`](../app/src/main/java/com/photocamultra/screen/Views.kt#L595): Horizontal lens strip: drag or fling to scroll, snaps to a lens, selects it when it settles. Tapping a lens also selects it. The selected lens sits in the middle inside a yellow circle.
  - [`class Spot(var x: Float, var s: Float)`](../app/src/main/java/com/photocamultra/screen/Views.kt#L598): Where every number is drawn now (distance from the middle, size 0..1). It glides to its place, so a new number spreads the others apart.
  - [`setItems(l: List<String>, crop: List<Boolean>, k: List<String>, at: Int)`](../app/src/main/java/com/photocamultra/screen/Views.kt#L601): New list at once, with [at] in the middle; [k] names the entries, so the ones that stay move instead of jumping.
  - [`setIndex(i: Int)`](../app/src/main/java/com/photocamultra/screen/Views.kt#L636): Moves to a value without animation and without telling the listener.
  - [`nearest()`](../app/src/main/java/com/photocamultra/screen/Views.kt#L639): The number closest to the middle.
  - [`settle()`](../app/src/main/java/com/photocamultra/screen/Views.kt#L642): Glides to the nearest number, then selects it.
  - [`onInitializeAccessibilityNodeInfo(n: android.view.accessibility.AccessibilityNodeInfo)`](../app/src/main/java/com/photocamultra/screen/Views.kt#L687): For screen readers: works like a slider, one step per swipe up or down.
- [`class FlipButton(ctx: Context) : View(ctx)`](../app/src/main/java/com/photocamultra/screen/Views.kt#L721): Round flip button (front / back camera) with a simple two-arrow glyph.
- [`class ResetButton(ctx: Context) : View(ctx)`](../app/src/main/java/com/photocamultra/screen/Views.kt#L749): Back to the default shooting setup.
- [`class LookButton(ctx: Context) : View(ctx)`](../app/src/main/java/com/photocamultra/screen/Views.kt#L769): Round "colour looks" button: a dotted circle, a ring and a solid circle overlapping.
- [`android.app.Activity.pill(text: String, long: Boolean = false)`](../app/src/main/java/com/photocamultra/screen/Views.kt#L796): Short message in the app's style: a dark pill with a thin accent edge, near the top. Replaces Android toasts.
- [`themedEdit(ctx: Context, value: String = "", hint: String? = null): UiInput`](../app/src/main/java/com/photocamultra/screen/Views.kt#L816): Text field styled for the dark dialogs.
- [`themedDialog(ctx: Context, title: String, message: String? = null, content: View? = null, ok: String = "OK",`](../app/src/main/java/com/photocamultra/screen/Views.kt#L819): Dialog in the app's style: dark rounded card, white title, accent (or red) action and a plain Cancel.
- [`android.app.Activity.screenHeader(title: String, sub: String? = null): View`](../app/src/main/java/com/photocamultra/screen/Views.kt#L845): Screen header used by every secondary screen: back arrow and title (same as Settings).
- [`class PresetIcon(ctx: Context) : View(ctx)`](../app/src/main/java/com/photocamultra/screen/Views.kt#L856): Bookmark outline: the shooting-presets button.
  - [`onMeasure(w: Int, h: Int)`](../app/src/main/java/com/photocamultra/screen/Views.kt#L863): A plain View would take all the height it's offered in the top bar: keep it button-sized.
  - [`onDraw(c: Canvas)`](../app/src/main/java/com/photocamultra/screen/Views.kt#L865): Three sliders with a bookmark over the right end of the upper two. Drawn on a 440 × 410 grid.
- [`class ScrubList(ctx: Context) : View(ctx)`](../app/src/main/java/com/photocamultra/screen/Views.kt#L883): Options of a held button, listed along the long side of the phone from the top bar down, beside the finger. Labels stay upright: a normal list in portrait, a ruler (staggered when the names are long) in landscape.
  - [`open(labels: List<String>, sel: Int, start: Float, end: Float, sideEdge: Float, up: Boolean)`](../app/src/main/java/com/photocamultra/screen/Views.kt#L896): From [start] away to [end]; [up] = towards the top. [sideEdge]: where the card starts (its right edge when up).
  - [`indexAt(y: Float, now: Int, start: Int): Int`](../app/src/main/java/com/photocamultra/screen/Views.kt#L903): Option level with [y]; a little stickiness around [now] stops flicker. Back at the button: [start] (no change).
- [`class AssistButton(ctx: Context) : View(ctx)`](../app/src/main/java/com/photocamultra/screen/Views.kt#L955): Zoom-assist button: a ring with a small focus frame inside.
- [`class DottedText(ctx: Context) : android.widget.TextView(ctx)`](../app/src/main/java/com/photocamultra/screen/Views.kt#L977): Text with an optional faint dotted underline (marks personal filters).
- [`class ZoomView(ctx: Context) : View(ctx)`](../app/src/main/java/com/photocamultra/screen/Views.kt#L998): Photo with pinch zoom, double-tap zoom and panning. At normal size it follows the finger sideways, with the photos before and after it beside it, and glides to the next one or back. A flick down and a long press are reported to the owner.
  - [`settle()`](../app/src/main/java/com/photocamultra/screen/Views.kt#L1013): Glides to the neighbour or back to the middle, whichever the finger meant.
  - [`setPhoto(b: Bitmap?)`](../app/src/main/java/com/photocamultra/screen/Views.kt#L1029): Shows a photo, fitted to the screen.
  - [`sharpen(b: Bitmap)`](../app/src/main/java/com/photocamultra/screen/Views.kt#L1032): A sharper copy of the same photo: zoom and place stay.
  - [`fit(b: Bitmap)`](../app/src/main/java/com/photocamultra/screen/Views.kt#L1035): Places the picture so that all of it is visible.
  - [`clamp()`](../app/src/main/java/com/photocamultra/screen/Views.kt#L1037): Keeps the photo from being pushed off the screen.
  - [`zoomTo(s: Float, fx: Float, fy: Float)`](../app/src/main/java/com/photocamultra/screen/Views.kt#L1043): Zooms so that the point under the fingers stays there.
  - [`onDetachedFromWindow()`](../app/src/main/java/com/photocamultra/screen/Views.kt#L1081): The view goes away: a running glide must not turn the page any more.

## FocusMap.kt

- [`class FocusMap(ctx: Context) : View(ctx)`](../app/src/main/java/com/photocamultra/screen/FocusMap.kt#L8): Small whole picture shown while the focus zoom is on, with a frame around the part that fills the screen.
  - [`setPart(left: Float, top: Float, w: Float, h: Float)`](../app/src/main/java/com/photocamultra/screen/FocusMap.kt#L19): Visible part as fractions of the whole picture (0..1, y down).
  - [`clear()`](../app/src/main/java/com/photocamultra/screen/FocusMap.kt#L21): Forgets the old picture, so it doesn't flash up next time.
  - [`setPicture(px: IntArray, w: Int, h: Int)`](../app/src/main/java/com/photocamultra/screen/FocusMap.kt#L23): New small picture of the whole view, upright pixels.
    - [`part(zoom: Float, mag: Float, mx: Float, my: Float, midX: Float = 0f, midY: Float = 0f): FloatArray`](../app/src/main/java/com/photocamultra/screen/FocusMap.kt#L45): The part of the frame on screen: [zoom] = crop zoom of the preview, [mag] = focus zoom around view point (mx, my). Same maths as GlPreview.

## FilterStrip.kt

- [`class FilterTile(ctx: Context, private val title: String, private val personal: Boolean) : View(ctx)`](../app/src/main/java/com/photocamultra/screen/FilterStrip.kt#L10): One square of the filter strip: the live picture with the filter on it and a small title.
  - [`setPicture(px: IntArray?, side: Int)`](../app/src/main/java/com/photocamultra/screen/FilterStrip.kt#L24): New live picture for the squares: [side]×[side] pixels.
- [`class FilterStrip(ctx: Context) : HorizontalScrollView(ctx)`](../app/src/main/java/com/photocamultra/screen/FilterStrip.kt#L57): The filters in a row across the short side of the phone, above the lens numbers.
  - [`class Item(val title: String, val personal: Boolean, val selected: Boolean, val table: () -> IntArray?, val picture: Boolean = true, val onPick: () -> Unit)`](../app/src/main/java/com/photocamultra/screen/FilterStrip.kt#L59): [table] = 33³ colours (null = natural colours); asked for on a background thread, only when the square comes into view.
  - [`show(list: List<Item>)`](../app/src/main/java/com/photocamultra/screen/FilterStrip.kt#L71): Fills the strip with these filters.
  - [`feed(px: IntArray, side: Int)`](../app/src/main/java/com/photocamultra/screen/FilterStrip.kt#L89): Any thread: colours the small picture once per filter and hands the results to the tiles.
  - [`colour(px: IntArray, side: Int, range: IntRange, list: List<Item>)`](../app/src/main/java/com/photocamultra/screen/FilterStrip.kt#L98): Only the squares on screen are coloured, so the number of films doesn't matter.
  - [`see()`](../app/src/main/java/com/photocamultra/screen/FilterStrip.kt#L103): Tells which filters are visible, so only those get a live picture.
  - [`turn()`](../app/src/main/java/com/photocamultra/screen/FilterStrip.kt#L108): Turns the names with the phone.
- [`class EcoButton(ctx: Context) : View(ctx)`](../app/src/main/java/com/photocamultra/screen/FilterStrip.kt#L119): Small battery shown while battery saving is on; tap to turn it off.
- [`class DotButton(ctx: Context) : View(ctx)`](../app/src/main/java/com/photocamultra/screen/FilterStrip.kt#L136): Small round button at the top right in AF-C Wide: shows or hides the AF points. Crossed out while they are hidden.

## Tutorial.kt

- [`class TutorialStep(val title: String, val text: String, val targets: () -> List<View> = { emptyList() })`](../app/src/main/java/com/photocamultra/screen/Tutorial.kt#L14): One page of the tutorial; [targets] are the buttons it is about (none = just the text).
- [`class TutorialView(ctx: Context, private val steps: List<TutorialStep>, private val onEnd: () -> Unit) : FrameLayout(ctx)`](../app/src/main/java/com/photocamultra/screen/Tutorial.kt#L17): Short tour over the camera screen: the button in question stays lit, a card explains it.
  - [`button(t: String, main: Boolean, f: () -> Unit): TextView`](../app/src/main/java/com/photocamultra/screen/Tutorial.kt#L51): A button of the tour card.
  - [`go(i: Int)`](../app/src/main/java/com/photocamultra/screen/Tutorial.kt#L55): Shows step [i] and lights up its buttons.
  - [`end()`](../app/src/main/java/com/photocamultra/screen/Tutorial.kt#L64): Closes the tour.
  - [`back()`](../app/src/main/java/com/photocamultra/screen/Tutorial.kt#L66): Back key: one page back, or out of the tour on the first page.
  - [`boxOf(v: View): RectF`](../app/src/main/java/com/photocamultra/screen/Tutorial.kt#L72): Where a view sits, without its own turning (buttons turn with the phone, their place doesn't).
  - [`place()`](../app/src/main/java/com/photocamultra/screen/Tutorial.kt#L80): Lights the target and puts the card, upright for the person, on the side with more room.

## Lessons.kt

- [`object Lessons`](../app/src/main/java/com/photocamultra/screen/Lessons.kt#L16): The tutorial folder of the settings: topics → parts, each with a text and, where it helps, a drawing (GuidePic). Written for beginners: what it is, when to use it, how to do it. To add something, add a part here; the page builds itself.
  - [`class Part(val title: String, val text: String, val pic: Int = 0, val q: String, val a: String)`](../app/src/main/java/com/photocamultra/screen/Lessons.kt#L18): [q] and [a]: "Check your understanding" at the end of the part; the answer stays hidden until it is asked for.
  - [`class Topic(val name: String, val sub: String, val parts: List<Part>)`](../app/src/main/java/com/photocamultra/screen/Lessons.kt#L20): A field of the tutorial with its parts.
- [`class GuidePic(ctx: Context, private val kind: Int) : View(ctx)`](../app/src/main/java/com/photocamultra/screen/Lessons.kt#L165): Drawings of the tutorial, in a field of 320 × 140 units.
  - [`fill(c: Int)`](../app/src/main/java/com/photocamultra/screen/Lessons.kt#L172): Paint for filled shapes.
  - [`line(c: Int, w: Float = 1.5f)`](../app/src/main/java/com/photocamultra/screen/Lessons.kt#L174): Paint for lines.
  - [`Canvas.say(s: String, x: Float, y: Float, c: Int = 0xFFE0E0E0.toInt())`](../app/src/main/java/com/photocamultra/screen/Lessons.kt#L176): Text centred on a point.
  - [`grey(v: Int)`](../app/src/main/java/com/photocamultra/screen/Lessons.kt#L178): A grey of this brightness.
  - [`Canvas.scene(l: Float, tp: Float, r: Float, b: Float, k: Float = 1f, sun: Boolean = true)`](../app/src/main/java/com/photocamultra/screen/Lessons.kt#L180): Hills, sky and sun; [k] = brightness.
  - [`Canvas.frame(l: Float, tp: Float, r: Float, b: Float, c: Int = 0xFF9E9E9E.toInt(), w: Float = 1.2f)`](../app/src/main/java/com/photocamultra/screen/Lessons.kt#L187): An empty rectangle.
  - [`Canvas.arrow(x0: Float, y: Float, x1: Float)`](../app/src/main/java/com/photocamultra/screen/Lessons.kt#L189): An arrow to the right.
  - [`Canvas.speck(l: Float, tp: Float, r: Float, b: Float, n: Int, a: Int, seed: Long = 1)`](../app/src/main/java/com/photocamultra/screen/Lessons.kt#L191): Coloured noise.
  - [`Canvas.runner(x: Float, y: Float, c: Int)`](../app/src/main/java/com/photocamultra/screen/Lessons.kt#L194): A running person.

## Help.kt

- [`object Help`](../app/src/main/java/com/photocamultra/screen/Help.kt#L12): Plain explanations behind the small question marks, and the short messages when something is picked.
  - [`setting(section: String, title: String): String?`](../app/src/main/java/com/photocamultra/screen/Help.kt#L94): Explanation of a setting, looked up by its title, or by section and title when a title appears twice.
- [`withHeading(text: String): CharSequence`](../app/src/main/java/com/photocamultra/screen/Help.kt#L98): The line "Best settings" stands out as a heading.
- [`helpDialog(ctx: Context, title: String, text: String)`](../app/src/main/java/com/photocamultra/screen/Help.kt#L102): Explanation window: closes with Okay or a tap anywhere outside it.
- [`class HelpMark(ctx: Context) : Drawable()`](../app/src/main/java/com/photocamultra/screen/Help.kt#L111): Small round question mark.
- [`class DriveIcon(ctx: Context, private val d: Drive, color: Int) : Drawable()`](../app/src/main/java/com/photocamultra/screen/Help.kt#L125): Simple line picture for every drive mode.
- [`class MenuTab(ctx: Context) : View(ctx)`](../app/src/main/java/com/photocamultra/screen/Help.kt#L166): Arrow in the top middle of the button area: hides the two button rows, so the wheels get their space. A small tab above the edge.

## ShortcutTile.kt

- [`class ShortcutTile : TileService()`](../app/src/main/java/com/photocamultra/screen/ShortcutTile.kt#L10): Button in Android's quick settings (swipe down from the top) that opens the camera.

# Camera (camera/)

## CameraController.kt

- [`class ShotSpec(val expNs: Long, val iso: Int, val focusD: Float?, val tag: String)`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L36): One exposure: time in nanoseconds, ISO, and focus in dioptres (null = as it is).
- [`class ShotMeta(`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L39): Everything about a photo that is decided at the press and needed when its file is written.
- [`class CameraController(private val ctx: Context, private val prefs: Prefs, private val l: Listener)`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L66): Everything that talks to Camera2. All camera work runs on its own thread ("camera"); public functions may be called from the screen and post there. Answers come back through [Listener] on the main thread. open / createSession – camera, output streams; steps down when a phone can't run all of them together previewBuilder – live picture: exposure modes, metering, focus, "pick an exposure", RAW kept ready capture – one photo or a list, one after the other (next / shoot) pumpFast – merges and bursts: several requests queued, so exposures follow without a gap onImage / tryComplete – brings the RAW, the JPG and the result of one photo together hand / save – writes the files on other threads attach – connects a MergeSession, so its result is saved like a photo More: docs/CAPTURE.md
  - [`interface Listener`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L68): What the camera reports to the camera screen, always on the main thread.
    - [`onFaces(faces: List<android.graphics.RectF>)`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L72): Face priority: faces found (left, top, right, bottom as shares of the whole picture on screen), the one in focus first.
    - [`onRawStats(text: String, hist: IntArray)`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L79): RAW clipping / headroom of the last single shot, plus a histogram in stops below clipping.
    - [`onAfTimed(ms: Long, ok: Boolean)`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L81): Tap-to-focus finished: time from the tap, and whether it found focus.
  - [`rawStats(img: RawPx, p: DngWriter.Params)`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L99): Reads every 4th Bayer quad of the RAW frame: clipped % per colour, highlight headroom and a stops histogram.
  - [`open(wanted: Lens, texture: SurfaceTexture, fmt: Format): Boolean`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L225): Opens a lens and starts the preview on [texture]. When the camera that is open already contains the lens (Samsung's back cameras are one multi-camera), it stays open and only gets a new session, which saves most of the waiting. Otherwise the old one is closed first.
  - [`failed(msg: String)`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L304): Tells the screen that the camera can't be used.
  - [`watch(id: String)`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L307): Opens the last lens again as soon as Android says that camera [id] is free.
  - [`unwatch()`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L316): Ends [watch].
  - [`close()`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L319): Closes the camera.
  - [`closeInternal(keep: Boolean = false)`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L322): Ends session and streams; the camera too, unless [keep].
  - [`choose(sizes: Array<Size>?, aspect: Float, maxW: Int): Size`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L340): Largest size with the wanted shape that isn't wider than [maxW].
  - [`createSession(withAna: Boolean, withJpeg: Boolean = true)`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L354): Opens the capture session. Not every phone can run preview + analysis + RAW + JPEG at once (only the top hardware level guarantees four streams), so it steps down: without the analysis stream, then RAW-only without the JPEG.
  - [`builder(template: Int): CaptureRequest.Builder`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L397): An empty request for this lens; for a lens inside a multi-camera also with settings of its own.
  - [`CaptureRequest.Builder.put(key: CaptureRequest.Key<T>, v: T)`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L410): How hand-set focus is sent for a lens reached through a multi-camera: 0 = both the multi-camera's setting and the lens's own, 1 = the lens's own only, 2 = the multi-camera's only. Some phones limit one route to the lens's stated minimum distance while another reaches as close as autofocus does.
  - [`probeFocusRoutes(target: Float, done: (Int, Float) -> Unit)`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L421): Tries each focus route with focus set to [target] and reports, for the best one, how close the lens really got (by its own reading). Leaves that route selected. Returns (route, reached) on the main thread.
  - [`spotAf(ln: Lens)`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L447): In continuous mode many phones (Samsung) quietly ignore the chosen area after a moment and focus on the middle. So a point is focused with single AF runs, which do respect it, and a new run starts as soon as the picture there changes.
  - [`watchSpot()`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L451): Tells the analyzer which place to watch.
  - [`kickAf()`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L456): Starts one autofocus run on the present area.
  - [`afModeFor(ln: Lens): Int?`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L463): The autofocus mode held for a stacked series, so nothing changes between its frames.
  - [`holdFocus(ln: Lens, done: () -> Unit)`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L474): Keeps the lens where autofocus put it. The distance the camera reports in AF must not be set by hand: on some lenses it is not true (the S25 Ultra jumped to 10 m), so the autofocus itself is held. Continuous AF is locked with a trigger; single AF stays put anyway until the next trigger.
  - [`releaseFocus()`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L488): Lets autofocus run again after a series.
  - [`CaptureRequest.Builder.commonFocus(ln: Lens, overrideD: Float?)`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L496): Focus settings that live picture and photos share.
  - [`CaptureRequest.Builder.commonColor(ln: Lens)`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L509): White balance settings that live picture and photos share.
  - [`priorityFor(ln: Lens): Int`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L536): Only while the metered exposure fits between the limits of a 24–30 fps preview; otherwise normal metering is right.
  - [`instantOn(ln: Lens)`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L550): Setting: on = RAW frames run along with the preview.
  - [`dropRing()`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L554): Gives back the RAW frames kept for zero shutter lag.
  - [`instantFrame(sp: ShotSpec): Pair<Image, TotalCaptureResult>?`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L557): The newest finished frame of the running preview, when it is just what a photo taken now would be.
  - [`previewBuilder(): CaptureRequest.Builder?`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L571): The request that runs all the time: exposure as the photo will have it, focus, colour, faces, meter.
  - [`updatePreview()`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L629): Applies changed settings to the running preview. Call after changing any field.
  - [`updatePreviewInternal()`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L632): Sends the live picture request again with the current settings.
  - [`physical(r: TotalCaptureResult, pid: String): CaptureResult?`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L641): Result of the single lens behind a multi-camera.
  - [`now0()`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L647): Milliseconds now.
  - [`planned(): Triple<Long, Int, Float>`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L710): Exposure that a shot taken now would use, plus the error in stops if limits forced a compromise.
  - [`stops(a: Double, b: Double)`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L730): Difference of two exposures in stops.
  - [`toSensor(ln: Lens, vx: Float, ny: Float): Pair<Float, Float>`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L735): Place on the upright screen (0..1) → place on the sensor.
  - [`toView(ln: Lens, sx: Float, sy: Float): Pair<Float, Float>`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L743): Place on the sensor (0..1) → place on the upright screen.
  - [`facesOn(ln: Lens)`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L759): Whether face priority is in charge now.
  - [`watchFaces()`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L761): Starts or stops the app's own search to match the focus mode.
  - [`readFaces(ln: Lens, r: CaptureResult)`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L769): Takes the faces from a camera result, if this lens reports any.
  - [`useFaces(ln: Lens, f: List<android.graphics.Rect>)`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L780): Shows the faces (the main one first) and focuses on the main one.
  - [`rectAt(ln: Lens, sx: Float, sy: Float, frac: Float): MeteringRectangle`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L796): A metering or focus area around a place, [frac] of the frame wide.
  - [`aeRegions(ln: Lens): Array<MeteringRectangle>?`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L805): Areas for metering: none (matrix), a soft middle, or one spot.
  - [`areaSize()`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L812): AF-S / AF-C tap: a precise spot (small box); AF-T a larger zone that copes with movement.
  - [`defaultRegions(ln: Lens): Array<MeteringRectangle>?`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L814): AF-C with no point: a center box, or nothing (= the camera decides over the whole frame / faces).
  - [`tapFocus(nx: Float, ny: Float, trigger: Boolean = true)`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L821): Focus (and spot metering) at a point. trigger = a deliberate tap: in AF-C it fires a one-shot focus straight away, then hands back to continuous AF once locked. Tracking updates move the area silently.
  - [`clearFocusArea()`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L842): Wide area: let the camera choose (whole frame, faces first when enabled).
  - [`calibrateWb()`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L845): Daylight reference for manual white balance (camera gains + color matrix under the D55 preset).
  - [`srgbOfKelvin(k: Int): FloatArray`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L859): Colour of light with this temperature, as linear RGB.
  - [`manualGains(day: RggbChannelVector): RggbChannelVector`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L870): Red, green and blue amplification for the chosen kelvin and tint, relative to daylight.
  - [`setExposurePoint(nx: Float, ny: Float)`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L879): Separate spot-metering point (when not linked to focus).
  - [`resetFocus()`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L886): Forgets point, lock and tracking.
  - [`class Pending(val meta: ShotMeta, val spec: ShotSpec, val needRaw: Boolean, val needJpeg: Boolean)`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L901): A photo whose RAW, JPG and result haven't all arrived yet.
  - [`captureBurst(spec: ShotSpec, meta: ShotMeta, fps: Int, rawOnly: Boolean)`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L926): Shoots until cancel(), [fps] photos a second (0 = as fast as this lens can). [rawOnly] leaves the JPG out, which is faster on most phones; the gallery picture is then made from the RAW data.
  - [`capture(specs: List<ShotSpec>, meta: ShotMeta)`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L938): Takes these exposures one after the other; with a merge in [meta] the frames go there.
  - [`settleFocus(target: Float, ln: Lens, done: (Float) -> Unit)`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L979): Manual focus at [target] as reported by the camera; calls back with the correction to apply to commands.
  - [`cancel()`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L1004): Stops a series after the present frame.
  - [`finishSeq()`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L1007): A series has ended: back to the normal preview.
  - [`next()`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L1017): Takes the next exposure of a series, or waits when too many photos are still being written.
  - [`stillRequest(sp: ShotSpec, meta: ShotMeta, withJpeg: Boolean, withPreview: Boolean, withRaw: Boolean = true, minNs: Long = 0L): CaptureRequest`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L1038): Builds a still request. Merge bursts skip the JPEG after the first frame and keep the preview alive.
  - [`stillCallback(sp: ShotSpec, meta: ShotMeta, needRaw: Boolean, needJpeg: Boolean, sound: Boolean, done: () -> Unit)`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L1074): Collects the result of a photo.
  - [`shoot(sp: ShotSpec)`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L1101): Sends one still request.
  - [`depth(sp: ShotSpec)`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L1121): Frames queued ahead. Fewer when they are long, so stopping doesn't take many seconds.
  - [`pumpFast()`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L1127): Keeps several frames queued, so the sensor runs back to back without a gap between exposures. Merges take a JPG with the first frame only; bursts take it with every frame if it was asked for.
    - [`room()`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L1133): Room for one more? Merges: buffers not yet merged. Bursts: copies not yet written (JPG bursts sit in the app's own memory).
  - [`startSequence()`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L1157): Starts a series. For a merge, focus and white balance are held, so all frames match.
  - [`drain(r: ImageReader, isRaw: Boolean)`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L1174): Takes new frames from a reader. A reader lends out only a few frames at a time and throws when all are out (crash reported on 0.65): then frames nobody asked for are given back first; otherwise the new one simply waits its turn.
  - [`onImage(img: Image, isRaw: Boolean)`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L1187): A RAW or JPG has arrived: finds the photo it belongs to by its time stamp.
  - [`tryComplete(ts: Long, p: Pending)`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L1203): Saves the photo as soon as all its parts are there.
  - [`class Shot(val meta: ShotMeta, val spec: ShotSpec, val raw: RawPx?, val rawResult: TotalCaptureResult, val jpeg: ByteArray?, val burst: Boolean)`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L1214): What is needed to write a photo, no longer tied to the camera's own few buffers when it comes from a burst.
  - [`bytesOf(img: Image): ByteArray`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L1217): The JPEG bytes of a camera image.
  - [`hand(p: Pending)`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L1220): Passes a complete photo on to be written.
  - [`saveRoom(p: RawPx)`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L1253): Gives the frame back to the pool after saving.
  - [`store(name: String, mime: String, len: Int, put: (java.io.OutputStream) -> Unit): String`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L1262): Writes a file and remembers its size, for the count of photos left.
  - [`gpsOf(meta: ShotMeta): DoubleArray?`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L1269): Latitude, longitude and height for the file, if geotagging is on.
  - [`cropInfo(meta: ShotMeta): Pair<Boolean, Float>`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L1272): Whether this photo is cropped, and to which shape.
  - [`xmpOf(meta: ShotMeta, w: Int, h: Int): String?`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L1281): Lightroom settings for the file: crop and look, both changeable there. The sensor picture itself stays whole.
  - [`writeDng(base: String, f: DngWriter.File)`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L1288): Writes a finished DNG; returns its address.
  - [`coloured(j: ByteArray, meta: ShotMeta): ByteArray`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L1291): The photo's look or LUT baked into a JPEG.
  - [`entryOf(meta: ShotMeta, jpg: String?, dng: String?, base: String, info: String, prev: String?, original: ByteArray?): GalleryEntry`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L1299): The gallery entry of a finished photo.
  - [`save(p: Shot)`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L1307): Writes DNG and JPG of one photo.
  - [`attach(ms: MergeSession, meta: ShotMeta, label: String, onProgress: (Int, Int) -> Unit)`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L1361): Hooks a merge session up so its result is written like any other shot.
  - [`post(r: () -> Unit)`](../app/src/main/java/com/photocamultra/camera/CameraController.kt#L1395): Runs something on the main thread.

## Lenses.kt

- [`class Lens(val openId: String, val physicalId: String?, val chars: CameraCharacteristics, val listed: Boolean)`](../app/src/main/java/com/photocamultra/camera/Lenses.kt#L18): One real lens as the phone describes it, with the limits the app needs. physicalId is set when it is reached through a multi-camera.
  - [`maxFps(raw: Boolean, jpeg: Boolean): Double`](../app/src/main/java/com/photocamultra/camera/Lenses.kt#L63): Most photos per second the camera promises for a file format: shortest frame time plus the pause after each photo.
  - [`distLabel(d: Float, compact: Boolean = false): String`](../app/src/main/java/com/photocamultra/camera/Lenses.kt#L90): Focus distance for display: metres when the lens reports real distances, otherwise position between ∞ and closest.
  - [`describe(): String`](../app/src/main/java/com/photocamultra/camera/Lenses.kt#L114): One line about this lens for the capability report.
- [`object Lenses`](../app/src/main/java/com/photocamultra/camera/Lenses.kt#L124): Finds the lenses of a phone: every camera, and the single lenses behind multi-cameras.
  - [`enumerate(m: CameraManager, cache: android.content.SharedPreferences? = null): List<Lens>`](../app/src/main/java/com/photocamultra/camera/Lenses.kt#L126): [cache] remembers which hidden camera numbers exist, so later starts skip asking for all 64.
  - [`nameLenses(ls: List<Lens>)`](../app/src/main/java/com/photocamultra/camera/Lenses.kt#L177): Names lenses by focal length (Ultrawide, Wide, Tele …).
  - [`hwLevel(v: Int?)`](../app/src/main/java/com/photocamultra/camera/Lenses.kt#L192): Name of Android's hardware level.
  - [`capName(c: Int)`](../app/src/main/java/com/photocamultra/camera/Lenses.kt#L203): Name of a camera capability.
  - [`cfa(v: Int?)`](../app/src/main/java/com/photocamultra/camera/Lenses.kt#L214): Name of the Bayer pattern.
  - [`dualGain(c: CameraCharacteristics, bits: Int): String`](../app/src/main/java/com/photocamultra/camera/Lenses.kt#L220): Dual gain (Samsung: Smart-ISO Pro, also DCG): the sensor reads every pixel with two gains and joins them to 12 bits or more. Apps can't switch it on with the standard camera interface; it shows only in RAW values above 10 bits.
  - [`report(m: CameraManager): String`](../app/src/main/java/com/photocamultra/camera/Lenses.kt#L226): The capability report: what the phone lets apps do, per lens.
- [`fmtShutter(ns: Long): String`](../app/src/main/java/com/photocamultra/camera/Lenses.kt#L300): Nanoseconds as 1/250 or 2 s.

## Frames.kt

- [`class RawPx(val w: Int, val h: Int, val stride: Int, val buf: ByteBuffer, private val release: () -> Unit)`](../app/src/main/java/com/photocamultra/camera/Frames.kt#L9): RAW pixels in some memory: a camera Image, or a copy of one. [free] gives the memory back; call it exactly once.
  - [`free()`](../app/src/main/java/com/photocamultra/camera/Frames.kt#L11): Memory goes back to the pool.
- [`class FramePool(@Volatile var max: Int)`](../app/src/main/java/com/photocamultra/camera/Frames.kt#L19): Frame buffers in shared memory: outside the app's own (Java) heap, which is limited to a few hundred MB, and reused from frame to frame. Used by merges and by bursts, which shoot faster than files can be written.
  - [`class Slot(val mem: android.os.SharedMemory?, val buf: ByteBuffer)`](../app/src/main/java/com/photocamultra/camera/Frames.kt#L21): One piece of shared memory for a frame.
  - [`poll(need: Int): Slot?`](../app/src/main/java/com/photocamultra/camera/Frames.kt#L28): A buffer for [need] bytes, or null when none can be had right now.
  - [`give(s: Slot)`](../app/src/main/java/com/photocamultra/camera/Frames.kt#L37): Hands a slot back for the next frame.
  - [`close()`](../app/src/main/java/com/photocamultra/camera/Frames.kt#L39): Gives everything back.
    - [`copy(p: RawPx, dst: ByteBuffer)`](../app/src/main/java/com/photocamultra/camera/Frames.kt#L44): Copies a frame without gaps between its rows.
    - [`budget(ctx: android.content.Context, frameBytes: Long): Int`](../app/src/main/java/com/photocamultra/camera/Frames.kt#L52): How many frames of this size may wait in memory: 40 % of what is free now, at most 3 GB.

## Analyzer.kt

- [`class Analyzer`](../app/src/main/java/com/photocamultra/camera/Analyzer.kt#L9): Turns the small YUV preview stream into zebra / false color / peaking overlays, a histogram and a meter.
  - [`startTrack(nx: Float, ny: Float)`](../app/src/main/java/com/photocamultra/camera/Analyzer.kt#L32): Starts following the subject at this place (0..1, sensor direction).
  - [`trackFrame(y: ByteArray, w: Int, h: Int)`](../app/src/main/java/com/photocamultra/camera/Analyzer.kt#L35): For tests: run the tracker on a plain luminance frame.
  - [`stopTrack()`](../app/src/main/java/com/photocamultra/camera/Analyzer.kt#L37): Stops following.
  - [`track(w: Int, h: Int, rs: Int, ps: Int)`](../app/src/main/java/com/photocamultra/camera/Analyzer.kt#L40): Follows the subject of AF-T in this frame.
  - [`class SpotWatch`](../app/src/main/java/com/photocamultra/camera/Analyzer.kt#L84): Watches the picture around the AF point; asks for a new focus run when it really changed and has come to rest.
    - [`mark()`](../app/src/main/java/com/photocamultra/camera/Analyzer.kt#L91): Focus has just been found: this is how it should look.
  - [`mid(i: Int)`](../app/src/main/java/com/photocamultra/camera/Analyzer.kt#L116): 1 in the middle of the grid, less towards the edges.
  - [`dots(w: Int, h: Int, rs: Int, ps: Int)`](../app/src/main/java/com/photocamultra/camera/Analyzer.kt#L121): A 13 × 9 grid like the AF points of a camera. In each place: the steepest edge against the contrast there. A sharp edge climbs within a pixel or two, a blurred one slowly. Places without detail say nothing and stay dark, as in a real camera.
  - [`sample(img: Image, rot: Int, ow: Int, oh: Int, sw: Float, sh: Float): IntArray`](../app/src/main/java/com/photocamultra/camera/Analyzer.kt#L172): [ow]×[oh] upright pixels covering [sw]×[sh] sensor pixels around the middle of the frame.
  - [`thumb(img: Image, rot: Int)`](../app/src/main/java/com/photocamultra/camera/Analyzer.kt#L192): Small square picture for the filter strip.
  - [`map(img: Image, rot: Int)`](../app/src/main/java/com/photocamultra/camera/Analyzer.kt#L197): Small picture of the whole view for the focus zoom.
  - [`process(img: Image, rotation: Int)`](../app/src/main/java/com/photocamultra/camera/Analyzer.kt#L204): Works through one analysis frame. The parts run at their own pace: AF points on every frame, meter and histogram less often.

## Scopes.kt

- [`class Scope(val label: String, val short: String, val hint: String)`](../app/src/main/java/com/photocamultra/camera/Scopes.kt#L17): What the Hist button shows in the corner of the picture.
- [`class ScopePic(val kind: Scope, val w: Int, val h: Int, val px: IntArray?, val bars: Array<FloatArray>?)`](../app/src/main/java/com/photocamultra/camera/Scopes.kt#L25): One finished reading: [bars] for the histogram (red, green, blue, brightness), otherwise a small picture.
- [`object Scopes`](../app/src/main/java/com/photocamultra/camera/Scopes.kt#L28): Works the scopes out from a small upright picture. Plain arithmetic, so it also runs in the tests on a computer.
  - [`lum(p: Int)`](../app/src/main/java/com/photocamultra/camera/Scopes.kt#L30): Brightness of a colour, as video measures it (Rec. 709).
  - [`of(kind: Scope, px: IntArray, w: Int, h: Int, fine: Boolean = false): ScopePic`](../app/src/main/java/com/photocamultra/camera/Scopes.kt#L33): Computes a scope from a small upright sample of the live picture. [fine] = twice the detail in both directions, for a sample twice as large.
  - [`place(p: Int, s: Int): Pair<Int, Int>`](../app/src/main/java/com/photocamultra/camera/Scopes.kt#L60): Place of a colour on a vectorscope [s] pixels wide: blue to the right, red upwards (Rec. 709).
  - [`trace(px: IntArray, w: Int, h: Int, o: IntArray, W: Int, x0: Int, cols: Int, H: Int, colour: Int, value: (Int) -> Int)`](../app/src/main/java/com/photocamultra/camera/Scopes.kt#L65): One waveform: every column of the picture becomes a column of dots, as high as they are bright and as clear as they are frequent.
- [`class ScopePaint(ctx: Context)`](../app/src/main/java/com/photocamultra/camera/Scopes.kt#L74): Draws a [ScopePic] in the corner of the picture.
  - [`width(k: Scope)`](../app/src/main/java/com/photocamultra/camera/Scopes.kt#L87): Width of this scope on the screen.
  - [`height(k: Scope)`](../app/src/main/java/com/photocamultra/camera/Scopes.kt#L89): Height of this scope on the screen.
  - [`draw(c: Canvas, s: ScopePic, x: Float, y: Float)`](../app/src/main/java/com/photocamultra/camera/Scopes.kt#L92): Draws a computed scope with its scale.

## Tracker.kt

- [`class Tracker`](../app/src/main/java/com/photocamultra/camera/Tracker.kt#L21): Subject tracker for AF-T, on the preview's luminance. - Normalised cross-correlation: unaffected by the subject getting brighter or darker. - Coarse-to-fine: a wide search on a half-size image, refined at full working size, centred where the subject is expected to be (its recent velocity), so fast movement stays inside the window. - Two templates: the first look of the subject (never changes, prevents drifting onto the background) and an adaptive one that follows slow changes in pose and light. - Size changes (walking toward / away) by testing slightly smaller and larger matches. - When lost, the whole frame is searched for the subject every frame, so it is picked up again when it reappears.
  - [`load(yb: ByteArray, w: Int, h: Int, rs: Int, ps: Int)`](../app/src/main/java/com/photocamultra/camera/Tracker.kt#L49): Builds the working images from a luminance plane (row stride rs, pixel stride ps).
  - [`start(nx: Float, ny: Float)`](../app/src/main/java/com/photocamultra/camera/Tracker.kt#L67): Start on the point (normalised 0..1).
  - [`stop()`](../app/src/main/java/com/photocamultra/camera/Tracker.kt#L76): Forgets the subject.
  - [`step(): Triple<Float, Float, Boolean>`](../app/src/main/java/com/photocamultra/camera/Tracker.kt#L79): Track one frame (after load). Returns (nx, ny, locked).
  - [`coarse(cx: Float, cy: Float, r: Int, out: ArrayList<FloatArray>, keep: Int, stride: Int = 1)`](../app/src/main/java/com/photocamultra/camera/Tracker.kt#L126): Best few positions of the half-size anchor around (cx, cy) on level 1, as level-0 coordinates.
  - [`patch(img: FloatArray, w: Int, h: Int, cx: Float, cy: Float, sc: Float, n: Int, out: FloatArray): Boolean`](../app/src/main/java/com/photocamultra/camera/Tracker.kt#L144): Zero-mean, unit-length patch of side n centred at (cx, cy), sampled with spacing sc. False if outside.
  - [`normalise(a: FloatArray)`](../app/src/main/java/com/photocamultra/camera/Tracker.kt#L160): Length 1, so brightness and contrast don't matter when patches are compared.
  - [`dot(a: FloatArray, b: FloatArray): Float`](../app/src/main/java/com/photocamultra/camera/Tracker.kt#L167): Similarity of two normalised patches, 1 = the same.

## Faces.kt

- [`class FaceFinder`](../app/src/main/java/com/photocamultra/camera/Faces.kt#L14): Finds faces in the live picture by itself (Android's built-in FaceDetector), for phones that don't tell apps where the faces are, or stop doing so while RAW is running. Detection takes some time and needs both eyes, so it runs a few times a second beside the live picture; in between, and when a head turns away, the main face is followed by its look (Tracker). All places are shares of the sensor's frame (0..1), sizes shares of its width.
  - [`class Face(val x: Float, val y: Float, val half: Float, val score: Float)`](../app/src/main/java/com/photocamultra/camera/Faces.kt#L16): [half] = half the side of the square around the face, as a share of the frame's width.
  - [`step(y: ByteArray, w: Int, h: Int, rs: Int, ps: Int, now: Long)`](../app/src/main/java/com/photocamultra/camera/Faces.kt#L32): One analysis frame: moves the main face with the tracker and starts a new detection when the last one is done.
  - [`detect(px: IntArray, bw: Int, bh: Int, r: Int, w: Int, h: Int): List<Face>`](../app/src/main/java/com/photocamultra/camera/Faces.kt#L62): Android's FaceDetector on a small upright picture; its finds in the sensor's directions.

## Sounds.kt

- [`object Sounds`](../app/src/main/java/com/photocamultra/camera/Sounds.kt#L24): Shutter sounds synthesised on the device (no recordings): an SLR-style two-curtain "ka-chunk", with the first and second curtain split for long exposures, and a quiet leaf-shutter tick.
  - [`init(ctx: Context)`](../app/src/main/java/com/photocamultra/camera/Sounds.kt#L35): Makes the sound files once and loads them.
  - [`shutter(style: Int, expNs: Long)`](../app/src/main/java/com/photocamultra/camera/Sounds.kt#L60): Settings → Sound on/off (the chosen sound style is kept).
  - [`clack(gain: Double, seed: Int): FloatArray`](../app/src/main/java/com/photocamultra/camera/Sounds.kt#L79): A short noise burst: the shutter blades.
  - [`thunk(gain: Double, f: Double): FloatArray`](../app/src/main/java/com/photocamultra/camera/Sounds.kt#L99): A low, dying tone: the mirror.
  - [`tick(): FloatArray`](../app/src/main/java/com/photocamultra/camera/Sounds.kt#L106): Tick of the self-timer.
  - [`mix(vararg parts: Pair<Double, FloatArray>): FloatArray`](../app/src/main/java/com/photocamultra/camera/Sounds.kt#L114): Adds sounds together at different strengths.
  - [`wav(f: File, s: FloatArray)`](../app/src/main/java/com/photocamultra/camera/Sounds.kt#L124): Writes samples as a WAV file.

## Battery.kt

- [`object Battery`](../app/src/main/java/com/photocamultra/camera/Battery.kt#L14): Battery estimate for long captures. Learns this phone's real current draw while the camera runs (preview vs. shooting) and turns a planned duration into "78% → ~71%".
  - [`sample(ctx: Context, busy: Boolean)`](../app/src/main/java/com/photocamultra/camera/Battery.kt#L24): Reads level and charging state; while [busy], learns how much shooting costs.
  - [`use(sec: Double, shooting: Boolean, sleep: Boolean = false): Double`](../app/src/main/java/com/photocamultra/camera/Battery.kt#L44): Percent used over [sec]: shooting = burst+merge, otherwise preview (sleep = dark screen, lighter).
  - [`note(usedPct: Double): String`](../app/src/main/java/com/photocamultra/camera/Battery.kt#L50): "78% → ~71%", or a warning when it won't last.

# Merging (merging/)

## MergePlan.kt

- [`object MergePlan`](../app/src/main/java/com/photocamultra/merging/MergePlan.kt#L13): Clean Merge exposures. The highlight and shadow exposures are picked by eye on the preview (EV against the meter, in thirds); the merge shoots from one to the other. Shadows always stay above highlights.
  - [`highlightRange(shadow: Int): List<Int>`](../app/src/main/java/com/photocamultra/merging/MergePlan.kt#L19): Highlight exposures that can be chosen with this shadow exposure.
  - [`shadowRange(highlight: Int): List<Int>`](../app/src/main/java/com/photocamultra/merging/MergePlan.kt#L21): Shadow exposures that can be chosen with this highlight exposure.
  - [`frames(exp: Long, iso: Int, hi: Int, lo: Int, expMin: Long, expMax: Long, isoMin: Int, handheld: Boolean, frames: Int,`](../app/src/main/java/com/photocamultra/merging/MergePlan.kt#L32): (exposure ns, ISO) of every frame, the one nearest the metered exposure first (it is the reference). Steps are at most 2 EV. A frame that would be too long (hand shake, or the lens limit) is shot several times at the longest allowed time instead, which gathers the same light. [frames] 0 = as many as needed, at least 4. [isoMax] > 0 turns on "dual gain": those repeated frames use a higher ISO, up to [isoMax]. The sensor's own noise counts less at high ISO, so shadows get cleaner; highlights burn out there, but come from the darker frames. It is the same idea as a sensor reading every pixel with two gains, done with two kinds of frames.
  - [`preview(product: Double, wantNs: Double, expMin: Long, isoMin: Int, isoMax: Int): Pair<Long, Int>`](../app/src/main/java/com/photocamultra/merging/MergePlan.kt#L59): Exposure and ISO for the preview that show [product] (ns × ISO); stays at 30 fps when it can.

## Merge.kt

- [`class MergeMode(val label: String)`](../app/src/main/java/com/photocamultra/merging/Merge.kt#L12): What a series of frames becomes.
- [`class Blend(val label: String)`](../app/src/main/java/com/photocamultra/merging/Merge.kt#L21): How the frames of a multiple exposure are put together.
- [`class MergeSession(`](../app/src/main/java/com/photocamultra/merging/Merge.kt#L28): One merge from the first frame to the finished file. Frames are copied into shared memory as they arrive, then lined up and added one after the other by a [Stacker] (Stackers.kt), so memory stays small whatever the frame count. The camera side is CameraController.attach; the exposures are chosen in MainActivity.runMerge and MergePlan.
  - [`canAccept(inflight: Int)`](../app/src/main/java/com/photocamultra/merging/Merge.kt#L65): Whether another frame fits, counting those on their way.
  - [`obtain(need: Int): FramePool.Slot`](../app/src/main/java/com/photocamultra/merging/Merge.kt#L68): Memory for a frame; waits until the merge gives one back.
  - [`releaseSlots()`](../app/src/main/java/com/photocamultra/merging/Merge.kt#L78): Frees the shared memory.
  - [`add(f: RawPx, p: DngWriter.Params, jpeg: ByteArray?, expNs: Long)`](../app/src/main/java/com/photocamultra/merging/Merge.kt#L83): Copies the frame into shared memory (fast) and queues it; the caller frees the camera's own buffer right after.
  - [`addFrame(data: ShortArray, iw: Int, ih: Int, p: DngWriter.Params, jpeg: ByteArray?, expNs: Long)`](../app/src/main/java/com/photocamultra/merging/Merge.kt#L99): A frame that is already an array (tests).
  - [`enqueue(iw: Int, ih: Int, p: DngWriter.Params, jpeg: ByteArray?, expNs: Long, pixels: (Boolean) -> ShortArray)`](../app/src/main/java/com/photocamultra/merging/Merge.kt#L103): Puts a frame in line for the merge thread.
  - [`process(idx: Int, d: ShortArray, iw: Int, ih: Int, p: DngWriter.Params, jpeg: ByteArray?, expNs: Long)`](../app/src/main/java/com/photocamultra/merging/Merge.kt#L128): Merges one frame: the first decides size and method, dark frames are subtracted.
  - [`chooseFirst()`](../app/src/main/java/com/photocamultra/merging/Merge.kt#L149): Starts the merge with the sharpest of the first frames.
  - [`steady(d: ShortArray, p: DngWriter.Params, s: DoubleArray = Sharp.of(d, w, h, p))`](../app/src/main/java/com/photocamultra/merging/Merge.kt#L156): Adds a frame that counts the less, the more it is smeared by hand shake against the sharpest one.
  - [`stacker(p: DngWriter.Params)`](../app/src/main/java/com/photocamultra/merging/Merge.kt#L161): The stacker for this kind of merge, described by its first frame.
  - [`bundle(d: ShortArray)`](../app/src/main/java/com/photocamultra/merging/Merge.kt#L165): Night sky with a short longest shutter: a few frames are added up and count as one. The sky hardly moves in that time.
  - [`endBundle()`](../app/src/main/java/com/photocamultra/merging/Merge.kt#L171): Hands the bundle to the stacker. One that was cut short by stopping is scaled up, or left out when it is less than half.
  - [`limit(n: Int)`](../app/src/main/java/com/photocamultra/merging/Merge.kt#L181): Fewer frames than planned (not enough memory). Call before the first frame.
  - [`stop()`](../app/src/main/java/com/photocamultra/merging/Merge.kt#L184): Stopped early: merge whatever has been captured so far.
  - [`finish()`](../app/src/main/java/com/photocamultra/merging/Merge.kt#L194): Turns the stack into a DNG description and a row reader, and works out exposure, ISO and noise for its metadata.
  - [`renderPreview(reader: (Int, ShortArray) -> Unit, p: DngWriter.Params)`](../app/src/main/java/com/photocamultra/merging/Merge.kt#L233): JPEG-like picture of the result for galleries.
- [`object RawLook`](../app/src/main/java/com/photocamultra/merging/Merge.kt#L243): Quick picture of RAW data for the gallery and the DNG's embedded preview: quads → white balance → the camera's colour matrix → sRGB with a contrast curve, much like a RAW editor opens the file. With [shoulder], tones brighter than white are rolled off instead of cut, so merged highlights show too. Returns [w, h, argb...] in raw (unrotated) orientation.
  - [`render(reader: (Int, ShortArray) -> Unit, w: Int, h: Int, p: DngWriter.Params, ev0: Double, shoulder: Boolean): IntArray`](../app/src/main/java/com/photocamultra/merging/Merge.kt#L248): RAW to screen colours: white balance, camera matrix, contrast curve.
  - [`curve(shoulder: Boolean)`](../app/src/main/java/com/photocamultra/merging/Merge.kt#L270): Table from linear light (0..16, square root spacing) to a screen value. [shoulder]: tones above white roll off instead of being cut.
  - [`matrix(p: DngWriter.Params): DoubleArray`](../app/src/main/java/com/photocamultra/merging/Merge.kt#L276): White-balanced camera colours → linear sRGB. Grey stays grey whatever the numbers in the camera's matrices.
  - [`warmth(p: DngWriter.Params): Double`](../app/src/main/java/com/photocamultra/merging/Merge.kt#L291): Share of the second set of matrices, from the colour of the light (the DNG way: guess, look up, repeat).
  - [`mix(a: DoubleArray?, b: DoubleArray?, t: Double)`](../app/src/main/java/com/photocamultra/merging/Merge.kt#L302): Matrix between two calibration lights.
  - [`mul(a: DoubleArray, b: DoubleArray)`](../app/src/main/java/com/photocamultra/merging/Merge.kt#L304): 3×3 matrix product.
  - [`norm(m: DoubleArray)`](../app/src/main/java/com/photocamultra/merging/Merge.kt#L306): Rows scaled so that grey stays grey.
  - [`inv(m: DoubleArray): DoubleArray`](../app/src/main/java/com/photocamultra/merging/Merge.kt#L308): Inverse of a 3×3 matrix.

## Stackers.kt

- [`class MergeOpts(`](../app/src/main/java/com/photocamultra/merging/Stackers.kt#L26): Choices from Settings → Shooting modes → HDR merge (and the per-mode options).
- [`class StackInfo(val mode: MergeMode, val w: Int, val h: Int, val black: DoubleArray, val white: Double, val first: DngWriter.Params,`](../app/src/main/java/com/photocamultra/merging/Stackers.kt#L47): What every stacker needs to know about the frames.
- [`class Stacker(val i: StackInfo)`](../app/src/main/java/com/photocamultra/merging/Stackers.kt#L63): One way of putting frames together: add every frame, finish, then read the result row by row (0..1 above black).
  - [`add(n: Int, d: ShortArray, p: DngWriter.Params)`](../app/src/main/java/com/photocamultra/merging/Stackers.kt#L67): Frame [n] (0 = the reference). The array belongs to the caller and is reused, except for frame 0.
  - [`finish()`](../app/src/main/java/com/photocamultra/merging/Stackers.kt#L69): Work left after the last frame.
  - [`row(y: Int, out: FloatArray)`](../app/src/main/java/com/photocamultra/merging/Stackers.kt#L71): One row of the result as linear light: 0 = black, 1 = white. Called from several threads.
  - [`previewRow(y: Int, out: FloatArray)`](../app/src/main/java/com/photocamultra/merging/Stackers.kt#L73): Same at the frames' own size, for the quick preview.
  - [`setRef(d: ShortArray)`](../app/src/main/java/com/photocamultra/merging/Stackers.kt#L82): Remembers the first frame; the others are lined up with it.
  - [`pyr(d: ShortArray, gain: Float)`](../app/src/main/java/com/photocamultra/merging/Stackers.kt#L84): Small versions of a frame for the search at several sizes.
  - [`warpSharp(d: ShortArray, gain: Float = 1f, sub: Boolean = false): Warp`](../app/src/main/java/com/photocamultra/merging/Stackers.kt#L87): Shift for sharp results: every tile on its own.
  - [`warpRigid(d: ShortArray): Warp`](../app/src/main/java/com/photocamultra/merging/Stackers.kt#L95): Shift for modes that keep motion blur: only the camera's own movement is taken out.
  - [`quads(warp: Warp, edge: Boolean, crossinline f: (o: Int, j: Int, k: Int) -> Unit)`](../app/src/main/java/com/photocamultra/merging/Stackers.kt#L108): Runs over all quads on all cores. o = index of the quad's top-left pixel in the result, j = the matching one in the frame, or -1 outside it ([edge] = use the nearest edge pixel instead).
  - [`quadsFit(warp: Warp, crossinline f: (o: Int, j: Int, k: Int, fit: Float) -> Unit)`](../app/src/main/java/com/photocamultra/merging/Stackers.kt#L127): Like [quads], for the sharpest result: frames can only be moved by even numbers of pixels, or the colours of the sensor would mix. What is left over, up to a pixel, would blur the average, so [f] also gets how well this place fits: 1 = exactly, near 0 = a whole pixel beside it.
  - [`bl(y: Int, x: Int)`](../app/src/main/java/com/photocamultra/merging/Stackers.kt#L136): Black level of this pixel.
    - [`bytesPerPixel(m: MergeMode, stars: Boolean)`](../app/src/main/java/com/photocamultra/merging/Stackers.kt#L150): Working memory in bytes per pixel, for the "does it fit" check before shooting.
- [`class SumStacker(i: StackInfo, private val additive: Boolean) : Stacker(i)`](../app/src/main/java/com/photocamultra/merging/Stackers.kt#L155): Plain sum. Added frames get brighter like one long exposure; averaged ones keep their brightness.
- [`class ExtStacker(i: StackInfo, private val light: Boolean) : Stacker(i)`](../app/src/main/java/com/photocamultra/merging/Stackers.kt#L171): Lighten or darken: keeps the brighter or darker value of every pixel.
- [`class TrailStacker(i: StackInfo) : Stacker(i)`](../app/src/main/java/com/photocamultra/merging/Stackers.kt#L186): Light trails. - A light crossing from one frame to the next leaves half its light in each, which "brightest wins" would show as a notch. So the brightest *pair* counts: this frame + the one before − what is always there. - Where nothing moved, the average of all frames is used instead: "brightest wins" would collect the noise.
  - [`one(o: Int, s: Short)`](../app/src/main/java/com/photocamultra/merging/Stackers.kt#L199): A pair is judged one frame later, when "what is always there" is known better (a light at the very start would hide itself).
  - [`best(o: Int, lo: Int)`](../app/src/main/java/com/photocamultra/merging/Stackers.kt#L204): The frame that is sharpest here.
- [`class HdrStacker(i: StackInfo) : Stacker(i)`](../app/src/main/java/com/photocamultra/merging/Stackers.kt#L221): Frames of different exposures and ISOs brought to one brightness and averaged, each counting as much as it is clean. Burnt-out pixels don't count; where every frame is burnt out, the darkest one is kept. Pixels that differ from the reference by more than noise (movement) fade out of the average.
  - [`light(p: DngWriter.Params)`](../app/src/main/java/com/photocamultra/merging/Stackers.kt#L230): Light collected by a frame: time × ISO.
  - [`weight(nz: DoubleArray, g: Double)`](../app/src/main/java/com/photocamultra/merging/Stackers.kt#L233): 1 / noise of a dark tone (2 % grey) once brought to the reference brightness. The same for the whole frame, so nothing is favoured.
    - [`put(o: Int, j: Int, k: Int, fit: Float)`](../app/src/main/java/com/photocamultra/merging/Stackers.kt#L245): One quad of the frame joins the average; [fit] = how well it lies there.
- [`class StarStacker(i: StackInfo) : Stacker(i)`](../app/src/main/java/com/photocamultra/merging/Stackers.kt#L283): Night sky from a tripod: the sky is lined up on its stars, the ground is averaged as it stands, and the two meet at the horizon, which is found from what moved with the stars and what didn't. The brightest value at every place of the sky is left out, which removes planes and satellites. Without enough stars it is a plain average.
  - [`evidence(f: Pyr, m: Stars.Move)`](../app/src/main/java/com/photocamultra/merging/Stackers.kt#L327): For every tile: does this frame fit better turned with the stars (sky) or unmoved (ground)?
  - [`skyShare(qx: Int, qy: Int): Float`](../app/src/main/java/com/photocamultra/merging/Stackers.kt#L358): Share of sky at a place, softly between the tiles.
- [`class FocusStacker(i: StackInfo) : Stacker(i)`](../app/src/main/java/com/photocamultra/merging/Stackers.kt#L376): Focus stacking in layers of detail (Laplacian pyramid): fine hairs, medium shapes and broad areas are each taken from the frame where they are sharpest, then put back together. That avoids the hard borders of cutting out whole areas. Each of the four Bayer colours is handled as its own half-size picture, so the result is still RAW.
  - [`levels()`](../app/src/main/java/com/photocamultra/merging/Stackers.kt#L381): How many sizes the blending works with.
  - [`down(s: FloatArray, k: Int, d: FloatArray)`](../app/src/main/java/com/photocamultra/merging/Stackers.kt#L387): 5-tap blur and halve.
  - [`up(s: FloatArray, w: Int, h: Int, x: Int, y: Int): Float`](../app/src/main/java/com/photocamultra/merging/Stackers.kt#L393): Value of the smaller level at a place of the larger one.
    - [`plane(c: Int, o: FloatArray)`](../app/src/main/java/com/photocamultra/merging/Stackers.kt#L402): Colour plane c (4 = brightness) of the frame, resized and shifted onto the reference.
  - [`gsC(k: Int)`](../app/src/main/java/com/photocamultra/merging/Stackers.kt#L438): Weight of the smoothing filter.
- [`class DetailStacker(i: StackInfo) : Stacker(i)`](../app/src/main/java/com/photocamultra/merging/Stackers.kt#L451): More resolution from hand shake: every frame sees the scene a fraction of a pixel further, so together they fill in the places a single Bayer frame has to guess. All frames stay in memory (outside the app's own heap) and each pixel of the 2× picture is built from the nearby samples of its own colour in every frame.
  - [`class Fr(val px: ShortBuffer, val warp: Warp, val trust: ByteArray?)`](../app/src/main/java/com/photocamultra/merging/Stackers.kt#L453): One frame, how it is shifted, and how far each place can be trusted.
  - [`crisp(p: Pyr): Float`](../app/src/main/java/com/photocamultra/merging/Stackers.kt#L457): How much fine detail a frame shows: average brightness step between neighbouring quads. Blurred frames show less.
  - [`settle()`](../app/src/main/java/com/photocamultra/merging/Stackers.kt#L461): Takes the sharpest of the first frames as reference and joins the others.
  - [`hold(b: ShortBuffer)`](../app/src/main/java/com/photocamultra/merging/Stackers.kt#L469): The frame's own memory, kept until the result is written. Call before [add].
  - [`join(px: ShortBuffer, f: Pyr, crisp: Float)`](../app/src/main/java/com/photocamultra/merging/Stackers.kt#L477): Lines a frame up and measures where it agrees with the reference.
  - [`joined(y: Int): FloatArray`](../app/src/main/java/com/photocamultra/merging/Stackers.kt#L497): A row of the joined picture before sharpening, kept for its neighbours.
  - [`row(y: Int, out: FloatArray)`](../app/src/main/java/com/photocamultra/merging/Stackers.kt#L504): The joined picture, sharpened: joining spreads every sample over about a pixel, which softens edges. Each value is pushed away from the average of its same-coloured neighbours. Differences the size of noise are left alone, and the result stays close to the range around it, so no bright lines appear beside edges.
  - [`build(y: Int, out: FloatArray)`](../app/src/main/java/com/photocamultra/merging/Stackers.kt#L515): Collects the samples of all frames for one row of the double-size picture.

## Align.kt

- [`class Pyr(val w: Int, val h: Int)`](../app/src/main/java/com/photocamultra/merging/Align.kt#L20): Brightness pyramid. [gain] brings a frame of another exposure to the reference's brightness.
  - [`fill(d: ShortArray, blackSum: Float, gain: Float): Pyr`](../app/src/main/java/com/photocamultra/merging/Align.kt#L27): Builds the pyramid from RAW pixels.
  - [`down(src: FloatArray, sw: Int, out: FloatArray, dw: Int, dh: Int, f: Int)`](../app/src/main/java/com/photocamultra/merging/Align.kt#L36): Smaller version of a picture, averaging f × f pixels.
- [`class Warp(val nx: Int, val ny: Int, val tile: Int, val dx: FloatArray, val dy: FloatArray)`](../app/src/main/java/com/photocamultra/merging/Align.kt#L48): Shift of every place of the reference frame, in raw pixels, held on a coarse grid (one value per tile, at the tile's centre) and interpolated in between. A place (x, y) of the reference is found at (x + dx, y + dy) in the other frame.
  - [`row(qy: Int, qw: Int, ox: FloatArray, oy: FloatArray)`](../app/src/main/java/com/photocamultra/merging/Align.kt#L53): Shifts along one row of quads, into [ox], [oy].
    - [`even(v: Float): Int`](../app/src/main/java/com/photocamultra/merging/Align.kt#L68): Nearest even number: keeps red on red and blue on blue.
- [`object Align`](../app/src/main/java/com/photocamultra/merging/Align.kt#L73): Finds how a frame is shifted against the reference, from the whole frame down to small tiles.
  - [`sad(a: FloatArray, b: FloatArray, w: Int, h: Int, x0: Int, y0: Int, x1: Int, y1: Int, ox: Int, oy: Int, step: Int, cap: Float): Float`](../app/src/main/java/com/photocamultra/merging/Align.kt#L79): Mean absolute difference between a and b moved by (ox, oy). Values above [cap] (burnt out in one frame) don't count.
  - [`global(r: Pyr, f: Pyr, cap: Float = Float.MAX_VALUE): IntArray`](../app/src/main/java/com/photocamultra/merging/Align.kt#L91): Shift of the whole frame in raw pixels (even numbers). Several coarse candidates and "no shift" are refined, so repeating patterns can't lock onto the wrong period.
  - [`tiles(r: Pyr, f: Pyr, g: IntArray, cap: Float = Float.MAX_VALUE, sub: Boolean = false): Warp`](../app/src/main/java/com/photocamultra/merging/Align.kt#L112): Separate shift for every tile, starting from the whole-frame shift: follows rotation, perspective and larger moving things. Flat tiles, where nothing can be measured, take the whole-frame shift. [sub] = finer than a pixel.
  - [`textured(r: Pyr, tx: Int, ty: Int): Boolean`](../app/src/main/java/com/photocamultra/merging/Align.kt#L153): Enough detail to measure a shift: neighbouring pixels differ by clearly more than the noise.
  - [`lucasKanade(r: Pyr, f: Pyr, tx: Int, ty: Int, k: Int, ox: FloatArray, oy: FloatArray)`](../app/src/main/java/com/photocamultra/merging/Align.kt#L161): Refines one tile to a fraction of a quad from the brightness slopes (Lucas–Kanade).
  - [`rigid(t: Warp): Warp`](../app/src/main/java/com/photocamultra/merging/Align.kt#L189): The one shift + rotation + size change that explains most tiles. For modes where motion must stay blurred (ND, light trails): the camera's own movement is taken out, but nothing that moves in the picture is followed.
  - [`median(v: FloatArray): Float`](../app/src/main/java/com/photocamultra/merging/Align.kt#L211): The value in the middle.
  - [`scaleShift(r: Pyr, f: Pyr): FloatArray`](../app/src/main/java/com/photocamultra/merging/Align.kt#L214): Focus changes the picture size a little. Returns (size, shift x, shift y in quads) for focus stacking.
- [`object Sharp`](../app/src/main/java/com/photocamultra/merging/Align.kt#L245): How sharp a frame is, separately across and down: the mean square of its brightness steps, without the share that noise adds. Hand shake smears in one direction, so the two are never added up. Only for comparing frames of one series.
  - [`of(d: ShortArray, w: Int, h: Int, p: DngWriter.Params): DoubleArray`](../app/src/main/java/com/photocamultra/merging/Align.kt#L246)
    - [`q(x: Int, y: Int): Double`](../app/src/main/java/com/photocamultra/merging/Align.kt#L250): Brightness of one 2 × 2 block.
  - [`against(s: DoubleArray, best: DoubleArray): Double`](../app/src/main/java/com/photocamultra/merging/Align.kt#L259): Sharpness against the best of the series, 0..1: the worse of the two directions decides.
- [`object Stars`](../app/src/main/java/com/photocamultra/merging/Align.kt#L263): Finds stars and follows the sky's turning. Positions in quads.
  - [`class Star(val x: Float, val y: Float, val v: Float)`](../app/src/main/java/com/photocamultra/merging/Align.kt#L265): A star: place and brightness.
  - [`class Move(val a: Float = 1f, val b: Float = 0f, val tx: Float = 0f, val ty: Float = 0f)`](../app/src/main/java/com/photocamultra/merging/Align.kt#L267): Where a place of the first frame is in this one: x' = a·x − b·y + tx, y' = b·x + a·y + ty.
  - [`find(p: Pyr, max: Int = 260, least: Float = 60f): List<Star>`](../app/src/main/java/com/photocamultra/merging/Align.kt#L274): The brightest points of light, spread over the whole picture.
  - [`match(ref: List<Star>, cur: List<Star>, guess: Move, reach: Float = 14f): Move?`](../app/src/main/java/com/photocamultra/merging/Align.kt#L299): Movement from the first frame's stars to this frame's, starting near [guess]; null when too few stars agree.
  - [`sharpSeconds(eq: Float): Double`](../app/src/main/java/com/photocamultra/merging/Align.kt#L325): Roundest-star limit: seconds before stars turn into lines at this focal length (35 mm equivalent).
- [`Double.r()`](../app/src/main/java/com/photocamultra/merging/Align.kt#L329): Rounded text for the log.

## Par.kt

- [`object Par`](../app/src/main/java/com/photocamultra/merging/Par.kt#L15): Splits pixel work over all processor cores. `Par.rows(height) { from, to -> … }` runs the block for slices of rows and returns when every row is done. The calling thread works too and never waits for a helper that hasn't started, so calls may be nested or come from several threads at once without locking up. Slices must not write to the same array elements.
  - [`rows(count: Int, minRows: Int = 8, f: (Int, Int) -> Unit)`](../app/src/main/java/com/photocamultra/merging/Par.kt#L20): Splits [count] rows over all processor cores and waits until they are done. Small jobs stay on the calling thread.

# Colour (colour/)

## Looks.kt

- [`class Look(`](../app/src/main/java/com/photocamultra/colour/Looks.kt#L21): Film looks. Two kinds, used the same way everywhere: film = true – a colour table made from real film (assets/films/NAME.film), by Pat David and Juan Melara (cinema print). Source: github.com/cyangraphics/clut, licence CC BY-SA 4.0; smoothed and resized by tools/bake_films.py. Film names say which film a table imitates. otherwise – a recipe in four steps: 1 layers (richness), 2 dyes (eight colour ranges), 3 density (rich colours get darker), 4 tone curves. Grain, halation, glow and vignette come on top (FilmFx). JPEGs and the live picture use the table. DNGs get Lightroom settings with the same effect, which stay changeable: a recipe writes its own numbers, a table is measured first ([Fit]), so there it is a close match. The RAW data is never touched. Adding one: a line here, and for a table a line in tools/bake_films.py. Filter strip, settings and DNGs follow by themselves.
  - [`points(s: String)`](../app/src/main/java/com/photocamultra/colour/Looks.kt#L62): Curve text to pairs of in and out.
  - [`curve(p: List<List<Float>>): FloatArray`](../app/src/main/java/com/photocamultra/colour/Looks.kt#L65): Smooth curve through the points that never turns back (monotone cubic).
  - [`at(c: FloatArray, v: Float): Float`](../app/src/main/java/com/photocamultra/colour/Looks.kt#L73): Curve value between two entries.
  - [`apply(rgb: FloatArray)`](../app/src/main/java/com/photocamultra/colour/Looks.kt#L76): One colour through the film; values 0..1 as on screen.
  - [`load(): CubeLut`](../app/src/main/java/com/photocamultra/colour/Looks.kt#L108): Let go when memory gets tight; [table] is much smaller and stays.
  - [`readFilm(): CubeLut`](../app/src/main/java/com/photocamultra/colour/Looks.kt#L114): Format: tools/bake_films.py.
  - [`class Fit(val curves: List<List<List<Float>>>, val sat: Int, val hsl: IntArray?, val grey: IntArray?)`](../app/src/main/java/com/photocamultra/colour/Looks.kt#L129): Curves and colour ranges that come closest to the look. For a recipe they are its own numbers.
  - [`log2(v: Float)`](../app/src/main/java/com/photocamultra/colour/Looks.kt#L157): Logarithm to base 2: light in stops.
  - [`hsv(c: FloatArray): Triple<Float, Float, Float>`](../app/src/main/java/com/photocamultra/colour/Looks.kt#L159): Hue, richness and brightness of a colour.
  - [`crsAttrs(fx: FilmFx?): String`](../app/src/main/java/com/photocamultra/colour/Looks.kt#L162): XMP attributes: colour ranges, richness, grain and vignette, all editable in Lightroom.
  - [`crsElements(): String`](../app/src/main/java/com/photocamultra/colour/Looks.kt#L179): XMP elements: the three tone curves.
    - [`band(h: Float, v: IntArray, step: Int, o: Int): Float`](../app/src/main/java/com/photocamultra/colour/Looks.kt#L196): Value for a hue, blended softly between the two nearest ranges.

## FilmFx.kt

- [`class FilmFx(`](../app/src/main/java/com/photocamultra/colour/FilmFx.kt#L26): What a colour table can't do: the parts of the film look that depend on the neighbouring pixels or the place in the picture. Amounts 0..100. The live picture shows the same effects (GlPreview), dust and date only appear in the photo.
    - [`of(p: Prefs, look: Look, shot: Boolean = true): FilmFx?`](../app/src/main/java/com/photocamultra/colour/FilmFx.kt#L50): Effects for the next photo, from the chosen film and the settings; null = none.
    - [`jpeg(jpeg: ByteArray, quality: Int, lut: CubeLut?, fx: FilmFx?, tag: Int, frame: ((Int, Int) -> IntArray)?): ByteArray`](../app/src/main/java/com/photocamultra/colour/FilmFx.kt#L59): Colours (table with 33 steps, or null) and effects into a JPEG. [frame] = the part that stays after cropping.
    - [`bake(b: Bitmap, lut: CubeLut?, fx: FilmFx?, frame: IntArray? = null, tag: Int = 1)`](../app/src/main/java/com/photocamultra/colour/FilmFx.kt#L66): Into a changeable bitmap. [tag] = its EXIF orientation, for the date.
- [`class FilmPrint(private val w: Int, private val h: Int, private val lut: CubeLut?, private val fx: FilmFx?, private val f: IntArray,`](../app/src/main/java/com/photocamultra/colour/FilmFx.kt#L81): Applies colours and effects to a picture of any size, slice by slice on all cores.
  - [`colour(t: IntArray, p: Int, o: IntArray)`](../app/src/main/java/com/photocamultra/colour/FilmFx.kt#L86): Colour between the eight nearest entries of the table, so smooth skies stay smooth.
  - [`spread()`](../app/src/main/java/com/photocamultra/colour/FilmFx.kt#L99): Makes the blurred copies for halation and glow from a small version of the picture.
  - [`blur(s: FloatArray, r: Int): FloatArray`](../app/src/main/java/com/photocamultra/colour/FilmFx.kt#L112): Three box blurs ≈ a round, soft one.
  - [`small(m: FloatArray, x: Int, y: Int): Float`](../app/src/main/java/com/photocamultra/colour/FilmFx.kt#L120): Value of a small blurred copy at a place of the full picture.
  - [`run()`](../app/src/main/java/com/photocamultra/colour/FilmFx.kt#L125): The whole picture, slice by slice: colours, vignette, halation, glow, leak, grain, dust.
  - [`c8(v: Float)`](../app/src/main/java/com/photocamultra/colour/FilmFx.kt#L151): 0..1 to 0..255.
  - [`smooth(v: Float): Float`](../app/src/main/java/com/photocamultra/colour/FilmFx.kt#L153): Soft step from 0 to 1.
  - [`noise(g: FloatArray, x: Float, y: Float): Float`](../app/src/main/java/com/photocamultra/colour/FilmFx.kt#L155): Grain value between four grain points.
  - [`class Leak(r: java.util.Random)`](../app/src/main/java/com/photocamultra/colour/FilmFx.kt#L159): Warm light from one edge, with an uneven border.
  - [`dust(r: java.util.Random, amount: Float)`](../app/src/main/java/com/photocamultra/colour/FilmFx.kt#L164): Specks, hairs and fine scratches.
    - [`grainTile(): FloatArray`](../app/src/main/java/com/photocamultra/colour/FilmFx.kt#L180): 512×512 of film grain that repeats without a seam: random points, softened so they clump.

## Luts.kt

- [`class CubeLut(val name: String, val n: Int, val data: FloatArray)`](../app/src/main/java/com/photocamultra/colour/Luts.kt#L14): A 3D colour lookup table. Imported files of other kinds are turned into one (see read). Values are 0..1 RGB, red changing fastest. Applied to the live preview, JPEGs and previews; RAW data is never changed.
  - [`apply(rgb: FloatArray)`](../app/src/main/java/com/photocamultra/colour/Luts.kt#L17): Trilinear lookup; rgb in/out 0..1.
  - [`resized(max: Int): CubeLut`](../app/src/main/java/com/photocamultra/colour/Luts.kt#L34): A copy at most [max] points per side (the live preview packs the table into one texture).
    - [`read(name: String, bytes: ByteArray): CubeLut`](../app/src/main/java/com/photocamultra/colour/Luts.kt#L62): Reads a LUT of any common kind and turns it into a 3D table: 3D .cube of any size, 1D .cube (tone curves), 1D + 3D .cube, .3dl, and HaldCLUT pictures (PNG, JPG). Throws with a readable message when it isn't a LUT.
    - [`parse(name: String, text: String): CubeLut`](../app/src/main/java/com/photocamultra/colour/Luts.kt#L71): .cube text, with a 1D table, a 3D table or both (the 1D one comes first).
    - [`threeDl(name: String, text: String): CubeLut`](../app/src/main/java/com/photocamultra/colour/Luts.kt#L102): .3dl: a line of input steps, then whole numbers with blue changing fastest.
    - [`hald(name: String, bytes: ByteArray): CubeLut`](../app/src/main/java/com/photocamultra/colour/Luts.kt#L113): HaldCLUT: a square picture holding every colour in a row, as used by RawTherapee, darktable and G'MIC.
    - [`looksLog(name: String): Int?`](../app/src/main/java/com/photocamultra/colour/Luts.kt#L142): Guess from the file name; null = a normal LUT, no need to ask.
    - [`open(ctx: Context, uri: Uri): CubeLut`](../app/src/main/java/com/photocamultra/colour/Luts.kt#L153): Reads a picked file; [save] keeps it.
    - [`save(ctx: Context, l: CubeLut)`](../app/src/main/java/com/photocamultra/colour/Luts.kt#L161): Written as a plain 3D .cube, whatever it was before.

# Files (files/)

## DngWriter.kt

- [`object DngWriter`](../app/src/main/java/com/photocamultra/files/DngWriter.kt#L26): PhotoCam Ultra's DNG writer. Layout: IFD0 = small JPEG preview + whole-file tags (colour, orientation, make/model, XMP, GPS…) SubIFD = the untouched Bayer data (plain 16-bit, or losslessly packed in tiles, see LJpeg) with its levels, CFA, crop and lens-shading GainMap EXIF / GPS IFDs. The preview lets Samsung Gallery and other apps show the RAW file.
  - [`class Params(`](../app/src/main/java/com/photocamultra/files/DngWriter.kt#L28): What the file says about its pixels: levels, colour matrices, white balance, exposure, place, preview.
  - [`class File(private val parts: List<ByteArray>)`](../app/src/main/java/com/photocamultra/files/DngWriter.kt#L45): A finished file as a list of pieces, written one after the other (no second copy of a big file in memory).
  - [`class Entry(val tag: Int, val type: Int, val count: Int, var data: ByteArray)`](../app/src/main/java/com/photocamultra/files/DngWriter.kt#L52): One TIFF tag with its data.
  - [`le(n: Int)`](../app/src/main/java/com/photocamultra/files/DngWriter.kt#L55): Little-endian buffer.
  - [`shorts(vararg v: Int)`](../app/src/main/java/com/photocamultra/files/DngWriter.kt#L57): 16-bit numbers as bytes.
  - [`longs(vararg v: Long)`](../app/src/main/java/com/photocamultra/files/DngWriter.kt#L59): 32-bit numbers as bytes.
  - [`ascii(s: String)`](../app/src/main/java/com/photocamultra/files/DngWriter.kt#L61): Text as bytes, ended by zero.
  - [`rats(signed: Boolean, vararg v: Double, den: Long = 10000L)`](../app/src/main/java/com/photocamultra/files/DngWriter.kt#L63): Fractions, as TIFF stores numbers with decimals.
  - [`doubles(vararg v: Double)`](../app/src/main/java/com/photocamultra/files/DngWriter.kt#L70): 64-bit decimals as bytes.
  - [`matrix(t: ColorSpaceTransform?): DoubleArray?`](../app/src/main/java/com/photocamultra/files/DngWriter.kt#L73): Camera2 colour matrix, row by row; null when the phone left it empty.
  - [`paramsFor(w: Int, h: Int, chars: CameraCharacteristics, fallback: CameraCharacteristics?, r: CaptureResult,`](../app/src/main/java/com/photocamultra/files/DngWriter.kt#L82): Everything needed to describe a frame from this lens, except the pixels.
  - [`write(img: Image, p: Params, compress: Boolean): File`](../app/src/main/java/com/photocamultra/files/DngWriter.kt#L112): A frame straight from the camera.
  - [`write(buf: ByteBuffer, stride: Int, p: Params, compress: Boolean): File`](../app/src/main/java/com/photocamultra/files/DngWriter.kt#L114): A frame from memory; [stride] = bytes per row.
  - [`dms(v: Double): DoubleArray`](../app/src/main/java/com/photocamultra/files/DngWriter.kt#L118): Degrees, minutes, seconds.
  - [`encode(p0: Params, compress: Boolean, readRow: (Int, ShortArray) -> Unit): File`](../app/src/main/java/com/photocamultra/files/DngWriter.kt#L127): Builds the file. [readRow] gives one row of Bayer values and is called from several threads.
  - [`packTiles(w: Int, h: Int, tx: Int, ty: Int, readRow: (Int, ShortArray) -> Unit): Array<ByteArray>`](../app/src/main/java/com/photocamultra/files/DngWriter.kt#L270): Packs all tiles with LJpeg, on all cores.
  - [`resizeGainMap(m: ByteArray, w: Int, h: Int): ByteArray`](../app/src/main/java/com/photocamultra/files/DngWriter.kt#L286): The lens-shading table of a frame, made to fit a result of another size.
  - [`gainMap(r: CaptureResult, w: Int, h: Int, cfa: IntArray): ByteArray?`](../app/src/main/java/com/photocamultra/files/DngWriter.kt#L290): OpcodeList2 with one GainMap per Bayer position, from the lens shading map. Big-endian per DNG spec.

## LJpeg.kt

- [`object LJpeg`](../app/src/main/java/com/photocamultra/files/LJpeg.kt#L10): Lossless JPEG (the kind DNG uses, "compression 7"): every pixel is kept exactly, files get about 30–50 % smaller. decode() reads only what encode() writes. Two neighbouring Bayer columns are stored as two components, so each pixel is predicted from the nearest one of its own colour; the differences are Huffman coded with a table made for each tile.
  - [`encode(px: ShortArray, w: Int, h: Int): ByteArray`](../app/src/main/java/com/photocamultra/files/LJpeg.kt#L12): [px] = w×h Bayer values (w even).
  - [`decode(j: ByteArray, px: ShortArray, w: Int, h: Int)`](../app/src/main/java/com/photocamultra/files/LJpeg.kt#L43): The reverse of [encode]: one tile of [w] × [h] values into [px].
  - [`bits(d: Int)`](../app/src/main/java/com/photocamultra/files/LJpeg.kt#L59): Number of bits of a difference: 0 → 0, ±1 → 1, … −32768 → 16.
  - [`lengths(freq0: IntArray): Pair<IntArray, IntArray>`](../app/src/main/java/com/photocamultra/files/LJpeg.kt#L62): Huffman code lengths, at most 16 bits, following the JPEG standard (annex K.2). Returns (count per length, symbols by length).

## Storage.kt

- [`class Buf(size: Int) : ByteArrayOutputStream(size)`](../app/src/main/java/com/photocamultra/files/Storage.kt#L25): Files: saving to the gallery or a chosen folder, the list of photos taken with the app, crop maths, EXIF, Lightroom settings in DNGs (XMP) and small preview pictures.
  - [`data(): ByteArray`](../app/src/main/java/com/photocamultra/files/Storage.kt#L27): The bytes without copying; only the first [len] are valid.
  - [`len(): Int`](../app/src/main/java/com/photocamultra/files/Storage.kt#L29): How many bytes were written.
- [`class GalleryEntry(val time: Long, val jpg: String?, val dng: String?, val name: String, val info: String, val prev: String? = null,`](../app/src/main/java/com/photocamultra/files/Storage.kt#L33): One photo in the app's gallery: its files, and what crop, look and effects were applied.
  - [`toJson()`](../app/src/main/java/com/photocamultra/files/Storage.kt#L42): For the list file.
- [`object GalleryStore`](../app/src/main/java/com/photocamultra/files/Storage.kt#L56): The list of photos the app has taken, in a small file of its own.
  - [`file(ctx: Context)`](../app/src/main/java/com/photocamultra/files/Storage.kt#L58): Where the list is kept.
  - [`list(ctx: Context): MutableList<GalleryEntry>`](../app/src/main/java/com/photocamultra/files/Storage.kt#L62): All photos, newest first.
  - [`write(ctx: Context, l: List<GalleryEntry>)`](../app/src/main/java/com/photocamultra/files/Storage.kt#L73): Saves the whole list.
  - [`add(ctx: Context, e: GalleryEntry)`](../app/src/main/java/com/photocamultra/files/Storage.kt#L82): Puts a new photo on top.
  - [`withJpeg(ctx: Context, e: GalleryEntry, jpg: String): GalleryEntry?`](../app/src/main/java/com/photocamultra/files/Storage.kt#L84): The same photo, now with a JPG; null when it was deleted meanwhile.
  - [`remove(ctx: Context, time: Long, name: String)`](../app/src/main/java/com/photocamultra/files/Storage.kt#L89): Takes a photo out of the list. Its files stay.
- [`class Storage(private val ctx: Context, private val prefs: Prefs)`](../app/src/main/java/com/photocamultra/files/Storage.kt#L95): Writes photos to the phone's gallery (MediaStore) or a folder the user picked.
  - [`write(name: String, mime: String, put: (java.io.OutputStream) -> Unit): Uri`](../app/src/main/java/com/photocamultra/files/Storage.kt#L97): Writes bytes to the chosen folder (SAF tree) or to Pictures/&lt;folder> in the phone gallery.
- [`object Crop`](../app/src/main/java/com/photocamultra/files/Storage.kt#L125): Turns ratio and zoom into a rectangle on the sensor.
  - [`turn(x: Float, y: Float, deg: Int): Pair<Float, Float>`](../app/src/main/java/com/photocamultra/files/Storage.kt#L127): Turns an offset with the picture, clockwise.
  - [`rect(w: Int, h: Int, ratio: Float, zoom: Float = 1f, ox: Float = 0f, oy: Float = 0f): IntArray`](../app/src/main/java/com/photocamultra/files/Storage.kt#L133): Crop keeping the long side, for a long:short ratio. Returns (x, y, w, h) in the given frame. [ox], [oy] move it off the middle (share of the frame's width and height), never past the edge.
- [`cropInJpeg(w: Int, h: Int, tag: Int, ratio: Float, zoom: Float, ox: Float, oy: Float): IntArray`](../app/src/main/java/com/photocamultra/files/Storage.kt#L148): The part of a stored JPEG that the crop keeps; its pixels may be saved turned, with an orientation [tag]. [ox], [oy] as in the upright photo.
- [`jpegTag(j: ByteArray): Int`](../app/src/main/java/com/photocamultra/files/Storage.kt#L153): EXIF orientation of a JPEG, 1 = upright.
- [`object DngPatch`](../app/src/main/java/com/photocamultra/files/Storage.kt#L156): Rewrites DefaultCropOrigin/DefaultCropSize in a DNG made by DngCreator. Raw data stays untouched.
  - [`setCrop(b: ByteArray, ratio: Float, zoom: Float = 1f): Boolean`](../app/src/main/java/com/photocamultra/files/Storage.kt#L158): Writes the crop into the DNG's own tags. False when it has none.
    - [`find(ifdOff: Int, tag: Int): Int`](../app/src/main/java/com/photocamultra/files/Storage.kt#L169): If IFD0 is a thumbnail, follow the first SubIFD.
- [`temp(ctx: Context)`](../app/src/main/java/com/photocamultra/files/Storage.kt#L207): Own temporary file for every call: several photos of a burst are written at the same time.
- [`object JpegCrop`](../app/src/main/java/com/photocamultra/files/Storage.kt#L210): Cuts a JPEG to its crop and keeps the metadata.
  - [`crop(ctx: Context, jpeg: ByteArray, ratio: Float, zoom: Float, quality: Int, ox: Float = 0f, oy: Float = 0f): ByteArray`](../app/src/main/java/com/photocamultra/files/Storage.kt#L225): [ox], [oy]: where the crop sits in the upright photo (see Crop.rect).
  - [`keepExif(ctx: Context, original: ByteArray, edited: ByteArray): ByteArray`](../app/src/main/java/com/photocamultra/files/Storage.kt#L242): Copies the EXIF of [original] onto [edited] (a re-encoded version of it).
- [`object Previews`](../app/src/main/java/com/photocamultra/files/Storage.kt#L253): The camera's own JPGs, kept privately so a photo can be shown without crop and colour.
  - [`save(ctx: Context, name: String, jpeg: ByteArray): String?`](../app/src/main/java/com/photocamultra/files/Storage.kt#L255): Small upright JPEG kept inside the app so RAW-only shots can be shown in the gallery.
  - [`saveOriginal(ctx: Context, name: String, jpeg: ByteArray): String?`](../app/src/main/java/com/photocamultra/files/Storage.kt#L272): Keeps the camera's untouched JPEG beside the preview, for comparing and sharing.
  - [`delete(e: GalleryEntry)`](../app/src/main/java/com/photocamultra/files/Storage.kt#L276): Removes the private preview and original.
- [`object Thumbs`](../app/src/main/java/com/photocamultra/files/Storage.kt#L280): Small pictures for the gallery grid.
  - [`decode(ctx: Context, uri: Uri, maxSide: Int): Bitmap?`](../app/src/main/java/com/photocamultra/files/Storage.kt#L282): Reads a photo at about the size needed.
- [`object DngXmp`](../app/src/main/java/com/photocamultra/files/Storage.kt#L296): Embeds an editable Lightroom / Camera Raw crop (XMP crs:Crop*) in a DNG. The full image stays available: Lightroom opens the photo with the crop applied, and the crop tool can widen it again.
  - [`cropXmp(w: Int, h: Int, ratio: Float, zoom: Float): String`](../app/src/main/java/com/photocamultra/files/Storage.kt#L298): A crop as Lightroom settings.
  - [`build(w: Int, h: Int, ratio: Float, zoom: Float, crop: Boolean, look: Look, ox: Float = 0f, oy: Float = 0f, fx: FilmFx? = null): String`](../app/src/main/java/com/photocamultra/files/Storage.kt#L301): Lightroom settings: optional editable crop and colour look.
  - [`embed(b: ByteArray, len: Int, xmp: String): ByteArray`](../app/src/main/java/com/photocamultra/files/Storage.kt#L320): Returns a new file: original bytes + XMP data + a copy of IFD0 with tag 700 (XMP) added.
- [`object PreviewImages`](../app/src/main/java/com/photocamultra/files/Storage.kt#L349): Makes the JPEG previews that are stored inside DNGs.
  - [`upright(b: Bitmap, exifOri: Int): Bitmap`](../app/src/main/java/com/photocamultra/files/Storage.kt#L351): Turns a picture as its EXIF orientation says.
  - [`deg(exifOri: Int)`](../app/src/main/java/com/photocamultra/files/Storage.kt#L353): EXIF orientation to degrees.
  - [`rotate(b: Bitmap, d: Int): Bitmap`](../app/src/main/java/com/photocamultra/files/Storage.kt#L355): The picture turned.
  - [`forDng(cameraJpeg: ByteArray, dngOrientation: Int, maxSide: Int = SMALL): Triple<ByteArray, Int, Int>?`](../app/src/main/java/com/photocamultra/files/Storage.kt#L364): JPEG for the DNG's embedded preview, in the raw data's own (unrotated) orientation. Phone galleries show this picture and not the RAW data, so its size decides how sharp a DNG looks there. [maxSide] FULL = as large as the camera's JPEG.
  - [`make(cameraJpeg: ByteArray, dngOrientation: Int, maxSide: Int): Triple<ByteArray, Int, Int>?`](../app/src/main/java/com/photocamultra/files/Storage.kt#L368): Smaller JPEG, turned back to how the RAW data lies.
  - [`fromArgb(a: IntArray, dngOrientation: Int): Pair<Triple<ByteArray, Int, Int>, ByteArray>`](../app/src/main/java/com/photocamultra/files/Storage.kt#L385): [w, h, argb…] in raw orientation → (JPEG in raw orientation for the DNG, upright JPEG for the gallery).
- [`object JpegMeta`](../app/src/main/java/com/photocamultra/files/Storage.kt#L397): Writes artist and copyright into a JPEG (the place is written by the camera).
  - [`tag(ctx: Context, jpeg: ByteArray, artist: String, copyright: String): ByteArray`](../app/src/main/java/com/photocamultra/files/Storage.kt#L399): Adds author / copyright to a JPEG (GPS is already written by the camera).

## PhotoEdit.kt

- [`class DngEdit(private val ch: FileChannel)`](../app/src/main/java/com/photocamultra/files/PhotoEdit.kt#L23): Reads and changes the settings part of our own DNGs in place, without loading the pixels into memory.
  - [`read(off: Long, n: Int): ByteBuffer`](../app/src/main/java/com/photocamultra/files/PhotoEdit.kt#L27): Bytes from this place of the file.
  - [`entries(ifd: Int): MutableList<ByteBuffer>`](../app/src/main/java/com/photocamultra/files/PhotoEdit.kt#L38): All tags of a directory.
  - [`tag(e: ByteBuffer)`](../app/src/main/java/com/photocamultra/files/PhotoEdit.kt#L44): Number of a tag.
  - [`MutableList<ByteBuffer>.at(t: Int)`](../app/src/main/java/com/photocamultra/files/PhotoEdit.kt#L46): The tag with this number.
  - [`num(e: ByteBuffer)`](../app/src/main/java/com/photocamultra/files/PhotoEdit.kt#L48): First value of a tag.
  - [`next(ifd: Int): Int`](../app/src/main/java/com/photocamultra/files/PhotoEdit.kt#L50): Where the next directory starts.
  - [`xmp(): String?`](../app/src/main/java/com/photocamultra/files/PhotoEdit.kt#L55): The Lightroom settings in the file.
  - [`preview(): ByteArray?`](../app/src/main/java/com/photocamultra/files/PhotoEdit.kt#L58): The JPEG stored in the DNG (whole frame, in the raw data's own orientation).
  - [`cropEntry(t: Int): ByteBuffer?`](../app/src/main/java/com/photocamultra/files/PhotoEdit.kt#L63): Tag of the raw directory that holds the frame of the photo.
  - [`write(xmp: String?, preview: Triple<ByteArray, Int, Int>?, crop: DoubleArray?)`](../app/src/main/java/com/photocamultra/files/PhotoEdit.kt#L69): Writes new settings (null = none) and, when given, a new embedded preview; [crop] = fractions left, top, right, bottom that become the photo's real frame in every RAW app. The sensor data itself is never changed.
    - [`cropOf(xmp: String?): DoubleArray?`](../app/src/main/java/com/photocamultra/files/PhotoEdit.kt#L100): Crop in Lightroom settings as fractions left, top, right, bottom; null = not cropped.
- [`class PhotoEdit(private val ctx: Context, val e: GalleryEntry)`](../app/src/main/java/com/photocamultra/files/PhotoEdit.kt#L113): Crop and colour of a gallery photo: shows it without them and prepares files for sharing. All slow: call off the main thread.
  - [`embedded(): Bitmap?`](../app/src/main/java/com/photocamultra/files/PhotoEdit.kt#L125): The preview picture inside the DNG.
  - [`look(): Look?`](../app/src/main/java/com/photocamultra/files/PhotoEdit.kt#L129): The film look that was used, if any.
  - [`cube(): CubeLut?`](../app/src/main/java/com/photocamultra/files/PhotoEdit.kt#L131): The imported LUT that was used, if it is still there.
  - [`bake(b: Bitmap, cropped: Boolean)`](../app/src/main/java/com/photocamultra/files/PhotoEdit.kt#L133): Crop, colours and effects into a picture.
  - [`view(colour: Boolean, crop: Boolean): Bitmap?`](../app/src/main/java/com/photocamultra/files/PhotoEdit.kt#L136): Screen version without the colour and / or the crop; null when that can't be shown.
  - [`cookedJpeg(): ByteArray?`](../app/src/main/java/com/photocamultra/files/PhotoEdit.kt#L145): Full-size JPEG with the colour and crop applied, made from the camera's own JPEG.
  - [`whole(): ByteArray?`](../app/src/main/java/com/photocamultra/files/PhotoEdit.kt#L147): The whole frame as JPEG: the camera's own, or developed from the RAW when only a small preview exists (merged photos, RAW-only bursts).
  - [`cook(o: ByteArray): ByteArray?`](../app/src/main/java/com/photocamultra/files/PhotoEdit.kt#L153): Look, effects and crop of this photo put into the JPEG [o] of its whole frame.
  - [`files(edited: Boolean, raw: Boolean, jpeg: Boolean, dir: File): List<Uri>`](../app/src/main/java/com/photocamultra/files/PhotoEdit.kt#L163): Files to send. Already finished files are sent as they are; anything else is processed into the share folder first.
- [`class ShareProvider : ContentProvider()`](../app/src/main/java/com/photocamultra/files/PhotoEdit.kt#L198): Hands prepared files to the app the person picks in the share sheet (read-only, only while shared).
    - [`fresh(ctx: Context): File`](../app/src/main/java/com/photocamultra/files/PhotoEdit.kt#L204): A new folder for one share; files from more than an hour ago are removed.
  - [`file(u: Uri): File?`](../app/src/main/java/com/photocamultra/files/PhotoEdit.kt#L212): The private file behind a share address.

## Develop.kt

- [`class RawFile(val p: DngWriter.Params, val px: ShortArray, val shading: Array<Shading?>)`](../app/src/main/java/com/photocamultra/files/Develop.kt#L23): The pixels of one of the app's own DNGs, with everything needed to turn them into a picture.
  - [`class Shading(val rows: Int, val cols: Int, val v: FloatArray)`](../app/src/main/java/com/photocamultra/files/Develop.kt#L25): Lens shading of one Bayer position: how much brighter each part of the frame has to become.
    - [`at(u: Float, t: Float): Float`](../app/src/main/java/com/photocamultra/files/Develop.kt#L27): Between the four nearest table entries; [u], [t] = place in the frame, 0..1.
    - [`shadingOf(maps: ByteBuffer): Array<Shading?>`](../app/src/main/java/com/photocamultra/files/Develop.kt#L33): Lens shading tables from a DNG's gain maps (OpcodeList2).
    - [`of(p: DngWriter.Params, reader: (Int, ShortArray) -> Unit, lift: Double): RawFile`](../app/src/main/java/com/photocamultra/files/Develop.kt#L39): A picture that is still in memory: the result of a merge, read row by row. [lift] = stops brighter than the RAW opens.
    - [`read(ch: FileChannel): RawFile`](../app/src/main/java/com/photocamultra/files/Develop.kt#L44): Reads plain and packed files written by DngWriter. Other DNGs are refused.
- [`object Develop`](../app/src/main/java/com/photocamultra/files/Develop.kt#L82): Makes a full-size JPG from one of the app's RAW files: for bursts taken as RAW only and for merged photos, where the camera gave no JPG. Steps for every pixel: black level, lens shading, white balance → the two missing colours (Malvar, He and Cutler's 5 × 5 filters) → noise reduction, strong for colour specks and gentle for brightness, both measured against the noise the sensor should have → a little sharpening above the noise → camera colours to sRGB → contrast curve (RawLook).
  - [`render(f: RawFile): Bitmap`](../app/src/main/java/com/photocamultra/files/Develop.kt#L87): The developed picture, still lying the way the sensor sees it.
  - [`pixels(f: RawFile, half: Boolean, put: (Int, Int, IntArray) -> Unit)`](../app/src/main/java/com/photocamultra/files/Develop.kt#L95): Works through the picture in bands on all cores; [put] gets the first row, the number of rows and their colours.
  - [`jpeg(ctx: Context, dng: Uri, quality: Int): ByteArray`](../app/src/main/java/com/photocamultra/files/Develop.kt#L153): A finished JPEG of the whole frame, without look or crop, with the usual EXIF. Slow: off the main thread.
  - [`jpeg(ctx: Context, f: RawFile, quality: Int): ByteArray`](../app/src/main/java/com/photocamultra/files/Develop.kt#L157): The same for a picture in memory.
  - [`queue(ctx: Context, e: GalleryEntry, done: (GalleryEntry?, String?) -> Unit = { _, _ -> })`](../app/src/main/java/com/photocamultra/files/Develop.kt#L176): Makes the JPG of a RAW-only photo, with its look and crop, saves it next to the RAW and puts it into the gallery entry.

## TimelapseVideo.kt

- [`object TimelapseVideo`](../app/src/main/java/com/photocamultra/files/TimelapseVideo.kt#L20): Turns the photos of a timelapse into an MP4 in Movies/&lt;folder>. Slow: call off the main thread.
  - [`source(e: GalleryEntry, large: Boolean): Uri?`](../app/src/main/java/com/photocamultra/files/TimelapseVideo.kt#L22): Best picture of a timelapse photo: its JPG, or for RAW-only photos the camera's own picture kept inside the app.
  - [`make(ctx: Context, photos: List<Uri>, short: Int, fps: Int, folder: String, name: String, progress: (Int) -> Unit): Uri`](../app/src/main/java/com/photocamultra/files/TimelapseVideo.kt#L25): [short] = short side of the video (1080 or 2160). Returns the video, or throws with a reason.
  - [`src(ctx: Context, u: Uri)`](../app/src/main/java/com/photocamultra/files/TimelapseVideo.kt#L82): Decoder for one photo.
  - [`size(ctx: Context, u: Uri): Pair<Int, Int>?`](../app/src/main/java/com/photocamultra/files/TimelapseVideo.kt#L84): Width and height of a photo without reading all of it.
  - [`frame(ctx: Context, u: Uri, w: Int, h: Int): Bitmap?`](../app/src/main/java/com/photocamultra/files/TimelapseVideo.kt#L88): The photo filling w×h (the middle of it, when the shape differs).
  - [`fill(img: android.media.Image, px: IntArray, w: Int, h: Int)`](../app/src/main/java/com/photocamultra/files/TimelapseVideo.kt#L94): RGB → BT.709 video levels, into whatever layout the encoder uses.

## Cleanup.kt

- [`object Cleanup`](../app/src/main/java/com/photocamultra/files/Cleanup.kt#L21): Removes gallery entries (and their private previews) whose photos were deleted elsewhere, e.g. in Samsung Gallery. Runs when the app opens and in the background when the photo library changes.
  - [`previewDir(ctx: Context)`](../app/src/main/java/com/photocamultra/files/Cleanup.kt#L25): Folder of the private previews.
  - [`previewUsage(ctx: Context): Pair<Int, Long>`](../app/src/main/java/com/photocamultra/files/Cleanup.kt#L28): Number and size of the private previews.
  - [`clearAllPreviews(ctx: Context)`](../app/src/main/java/com/photocamultra/files/Cleanup.kt#L34): Deletes the private previews; the photos stay.
  - [`sweep(ctx: Context): Int`](../app/src/main/java/com/photocamultra/files/Cleanup.kt#L37): Deletes previews whose photos are gone or too old. Returns how many.
  - [`schedule(ctx: Context)`](../app/src/main/java/com/photocamultra/files/Cleanup.kt#L78): Ask Android to wake us when the photo library changes (re-armed after every run).
- [`class CleanupJob : JobService()`](../app/src/main/java/com/photocamultra/files/Cleanup.kt#L91): Woken by Android when the photo library changes: runs sweep, then asks to be woken again.
- [`class BootReceiver : BroadcastReceiver()`](../app/src/main/java/com/photocamultra/files/Cleanup.kt#L104): Plans the cleanup again after a restart or update.

# Settings (settings/)

## Prefs.kt

- [`class ExpMode(val label: String)`](../app/src/main/java/com/photocamultra/settings/Prefs.kt#L8): Exposure modes: who chooses shutter and ISO.
- [`class Drive(val label: String, val long: String)`](../app/src/main/java/com/photocamultra/settings/Prefs.kt#L11): Drive modes: what one press of the shutter does.
- [`class Format(val label: String, val raw: Boolean, val jpeg: Boolean)`](../app/src/main/java/com/photocamultra/settings/Prefs.kt#L20): Which files a photo becomes.
- [`class Ratio(val label: String, val long: Int, val short: Int)`](../app/src/main/java/com/photocamultra/settings/Prefs.kt#L25): Shape of the photo, long side to short side.
- [`class Guide(val label: String)`](../app/src/main/java/com/photocamultra/settings/Prefs.kt#L33): Composition guides.
- [`class Action(val label: String)`](../app/src/main/java/com/photocamultra/settings/Prefs.kt#L41): What a volume key or gesture can do.
- [`class Hotkey(val label: String, val def: Action)`](../app/src/main/java/com/photocamultra/settings/Prefs.kt#L50): Defaults: only the volume keys fire the shutter; every other gesture is off until set in Settings → Hotkeys.
- [`settingsFile(ctx: Context, name: String = "photocam", old: String = "rawlab"): SharedPreferences`](../app/src/main/java/com/photocamultra/settings/Prefs.kt#L80): The file with the settings. Up to 0.69 the app was called RAW Lab and the files had its name: the first start of a newer version copies the old file over and deletes it.
- [`class Prefs(ctx: Context)`](../app/src/main/java/com/photocamultra/settings/Prefs.kt#L94): All settings. A field here = one stored value with its default. Three lists decide what happens to it elsewhere: [shooting] (put back by the reset button), Presets.EXCLUDE (not part of a saved setup), and Help (explanation).
  - [`gi(k: String, d: Int)`](../app/src/main/java/com/photocamultra/settings/Prefs.kt#L99): Reads a number.
  - [`si(k: String, v: Int)`](../app/src/main/java/com/photocamultra/settings/Prefs.kt#L101): Stores a number.
  - [`gb(k: String, d: Boolean)`](../app/src/main/java/com/photocamultra/settings/Prefs.kt#L103): Reads on / off.
  - [`sb(k: String, v: Boolean)`](../app/src/main/java/com/photocamultra/settings/Prefs.kt#L105): Stores on / off.
  - [`gs(k: String, d: String?)`](../app/src/main/java/com/photocamultra/settings/Prefs.kt#L107): Reads text.
  - [`ss(k: String, v: String?)`](../app/src/main/java/com/photocamultra/settings/Prefs.kt#L109): Stores text.
  - [`> ge(k: String, d: E): E`](../app/src/main/java/com/photocamultra/settings/Prefs.kt#L111): Reads one of several choices by name; an unknown name gives the default.
  - [`isHidden(id: String)`](../app/src/main/java/com/photocamultra/settings/Prefs.kt#L161): Filters kept off the filter button: built-in looks by name, personal LUTs as "lut:name".
  - [`setHidden(id: String, hidden: Boolean)`](../app/src/main/java/com/photocamultra/settings/Prefs.kt#L163): Hides a filter from the strip or shows it again.
  - [`hotkey(h: Hotkey): Action`](../app/src/main/java/com/photocamultra/settings/Prefs.kt#L308): What a key or gesture does.
  - [`setHotkey(h: Hotkey, a: Action)`](../app/src/main/java/com/photocamultra/settings/Prefs.kt#L310): Gives a key or gesture an action.
  - [`shootingNow(): Map<String, Any?>`](../app/src/main/java/com/photocamultra/settings/Prefs.kt#L322): The shooting settings that differ from the defaults.
  - [`resetShooting(): Map<String, Any?>`](../app/src/main/java/com/photocamultra/settings/Prefs.kt#L327): Back to the default shooting setup (P, single, AF-C, matrix, ±0 EV, AWB…); returns what was set, for undo.
  - [`restoreShooting(old: Map<String, Any?>)`](../app/src/main/java/com/photocamultra/settings/Prefs.kt#L334): Puts shooting settings back.
  - [`stash()`](../app/src/main/java/com/photocamultra/settings/Prefs.kt#L343): Puts the own setup aside while the tour runs.
  - [`unstash()`](../app/src/main/java/com/photocamultra/settings/Prefs.kt#L346): Brings the own setup back after the tour.
  - [`resetAll()`](../app/src/main/java/com/photocamultra/settings/Prefs.kt#L350): Everything back to the first start; presets stay.

## Presets.kt

- [`object Presets`](../app/src/main/java/com/photocamultra/settings/Presets.kt#L11): Camera presets: a named snapshot of the shooting setup (mode, exposure, format, ratio, crop zoom, drive, focus, metering, white balance, aids, lens…). Where files are saved and hotkeys are not included.
  - [`store(ctx: Context)`](../app/src/main/java/com/photocamultra/settings/Presets.kt#L15): Storage of the presets.
  - [`main(ctx: Context)`](../app/src/main/java/com/photocamultra/settings/Presets.kt#L17): Storage of the current settings.
  - [`names(ctx: Context): List<String>`](../app/src/main/java/com/photocamultra/settings/Presets.kt#L20): Names in the order of the menu.
  - [`setNames(ctx: Context, l: List<String>)`](../app/src/main/java/com/photocamultra/settings/Presets.kt#L25): Saves the names in this order.
  - [`save(ctx: Context, name: String)`](../app/src/main/java/com/photocamultra/settings/Presets.kt#L28): Stores the present setup under this name.
  - [`apply(ctx: Context, name: String): Boolean`](../app/src/main/java/com/photocamultra/settings/Presets.kt#L40): Loads a setup; false when it is gone.
  - [`delete(ctx: Context, name: String)`](../app/src/main/java/com/photocamultra/settings/Presets.kt#L58): Removes a preset.
  - [`rename(ctx: Context, from: String, to: String)`](../app/src/main/java/com/photocamultra/settings/Presets.kt#L64): Gives a setup another name, in the same place.
  - [`move(ctx: Context, name: String, up: Boolean)`](../app/src/main/java/com/photocamultra/settings/Presets.kt#L71): One place up or down in the list.

## SettingsActivity.kt

- [`class SettingsActivity : Activity()`](../app/src/main/java/com/photocamultra/settings/SettingsActivity.kt#L22): Settings. groups = the folders; each is made of one or more parts, filled in content(). To add an option, put a toggle / choice / number there with a Prefs field; its question mark comes from Help.settings (same title).
  - [`onCreate(b: Bundle?)`](../app/src/main/java/com/photocamultra/settings/SettingsActivity.kt#L48): Layout: a strip of folder icons on the left and the content on the right. - No folder open: large icons beside the list of folders. - Folder open: the icons shrink into a narrow strip (about a tenth of the width) and the options take the rest. Tapping an icon changes the folder.
  - [`open(p: String?)`](../app/src/main/java/com/photocamultra/settings/SettingsActivity.kt#L98): Another folder, or null for the list of folders.
  - [`rebuild()`](../app/src/main/java/com/photocamultra/settings/SettingsActivity.kt#L110): Same folder again after a change that adds or removes options.
  - [`arrange(t: Float)`](../app/src/main/java/com/photocamultra/settings/SettingsActivity.kt#L113): Puts strip, icons and content where they belong for [t] (0 = home, 1 = folder).
  - [`bg(color: Int, radius: Float)`](../app/src/main/java/com/photocamultra/settings/SettingsActivity.kt#L140): Rounded background.
  - [`title()`](../app/src/main/java/com/photocamultra/settings/SettingsActivity.kt#L143): Heading of the page that is open.
  - [`class Group(val name: String, val sub: String, val pages: List<String>, val kind: Int, val color: Int)`](../app/src/main/java/com/photocamultra/settings/SettingsActivity.kt#L152): A folder of the main page: its name, what is inside, and the pages it is made of.
  - [`pageName(p: String)`](../app/src/main/java/com/photocamultra/settings/SettingsActivity.kt#L161): Shown name of a page.
  - [`jumpBar()`](../app/src/main/java/com/photocamultra/settings/SettingsActivity.kt#L164): Row of buttons under the title, one per heading; the one being read is lit.
    - [`sectionOf(d: Drive): String?`](../app/src/main/java/com/photocamultra/settings/SettingsActivity.kt#L191): Heading with the options of a drive mode (null = nothing to set).
  - [`folder(title: String, sub: String, onOpen: () -> Unit = { open(groups.first { it.name == title }.pages[0]) })`](../app/src/main/java/com/photocamultra/settings/SettingsActivity.kt#L198): A row on the main settings page that opens a group of settings on its own page.
  - [`versionLabel(): String`](../app/src/main/java/com/photocamultra/settings/SettingsActivity.kt#L213): "PhotoCam Ultra 0.43 · build 43", read from the installed app so it is always right.
  - [`section(t: String): View`](../app/src/main/java/com/photocamultra/settings/SettingsActivity.kt#L220): Starts a new card with a heading; it also gets a jump button.
  - [`row(title: String, sub: String? = null, right: View? = null, onClick: ((View) -> Unit)? = null): LinearLayout`](../app/src/main/java/com/photocamultra/settings/SettingsActivity.kt#L234): One row: title + optional subtitle on the left, a value or control on the right.
  - [`valueChip(): TextView`](../app/src/main/java/com/photocamultra/settings/SettingsActivity.kt#L257): Small box with the current value.
  - [`filterLists()`](../app/src/main/java/com/photocamultra/settings/SettingsActivity.kt#L264): Short version on the page: the first five; everything else is one tap away.
  - [`allFilters(done: () -> Unit)`](../app/src/main/java/com/photocamultra/settings/SettingsActivity.kt#L275): The whole list in a window that leaves a small margin; closed with the cross, a tap outside or back.
  - [`filterTable(c: LinearLayout, changed: () -> Unit)`](../app/src/main/java/com/photocamultra/settings/SettingsActivity.kt#L289): Two lists side by side: filters on the camera's filter button (left) and hidden ones (right). Tap one to move it.
  - [`refreshAll()`](../app/src/main/java/com/photocamultra/settings/SettingsActivity.kt#L338): Updates the values shown, after one of them changed another.
  - [`choice(title: String, opts: List<String>, sub: String? = null, cur: () -> Int, set: (Int) -> Unit)`](../app/src/main/java/com/photocamultra/settings/SettingsActivity.kt#L341): A setting with a list of values.
  - [`toggle(title: String, sub: String? = null, get: () -> Boolean, set: (Boolean) -> Unit)`](../app/src/main/java/com/photocamultra/settings/SettingsActivity.kt#L349): A setting that is on or off.
  - [`freeText(title: String, sub: String?, get: () -> String, set: (String) -> Unit)`](../app/src/main/java/com/photocamultra/settings/SettingsActivity.kt#L361): Free text (names, © …), no character filtering.
  - [`text(title: String, sub: String? = null, get: () -> String, set: (String) -> Unit)`](../app/src/main/java/com/photocamultra/settings/SettingsActivity.kt#L371): A setting that is typed.
  - [`number(title: String, unit: String, sub: String? = null, get: () -> Int, set: (Int) -> Unit, min: Int, max: Int, step: Int = 1)`](../app/src/main/java/com/photocamultra/settings/SettingsActivity.kt#L381): Slider dialog for small ranges, typed number for large ones.
  - [`action(title: String, sub: () -> String, onClick: (View) -> Unit)`](../app/src/main/java/com/photocamultra/settings/SettingsActivity.kt#L408): A row that opens or starts something.
  - [`dialog(title: String, content: View, ok: () -> Unit)`](../app/src/main/java/com/photocamultra/settings/SettingsActivity.kt#L416): Window with own content and OK.
  - [`build()`](../app/src/main/java/com/photocamultra/settings/SettingsActivity.kt#L421): Fills the page: folders, one folder, or the tutorial.
  - [`showTopic(i: Int)`](../app/src/main/java/com/photocamultra/settings/SettingsActivity.kt#L441): Opens topic [i], or the list with -1.
  - [`guideHome()`](../app/src/main/java/com/photocamultra/settings/SettingsActivity.kt#L444): The tutorial's list of topics.
  - [`guideTopic(tp: Lessons.Topic)`](../app/src/main/java/com/photocamultra/settings/SettingsActivity.kt#L454): One topic with all its parts.
  - [`check(c: LinearLayout, q: Lessons.Part)`](../app/src/main/java/com/photocamultra/settings/SettingsActivity.kt#L468): "Check your understanding": a tap opens the question, a second one shows the answer.
  - [`askTour()`](../app/src/main/java/com/photocamultra/settings/SettingsActivity.kt#L486): Asks before starting the tour, because it changes the camera screen for a moment.
  - [`tour()`](../app/src/main/java/com/photocamultra/settings/SettingsActivity.kt#L488): Starts the tour over the camera screen.
  - [`home()`](../app/src/main/java/com/photocamultra/settings/SettingsActivity.kt#L492): The list of folders.
  - [`currentLens(): Lens?`](../app/src/main/java/com/photocamultra/settings/SettingsActivity.kt#L501): The lens used last on the camera screen.
  - [`content(part: String)`](../app/src/main/java/com/photocamultra/settings/SettingsActivity.kt#L506): All settings of one part. New settings go here.
    - [`evText(t: Int)`](../app/src/main/java/com/photocamultra/settings/SettingsActivity.kt#L659): Highlights stay darker than shadows, whichever is changed.

## FolderIcon.kt

- [`class FolderIcon(ctx: Context, private val kind: Int, private val color: Int) : View(ctx)`](../app/src/main/java/com/photocamultra/settings/FolderIcon.kt#L14): Icon of a settings folder. Plain beside its card; in the strip the open folder's icon sits on its own colour.

# Other screens (pages/)

## GalleryActivity.kt

- [`class GalleryFilter(val label: String, private val test: (GalleryEntry) -> Boolean)`](../app/src/main/java/com/photocamultra/pages/GalleryActivity.kt#L30): What the gallery grid shows.
  - [`pick(l: List<GalleryEntry>)`](../app/src/main/java/com/photocamultra/pages/GalleryActivity.kt#L34): The photos this filter shows.
- [`class GalleryActivity : Activity()`](../app/src/main/java/com/photocamultra/pages/GalleryActivity.kt#L39): Grid of the photos taken with the app: filter by kind, hold to select one, keep holding and drag to select many.
  - [`chosen()`](../app/src/main/java/com/photocamultra/pages/GalleryActivity.kt#L105): The selected photos.
  - [`toggle(pos: Int)`](../app/src/main/java/com/photocamultra/pages/GalleryActivity.kt#L107): Selects or deselects a photo.
  - [`startSweep(pos: Int)`](../app/src/main/java/com/photocamultra/pages/GalleryActivity.kt#L115): The photo that was held is the start; whatever happened to it happens to all others the finger passes.
  - [`sweepTouch(e: MotionEvent): Boolean`](../app/src/main/java/com/photocamultra/pages/GalleryActivity.kt#L118): Follows the finger; near the upper or lower edge the grid moves along.
  - [`edgeSpeed(): Int`](../app/src/main/java/com/photocamultra/pages/GalleryActivity.kt#L127): Pixels per step the grid moves while the finger is near an edge, faster the nearer it is.
  - [`sweepAt()`](../app/src/main/java/com/photocamultra/pages/GalleryActivity.kt#L130): Selects everything between the first photo and the one under the finger. Going back takes photos away again.
  - [`endSelect()`](../app/src/main/java/com/photocamultra/pages/GalleryActivity.kt#L139): Nothing selected any more.
  - [`selectionChanged()`](../app/src/main/java/com/photocamultra/pages/GalleryActivity.kt#L142): Updates title, buttons and marks after selecting.
  - [`reload()`](../app/src/main/java/com/photocamultra/pages/GalleryActivity.kt#L161): Reads the list again and fills the grid and the filter buttons.
- [`class ViewerActivity : Activity()`](../app/src/main/java/com/photocamultra/pages/GalleryActivity.kt#L213): One photo on the whole screen: swipe, zoom, compare, share, delete.
  - [`prepareEdit(e: GalleryEntry)`](../app/src/main/java/com/photocamultra/pages/GalleryActivity.kt#L275): Reads what crop and colour belong to the photo, in the background.
  - [`variant(at: Int, ed: PhotoEdit, colour: Boolean, crop: Boolean)`](../app/src/main/java/com/photocamultra/pages/GalleryActivity.kt#L287): Worker thread: makes one version and shows it if it is being held for.
  - [`compare(request: Boolean = true)`](../app/src/main/java/com/photocamultra/pages/GalleryActivity.kt#L293): Shows the original while the photo is held.
  - [`shareDialog()`](../app/src/main/java/com/photocamultra/pages/GalleryActivity.kt#L306): Share window for the photo on screen.
  - [`show(i: Int)`](../app/src/main/java/com/photocamultra/pages/GalleryActivity.kt#L309): Shows photo number [i].
  - [`side(i: Int): Bitmap?`](../app/src/main/java/com/photocamultra/pages/GalleryActivity.kt#L335): Photo number [i] as far as it is loaded.
  - [`confirmDelete()`](../app/src/main/java/com/photocamultra/pages/GalleryActivity.kt#L338): Asks first, then deletes files and list entries.
- [`object PhotoActions`](../app/src/main/java/com/photocamultra/pages/GalleryActivity.kt#L351): Sharing and deleting, for one photo or many.
  - [`share(a: Activity, list: List<GalleryEntry>)`](../app/src/main/java/com/photocamultra/pages/GalleryActivity.kt#L356): Which version (with crop + colour, or the original) and which file type to send.
  - [`dialog(a: Activity, eds: List<PhotoEdit>)`](../app/src/main/java/com/photocamultra/pages/GalleryActivity.kt#L366): Asks for version and file type, then prepares the files.
  - [`prepare(a: Activity, eds: List<PhotoEdit>, edited: Boolean, raw: Boolean)`](../app/src/main/java/com/photocamultra/pages/GalleryActivity.kt#L400): Makes the files to share, with or without crop and colours.
  - [`makeJpg(a: Activity, list: List<GalleryEntry>, each: (GalleryEntry) -> Unit)`](../app/src/main/java/com/photocamultra/pages/GalleryActivity.kt#L419): Develops JPGs from photos that only have a RAW file. [each] gets every finished entry.
  - [`lightroom(a: Activity, list: List<GalleryEntry>)`](../app/src/main/java/com/photocamultra/pages/GalleryActivity.kt#L432): Sends photos to Lightroom.
  - [`send(a: Activity, uris: List<Uri>, pkg: String?, mime: String)`](../app/src/main/java/com/photocamultra/pages/GalleryActivity.kt#L440): Opens Android's share window, or one app directly.
  - [`confirmDelete(a: Activity, list: List<GalleryEntry>, done: (List<GalleryEntry>) -> Unit)`](../app/src/main/java/com/photocamultra/pages/GalleryActivity.kt#L459): Asks first, then deletes.
  - [`delete(a: Activity, list: List<GalleryEntry>, done: (List<GalleryEntry>) -> Unit)`](../app/src/main/java/com/photocamultra/pages/GalleryActivity.kt#L467): Deletes in the background; asks Android for files that belong to an earlier installation.
  - [`onResult(a: Activity, req: Int, res: Int)`](../app/src/main/java/com/photocamultra/pages/GalleryActivity.kt#L492): Answer of Android's delete question.
  - [`forget(a: Activity, e: GalleryEntry)`](../app/src/main/java/com/photocamultra/pages/GalleryActivity.kt#L498): Takes a photo out of the list and removes its preview.
  - [`openPhoneGallery(a: Activity, newest: GalleryEntry?)`](../app/src/main/java/com/photocamultra/pages/GalleryActivity.kt#L503): Opens the app's album in the phone's gallery; if that isn't possible the newest photo there, or just the gallery.
- [`class ReportActivity : Activity()`](../app/src/main/java/com/photocamultra/pages/GalleryActivity.kt#L522): Shows and shares the capability report.

## SelfTestActivity.kt

- [`class SelfTestActivity : Activity(), CameraController.Listener`](../app/src/main/java/com/photocamultra/pages/SelfTestActivity.kt#L30): On-device self-test: opens every lens, shoots RAW+JPG, runs merges, measures shutter lag, burst speed, merge time and memory, and checks every file it produces. Files go to memory only, never to the gallery.
  - [`line(s: String)`](../app/src/main/java/com/photocamultra/pages/SelfTestActivity.kt#L90): Adds a line to the report.
  - [`result(name: String, ok: Boolean, detail: String)`](../app/src/main/java/com/photocamultra/pages/SelfTestActivity.kt#L96): Adds passed or failed to the report.
  - [`waitFor(ms: Long, cond: () -> Boolean): Boolean`](../app/src/main/java/com/photocamultra/pages/SelfTestActivity.kt#L102): Waits until [cond] is true, at most [ms] milliseconds.
  - [`start()`](../app/src/main/java/com/photocamultra/pages/SelfTestActivity.kt#L110): Runs all tests one after the other.
  - [`meta(ln: Lens, ms: MergeSession? = null)`](../app/src/main/java/com/photocamultra/pages/SelfTestActivity.kt#L126): Settings for a test photo.
  - [`runTests()`](../app/src/main/java/com/photocamultra/pages/SelfTestActivity.kt#L130): Goes through all lenses: single photos, long exposure, merges, files, speed and memory.
  - [`openLens(ln: Lens, quiet: Boolean = false): Boolean`](../app/src/main/java/com/photocamultra/pages/SelfTestActivity.kt#L174): Opens a lens and waits for its picture.
  - [`resetShot()`](../app/src/main/java/com/photocamultra/pages/SelfTestActivity.kt#L188): Forgets the last test photo.
  - [`singleShot(ln: Lens)`](../app/src/main/java/com/photocamultra/pages/SelfTestActivity.kt#L191): Takes a photo and checks its RAW, JPG and metadata.
  - [`mergeTest(ln: Lens, mode: MergeMode, n: Int)`](../app/src/main/java/com/photocamultra/pages/SelfTestActivity.kt#L213): Merges a few frames and checks the result.
  - [`longExposure(ln: Lens)`](../app/src/main/java/com/photocamultra/pages/SelfTestActivity.kt#L238): Compares the exposure the phone delivers with the one asked for.
  - [`stackedLong(ln: Lens, total: Long)`](../app/src/main/java/com/photocamultra/pages/SelfTestActivity.kt#L257): Exposure longer than the lens allows, built by adding frames.
  - [`class Tiff(val b: ByteArray)`](../app/src/main/java/com/photocamultra/pages/SelfTestActivity.kt#L282): A small reader for TIFF tags, independent of DngWriter.
    - [`ifd(off: Int): Map<Int, Triple<Int, Long, Long>>`](../app/src/main/java/com/photocamultra/pages/SelfTestActivity.kt#L287): tag → (type, count, value-or-offset)
  - [`exifExposure(b: ByteArray): Double?`](../app/src/main/java/com/photocamultra/pages/SelfTestActivity.kt#L298): Shutter time written in a JPEG.
  - [`checkDng(name: String, b: ByteArray, expect16: Boolean)`](../app/src/main/java/com/photocamultra/pages/SelfTestActivity.kt#L306): Reads a DNG back and checks its structure and values.

## Crash.kt

- [`object Crash`](../app/src/main/java/com/photocamultra/pages/Crash.kt#L21): Errors: a report is written and shown at once (CrashActivity runs in its own small process, so it works even when the app itself is gone). An error on a background thread doesn't end the app: the camera pauses behind the report and starts again when the report is closed. Only an error on the screen's own thread has to restart the app.
  - [`file(ctx: Context)`](../app/src/main/java/com/photocamultra/pages/Crash.kt#L25): The newest report.
  - [`outOfMemory(e: Throwable?)`](../app/src/main/java/com/photocamultra/pages/Crash.kt#L32): Whether [e], or what caused it, is a full memory.
  - [`memory()`](../app/src/main/java/com/photocamultra/pages/Crash.kt#L34): How full the app's memory is, for the report.
  - [`install(ctx: Context)`](../app/src/main/java/com/photocamultra/pages/Crash.kt#L37): Catches errors on every thread from now on.
  - [`dir(ctx: Context)`](../app/src/main/java/com/photocamultra/pages/Crash.kt#L47): Folder of all reports.
  - [`history(ctx: Context): List<File>`](../app/src/main/java/com/photocamultra/pages/Crash.kt#L49): Newest first. The file name is the time in milliseconds.
  - [`keep(ctx: Context, text: String)`](../app/src/main/java/com/photocamultra/pages/Crash.kt#L51): Adds a report to the log and drops the oldest beyond 50.
  - [`note(what: String, e: Throwable)`](../app/src/main/java/com/photocamultra/pages/Crash.kt#L53): A problem the app has dealt with itself (a photo that couldn't be saved …): only written to the log.
  - [`report(t: Thread, e: Throwable): Boolean`](../app/src/main/java/com/photocamultra/pages/Crash.kt#L61): Writes the report and opens it. False when errors come too fast to go on.
  - [`thread(name: String): android.os.HandlerThread`](../app/src/main/java/com/photocamultra/pages/Crash.kt#L77): A thread with a message queue that goes on after an error in one of its messages.
  - [`class Handler(val prev: Thread.UncaughtExceptionHandler?) : Thread.UncaughtExceptionHandler`](../app/src/main/java/com/photocamultra/pages/Crash.kt#L84): Takes over when a thread dies: writes the report, then shows it from a process of its own.
- [`class CrashActivity : Activity()`](../app/src/main/java/com/photocamultra/pages/Crash.kt#L94): Shows the error with buttons to go back, copy and share.
  - [`back()`](../app/src/main/java/com/photocamultra/pages/Crash.kt#L119): Returns to the camera.
- [`class ErrorLogActivity : Activity()`](../app/src/main/java/com/photocamultra/pages/Crash.kt#L125): All error reports so far; tap one to read, share or delete it.
  - [`name(f: File)`](../app/src/main/java/com/photocamultra/pages/Crash.kt#L129): Date and time of a report.
  - [`text(t: String, size: Float, color: Int)`](../app/src/main/java/com/photocamultra/pages/Crash.kt#L131): A text for this screen.
  - [`card()`](../app/src/main/java/com/photocamultra/pages/Crash.kt#L133): A box for this screen.
  - [`button(t: String, f: () -> Unit)`](../app/src/main/java/com/photocamultra/pages/Crash.kt#L135): A button for this screen.
  - [`share(t: String)`](../app/src/main/java/com/photocamultra/pages/Crash.kt#L137): Sends the report.
  - [`show()`](../app/src/main/java/com/photocamultra/pages/Crash.kt#L140): Fills the list.
