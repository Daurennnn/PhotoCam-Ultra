# Film looks and effects

## Looks (Looks.kt)
Two kinds, one line each:
- `film = true`: a colour table made from real film, in `assets/films/NAME.film`. Ten films at most, each clearly different; `L` in the tool sets how strong each is. Sources: Pat David, Juan Melara,
  collected at github.com/cyangraphics/clut, licence **CC BY-SA 4.0** (keep the credits in Look.CREDITS; changed tables keep the
  same licence). `tools/bake_films.py` smooths them, resizes to 33³ and writes the files. To add one: a line there, run it, a line in Looks.kt.
- a recipe (Night 800T): `sat`, `dyes` (Lightroom's HSL order), `density`, `curves`.

The live picture and JPGs use the table. DNGs get Lightroom settings (`crsAttrs`, `crsElements`; the film's name goes into photocam:Film, never into crs:Look, which is a structure in Adobe's files). For a film table these are measured
from it (`Fit`): greys give the curves, samples of eight hues give the HSL values. Close, not exact.
`cube` may be dropped when memory is short and is read again; `table` (packed colours) stays. Older names are mapped in `Look.of`.

## Effects (FilmFx.kt)
Grain, halation, glow, vignette, light leak, dust, date. Every look has its own amounts; the settings can override each.
`FilmPrint` does colours and effects in one pass, slice by slice on all cores. Sizes follow the picture's size, so the
effect looks the same at 12 and 50 MP. GlPreview has a cheaper version of the same formulas: change both together.
Vignette, leak and date sit inside the crop.

## LUTs (Luts.kt)
`CubeLut.read` takes .cube (1D, 3D, both, any domain, up to 256 points), .3dl and HaldCLUT pictures and turns them into a 3D table of
at most 65 points. `forInput` converts for LUTs made for log footage. Not written into DNGs (Lightroom would need them as a profile).

## Filter strip (FilterStrip.kt)
Only the squares on screen are coloured, about 25 times a second, on their own thread; frames are skipped when it is busy.
