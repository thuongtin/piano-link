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
javac --release 17 -d "$BUILD" \
    app/src/main/java/com/alittlewin/pianolink/midi/MidiFile.java \
    app/src/main/java/com/alittlewin/pianolink/BleMidiCodec.java \
    app/src/main/java/com/alittlewin/pianolink/PlaybackController.java \
    app/src/main/java/com/alittlewin/pianolink/score/*.java \
    app/src/main/java/com/alittlewin/pianolink/practice/*.java \
    tests/playback/android/os/*.java tests/playback/android/util/*.java \
    tests/playback/com/alittlewin/pianolink/*.java
java -cp "$BUILD" com.alittlewin.pianolink.PlaybackTest
java -cp "$BUILD" com.alittlewin.pianolink.ScorePlaybackTest
java -cp "$BUILD" com.alittlewin.pianolink.PracticeTest
java -cp "$BUILD" com.alittlewin.pianolink.PracticeMarksTest
java -cp "$BUILD" com.alittlewin.pianolink.LatencyTest
