# Before a release

The app should work on every phone with Android 10 or later, not only on the one it was made on.

1. **Build**: `VERSION_CODE=nn VERSION_NAME=0.nn ./build.sh`. It stops on compile errors and ends with `tools/check_compat.py`, which must print `OK`. Raise the version every
   time and sign with the same key.
2. **Run it on an emulated phone** – Android 10 (API 29), 720×1280 at 320 dpi. This small 16:9 screen is the hard case.
   Start with a clean install, then also update from the version before: camera opens, photo saved, menus, settings pages, gallery, share, and whatever changed.
   `adb logcat` must show no `FATAL`. Then random taps: `adb shell monkey -p com.rawlab.camera --throttle 350 -s 11 500`, and look into the error log.
   - Software-only machines: `ANDROID_I_WANT_MY_TCG=yes emulator -avd … -accel off -gpu swiftshader_indirect`.
     Very slow: a tap can take 20 s and a RAW photo a minute. Don't put short timeouts on `adb shell input`.
   - RAW on the emulated camera (after `adb root`): `setprop qemu.sf.back_camera_caps
     FULL_LEVEL,RAW` (a wrong word stops the camera service), then `setprop ctl.restart vendor.camera-provider-2-4` and
     `setprop ctl.restart cameraserver`. App memory: `setprop dalvik.vm.heapgrowthlimit 256m; stop; start`.
   - A furnished room in front of the camera: start with `-camera-back virtualscene` (no RAW there).
   - Screenshots: `adb emu screenrecord screenshot DIR` (plain screencap comes out white).
3. **Think of phones that lack things**: no RAW, no manual exposure, no autofocus, no exposure compensation (step 0),
   fewer camera streams (no analysis stream), depth / infrared cameras in the list, 256 MB app memory, short or
   narrow screens, foldables, 60 Hz screens, no Samsung or Google apps.
4. **Texts**: [CHANGELOG.md](../CHANGELOG.md), and `python3 tools/make_reference.py` and `python3 tools/make_settings.py` after changing functions or settings.
5. **Say what was not tested on a real phone.**

Checks on other Android versions by hand were last done for 0.60; since 0.70 the automatic build looks for calls that Android 10 doesn't know.

## Publishing

- Every version: build with the official key, copy the APK to `apk/PhotoCamUltra-<version>.apk` and commit it.
- By hand: upload the same APK on GitHub under Releases.
- Automatically: store the key as repository secrets (explained at the top of `.github/workflows/release.yml`), then `git tag v0.72 && git push origin v0.72`.

The key itself never goes into the repository. If it is lost, updates can't be installed over existing apps any more.

## Faults found this way

Launch crash on cameras without exposure compensation, shutter pushed off short screens, top bar labels wrapping on narrow screens.
