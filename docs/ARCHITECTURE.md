# How the app is put together

All code is in [`app/src/main/java/com/photocamultra`](../app/src/main/java/com/photocamultra), sorted into folders by topic. All files share one package, so nothing
has to be imported between them.

    MainActivity ──ShotSpec, ShotMeta──▶ CameraController ──frames──▶ MergeSession ─▶ Stacker
      (what to shoot)                     (how to shoot)                     │
         ▲        ▲                          │      ▲                         │ result
         │        └──── Listener ────────────┘      └─────── attach ◀─────────┘
       Prefs ◀── SettingsActivity                   │
                                                    ▼
                              DngWriter / FilmFx / JpegCrop ─▶ Storage ─▶ GalleryStore

## Files

| Folder | What is in it | Files |
|---|---|---|
| `screen/` | the camera screen | MainActivity, OverlayView (drawn over the picture), GlPreview (the picture itself, on the GPU), Ui (design system, see [DESIGN.md](DESIGN.md)), EdgeBlur (the soft border while a wider lens opens), Views (wheels, shutter, lens strip, menus, dialogs, Theme), FocusMap, FilterStrip, Tutorial, Lessons, Help, ShortcutTile (quick settings) |
| `camera/` | talking to the camera, looking at its pictures | CameraController, Lenses, Frames (RawPx, FramePool), Analyzer, Tracker, Faces (own face search), Scopes (histogram, waveform, parade, vectorscope), Sounds, Battery |
| `merging/` | many frames into one | MergePlan (which exposures), Merge (MergeSession, RawLook), Stackers (the methods), Align (lining up), Par (all cores) |
| `colour/` | films and effects | Looks (film recipes), FilmFx (grain, halation …), Luts (.cube files) |
| `files/` | reading and writing | DngWriter, LJpeg (lossless packing), Storage, PhotoEdit (gallery edits, sharing), Develop (RawFile: reads DNGs; JPG from RAW), TimelapseVideo, Cleanup |
| `settings/` | what is remembered | Prefs, Presets, SettingsActivity, FolderIcon |
| `pages/` | other screens | GalleryActivity (also the viewer and the capability report), SelfTestActivity, Crash (error reports) |

## Threads

| Thread | Work |
|---|---|
| main | screen, `Listener` answers |
| "camera" | every Camera2 call and callback |
| "analysis" | Analyzer: meter, histogram, tracking |
| `io` (one) | writes single photos, copies merge frames |
| `burstIo` (1–3) | writes burst photos |
| merge thread (one per MergeSession) | alignment and stacking, frame after frame |
| `Par` pool | rows of pixels for whoever asks |
| GL | GlPreview |

Fields read by another thread are `@Volatile`. After changing a camera field, call `cam.updatePreview()`.

## The way of a photo

1. `onShutter` → `runDrive` picks shutter, ISO and count (`cam.planned()` = what the meter says in the current mode).
2. `launch(specs)` → `cam.capture(specs, meta)`. ShotMeta freezes everything the file needs: format, crop, look, effects.
3. RAW, JPG and result arrive separately and are joined in `tryComplete`.
4. `save` writes the DNG (`DngWriter`) and the JPG (look and effects in `coloured`, then crop), adds a `GalleryEntry`.
5. The entry remembers what was applied, and the camera's own JPG is kept privately, so the gallery can show and share the
   photo with or without crop and colour.

## Directions

Three frames of reference, often mixed up:
- **view**: the live picture as drawn, upright phone, y down (0..1)
- **sensor**: how pixels lie in the RAW file; `toSensor`, `Crop.turn`
- **photo**: upright the way the phone was held; EXIF orientation 6, 3, 8 or 1 connects it to the sensor

`overlay.cropX/cropY` are in view, `ShotMeta.cropX/cropY` and `GalleryEntry.cx/cy` in photo directions.

## Good to know

- Mode / drive buttons: hold, then slide down the long side of the phone (ScrubList in Views, holdScrub in MainActivity).
- Reset button (bottom-left of the preview): Prefs.resetShooting / resetSetup; hold = undo. Lens is kept.
- MF shows no focus box; linked spot metering uses the exposure circle there (separateSpot).
- Preview is as wide as the screen or narrower on short screens (fitPreview); the bars over it keep the full width.
- App style defaults to Straight corners (Theme.CORNER_DEFAULT, 0.63); a style picked in Settings is kept.
- The MenuTab arrow hides the two button rows (prefs.menuHidden); wheels scale with their height.
