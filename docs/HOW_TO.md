# How to …

**Add a setting** – field in `Prefs` with a default; `toggle` / `choice` / `number` in `SettingsActivity.content`; text for
its question mark in `Help.settings` under the same title. Part of the shooting setup? Add the key to `Prefs.shooting`.
Not part of presets? Add it to `Presets.EXCLUDE`. Then run
`python3 tools/make_settings.py`, which writes [the list of all settings](SETTINGS.md).

**Add a film** – see FILM.md: a line in `tools/bake_films.py` and one in the `Look` enum. Then look at it on portraits, green, sky and a night picture.

**Add a merge mode** – `MergeMode`; a `Stacker` returned from `Stacker.of`; its memory in `bytesPerPixel`.
As a drive mode also: `Drive`, its options in `buildModePanel`, frames in `runMerge` (and the list in `runDrive`), a message
in `setDrive`, text and icon in `Help`, a section in the settings and in `SettingsActivity.sectionOf`.

**Add a settings folder** – `groups` in SettingsActivity (name, text, parts, icon, colour) and an icon in `FolderIcon`.

**Add a step to the tutorial** – the list in `MainActivity.startTutorial`: title, text, the views to highlight.

**Find a fault on a phone** – after an error the app shows a report (Crash.kt) and keeps the last 50 in the error log. Settings → App, sound &
battery → Tools has a self-test and a report of what the camera offers.

## Tutorial
Texts and topics: Lessons.kt (`Lessons.topics`), drawings: `GuidePic` in the same file (a field of 320 × 140 units). The tour over the camera screen is
in MainActivity.startTutorial; Prefs.stash / unstash keep the own setup meanwhile.
