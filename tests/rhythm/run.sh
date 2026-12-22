#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
out="$(mktemp -d)"
trap 'rm -rf "$out"' EXIT
src=app/src/main/java/com/alittlewin/pianolink/learn
javac -d "$out" "$src"/{LocalClick,RhythmMixer,RhythmInput,RhythmGate}.java tests/rhythm/{RhythmTest,RhythmAudioFixture}.java
java -cp "$out" com.alittlewin.pianolink.learn.RhythmTest
