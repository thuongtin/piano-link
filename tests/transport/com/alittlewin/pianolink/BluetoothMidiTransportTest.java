package com.alittlewin.pianolink;

import android.bluetooth.*;
import android.bluetooth.le.*;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.ParcelUuid;
import android.os.SystemClock;
import android.util.Log;
import com.alittlewin.pianolink.midi.MidiFile;
import com.alittlewin.pianolink.score.Performance;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.*;

/**
 * Deterministic JVM regression tests against the real {@link BluetoothMidiTransport}
 * (and {@link PlaybackController} integration) using virtual-clock Android stubs.
 */
public final class BluetoothMidiTransportTest {
    private static final UUID SERVICE = UUID.fromString("03b80e5a-ede8-4b33-a751-6ce34ec4c700");
    private static final UUID MIDI = UUID.fromString("7772e5db-3868-4112-a1a9-f2669d106bf3");
    private static final UUID CCCD = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb");
    private static final UUID GENERIC_ACCESS = UUID.fromString("00001800-0000-1000-8000-00805f9b34fb");
    private static final UUID HID_SERVICE = UUID.fromString("00001812-0000-1000-8000-00805f9b34fb");
    private static final UUID OTHER_CHAR = UUID.fromString("00002a00-0000-1000-8000-00805f9b34fb");

    private static int assertions;

    public static void main(String[] args) {
        testResolveWriteTypeAndDescribeProperties();
        testMissingServiceDistinguishedAndBoundedRetry();
        testMissingServiceRecoversOnRediscovery();
        testMissingServiceRecoversOnServiceChanged();
        testMissingCharacteristicDistinguished();
        testUnsupportedPropertiesRejectedWithoutGuessing();
        testWriteWithoutResponsePreferred(36);
        testWriteWithoutResponsePreferred(32);
        testWriteWithResponseCallbackOrderingAndPacing(36);
        testWriteWithResponseCallbackOrderingAndPacing(32);
        testWriteWithResponseErrorCallback();
        testWriteWithResponseSpuriousAndStaleCallbacksIgnored();
        testWriteWithResponseTimeoutAndLateCallback();
        testWriteWithResponseDisconnectMidWriteAndReconnectWithController();
        testWriteRejectedByAndroidStatusCode();
        testCloseMidWriteCleansUp();
        testDisconnectDuringRediscoveryCancelsRetry();
        testConnectionTimeoutAndLateDiscoveryIgnored();
        testDuplicateServiceUuidSelectsOneWithMidiCharacteristic();
        testDiscoveryAndCccdErrorPaths();
        testBaselineConnectExistingNeverScans();
        testConnectWithoutScanPermission();
        testUserConnectScanMatchesUniqueFp30AndRequiresRealDiscovery();
        testScanMatchStillFailsIfRealDiscoveryMissingMidiService();
        testScanAmbiguousTwoFp30StopsImmediately();
        testScanTimeoutStopsCleanly();
        testScanCancelAndStaleCallbackRace();
        testScanErrorCallbackStopsCleanly();
        testScanCloseStopsScannerAndTimers();
        testExistingHidOnlyFallsBackOnceToScan();
        testScannedUnbondedDeviceRetriesGatt133WithoutRescanning();
        testVolumeEditDuringConfirmWindowNeverDroppedOrSnappedBack();
        testVolumeDisconnectCancelsPendingWriteAndReconnectUnlocksSlider();
        testVolumeMissedInitialRq1RecoversOnRefreshAndBlockDt1();
        testVolumeMidSysExDisconnectResetsAssemblerAndFullQueuePreservesAnnounced();
        testRetryBackoffConnectingStateCancelAndDuplicateStateConnected();
        testReconnectMidPieceAllowsVolumeAdjustAndResumesCleanly();
        testBleMidiReadHandshakeForBondedFp30AndApiLevels();
        testBleMidiReadNonZeroStatusTimeoutAndUnbondedSkip();
        testStrictFp30RequiringReadAndConnectionBeforeMasterVolumeReply();
        testUnbondedScanAndExistingLinksExposeUnbondedStateAndKeepSliderLocked();
        testOptInPairingRolandReadPathSucceedsAndReadsMasterVolume();
        testOptInPairingCancelTimeoutRetryAndStaleCallbacksPreserveTx();
        testOptInPairingWaitsForInFlightWriteAuthFallbackAndBondDisconnectReconnect();
        testOptInPairingJoinsActiveBondingIgnoresStrayReadAndContinuousSliderDragBack();
        System.out.println("PASS " + assertions + " assertions; BluetoothMidiTransport discovery, scan, pairing, volume, handshake, write-with-response, timeout & reconnect regressions");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message + " | logs=" + Log.entries);
        assertions++;
    }

    private static void checkEquals(Object expected, Object actual, String message) {
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError(message + ": expected=" + expected + " actual=" + actual + " | logs=" + Log.entries);
        }
        assertions++;
    }

    private static boolean hasLogContaining(String needle) {
        for (String entry : Log.entries) {
            if (entry.contains(needle)) return true;
        }
        return false;
    }

    private static final class Harness {
        final Context context = new Context();
        final BluetoothManager manager = new BluetoothManager();
        final BluetoothDevice fp30 = new BluetoothDevice("FP-30", "00:11:22:33:00:F3");
        final List<String> states = new ArrayList<>();
        final List<Boolean> readyFlags = new ArrayList<>();
        final List<String> errors = new ArrayList<>();
        final List<int[]> params = new ArrayList<>();
        final BluetoothMidiTransport transport;

        Harness(int sdkInt) {
            Build.VERSION.SDK_INT = sdkInt;
            SystemClock.reset();
            Log.clear();
            manager.adapter.bondedDevices.add(fp30);
            context.registerService(BluetoothManager.class, manager);
            transport = new BluetoothMidiTransport(context, new BluetoothMidiTransport.Listener() {
                @Override public void onState(String state, boolean ready) {
                    states.add(state);
                    readyFlags.add(ready);
                }
                @Override public void onParam(int address, int value) {
                    params.add(new int[]{address, value});
                }
                @Override public void onError(String message) {
                    errors.add(message);
                }
            });
        }

        BluetoothGatt connectAndDiscover(List<BluetoothGattService> services) {
            fp30.onConnect = gatt -> {
                gatt.services = new ArrayList<>(services);
                gatt.emitConnectionState(BluetoothGatt.GATT_SUCCESS, BluetoothProfile.STATE_CONNECTED);
            };
            transport.connectExisting();
            transport.handler().advanceBy(10);
            BluetoothGatt gatt = fp30.openedGatts.get(fp30.openedGatts.size() - 1);
            gatt.emitServicesDiscovered(BluetoothGatt.GATT_SUCCESS);
            transport.handler().advanceBy(10);
            return gatt;
        }

        BluetoothGatt connectUntilReady(int properties) {
            BluetoothGattDescriptor cccd = new BluetoothGattDescriptor(CCCD);
            BluetoothGattCharacteristic ch = new BluetoothGattCharacteristic(MIDI, properties).addDescriptor(cccd);
            BluetoothGattService svc = new BluetoothGattService(SERVICE).addCharacteristic(ch);
            BluetoothGatt gatt = connectAndDiscover(Collections.singletonList(svc));
            checkEquals(1, gatt.descriptorWriteCalls, "CCCD descriptor write should be submitted");
            gatt.emitDescriptorWrite(cccd, BluetoothGatt.GATT_SUCCESS);
            transport.handler().advanceBy(1);
            check(transport.isReady(), "Transport should be ready after CCCD write");
            return gatt;
        }

        void ackAllInFlight(BluetoothGatt gatt, BluetoothGattCharacteristic ch, long delayMs) {
            int guard = 0;
            while (!transport.isDrained()) {
                if (++guard > 200) throw new AssertionError("Transport did not drain");
                if (gatt.inFlightWrite) {
                    gatt.emitCharacteristicWriteDelayed(ch, BluetoothGatt.GATT_SUCCESS, delayMs);
                }
                transport.handler().advanceBy(Math.max(delayMs, 15));
            }
        }
    }

    private static List<BluetoothGattService> midiServices(int properties) {
        BluetoothGattCharacteristic ch = new BluetoothGattCharacteristic(MIDI, properties)
                .addDescriptor(new BluetoothGattDescriptor(CCCD));
        return Collections.singletonList(new BluetoothGattService(SERVICE).addCharacteristic(ch));
    }

    private static void testResolveWriteTypeAndDescribeProperties() {
        checkEquals(BluetoothMidiTransport.WriteMode.NO_RESPONSE,
                BluetoothMidiTransport.resolveWriteMode(BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE),
                "WRITE_NO_RESPONSE alone");
        checkEquals(BluetoothMidiTransport.WriteMode.NO_RESPONSE,
                BluetoothMidiTransport.resolveWriteMode(
                        BluetoothGattCharacteristic.PROPERTY_READ
                                | BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE
                                | BluetoothGattCharacteristic.PROPERTY_NOTIFY),
                "Standard BLE-MIDI 0x16");
        checkEquals(BluetoothMidiTransport.WriteMode.NO_RESPONSE,
                BluetoothMidiTransport.resolveWriteMode(
                        BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE
                                | BluetoothGattCharacteristic.PROPERTY_WRITE),
                "Prefers NO_RESPONSE when both advertised");
        checkEquals(BluetoothMidiTransport.WriteMode.DEFAULT,
                BluetoothMidiTransport.resolveWriteMode(BluetoothGattCharacteristic.PROPERTY_WRITE),
                "WRITE alone resolves to WriteMode.DEFAULT");
        checkEquals(BluetoothMidiTransport.WriteMode.DEFAULT,
                BluetoothMidiTransport.resolveWriteMode(
                        BluetoothGattCharacteristic.PROPERTY_READ
                                | BluetoothGattCharacteristic.PROPERTY_WRITE
                                | BluetoothGattCharacteristic.PROPERTY_NOTIFY),
                "READ|WRITE|NOTIFY resolves to WriteMode.DEFAULT");
        checkEquals(null,
                BluetoothMidiTransport.resolveWriteMode(0), "0x00 unsupported");
        checkEquals(null,
                BluetoothMidiTransport.resolveWriteMode(
                        BluetoothGattCharacteristic.PROPERTY_READ | BluetoothGattCharacteristic.PROPERTY_NOTIFY),
                "READ|NOTIFY unsupported");
        checkEquals(null,
                BluetoothMidiTransport.resolveWriteMode(BluetoothGattCharacteristic.PROPERTY_SIGNED_WRITE),
                "SIGNED_WRITE unsupported");
        checkEquals("0x1a(READ|WRITE|NOTIFY)",
                BluetoothMidiTransport.describeProperties(0x1a), "describeProperties 0x1a");
        checkEquals("0x0(NONE)",
                BluetoothMidiTransport.describeProperties(0), "describeProperties 0x0");
    }

    private static void testMissingServiceDistinguishedAndBoundedRetry() {
        // 1) Empty service list
        Harness h1 = new Harness(36);
        BluetoothGatt g1 = h1.connectAndDiscover(Collections.emptyList());
        checkEquals(1, g1.discoverCalls, "Initial discoverServices call");
        check(h1.errors.isEmpty(), "Should retry once before failing on missing service");
        check(hasLogContaining("DISCOVERY_MISSING_SERVICE retry=1 services=count=0 []"), "Logs empty service retry");

        h1.transport.handler().advanceBy(500);
        checkEquals(2, g1.discoverCalls, "Bounded 2nd discoverServices call after 500ms");
        g1.emitServicesDiscovered(BluetoothGatt.GATT_SUCCESS);
        h1.transport.handler().advanceBy(10);
        check(!h1.transport.isReady(), "Not ready when service stays missing");
        check(g1.closed, "GATT closed on final failure");
        checkEquals(1, h1.errors.size(), "Exactly one error reported");
        checkEquals("Thiết bị không có dịch vụ BLE-MIDI.", h1.errors.get(0), "Distinct missing-service error");
        check(hasLogContaining("DISCOVERY_FAILED reason=missing_service services=count=0 []"), "Logs missing_service failure");

        // 2) Unrelated service only (Generic Access 1800)
        Harness h2 = new Harness(36);
        BluetoothGatt g2 = h2.connectAndDiscover(Collections.singletonList(new BluetoothGattService(GENERIC_ACCESS)));
        h2.transport.handler().advanceBy(500);
        g2.emitServicesDiscovered(BluetoothGatt.GATT_SUCCESS);
        h2.transport.handler().advanceBy(10);
        checkEquals(1, h2.errors.size(), "Single error for unrelated service");
        checkEquals("Thiết bị không có dịch vụ BLE-MIDI.", h2.errors.get(0), "Distinct missing-service error for 1800 only");
        check(hasLogContaining(GENERIC_ACCESS.toString()), "Logs discovered unrelated service UUID");
    }

    private static void testMissingServiceRecoversOnRediscovery() {
        Harness h = new Harness(36);
        BluetoothGatt g = h.connectAndDiscover(Collections.emptyList());
        checkEquals(1, g.discoverCalls, "Initial discover call");
        check(h.errors.isEmpty(), "No error before retry");

        // Populate BLE-MIDI service before retry completes
        g.services = midiServices(BluetoothGattCharacteristic.PROPERTY_READ
                | BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE
                | BluetoothGattCharacteristic.PROPERTY_NOTIFY);
        h.transport.handler().advanceBy(500);
        checkEquals(2, g.discoverCalls, "Retry discoverServices fired at 500ms");
        g.emitServicesDiscovered(BluetoothGatt.GATT_SUCCESS);
        h.transport.handler().advanceBy(10);
        checkEquals(1, g.descriptorWriteCalls, "CCCD written after recovery");
        BluetoothGattDescriptor cccd = g.getService(SERVICE).getCharacteristic(MIDI).getDescriptor(CCCD);
        g.emitDescriptorWrite(cccd, BluetoothGatt.GATT_SUCCESS);
        h.transport.handler().advanceBy(10);
        check(h.transport.isReady(), "Recovered to READY after rediscovery");
        check(h.errors.isEmpty(), "No errors on recovery");
    }

    private static void testMissingServiceRecoversOnServiceChanged() {
        Harness h = new Harness(36);
        BluetoothGatt g = h.connectAndDiscover(Collections.emptyList());
        checkEquals(1, g.discoverCalls, "Initial discover call");

        // Service changed arrives at 200ms (before 500ms timer)
        h.transport.handler().advanceBy(200);
        g.services = midiServices(BluetoothGattCharacteristic.PROPERTY_READ
                | BluetoothGattCharacteristic.PROPERTY_WRITE
                | BluetoothGattCharacteristic.PROPERTY_NOTIFY);
        g.emitServiceChanged();
        h.transport.handler().advanceBy(1);
        checkEquals(2, g.discoverCalls, "onServiceChanged triggers immediate rediscovery");

        g.emitServicesDiscovered(BluetoothGatt.GATT_SUCCESS);
        h.transport.handler().advanceBy(10);
        // Advance past original 500ms timer to prove no duplicate discoverServices call
        h.transport.handler().advanceBy(400);
        checkEquals(2, g.discoverCalls, "Original delayed rediscovery timer was cancelled");

        BluetoothGattDescriptor cccd = g.getService(SERVICE).getCharacteristic(MIDI).getDescriptor(CCCD);
        g.emitDescriptorWrite(cccd, BluetoothGatt.GATT_SUCCESS);
        h.transport.handler().advanceBy(10);
        check(h.transport.isReady(), "Ready after onServiceChanged recovery");
        checkEquals(BluetoothMidiTransport.WriteMode.DEFAULT, h.transport.activeWriteMode(), "Selected DEFAULT write mode");
    }

    private static void testMissingCharacteristicDistinguished() {
        Harness h = new Harness(36);
        BluetoothGattService svc = new BluetoothGattService(SERVICE)
                .addCharacteristic(new BluetoothGattCharacteristic(OTHER_CHAR, BluetoothGattCharacteristic.PROPERTY_READ));
        BluetoothGatt g = h.connectAndDiscover(Collections.singletonList(svc));
        check(!h.transport.isReady(), "Not ready when MIDI characteristic missing");
        check(g.closed, "GATT closed");
        checkEquals(1, h.errors.size(), "Single error");
        checkEquals("Dịch vụ BLE-MIDI không có đặc tính MIDI I/O.", h.errors.get(0), "Distinct missing-characteristic error");
        check(hasLogContaining("DISCOVERY_FAILED reason=missing_characteristic"), "Logs missing_characteristic");
        check(hasLogContaining(OTHER_CHAR.toString()), "Logs other characteristic UUID");
        checkEquals(0, g.writes.size(), "No writes attempted");
    }

    private static void testUnsupportedPropertiesRejectedWithoutGuessing() {
        int[] badProps = {
                0,
                BluetoothGattCharacteristic.PROPERTY_READ | BluetoothGattCharacteristic.PROPERTY_NOTIFY,
                BluetoothGattCharacteristic.PROPERTY_SIGNED_WRITE | BluetoothGattCharacteristic.PROPERTY_NOTIFY,
                BluetoothGattCharacteristic.PROPERTY_INDICATE
        };
        for (int props : badProps) {
            Harness h = new Harness(36);
            BluetoothGatt g = h.connectAndDiscover(midiServices(props));
            check(!h.transport.isReady(), "Unsupported properties 0x" + Integer.toHexString(props) + " must not become ready");
            check(g.closed, "GATT closed on unsupported properties");
            checkEquals(0, g.descriptorWriteCalls, "CCCD must not be written when properties invalid");
            checkEquals(0, g.writes.size(), "No MIDI writes may be attempted");
            checkEquals(1, h.errors.size(), "Single error reported");
            check(h.errors.get(0).startsWith("Đặc tính MIDI không hỗ trợ ghi"), "Distinct unsupported-properties error: " + h.errors.get(0));
            check(hasLogContaining("DISCOVERY_FAILED reason=unsupported_properties"), "Logs unsupported_properties");
        }
    }

    private static void testWriteWithoutResponsePreferred(int sdkInt) {
        // Advertises BOTH WRITE_NO_RESPONSE and WRITE -> must prefer WRITE_NO_RESPONSE
        int props = BluetoothGattCharacteristic.PROPERTY_READ
                | BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE
                | BluetoothGattCharacteristic.PROPERTY_WRITE
                | BluetoothGattCharacteristic.PROPERTY_NOTIFY;
        Harness h = new Harness(sdkInt);
        BluetoothGatt g = h.connectUntilReady(props);
        BluetoothGattCharacteristic ch = g.getService(SERVICE).getCharacteristic(MIDI);
        checkEquals(BluetoothMidiTransport.WriteMode.NO_RESPONSE, h.transport.activeWriteMode(), "Prefers WriteMode.NO_RESPONSE");
        check(hasLogContaining("write_type=NO_RESPONSE"), "Logs NO_RESPONSE write type");

        // Drain connect-time read-only RQ1s (MASTER_VOLUME + MASTER_VOLUME_LIMIT, 2 packets each = 4 packets)
        h.ackAllInFlight(g, ch, 5);
        checkEquals(4, g.writes.size(), "4 packets for 2 read-only RQ1 SysEx messages on connect");
        verifyOnlyWhitelistedConnectSysex(g.writes);

        // Send a Note On and verify write type + API path
        h.transport.handler().runOnLooper(() -> check(h.transport.send(new byte[]{(byte) 0x90, 60, 80}), "send Note On"));
        h.ackAllInFlight(g, ch, 5);
        checkEquals(5, g.writes.size(), "Note On sent");
        BluetoothGatt.WriteRecord noteWrite = g.writes.get(4);
        checkEquals(BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE, noteWrite.writeType, "Note On uses WRITE_TYPE_NO_RESPONSE");
        checkEquals(sdkInt >= 33, noteWrite.api33, "Uses API 33+ overload iff SDK_INT >= 33");
    }

    private static void verifyOnlyWhitelistedConnectSysex(List<BluetoothGatt.WriteRecord> writes) {
        BleMidiCodec.SysExAssembler rx = new BleMidiCodec.SysExAssembler();
        List<byte[]> sysexes = new ArrayList<>();
        for (BluetoothGatt.WriteRecord w : writes) {
            sysexes.addAll(rx.accept(w.packet));
        }
        checkEquals(2, sysexes.size(), "Connect sends exactly 2 SysEx messages");
        check(Arrays.equals(RolandParam.read(RolandParam.MASTER_VOLUME), sysexes.get(0)),
                "1st connect SysEx is read-only MASTER_VOLUME RQ1");
        check(Arrays.equals(RolandParam.read(RolandParam.MASTER_VOLUME_LIMIT), sysexes.get(1)),
                "2nd connect SysEx is read-only MASTER_VOLUME_LIMIT RQ1");
    }

    private static void testWriteWithResponseCallbackOrderingAndPacing(int sdkInt) {
        int props = BluetoothGattCharacteristic.PROPERTY_READ
                | BluetoothGattCharacteristic.PROPERTY_WRITE
                | BluetoothGattCharacteristic.PROPERTY_NOTIFY;
        Harness h = new Harness(sdkInt);
        List<byte[]> submittedNotes = new ArrayList<>();
        h.transport.setSubmittedObserver(msg -> submittedNotes.add(msg.clone()));

        BluetoothGatt g = h.connectUntilReady(props);
        BluetoothGattCharacteristic ch = g.getService(SERVICE).getCharacteristic(MIDI);
        checkEquals(BluetoothMidiTransport.WriteMode.DEFAULT, h.transport.activeWriteMode(), "Selects WriteMode.DEFAULT");
        check(hasLogContaining("write_type=DEFAULT"), "Logs DEFAULT write type");

        // Packet 1 of MASTER_VOLUME RQ1 is immediately in flight; packets 2..4 must wait for callback!
        checkEquals(1, g.writes.size(), "Only 1 write in flight before callback");
        checkEquals(BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT, g.writes.get(0).writeType, "Connect RQ1 uses WRITE_TYPE_DEFAULT");
        checkEquals(sdkInt >= 33, g.writes.get(0).api33, "Uses expected API level path");
        h.transport.handler().advanceBy(100);
        checkEquals(1, g.writes.size(), "Must NOT start 2nd write while 1st write-with-response is unacknowledged");

        // Drain all 4 initial RQ1 packets with slow 30ms responses
        h.ackAllInFlight(g, ch, 30);
        checkEquals(4, g.writes.size(), "All 4 initial RQ1 packets completed in order");
        verifyOnlyWhitelistedConnectSysex(g.writes);
        checkEquals(0, submittedNotes.size(), "SysEx does not invoke channel submittedObserver");

        // Now enqueue 6 channel messages (note 0 goes immediately as packet A; notes 1..5 wait while A is in flight,
        // so packet B batches 4 notes [1..4] into 17 bytes <= 20-byte MTU, and packet C carries note 5)
        int baseWrites = g.writes.size();
        h.transport.handler().runOnLooper(() -> {
            for (int i = 0; i < 6; i++) {
                check(h.transport.send(new byte[]{(byte) 0x90, (byte) (60 + i), 70}), "enqueue note " + i);
            }
        });
        // Immediately after enqueue: packet A (note 0) is in flight; notes 1..5 must wait
        checkEquals(baseWrites + 1, g.writes.size(), "Only packet A submitted while awaiting response");
        checkEquals(1, submittedNotes.size(), "submittedObserver sees note 0 immediately");

        // Enqueue user volume write (CONNECTION + MASTER_VOLUME DT1) while packet A is in flight
        h.transport.writeMasterVolume(42);
        h.transport.handler().advanceBy(4); // fast 4ms callback
        // Packet A still in flight -> no overlap
        checkEquals(baseWrites + 1, g.writes.size(), "Still waiting for packet A response");

        // Acknowledge packet A at t+4ms (< 12ms pacing interval!): packet B must wait until t+12ms!
        long packetAAt = g.writes.get(baseWrites).atMs;
        g.emitCharacteristicWrite(ch, BluetoothGatt.GATT_SUCCESS);
        h.transport.handler().advanceBy(1);
        checkEquals(baseWrites + 1, g.writes.size(), "Fast ack respects 12ms minimum write interval");
        h.transport.handler().advanceTo(packetAAt + 12);
        checkEquals(baseWrites + 2, g.writes.size(), "Packet B (4 batched notes) submitted at 12ms pacing mark");
        checkEquals(5, submittedNotes.size(), "submittedObserver now has notes 0..4");

        // Acknowledge packet B after 35ms (slower than 12ms pacing) -> packet C (note 5) submits immediately
        g.emitCharacteristicWriteDelayed(ch, BluetoothGatt.GATT_SUCCESS, 35);
        h.transport.handler().advanceBy(35);
        checkEquals(baseWrites + 3, g.writes.size(), "Packet C (note 5) submitted immediately after slow 35ms response");
        checkEquals(6, submittedNotes.size(), "submittedObserver now has all 6 notes");

        // Queue a channel message that will be discarded, plus a cleanup Note Off after discardPending
        h.transport.handler().runOnLooper(() -> {
            check(h.transport.send(new byte[]{(byte) 0x90, 72, 90}), "queued note to discard");
            h.transport.discardPending();
            check(h.transport.sendCleanup(new byte[]{(byte) 0x80, 60, 0}), "cleanup Note Off");
        });

        // Drain remaining writes with 35ms responses (slower than 12ms pacing)
        h.ackAllInFlight(g, ch, 35);

        // Verify ALL writes used WRITE_TYPE_DEFAULT and decoded order is exact:
        // [batch1: 60..63], [batch2: 64..65], [SysEx CONNECTION, SysEx MASTER_VOLUME=42], [cleanup Note Off 60]
        // Note 72 was discarded and MUST NOT appear!
        List<int[]> decodedChannel = new ArrayList<>();
        List<byte[]> decodedSysex = new ArrayList<>();
        BleMidiCodec.ChannelDecoder chDec = new BleMidiCodec.ChannelDecoder();
        BleMidiCodec.SysExAssembler sxDec = new BleMidiCodec.SysExAssembler();
        for (int i = baseWrites; i < g.writes.size(); i++) {
            BluetoothGatt.WriteRecord rec = g.writes.get(i);
            checkEquals(BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT, rec.writeType, "Every write uses WRITE_TYPE_DEFAULT");
            if (i > baseWrites) {
                check(rec.atMs - g.writes.get(i - 1).atMs >= 12, "Write spacing >= 12ms");
            }
            chDec.accept(rec.packet, (st, d1, d2) -> decodedChannel.add(new int[]{st, d1, d2}));
            decodedSysex.addAll(sxDec.accept(rec.packet));
        }
        checkEquals(7, decodedChannel.size(), "6 notes + 1 cleanup Note Off (discarded note 72 absent)");
        for (int i = 0; i < 6; i++) {
            checkEquals(0x90, decodedChannel.get(i)[0], "Note On status " + i);
            checkEquals(60 + i, decodedChannel.get(i)[1], "Note pitch order " + i);
        }
        checkEquals(0x80, decodedChannel.get(6)[0], "Final message is cleanup Note Off");
        checkEquals(60, decodedChannel.get(6)[1], "Cleanup Note Off pitch 60");
        checkEquals(2, decodedSysex.size(), "SysEx preserved across discardPending");
        check(Arrays.equals(RolandParam.announceConnection(), decodedSysex.get(0)), "CONNECTION announced before DT1");
        check(Arrays.equals(RolandParam.writeMasterVolume(42), decodedSysex.get(1)), "MASTER_VOLUME=42 DT1 intact");
        checkEquals((long) g.writes.size(), h.transport.transmittedCount(), "transmittedCount matches acked packets");
    }

    private static void testWriteWithResponseErrorCallback() {
        Harness h = new Harness(36);
        BluetoothGatt g = h.connectUntilReady(
                BluetoothGattCharacteristic.PROPERTY_READ
                        | BluetoothGattCharacteristic.PROPERTY_WRITE
                        | BluetoothGattCharacteristic.PROPERTY_NOTIFY);
        BluetoothGattCharacteristic ch = g.getService(SERVICE).getCharacteristic(MIDI);
        checkEquals(1, g.writes.size(), "Initial write in flight");

        // Queue extra notes while in flight
        h.transport.handler().runOnLooper(() -> {
            h.transport.send(new byte[]{(byte) 0x90, 60, 80});
            h.transport.send(new byte[]{(byte) 0x90, 64, 80});
        });

        // Peripheral rejects write with ATT Insufficient Encryption (15)
        g.emitCharacteristicWrite(ch, 15);
        h.transport.handler().advanceBy(10);
        check(!h.transport.isReady(), "Not ready after write error status");
        check(h.transport.isDrained(), "Drained (cleared) after write error");
        check(g.closed, "GATT closed after write error");
        checkEquals(1, g.writes.size(), "Queued messages must not be sent after write error");
        checkEquals(1, h.errors.size(), "Single error emitted");
        checkEquals("Ghi MIDI lỗi 15", h.errors.get(0), "Write error status reported");
        check(hasLogContaining("TX_ERROR write_type=DEFAULT status=15"), "Logs TX_ERROR with write_type and status");

        // Advance well past writeTimeout (2500ms) -> must NOT fire timeout error!
        h.transport.handler().advanceBy(5000);
        checkEquals(1, h.errors.size(), "writeTimeout was cancelled on write error");
    }

    private static void testWriteWithResponseSpuriousAndStaleCallbacksIgnored() {
        Harness h = new Harness(36);
        BluetoothGatt g = h.connectUntilReady(
                BluetoothGattCharacteristic.PROPERTY_READ
                        | BluetoothGattCharacteristic.PROPERTY_WRITE
                        | BluetoothGattCharacteristic.PROPERTY_NOTIFY);
        BluetoothGattCharacteristic ch = g.getService(SERVICE).getCharacteristic(MIDI);
        BluetoothGatt staleGatt = new BluetoothGatt(g.callback, g.handler);
        BluetoothGattCharacteristic wrongChar = new BluetoothGattCharacteristic(OTHER_CHAR, BluetoothGattCharacteristic.PROPERTY_WRITE);

        // Stale GATT and wrong UUID while writing == true must be ignored
        h.transport.handler().post(() -> g.callback.onCharacteristicWrite(staleGatt, ch, 133));
        h.transport.handler().post(() -> g.callback.onCharacteristicWrite(g, wrongChar, 133));
        h.transport.handler().advanceBy(10);
        check(h.transport.isReady(), "Stale/wrong-UUID callbacks must not fail active link");
        checkEquals(1, g.writes.size(), "Still waiting on packet 1");
        checkEquals(0L, h.transport.transmittedCount(), "txCount unchanged");

        // Drain all 4 connect packets normally
        h.ackAllInFlight(g, ch, 20);
        checkEquals(4L, h.transport.transmittedCount(), "4 packets acknowledged");

        // Duplicate callback when !writing must be ignored
        h.transport.handler().post(() -> g.callback.onCharacteristicWrite(g, ch, 133));
        h.transport.handler().advanceBy(10);
        check(h.transport.isReady(), "Spurious callback while idle must be ignored");
        checkEquals(4L, h.transport.transmittedCount(), "txCount unchanged after spurious callback");
        check(h.errors.isEmpty(), "No errors emitted");
    }

    private static void testWriteWithResponseTimeoutAndLateCallback() {
        Harness h = new Harness(36);
        BluetoothGatt g = h.connectUntilReady(
                BluetoothGattCharacteristic.PROPERTY_READ
                        | BluetoothGattCharacteristic.PROPERTY_WRITE
                        | BluetoothGattCharacteristic.PROPERTY_NOTIFY);
        BluetoothGattCharacteristic ch = g.getService(SERVICE).getCharacteristic(MIDI);
        checkEquals(1, g.writes.size(), "Packet 1 in flight");

        // Just before 2500ms timeout: still waiting
        long sentAt = g.writes.get(0).atMs;
        h.transport.handler().advanceTo(sentAt + 2499);
        check(h.transport.isReady(), "Still waiting at 2499ms");
        check(h.errors.isEmpty(), "No timeout error yet");
        checkEquals(1, g.writes.size(), "Packet 2 not sent while packet 1 timed out");

        // Cross 2500ms mark: writeTimeout fires
        h.transport.handler().advanceTo(sentAt + 2500);
        check(!h.transport.isReady(), "Not ready after writeTimeout");
        check(h.transport.isDrained(), "Drained after writeTimeout cleanup");
        check(g.closed, "GATT closed on writeTimeout");
        checkEquals(1, h.errors.size(), "One timeout error");
        checkEquals("Đàn chưa phản hồi lượt ghi MIDI.", h.errors.get(0), "Timeout error message");

        // Late onCharacteristicWrite from timed-out GATT must be ignored
        g.emitCharacteristicWrite(ch, BluetoothGatt.GATT_SUCCESS);
        h.transport.handler().advanceBy(50);
        check(!h.transport.isReady(), "Late callback does not resurrect closed transport");
        checkEquals(1, h.errors.size(), "No extra error from late callback");
        checkEquals(0L, h.transport.transmittedCount(), "Timed-out write not counted as acked");
    }

    private static void testWriteWithResponseDisconnectMidWriteAndReconnectWithController() {
        int props = BluetoothGattCharacteristic.PROPERTY_READ
                | BluetoothGattCharacteristic.PROPERTY_WRITE
                | BluetoothGattCharacteristic.PROPERTY_NOTIFY;
        Build.VERSION.SDK_INT = 36;
        SystemClock.reset();
        Log.clear();
        Context ctx = new Context();
        BluetoothManager mgr = new BluetoothManager();
        BluetoothDevice fp30 = new BluetoothDevice("FP-30", "00:11:22:33:00:F3");
        mgr.adapter.bondedDevices.add(fp30);
        ctx.registerService(BluetoothManager.class, mgr);

        List<String> errLog = new ArrayList<>();
        List<String> playStates = new ArrayList<>();
        PlaybackController[] ctrlHolder = new PlaybackController[1];
        BluetoothMidiTransport tx = new BluetoothMidiTransport(ctx, new BluetoothMidiTransport.Listener() {
            private boolean wasReady;
            @Override public void onState(String state, boolean ready) {
                if (ready && !wasReady && ctrlHolder[0] != null) ctrlHolder[0].connectionReady();
                wasReady = ready;
            }
            @Override public void onError(String message) {
                wasReady = false;
                errLog.add(message);
                if (ctrlHolder[0] != null) ctrlHolder[0].connectionLost();
            }
        });
        PlaybackController ctrl = new PlaybackController(tx, (state, playing, pos, dur) -> playStates.add(state));
        ctrlHolder[0] = ctrl;

        // First connection (WRITE_TYPE_DEFAULT only)
        fp30.onConnect = g -> {
            g.services = midiServices(props);
            g.emitConnectionState(BluetoothGatt.GATT_SUCCESS, BluetoothProfile.STATE_CONNECTED);
        };
        tx.connectExisting();
        tx.handler().advanceBy(10);
        BluetoothGatt g1 = fp30.openedGatts.get(0);
        g1.emitServicesDiscovered(BluetoothGatt.GATT_SUCCESS);
        tx.handler().advanceBy(10);
        BluetoothGattCharacteristic ch1 = g1.getService(SERVICE).getCharacteristic(MIDI);
        g1.emitDescriptorWrite(ch1.getDescriptor(CCCD), BluetoothGatt.GATT_SUCCESS);
        tx.handler().advanceBy(1);
        check(tx.isReady(), "Initial WRITE_TYPE_DEFAULT connection ready");

        // Drain initial 4 RQ1 packets
        int guard = 0;
        while (!tx.isDrained()) {
            if (++guard > 50) throw new AssertionError("Did not drain initial RQ1s");
            if (g1.inFlightWrite) g1.emitCharacteristicWriteDelayed(ch1, BluetoothGatt.GATT_SUCCESS, 20);
            tx.handler().advanceBy(25);
        }
        checkEquals(4, g1.writes.size(), "4 connect RQ1 packets drained");

        // Play the real demo.mid (starts with Note On C4=60 at t=0)
        Performance perf;
        try {
            perf = Performance.fromSong(MidiFile.parse(Files.readAllBytes(Paths.get("app/src/main/assets/demo.mid"))));
        } catch (Exception e) {
            throw new AssertionError("Failed to parse demo.mid", e);
        }
        ctrl.play(perf, 0);
        tx.handler().advanceBy(5);

        // Note On C4 is now IN FLIGHT (unacknowledged write-with-response!)
        checkEquals(5, g1.writes.size(), "Note On C4 submitted with WRITE_TYPE_DEFAULT");
        checkEquals(BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT, g1.writes.get(4).writeType, "Note On used WRITE_TYPE_DEFAULT");
        check(g1.inFlightWrite, "Note On write is still awaiting response");

        // Link drops mid-write!
        g1.emitConnectionState(BluetoothGatt.GATT_SUCCESS, BluetoothProfile.STATE_DISCONNECTED);
        tx.handler().advanceBy(10);
        check(!tx.isReady(), "Not ready after disconnect mid-write");
        check(tx.isDrained(), "Transport drained/cleared after disconnect");
        check(g1.closed, "Old GATT closed");
        checkEquals(1, errLog.size(), "Single disconnect error");
        check(playStates.contains(PlaybackController.STATE_INTERRUPTED), "Controller paused in STATE_INTERRUPTED");

        // Advance past 2500ms -> writeTimeout MUST NOT fire!
        tx.handler().advanceBy(5000);
        checkEquals(1, errLog.size(), "No spurious writeTimeout after disconnect");

        // Reconnect cleanly on fresh GATT
        tx.connectExisting();
        tx.handler().advanceBy(10);
        BluetoothGatt g2 = fp30.openedGatts.get(1);
        g2.emitServicesDiscovered(BluetoothGatt.GATT_SUCCESS);
        tx.handler().advanceBy(10);
        BluetoothGattCharacteristic ch2 = g2.getService(SERVICE).getCharacteristic(MIDI);
        g2.emitDescriptorWrite(ch2.getDescriptor(CCCD), BluetoothGatt.GATT_SUCCESS);
        tx.handler().advanceBy(1);
        check(tx.isReady(), "Reconnected with WRITE_TYPE_DEFAULT");
        check(playStates.contains(PlaybackController.STATE_RECONNECTED), "Controller entered STATE_RECONNECTED");

        // Drain reconnect RQ1s + cleanup Note Off 60 + Sustain Off CC64
        guard = 0;
        while (!tx.isDrained()) {
            if (++guard > 100) throw new AssertionError("Did not drain reconnect cleanup");
            if (g2.inFlightWrite) g2.emitCharacteristicWriteDelayed(ch2, BluetoothGatt.GATT_SUCCESS, 20);
            tx.handler().advanceBy(25);
        }
        // Verify cleanup Note Off 60 and CC64=0 were transmitted on g2 with WRITE_TYPE_DEFAULT
        List<int[]> reconnectChannel = new ArrayList<>();
        BleMidiCodec.ChannelDecoder dec = new BleMidiCodec.ChannelDecoder();
        for (BluetoothGatt.WriteRecord rec : g2.writes) {
            checkEquals(BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT, rec.writeType, "Reconnect writes use WRITE_TYPE_DEFAULT");
            dec.accept(rec.packet, (st, d1, d2) -> reconnectChannel.add(new int[]{st, d1, d2}));
        }
        boolean sawNoteOff60 = false, sawSustainOff = false;
        for (int[] m : reconnectChannel) {
            if (m[0] == 0x80 && m[1] == 60 && m[2] == 0) sawNoteOff60 = true;
            if (m[0] == 0xb0 && m[1] == 64 && m[2] == 0) sawSustainOff = true;
        }
        check(sawNoteOff60, "Reconnect cleanup sent Note Off 60 for key submitted before disconnect");
        check(sawSustainOff, "Reconnect cleanup sent Sustain Off CC64=0");
        tx.close();
        tx.handler().advanceBy(10);
    }

    private static void testWriteRejectedByAndroidStatusCode() {
        Harness h = new Harness(36);
        BluetoothGatt g = h.connectUntilReady(
                BluetoothGattCharacteristic.PROPERTY_READ
                        | BluetoothGattCharacteristic.PROPERTY_WRITE
                        | BluetoothGattCharacteristic.PROPERTY_NOTIFY);
        BluetoothGattCharacteristic ch = g.getService(SERVICE).getCharacteristic(MIDI);
        h.ackAllInFlight(g, ch, 15);

        g.writeCharacteristicStatus = BluetoothStatusCodes.ERROR_GATT_WRITE_NOT_ALLOWED;
        h.transport.handler().runOnLooper(() -> {
            boolean ok = h.transport.send(new byte[]{(byte) 0x90, 60, 80});
            check(!ok, "send returns false when Android rejects write");
        });
        check(!h.transport.isReady(), "Not ready after Android write rejection");
        check(g.closed, "GATT closed on write rejection");
        checkEquals(1, h.errors.size(), "Single rejection error");
        checkEquals("Android từ chối lượt ghi MIDI.", h.errors.get(0), "Rejection error message");
        check(hasLogContaining("TX_REJECTED write_type=DEFAULT status=200"), "Logs TX_REJECTED with status 200");
    }

    private static void testCloseMidWriteCleansUp() {
        Harness h = new Harness(36);
        BluetoothGatt g = h.connectUntilReady(
                BluetoothGattCharacteristic.PROPERTY_READ
                        | BluetoothGattCharacteristic.PROPERTY_WRITE
                        | BluetoothGattCharacteristic.PROPERTY_NOTIFY);
        checkEquals(1, g.writes.size(), "Write in flight");
        h.transport.close();
        h.transport.handler().advanceBy(10);
        check(!h.transport.isReady(), "Not ready after close");
        check(h.transport.isDrained(), "Drained after close");
        check(g.closed, "GATT closed on close()");
        // Advancing past 2500ms must not fire writeTimeout
        h.transport.handler().advanceBy(5000);
        check(h.errors.isEmpty(), "No errors fired after close()");
    }

    private static void testDisconnectDuringRediscoveryCancelsRetry() {
        Harness h = new Harness(36);
        BluetoothGatt g = h.connectAndDiscover(Collections.emptyList());
        checkEquals(1, g.discoverCalls, "Initial discovery called");
        check(h.errors.isEmpty(), "Waiting for bounded rediscovery retry");

        // Disconnect arrives at +100ms before the 500ms retry fires
        h.transport.handler().advanceBy(100);
        g.emitConnectionState(BluetoothGatt.GATT_SUCCESS, BluetoothProfile.STATE_DISCONNECTED);
        h.transport.handler().advanceBy(10);
        check(g.closed, "GATT closed on disconnect during rediscovery");
        checkEquals(1, h.errors.size(), "Single disconnect error");

        // Advance past 500ms retry mark -> must NOT call discoverServices again
        h.transport.handler().advanceBy(1000);
        checkEquals(1, g.discoverCalls, "Rediscovery timer cancelled on disconnect");
        checkEquals(1, h.errors.size(), "No extra error after disconnect");
    }

    private static void testConnectionTimeoutAndLateDiscoveryIgnored() {
        Harness h = new Harness(36);
        h.fp30.onConnect = g -> {
            g.services = midiServices(BluetoothGattCharacteristic.PROPERTY_WRITE | BluetoothGattCharacteristic.PROPERTY_NOTIFY);
            g.emitConnectionState(BluetoothGatt.GATT_SUCCESS, BluetoothProfile.STATE_CONNECTED);
        };
        h.transport.connectExisting();
        h.transport.handler().advanceBy(10);
        BluetoothGatt g = h.fp30.openedGatts.get(0);
        // Never deliver onServicesDiscovered -> 15s connectionTimeout fires
        h.transport.handler().advanceBy(15_000);
        check(!h.transport.isReady(), "Not ready after connectionTimeout");
        check(g.closed, "GATT closed on connectionTimeout");
        checkEquals(1, h.errors.size(), "Single connectionTimeout error");

        // Late onServicesDiscovered from closed GATT must be ignored
        g.emitServicesDiscovered(BluetoothGatt.GATT_SUCCESS);
        h.transport.handler().advanceBy(50);
        check(!h.transport.isReady(), "Late discovery cannot resurrect timed-out connection");
        checkEquals(0, g.descriptorWriteCalls, "Late discovery must not write CCCD");
    }

    private static void testDuplicateServiceUuidSelectsOneWithMidiCharacteristic() {
        Harness h = new Harness(36);
        BluetoothGattService emptyMidiSvc = new BluetoothGattService(SERVICE);
        BluetoothGattDescriptor cccd = new BluetoothGattDescriptor(CCCD);
        BluetoothGattCharacteristic ch = new BluetoothGattCharacteristic(MIDI,
                BluetoothGattCharacteristic.PROPERTY_WRITE | BluetoothGattCharacteristic.PROPERTY_NOTIFY)
                .addDescriptor(cccd);
        BluetoothGattService realMidiSvc = new BluetoothGattService(SERVICE).addCharacteristic(ch);
        BluetoothGatt g = h.connectAndDiscover(Arrays.asList(emptyMidiSvc, realMidiSvc));
        checkEquals(1, g.descriptorWriteCalls, "Selected duplicate service entry that contains MIDI characteristic");
        g.emitDescriptorWrite(cccd, BluetoothGatt.GATT_SUCCESS);
        h.transport.handler().advanceBy(1);
        check(h.transport.isReady(), "Ready with duplicate-UUID service containing MIDI characteristic");
        checkEquals(BluetoothMidiTransport.WriteMode.DEFAULT, h.transport.activeWriteMode(), "Resolved WriteMode.DEFAULT");
    }

    private static void testDiscoveryAndCccdErrorPaths() {
        // 1) Non-zero discovery status
        Harness h1 = new Harness(36);
        h1.fp30.onConnect = g -> g.emitConnectionState(BluetoothGatt.GATT_SUCCESS, BluetoothProfile.STATE_CONNECTED);
        h1.transport.connectExisting();
        h1.transport.handler().advanceBy(10);
        h1.fp30.openedGatts.get(0).emitServicesDiscovered(129);
        h1.transport.handler().advanceBy(10);
        checkEquals(Collections.singletonList("Đọc dịch vụ lỗi 129"), h1.errors, "Non-zero discovery status");
        check(hasLogContaining("DISCOVERY_ERROR status=129"), "Logs DISCOVERY_ERROR");

        // 2) Missing CCCD descriptor
        Harness h2 = new Harness(36);
        BluetoothGattService noCccdSvc = new BluetoothGattService(SERVICE)
                .addCharacteristic(new BluetoothGattCharacteristic(MIDI, BluetoothGattCharacteristic.PROPERTY_WRITE));
        h2.connectAndDiscover(Collections.singletonList(noCccdSvc));
        checkEquals(Collections.singletonList("Chưa đăng ký được thông báo MIDI."), h2.errors, "Missing CCCD error");
        check(hasLogContaining("DISCOVERY_FAILED reason=missing_cccd"), "Logs missing_cccd");

        // 3) Non-zero onDescriptorWrite status
        Harness h3 = new Harness(36);
        BluetoothGatt g3 = h3.connectAndDiscover(midiServices(BluetoothGattCharacteristic.PROPERTY_WRITE | BluetoothGattCharacteristic.PROPERTY_NOTIFY));
        BluetoothGattDescriptor cccd3 = g3.getService(SERVICE).getCharacteristic(MIDI).getDescriptor(CCCD);
        g3.emitDescriptorWrite(cccd3, 133);
        h3.transport.handler().advanceBy(10);
        checkEquals(Collections.singletonList("Đăng ký MIDI lỗi 133"), h3.errors, "CCCD write error status");
        check(hasLogContaining("CCCD_WRITE_ERROR status=133"), "Logs CCCD_WRITE_ERROR");
    }

    private static void testBaselineConnectExistingNeverScans() {
        Harness h = new Harness(36);
        h.manager.adapter.bondedDevices.clear();
        h.transport.connectExisting();
        h.transport.handler().advanceBy(100);
        check(!h.transport.isScanning(), "Baseline connectExisting must never start scanning");
        checkEquals(0, h.manager.adapter.scanner.startCalls, "Zero scanner.startScan calls on baseline connectExisting");
        checkEquals(1, h.errors.size(), "Baseline fails when no bonded/connected FP-30");
        checkEquals("Chưa thấy FP-30 trong thiết bị đã ghép đôi hoặc đang kết nối.", h.errors.get(0), "Baseline missing-device message");
    }

    private static void testConnectWithoutScanPermission() {
        // 1) No bonded FP-30 + BLUETOOTH_SCAN denied -> clear permission message, zero scan
        Harness h1 = new Harness(36);
        h1.manager.adapter.bondedDevices.clear();
        h1.transport.connectExistingWithoutScanPermission();
        h1.transport.handler().advanceBy(100);
        checkEquals(0, h1.manager.adapter.scanner.startCalls, "No scan when scan permission denied");
        checkEquals(1, h1.errors.size(), "Single error reported");
        checkEquals("Chưa thấy FP-30 đã ghép đôi và chưa có quyền quét BLE-MIDI.", h1.errors.get(0), "Scan permission denied message");

        // 2) Bonded FP-30 still connects cleanly even when BLUETOOTH_SCAN is denied
        Harness h2 = new Harness(36);
        h2.fp30.onConnect = g -> {
            g.services = midiServices(BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE | BluetoothGattCharacteristic.PROPERTY_NOTIFY);
            g.emitConnectionState(BluetoothGatt.GATT_SUCCESS, BluetoothProfile.STATE_CONNECTED);
        };
        h2.transport.connectExistingWithoutScanPermission();
        h2.transport.handler().advanceBy(10);
        BluetoothGatt g2 = h2.fp30.openedGatts.get(0);
        g2.emitServicesDiscovered(BluetoothGatt.GATT_SUCCESS);
        h2.transport.handler().advanceBy(10);
        g2.emitDescriptorWrite(g2.getService(SERVICE).getCharacteristic(MIDI).getDescriptor(CCCD), BluetoothGatt.GATT_SUCCESS);
        h2.transport.handler().advanceBy(10);
        check(h2.transport.isReady(), "Existing bonded FP-30 connects without BLUETOOTH_SCAN");
        checkEquals(0, h2.manager.adapter.scanner.startCalls, "No scan needed when bonded FP-30 connects");

        // 3) SecurityException thrown by startScan -> clean failure and cleanup
        Harness h3 = new Harness(36);
        h3.manager.adapter.bondedDevices.clear();
        h3.manager.adapter.scanner.throwSecurityOnStart = true;
        h3.transport.connectWithScan();
        h3.transport.handler().advanceBy(10);
        check(!h3.transport.isScanning(), "Scanning cleared on SecurityException");
        check(hasLogContaining("SCAN_PERMISSION_DENIED"), "Logs SCAN_PERMISSION_DENIED");
        checkEquals(1, h3.errors.size(), "Single permission error");
        check(h3.errors.get(0).contains("quyền"), "Permission error message shown");
    }

    private static void testUserConnectScanMatchesUniqueFp30AndRequiresRealDiscovery() {
        Harness h = new Harness(36);
        h.manager.adapter.bondedDevices.clear();
        h.transport.connectWithScan();
        h.transport.handler().advanceBy(10);

        BluetoothLeScanner scanner = h.manager.adapter.scanner;
        check(h.transport.isScanning(), "Transport is scanning");
        check(scanner.active, "BluetoothLeScanner active");
        checkEquals(1, scanner.startCalls, "Exactly 1 startScan call");
        checkEquals(1, scanner.lastFilters.size(), "Exactly 1 ScanFilter");
        checkEquals(new ParcelUuid(SERVICE), scanner.lastFilters.get(0).getServiceUuid(), "ScanFilter strictly filters BLE-MIDI UUID");
        check(hasLogContaining("SCAN_START filter_service=" + SERVICE), "Logs SCAN_START");

        // Non-matching devices must be ignored (wrong name, FP-30X, wrong service UUID, unnamed)
        BluetoothDevice otherPiano = new BluetoothDevice("FP-30X", "AA:BB:CC:DD:EE:01");
        BluetoothDevice hidOnly = new BluetoothDevice("FP-30", "AA:BB:CC:DD:EE:02");
        BluetoothDevice unnamed = new BluetoothDevice(null, "AA:BB:CC:DD:EE:03");
        scanner.activeCallback.onScanResult(1, new ScanResult(otherPiano,
                new ScanRecord("FP-30X", Collections.singletonList(new ParcelUuid(SERVICE)))));
        scanner.activeCallback.onScanResult(1, new ScanResult(hidOnly,
                new ScanRecord("FP-30", Collections.singletonList(new ParcelUuid(HID_SERVICE)))));
        scanner.activeCallback.onScanResult(1, new ScanResult(unnamed,
                new ScanRecord(null, Collections.singletonList(new ParcelUuid(SERVICE)))));
        h.transport.handler().advanceBy(100);
        check(h.transport.isScanning(), "Still scanning after non-matching adverts");
        checkEquals(0, otherPiano.openedGatts.size(), "FP-30X ignored");
        checkEquals(0, hidOnly.openedGatts.size(), "HID-only advert ignored");

        // Unbonded FP-30 (device.getName() is null, ScanRecord carries "FP-30" + BLE-MIDI UUID)
        BluetoothDevice unbondedFp30 = new BluetoothDevice(null, "AA:BB:CC:DD:00:F3");
        unbondedFp30.onConnect = g -> {
            g.services = midiServices(BluetoothGattCharacteristic.PROPERTY_READ
                    | BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE
                    | BluetoothGattCharacteristic.PROPERTY_NOTIFY);
            g.emitConnectionState(BluetoothGatt.GATT_SUCCESS, BluetoothProfile.STATE_CONNECTED);
        };
        ScanResult match = new ScanResult(unbondedFp30,
                new ScanRecord("FP-30", Collections.singletonList(new ParcelUuid(SERVICE))));
        scanner.activeCallback.onScanResult(1, match);
        // Duplicate advert from same address must not look ambiguous
        scanner.activeCallback.onScanResult(1, match);
        h.transport.handler().advanceBy(10);
        check(hasLogContaining("SCAN_MATCH device=FP-30 candidates=1"), "Logs SCAN_MATCH");
        check(!h.transport.isReady(), "Scan match alone must NOT mark transport ready");
        checkEquals(0, unbondedFp30.openedGatts.size(), "Waits settle window to guard against ambiguity");

        // Advance settle window (1000ms) -> scan stops and GATT opens
        h.transport.handler().advanceBy(BluetoothMidiTransport.SCAN_SETTLE_MS);
        check(!h.transport.isScanning(), "Scanning stopped after unique match settled");
        check(!scanner.active, "BluetoothLeScanner stopped");
        checkEquals(1, scanner.stopCalls, "stopScan called once");
        check(hasLogContaining("SCAN_STOP reason=matched"), "Logs SCAN_STOP reason=matched");
        check(hasLogContaining("CONNECT device=FP-30 source=scan"), "Logs CONNECT source=scan");
        checkEquals(1, unbondedFp30.openedGatts.size(), "Opened GATT to matched FP-30");
        check(!h.transport.isReady(), "Still not ready before real GATT discovery + CCCD");

        BluetoothGatt gatt = unbondedFp30.openedGatts.get(0);
        gatt.emitServicesDiscovered(BluetoothGatt.GATT_SUCCESS);
        h.transport.handler().advanceBy(10);
        check(!h.transport.isReady(), "Still not ready before CCCD ack");
        BluetoothGattCharacteristic ch = gatt.getService(SERVICE).getCharacteristic(MIDI);
        gatt.emitDescriptorWrite(ch.getDescriptor(CCCD), BluetoothGatt.GATT_SUCCESS);
        h.transport.handler().advanceBy(10);
        check(h.transport.isReady(), "Ready only after real GATT discovery and CCCD");
        check(hasLogContaining("READY device=FP-30 source=scan write_type=NO_RESPONSE"), "Logs READY source=scan");

        // Drain initial whitelisted read-only RQ1s, then advance past original 6000ms scan timeout
        h.ackAllInFlight(gatt, ch, 10);
        verifyOnlyWhitelistedConnectSysex(gatt.writes);
        h.transport.handler().advanceBy(BluetoothMidiTransport.SCAN_TIMEOUT_MS);
        check(h.transport.isReady(), "Scan timeout was cancelled on match");
        check(h.errors.isEmpty(), "No errors on clean scan-to-ready path");
    }

    private static void testScanMatchStillFailsIfRealDiscoveryMissingMidiService() {
        Harness h = new Harness(36);
        h.manager.adapter.bondedDevices.clear();
        h.transport.connectWithScan();
        h.transport.handler().advanceBy(10);

        BluetoothDevice fakeFp30 = new BluetoothDevice("FP-30", "AA:BB:CC:DD:00:11");
        fakeFp30.onConnect = g -> {
            g.services = Collections.singletonList(new BluetoothGattService(HID_SERVICE));
            g.emitConnectionState(BluetoothGatt.GATT_SUCCESS, BluetoothProfile.STATE_CONNECTED);
        };
        h.manager.adapter.scanner.activeCallback.onScanResult(1, new ScanResult(fakeFp30,
                new ScanRecord("FP-30", Collections.singletonList(new ParcelUuid(SERVICE)))));
        h.transport.handler().advanceBy(BluetoothMidiTransport.SCAN_SETTLE_MS + 20);
        BluetoothGatt g = fakeFp30.openedGatts.get(0);
        g.emitServicesDiscovered(BluetoothGatt.GATT_SUCCESS);
        h.transport.handler().advanceBy(510); // bounded rediscovery retry
        g.emitServicesDiscovered(BluetoothGatt.GATT_SUCCESS);
        h.transport.handler().advanceBy(10);

        check(!h.transport.isReady(), "Must not become ready when real discovery lacks BLE-MIDI");
        check(!h.transport.isScanning(), "Must not loop back into a second scan");
        checkEquals(1, h.manager.adapter.scanner.startCalls, "At most 1 scan per connect attempt");
        checkEquals(Collections.singletonList("Thiết bị không có dịch vụ BLE-MIDI."), h.errors, "Fails cleanly on missing BLE-MIDI");
    }

    private static void testScanAmbiguousTwoFp30StopsImmediately() {
        Harness h = new Harness(36);
        h.manager.adapter.bondedDevices.clear();
        h.transport.connectWithScan();
        h.transport.handler().advanceBy(10);

        BluetoothDevice fp1 = new BluetoothDevice("FP-30", "AA:BB:CC:DD:00:01");
        BluetoothDevice fp2 = new BluetoothDevice("FP-30", "AA:BB:CC:DD:00:02");
        BluetoothLeScanner scanner = h.manager.adapter.scanner;
        scanner.activeCallback.onScanResult(1, new ScanResult(fp1,
                new ScanRecord("FP-30", Collections.singletonList(new ParcelUuid(SERVICE)))));
        h.transport.handler().advanceBy(200);
        scanner.activeCallback.onScanResult(1, new ScanResult(fp2,
                new ScanRecord("FP-30", Collections.singletonList(new ParcelUuid(SERVICE)))));
        h.transport.handler().advanceBy(10);

        check(!h.transport.isScanning(), "Scan stopped immediately on 2nd FP-30");
        check(!scanner.active, "Scanner stopped");
        checkEquals(1, scanner.stopCalls, "stopScan called once");
        checkEquals(0, fp1.openedGatts.size(), "Must not connect to ambiguous FP-30 #1");
        checkEquals(0, fp2.openedGatts.size(), "Must not connect to ambiguous FP-30 #2");
        check(hasLogContaining("SCAN_AMBIGUOUS candidates=2"), "Logs SCAN_AMBIGUOUS");
        check(hasLogContaining("SCAN_STOP reason=ambiguous"), "Logs SCAN_STOP reason=ambiguous");
        checkEquals(Collections.singletonList("Tìm thấy nhiều FP-30 gần đây. Chỉ bật một đàn rồi thử lại."), h.errors, "Ambiguity error");
    }

    private static void testScanTimeoutStopsCleanly() {
        Harness h = new Harness(36);
        h.manager.adapter.bondedDevices.clear();
        long startAt = SystemClock.uptimeMillis();
        h.transport.connectWithScan();
        h.transport.handler().advanceBy(1);
        BluetoothLeScanner scanner = h.manager.adapter.scanner;

        h.transport.handler().advanceTo(startAt + BluetoothMidiTransport.SCAN_TIMEOUT_MS - 1);
        check(h.transport.isScanning(), "Still scanning 1ms before timeout");
        check(h.errors.isEmpty(), "No timeout error yet");

        h.transport.handler().advanceTo(startAt + BluetoothMidiTransport.SCAN_TIMEOUT_MS);
        check(!h.transport.isScanning(), "Scanning stopped at timeout");
        check(!scanner.active, "BluetoothLeScanner stopped at timeout");
        checkEquals(1, scanner.stopCalls, "stopScan called at timeout");
        check(hasLogContaining("SCAN_TIMEOUT candidates=0"), "Logs SCAN_TIMEOUT");
        check(hasLogContaining("SCAN_STOP reason=timeout"), "Logs SCAN_STOP reason=timeout");
        checkEquals(1, h.errors.size(), "Single timeout error");
        check(h.errors.get(0).contains("Không tìm thấy FP-30"), "Timeout error explains FP-30 BLE-MIDI mode");
    }

    private static void testScanCancelAndStaleCallbackRace() {
        Harness h = new Harness(36);
        h.manager.adapter.bondedDevices.clear();
        h.transport.connectWithScan();
        h.transport.handler().advanceBy(10);

        BluetoothLeScanner scanner = h.manager.adapter.scanner;
        ScanCallback staleCb = scanner.activeCallback;
        check(h.transport.isScanning(), "Scanning active before cancel");

        // Cancel scan (user tap or Activity.onStop -> onHidden)
        h.transport.cancelScan();
        h.transport.handler().advanceBy(10);
        check(!h.transport.isScanning(), "Scanning false after cancelScan");
        check(!scanner.active, "Scanner stopped on cancelScan");
        checkEquals(1, scanner.stopCalls, "stopScan called on cancelScan");
        check(hasLogContaining("SCAN_STOP reason=cancelled"), "Logs SCAN_STOP reason=cancelled");
        check(h.errors.isEmpty(), "cancelScan does not trigger error");

        // Stale callbacks from cancelled scan MUST be ignored
        BluetoothDevice staleDev = new BluetoothDevice("FP-30", "AA:BB:CC:DD:00:99");
        staleCb.onScanResult(1, new ScanResult(staleDev,
                new ScanRecord("FP-30", Collections.singletonList(new ParcelUuid(SERVICE)))));
        staleCb.onScanFailed(3);
        h.transport.handler().advanceBy(BluetoothMidiTransport.SCAN_TIMEOUT_MS + 1000);
        checkEquals(0, staleDev.openedGatts.size(), "Stale onScanResult ignored after cancel");
        check(h.errors.isEmpty(), "Stale onScanFailed ignored after cancel");

        // Start a 2nd scan, verify stale callback from 1st scan still cannot inject into 2nd scan
        h.transport.connectWithScan();
        h.transport.handler().advanceBy(10);
        check(h.transport.isScanning(), "2nd scan active");
        staleCb.onScanResult(1, new ScanResult(staleDev,
                new ScanRecord("FP-30", Collections.singletonList(new ParcelUuid(SERVICE)))));
        h.transport.handler().advanceBy(BluetoothMidiTransport.SCAN_SETTLE_MS + 50);
        checkEquals(0, staleDev.openedGatts.size(), "1st scan callback cannot poison 2nd scan");
        h.transport.cancelScan();
        h.transport.handler().advanceBy(10);

        // cancelScan while already READY must be a no-op (background playback stays alive)
        Harness hReady = new Harness(36);
        BluetoothGatt gReady = hReady.connectUntilReady(
                BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE | BluetoothGattCharacteristic.PROPERTY_NOTIFY);
        hReady.transport.cancelScan();
        hReady.transport.handler().advanceBy(10);
        check(hReady.transport.isReady(), "cancelScan on backgrounding must not disturb ready connection");
        check(!gReady.closed, "GATT stays open on cancelScan when ready");
    }

    private static void testScanErrorCallbackStopsCleanly() {
        Harness h = new Harness(36);
        h.manager.adapter.bondedDevices.clear();
        h.transport.connectWithScan();
        h.transport.handler().advanceBy(10);
        BluetoothLeScanner scanner = h.manager.adapter.scanner;
        scanner.activeCallback.onScanFailed(2);
        h.transport.handler().advanceBy(10);
        check(!h.transport.isScanning(), "Scanning stopped on onScanFailed");
        check(!scanner.active, "Scanner stopped");
        check(hasLogContaining("SCAN_ERROR code=2"), "Logs SCAN_ERROR");
        check(hasLogContaining("SCAN_STOP reason=error_2"), "Logs SCAN_STOP reason=error_2");
        checkEquals(Collections.singletonList("Không quét được BLE-MIDI (mã 2)."), h.errors, "Scan failure error");
    }

    private static void testScanCloseStopsScannerAndTimers() {
        Harness h = new Harness(36);
        h.manager.adapter.bondedDevices.clear();
        h.transport.connectWithScan();
        h.transport.handler().advanceBy(10);
        BluetoothLeScanner scanner = h.manager.adapter.scanner;
        check(scanner.active, "Scanner active before close");

        h.transport.close();
        h.transport.handler().advanceBy(10);
        check(!h.transport.isScanning(), "Scanning false after close");
        check(!scanner.active, "Scanner stopped on close");
        check(hasLogContaining("SCAN_STOP reason=closed"), "Logs SCAN_STOP reason=closed");
        h.transport.handler().advanceBy(10_000);
        check(h.errors.isEmpty(), "No timeout error after close");
    }

    private static void testExistingHidOnlyFallsBackOnceToScan() {
        Harness h = new Harness(36);
        // Existing bonded FP-30 only exposes HID (0x1812), missing BLE-MIDI (0x03b80e5a)
        h.fp30.onConnect = g -> {
            g.services = Collections.singletonList(new BluetoothGattService(HID_SERVICE));
            g.emitConnectionState(BluetoothGatt.GATT_SUCCESS, BluetoothProfile.STATE_CONNECTED);
        };
        h.transport.connectWithScan();
        h.transport.handler().advanceBy(10);
        BluetoothGatt hidGatt = h.fp30.openedGatts.get(0);
        hidGatt.emitServicesDiscovered(BluetoothGatt.GATT_SUCCESS);
        h.transport.handler().advanceBy(510); // bounded rediscovery retry
        hidGatt.emitServicesDiscovered(BluetoothGatt.GATT_SUCCESS);
        h.transport.handler().advanceBy(10);

        check(hidGatt.closed, "Old HID-only GATT closed before scan fallback");
        check(hasLogContaining("DISCOVERY_FALLBACK_SCAN reason=missing_service"), "Logs DISCOVERY_FALLBACK_SCAN");
        check(h.transport.isScanning(), "Entered bounded BLE-MIDI scan fallback");
        checkEquals(1, h.manager.adapter.scanner.startCalls, "Started single fallback scan");

        // New BLE-MIDI FP-30 advertises and connects cleanly
        BluetoothDevice midiFp30 = new BluetoothDevice("FP-30", "AA:BB:CC:DD:00:F4");
        midiFp30.onConnect = g -> {
            g.services = midiServices(BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE
                    | BluetoothGattCharacteristic.PROPERTY_NOTIFY);
            g.emitConnectionState(BluetoothGatt.GATT_SUCCESS, BluetoothProfile.STATE_CONNECTED);
        };
        h.manager.adapter.scanner.activeCallback.onScanResult(1, new ScanResult(midiFp30,
                new ScanRecord("FP-30", Collections.singletonList(new ParcelUuid(SERVICE)))));
        h.transport.handler().advanceBy(BluetoothMidiTransport.SCAN_SETTLE_MS + 20);
        BluetoothGatt midiGatt = midiFp30.openedGatts.get(0);
        midiGatt.emitServicesDiscovered(BluetoothGatt.GATT_SUCCESS);
        h.transport.handler().advanceBy(10);
        midiGatt.emitDescriptorWrite(midiGatt.getService(SERVICE).getCharacteristic(MIDI).getDescriptor(CCCD), BluetoothGatt.GATT_SUCCESS);
        h.transport.handler().advanceBy(10);

        check(h.transport.isReady(), "Recovered to READY via fallback BLE-MIDI scan");
        check(h.errors.isEmpty(), "No error emitted during seamless fallback");
    }

    private static void testScannedUnbondedDeviceRetriesGatt133WithoutRescanning() {
        Harness h = new Harness(36);
        h.manager.adapter.bondedDevices.clear();
        h.transport.connectWithScan();
        h.transport.handler().advanceBy(10);

        BluetoothDevice unbondedFp30 = new BluetoothDevice(null, "AA:BB:CC:DD:00:F5");
        int[] attempts = {0};
        unbondedFp30.onConnect = g -> {
            attempts[0]++;
            if (attempts[0] == 1) {
                g.emitConnectionState(133, BluetoothProfile.STATE_DISCONNECTED);
            } else {
                g.services = midiServices(BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE
                        | BluetoothGattCharacteristic.PROPERTY_NOTIFY);
                g.emitConnectionState(BluetoothGatt.GATT_SUCCESS, BluetoothProfile.STATE_CONNECTED);
            }
        };
        h.manager.adapter.scanner.activeCallback.onScanResult(1, new ScanResult(unbondedFp30,
                new ScanRecord("FP-30", Collections.singletonList(new ParcelUuid(SERVICE)))));
        h.transport.handler().advanceBy(BluetoothMidiTransport.SCAN_SETTLE_MS + 20);
        checkEquals(1, unbondedFp30.openedGatts.size(), "1st GATT attempt opened");
        check(unbondedFp30.openedGatts.get(0).closed, "1st GATT closed on status=133");

        // Advance 1000ms retry delay -> retries directly on same scanned BluetoothDevice without rescanning
        h.transport.handler().advanceBy(1020);
        checkEquals(1, h.manager.adapter.scanner.startCalls, "No 2nd scan during GATT 133 retry");
        checkEquals(2, unbondedFp30.openedGatts.size(), "2nd GATT attempt opened directly on scanned FP-30");
        BluetoothGatt g2 = unbondedFp30.openedGatts.get(1);
        g2.emitServicesDiscovered(BluetoothGatt.GATT_SUCCESS);
        h.transport.handler().advanceBy(10);
        g2.emitDescriptorWrite(g2.getService(SERVICE).getCharacteristic(MIDI).getDescriptor(CCCD), BluetoothGatt.GATT_SUCCESS);
        h.transport.handler().advanceBy(10);
        check(h.transport.isReady(), "Unbonded scanned FP-30 recovered after GATT 133 retry");
    }

    private static List<byte[]> decodeAllSysex(List<BluetoothGatt.WriteRecord> writes, int fromIndex) {
        BleMidiCodec.SysExAssembler rx = new BleMidiCodec.SysExAssembler();
        List<byte[]> out = new ArrayList<>();
        for (int i = fromIndex; i < writes.size(); i++) {
            out.addAll(rx.accept(writes.get(i).packet));
        }
        return out;
    }

    private static void emitSysexNotification(BluetoothGatt gatt, BluetoothGattCharacteristic ch, byte[] sysex) {
        for (byte[] packet : BleMidiCodec.encodeSysEx(sysex, SystemClock.elapsedRealtime(), BleMidiCodec.DEFAULT_PAYLOAD)) {
            gatt.emitCharacteristicChanged(ch, packet);
        }
    }

    private static void testVolumeEditDuringConfirmWindowNeverDroppedOrSnappedBack() {
        Build.VERSION.SDK_INT = 36;
        SystemClock.reset();
        Log.clear();
        Context ctx = new Context();
        BluetoothManager mgr = new BluetoothManager();
        BluetoothDevice fp30 = new BluetoothDevice("FP-30", "00:11:22:33:00:F3");
        mgr.adapter.bondedDevices.add(fp30);
        ctx.registerService(BluetoothManager.class, mgr);

        Integer[] uiVol = {null};
        Integer[] uiLimit = {null};
        MasterVolumeSync[] syncHolder = new MasterVolumeSync[1];
        BluetoothMidiTransport tx = new BluetoothMidiTransport(ctx, new BluetoothMidiTransport.Listener() {
            @Override public void onState(String state, boolean ready) {
                if (syncHolder[0] != null) syncHolder[0].onConnectionChanged(ready);
            }
            @Override public void onParam(int address, int value) {
                if (syncHolder[0] != null) syncHolder[0].onParam(address, value);
            }
            @Override public void onError(String message) {
                if (syncHolder[0] != null) syncHolder[0].onConnectionChanged(false);
            }
        });
        MasterVolumeSync sync = new MasterVolumeSync(tx, (v, l, seq) -> { uiVol[0] = v; uiLimit[0] = l; });
        syncHolder[0] = sync;

        fp30.onConnect = g -> {
            g.services = midiServices(BluetoothGattCharacteristic.PROPERTY_READ
                    | BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE
                    | BluetoothGattCharacteristic.PROPERTY_NOTIFY);
            g.emitConnectionState(BluetoothGatt.GATT_SUCCESS, BluetoothProfile.STATE_CONNECTED);
        };
        tx.connectExisting();
        tx.handler().advanceBy(10);
        BluetoothGatt g = fp30.openedGatts.get(0);
        g.emitServicesDiscovered(BluetoothGatt.GATT_SUCCESS);
        tx.handler().advanceBy(10);
        BluetoothGattCharacteristic ch = g.getService(SERVICE).getCharacteristic(MIDI);
        g.emitDescriptorWrite(ch.getDescriptor(CCCD), BluetoothGatt.GATT_SUCCESS);
        tx.handler().advanceBy(1);

        // Drain initial 2 RQ1s (4 packets) and verify >= 50ms SysEx-to-SysEx spacing between RQ1 #1 and RQ1 #2
        int guard = 0;
        while (!tx.isDrained()) {
            if (++guard > 100) throw new AssertionError("Did not drain initial RQ1s");
            if (g.inFlightWrite) g.emitCharacteristicWriteDelayed(ch, BluetoothGatt.GATT_SUCCESS, 5);
            tx.handler().advanceBy(10);
        }
        checkEquals(4, g.writes.size(), "Initial connect sent 4 RQ1 packets");
        check(g.writes.get(2).atMs - g.writes.get(1).atMs >= BluetoothMidiTransport.SYSEX_INTERVAL_MS,
                "SysEx-to-SysEx gap >= 50ms between MASTER_VOLUME RQ1 and MASTER_VOLUME_LIMIT RQ1");

        // Piano reports initial volume=10 and limit=4
        emitSysexNotification(g, ch, RolandParam.frame(RolandParam.CMD_DT1, RolandParam.MASTER_VOLUME, new byte[]{10}));
        emitSysexNotification(g, ch, RolandParam.frame(RolandParam.CMD_DT1, RolandParam.MASTER_VOLUME_LIMIT, new byte[]{4}));
        tx.handler().advanceBy(10);
        checkEquals(Integer.valueOf(10), uiVol[0], "Initial volume read as 10");
        checkEquals(Integer.valueOf(4), uiLimit[0], "Initial limit read as 4");

        int beforeEdit = g.writes.size();
        // User moves slider to 50
        sync.setUserVolume(50, 1L);
        tx.handler().advanceBy(1);
        checkEquals(Integer.valueOf(50), uiVol[0], "UI updated to 50");

        // Drain CONNECTION=1 and MASTER_VOLUME=50 (takes >= 50ms gap per FP-30 spec)
        for (int i = 0; i < 12; i++) {
            if (g.inFlightWrite) g.emitCharacteristicWriteDelayed(ch, BluetoothGatt.GATT_SUCCESS, 5);
            tx.handler().advanceBy(10);
        }
        // Now at t + 121ms: inside the old 80..330ms blind confirmation window!
        // User nudges slider to 75 (previously dropped and snapped back to 50!)
        sync.setUserVolume(75, 2L);
        tx.handler().advanceBy(1);
        checkEquals(Integer.valueOf(75), uiVol[0], "UI updated to 75 during confirm window");

        // Stale echo of 50 from piano while 75 is pending must NOT snap UI back!
        emitSysexNotification(g, ch, RolandParam.frame(RolandParam.CMD_DT1, RolandParam.MASTER_VOLUME, new byte[]{50}));
        tx.handler().advanceBy(5);
        checkEquals(Integer.valueOf(75), uiVol[0], "Stale echo 50 ignored while 75 pending");

        // Advance past 250ms confirm timer and drain everything
        for (int i = 0; i < 40; i++) {
            if (g.inFlightWrite) g.emitCharacteristicWriteDelayed(ch, BluetoothGatt.GATT_SUCCESS, 5);
            tx.handler().advanceBy(10);
        }

        List<byte[]> sent = decodeAllSysex(g.writes, beforeEdit);
        checkEquals(4, sent.size(), "Sent CONNECTION=1, MASTER_VOLUME=50, MASTER_VOLUME=75, confirm RQ1");
        check(Arrays.equals(RolandParam.announceConnection(), sent.get(0)), "1st user SysEx is CONNECTION=1");
        check(Arrays.equals(RolandParam.writeMasterVolume(50), sent.get(1)), "2nd user SysEx is MASTER_VOLUME=50");
        check(Arrays.equals(RolandParam.writeMasterVolume(75), sent.get(2)), "3rd user SysEx is MASTER_VOLUME=75 (not dropped!)");
        check(Arrays.equals(RolandParam.read(RolandParam.MASTER_VOLUME), sent.get(3)), "4th SysEx is confirm RQ1");

        // Verify >= 50ms gap between DT1 CONNECTION=1 and DT1 MASTER_VOLUME=50 (FP-30 spec >= 40ms)
        long gapConnToVol = g.writes.get(beforeEdit + 1).atMs - g.writes.get(beforeEdit).atMs;
        check(gapConnToVol >= BluetoothMidiTransport.SYSEX_INTERVAL_MS,
                "CONNECTION=1 to MASTER_VOLUME gap >= 50ms (actual=" + gapConnToVol + "ms)");

        // Piano answers confirm RQ1 with 75
        emitSysexNotification(g, ch, RolandParam.frame(RolandParam.CMD_DT1, RolandParam.MASTER_VOLUME, new byte[]{75}));
        tx.handler().advanceBy(10);
        checkEquals(Integer.valueOf(75), uiVol[0], "Final confirmed volume is 75");
        tx.close();
        tx.handler().advanceBy(10);
    }

    private static void testVolumeDisconnectCancelsPendingWriteAndReconnectUnlocksSlider() {
        Build.VERSION.SDK_INT = 36;
        SystemClock.reset();
        Log.clear();
        Context ctx = new Context();
        BluetoothManager mgr = new BluetoothManager();
        BluetoothDevice fp30 = new BluetoothDevice("FP-30", "00:11:22:33:00:F3");
        mgr.adapter.bondedDevices.add(fp30);
        ctx.registerService(BluetoothManager.class, mgr);

        Integer[] uiVol = {null};
        MasterVolumeSync[] syncHolder = new MasterVolumeSync[1];
        BluetoothMidiTransport tx = new BluetoothMidiTransport(ctx, new BluetoothMidiTransport.Listener() {
            @Override public void onState(String state, boolean ready) {
                if (syncHolder[0] != null) syncHolder[0].onConnectionChanged(ready);
            }
            @Override public void onParam(int address, int value) {
                if (syncHolder[0] != null) syncHolder[0].onParam(address, value);
            }
            @Override public void onError(String message) {
                if (syncHolder[0] != null) syncHolder[0].onConnectionChanged(false);
            }
        });
        MasterVolumeSync sync = new MasterVolumeSync(tx, (v, l, seq) -> uiVol[0] = v);
        syncHolder[0] = sync;

        fp30.onConnect = g -> {
            g.services = midiServices(BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE
                    | BluetoothGattCharacteristic.PROPERTY_NOTIFY);
            g.emitConnectionState(BluetoothGatt.GATT_SUCCESS, BluetoothProfile.STATE_CONNECTED);
        };
        tx.connectExisting();
        tx.handler().advanceBy(10);
        BluetoothGatt g1 = fp30.openedGatts.get(0);
        g1.emitServicesDiscovered(BluetoothGatt.GATT_SUCCESS);
        tx.handler().advanceBy(10);
        BluetoothGattCharacteristic ch1 = g1.getService(SERVICE).getCharacteristic(MIDI);
        g1.emitDescriptorWrite(ch1.getDescriptor(CCCD), BluetoothGatt.GATT_SUCCESS);
        tx.handler().advanceBy(1);
        for (int i = 0; i < 20; i++) {
            if (g1.inFlightWrite) g1.emitCharacteristicWriteDelayed(ch1, BluetoothGatt.GATT_SUCCESS, 5);
            tx.handler().advanceBy(10);
        }
        emitSysexNotification(g1, ch1, RolandParam.frame(RolandParam.CMD_DT1, RolandParam.MASTER_VOLUME, new byte[]{30}));
        tx.handler().advanceBy(5);
        checkEquals(Integer.valueOf(30), uiVol[0], "Initial volume 30");

        // User starts dragging: 30 -> 60 -> 65 (throttled + confirm pending)
        sync.setUserVolume(60, 1L);
        tx.handler().advanceBy(10);
        sync.setUserVolume(65, 2L);
        tx.handler().advanceBy(10);

        // Link drops immediately while throttle/confirm timers are active!
        g1.emitConnectionState(BluetoothGatt.GATT_SUCCESS, BluetoothProfile.STATE_DISCONNECTED);
        tx.handler().advanceBy(5);
        checkEquals(null, uiVol[0], "Volume cleared on disconnect");

        // Reconnect quickly (within 50ms: well inside the old 330ms coroutine lifetime!)
        tx.connectExisting();
        tx.handler().advanceBy(10);
        BluetoothGatt g2 = fp30.openedGatts.get(1);
        g2.emitServicesDiscovered(BluetoothGatt.GATT_SUCCESS);
        tx.handler().advanceBy(10);
        BluetoothGattCharacteristic ch2 = g2.getService(SERVICE).getCharacteristic(MIDI);
        g2.emitDescriptorWrite(ch2.getDescriptor(CCCD), BluetoothGatt.GATT_SUCCESS);
        tx.handler().advanceBy(1);

        // Piano answers fresh connect RQ1 with 22
        emitSysexNotification(g2, ch2, RolandParam.frame(RolandParam.CMD_DT1, RolandParam.MASTER_VOLUME, new byte[]{22}));
        // Advance past old throttle + confirm windows and drain g2
        for (int i = 0; i < 40; i++) {
            if (g2.inFlightWrite) g2.emitCharacteristicWriteDelayed(ch2, BluetoothGatt.GATT_SUCCESS, 5);
            tx.handler().advanceBy(10);
        }
        checkEquals(Integer.valueOf(22), uiVol[0], "Fresh volume 22 accepted on reconnect (not blocked by stale job)");
        // Verify old volume 65 was NEVER written to new GATT link g2!
        verifyOnlyWhitelistedConnectSysex(g2.writes);
        tx.close();
        tx.handler().advanceBy(10);
    }

    private static void testVolumeMissedInitialRq1RecoversOnRefreshAndBlockDt1() {
        Build.VERSION.SDK_INT = 36;
        SystemClock.reset();
        Log.clear();
        Context ctx = new Context();
        BluetoothManager mgr = new BluetoothManager();
        BluetoothDevice fp30 = new BluetoothDevice("FP-30", "00:11:22:33:00:F3");
        mgr.adapter.bondedDevices.add(fp30);
        ctx.registerService(BluetoothManager.class, mgr);

        Integer[] uiVol = {null};
        Integer[] uiLimit = {null};
        MasterVolumeSync[] syncHolder = new MasterVolumeSync[1];
        BluetoothMidiTransport tx = new BluetoothMidiTransport(ctx, new BluetoothMidiTransport.Listener() {
            @Override public void onState(String state, boolean ready) {
                if (syncHolder[0] != null) syncHolder[0].onConnectionChanged(ready);
            }
            @Override public void onParam(int address, int value) {
                if (syncHolder[0] != null) syncHolder[0].onParam(address, value);
            }
            @Override public void onError(String message) {
                if (syncHolder[0] != null) syncHolder[0].onConnectionChanged(false);
            }
        });
        MasterVolumeSync sync = new MasterVolumeSync(tx, (v, l, seq) -> { uiVol[0] = v; uiLimit[0] = l; });
        syncHolder[0] = sync;

        fp30.onConnect = g -> {
            g.services = midiServices(BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE
                    | BluetoothGattCharacteristic.PROPERTY_NOTIFY);
            g.emitConnectionState(BluetoothGatt.GATT_SUCCESS, BluetoothProfile.STATE_CONNECTED);
        };
        tx.connectExisting();
        tx.handler().advanceBy(10);
        BluetoothGatt g = fp30.openedGatts.get(0);
        g.emitServicesDiscovered(BluetoothGatt.GATT_SUCCESS);
        tx.handler().advanceBy(10);
        BluetoothGattCharacteristic ch = g.getService(SERVICE).getCharacteristic(MIDI);
        g.emitDescriptorWrite(ch.getDescriptor(CCCD), BluetoothGatt.GATT_SUCCESS);
        tx.handler().advanceBy(1);
        for (int i = 0; i < 20; i++) {
            if (g.inFlightWrite) g.emitCharacteristicWriteDelayed(ch, BluetoothGatt.GATT_SUCCESS, 5);
            tx.handler().advanceBy(10);
        }
        // Initial RQ1s went unanswered -> volume is null
        checkEquals(null, uiVol[0], "Volume still null when initial RQ1 unanswered");
        int beforeRefresh = g.writes.size();

        // Opening SettingsSheet calls refresh() -> re-sends whitelisted MASTER_VOLUME + MASTER_VOLUME_LIMIT RQ1
        sync.refresh();
        for (int i = 0; i < 25; i++) {
            if (g.inFlightWrite) g.emitCharacteristicWriteDelayed(ch, BluetoothGatt.GATT_SUCCESS, 5);
            tx.handler().advanceBy(10);
        }
        List<byte[]> refreshSysex = decodeAllSysex(g.writes, beforeRefresh);
        checkEquals(2, refreshSysex.size(), "Refresh sends MASTER_VOLUME + MASTER_VOLUME_LIMIT RQ1");
        check(Arrays.equals(RolandParam.read(RolandParam.MASTER_VOLUME), refreshSysex.get(0)), "Refresh 1st is MASTER_VOLUME RQ1");
        check(Arrays.equals(RolandParam.read(RolandParam.MASTER_VOLUME_LIMIT), refreshSysex.get(1)), "Refresh 2nd is MASTER_VOLUME_LIMIT RQ1");

        // Piano sends a multi-byte 01000200 block DT1 (as seen on shared Roland app link)
        byte[] block = new byte[0x16];
        block[0x13] = 44;
        block[0x14] = 2;
        emitSysexNotification(g, ch, RolandParam.frame(RolandParam.CMD_DT1, 0x01000200, block));
        tx.handler().advanceBy(10);
        checkEquals(Integer.valueOf(44), uiVol[0], "Block DT1 unlocked volume at 44");
        checkEquals(Integer.valueOf(2), uiLimit[0], "Block DT1 populated limit 2 (60%)");

        // User moves volume to 55, confirms, then presses physical '-' on piano down to 30, then moves back to 55
        sync.setUserVolume(55, 1L);
        for (int i = 0; i < 40; i++) {
            if (g.inFlightWrite) g.emitCharacteristicWriteDelayed(ch, BluetoothGatt.GATT_SUCCESS, 5);
            tx.handler().advanceBy(10);
        }
        emitSysexNotification(g, ch, RolandParam.frame(RolandParam.CMD_DT1, RolandParam.MASTER_VOLUME, new byte[]{30}));
        tx.handler().advanceBy(10);
        checkEquals(Integer.valueOf(30), uiVol[0], "Physical piano change updates UI to 30");

        int beforeReturn55 = g.writes.size();
        sync.setUserVolume(55, 2L);
        for (int i = 0; i < 15; i++) {
            if (g.inFlightWrite) g.emitCharacteristicWriteDelayed(ch, BluetoothGatt.GATT_SUCCESS, 5);
            tx.handler().advanceBy(10);
        }
        List<byte[]> returned = decodeAllSysex(g.writes, beforeReturn55);
        check(!returned.isEmpty() && Arrays.equals(RolandParam.writeMasterVolume(55), returned.get(0)),
                "Returning slider to 55 after physical change sends DT1 55");
        tx.close();
        tx.handler().advanceBy(10);
    }

    private static void testVolumeMidSysExDisconnectResetsAssemblerAndFullQueuePreservesAnnounced() {
        Harness h = new Harness(36);
        List<int[]> rxParams = new ArrayList<>();
        // Use a dedicated transport with onParam capture
        Context ctx = new Context();
        BluetoothManager mgr = new BluetoothManager();
        BluetoothDevice fp30 = new BluetoothDevice("FP-30", "00:11:22:33:00:F3");
        mgr.adapter.bondedDevices.add(fp30);
        ctx.registerService(BluetoothManager.class, mgr);
        BluetoothMidiTransport tx = new BluetoothMidiTransport(ctx, new BluetoothMidiTransport.Listener() {
            @Override public void onState(String state, boolean ready) { }
            @Override public void onError(String message) { }
            @Override public void onParam(int address, int value) { rxParams.add(new int[]{address, value}); }
        });
        fp30.onConnect = g -> {
            g.services = midiServices(BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE
                    | BluetoothGattCharacteristic.PROPERTY_NOTIFY);
            g.emitConnectionState(BluetoothGatt.GATT_SUCCESS, BluetoothProfile.STATE_CONNECTED);
        };
        tx.connectExisting();
        tx.handler().advanceBy(10);
        BluetoothGatt g1 = fp30.openedGatts.get(0);
        g1.emitServicesDiscovered(BluetoothGatt.GATT_SUCCESS);
        tx.handler().advanceBy(10);
        BluetoothGattCharacteristic ch1 = g1.getService(SERVICE).getCharacteristic(MIDI);
        g1.emitDescriptorWrite(ch1.getDescriptor(CCCD), BluetoothGatt.GATT_SUCCESS);
        tx.handler().advanceBy(1);

        // Deliver a truncated SysEx packet (no F7) right before disconnect
        g1.emitCharacteristicChanged(ch1, new byte[]{(byte) 0x80, (byte) 0x81, (byte) 0xf0, 0x41, 0x10, 0x00});
        tx.handler().advanceBy(5);
        g1.emitConnectionState(BluetoothGatt.GATT_SUCCESS, BluetoothProfile.STATE_DISCONNECTED);
        tx.handler().advanceBy(5);

        // Reconnect: stray continuation bytes must NOT merge with pre-disconnect partial SysEx, and valid DT1 parses
        tx.connectExisting();
        tx.handler().advanceBy(10);
        BluetoothGatt g2 = fp30.openedGatts.get(1);
        g2.emitServicesDiscovered(BluetoothGatt.GATT_SUCCESS);
        tx.handler().advanceBy(10);
        BluetoothGattCharacteristic ch2 = g2.getService(SERVICE).getCharacteristic(MIDI);
        g2.emitDescriptorWrite(ch2.getDescriptor(CCCD), BluetoothGatt.GATT_SUCCESS);
        tx.handler().advanceBy(1);
        g2.emitCharacteristicChanged(ch2, new byte[]{(byte) 0x80, 0x00, 0x28, 0x12, (byte) 0x82, (byte) 0xf7});
        emitSysexNotification(g2, ch2, RolandParam.frame(RolandParam.CMD_DT1, RolandParam.MASTER_VOLUME, new byte[]{61}));
        tx.handler().advanceBy(10);
        checkEquals(1, rxParams.size(), "Assembler reset on reconnect; valid MASTER_VOLUME=61 parsed");
        checkEquals(61, rxParams.get(0)[1], "Parsed volume=61");

        // Fill playback queue to 256 notes while write is in flight, then call writeMasterVolume(70):
        // control SysEx uses higher limit (512) so CONNECTION=1 + MASTER_VOLUME=70 are NOT dropped!
        tx.handler().runOnLooper(() -> {
            for (int i = 0; i < 256; i++) tx.send(new byte[]{(byte) 0x90, 60, 50});
        });
        tx.writeMasterVolume(70);
        int guard = 0;
        while (!tx.isDrained()) {
            if (++guard > 400) throw new AssertionError("Did not drain full queue + volume write");
            if (g2.inFlightWrite) g2.emitCharacteristicWriteDelayed(ch2, BluetoothGatt.GATT_SUCCESS, 2);
            tx.handler().advanceBy(15);
        }
        List<byte[]> allSysex = decodeAllSysex(g2.writes, 0);
        boolean sawConn = false, sawVol70 = false;
        for (byte[] s : allSysex) {
            if (Arrays.equals(RolandParam.announceConnection(), s)) sawConn = true;
            if (Arrays.equals(RolandParam.writeMasterVolume(70), s)) sawVol70 = true;
        }
        check(sawConn && sawVol70, "CONNECTION=1 and MASTER_VOLUME=70 preserved even when playback queue hits 256");
        tx.close();
        tx.handler().advanceBy(10);
    }

    private static void testRetryBackoffConnectingStateCancelAndDuplicateStateConnected() {
        // 1) GATT 133 retry backoff keeps isConnecting() == true, and manual connectWithScan cancels stale retryConnect
        Harness h = new Harness(36);
        int[] connectCount = {0};
        h.fp30.onConnect = g -> {
            connectCount[0]++;
            if (connectCount[0] == 1) {
                g.emitConnectionState(133, BluetoothProfile.STATE_DISCONNECTED);
            } else {
                g.services = midiServices(BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE
                        | BluetoothGattCharacteristic.PROPERTY_NOTIFY);
                g.emitConnectionState(BluetoothGatt.GATT_SUCCESS, BluetoothProfile.STATE_CONNECTED);
                // Duplicate STATE_CONNECTED callback must NOT trigger a 2nd discoverServices()!
                g.emitConnectionState(BluetoothGatt.GATT_SUCCESS, BluetoothProfile.STATE_CONNECTED);
            }
        };
        h.transport.connectExisting();
        h.transport.handler().advanceBy(10);
        check(h.transport.isConnecting(), "isConnecting() stays true during GATT 133 retry backoff");
        checkEquals(1, h.fp30.openedGatts.size(), "1st GATT attempt failed with 133");

        // User manually taps Connect at +200ms (before 1000ms retry timer)
        h.transport.handler().advanceBy(200);
        h.transport.connectWithScan();
        h.transport.handler().advanceBy(10);
        checkEquals(2, h.fp30.openedGatts.size(), "Manual connect opened fresh 2nd GATT");
        BluetoothGatt g2 = h.fp30.openedGatts.get(1);
        checkEquals(1, g2.discoverCalls, "Duplicate STATE_CONNECTED did not double-call discoverServices()");
        g2.emitServicesDiscovered(BluetoothGatt.GATT_SUCCESS);
        h.transport.handler().advanceBy(10);
        g2.emitDescriptorWrite(g2.getService(SERVICE).getCharacteristic(MIDI).getDescriptor(CCCD), BluetoothGatt.GATT_SUCCESS);
        h.transport.handler().advanceBy(10);
        check(h.transport.isReady(), "Connected on 2nd GATT");
        check(!h.transport.isConnecting(), "isConnecting() false once READY");
        // Advance past original 1000ms retry timer -> must NOT open a 3rd GATT
        h.transport.handler().advanceBy(1500);
        checkEquals(2, h.fp30.openedGatts.size(), "Stale retryConnect was cancelled by manual connect");

        // 2) Calling connectExisting() while scanning must NOT abort or corrupt active scan
        Harness hScan = new Harness(36);
        hScan.manager.adapter.bondedDevices.clear();
        hScan.transport.connectWithScan();
        hScan.transport.handler().advanceBy(10);
        check(hScan.transport.isScanning() && hScan.transport.isConnecting(), "Scanning active");
        hScan.transport.connectExisting();
        hScan.transport.handler().advanceBy(10);
        check(hScan.transport.isScanning(), "connectExisting() while scanning does not disturb active scan");
        checkEquals(1, hScan.manager.adapter.scanner.startCalls, "Still single scan");
        hScan.transport.cancelScan();
        hScan.transport.handler().advanceBy(10);
        check(!hScan.transport.isScanning() && !hScan.transport.isConnecting(), "cancelScan clears both scanning and connecting");
    }

    private static void testReconnectMidPieceAllowsVolumeAdjustAndResumesCleanly() {
        Build.VERSION.SDK_INT = 36;
        SystemClock.reset();
        Log.clear();
        Context ctx = new Context();
        BluetoothManager mgr = new BluetoothManager();
        BluetoothDevice fp30 = new BluetoothDevice("FP-30", "00:11:22:33:00:F3");
        mgr.adapter.bondedDevices.add(fp30);
        ctx.registerService(BluetoothManager.class, mgr);

        Integer[] uiVol = {null};
        List<String> playStates = new ArrayList<>();
        PlaybackController[] ctrlHolder = new PlaybackController[1];
        MasterVolumeSync[] syncHolder = new MasterVolumeSync[1];
        BluetoothMidiTransport tx = new BluetoothMidiTransport(ctx, new BluetoothMidiTransport.Listener() {
            private boolean wasReady;
            @Override public void onState(String state, boolean ready) {
                if (syncHolder[0] != null) syncHolder[0].onConnectionChanged(ready);
                if (ready && !wasReady && ctrlHolder[0] != null) ctrlHolder[0].connectionReady();
                wasReady = ready;
            }
            @Override public void onParam(int address, int value) {
                if (syncHolder[0] != null) syncHolder[0].onParam(address, value);
            }
            @Override public void onError(String message) {
                wasReady = false;
                if (syncHolder[0] != null) syncHolder[0].onConnectionChanged(false);
                if (ctrlHolder[0] != null) ctrlHolder[0].connectionLost();
            }
        });
        PlaybackController ctrl = new PlaybackController(tx, (state, playing, pos, dur) -> playStates.add(state));
        MasterVolumeSync sync = new MasterVolumeSync(tx, (v, l, seq) -> uiVol[0] = v);
        ctrlHolder[0] = ctrl;
        syncHolder[0] = sync;

        fp30.onConnect = g -> {
            g.services = midiServices(BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE
                    | BluetoothGattCharacteristic.PROPERTY_NOTIFY);
            g.emitConnectionState(BluetoothGatt.GATT_SUCCESS, BluetoothProfile.STATE_CONNECTED);
        };
        tx.connectExisting();
        tx.handler().advanceBy(10);
        BluetoothGatt g1 = fp30.openedGatts.get(0);
        g1.emitServicesDiscovered(BluetoothGatt.GATT_SUCCESS);
        tx.handler().advanceBy(10);
        BluetoothGattCharacteristic ch1 = g1.getService(SERVICE).getCharacteristic(MIDI);
        g1.emitDescriptorWrite(ch1.getDescriptor(CCCD), BluetoothGatt.GATT_SUCCESS);
        tx.handler().advanceBy(1);
        for (int i = 0; i < 20; i++) {
            if (g1.inFlightWrite) g1.emitCharacteristicWriteDelayed(ch1, BluetoothGatt.GATT_SUCCESS, 5);
            tx.handler().advanceBy(10);
        }
        emitSysexNotification(g1, ch1, RolandParam.frame(RolandParam.CMD_DT1, RolandParam.MASTER_VOLUME, new byte[]{25}));
        tx.handler().advanceBy(5);

        // Start playback of demo.mid, then adjust volume on link 1, then drop link 1
        Performance perf;
        try {
            perf = Performance.fromSong(MidiFile.parse(Files.readAllBytes(Paths.get("app/src/main/assets/demo.mid"))));
        } catch (Exception e) {
            throw new AssertionError("Failed to parse demo.mid", e);
        }
        ctrl.play(perf, 0);
        tx.handler().advanceBy(10);
        sync.setUserVolume(35, 1L);
        tx.handler().advanceBy(20);
        g1.emitConnectionState(BluetoothGatt.GATT_SUCCESS, BluetoothProfile.STATE_DISCONNECTED);
        tx.handler().advanceBy(10);
        checkEquals(null, uiVol[0], "Volume reset on drop");
        check(playStates.contains(PlaybackController.STATE_INTERRUPTED), "Playback interrupted on drop");

        // Reconnect on link 2
        tx.connectExisting();
        tx.handler().advanceBy(10);
        BluetoothGatt g2 = fp30.openedGatts.get(1);
        g2.emitServicesDiscovered(BluetoothGatt.GATT_SUCCESS);
        tx.handler().advanceBy(10);
        BluetoothGattCharacteristic ch2 = g2.getService(SERVICE).getCharacteristic(MIDI);
        g2.emitDescriptorWrite(ch2.getDescriptor(CCCD), BluetoothGatt.GATT_SUCCESS);
        tx.handler().advanceBy(1);
        emitSysexNotification(g2, ch2, RolandParam.frame(RolandParam.CMD_DT1, RolandParam.MASTER_VOLUME, new byte[]{35}));
        for (int i = 0; i < 30; i++) {
            if (g2.inFlightWrite) g2.emitCharacteristicWriteDelayed(ch2, BluetoothGatt.GATT_SUCCESS, 5);
            tx.handler().advanceBy(10);
        }
        checkEquals(Integer.valueOf(35), uiVol[0], "Volume re-read as 35 after reconnect");
        check(playStates.contains(PlaybackController.STATE_RECONNECTED), "Playback entered STATE_RECONNECTED");

        // Adjust volume to 48 on link 2 -> must re-send CONNECTION=1 because announced reset on new link!
        int beforeVol2 = g2.writes.size();
        sync.setUserVolume(48, 2L);
        for (int i = 0; i < 40; i++) {
            if (g2.inFlightWrite) g2.emitCharacteristicWriteDelayed(ch2, BluetoothGatt.GATT_SUCCESS, 5);
            tx.handler().advanceBy(10);
        }
        List<byte[]> vol2 = decodeAllSysex(g2.writes, beforeVol2);
        checkEquals(3, vol2.size(), "New link sends CONNECTION=1, MASTER_VOLUME=48, confirm RQ1");
        check(Arrays.equals(RolandParam.announceConnection(), vol2.get(0)), "CONNECTION=1 re-sent on new link");
        check(Arrays.equals(RolandParam.writeMasterVolume(48), vol2.get(1)), "MASTER_VOLUME=48 sent on new link");
        check(Arrays.equals(RolandParam.read(RolandParam.MASTER_VOLUME), vol2.get(2)), "Confirm RQ1 sent on new link");

        // Resume playback cleanly
        ctrl.resume();
        tx.handler().advanceBy(30);
        checkEquals("Đang phát trên FP-30", playStates.get(playStates.size() - 1), "Playback resumed cleanly after reconnect + volume change");
        tx.close();
        tx.handler().advanceBy(10);
    }

    private static void testBleMidiReadHandshakeForBondedFp30AndApiLevels() {
        for (int sdkInt : new int[]{36, 32}) {
            Harness h = new Harness(sdkInt);
            int fp30Props = BluetoothGattCharacteristic.PROPERTY_READ
                    | BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE
                    | BluetoothGattCharacteristic.PROPERTY_NOTIFY; // 0x16 exact FP-30 properties
            h.fp30.onConnect = g -> {
                g.manualCharacteristicRead = true;
                g.services = midiServices(fp30Props);
                g.emitConnectionState(BluetoothGatt.GATT_SUCCESS, BluetoothProfile.STATE_CONNECTED);
            };
            h.transport.connectExisting();
            h.transport.handler().advanceBy(10);
            BluetoothGatt g = h.fp30.openedGatts.get(0);
            g.emitServicesDiscovered(BluetoothGatt.GATT_SUCCESS);
            h.transport.handler().advanceBy(10);
            BluetoothGattCharacteristic ch = g.getService(SERVICE).getCharacteristic(MIDI);
            g.emitDescriptorWrite(ch.getDescriptor(CCCD), BluetoothGatt.GATT_SUCCESS);
            h.transport.handler().advanceBy(10);

            // Must issue readCharacteristic(MIDI) and wait before declaring READY or sending RQ1!
            checkEquals(1, g.readCharacteristicCalls, "Bonded FP-30 calls readCharacteristic after CCCD (SDK " + sdkInt + ")");
            check(!h.transport.isReady(), "Not READY while BLE-MIDI readCharacteristic is in flight (SDK " + sdkInt + ")");
            checkEquals(0, g.writes.size(), "Must NOT transmit RQ1 before onCharacteristicRead completes (SDK " + sdkInt + ")");
            check(hasLogContaining("MIDI_READ_START device=FP-30"), "Logs MIDI_READ_START");

            // Complete readCharacteristic with empty BLE-MIDI payload
            g.emitCharacteristicRead(ch, new byte[0], BluetoothGatt.GATT_SUCCESS);
            h.transport.handler().advanceBy(5);
            check(h.transport.isReady(), "READY after onCharacteristicRead completes (SDK " + sdkInt + ")");
            check(hasLogContaining("MIDI_READ_OK status=0 bytes=0"), "Logs MIDI_READ_OK");
            check(hasLogContaining("TX_RQ1 address=1000213,1000214 reason=connect"), "Logs connect TX_RQ1");

            h.ackAllInFlight(g, ch, 5);
            verifyOnlyWhitelistedConnectSysex(g.writes);
            h.transport.close();
            h.transport.handler().advanceBy(10);
        }
    }

    private static void testBleMidiReadNonZeroStatusTimeoutAndUnbondedSkip() {
        int fp30Props = BluetoothGattCharacteristic.PROPERTY_READ
                | BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE
                | BluetoothGattCharacteristic.PROPERTY_NOTIFY;

        // 1) Non-zero onCharacteristicRead status still logs warning and transitions to READY (like Roland CoreMIDIBLEDriver)
        Harness h1 = new Harness(36);
        h1.fp30.onConnect = g -> {
            g.manualCharacteristicRead = true;
            g.services = midiServices(fp30Props);
            g.emitConnectionState(BluetoothGatt.GATT_SUCCESS, BluetoothProfile.STATE_CONNECTED);
        };
        h1.transport.connectExisting();
        h1.transport.handler().advanceBy(10);
        BluetoothGatt g1 = h1.fp30.openedGatts.get(0);
        g1.emitServicesDiscovered(BluetoothGatt.GATT_SUCCESS);
        h1.transport.handler().advanceBy(10);
        BluetoothGattCharacteristic ch1 = g1.getService(SERVICE).getCharacteristic(MIDI);
        g1.emitDescriptorWrite(ch1.getDescriptor(CCCD), BluetoothGatt.GATT_SUCCESS);
        h1.transport.handler().advanceBy(10);
        g1.emitCharacteristicRead(ch1, new byte[0], 15);
        h1.transport.handler().advanceBy(5);
        check(h1.transport.isReady(), "Non-zero readCharacteristic status still continues to READY");
        check(hasLogContaining("MIDI_READ_STATUS status=15"), "Logs MIDI_READ_STATUS warning");
        check(h1.errors.isEmpty(), "No fatal error on non-zero read status");
        h1.transport.close();
        h1.transport.handler().advanceBy(10);

        // 2) Missing onCharacteristicRead callback recovers cleanly on 1500ms timeout
        Harness h2 = new Harness(36);
        h2.fp30.onConnect = g -> {
            g.manualCharacteristicRead = true;
            g.services = midiServices(fp30Props);
            g.emitConnectionState(BluetoothGatt.GATT_SUCCESS, BluetoothProfile.STATE_CONNECTED);
        };
        h2.transport.connectExisting();
        h2.transport.handler().advanceBy(10);
        BluetoothGatt g2 = h2.fp30.openedGatts.get(0);
        g2.emitServicesDiscovered(BluetoothGatt.GATT_SUCCESS);
        h2.transport.handler().advanceBy(10);
        BluetoothGattCharacteristic ch2 = g2.getService(SERVICE).getCharacteristic(MIDI);
        g2.emitDescriptorWrite(ch2.getDescriptor(CCCD), BluetoothGatt.GATT_SUCCESS);
        h2.transport.handler().advanceBy(1400);
        check(!h2.transport.isReady(), "Still waiting for readCharacteristic before 1500ms timeout");
        h2.transport.handler().advanceBy(120);
        check(h2.transport.isReady(), "Recovers to READY when readCharacteristic times out at 1500ms");
        check(hasLogContaining("MIDI_READ_TIMEOUT continuing_to_ready=true"), "Logs MIDI_READ_TIMEOUT");
        h2.transport.close();
        h2.transport.handler().advanceBy(10);

        // 3) Unbonded scanned FP-30 skips readCharacteristic so Android never triggers pairing
        Harness h3 = new Harness(36);
        h3.manager.adapter.bondedDevices.clear();
        h3.transport.connectWithScan();
        h3.transport.handler().advanceBy(10);
        BluetoothDevice unbonded = new BluetoothDevice(null, "AA:BB:CC:DD:00:F9");
        unbonded.onConnect = g -> {
            g.manualCharacteristicRead = true;
            g.services = midiServices(fp30Props);
            g.emitConnectionState(BluetoothGatt.GATT_SUCCESS, BluetoothProfile.STATE_CONNECTED);
        };
        h3.manager.adapter.scanner.activeCallback.onScanResult(1, new ScanResult(unbonded,
                new ScanRecord("FP-30", Collections.singletonList(new ParcelUuid(SERVICE)))));
        h3.transport.handler().advanceBy(BluetoothMidiTransport.SCAN_SETTLE_MS + 20);
        BluetoothGatt g3 = unbonded.openedGatts.get(0);
        g3.emitServicesDiscovered(BluetoothGatt.GATT_SUCCESS);
        h3.transport.handler().advanceBy(10);
        g3.emitDescriptorWrite(g3.getService(SERVICE).getCharacteristic(MIDI).getDescriptor(CCCD), BluetoothGatt.GATT_SUCCESS);
        h3.transport.handler().advanceBy(5);
        checkEquals(0, g3.readCharacteristicCalls, "Unbonded scanned FP-30 must skip readCharacteristic to preserve pairing");
        check(h3.transport.isReady(), "Unbonded scanned FP-30 becomes READY immediately after CCCD");
        check(hasLogContaining("MIDI_READ_SKIPPED reason=unbonded"), "Logs MIDI_READ_SKIPPED reason=unbonded");
        h3.transport.close();
        h3.transport.handler().advanceBy(10);
    }

    private static void testStrictFp30RequiringReadAndConnectionBeforeMasterVolumeReply() {
        // Simulates a strict FP-30 that only answers RQ1(01000213) after BOTH readCharacteristic AND DT1 CONNECTION=1.
        Build.VERSION.SDK_INT = 36;
        SystemClock.reset();
        Log.clear();
        Context ctx = new Context();
        BluetoothManager mgr = new BluetoothManager();
        BluetoothDevice fp30 = new BluetoothDevice("FP-30", "00:11:22:33:00:F3");
        mgr.adapter.bondedDevices.add(fp30);
        ctx.registerService(BluetoothManager.class, mgr);

        Integer[] uiVol = {null};
        Integer[] uiLimit = {null};
        MasterVolumeSync[] syncHolder = new MasterVolumeSync[1];
        BluetoothMidiTransport tx = new BluetoothMidiTransport(ctx, new BluetoothMidiTransport.Listener() {
            @Override public void onState(String state, boolean ready) {
                if (syncHolder[0] != null) syncHolder[0].onConnectionChanged(ready);
            }
            @Override public void onParam(int address, int value) {
                if (syncHolder[0] != null) syncHolder[0].onParam(address, value);
            }
            @Override public void onError(String message) {
                if (syncHolder[0] != null) syncHolder[0].onConnectionChanged(false);
            }
        });
        MasterVolumeSync sync = new MasterVolumeSync(tx, (v, l, seq) -> { uiVol[0] = v; uiLimit[0] = l; });
        syncHolder[0] = sync;

        fp30.onConnect = g -> {
            g.services = midiServices(BluetoothGattCharacteristic.PROPERTY_READ
                    | BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE
                    | BluetoothGattCharacteristic.PROPERTY_NOTIFY);
            g.emitConnectionState(BluetoothGatt.GATT_SUCCESS, BluetoothProfile.STATE_CONNECTED);
        };
        tx.connectExisting();
        tx.handler().advanceBy(10);
        BluetoothGatt g = fp30.openedGatts.get(0);
        g.emitServicesDiscovered(BluetoothGatt.GATT_SUCCESS);
        tx.handler().advanceBy(10);
        BluetoothGattCharacteristic ch = g.getService(SERVICE).getCharacteristic(MIDI);
        g.emitDescriptorWrite(ch.getDescriptor(CCCD), BluetoothGatt.GATT_SUCCESS);
        tx.handler().advanceBy(5);
        checkEquals(1, g.readCharacteristicCalls, "Bonded FP-30 performed BLE-MIDI readCharacteristic handshake");
        check(tx.isReady(), "Transport READY after readCharacteristic");

        // Drain connect-time read-only RQ1s; strict FP-30 ignores them because CONNECTION=1 not yet sent!
        for (int i = 0; i < 20; i++) {
            if (g.inFlightWrite) g.emitCharacteristicWriteDelayed(ch, BluetoothGatt.GATT_SUCCESS, 5);
            tx.handler().advanceBy(10);
        }
        verifyOnlyWhitelistedConnectSysex(g.writes);
        checkEquals(null, uiVol[0], "Slider MUST remain locked (null) when FP-30 has not replied");

        // Unhandled non-whitelisted SysEx from piano must be logged and must NOT unlock slider
        emitSysexNotification(g, ch, new byte[]{(byte) 0xf0, 0x7e, 0x10, 0x06, 0x02, 0x41, 0x00, (byte) 0xf7});
        tx.handler().advanceBy(5);
        check(hasLogContaining("RX_FIRST_PACKET"), "Logs RX_FIRST_PACKET on first incoming notification");
        check(hasLogContaining("RX_SYSEX_UNHANDLED"), "Logs RX_SYSEX_UNHANDLED for non-whitelisted SysEx");
        checkEquals(null, uiVol[0], "Unhandled SysEx must not unlock slider");

        // SettingsSheet fallback / user taps "Đọc lại" -> refresh(announceConnection=true, forceAnnounce=false)
        int beforeHandshake = g.writes.size();
        sync.refresh(true, false);
        for (int i = 0; i < 30; i++) {
            if (g.inFlightWrite) g.emitCharacteristicWriteDelayed(ch, BluetoothGatt.GATT_SUCCESS, 5);
            tx.handler().advanceBy(10);
        }
        List<byte[]> handshakeSysex = decodeAllSysex(g.writes, beforeHandshake);
        checkEquals(3, handshakeSysex.size(), "Handshake refresh sends CONNECTION=1 + MASTER_VOLUME RQ1 + MASTER_VOLUME_LIMIT RQ1");
        check(Arrays.equals(RolandParam.announceConnection(), handshakeSysex.get(0)), "1st handshake SysEx is whitelisted CONNECTION=1");
        check(Arrays.equals(RolandParam.read(RolandParam.MASTER_VOLUME), handshakeSysex.get(1)), "2nd is whitelisted MASTER_VOLUME RQ1");
        check(Arrays.equals(RolandParam.read(RolandParam.MASTER_VOLUME_LIMIT), handshakeSysex.get(2)), "3rd is whitelisted MASTER_VOLUME_LIMIT RQ1");
        long connToRq1Gap = g.writes.get(beforeHandshake + 1).atMs - g.writes.get(beforeHandshake).atMs;
        check(connToRq1Gap >= BluetoothMidiTransport.SYSEX_INTERVAL_MS,
                "CONNECTION=1 to MASTER_VOLUME RQ1 gap >= 50ms (actual=" + connToRq1Gap + "ms)");

        // Strict FP-30 now answers both RQ1s!
        emitSysexNotification(g, ch, RolandParam.frame(RolandParam.CMD_DT1, RolandParam.MASTER_VOLUME, new byte[]{42}));
        emitSysexNotification(g, ch, RolandParam.frame(RolandParam.CMD_DT1, RolandParam.MASTER_VOLUME_LIMIT, new byte[]{4}));
        tx.handler().advanceBy(10);
        checkEquals(Integer.valueOf(42), uiVol[0], "Volume unlocked at real FP-30 value 42 after handshake refresh");
        checkEquals(Integer.valueOf(4), uiLimit[0], "Limit read as 4");
        check(hasLogContaining("RX_PARAM address=1000213 value=42"), "Logs RX_PARAM for MASTER_VOLUME=42");

        // Subsequent manual "Đọc lại" with forceAnnounce=true re-sends CONNECTION=1 + RQ1 (matching Roland reconnect)
        int beforeForce = g.writes.size();
        sync.refresh(true, true);
        for (int i = 0; i < 20; i++) {
            if (g.inFlightWrite) g.emitCharacteristicWriteDelayed(ch, BluetoothGatt.GATT_SUCCESS, 5);
            tx.handler().advanceBy(10);
        }
        List<byte[]> forcedSysex = decodeAllSysex(g.writes, beforeForce);
        checkEquals(2, forcedSysex.size(), "Forced manual refresh sends CONNECTION=1 + MASTER_VOLUME RQ1 (limit already known)");
        check(Arrays.equals(RolandParam.announceConnection(), forcedSysex.get(0)), "Forced refresh re-sends whitelisted CONNECTION=1");
        check(Arrays.equals(RolandParam.read(RolandParam.MASTER_VOLUME), forcedSysex.get(1)), "Forced refresh sends whitelisted MASTER_VOLUME RQ1");

        tx.close();
        tx.handler().advanceBy(10);
    }

    private static void testUnbondedScanAndExistingLinksExposeUnbondedStateAndKeepSliderLocked() {
        int fp30Props = BluetoothGattCharacteristic.PROPERTY_READ
                | BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE
                | BluetoothGattCharacteristic.PROPERTY_NOTIFY;

        // 1) Exact Round 3 hardware scenario: unbonded FP-30 found via scan, TX works, RX is silent (0 packets).
        Build.VERSION.SDK_INT = 36;
        SystemClock.reset();
        Log.clear();
        Context ctx1 = new Context();
        BluetoothManager mgr1 = new BluetoothManager();
        ctx1.registerService(BluetoothManager.class, mgr1);
        Integer[] uiVol1 = {null};
        List<String> states1 = new ArrayList<>();
        MasterVolumeSync[] sync1Holder = new MasterVolumeSync[1];
        BluetoothMidiTransport tx1 = new BluetoothMidiTransport(ctx1, new BluetoothMidiTransport.Listener() {
            @Override public void onState(String state, boolean ready) {
                states1.add(state);
                if (sync1Holder[0] != null) sync1Holder[0].onConnectionChanged(ready);
            }
            @Override public void onParam(int address, int value) {
                if (sync1Holder[0] != null) sync1Holder[0].onParam(address, value);
            }
            @Override public void onError(String message) {
                if (sync1Holder[0] != null) sync1Holder[0].onConnectionChanged(false);
            }
        });
        MasterVolumeSync sync1 = new MasterVolumeSync(tx1, (v, l, seq) -> uiVol1[0] = v);
        sync1Holder[0] = sync1;

        tx1.connectWithScan();
        tx1.handler().advanceBy(10);
        BluetoothDevice scannedUnbonded = new BluetoothDevice(null, "AA:BB:CC:00:00:F3");
        scannedUnbonded.bondState = BluetoothDevice.BOND_NONE;
        scannedUnbonded.onConnect = g -> {
            g.manualCharacteristicRead = true;
            g.services = midiServices(fp30Props);
            g.emitConnectionState(BluetoothGatt.GATT_SUCCESS, BluetoothProfile.STATE_CONNECTED);
        };
        mgr1.adapter.scanner.activeCallback.onScanResult(1, new ScanResult(scannedUnbonded,
                new ScanRecord("FP-30", Collections.singletonList(new ParcelUuid(SERVICE)))));
        tx1.handler().advanceBy(BluetoothMidiTransport.SCAN_SETTLE_MS + 20);
        BluetoothGatt g1 = scannedUnbonded.openedGatts.get(0);
        g1.emitServicesDiscovered(BluetoothGatt.GATT_SUCCESS);
        tx1.handler().advanceBy(10);
        BluetoothGattCharacteristic ch1 = g1.getService(SERVICE).getCharacteristic(MIDI);
        g1.emitDescriptorWrite(ch1.getDescriptor(CCCD), BluetoothGatt.GATT_SUCCESS);
        tx1.handler().advanceBy(5);

        check(tx1.isReady(), "Unbonded scanned FP-30 is READY for TX playback");
        check(!tx1.isBonded(), "Unbonded scanned FP-30 reports isBonded() == false");
        checkEquals(0, g1.readCharacteristicCalls, "Must NOT call readCharacteristic on unbonded scanned FP-30 (no implicit pairing)");
        checkEquals(BluetoothDevice.BOND_NONE, scannedUnbonded.getBondState(), "Bond state remains BOND_NONE");
        check(hasLogContaining("CONNECT device=FP-30 source=scan physical_already_connected=false bonded=false"), "Logs CONNECT bonded=false");
        check(hasLogContaining("MIDI_READ_SKIPPED reason=unbonded source=scan"), "Logs MIDI_READ_SKIPPED source=scan");
        check(hasLogContaining("READY device=FP-30 source=scan write_type=NO_RESPONSE bonded=false bonded_state_unchanged=true"), "Logs READY bonded=false");
        check(states1.get(states1.size() - 1).contains("chưa ghép đôi"), "State text notes unbonded link");

        // Drain initial read-only RQ1s + read-only SettingsSheet probe (no RX replies from piano)
        for (int i = 0; i < 20; i++) {
            if (g1.inFlightWrite) g1.emitCharacteristicWriteDelayed(ch1, BluetoothGatt.GATT_SUCCESS, 5);
            tx1.handler().advanceBy(10);
        }
        int beforeProbe = g1.writes.size();
        sync1.refresh(false, false);
        for (int i = 0; i < 20; i++) {
            if (g1.inFlightWrite) g1.emitCharacteristicWriteDelayed(ch1, BluetoothGatt.GATT_SUCCESS, 5);
            tx1.handler().advanceBy(10);
        }
        List<byte[]> probeSysex = decodeAllSysex(g1.writes, beforeProbe);
        checkEquals(2, probeSysex.size(), "Unbonded auto-probe sends only read-only RQ1s (no unsolicited DT1 connection=1)");
        check(Arrays.equals(RolandParam.read(RolandParam.MASTER_VOLUME), probeSysex.get(0)), "1st probe is MASTER_VOLUME RQ1");
        check(Arrays.equals(RolandParam.read(RolandParam.MASTER_VOLUME_LIMIT), probeSysex.get(1)), "2nd probe is MASTER_VOLUME_LIMIT RQ1");
        checkEquals(null, uiVol1[0], "Volume slider stays strictly locked (null) when no RX arrives");

        // TX playback notes still transmit cleanly on the unbonded link
        long txBeforeNote = tx1.transmittedCount();
        tx1.handler().runOnLooper(() -> check(tx1.send(new byte[]{(byte) 0x90, 60, 80}), "TX Note On succeeds on unbonded link"));
        for (int i = 0; i < 10; i++) {
            if (g1.inFlightWrite) g1.emitCharacteristicWriteDelayed(ch1, BluetoothGatt.GATT_SUCCESS, 5);
            tx1.handler().advanceBy(10);
        }
        check(tx1.transmittedCount() > txBeforeNote, "TX note acknowledged on unbonded link");
        tx1.close();
        tx1.handler().advanceBy(10);

        // 2) Unbonded FP-30 already open in GATT connected list (Round 2 scenario): also reports bonded=false.
        Harness h2 = new Harness(36);
        h2.manager.adapter.bondedDevices.clear();
        BluetoothDevice existingUnbonded = new BluetoothDevice("FP-30", "AA:BB:CC:00:00:F3");
        existingUnbonded.bondState = BluetoothDevice.BOND_NONE;
        existingUnbonded.onConnect = g -> {
            g.manualCharacteristicRead = true;
            g.services = midiServices(fp30Props);
            g.emitConnectionState(BluetoothGatt.GATT_SUCCESS, BluetoothProfile.STATE_CONNECTED);
        };
        h2.manager.connectedDevices.add(existingUnbonded);
        h2.transport.connectExisting();
        h2.transport.handler().advanceBy(10);
        BluetoothGatt g2 = existingUnbonded.openedGatts.get(0);
        g2.emitServicesDiscovered(BluetoothGatt.GATT_SUCCESS);
        h2.transport.handler().advanceBy(10);
        g2.emitDescriptorWrite(g2.getService(SERVICE).getCharacteristic(MIDI).getDescriptor(CCCD), BluetoothGatt.GATT_SUCCESS);
        h2.transport.handler().advanceBy(5);
        check(h2.transport.isReady(), "Unbonded existing GATT FP-30 is READY");
        check(!h2.transport.isBonded(), "Unbonded existing GATT FP-30 reports isBonded() == false");
        checkEquals(0, g2.readCharacteristicCalls, "Unbonded existing GATT FP-30 skips readCharacteristic");
        check(hasLogContaining("CONNECT device=FP-30 source=existing physical_already_connected=true bonded=false"), "Logs existing bonded=false");
        check(hasLogContaining("MIDI_READ_SKIPPED reason=unbonded source=existing"), "Logs MIDI_READ_SKIPPED source=existing");
        h2.transport.close();
        h2.transport.handler().advanceBy(10);

        // 3) Bonded FP-30 found via scan (e.g. after user-approved pairing): performs MIDI_READ, isBonded() == true, RX unlocks volume.
        Harness h3 = new Harness(36);
        h3.manager.adapter.bondedDevices.clear();
        h3.transport.connectWithScan();
        h3.transport.handler().advanceBy(10);
        BluetoothDevice scannedBonded = new BluetoothDevice(null, "AA:BB:CC:00:00:F3");
        scannedBonded.bondState = BluetoothDevice.BOND_BONDED;
        scannedBonded.onConnect = g -> {
            g.services = midiServices(fp30Props);
            g.emitConnectionState(BluetoothGatt.GATT_SUCCESS, BluetoothProfile.STATE_CONNECTED);
        };
        h3.manager.adapter.scanner.activeCallback.onScanResult(1, new ScanResult(scannedBonded,
                new ScanRecord("FP-30", Collections.singletonList(new ParcelUuid(SERVICE)))));
        h3.transport.handler().advanceBy(BluetoothMidiTransport.SCAN_SETTLE_MS + 20);
        BluetoothGatt g3 = scannedBonded.openedGatts.get(0);
        g3.emitServicesDiscovered(BluetoothGatt.GATT_SUCCESS);
        h3.transport.handler().advanceBy(10);
        BluetoothGattCharacteristic ch3 = g3.getService(SERVICE).getCharacteristic(MIDI);
        g3.emitDescriptorWrite(ch3.getDescriptor(CCCD), BluetoothGatt.GATT_SUCCESS);
        h3.transport.handler().advanceBy(5);
        checkEquals(1, g3.readCharacteristicCalls, "Bonded scanned FP-30 performs BLE-MIDI readCharacteristic handshake");
        check(h3.transport.isReady(), "Bonded scanned FP-30 is READY");
        check(h3.transport.isBonded(), "Bonded scanned FP-30 reports isBonded() == true");
        check(hasLogContaining("READY device=FP-30 source=scan write_type=NO_RESPONSE bonded=true bonded_state_unchanged=true"), "Logs bonded=true");
        emitSysexNotification(g3, ch3, RolandParam.frame(RolandParam.CMD_DT1, RolandParam.MASTER_VOLUME, new byte[]{55}));
        h3.transport.handler().advanceBy(5);
        checkEquals(1, h3.params.size(), "Bonded scanned FP-30 receives RX_PARAM");
        checkEquals(55, h3.params.get(0)[1], "MASTER_VOLUME=55 received on bonded link");
        g3.emitConnectionState(BluetoothGatt.GATT_SUCCESS, BluetoothProfile.STATE_DISCONNECTED);
        h3.transport.handler().advanceBy(5);
        check(!h3.transport.isReady(), "Not ready after disconnect");
        check(!h3.transport.isBonded(), "isBonded() resets to false after disconnect");
        h3.transport.close();
        h3.transport.handler().advanceBy(10);
    }

    private static void emitBondBroadcast(Context ctx, BluetoothDevice device, int prev, int next) {
        Intent intent = new Intent(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
                .putExtra(BluetoothDevice.EXTRA_DEVICE, device)
                .putExtra(BluetoothDevice.EXTRA_PREVIOUS_BOND_STATE, prev)
                .putExtra(BluetoothDevice.EXTRA_BOND_STATE, next);
        ctx.dispatchBroadcast(intent);
    }

    private static void testOptInPairingRolandReadPathSucceedsAndReadsMasterVolume() {
        int fp30Props = BluetoothGattCharacteristic.PROPERTY_READ
                | BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE
                | BluetoothGattCharacteristic.PROPERTY_NOTIFY;
        Build.VERSION.SDK_INT = 36;
        SystemClock.reset();
        Log.clear();
        Context ctx = new Context();
        BluetoothManager mgr = new BluetoothManager();
        ctx.registerService(BluetoothManager.class, mgr);
        Integer[] uiVol = {null};
        MasterVolumeSync[] syncHolder = new MasterVolumeSync[1];
        BluetoothMidiTransport tx = new BluetoothMidiTransport(ctx, new BluetoothMidiTransport.Listener() {
            @Override public void onState(String state, boolean ready) {
                if (syncHolder[0] != null) syncHolder[0].onConnectionChanged(ready);
            }
            @Override public void onParam(int address, int value) {
                if (syncHolder[0] != null) syncHolder[0].onParam(address, value);
            }
            @Override public void onError(String message) {
                if (syncHolder[0] != null) syncHolder[0].onConnectionChanged(false);
            }
        });
        MasterVolumeSync sync = new MasterVolumeSync(tx, (v, l, seq) -> uiVol[0] = v);
        syncHolder[0] = sync;

        tx.connectWithScan();
        tx.handler().advanceBy(10);
        BluetoothDevice fp30 = new BluetoothDevice(null, "AA:BB:CC:00:00:F3");
        fp30.bondState = BluetoothDevice.BOND_NONE;
        fp30.onConnect = g -> {
            g.manualCharacteristicRead = true;
            g.services = midiServices(fp30Props);
            g.emitConnectionState(BluetoothGatt.GATT_SUCCESS, BluetoothProfile.STATE_CONNECTED);
        };
        mgr.adapter.scanner.activeCallback.onScanResult(1, new ScanResult(fp30,
                new ScanRecord("FP-30", Collections.singletonList(new ParcelUuid(SERVICE)))));
        tx.handler().advanceBy(BluetoothMidiTransport.SCAN_SETTLE_MS + 20);
        BluetoothGatt g = fp30.openedGatts.get(0);
        g.emitServicesDiscovered(BluetoothGatt.GATT_SUCCESS);
        tx.handler().advanceBy(10);
        BluetoothGattCharacteristic ch = g.getService(SERVICE).getCharacteristic(MIDI);
        g.emitDescriptorWrite(ch.getDescriptor(CCCD), BluetoothGatt.GATT_SUCCESS);
        tx.handler().advanceBy(5);

        // Drain initial connect RQ1s; verify NO unsolicited pairing or readCharacteristic occurred
        for (int i = 0; i < 20; i++) {
            if (g.inFlightWrite) g.emitCharacteristicWriteDelayed(ch, BluetoothGatt.GATT_SUCCESS, 5);
            tx.handler().advanceBy(10);
        }
        check(tx.isReady() && !tx.isBonded() && !tx.isPairing(), "Connected unbonded, not pairing");
        checkEquals(0, g.readCharacteristicCalls, "No readCharacteristic before explicit user opt-in");
        checkEquals(0, fp30.createBondCalls, "No createBond before explicit user opt-in");
        checkEquals(0, ctx.receivers.size(), "No bond receiver registered before opt-in");

        // User explicitly taps "Ghép đôi BLE-MIDI"
        tx.requestPairing();
        tx.handler().advanceBy(10);
        check(tx.isPairing(), "isPairing() true after opt-in requestPairing()");
        checkEquals(1, g.readCharacteristicCalls, "Roland path triggers readCharacteristic(MIDI) once");
        checkEquals(0, fp30.createBondCalls, "Roland path does not call createBond when read starts SMP");
        checkEquals(1, ctx.receivers.size(), "Bond receiver registered");
        checkEquals(Context.RECEIVER_EXPORTED, ctx.receivers.get(0).flags, "Uses RECEIVER_EXPORTED on API 33+");

        // Duplicate tap while pairing is ignored
        tx.requestPairing();
        tx.handler().advanceBy(5);
        checkEquals(1, g.readCharacteristicCalls, "Duplicate requestPairing() ignored while active");

        // Unrelated Bluetooth device bonding must be strictly ignored
        BluetoothDevice headphones = new BluetoothDevice("Headphones", "11:22:33:44:55:66");
        headphones.bondState = BluetoothDevice.BOND_BONDED;
        emitBondBroadcast(ctx, headphones, BluetoothDevice.BOND_BONDING, BluetoothDevice.BOND_BONDED);
        tx.handler().advanceBy(10);
        check(tx.isPairing() && !tx.isBonded(), "Unrelated device bond broadcast strictly ignored");

        // Android SMP starts LE_LEGACY pairing for FP-30 -> user approves in OS dialog
        fp30.bondState = BluetoothDevice.BOND_BONDING;
        emitBondBroadcast(ctx, fp30, BluetoothDevice.BOND_NONE, BluetoothDevice.BOND_BONDING);
        tx.handler().advanceBy(1000);
        check(tx.isPairing() && !tx.isBonded(), "Still awaiting user approval on OS dialog");
        checkEquals(0, fp30.createBondCalls, "No createBond fallback when SMP BOND_BONDING started");

        // User taps Pair on Android OS dialog -> BOND_BONDED -> Android completes retried readCharacteristic
        fp30.bondState = BluetoothDevice.BOND_BONDED;
        emitBondBroadcast(ctx, fp30, BluetoothDevice.BOND_BONDING, BluetoothDevice.BOND_BONDED);
        tx.handler().advanceBy(50);
        checkEquals(1, g.descriptorWriteCalls, "Waits briefly for retried readCharacteristic before rewriting CCCD");
        g.emitCharacteristicRead(ch, new byte[0], BluetoothGatt.GATT_SUCCESS);
        tx.handler().advanceBy(10);
        checkEquals(2, g.descriptorWriteCalls, "Re-writes CCCD on the newly encrypted bonded link");
        int writesBeforePostPair = g.writes.size();
        g.emitDescriptorWrite(ch.getDescriptor(CCCD), BluetoothGatt.GATT_SUCCESS);
        tx.handler().advanceBy(10);

        check(tx.isReady() && tx.isBonded() && !tx.isPairing(), "Link is now READY and BONDED");
        checkEquals(0, ctx.receivers.size(), "Bond receiver cleanly unregistered after completion");
        checkEquals(0, fp30.createBondCalls, "Pure Roland read path completed without createBond()");
        check(hasLogContaining("PAIR_COMPLETE device=FP-30 bonded=true"), "Logs PAIR_COMPLETE");
        check(hasLogContaining("TX_RQ1 address=1000213,1000214 reason=post_pair"), "Logs post_pair TX_RQ1");

        // Drain post-pair RQ1s and verify ONLY whitelisted RQ1 sent, slider STILL locked until real RX arrives
        for (int i = 0; i < 20; i++) {
            if (g.inFlightWrite) g.emitCharacteristicWriteDelayed(ch, BluetoothGatt.GATT_SUCCESS, 5);
            tx.handler().advanceBy(10);
        }
        List<byte[]> postPairSysex = decodeAllSysex(g.writes, writesBeforePostPair);
        checkEquals(2, postPairSysex.size(), "Post-pair sends MASTER_VOLUME + MASTER_VOLUME_LIMIT RQ1");
        check(Arrays.equals(RolandParam.read(RolandParam.MASTER_VOLUME), postPairSysex.get(0)), "1st post-pair is MASTER_VOLUME RQ1");
        check(Arrays.equals(RolandParam.read(RolandParam.MASTER_VOLUME_LIMIT), postPairSysex.get(1)), "2nd post-pair is MASTER_VOLUME_LIMIT RQ1");
        checkEquals(null, uiVol[0], "Slider stays strictly locked until real RX_PARAM arrives");

        // Real FP-30 RX reply arrives -> unlocks slider at real value 38
        emitSysexNotification(g, ch, RolandParam.frame(RolandParam.CMD_DT1, RolandParam.MASTER_VOLUME, new byte[]{38}));
        tx.handler().advanceBy(10);
        checkEquals(Integer.valueOf(38), uiVol[0], "Slider unlocked at real FP-30 volume 38");

        tx.close();
        tx.handler().advanceBy(10);
    }

    private static void testOptInPairingCancelTimeoutRetryAndStaleCallbacksPreserveTx() {
        int fp30Props = BluetoothGattCharacteristic.PROPERTY_READ
                | BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE
                | BluetoothGattCharacteristic.PROPERTY_NOTIFY;
        Harness h = new Harness(36);
        h.manager.adapter.bondedDevices.clear();
        h.transport.connectWithScan();
        h.transport.handler().advanceBy(10);
        BluetoothDevice fp30 = new BluetoothDevice(null, "AA:BB:CC:00:00:F3");
        fp30.bondState = BluetoothDevice.BOND_NONE;
        fp30.onConnect = g -> {
            g.manualCharacteristicRead = true;
            g.services = midiServices(fp30Props);
            g.emitConnectionState(BluetoothGatt.GATT_SUCCESS, BluetoothProfile.STATE_CONNECTED);
        };
        h.manager.adapter.scanner.activeCallback.onScanResult(1, new ScanResult(fp30,
                new ScanRecord("FP-30", Collections.singletonList(new ParcelUuid(SERVICE)))));
        h.transport.handler().advanceBy(BluetoothMidiTransport.SCAN_SETTLE_MS + 20);
        BluetoothGatt g = fp30.openedGatts.get(0);
        g.emitServicesDiscovered(BluetoothGatt.GATT_SUCCESS);
        h.transport.handler().advanceBy(10);
        BluetoothGattCharacteristic ch = g.getService(SERVICE).getCharacteristic(MIDI);
        g.emitDescriptorWrite(ch.getDescriptor(CCCD), BluetoothGatt.GATT_SUCCESS);
        h.transport.handler().advanceBy(5);
        h.ackAllInFlight(g, ch, 5);

        // 1) User rejects OS pairing dialog (BOND_BONDING -> BOND_NONE)
        h.transport.requestPairing();
        h.transport.handler().advanceBy(10);
        fp30.bondState = BluetoothDevice.BOND_BONDING;
        emitBondBroadcast(h.context, fp30, BluetoothDevice.BOND_NONE, BluetoothDevice.BOND_BONDING);
        h.transport.handler().advanceBy(50);
        fp30.bondState = BluetoothDevice.BOND_NONE;
        emitBondBroadcast(h.context, fp30, BluetoothDevice.BOND_BONDING, BluetoothDevice.BOND_NONE);
        h.transport.handler().advanceBy(10);

        check(h.transport.isReady() && !h.transport.isBonded() && !h.transport.isPairing(), "Rejected pairing preserves ready unbonded link");
        checkEquals(0, h.context.receivers.size(), "Bond receiver unregistered after rejection");
        check(h.transport.pairingNotice() != null && h.transport.pairingNotice().contains("hủy"), "Notice explains pairing cancelled");
        // Stale read error arriving after rejection is ignored
        g.emitCharacteristicRead(ch, new byte[0], 15);
        h.transport.handler().advanceBy(10);
        check(h.transport.isReady() && h.errors.isEmpty(), "Stale read callback after cancel does not disturb link");
        // TX note playback still works after user rejected pairing!
        long txBefore = h.transport.transmittedCount();
        h.transport.handler().runOnLooper(() -> check(h.transport.send(new byte[]{(byte) 0x90, 60, 90}), "TX note works after pairing rejected"));
        h.ackAllInFlight(g, ch, 5);
        check(h.transport.transmittedCount() > txBefore, "TX note delivered after pairing rejected");

        // 2) In-app cancelPairing() stops waiting and ignores stale BOND_BONDED from old token? (Wait: if not bonded, ignores stale broadcast)
        h.transport.requestPairing();
        h.transport.handler().advanceBy(10);
        check(h.transport.isPairing(), "Retry #1 started");
        h.transport.cancelPairing();
        h.transport.handler().advanceBy(10);
        check(h.transport.isReady() && !h.transport.isPairing() && !h.transport.isBonded(), "cancelPairing() stops waiting while preserving TX");
        checkEquals(0, h.context.receivers.size(), "Bond receiver unregistered on cancelPairing()");
        // Stale late read callback ignored
        g.emitCharacteristicRead(ch, new byte[0], 15);
        h.transport.handler().advanceBy(10);
        check(h.transport.isReady() && !h.transport.isPairing(), "Stale read after cancelPairing() ignored");

        // 3) Pairing timeout after PAIRING_TIMEOUT_MS (30s) keeps TX active and allows retry
        h.transport.requestPairing();
        h.transport.handler().advanceBy(10);
        fp30.bondState = BluetoothDevice.BOND_BONDING;
        emitBondBroadcast(h.context, fp30, BluetoothDevice.BOND_NONE, BluetoothDevice.BOND_BONDING);
        h.transport.handler().advanceBy(BluetoothMidiTransport.PAIRING_TIMEOUT_MS + 50);
        check(h.transport.isReady() && !h.transport.isPairing() && !h.transport.isBonded(), "Timeout ends pairing gracefully without disconnecting");
        checkEquals(0, h.context.receivers.size(), "Bond receiver unregistered on timeout");
        check(hasLogContaining("PAIR_TIMEOUT"), "Logs PAIR_TIMEOUT");
        check(h.transport.pairingNotice() != null && h.transport.pairingNotice().contains("Hết thời gian"), "Notice reports timeout");

        // 4) Retry after timeout succeeds cleanly
        fp30.bondState = BluetoothDevice.BOND_NONE;
        h.transport.requestPairing();
        h.transport.handler().advanceBy(10);
        check(h.transport.isPairing(), "Retry after timeout starts cleanly");
        fp30.bondState = BluetoothDevice.BOND_BONDED;
        emitBondBroadcast(h.context, fp30, BluetoothDevice.BOND_BONDING, BluetoothDevice.BOND_BONDED);
        h.transport.handler().advanceBy(BluetoothMidiTransport.POST_BOND_READ_SETTLE_MS + 20);
        g.emitDescriptorWrite(ch.getDescriptor(CCCD), BluetoothGatt.GATT_SUCCESS);
        h.transport.handler().advanceBy(10);
        g.emitCharacteristicRead(ch, new byte[0], BluetoothGatt.GATT_SUCCESS);
        h.transport.handler().advanceBy(10);
        check(h.transport.isReady() && h.transport.isBonded() && !h.transport.isPairing(), "Retry after timeout reaches bonded state");
        checkEquals(0, h.context.receivers.size(), "No receiver leak after retry success");
        h.transport.close();
        h.transport.handler().advanceBy(10);
    }

    private static void testOptInPairingWaitsForInFlightWriteAuthFallbackAndBondDisconnectReconnect() {
        int fp30Props = BluetoothGattCharacteristic.PROPERTY_READ
                | BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE
                | BluetoothGattCharacteristic.PROPERTY_NOTIFY;

        // 1) In-flight write deferral + OEM auth-error fallback to createBond()
        Harness h1 = new Harness(36);
        h1.manager.adapter.bondedDevices.clear();
        h1.transport.connectWithScan();
        h1.transport.handler().advanceBy(10);
        BluetoothDevice fp1 = new BluetoothDevice(null, "AA:BB:CC:00:00:F3");
        fp1.bondState = BluetoothDevice.BOND_NONE;
        fp1.onConnect = g -> {
            g.manualCharacteristicRead = true;
            g.services = midiServices(fp30Props);
            g.emitConnectionState(BluetoothGatt.GATT_SUCCESS, BluetoothProfile.STATE_CONNECTED);
        };
        h1.manager.adapter.scanner.activeCallback.onScanResult(1, new ScanResult(fp1,
                new ScanRecord("FP-30", Collections.singletonList(new ParcelUuid(SERVICE)))));
        h1.transport.handler().advanceBy(BluetoothMidiTransport.SCAN_SETTLE_MS + 20);
        BluetoothGatt g1 = fp1.openedGatts.get(0);
        g1.emitServicesDiscovered(BluetoothGatt.GATT_SUCCESS);
        h1.transport.handler().advanceBy(10);
        BluetoothGattCharacteristic ch1 = g1.getService(SERVICE).getCharacteristic(MIDI);
        g1.emitDescriptorWrite(ch1.getDescriptor(CCCD), BluetoothGatt.GATT_SUCCESS);
        h1.transport.handler().advanceBy(5);

        // Packet 1 of initial RQ1 is currently in flight (g1.inFlightWrite == true)
        check(g1.inFlightWrite, "Initial RQ1 write is in flight");
        h1.transport.requestPairing();
        h1.transport.handler().advanceBy(10);
        check(h1.transport.isPairing(), "Pairing active in WAITING_WRITE_DRAIN");
        checkEquals(0, g1.readCharacteristicCalls, "Must NOT issue readCharacteristic while write is in flight");

        // Finish in-flight write -> readCharacteristic now submits cleanly (no GATT collision!)
        g1.emitCharacteristicWrite(ch1, BluetoothGatt.GATT_SUCCESS);
        h1.transport.handler().advanceBy(10);
        checkEquals(1, g1.readCharacteristicCalls, "readCharacteristic submits right after in-flight write finishes");

        // Simulate OEM stack returning status=15 (INSUFFICIENT_ENCRYPTION) without auto-starting SMP
        g1.emitCharacteristicRead(ch1, new byte[0], 15);
        h1.transport.handler().advanceBy(BluetoothMidiTransport.PAIRING_AUTH_FALLBACK_MS + 20);
        checkEquals(1, fp1.createBondCalls, "Falls back once to createBond() when OEM does not auto-start SMP");
        check(hasLogContaining("PAIR_FALLBACK_CREATE_BOND"), "Logs fallback createBond");

        // User approves OS dialog -> BOND_BONDED -> CCCD + post-bond read -> bonded!
        fp1.bondState = BluetoothDevice.BOND_BONDED;
        emitBondBroadcast(h1.context, fp1, BluetoothDevice.BOND_BONDING, BluetoothDevice.BOND_BONDED);
        h1.transport.handler().advanceBy(10);
        g1.emitDescriptorWrite(ch1.getDescriptor(CCCD), BluetoothGatt.GATT_SUCCESS);
        h1.transport.handler().advanceBy(10);
        g1.emitCharacteristicRead(ch1, new byte[0], BluetoothGatt.GATT_SUCCESS);
        h1.transport.handler().advanceBy(10);
        check(h1.transport.isReady() && h1.transport.isBonded() && !h1.transport.isPairing(), "Fallback path finishes bonded cleanly");
        h1.transport.close();
        h1.transport.handler().advanceBy(10);

        // 2) GATT disconnects right after BOND_BONDED -> auto-reconnects cleanly to the bonded FP-30
        Harness h2 = new Harness(36);
        h2.manager.adapter.bondedDevices.clear();
        h2.transport.connectWithScan();
        h2.transport.handler().advanceBy(10);
        BluetoothDevice fp2 = new BluetoothDevice(null, "AA:BB:CC:00:00:F3");
        fp2.bondState = BluetoothDevice.BOND_NONE;
        fp2.onConnect = g -> {
            g.manualCharacteristicRead = true;
            g.services = midiServices(fp30Props);
            g.emitConnectionState(BluetoothGatt.GATT_SUCCESS, BluetoothProfile.STATE_CONNECTED);
        };
        h2.manager.adapter.scanner.activeCallback.onScanResult(1, new ScanResult(fp2,
                new ScanRecord("FP-30", Collections.singletonList(new ParcelUuid(SERVICE)))));
        h2.transport.handler().advanceBy(BluetoothMidiTransport.SCAN_SETTLE_MS + 20);
        BluetoothGatt g2a = fp2.openedGatts.get(0);
        g2a.emitServicesDiscovered(BluetoothGatt.GATT_SUCCESS);
        h2.transport.handler().advanceBy(10);
        BluetoothGattCharacteristic ch2a = g2a.getService(SERVICE).getCharacteristic(MIDI);
        g2a.emitDescriptorWrite(ch2a.getDescriptor(CCCD), BluetoothGatt.GATT_SUCCESS);
        h2.transport.handler().advanceBy(5);
        h2.ackAllInFlight(g2a, ch2a, 5);

        h2.transport.requestPairing();
        h2.transport.handler().advanceBy(10);
        // User approves -> BOND_BONDED -> FP-30 drops old unencrypted GATT link immediately
        fp2.bondState = BluetoothDevice.BOND_BONDED;
        g2a.emitConnectionState(8, BluetoothProfile.STATE_DISCONNECTED);
        h2.transport.handler().advanceBy(10);
        check(g2a.closed, "Old GATT closed after post-bond disconnect");
        check(h2.errors.isEmpty(), "Post-bond disconnect triggers clean reconnect instead of fatal error");
        check(hasLogContaining("PAIR_RECONNECT_AFTER_BOND"), "Logs PAIR_RECONNECT_AFTER_BOND");

        // 500ms later: reconnects automatically to the now-bonded FP-30!
        h2.transport.handler().advanceBy(BluetoothMidiTransport.POST_BOND_RECONNECT_DELAY_MS + 20);
        checkEquals(2, fp2.openedGatts.size(), "Opened fresh GATT to bonded FP-30");
        BluetoothGatt g2b = fp2.openedGatts.get(1);
        g2b.emitServicesDiscovered(BluetoothGatt.GATT_SUCCESS);
        h2.transport.handler().advanceBy(10);
        BluetoothGattCharacteristic ch2b = g2b.getService(SERVICE).getCharacteristic(MIDI);
        g2b.emitDescriptorWrite(ch2b.getDescriptor(CCCD), BluetoothGatt.GATT_SUCCESS);
        h2.transport.handler().advanceBy(10);
        checkEquals(1, g2b.readCharacteristicCalls, "Reconnected bonded FP-30 runs standard BLE-MIDI read handshake");
        g2b.emitCharacteristicRead(ch2b, new byte[0], BluetoothGatt.GATT_SUCCESS);
        h2.transport.handler().advanceBy(10);
        check(h2.transport.isReady() && h2.transport.isBonded(), "Reconnected link is READY and BONDED");
        emitSysexNotification(g2b, ch2b, RolandParam.frame(RolandParam.CMD_DT1, RolandParam.MASTER_VOLUME, new byte[]{64}));
        h2.transport.handler().advanceBy(10);
        checkEquals(1, h2.params.size(), "RX_PARAM delivered on reconnected bonded link");
        checkEquals(64, h2.params.get(0)[1], "MASTER_VOLUME=64 received");
        h2.transport.close();
        h2.transport.handler().advanceBy(10);
    }

    private static void testOptInPairingJoinsActiveBondingIgnoresStrayReadAndContinuousSliderDragBack() {
        int fp30Props = BluetoothGattCharacteristic.PROPERTY_READ
                | BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE
                | BluetoothGattCharacteristic.PROPERTY_NOTIFY;

        // 1) Joining an already-BOND_BONDING device avoids duplicate readCharacteristic and ignores stray onCharacteristicRead
        Harness h = new Harness(36);
        h.manager.adapter.bondedDevices.clear();
        h.transport.connectWithScan();
        h.transport.handler().advanceBy(10);
        BluetoothDevice fp30 = new BluetoothDevice(null, "AA:BB:CC:00:00:F3");
        fp30.bondState = BluetoothDevice.BOND_NONE;
        fp30.onConnect = g -> {
            g.manualCharacteristicRead = true;
            g.services = midiServices(fp30Props);
            g.emitConnectionState(BluetoothGatt.GATT_SUCCESS, BluetoothProfile.STATE_CONNECTED);
        };
        h.manager.adapter.scanner.activeCallback.onScanResult(1, new ScanResult(fp30,
                new ScanRecord("FP-30", Collections.singletonList(new ParcelUuid(SERVICE)))));
        h.transport.handler().advanceBy(BluetoothMidiTransport.SCAN_SETTLE_MS + 20);
        BluetoothGatt g = fp30.openedGatts.get(0);
        g.emitServicesDiscovered(BluetoothGatt.GATT_SUCCESS);
        h.transport.handler().advanceBy(10);
        BluetoothGattCharacteristic ch = g.getService(SERVICE).getCharacteristic(MIDI);
        g.emitDescriptorWrite(ch.getDescriptor(CCCD), BluetoothGatt.GATT_SUCCESS);
        h.transport.handler().advanceBy(5);
        h.ackAllInFlight(g, ch, 5);

        // Simulate OS already in BOND_BONDING when user clicks "Ghép đôi BLE-MIDI" again
        fp30.bondState = BluetoothDevice.BOND_BONDING;
        h.transport.requestPairing();
        h.transport.handler().advanceBy(10);
        check(h.transport.isPairing(), "Joined active BOND_BONDING cleanly");
        checkEquals(0, g.readCharacteristicCalls, "Must NOT issue redundant readCharacteristic when already BOND_BONDING");
        check(hasLogContaining("PAIR_JOIN_BONDING device=FP-30"), "Logs PAIR_JOIN_BONDING");

        // Stray onCharacteristicRead arriving while !pairReadInFlight must be ignored (no fallback createBond!)
        g.emitCharacteristicRead(ch, new byte[0], 15);
        h.transport.handler().advanceBy(BluetoothMidiTransport.PAIRING_AUTH_FALLBACK_MS + 50);
        checkEquals(0, fp30.createBondCalls, "Stray onCharacteristicRead does not trigger fallback createBond");
        check(h.transport.isPairing(), "Still cleanly awaiting BOND_BONDED");

        // User approves OS dialog -> BOND_BONDED -> CCCD + post-bond read -> bonded!
        fp30.bondState = BluetoothDevice.BOND_BONDED;
        emitBondBroadcast(h.context, fp30, BluetoothDevice.BOND_BONDING, BluetoothDevice.BOND_BONDED);
        h.transport.handler().advanceBy(10);
        g.emitDescriptorWrite(ch.getDescriptor(CCCD), BluetoothGatt.GATT_SUCCESS);
        h.transport.handler().advanceBy(10);
        g.emitCharacteristicRead(ch, new byte[0], BluetoothGatt.GATT_SUCCESS);
        h.transport.handler().advanceBy(10);
        check(h.transport.isReady() && h.transport.isBonded() && !h.transport.isPairing(), "Joined BOND_BONDING completes bonded");
        h.transport.close();
        h.transport.handler().advanceBy(10);

        // 2) Continuous slider drag-back-to-lastSent (71 -> 68 -> 65 -> 68 within 80ms) cancels stale sendTask and confirms cleanly
        Build.VERSION.SDK_INT = 36;
        SystemClock.reset();
        Log.clear();
        Context ctx2 = new Context();
        BluetoothManager mgr2 = new BluetoothManager();
        BluetoothDevice fp2 = new BluetoothDevice("FP-30", "AA:BB:CC:00:00:F3");
        fp2.bondState = BluetoothDevice.BOND_BONDED;
        mgr2.adapter.bondedDevices.add(fp2);
        ctx2.registerService(BluetoothManager.class, mgr2);
        Integer[] uiVol = {null};
        MasterVolumeSync[] syncHolder = new MasterVolumeSync[1];
        BluetoothMidiTransport tx2 = new BluetoothMidiTransport(ctx2, new BluetoothMidiTransport.Listener() {
            @Override public void onState(String state, boolean ready) {
                if (syncHolder[0] != null) syncHolder[0].onConnectionChanged(ready);
            }
            @Override public void onParam(int address, int value) {
                if (syncHolder[0] != null) syncHolder[0].onParam(address, value);
            }
            @Override public void onError(String message) {
                if (syncHolder[0] != null) syncHolder[0].onConnectionChanged(false);
            }
        });
        MasterVolumeSync sync = new MasterVolumeSync(tx2, (v, l, seq) -> uiVol[0] = v);
        syncHolder[0] = sync;

        fp2.onConnect = g2 -> {
            g2.services = midiServices(fp30Props);
            g2.emitConnectionState(BluetoothGatt.GATT_SUCCESS, BluetoothProfile.STATE_CONNECTED);
        };
        tx2.connectExisting();
        tx2.handler().advanceBy(10);
        BluetoothGatt g2 = fp2.openedGatts.get(0);
        g2.emitServicesDiscovered(BluetoothGatt.GATT_SUCCESS);
        tx2.handler().advanceBy(10);
        BluetoothGattCharacteristic ch2 = g2.getService(SERVICE).getCharacteristic(MIDI);
        g2.emitDescriptorWrite(ch2.getDescriptor(CCCD), BluetoothGatt.GATT_SUCCESS);
        tx2.handler().advanceBy(10);
        for (int i = 0; i < 20; i++) {
            if (g2.inFlightWrite) g2.emitCharacteristicWriteDelayed(ch2, BluetoothGatt.GATT_SUCCESS, 5);
            tx2.handler().advanceBy(10);
        }
        emitSysexNotification(g2, ch2, RolandParam.frame(RolandParam.CMD_DT1, RolandParam.MASTER_VOLUME, new byte[]{71}));
        tx2.handler().advanceBy(5);
        checkEquals(Integer.valueOf(71), uiVol[0], "Initial volume 71 read from FP-30");

        int beforeDrag = g2.writes.size();
        sync.setUserVolume(68, 1L); // t=0: immediately sends CONNECTION=1 + DT1 68
        tx2.handler().advanceBy(30);
        sync.setUserVolume(65, 2L); // t=30: schedules throttled sendTask at t=80
        tx2.handler().advanceBy(20);
        sync.setUserVolume(68, 3L); // t=50: drags back to 68 == lastSent -> cancels stale sendTask, confirms at t=300
        for (int i = 0; i < 45; i++) {
            if (g2.inFlightWrite) g2.emitCharacteristicWriteDelayed(ch2, BluetoothGatt.GATT_SUCCESS, 5);
            tx2.handler().advanceBy(10);
        }
        List<byte[]> dragSysex = decodeAllSysex(g2.writes, beforeDrag);
        checkEquals(3, dragSysex.size(), "Drag 71->68->65->68 sends exactly CONNECTION=1, single DT1 68, and 1 confirm RQ1");
        check(Arrays.equals(RolandParam.announceConnection(), dragSysex.get(0)), "1st is CONNECTION=1");
        check(Arrays.equals(RolandParam.writeMasterVolume(68), dragSysex.get(1)), "2nd is single DT1 68 (no duplicate 65 or 68)");
        check(Arrays.equals(RolandParam.read(RolandParam.MASTER_VOLUME), dragSysex.get(2)), "3rd is confirm RQ1");
        emitSysexNotification(g2, ch2, RolandParam.frame(RolandParam.CMD_DT1, RolandParam.MASTER_VOLUME, new byte[]{68}));
        tx2.handler().advanceBy(10);
        checkEquals(Integer.valueOf(68), uiVol[0], "Confirmed volume 68 without flicker");
        tx2.close();
        tx2.handler().advanceBy(10);
    }
}
