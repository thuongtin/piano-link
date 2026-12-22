# Piano Link

**English** | [Tiếng Việt](README.md)

Piano Link is an Android app that plays music on a **Roland FP-30** digital piano over BLE-MIDI. It ships with a browsable score library, live sheet music that highlights the right and left hand, a graded practice mode and a beginner course.

It runs alongside the Roland Piano App rather than replacing it: Piano Link opens its own GATT client on a piano that is already paired, so you never re-pair or reset Bluetooth.

> Independent personal project, not affiliated with Roland Corporation. "Roland" and "FP-30" are trademarks of their owner.

## Features

- **Home**: resume the last piece, continue the course, start rhythm practice, and open favourites in one tap. Home, Library, Learn and Live are always reachable from the navigation; light, dark or follow-the-device theme.
- **Library**: accent-insensitive search, filters (composer, key, length, note density, license, has score, favourites), 6 sort orders, "Play all" and "Shuffle" queues, import your own `.mid` files.
- **Playback**: pause, seek, speed 25 to 200%, velocity 25 to 200%, per-hand mute, A-B loop, pedal on/off, background playback with a media notification, resume position per piece.
- **Sheet music and piano roll**: engraved with [Verovio](https://www.verovio.org) (WebAssembly) inside a WebView; playing notes are tinted by hand and the sheet scrolls along. Tap a measure to seek.
- **Live piano**: a receive-only screen with note and chord names, pedals, key velocity and a rising note trail.
- **Practice**: you play one hand on the FP-30, the app plays the other. "Wait for notes" and "In time" modes, feedback drawn on the sheet, progressive speed-up, Bluetooth delay calibration.
- **Course**: 95 lessons in 11 stages with a star system, spaced review (1, 3, 7, 14, 30 days) and multiple learner profiles.

## How it works

```
source scores (.krn, .mid)
   -> tools/score-pipeline (Node + Verovio) -> scores/*.krn, notes/*.pln, catalog.json
   -> bundled in the APK as assets
   -> app: CatalogLoader -> LoadedPiece -> PlaybackController -> BLE-MIDI -> FP-30
                                     \-> WebView (Verovio WASM) draws the sheet
```

The app is fully offline and requests no network permission. See [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) (Vietnamese).

## Requirements

- JDK 17, Android SDK (compileSdk 36), `ANDROID_HOME` set.
- Android 12 or newer (minSdk 31) and a Roland FP-30 paired in Android Bluetooth settings.
- Node.js only for the score pipeline (version 26 was used; other versions are untested).

## Quick start

```sh
export ANDROID_HOME=$HOME/Library/Android/sdk
./gradlew :app:assembleDebug
adb devices -l
adb -s <SERIAL> install -r app/build/outputs/apk/debug/app-debug.apk
```

Pair the FP-30 in Android settings first, then open Piano Link and grant the Bluetooth and notification permissions. More in [docs/BUILDING.md](docs/BUILDING.md) and [docs/USER-GUIDE.md](docs/USER-GUIDE.md).

## Tests

```sh
./tests/playback/run.sh && ./tests/midi/run.sh && ./tests/sysex/run.sh && ./tests/input/run.sh
cd tools/score-pipeline && npm ci && node --test test/lib.test.mjs test/lessons.test.mjs
```

The Java tests need no Android SDK or device. See [docs/TESTING.md](docs/TESTING.md) for what they do and do not prove.

## Device safety

Only Note On/Off and CC 64/66/67 are played. The only SysEx write is Master Volume (when you drag the slider) plus the connection command the Roland app also sends; the metronome is written only when you press a control, with a read-back. The app scans (one 6 second BLE-MIDI pass) and pairs only when you press the button, with Android's own dialog; it never removes a pairing or toggles Bluetooth. Details: [docs/ROLAND-FP30.md](docs/ROLAND-FP30.md).

## Music data and licenses

- Code and docs: MIT ([LICENSE](LICENSE)).
- Bundled scores (Humdrum editions by Craig Stuart Sapp: Mozart, Haydn, Scarlatti, Joplin; 203 pieces) and the `.pln` data derived from them: **CC BY-NC-SA 4.0**. Four MIDI files from Mutopia are Public Domain.
- Verovio: LGPL-3.0-only (unmodified npm build).

The public repository contains only redistributable material. See [docs/CORPUS-AND-LICENSES.md](docs/CORPUS-AND-LICENSES.md) and [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

## Known limits

Tested only with an FP-30. Several behaviours (multi-message BLE packets, metronome writes, latency calibration, pedal check, mid-piece reconnect) are covered by JVM tests with a transport double but not yet fully verified on real hardware.

## Contributing

See [CONTRIBUTING.md](CONTRIBUTING.md).
