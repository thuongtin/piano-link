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
    app/src/main/java/com/alittlewin/pianolink/BleMidiCodec.java \
    app/src/main/java/com/alittlewin/pianolink/RolandParam.java \
    app/src/main/java/com/alittlewin/pianolink/BluetoothMidiTransport.java \
    app/src/main/java/com/alittlewin/pianolink/MasterVolumeSync.java \
    app/src/main/java/com/alittlewin/pianolink/midi/MidiFile.java \
    app/src/main/java/com/alittlewin/pianolink/score/*.java \
    app/src/main/java/com/alittlewin/pianolink/practice/*.java \
    app/src/main/java/com/alittlewin/pianolink/PlaybackController.java \
    tests/transport/android/annotation/*.java \
    tests/transport/android/content/*.java \
    tests/transport/android/os/*.java \
    tests/transport/android/util/*.java \
    tests/transport/android/bluetooth/*.java \
    tests/transport/android/bluetooth/le/*.java \
    tests/transport/com/alittlewin/pianolink/*.java
java -cp "$BUILD" com.alittlewin.pianolink.BluetoothMidiTransportTest
