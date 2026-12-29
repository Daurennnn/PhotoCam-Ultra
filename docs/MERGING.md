# Merging

`MergeSession` receives frames, a `Stacker` combines them, the result goes out as a normal Bayer DNG.

## Lining up (Align.kt)
Works on the brightness of 2×2 pixel blocks ("quads").
1. `global`: one shift for the whole frame, searched coarse to fine, up to ±160 pixels.
2. `tiles`: every 64×64-quad tile starts from there and may move a little. Flat tiles keep the whole-frame shift; a tile
   that disagrees with all neighbours is corrected.
3. `rigid`: for modes that want motion blur, only the shift + rotation that explains most tiles.
4. `sub = true` (Detail): refined to a fraction of a pixel.

Shifts are rounded to even pixels before use, so red stays on red. Exceptions: StarStacker, FocusStacker and DetailStacker
resample every Bayer colour on its own.

## Modes

| Mode | Stacker | Idea |
|---|---|---|
| Clean Merge, AEB merge, handheld night | HdrStacker | frames scaled to one brightness, weighted by how little noise they have; burnt-out pixels don't count; movement fades out |
| ND, long exposure, night plain | SumStacker | average or sum |
| Light trails | TrailStacker | brightest *pair* of neighbouring frames, minus what is always there; average where nothing moves |
| Night with stars | StarStacker | stars matched from frame to frame, sky and ground stacked separately, joined at the horizon found by the shortest path; brightest value left out (planes) |
| Focus stack | FocusStacker | Laplacian pyramid per Bayer colour; below the noise it averages |
| Detail | DetailStacker | every output pixel from nearby samples of its colour in all frames; 2× width and height |
| Multiple exposure | SumStacker, ExtStacker | average, add, lighten, darken |

**Light trails** depend mostly on the exposure: `trailFrame` in MainActivity uses frames as long as the lens allows, up to 1 s, at a low ISO. Short
frames at a high ISO leave gaps and burn the lights out (that was the fault up to 0.63).

**Night with short frames:** `nightPlan` fills the total time with frames as long as the lens allows; `MergeSession.bundle` adds up about two seconds of them before stars are matched; `MergeOpts.gain`
brings the result to the chosen exposure.

**Dark frames** (night): averaged with the lens covered, kept in memory for the same lens, shutter and ISO, subtracted
from every frame before anything else.

## Output
12, 14 or 16 bits. Black sits a little above zero, so noise can go both ways. `baselineExposure` makes the file open as metered.

## Memory
Frames wait in shared memory outside the Java heap. `Stacker.bytesPerPixel` is the working memory in the heap; update it
when a stacker needs more. Detail keeps all its frames, so its count is limited by `maxQueue`.

## High resolution and Low noise
High resolution (`DetailStacker`) keeps all frames, takes the sharpest of the first three as reference, counts blurred frames less and
sharpens the result between same-coloured neighbours (`sharp`). Low noise is `MergeMode.CLEAN`: equal frames through HdrStacker with
deghosting. The sharpest of the first three frames is the reference, blurred frames and places that miss the pixel grid count less
(`Sharp`, `quadsFit`). In P mode both use a shutter short enough for a hand and more ISO (`steady` and `lowPlan` in MainActivity).

## Testing without a phone
Merges are plain Kotlin and run on a computer: `MergeSession.addFrame(ShortArray, …)` with made-up scenes. `tools/tests`
has the ones used so far (`tools/tests/run.sh`).
