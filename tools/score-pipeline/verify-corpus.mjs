// Verifies the bundled library: catalog integrity, hashes, PLN invariants and
// (with --svg) that every note/measure id in the timelines exists in the
// engraved Verovio SVG of the bundled score, which the sheet highlight needs.
// Usage: node verify-corpus.mjs [--svg] [idFilter]

import fs from 'node:fs';
import path from 'node:path';
import crypto from 'node:crypto';
import { fileURLToPath } from 'node:url';
import { decodePln } from './lib.mjs';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '../..');
const lib = path.join(root, 'app/src/main/assets/library');
const args = process.argv.slice(2);
const svg = args.includes('--svg');
const only = args.find(a => !a.startsWith('--')) || null;

let failures = 0, checks = 0;
const fail = (id, msg) => { failures++; console.log(`FAIL ${id}: ${msg}`); };
const ok = (cond, id, msg) => { checks++; if (!cond) fail(id, msg); };
const sha256 = (b) => crypto.createHash('sha256').update(b).digest('hex');

let tk = null;
if (svg) {
  const { default: createHum } = await import('verovio/wasm-hum');
  const { VerovioToolkit, enableLogToBuffer } = await import('verovio/esm');
  const mod = await createHum();
  enableLogToBuffer(1, mod);
  tk = () => new VerovioToolkit(mod);
}

const catalog = JSON.parse(fs.readFileSync(path.join(lib, 'catalog.json'), 'utf8'));
ok(catalog.version === 1, 'catalog', 'version');
const seen = new Set();
const stats = { scores: 0, midi: 0, notes: 0, unisonOverlaps: 0, plnBytes: 0, maxPeak: 0 };
for (const e of catalog.entries) {
  ok(!seen.has(e.id), e.id, 'duplicate id'); seen.add(e.id);
  ok(/^[a-z0-9-]+$/.test(e.id), e.id, 'id charset');
  ok(['classical', 'film', 'vietnam', 'modern'].includes(e.collection || 'classical'), e.id, 'collection');
  ok(!!e.license && (!!e.licenseUrl || e.personalUse === true) && !!e.sourceUrl && !!e.attribution, e.id, 'provenance fields');
  ok(Array.isArray(e.moods) && e.moods.length > 0, e.id, 'moods');
  ok(typeof e.title === 'string' && e.title.length > 0 && typeof e.composer === 'string', e.id, 'title/composer');
  if (only && !e.id.includes(only)) continue;
  const fileOk = (ref) => {
    const p = path.join(lib, ref.path);
    if (!fs.existsSync(p)) { fail(e.id, `missing ${ref.path}`); return null; }
    const b = fs.readFileSync(p);
    ok(b.length === ref.bytes && sha256(b) === ref.sha256, e.id, `hash/size ${ref.path}`);
    return b;
  };
  if (e.kind === 'midi') {
    stats.midi++;
    const b = fileOk(e.midi);
    ok(b && b.toString('ascii', 0, 4) === 'MThd', e.id, 'MThd');
    continue;
  }
  ok(e.kind === 'score', e.id, 'kind');
  stats.scores++;
  const humdrum = e.score.format === 'humdrum';
  const unlicensed = humdrum && e.license === 'Bản số hóa chưa cấp phép';
  ok(humdrum ? (e.license === 'CC BY-NC-SA 4.0' || (unlicensed && e.personalUse === true)) : (e.score.format === 'mei' && e.personalUse === true), e.id, 'licence/format');
  const krn = fileOk(e.score);
  const plnBuf = fileOk(e.notes);
  if (!krn || !plnBuf) continue;
  if (humdrum) ok(/!!!YEM:.*CC BY-NC-SA 4\.0/.test(krn.toString('utf8')) !== unlicensed, e.id, 'licence record inside score');
  const noteId = humdrum ? (id) => id.startsWith('note-') : (id) => /^[A-Za-z][\w-]*$/.test(id);
  const measureId = humdrum ? (id) => id.startsWith('measure-') : (id) => /^[A-Za-z][\w-]*$/.test(id);
  stats.plnBytes += plnBuf.length;
  const pln = decodePln(plnBuf);
  ok(pln.variants.length === (e.hasRepeats ? 2 : 1), e.id, 'variant count');
  ok(pln.variants[0].durationMs === e.durationMs, e.id, 'catalog duration');
  stats.maxPeak = Math.max(stats.maxPeak, e.maxNotesPerSecond);
  const usedIds = new Set();
  for (const v of pln.variants) {
    ok(['repeat', 'norep'].includes(v.name), e.id, `variant name ${v.name}`);
    let prevOn = 0, end = 0, sounding = 0;
    const lastSounding = new Map();
    const open = new Map();
    for (const n of v.notes) {
      const where = `${e.id}/${v.name}@${n.on}`;
      ok(n.on >= prevOn, where, 'notes sorted'); prevOn = n.on;
      ok(n.pitch <= 127 && n.vel >= 1 && n.vel <= 127 && n.hand <= 1 && (n.flags & ~7) === 0 && n.dur > 0, where, 'field ranges');
      ok(n.idIdx < pln.ids.length && noteId(pln.ids[n.idIdx]), where, 'note id');
      usedIds.add(pln.ids[n.idIdx]);
      if (n.flags & 1) {
        ok(n.sound === 0, where, 'continuation must not sound');
        // Some sounding note of the same pitch that started earlier must cover the continuation.
        ok((lastSounding.get(n.pitch) ?? -1) >= n.on + n.dur - 2, where, 'continuation covered by tied note');
      } else {
        ok(n.sound >= n.dur, where, 'sounding duration');
        sounding++;
        const key = `${n.hand}:${n.pitch}`;
        if ((open.get(key) ?? -1) > n.on) stats.unisonOverlaps++;
        open.set(key, Math.max(open.get(key) ?? 0, n.on + n.sound));
        lastSounding.set(n.pitch, Math.max(lastSounding.get(n.pitch) ?? -1, n.on + n.sound));
        end = Math.max(end, n.on + n.sound);
      }
    }
    ok(v.durationMs >= end, e.id, 'duration covers notes');
    let prevMs = -1;
    for (const m of v.measures) {
      ok(m.ms >= prevMs && m.ms <= v.durationMs, e.id, `measure order ${m.n}`); prevMs = m.ms;
      ok(!!pln.ids[m.idIdx] && measureId(pln.ids[m.idIdx]), e.id, 'measure id');
      usedIds.add(pln.ids[m.idIdx]);
    }
    if (v === pln.variants[0]) { ok(sounding === e.noteCount, e.id, 'catalog note count'); stats.notes += sounding; }
  }
  if (tk) {
    const t = tk();
    t.setOptions({ breaks: 'none' });
    ok(t.loadData(krn.toString('utf8')), e.id, `${e.score.format} load`);
    const out = t.renderToSVG(1);
    t.destroy();
    const svgIds = new Set([...out.matchAll(/\bid="([^"]+)"/g)].map(m => m[1]));
    const missing = [...usedIds].filter(id => !svgIds.has(id));
    ok(missing.length === 0, e.id, `ids missing from SVG: ${missing.slice(0, 5).join(' ')} (${missing.length})`);
  }
}
console.log(JSON.stringify(stats));
console.log(`${failures === 0 ? 'PASS' : 'FAIL'} checks=${checks} failures=${failures}${svg ? ' (svg ids checked)' : ''}`);
process.exit(failures === 0 ? 0 : 1);
