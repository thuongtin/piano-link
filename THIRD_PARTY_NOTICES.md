# Third-party notices

## Music data (app/src/main/assets/library)

| Component | Source | License |
|---|---|---|
| Humdrum editions of Mozart, Haydn, Scarlatti and Joplin (`scores/`, and `notes/` derived from them) | Craig Stuart Sapp, Humdrum / Alte Mozart-Ausgabe and related datasets | CC BY-NC-SA 4.0, https://creativecommons.org/licenses/by-nc-sa/4.0/ |
| MIDI files (`midi/`) | Mutopia Project | Public Domain |

The `notes/*.pln` files are derived from the Humdrum scores and carry the same
CC BY-NC-SA 4.0 terms (attribution, non-commercial, share-alike). Each catalog
entry names its provider, source URL and attribution text.

## Libraries and fonts

| Component | Use | License |
|---|---|---|
| Verovio 6.4.1 (RISM Digital Center) | Music engraving, WASM in `app/src/main/assets/web/verovio`, unmodified npm build | LGPL-3.0-only, https://github.com/rism-digital/verovio |
| Leipzig music font (embedded by Verovio in its SVG output) | Music symbols | SIL Open Font License 1.1 |
| AndroidX, Jetpack Compose, Material 3, Kotlin | App UI and runtime | Apache License 2.0 |

See `app/src/main/assets/web/verovio/NOTICE.txt` and `manifest.json` for the
exact Verovio build and SHA-256 hashes. Replacing the Verovio files with
another build of the same version is permitted under the LGPL.

## Trademarks

Roland and FP-30 are trademarks of Roland Corporation. Piano Link is an
independent project and is not affiliated with or endorsed by Roland.
