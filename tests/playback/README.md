# Deterministic playback JVM tests

Run from repository root: `./tests/playback/run.sh`.

The harness compiles the real `PlaybackController.java`, `BleMidiCodec.java`, and
`MidiFile.java` with Java 17. No Android SDK, Gradle, BLE device, or network is used.

Coverage:
- BLE-MIDI timestamps 0, 127, 128, 8191, 8192; all channel-voice status families;
  malformed/null data, message lengths and 7-bit data validation.
- Real demo schedule, four-second duration and completion only after drain.
- A queued noteoff discarded during stop is replaced with cleanup.
- Sixteen submitted active notes with 100 ms asynchronous acknowledgements;
  shutdown occurs only after noteoffs and sustain-off are acknowledged.
- Repeated stop, followed by lifecycle-style shutdown, retains cleanup.
- Connection loss followed by reconnect cleans retained submitted-note ownership.
- Natural EOT at tick zero after two queued distinct-pitch noteons cleans both
  notes before completion and leaves the connection open.

Test double assumptions:
- One serial MIDI handler; FIFO callbacks at equal virtual times.
- `setSubmittedObserver` is installed asynchronously on that handler.
- Submission updates ownership immediately; acknowledgement happens later.
- `discardPending` clears only queued messages, never an already submitted write.
- `isDrained` includes both queue and in-flight write; cleanup capacity is 4096.
- Disconnect clears pending writes but not the controller's submitted-note ledger.
- Acknowledgements are successful and arrive after a configurable fixed delay
  (normally 12 ms, 100 ms and 1000 ms in adverse timing scenarios).

These are controller-level JVM results, not proof of Android GATT callback
behavior, real transport pacing, BLE delivery, firmware acceptance or audible
sound. Transport implementation itself is replaced by a test double. Actual
transport source changes require checking these assumptions again.
