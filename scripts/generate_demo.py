#!/usr/bin/env python3
"""Generate an original, quiet C-major phrase without changing instrument settings."""
from pathlib import Path
import hashlib
import struct

ROOT = Path(__file__).resolve().parents[1]
NOTES = [60, 64, 67, 72, 71, 67, 64, 60]


def vlq(value):
    result = [value & 127]
    value >>= 7
    while value:
        result.insert(0, (value & 127) | 128)
        value >>= 7
    return bytes(result)


def generate():
    track = bytearray(b'\x00\xff\x51\x03\x07\xa1\x20')
    for index, note in enumerate(NOTES):
        track += vlq(0 if index == 0 else 48) + bytes([0x90, note, 45])
        track += vlq(432) + bytes([0x80, note, 0])
    track += vlq(48) + b'\xb0\x40\x00\x00\xff\x2f\x00'
    return b'MThd' + struct.pack('>IHHH', 6, 0, 1, 480) + b'MTrk' + struct.pack('>I', len(track)) + track


if __name__ == '__main__':
    data = generate()
    for relative in ['app/src/main/assets/demo.mid', 'demo/demo.mid']:
        target = ROOT / relative
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_bytes(data)
        print(f'{relative}: {len(data)} bytes SHA256={hashlib.sha256(data).hexdigest()}')
    print(f'Notes={NOTES}; channel=1; velocity=45; PPQ=480; tempo=120 BPM; duration=4000000 us')
