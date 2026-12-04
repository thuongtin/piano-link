import test from 'node:test';
import assert from 'node:assert/strict';
import { key, degree, midi, pitch, voice, toHumdrum, fingerForId, scaleFingering, SCALE_THUMBS, chromaticFinger, transposePitch, keyName } from '../lessons-lib.mjs';
import { STAGES } from '../lessons-content.mjs';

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

test('slurs: single notes, beams, chords, adjacent/elided slurs and validation', () => {
  const h = toHumdrum({
    title: 'Slurs', k: key('g'), meter: '4/4', bpm: 64,
    rh: voice('(4.b4:3 8c5:4 4g4:1) (b4:3 | 2g4+b4:13 2a4+c5:24) |'),
    lh: voice('(8c4:2 b3:3 c4:2 d4:1) 2b3:3 | (2g3+b3:53 2a3+c4:42) |'),
  });
  const lines = h.kern.split('\n');
  assert.ok(lines.includes('(8cL\t2\t(4.b\t3'), 'simultaneous beamed LH and dotted RH slur openings');
  assert.ok(lines.includes('8dJ)\t1\t8cc\t4'), 'beamed LH slur closing');
  assert.ok(lines.includes('2B\t3\t4g)\t1'), 'RH slur closing');
  assert.ok(lines.includes('.\t.\t(4b\t3'), 'RH slur opening carrying over previous duration');
  assert.ok(lines.includes('(2G 2B\t3 5\t2g 2b\t1 3'), 'chord slur opening on first note of chord');
  assert.ok(lines.includes('2A 2c)\t2 4\t2a 2cc)\t2 4'), 'chord slur closing on last note of chord');
  const first = lines.findIndex(l => l.startsWith('(8cL\t2\t(4.b\t3'));
  assert.equal(fingerForId(`note-L${first + 1}F1`, h.fingerAt), 2);
  assert.equal(fingerForId(`note-L${first + 1}F3`, h.fingerAt), 3);

  // Elided slur: one note closes the current slur and opens the next.
  const elided = toHumdrum({ title: 'E', k: key('c'), meter: '4/4', bpm: 60, rh: voice('(4c4:1 (d4:2) 2e4:3) |'), lh: null });
  assert.ok(elided.kern.includes('(4d)'));

  // Validation errors.
  assert.throws(() => voice('(4r'), /slur on rest/);
  assert.throws(() => voice('4r)'), /slur on rest/);
  assert.throws(() => voice('4r:1'), /finger on rest/);
  assert.throws(() => toHumdrum({ title: 'T', k: key('c'), meter: '4/4', bpm: 60, rh: voice('(4c4) 4d4 2e4 |'), lh: null }), /without open slur/);
  assert.throws(() => toHumdrum({ title: 'T', k: key('c'), meter: '4/4', bpm: 60, rh: voice('4c4) 4d4 2e4 |'), lh: null }), /without open slur/);
  assert.throws(() => toHumdrum({ title: 'T', k: key('c'), meter: '4/4', bpm: 60, rh: voice('(4c4 4d4 2e4 |'), lh: null }), /unclosed slur/);
});

test('bridge-chant-du-soir: 11 bars, G major F#3, fingering and slurs', () => {
  const bridge = STAGES.find(s => s.id === 'bridge');
  const lesson = bridge?.lessons.find(l => l.id === 'bridge-chant-du-soir');
  assert.ok(lesson, 'bridge-chant-du-soir in bridge stage');
  assert.equal(lesson.k.tonic, 'g');
  assert.equal(lesson.meter, '4/4');
  assert.equal(lesson.bpm, 64);

  const h = toHumdrum(lesson);
  assert.equal(h.bars, 11);
  assert.equal(h.hands, 'both');

  const events = (list) => list.filter(e => !e.bar);
  const rh = events(lesson.rh), lh = events(lesson.lh);
  assert.equal(rh.length, 52);
  assert.equal(lh.length, 51);

  const rhFinger = { 67: 1, 69: 2, 71: 3, 72: 4, 74: 5 };
  const lhFinger = { 54: 5, 55: 5, 57: 4, 59: 3, 60: 2, 62: 1 };
  for (const e of rh) {
    assert.equal(e.pitches.length, 1);
    assert.deepEqual(e.fingers, [rhFinger[midi(e.pitches[0])]]);
  }
  const fs3Ticks = [];
  let lhTick = 0;
  for (const e of lh) {
    assert.equal(e.pitches.length, 1);
    const p = midi(e.pitches[0]);
    assert.notEqual(p, 53, 'F3 natural must not appear');
    if (p === 54) fs3Ticks.push(`M${Math.floor(lhTick / 384) + 1}.${(lhTick % 384) / 96 + 1}`);
    assert.deepEqual(e.fingers, [lhFinger[p]]);
    lhTick += e.ticks;
  }
  assert.deepEqual(fs3Ticks, ['M1.3', 'M4.1', 'M4.4', 'M5.3', 'M7.3']);

  const slurSpans = (list) => {
    const spans = [], stack = [];
    let tick = 0;
    const pos = (t) => `M${Math.floor(t / 384) + 1}.${(t % 384) / 96 + 1}`;
    for (const e of list) {
      for (let i = 0; i < (e.slurClose || 0); i++) spans.push(`${stack.pop()}->${pos(tick)}`);
      for (let i = 0; i < (e.slurOpen || 0); i++) stack.push(pos(tick));
      tick += e.ticks;
    }
    return spans;
  };
  assert.deepEqual(slurSpans(rh), ['M1.1->M2.3', 'M3.1->M4.3', 'M5.1->M6.3', 'M7.1->M8.3', 'M8.4->M9.3', 'M9.4.5->M11.3']);
  assert.deepEqual(slurSpans(lh), ['M4.1->M4.4.5', 'M8.1->M8.3', 'M8.4->M9.3', 'M9.4->M11.3']);
});
