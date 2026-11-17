import test from 'node:test';
import assert from 'node:assert/strict';
import { parseKernHeader, keyLabel, parseMei, velocities, buildVariant, expandTremolos, peakMessageRate, encodePln, decodePln, DEFAULT_VELOCITY, suggestMoods, MOODS } from '../lib.mjs';

const KERN_EXPLICIT = [
  '!!!COM: Mozart, Wolfgang Amadeus',
  '!!!OTL: Sonata',
  '**kern\t**kern\t**dynam',
  '*staff2\t*staff1\t*staff1/2',
  '*LH\t*RH\t*',
  '*>[A,A,B]\t*>[A,A,B]\t*>[A,A,B]',
  '*>A\t*>A\t*>A',
  '*k[b-]\t*k[b-]\t*',
  '*F:\t*F:\t*',
  '*M3/4\t*M3/4\t*',
  '*MM120\t*MM120\t*',
  '=1-\t=1-\t=1-',
  '4c\t4f\tp',
  '*>B\t*>B\t*>B',
  '*-\t*-\t*-',
  '!!!YEM: Licence: (CC BY-NC-SA 4.0)',
].join('\n');

test('parseKernHeader reads explicit hands, header tokens and trailer refs', () => {
  const h = parseKernHeader(KERN_EXPLICIT);
  assert.deepEqual(h.kernSpines, [0, 1]);
  assert.deepEqual(h.staffHands, { 1: 'RH', 2: 'LH' });
  assert.equal(h.explicitHands, true);
  assert.equal(h.key, 'F');
  assert.equal(h.meter, '3/4');
  assert.equal(h.mm, 120);
  assert.equal(h.refs.YEM, 'Licence: (CC BY-NC-SA 4.0)');
  assert.deepEqual(h.missingLabels, []);
});

test('parseKernHeader infers hands from the grand staff convention', () => {
  const h = parseKernHeader('**kern\t**kern\n*staff2\t*staff1\n4c\t4e\n*-\t*-');
  assert.deepEqual(h.staffHands, { 1: 'RH', 2: 'LH' });
  assert.equal(h.explicitHands, false);
});

test('parseKernHeader rejects unusual layouts', () => {
  // No *staff tokens: Verovio numbers staves from the rightmost spine, so the grand-staff rule applies.
  assert.deepEqual(parseKernHeader('**kern\t**kern\n4c\t4e\n*-\t*-').staffHands, { 1: 'RH', 2: 'LH' });
  assert.equal(parseKernHeader('**kern\t**kern\t**kern\n4c\t4e\t4g\n*-\t*-\t*-').staffHands, null);
  // Voices that share a staff are fine; a staff split around the other one is not.
  assert.deepEqual(parseKernHeader('**kern\t**kern\t**kern\t**kern\n*staff2\t*staff2\t*staff1\t*staff1\n4c\t4e\t4g\t4b\n*-\t*-\t*-\t*-').staffHands, { 1: 'RH', 2: 'LH' });
  assert.equal(parseKernHeader('**kern\t**kern\t**kern\n*staff2\t*staff1\t*staff2\n4c\t4e\t4g\n*-\t*-\t*-').staffHands, null);
  assert.equal(parseKernHeader('**kern\t**kern\t**kern\n*staff3\t*staff2\t*staff1\n4c\t4e\t4g\n*-\t*-\t*-').staffHands, null);
  // Upper staff on the left is not the grand staff convention.
  assert.equal(parseKernHeader('**kern\t**kern\n*staff1\t*staff2\n4c\t4e\n*-\t*-').staffHands, null);
  assert.throws(() => parseKernHeader('**kern\t**kern\n*staff2\t*staff1\n*RH\t*RH\n4c\t4e\n*-\t*-'), /same hand/);
});

test('parseKernHeader reports expansion labels that do not exist', () => {
  const h = parseKernHeader('**kern\t**kern\n*staff2\t*staff1\n*>[A,A,B,B]\t*>[A,A,B,B]\n*>norep[A,B]\t*>norep[A,B]\n*>A\t*>A\n4c\t4e\n*-\t*-');
  assert.deepEqual(h.missingLabels, ['B']);
});

test('keyLabel', () => {
  assert.equal(keyLabel('F'), 'F major');
  assert.equal(keyLabel('b-'), 'B♭ minor');
  assert.equal(keyLabel('f#'), 'F♯ minor');
  assert.equal(keyLabel(null), null);
});

const MEI = `<?xml version="1.0"?>
<mei><music><body><mdiv><score>
<scoreDef meter.count="3" meter.unit="4"/>
<section xml:id="s1">
<measure xml:id="m1" n="1">
 <staff n="1"><layer n="1">
  <note xml:id="r1" pname="c" oct="5"/>
  <note xml:id="r2" pname="c" oct="5"/>
  <fTrem xml:id="ft1" unitdur="16"><note xml:id="t1" pname="c" oct="5"/><note xml:id="t2" pname="e" oct="5"/></fTrem>
 </layer></staff>
 <staff n="2"><layer n="1">
  <note xml:id="l1" pname="c" oct="3" staff="1"/>
  <note xml:id="g1" pname="d" oct="3" grace="acc"/>
 </layer></staff>
 <tie xml:id="tie1" startid="#r1" endid="#r2"/>
 <dynam xml:id="d1" staff="1" tstamp="2">ff</dynam>
 <dynam xml:id="d2" staff="2" tstamp="1">sf</dynam>
 <pedal xml:id="p1" staff="2" tstamp="1" dir="down"/>
</measure>
</section></score></mdiv></body></music></mei>`;
const HANDS = { 1: 'RH', 2: 'LH' };

test('parseMei maps notes to hands, ties, dynamics and tremolos', () => {
  const p = parseMei(MEI, HANDS);
  assert.equal(p.notes.get('r1').hand, 'RH');
  assert.equal(p.notes.get('l1').hand, 'LH');
  assert.equal(p.notes.get('l1').cross, true);
  assert.equal(p.crossStaff, 1);
  assert.equal(p.notes.get('g1').grace, true);
  assert.equal(p.tieEnd.get('r2'), 'r1');
  assert.deepEqual(p.notes.get('t2').trem, { group: 'ft1', unitdur: 16, pos: 1 });
  assert.equal(p.dynamics.length, 2);
  assert.deepEqual(p.dynamics[0], { measure: 'm1', staff: [1], tstamp: 2, startid: null, text: 'ff' });
  assert.equal(p.pedals, 1);
  assert.equal(p.measureN.get('m1'), 1);
  assert.equal(p.measureUnit.get('m1'), 4);
  assert.equal(p.ids[p.idIndex.get('r2')], 'r2');
});

test('parseMei rejects notes outside mapped staves and unbalanced input', () => {
  assert.throws(() => parseMei('<staff n="3"><note xml:id="x"/></staff>', HANDS), /outside a mapped staff/);
  assert.throws(() => parseMei('<staff n="1"><layer></staff>', HANDS), /unbalanced/);
  assert.throws(() => parseMei('<staff n="1"><note xml:id="x" tie="i"/></staff>', HANDS), /@tie/);
  assert.throws(() => parseMei('<staff n="1"><bTrem><note xml:id="x"/></bTrem></staff>', HANDS), /tremolo/);
});

test('velocities follow level marks per staff and accent only at their onset', () => {
  const p = parseMei(MEI, HANDS);
  const measureQ = new Map([['m1', 0]]);
  const noteQ = new Map([['r1', 0], ['r2', 1], ['t1', 2], ['l1', 0], ['g1', 1]]);
  const v = velocities(p, measureQ, noteQ);
  assert.equal(v.get('r1'), DEFAULT_VELOCITY); // before the ff on beat 2
  assert.equal(v.get('r2'), 102);
  assert.equal(v.get('t1'), 102);
  assert.equal(v.get('l1'), DEFAULT_VELOCITY + 20); // sf on staff 2 at q=0
  assert.equal(v.get('g1'), DEFAULT_VELOCITY); // accent does not persist
});

function occ(notated, time, duration, pitch, qstamp) { return { id: notated, notated, time, duration, pitch, qstamp }; }

test('buildVariant merges ties into one sounding note and keeps highlight records', () => {
  const p = parseMei(MEI, HANDS);
  const t = {
    occurrences: [occ('r1', 0, 500, 72, 0), occ('r2', 500, 500, 72, 1), occ('l1', 0, 1000, 48, 0)],
    measures: [{ ms: 0, q: 0, id: 'm1' }],
    end: 1500,
  };
  const v = buildVariant(t, p);
  const r1 = v.notes.find(n => p.ids[n.idIdx] === 'r1');
  const r2 = v.notes.find(n => p.ids[n.idIdx] === 'r2');
  assert.equal(r1.sound, 1000);
  assert.equal(r2.sound, 0);
  assert.equal(r2.flags & 1, 1);
  assert.equal(v.tieMerged, 1);
  assert.equal(v.sounding, 2);
  assert.equal(v.notes.find(n => p.ids[n.idIdx] === 'l1').hand, 1);
  assert.equal(v.notes.find(n => p.ids[n.idIdx] === 'l1').flags & 4, 4);
  assert.equal(v.durationMs, 1500);
  assert.deepEqual(v.measures, [{ ms: 0, idIdx: p.idIndex.get('m1'), n: 1 }]);
});

test('buildVariant keeps an orphan tie end sounding and warns', () => {
  const p = parseMei(MEI, HANDS);
  const t = { occurrences: [occ('r1', 0, 500, 72, 0), occ('r2', 800, 500, 74, 1)], measures: [{ ms: 0, q: 0, id: 'm1' }], end: 1300 };
  const v = buildVariant(t, p);
  assert.equal(v.sounding, 2);
  assert.equal(v.warnings.length, 1);
});

test('expandTremolos alternates the two notes at the unit duration', () => {
  const p = parseMei(MEI, HANDS);
  // Two dotted halves at quarter = 400 ms: span 2400 ms, sixteenth = 100 ms.
  const out = expandTremolos([occ('t1', 0, 1200, 72, 0), occ('t2', 1200, 1200, 76, 3)], p, []);
  assert.equal(out.length, 24);
  assert.deepEqual(out.slice(0, 3).map(o => [o.notated, o.time, o.duration]), [['t1', 0, 100], ['t2', 100, 100], ['t1', 200, 100]]);
  const warnings = [];
  assert.equal(expandTremolos([occ('t1', 0, 1200, 72, 0)], p, warnings).length, 1);
  assert.equal(warnings.length, 1);
});

test('chord tremolos alternate whole chords, including uneven ones', () => {
  const mei = `<staff n="1"><layer n="1"><fTrem xml:id="ft2" unitdur="16">
    <chord xml:id="c1"><note xml:id="a1" pname="c" oct="4"/><note xml:id="a2" pname="e" oct="4"/><note xml:id="a3" pname="g" oct="4"/></chord>
    <chord xml:id="c2"><note xml:id="b1" pname="d" oct="4"/><note xml:id="b2" pname="f" oct="4"/></chord>
  </fTrem></layer></staff>`;
  const p = parseMei(mei, HANDS);
  assert.deepEqual(p.notes.get('a3').trem, { group: 'ft2', unitdur: 16, pos: 0 });
  assert.deepEqual(p.notes.get('b2').trem, { group: 'ft2', unitdur: 16, pos: 1 });
  const occs = [occ('a1', 0, 1200, 60, 0), occ('a2', 0, 1200, 64, 0), occ('a3', 0, 1200, 67, 0), occ('b1', 1200, 1200, 62, 3), occ('b2', 1200, 1200, 65, 3)];
  const warnings = [];
  const out = expandTremolos(occs, p, warnings);
  assert.equal(warnings.length, 0);
  // 24 sixteenths: 12 units of the 3-note chord and 12 of the 2-note chord.
  assert.equal(out.length, 12 * 3 + 12 * 2);
  const at = (t) => out.filter(o => o.time === t).map(o => o.notated).sort();
  assert.deepEqual(at(0), ['a1', 'a2', 'a3']);
  assert.deepEqual(at(100), ['b1', 'b2']);
});

test('measured bTrem repeats the chord at the slash unit', () => {
  const mei = `<staff n="1"><layer n="1"><bTrem xml:id="bt1" form="meas"><chord xml:id="c3" dur="4" stem.mod="2slash">
    <note xml:id="n1" pname="c" oct="4"/><note xml:id="n2" pname="e" oct="4"/></chord></bTrem></layer></staff>`;
  const p = parseMei(mei, HANDS);
  assert.deepEqual(p.notes.get('n2').trem, { kind: 'b', group: 'bt1', unitdur: 16, quarters: 1 });
  const out = expandTremolos([occ('n1', 0, 400, 60, 0), occ('n2', 0, 400, 64, 0)], p, []);
  assert.equal(out.length, 8); // quarter in sixteenths, two notes
  assert.deepEqual(out.filter(o => o.notated === 'n1').map(o => [o.time, o.duration]), [[0, 100], [100, 100], [200, 100], [300, 100]]);
});

test('peakMessageRate counts on and off messages in a 1 s window', () => {
  assert.equal(peakMessageRate([]), 0);
  assert.equal(peakMessageRate([{ on: 0, sound: 100 }, { on: 0, sound: 100 }]), 4);
  assert.equal(peakMessageRate([{ on: 0, sound: 100 }, { on: 2000, sound: 100 }]), 2);
});

test('encodePln and decodePln round trip', () => {
  const ids = ['note-1', 'measure-é'];
  const variants = [{ name: 'repeat', durationMs: 4000, notes: [{ on: 1, dur: 2, sound: 3, pitch: 60, vel: 70, hand: 1, flags: 5, idIdx: 0 }], measures: [{ ms: 0, idIdx: 1, n: 12 }] }];
  const buf = encodePln(ids, variants);
  assert.equal(buf.toString('ascii', 0, 4), 'PLN1');
  assert.deepEqual(decodePln(buf), { ids, variants });
  assert.throws(() => decodePln(Buffer.concat([buf, Buffer.from([0])])), /trailing/);
});

test('decodeRef, displayName and estimateKey', async () => {
  const { decodeRef, displayName, estimateKey, finalBass } = await import('../lib.mjs');
  assert.equal(decodeRef('M&uuml;ler August Eberhard'), 'Müler August Eberhard');
  assert.equal(decodeRef('K<sup>1</sup> Anh. 136'), 'K1 Anh. 136');
  assert.equal(decodeRef('Breitkopf &amp; H&auml;rtel'), 'Breitkopf & Härtel');
  assert.equal(displayName('Chauvin, Louis'), 'Louis Chauvin');
  assert.equal(displayName('Unknown'), 'Unknown');
  assert.equal(estimateKey('f#', 43), 'G');        // G2 bass, one sharp
  assert.equal(estimateKey('f#', 40), 'e');        // E2 bass, one sharp -> E minor
  assert.equal(estimateKey('b-', 38), 'd');        // D2 bass, one flat -> D minor
  assert.equal(estimateKey('', 41), 'C');          // ends on F (subdominant) -> stays C major
  assert.equal(estimateKey('b-e-a-', 39), 'E-');
  assert.equal(estimateKey(null, 40), null);
  assert.equal(finalBass([{ on: 0, sound: 10, pitch: 60 }, { on: 500, sound: 10, pitch: 67 }, { on: 500, sound: 10, pitch: 43 }, { on: 600, sound: 0, pitch: 30 }]), 43);
});

test('header reads key signature after a leading barline', () => {
  const kern = ['**kern\t**kern', '*staff2\t*staff1', '*>A\t*>A', '=1-\t=1-', '*clefF4\t*clefG2', '*k[f#]\t*k[f#]', '*M2/4\t*M2/4', '*MM73\t*MM73', '4G\t4g', '*-\t*-'].join('\n');
  const h = parseKernHeader(kern);
  assert.equal(h.keySig, 'f#');
  assert.equal(h.meter, '2/4');
  assert.equal(h.mm, 73);
});

test('suggestMoods reads tempo words, mode and density', () => {
  assert.deepEqual(suggestMoods({ title: 'Sonata', movement: 'Mvt 2 · Adagio', mode: 'major', maxNotesPerSecond: 20 }), ['relax', 'sleep']);
  assert.deepEqual(suggestMoods({ title: 'Prelude', movement: 'Largo', mode: 'minor' }), ['sad']);
  assert.deepEqual(suggestMoods({ title: 'Sonata', movement: 'Mvt 1 · Allegro', mode: 'major', maxNotesPerSecond: 30 }), ['playful']);
  assert.deepEqual(suggestMoods({ title: 'Sonata', movement: 'Presto', mode: 'minor', maxNotesPerSecond: 55 }), ['epic', 'focus']);
  assert.deepEqual(suggestMoods({ title: 'Sonata', movement: 'Allegretto', mode: 'major', maxNotesPerSecond: 35 }), ['focus']);
  assert.deepEqual(suggestMoods({ title: 'Gymnopedie No. 1' }), ['relax', 'sleep']);
  assert.deepEqual(suggestMoods({ title: 'Sonata L.1', tempoBpm: 150, mode: 'major' }), ['playful']);
  assert.deepEqual(suggestMoods({ title: 'Untitled' }), ['focus']);
  for (const m of suggestMoods({ title: 'Nocturne', movement: 'Andante cantabile', mode: 'major' })) assert.ok(MOODS.includes(m));
});
