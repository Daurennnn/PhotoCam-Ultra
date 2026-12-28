# Design system

Both apps, PhotoCam Ultra and GradeIt, are built from the same parts. They are in one file, `Ui.kt`, which is the same in both. A new screen should use only these parts and tokens; then sizes, colours, states and screen readers are right by themselves.

<img src="images/parts.png" width="270" alt="All parts in all states">

## Principles

- **The picture comes first.** Surfaces are dark and almost neutral, with 6 to 12 % of the theme colour. Nothing bright and saturated lies beside a picture whose colours are being judged.
- **The accent colour means one thing**: active or the way forward. One filled button per window at most.
- **Every state can be seen without colour**, too: by a border, a line, a fill, a sign or words.
- **Nothing ends in an empty screen.** Loading, empty and failed each say what is going on and what can be done.

## Tokens (`Tok`, `Theme`)

| Group | Tokens |
|---|---|
| Distance | `XS` 4 · `S` 8 · `M` 12 · `L` 16 · `XL` 24 dp |
| Size | `TOUCH` 48 dp: what a finger can hit · `CONTROL` 38 dp: what is seen of a button |
| Text | `CAPTION` 12 · `LABEL` 13 · `BODY` 14 · `ACTION` 15 · `SUBTITLE` 16 · `TITLE` 19 · `HEADLINE` 25 sp. Only the captions of the main navigation are 11 |
| Corners | `R_CONTROL` 10 · `R_CARD` 14 · `R_SHEET` 22 dp, times the app style (rounded 1, slightly 0.4, straight 0) |
| Surfaces | `BG` → `PANEL` → `surface` → `raised`, each a little lighter |
| Text colours | `TEXT` white · `MUTED` on every surface · `FAINT` on `BG`, `PANEL` and `surface` only · `ON_ACCENT` · `DANGER` |
| Borders | `OUTLINE` for text fields · `FOCUS` white |

`python3 tools/check_design.py` calculates the contrast of all of them in all nine theme colours: text needs 4.5 : 1, borders and focus 3 : 1 (WCAG 2.2 AA). It also finds grey texts that go round the tokens. It runs with every push.

## Parts

| Part | Variants | How |
|---|---|---|
| **Button** | `PRIMARY` main action · `SECONDARY` ordinary · `GHOST` text only · `DANGER` deletes · `ICON` a sign | `uiButton(ctx, "Text", Variant.PRIMARY) { … }` |
| **Choice** | `CHOICE` one of several | `uiButton(…, Variant.CHOICE)`, then `isSelected` |
| **Input** | text, number (by `inputType`) | `UiInput`; `check = { if (…) "What is wrong" else null }` |
| **Card** | `CARD` rows and tiles; `TileState` for pictures | `view.look(Variant.CARD)` |
| **Navigation** | `NAV` main groups · `TAB` tools | `view.look(Variant.NAV, selected)` |
| **Screen state** | loading, empty, error | `ScreenState` |

`look()` gives an existing view the look, the size for fingers, the states and the role for screen readers, and leaves its text and behaviour alone.

| State | Looks like | Screen reader |
|---|---|---|
| Default | fill of the variant | name, "button" or "tab" |
| Hover (mouse, S Pen) | 9 % lighter | |
| Pressed | 18 % lighter, a little smaller | |
| Focus (keyboard, S Pen, TV remote; never after a touch) | white ring with a black line inside | reads the part |
| Selected | filled, accent border or underlined | "selected" |
| Disabled | paler; `isEnabled = false`, not just transparent | "disabled" |
| Loading | turning ring instead of the text, taps do nothing | "…, loading" |
| Error | red border, for inputs with a sentence below | says what is wrong |

Animations stand still when they are switched off in the phone's settings.

**All parts on one page**, to check a change: `adb root; adb shell am start -n <package>/.UiSheetActivity`.

## Known gaps

- On phones shorter than 780 dp the two rows of buttons on the camera screen are 42 instead of 48 dp high, and the small arrow above them is 26. WCAG asks for 24.
- Wheels, lens numbers, the shutter and everything drawn over the live picture are drawn by themselves. They use the colours, but have no focus ring. Wheels and lens numbers can be changed with a screen reader.
