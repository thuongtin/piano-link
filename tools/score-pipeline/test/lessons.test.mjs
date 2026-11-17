import test from 'node:test';
import assert from 'node:assert/strict';
import { key, degree, midi, pitch, voice, toHumdrum, fingerForId, scaleFingering, SCALE_THUMBS, chromaticFinger, transposePitch, keyName } from '../lessons-lib.mjs';

function fingering(tonic, mode, hand, octaves = 1) {
  const k = key(tonic, mode);
  const steps = [];
  for (let d = 0; d <= 7 * octaves; d++) steps.push(degree(k, d, 4, mode === 'minor').step);
  return scaleFingering(steps, SCALE_THUMBS[mode][tonic][hand === 'right' ? 0 : 1], hand).join('');
}

test('major scale fingering matches the standard tables', () => {
  const rh = { c: '12312345', g: '12312345', d: '12312345', a: '12312345', e: '12312345', b: '12312345', f: '12341234', bb: '41231234', eb: '31234123', ab: '34123123', db: '23123412', 'f#': '23412312' };
  const lh = { c: '54321321', g: '54321321', d: '54321321', a: '54321321', e: '54321321', b: '43214321', f: '54321321', bb: '32143213', eb: '32143213', ab: '32143213', db: '32143213', 'f#': '43213214' };
  for (const t of Object.keys(rh)) {
    assert.equal(fingering(t, 'major', 'right'), rh[t], `RH ${t}`);
    assert.equal(fingering(t, 'major', 'left'), lh[t], `LH ${t}`);
  }
});

test('two-octave fingering keeps the thumb inside and outer fingers at the ends', () => {
  assert.equal(fingering('c', 'major', 'right', 2), '123123412312345');
  assert.equal(fingering('c', 'major', 'left', 2), '543213214321321');
  assert.equal(fingering('f', 'major', 'right', 2), '123412312341234');
  assert.equal(fingering('b', 'major', 'left', 2), '432143213214321');
  assert.equal(fingering('bb', 'major', 'right', 2), '412312341231234');
});

test('harmonic minor scales: pitches and fingering', () => {
  const a = key('a', 'minor');
  const pitches = [];
  for (let d = 0; d <= 7; d++) pitches.push(midi(degree(a, d, 3, true)));
  assert.deepEqual(pitches, [57, 59, 60, 62, 64, 65, 68, 69]);
  assert.equal(fingering('a', 'minor', 'right'), '12312345');
  assert.equal(fingering('f', 'minor', 'right'), '12341234');
  assert.equal(fingering('b', 'minor', 'left'), '43214321');
  const c = key('c', 'minor');
  assert.equal(degree(c, 6, 4, true).alter, 0); // B natural against three flats
});

test('chromatic fingering', () => {
  const up = Array.from({ length: 13 }, (_, i) => 60 + i);
  assert.equal(up.map(p => chromaticFinger(p, 'right')).join(''), '2313123131312');
  assert.equal(up.map(p => chromaticFinger(p, 'left')).join(''), '1313213131321');
});

test('transposition keeps scale degrees and chromatic offsets', () => {
  const c = key('c'), g = key('g'), f = key('f');
  assert.equal(midi(transposePitch(pitch('b3'), c, g)), 66); // leading tone -> F#4
  assert.equal(midi(transposePitch(pitch('f4'), c, f)), 70); // fourth degree -> Bb4
  assert.equal(midi(transposePitch(pitch('c3'), c, f, -1)), 41);
  assert.equal(keyName(key('bb')), 'Si giáng trưởng');
  assert.equal(keyName(key('f#', 'minor')), 'Fa thăng thứ');
});

test('humdrum output: bars, beams, naturals and finger lookup', () => {
  const h = toHumdrum({ title: 'T', k: key('g'), meter: '4/4', bpm: 60, rh: voice('8g4:1 a4:2 4b4:3 2f4:1 | 1g4+b4+d5:135 |'), lh: null });
  const lines = h.kern.split('\n');
  assert.equal(h.bars, 2);
  assert.equal(h.hands, 'right');
  assert.ok(lines.includes('*k[f#]\t*\t*k[f#]\t*'));
  const first = lines.findIndex(l => l.startsWith('1r\t.\t8gL\t1'));
  assert.ok(first > 0, 'beam start and whole-bar rest in the empty hand');
  assert.ok(lines.includes('.\t.\t8aJ\t2'));
  assert.ok(lines.includes('.\t.\t2fn\t1'), 'explicit natural against the key signature');
  assert.equal(fingerForId(`note-L${first + 1}F3`, h.fingerAt), 1);
  const chord = lines.findIndex(l => l.includes('1g 1b 1dd'));
  assert.equal(fingerForId(`note-L${chord + 1}F3S3`, h.fingerAt), 5);
  assert.equal(fingerForId('measure-L1', h.fingerAt), null);
  const two = toHumdrum({ title: 'T', k: key('c'), meter: '4/4', bpm: 60, rh: null, lh: voice('1c3+e3+g3:531 |') });
  const row = two.kern.split('\n').findIndex(l => l.startsWith('1C 1E 1G\t1 3 5\t1r'));
  assert.ok(row > 0, 'left-hand chord fingers are written top note first');
  assert.equal(fingerForId(`note-L${row + 1}F1S1`, two.fingerAt), 5);
});

test('layout rejects broken bars', () => {
  assert.throws(() => toHumdrum({ title: 'T', k: key('c'), meter: '4/4', bpm: 60, rh: voice('4c4 2d4 2e4'), lh: null }), /crosses a barline/);
  assert.throws(() => toHumdrum({ title: 'T', k: key('c'), meter: '3/4', bpm: 60, rh: voice('4c4 d4'), lh: null }), /incomplete/);
  assert.throws(() => toHumdrum({ title: 'T', k: key('c'), meter: '4/4', bpm: 60, rh: voice('4c4 d4 | e4 f4'), lh: null }), /bar check/);
  assert.throws(() => voice('c4'), /no duration/);
});
