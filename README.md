# PhotoCam Ultra

[![Build and test](https://github.com/Daurennnn/PhotoCam-Ultra/actions/workflows/build.yml/badge.svg)](https://github.com/Daurennnn/PhotoCam-Ultra/actions/workflows/build.yml)
[![Code: MIT](https://img.shields.io/badge/code-MIT-blue.svg)](LICENSE)
[![Android 10+](https://img.shields.io/badge/Android-10%2B-brightgreen.svg)](docs/USER_GUIDE.md#install)

A camera app for Android that takes, merges and develops **RAW** photos. Under 1 MB, no ads, no internet permission.

| | | |
|---|---|---|
| ![Camera screen](docs/images/camera.png) | ![Film looks](docs/images/filters.png) | ![False colour](docs/images/false_colour.png) |

## What it does

- **Full control**: P, S, ISO and M modes, manual focus with depth of field, white balance in kelvin, three ways of metering
- **Merges RAW frames into one RAW**: HDR, low noise, twice the resolution, long exposure by day, light trails, stars that stay points, focus stacking
- **Focus** on faces, on a tracked subject or on a point, with AF points, peaking and a magnifier
- **Sees problems before the photo**: zebra, false colour, RGB histogram, waveform, RGB parade, vectorscope, clipping check on the real RAW data
- **Film looks** live on the picture, with grain and halation, and your own LUTs (`.cube`, `.3dl`, HaldCLUT)
- **Develops RAW to JPG**, one by one or a whole burst
- **Goes on in Lightroom**: crop and film are stored in the DNG as settings you can change
- **Explains itself**: a tour, 43 short lessons with drawings and questions, and a plain explanation beside every harder setting

It was made on a Galaxy S25 Ultra. Other phones with Android 10 or later should work, but what a phone lets apps do differs a lot, and few have been tried.
[Your report helps](CONTRIBUTING.md).

## Install

Download the newest APK from the [`apk`](apk) folder, or build it yourself. Then read [how to use the app](docs/USER_GUIDE.md).

## Build

Any of these:

    ./gradlew :app:assembleRelease                      # needs a JDK 17 and the Android SDK
    VERSION_CODE=73 VERSION_NAME=0.73 ./build.sh         # without Gradle; also needs kotlinc 2.1.21

or open the folder in Android Studio. `build.sh` finds the tools through `ANDROID_HOME` and `KOTLIN_HOME`.

**Signing.** The official key is not in this repository. Without one, the build uses a throwaway key: that APK runs, but can't be installed over an official one. For your own key set
`SIGNING=/path/to/signing.env`, a file with the lines `KEYSTORE=…`, `KEY_ALIAS=…` and `KEY_PASS=…`. For your own version of the app, set your own `APP_ID` too.

## Documentation

| For | Read |
|---|---|
| using the app | [User guide](docs/USER_GUIDE.md) |
| understanding or rebuilding it | [How it was made](docs/HOW_IT_WAS_MADE.md): every part explained, with links to tools and papers |
| finding a function | [Code reference](docs/REFERENCE.md) |
| changing something | [Contributing](CONTRIBUTING.md), [architecture](docs/ARCHITECTURE.md), [recipes](docs/HOW_TO.md) |
| details | [capture](docs/CAPTURE.md), [merging](docs/MERGING.md), [film](docs/FILM.md) |
| what's next, what's new | [Limitations and what to work on](docs/LIMITATIONS.md), [changelog](CHANGELOG.md), [releasing](docs/RELEASING.md) |
| your data | [Privacy](PRIVACY.md), [security](SECURITY.md) |

## Licence

The code is under the [MIT licence](LICENSE). The film colour tables in `app/src/main/assets/films` are **not**: they are by Pat David and Juan Melara, licensed under CC BY-SA 4.0,
see [CREDITS](CREDITS.md).
