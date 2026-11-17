// Builds the "Học đàn" curriculum: generated exercises -> Humdrum scores with fingering,
// note timelines (PLN) and curriculum.json under app/src/main/assets/library/learn/.
// Timing and note ids come from Verovio, exactly as for the main corpus.

import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import createHumModule from 'verovio/wasm-hum';
import createPlainModule from 'verovio/wasm';
import { VerovioToolkit, enableLogToBuffer } from 'verovio/esm';
import { parseMei, buildVariant, encodePln } from './lib.mjs';
import { toHumdrum, fingerForId, keyLabel, keyName } from './lessons-lib.mjs';
import { STAGES } from './lessons-content.mjs';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '../..');
const libraryDir = path.join(root, 'app/src/main/assets/library');
const outDir = path.join(libraryDir, 'learn');
const humModule = await createHumModule();
const plainModule = await createPlainModule();
enableLogToBuffer(1, humModule);
enableLogToBuffer(1, plainModule);

function timeline(mei) {
  const tk = new VerovioToolkit(plainModule);
  try {
    if (!tk.loadData(mei)) throw new Error('MEI reload failed');
    tk.renderToMIDI(); // required before getMIDIValuesForElement
    const timemap = tk.renderToTimemap({ includeMeasures: true, includeRests: false });
    const occurrences = [];
    const measures = [];
    for (const entry of timemap) {
      if (entry.measureOn) measures.push({ ms: entry.tstamp, q: entry.qstamp, id: tk.getNotatedIdForElement(entry.measureOn) });
      for (const id of entry.on || []) {
        const v = tk.getMIDIValuesForElement(id);
        occurrences.push({ id, notated: tk.getNotatedIdForElement(id), time: v.time, duration: v.duration, pitch: v.pitch, qstamp: entry.qstamp });
      }
    }
    return { occurrences, measures, end: timemap.length ? timemap[timemap.length - 1].tstamp : 0 };
  } finally { tk.destroy(); }
}

function build(lesson) {
  const h = toHumdrum({ title: lesson.title, k: lesson.k, meter: lesson.meter, bpm: lesson.bpm, rh: lesson.rh, lh: lesson.lh });
  const tk = new VerovioToolkit(humModule);
  const loaded = tk.loadData(h.kern);
  const mei = loaded ? tk.getMEI() : null;
  tk.destroy();
  if (!loaded) throw new Error('Verovio Humdrum import failed');
  const parsed = parseMei(mei, { 1: 'RH', 2: 'LH' });
  const variant = buildVariant(timeline(mei), parsed);
  if (variant.warnings.length) throw new Error(`timeline warnings: ${variant.warnings.join('; ')}`);
  // The written notes must be exactly what Verovio plays.
  const expected = [...(lesson.rh || []), ...(lesson.lh || [])].reduce((n, e) => n + (e.pitches ? e.pitches.length : 0), 0);
  if (variant.sounding !== expected) throw new Error(`expected ${expected} notes, Verovio timed ${variant.sounding}`);
  if (variant.measures.length !== h.bars) throw new Error(`expected ${h.bars} bars, Verovio timed ${variant.measures.length}`);
  let fingers = '';
  for (const id of parsed.ids) {
    if (!id.startsWith('note-')) { fingers += '0'; continue; }
    const f = fingerForId(id, h.fingerAt);
    if (f === null) throw new Error(`no fingering record for ${id}`);
    fingers += String(f);
  }
  const pitches = variant.notes.map(n => n.pitch);
  return {
    kern: h.kern, pln: encodePln(parsed.ids, [{ name: 'repeat', ...variant }]), fingers,
    entry: {
      hands: h.hands, key: keyLabel(lesson.k), keyName: keyName(lesson.k), mode: lesson.k.mode, meter: lesson.meter, bpm: lesson.bpm,
      measures: h.bars, noteCount: variant.sounding, durationMs: variant.durationMs, maxNotesPerSecond: variant.peakRate,
      lowPitch: Math.min(...pitches), highPitch: Math.max(...pitches),
    },
  };
}

const catalog = JSON.parse(fs.readFileSync(path.join(libraryDir, 'catalog.json'), 'utf8')).entries;
const catalogIds = new Set(catalog.map(e => e.id));
fs.rmSync(outDir, { recursive: true, force: true });
fs.mkdirSync(path.join(outDir, 'scores'), { recursive: true });
fs.mkdirSync(path.join(outDir, 'notes'), { recursive: true });

const seen = new Set();
const stages = [];
let built = 0, pieces = 0;
for (const stage of STAGES) {
  const lessons = [];
  for (const lesson of stage.lessons) {
    if (seen.has(lesson.id)) throw new Error(`duplicate lesson id ${lesson.id}`);
    seen.add(lesson.id);
    const base = { id: lesson.id, title: lesson.title, goal: lesson.goal, tips: lesson.tips,
      ...(lesson.reading ? { reading: true } : {}), ...(lesson.pedal ? { pedal: true } : {}) };
    if (lesson.libraryId) {
      if (!catalogIds.has(lesson.libraryId)) process.stdout.write(`WARN ${lesson.id}: ${lesson.libraryId} is not in the catalog (the app hides it)\n`);
      lessons.push({ ...base, libraryId: lesson.libraryId });
      pieces++;
      continue;
    }
    let out;
    try { out = build(lesson); } catch (e) { throw new Error(`${lesson.id}: ${e.message}`); }
    fs.writeFileSync(path.join(outDir, 'scores', `${lesson.id}.krn`), out.kern);
    fs.writeFileSync(path.join(outDir, 'notes', `${lesson.id}.pln`), out.pln);
    lessons.push({ ...base, ...out.entry, score: `learn/scores/${lesson.id}.krn`, notes: `learn/notes/${lesson.id}.pln`, fingers: out.fingers });
    built++;
  }
  stages.push({ id: stage.id, level: stage.level, title: stage.title, summary: stage.summary, lessons });
}
const text = JSON.stringify({ version: 1, stages }, null, 1);
if (text.includes('\u2014')) throw new Error('em dash in curriculum text');
fs.writeFileSync(path.join(outDir, 'curriculum.json'), text + '\n');
process.stdout.write(`lessons: ${built} generated, ${pieces} library pieces, ${stages.length} stages\n`);
