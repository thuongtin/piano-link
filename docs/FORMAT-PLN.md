# PLN1: Piano Link note timeline

Produced by `tools/score-pipeline/build-corpus.mjs` (encoder `encodePln` in
`tools/score-pipeline/lib.mjs`). There is one file per score:
`app/src/main/assets/library/notes/<id>.pln`. The app reads it to drive BLE
playback and the live sheet highlight. Every note comes from Verovio's
rendering of the same bundled `.krn` file, so note IDs match the `id`
attributes in the engraved SVG.

All integers are unsigned and big-endian.

```
magic        4 bytes  "PLN1"
idCount      u32
ids[idCount] u16 byteLength, UTF-8 bytes   (Verovio xml:id, e.g. "note-L28F2S1", "measure-L12")
variantCount u8       (1 or 2)
variant[variantCount]:
  nameLen    u8, ASCII name                "repeat" (repeats/expansions played) or "norep"
  durationMs u32
  noteCount  u32
  note[noteCount]:                         20 bytes each, sorted by onMs
    onMs     u32      start in score time (tempo 1.0)
    durMs    u32      notated duration of this occurrence (used for the highlight)
    soundMs  u32      sounding duration; 0 for a tie continuation
    pitch    u8       MIDI key 0..127
    velocity u8       1..127, from the score dynamics (see below)
    hand     u8       0 = right hand, 1 = left hand
    flags    u8       bit0 tie continuation (highlight only), bit1 grace, bit2 cross-staff
    idIndex  u32      index into ids (the notated note)
  measureCount u32
  measure[measureCount]:
    onMs     u32
    idIndex  u32      index into ids (the measure element)
    number   u16      printed measure number (@n), 0 if missing
```

There is no trailing data. A decoder must reject a bad magic, any truncation
and any trailing bytes.

## Semantics

- **Variants.** The `repeat` variant follows the score's expansion list (kern
  `*>[A,A,B]`), or Verovio's default repeat expansion when there is no list.
  `norep` plays each section once. When both variants are identical, only
  `repeat` is stored. One score in the corpus has a broken expansion list
  (scarlatti L013K060 points to a label that does not exist), so only
  `norep` is stored for it. The build report records this.
- **Repeated occurrences.** With repeats, the same notated note occurs several
  times. Each occurrence is a separate record that shares one `idIndex`.
- **Ties.** A tied chain sounds once: the first record's `soundMs` reaches to
  the end of the chain. Later records have `soundMs = 0` and flag bit0 set. They
  exist only to light up the tied note on the sheet.
- **Fingered tremolo.** Verovio's MIDI export plays `<fTrem>` as its two long
  notes. The builder replaces each pair with alternating notes at the tremolo
  unit (for example 16ths). All of them share the two notated IDs. Chord
  tremolos (`<fTrem>` holding two `<chord>`s) alternate whole chords; an
  uneven pair (3 notes against 2) still alternates on the same grid.
- **Measured tremolo.** A `<bTrem>` note or chord repeats at the unit given by
  `@unitdur` or by its slashes (`stem.mod="2slash"` on a quarter = 16ths;
  unit = max(4, dur) x 2^slashes). The timemap lists each such note once, so
  the builder does the repetition itself. A `<bTrem>` without `@dur` and
  slashes is still rejected.
- **Hands.** The hand comes from the staff that contains the note in the MEI,
  not from `@staff` (cross-staff notes stay with the hand whose staff holds
  them). The staff-to-hand map comes from the explicit `*RH`/`*LH`
  interpretations when present (catalog `handSource: "explicit"`). Otherwise
  it comes from the grand-staff convention: staff 1 (upper) is the right hand
  (`handSource: "staff"`).
- **Velocity.** Level marks persist per staff: ppp 30, pp 40, p 52, mp 64,
  mf 76, f 90, ff 102, fff 112, and 70 before the first mark. sf/sfz/fz/rf
  add 20 to notes that start at the mark. fp gives f at the mark and p after
  it. Hairpins are not interpreted. The app scales velocities with the user's
  touch-strength setting and never changes the piano's volume.
- **Unisons.** Sounding notes of the same pitch can overlap, within one hand
  or across hands. A player must keep a voice count per pitch and send the
  Note Off only when the count reaches zero.

## Verification

`node tools/score-pipeline/verify-corpus.mjs [--svg]` checks the hashes, field
ranges, ordering, tie coverage, catalog consistency and, with `--svg`, that
every note and measure ID exists in the engraved SVG. `node --test
tools/score-pipeline/test/lib.test.mjs` covers the parser and encoder.
