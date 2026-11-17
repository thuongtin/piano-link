#!/bin/sh
set -eu
cd "$(dirname "$0")/../.."
if [ -x /opt/homebrew/opt/openjdk@17/bin/javac ]; then
    JAVA_HOME=/opt/homebrew/opt/openjdk@17
    export JAVA_HOME
    PATH="$JAVA_HOME/bin:$PATH"
    export PATH
fi
BUILD=$(mktemp -d)
trap 'rm -rf "$BUILD"' EXIT HUP INT TERM
javac --release 17 -d "$BUILD" app/src/main/java/com/alittlewin/pianolink/midi/MidiFile.java tests/midi/MidiFileTest.java
java -cp "$BUILD" MidiFileTest
node --check tests/midi/verify-assets.js
node tests/midi/verify-assets.js
