# Limitations, and what to work on next

An honest list of what the app can't do, does badly or was never tried. If you want to help, start here. **State: version 0.72.**

Difficulty: 🟢 a good first task · 🟡 needs some time · 🔴 hard, or needs special phones · ⛔ can't be solved by an app

## Set by phones and Android

| Limitation | Why | What could help |
|---|---|---|
| ⛔ Single exposures are short: 1/6 to 1/3 s on a Galaxy S25 Ultra | the maker's limit for other apps (`SENSOR_INFO_EXPOSURE_TIME_RANGE`) | solved in part: many frames are added up |
| ⛔ No 50 or 200 MP RAW, RAW has 10 bits, no dual gain | Samsung keeps these for its own app | on other phones, read `SENSOR_PIXEL_MODE_MAXIMUM_RESOLUTION` 🟡 |
| ⛔ Manual focus of the 111 mm lens ends at 80 cm | limit for apps, autofocus gets closer | tried three ways (`probeFocusRoutes`) |
| ⛔ Android doesn't tell which AF points were used | no such interface | the app measures sharpness instead (`Analyzer.dots`) |
| ⛔ Image stabilisation can't be switched on every lens | the main camera of the S25 Ultra doesn't offer it | open the lens behind it directly 🟡 |
| ⛔ Bursts with JPG are slow (about 9 per second) | the phone's JPEG encoder | RAW only, or make the JPG afterwards from the RAW 🟡 |

## Photos

| Limitation | Where | Difficulty |
|---|---|---|
| Imported LUTs aren't stored in RAW files; only their effect on the JPG | Lightroom needs a camera profile (`.dcp`) for that | 🔴 |
| Film looks in Lightroom are close, not exact | `Look.Fit` measures curves and eight colours only | 🟡 |
| JPGs of merged photos are developed by the app with a simple recipe | `RawLook`: no local contrast, no noise reduction | 🟡 |
| Moving things in HDR merges come from one frame, so they are noisier there | `HdrStacker` | 🟡 |
| Straight edges can look soft in High resolution with fewer than 12 frames | `DetailStacker` | 🔴 |
| No video, except timelapses | never planned, but asked for in every camera app | 🔴 |
| No panorama, no portrait blur | not built | 🔴 |

## Focus and faces

| Limitation | Where | Difficulty |
|---|---|---|
| The app's own face search needs both eyes and a face that isn't too small | Android's old `FaceDetector` in `Faces` | 🟡 |
| No eye autofocus, no animals | would need a model file, and the app wants to stay without libraries | 🔴 |
| AF-T follows how a thing looks, so it can jump to something similar | `Tracker` | 🟡 |

## Screens

| Limitation | Where | Difficulty |
|---|---|---|
| Lens numbers, wheel scales and the bottom line don't turn with the phone | `LensStrip` and `RulerWheel` in `Views` | 🟢 |
| English only: all texts are inside the code | move them into resources first | 🟡 |
| Little support for screen readers and large system fonts | `contentDescription` is missing on many drawn buttons | 🟢 |
| 14 of 43 tutorial parts have no drawing | `GuidePic` in `Lessons` | 🟢 |
| Tablets and foldables: the layout fits, but doesn't use the space | `MainActivity.buildUi` | 🟡 |

## Code

| Limitation | Where | Difficulty |
|---|---|---|
| `MainActivity` has over 2,700 lines | drive modes, zoom and menus could become files of their own | 🟡 |
| Merges are tested automatically, screens aren't | `tools/tests` | 🟡 |
| Merging uses the processor only | the graphics chip would be faster | 🔴 |
| The tests on made-up scenes report numbers but don't fail on bad ones | `tools/tests/MergeTests.kt` | 🟢 |

## Never tried on a real phone

Everything is checked on an emulated phone and used on one Galaxy S25 Ultra. Reports from others are worth a lot: **Pixel, Xiaomi, OnePlus, Sony, Motorola**, phones without RAW, phones with 256 MB app memory,
Android 10 to 13. Run *Settings → App, sound & battery → Run self-test* and add the report to an [issue](https://github.com/Daurennnn/PhotoCam-Ultra/issues).

Not yet judged in the field: night sky with the new total time, light trails with cars, face boxes on other phones, continuous zoom between lenses of other makers.
