#!/usr/bin/env python3
"""Measure paired 48 kHz mono PCM from RhythmAudioFixture's level mode."""
import math
import struct
import sys
import wave

RATE = 48_000
# ITU-R BS.1770-5 Annex 1, Tables 1 and 2, for sample rate exactly 48 kHz.
SHELF = (1.53512485958697, -2.69169618940638, 1.19839281085285, -1.69065929318241, 0.73248077421585)
RLB = (1.0, -2.0, 1.0, -1.99004745483398, 0.99007225036621)
WINDOWS = {
    "C4 v99 click off": (0.5, 1.5),
    "C4 v100 click off": (2.5, 3.5),
    "chords sustain+click": (4.0, 6.0),
    "aligned 48 v127+click": (8.0, 9.5),
    "whole file": (0.0, 11.0),
}


def biquad(samples, coeffs):
    b0, b1, b2, a1, a2 = coeffs
    x1 = x2 = y1 = y2 = 0.0
    for x in samples:
        y = b0*x + b1*x1 + b2*x2 - a1*y1 - a2*y2
        x1, x2, y1, y2 = x, x1, y, y1
        yield y


def db(power):
    return 10 * math.log10(power) if power > 0 else -math.inf


def lufs(samples):
    sums = [0.0]
    for s in biquad(biquad(samples, SHELF), RLB):
        sums.append(sums[-1] + s*s)
    width = RATE * 4 // 10
    block_powers = [(sums[i+width] - sums[i]) / width
                    for i in range(0, len(sums)-width, RATE // 10)]
    absolute = [x for x in block_powers if db(x) - .691 > -70.0]
    if not absolute:
        return -math.inf
    relative = sum(absolute) / len(absolute) / 10
    gated = [x for x in absolute if x > relative]
    return db(sum(gated) / len(gated)) - .691


def read(path):
    with wave.open(path, "rb") as file:
        assert (file.getnchannels(), file.getsampwidth(), file.getframerate(), file.getnframes()) == (
            1, 2, RATE, 11 * RATE)
        return struct.unpack("<528000h", file.readframes(file.getnframes()))


def measure(data, start, end):
    pcm = data[round(start*RATE):round(end*RATE)]
    samples = [x / 32768 for x in pcm]
    peak = max(abs(x) for x in samples)
    return (db(sum(x*x for x in samples) / len(samples)), lufs(samples), db(peak*peak),
            sum(x in (-32768, 32767) for x in pcm))


def main(a_path, b_path):
    ref = lufs(math.sin(math.tau * 997 * i / RATE) for i in range(RATE))
    assert abs(ref - (-3.01)) < .03, f"997 Hz calibration mismatch: {ref:.3f}"
    print(f"Mono 48 kHz 997 Hz sine calibration: {ref:.3f} LUFS (reference -3.01)")
    a, b = read(a_path), read(b_path)
    print("Window | RMS A/B/delta dBFS | LUFS A/B/delta | sample peak A/B/delta dBFS | rail A/B")
    for label, bounds in WINDOWS.items():
        m, n = measure(a, *bounds), measure(b, *bounds)
        cells = " | ".join(f"{x:.2f}/{y:.2f}/{y-x:+.2f}" for x, y in zip(m[:3], n[:3]))
        print(f"{label} | {cells} | {m[3]}/{n[3]}")
        assert m[3] == n[3] == 0 and n[2] < -1.9
        if label.startswith("C4"):
            assert all(5.99 <= y-x <= 6.05 for x, y in zip(m[:3], n[:3]))


if __name__ == "__main__":
    main(*sys.argv[1:])
