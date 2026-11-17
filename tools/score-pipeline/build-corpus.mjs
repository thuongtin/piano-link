// Offline corpus builder for Piano Link.
//
// Input: licensed Humdrum **kern editions (data/corpus/raw/<repo>/kern/*.krn) and
// the verified Mutopia MIDI samples (data/research/inventory.json).
// Output (app/src/main/assets/library/):
//   catalog.json          catalog entries with provenance, license and hashes
//   scores/<id>.krn       verbatim source score, rendered by Verovio in the WebView
//   notes/<id>.pln        binary note timeline (see docs/FORMAT-PLN.md)
//   midi/<id>.mid         verbatim MIDI-only sources
// Every timed note is produced by Verovio from the same score that is rendered,
// so the native player and the sheet highlight share one note identity.

import fs from 'node:fs';
import path from 'node:path';
import crypto from 'node:crypto';
import { fileURLToPath } from 'node:url';
import createHumModule from 'verovio/wasm-hum';
import createPlainModule from 'verovio/wasm';
import { VerovioToolkit, enableLogToBuffer } from 'verovio/esm';
import { parseKernHeader, parseMei, buildVariant, encodePln, keyLabel, decodeRef, displayName, estimateKey, finalBass, suggestMoods, MOODS } from './lib.mjs';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '../..');
const rawDir = path.join(root, 'data/corpus/raw');
const outDir = path.join(root, 'app/src/main/assets/library');
const reportPath = path.join(root, 'data/corpus/BUILD-REPORT.json');
const importsDir = path.join(root, 'imports');
const moodOverridesPath = path.join(root, 'data/corpus/moods.json');
const only = process.argv[2] || null;

const SOURCES = {
  'mozart-piano-sonatas': { provider: 'Craig Stuart Sapp / Humdrum (Alte Mozart-Ausgabe)', repo: 'https://github.com/craigsapp/mozart-piano-sonatas' },
  'scarlatti-keyboard-sonatas': { provider: 'Craig Stuart Sapp / Humdrum (Longo edition)', repo: 'https://github.com/craigsapp/scarlatti-keyboard-sonatas' },
  'joplin': { provider: 'Craig Stuart Sapp / Humdrum', repo: 'https://github.com/craigsapp/joplin' },
  'haydn-piano-sonatas': { provider: 'Craig Stuart Sapp / Humdrum (Universal Edition)', repo: 'https://github.com/craigsapp/haydn-piano-sonatas', composer: 'Joseph Haydn' },
  // Public scholarly encodings without a licence statement (or with rights reserved):
  // bundled only in the owner's private APK, labelled UNLICENSED, never redistributed.
  'beethoven-piano-sonatas': { provider: 'Craig Stuart Sapp / Humdrum', repo: 'https://github.com/craigsapp/beethoven-piano-sonatas', personal: true },
  'chopin-mazurkas': { provider: 'Craig Stuart Sapp / Humdrum', repo: 'https://github.com/craigsapp/chopin-mazurkas', personal: true, prefix: 'chopin',
    workKey: (f) => { const m = f.match(/mazurka(\d+)-(\d+)\.krn$/); return m ? `chopin-op${+m[1]}-${+m[2]}` : null; } },
  'chopin-preludes': { provider: 'Craig Stuart Sapp / Humdrum', repo: 'https://github.com/craigsapp/chopin-preludes', personal: true, prefix: 'chopin',
    workKey: (f) => { const m = f.match(/prelude(\d+)-(\d+)\.krn$/); return m ? `chopin-op${+m[1]}-${+m[2]}` : null; } },
  // NIFC first editions: several publishers per work. Keep the first edition that builds,
  // skip chamber parts, and skip works already taken from the Sapp editions above.
  'chopin-humdrum-nifc': { provider: 'NIFC / Chopin first editions (Humdrum)', repo: 'https://github.com/craigsapp/chopin-humdrum-nifc', personal: true,
    prefix: 'chopin-fe', dir: 'krn', skip: /-(piano|violino|violoncello)(-primo|-secondo)?\.krn$/, workKey: nifcWorkKey },
  'hummel-preludes': { provider: 'Craig Stuart Sapp / Humdrum', repo: 'https://github.com/craigsapp/hummel-preludes', personal: true },
  'scriabin': { provider: 'Bryan Jacob Bell / Mysterium corpus', repo: 'https://github.com/craigsapp/scriabin', personal: true, dir: '.', skip: /^reference_editions\// },
  'bach-wtc': { provider: 'David Huron / Humdrum (Bach Gesellschaft)', repo: 'https://github.com/humdrum-tools/bach-wtc', personal: true, composer: 'J. S. Bach',
    // Some OTL records are copy-paste errors (wtc2p21 says "No. 17"): name from the file instead.
    title: (f, key) => { const m = f.match(/wtc(\d)([pf])(\d\d)\.krn$/); return m ? `${m[2] === 'p' ? 'Prelude' : 'Fugue'} No. ${+m[3]}${key ? ' in ' + key : ''} (WTC ${m[1] === '1' ? 'I' : 'II'})` : null; } },
  'inventions': { provider: 'David Huron / Humdrum (Bach Gesellschaft)', repo: 'https://github.com/humdrum-tools/inventions', personal: true, prefix: 'bach' },
};
const UNLICENSED = 'Bản số hóa chưa cấp phép';

/** "010_1-6-1b-KI-003.krn" -> "chopin-op10-3"; "034_1-1a-Sm.krn" -> "chopin-op34-1". */
function nifcWorkKey(file) {
  const first = file.split('-')[0];
  const opus = +first.split('_')[0];
  const tail = file.match(/-(\d{3})\.krn$/);
  const number = tail ? +tail[1] : (first.match(/^\d+_(\d+)$/)?.[1] ?? '1');
  return `chopin-op${opus}-${+number}`;
}
const claimedWorks = new Map(); // workKey -> id of the edition kept

const TEMPO_NOTES = { quarter: '♩', eighth: '♪', half: '𝅗𝅥', whole: '𝅝', sixteenth: '𝅘𝅥𝅯' };
/** "MINUETTO\nAllegretto" -> "MINUETTO · Allegretto"; "[half-dot] = 60." -> "𝅗𝅥. = 60". */
function cleanMarking(text) {
  if (!text) return null;
  return text.replace(/\\n|\n/g, ' · ')
    .replace(/\[([a-z]+)(-dot)?\]/g, (m, n, dot) => (TEMPO_NOTES[n] || n) + (dot ? '.' : ''))
    .replace(/\.$/, '').replace(/\s+/g, ' ').trim() || null;
}

/** Title for unlicensed sources: prefer RISM's normalised title, then add the opus when missing. */
function personalTitle(refs, base) {
  const rism = refs['rism-title'];
  if (rism) return rism.replace(/\s+op\.\s*(\d+),?\s*no\.\s*(\d+)/i, ', Op. $1 No. $2').replace(/\s+op\.\s*(\d+)$/i, ', Op. $1').trim();
  let title = (refs.OTL || base).trim().replace(/[._]+$/, '');
  const opus = (refs.OPS || '').replace(/^op\.?\s*/i, '').replace(/\.$/, '').trim();
  const no = (refs.ONM || '').replace(/^no\.?\s*/i, '').replace(/\.$/, '').trim();
  if (opus && !/\bop(\.|us)?\s*\d/i.test(title)) title += `, Op. ${opus}${no ? ` No. ${no}` : ''}`;
  return title;
}

/** Rejects scores whose hand split would mislead: duplicated staves or swapped hands. */
function handProblem(notes) {
  const sounding = notes.filter(n => n.sound > 0);
  const right = sounding.filter(n => n.hand === 0), left = sounding.filter(n => n.hand === 1);
  if (!right.length || !left.length) return null;
  const keys = (list) => list.map(n => `${n.on}:${n.pitch}`).sort().join(',');
  if (right.length === left.length && keys(right) === keys(left)) return 'both staves hold the same notes (melody copied to both hands)';
  const mean = (list) => list.reduce((a, n) => a + n.pitch, 0) / list.length;
  const r = mean(right), l = mean(left);
  if (r < l - 5) return `hands look swapped: right-hand mean pitch ${r.toFixed(1)} < left ${l.toFixed(1)}`;
  return null;
}

function kernFiles(dir, skip) {
  const out = [];
  const walk = (sub) => {
    for (const ent of fs.readdirSync(path.join(dir, sub), { withFileTypes: true })) {
      const rel = sub ? `${sub}/${ent.name}` : ent.name;
      if (ent.name.startsWith('.') || (skip && skip.test(rel))) continue;
      if (ent.isDirectory()) walk(rel);
      else if (ent.name.endsWith('.krn')) out.push(rel);
    }
  };
  walk('');
  return out.sort();
}
const COMPOSERS = {
  'Mozart, Wolfgang Amadeus': 'W. A. Mozart',
  'Scarlatti, Domenico': 'Domenico Scarlatti',
  'Joplin, Scott': 'Scott Joplin',
  'Haydn, Franz Joseph': 'Joseph Haydn',
  'Haydn, Joseph': 'Joseph Haydn',
  'Beethoven, Ludwig van': 'Ludwig van Beethoven',
  'Chopin, Frederic': 'Frédéric Chopin',
  'Chopin, Frédéric': 'Frédéric Chopin',
  'Chopin, Fryderyk': 'Frédéric Chopin',
  'F. Chopin': 'Frédéric Chopin',
  'Fr. Chopin': 'Frédéric Chopin',
  'Fryderyk Chopin': 'Frédéric Chopin',
  'Frederic Chopin': 'Frédéric Chopin',
  'Hummel, Johann Nepomuk': 'J. N. Hummel',
  'Scriabin, Alexander': 'Alexander Scriabin',
  'Bach, Johann Sebastian': 'J. S. Bach',
  // K. 498a / Anh. 136: now attributed to A. E. Müller (the source spells it "Müler").
  'Müler August Eberhard': 'A. E. Müller',
};

const sha256 = (buf) => crypto.createHash('sha256').update(buf).digest('hex');
const humModule = await createHumModule();
const plainModule = await createPlainModule();
enableLogToBuffer(1, humModule);
enableLogToBuffer(1, plainModule);

function slug(s) {
  return s.replace(/[đĐ]/g, 'd').normalize('NFKD').replace(/[̀-ͯ]/g, '').toLowerCase().replace(/['’]/g, '').replace(/[^a-z0-9]+/g, '-').replace(/^-|-$/g, '');
}

function commitOf(repoDir) {
  try {
    const head = fs.readFileSync(path.join(repoDir, '.git/HEAD'), 'utf8').trim();
    if (!head.startsWith('ref:')) return head;
    const ref = head.slice(5);
    const loose = path.join(repoDir, '.git', ref);
    if (fs.existsSync(loose)) return fs.readFileSync(loose, 'utf8').trim();
    const packed = fs.readFileSync(path.join(repoDir, '.git/packed-refs'), 'utf8');
    return packed.split('\n').find(l => l.endsWith(' ' + ref))?.split(' ')[0] ?? null;
  } catch { return null; }
}

// Verovio's Humdrum importer wraps kern expansion lists in <choice><orig>/<reg>,
// where ExpansionMap cannot resolve the sections. Unwrap the chosen list.
function expansionVariants(mei) {
  const m = mei.match(/<choice[^>]*>\s*<orig[^>]*>\s*(<expansion[^>]*\/>)\s*<\/orig>\s*<reg[^>]*>\s*(<expansion[^>]*\/>)\s*<\/reg>\s*<\/choice>/);
  if (!m) return [{ name: 'repeat', mei, options: {} }, { name: 'norep', mei, options: { expandNever: true } }];
  return [
    { name: 'repeat', mei: mei.replace(m[0], m[1]), options: {} },
    { name: 'norep', mei: mei.replace(m[0], m[2]), options: {} },
  ];
}

function timeline(variant) {
  const tk = new VerovioToolkit(plainModule);
  try {
  tk.setOptions(variant.options);
  if (!tk.loadData(variant.mei)) throw new Error('MEI reload failed');
  tk.renderToMIDI(); // required before getMIDIValuesForElement
  let log = tk.getLog(); // the buffer is reset by every toolkit call
  const timemap = tk.renderToTimemap({ includeMeasures: true, includeRests: false });
  log += tk.getLog();
  const occurrences = [];
  const measures = [];
  for (const entry of timemap) {
    if (entry.measureOn) measures.push({ ms: entry.tstamp, q: entry.qstamp, id: tk.getNotatedIdForElement(entry.measureOn) });
    for (const id of entry.on || []) {
      const v = tk.getMIDIValuesForElement(id);
      occurrences.push({ id, notated: tk.getNotatedIdForElement(id), time: v.time, duration: v.duration, pitch: v.pitch, qstamp: entry.qstamp });
    }
  }
  const end = timemap.length ? timemap[timemap.length - 1].tstamp : 0;
  return { occurrences, measures, end, log };
  } finally { tk.destroy(); }
}

/** MEI -> parsed notes and the repeat/no-repeat timelines. Throws with an exclusion reason. */
function variantsFor(mei, staffHands, missingLabels = []) {
  let parsed;
  try { parsed = parseMei(mei, staffHands); } catch (e) { throw new Error('MEI parse: ' + e.message); }
  const variants = [];
  const notes = [];
  let candidates = expansionVariants(mei);
  if (missingLabels.length) {
    // Broken expansion list in the source: playing it would repeat the wrong span.
    candidates = candidates.filter(v => v.name === 'norep');
    notes.push(`expansion references missing labels ${missingLabels.join(',')}: repeat variant dropped`);
  }
  const vlog = new Map();
  for (const v of candidates) {
    let t;
    try { t = timeline(v); } catch (e) { throw new Error('timeline: ' + String(e?.stack || e)); }
    for (const line of t.log.split('\n')) {
      const msg = line.replace(/^\[Warning\]\s*/, '').trim();
      if (!msg || /mixed beam|Time spanning element 'slur'/.test(msg)) continue;
      const k = msg.replace(/@xml:id '[^']*'/g, "@xml:id '*'").replace(/#?note-[\w-]+/g, 'note-*').slice(0, 160);
      vlog.set(k, (vlog.get(k) || 0) + 1);
    }
    try { variants.push({ name: v.name, ...buildVariant(t, parsed) }); } catch (e) { throw new Error('timeline: ' + String(e?.stack || e)); }
  }
  if (variants[0].sounding === 0) throw new Error('no sounding notes');
  // Collapse identical variants (no repeats in score).
  if (variants.length === 2 && variants[0].durationMs === variants[1].durationMs && variants[0].notes.length === variants[1].notes.length) variants.pop();
  return { parsed, variants, vlog, notes };
}

const report = { builtAt: new Date().toISOString(), verovio: null, included: [], excluded: [] };
const catalog = [];
fs.mkdirSync(path.join(outDir, 'scores'), { recursive: true });
fs.mkdirSync(path.join(outDir, 'notes'), { recursive: true });
fs.mkdirSync(path.join(outDir, 'midi'), { recursive: true });

for (const repo of Object.keys(SOURCES)) {
  const repoDir = path.join(rawDir, repo);
  const commit = commitOf(repoDir);
  const src = SOURCES[repo];
  const kernDir = src.dir || 'kern';
  if (!fs.existsSync(repoDir)) { process.stdout.write(`SKIP ${repo}: not cloned\n`); continue; }
  const files = kernFiles(path.join(repoDir, kernDir), src.skip);
  for (const relFile of files) {
    const file = path.basename(relFile);
    const rel = `${repo}/${kernDir === '.' ? '' : kernDir + '/'}${relFile}`;
    if (only && !rel.includes(only)) continue;
    const bytes = fs.readFileSync(path.join(repoDir, kernDir, relFile));
    const kern = bytes.toString('utf8');
    const exclude = (reason) => { report.excluded.push({ file: rel, reason }); };
    const workKey = src.workKey ? src.workKey(relFile) : null;
    if (workKey && claimedWorks.has(workKey)) { exclude(`another edition kept: ${claimedWorks.get(workKey)}`); continue; }
    let header;
    try { header = parseKernHeader(kern); } catch (e) { exclude(`kern header: ${e.message}`); continue; }
    const cc = /CC BY-NC-SA 4\.0/.test(header.refs.YEM || '');
    if (!cc && !src.personal) { exclude('no explicit CC BY-NC-SA 4.0 licence record'); continue; }
    if (!header.staffHands) { exclude(`unsupported staff layout: ${header.layout}`); continue; }
    const tk = new VerovioToolkit(humModule);
    report.verovio ??= tk.getVersion();
    const loaded = tk.loadData(kern);
    const mei = loaded ? tk.getMEI() : null;
    tk.destroy();
    if (!loaded) { exclude('Verovio Humdrum import failed'); continue; }
    let built;
    try { built = variantsFor(mei, header.staffHands, header.missingLabels); } catch (e) { exclude(e.message); continue; }
    const { parsed, variants, vlog, notes } = built;
    { const problem = handProblem(variants[0].notes); if (problem) { exclude(problem); continue; } }

    const base = file.replace(/\.krn$/, '');
    const id = `${slug(src.prefix || repo.split('-')[0])}-${slug(base)}`;
    if (catalog.some(e => e.id === id)) { exclude(`duplicate id ${id}`); continue; }
    const pln = encodePln(parsed.ids, variants);
    fs.writeFileSync(path.join(outDir, 'scores', `${id}.krn`), bytes);
    fs.writeFileSync(path.join(outDir, 'notes', `${id}.pln`), pln);
    const refs = Object.fromEntries(Object.entries(header.refs).map(([k, v]) => [k, decodeRef(v)]));
    const composers = [refs.COM, refs.COM1, refs.COM2, refs.COM3].filter(Boolean);
    const composer = COMPOSERS[composers[0]] || displayName(composers[0]) || src.composer || 'Unknown';
    const coComposers = composers.slice(1).map(c => COMPOSERS[c] || displayName(c));
    const attributedTo = refs.COA ? (COMPOSERS[refs.COA] || displayName(refs.COA)) : null;
    const catalogNo = [refs.SCT, refs.SCT1, refs.SCT || refs.SCT1 ? null : refs.SCA].filter(Boolean).join(' · ') || null;
    const movement = [refs.OMV ? `Mvt ${refs.OMV}` : null, src.personal ? cleanMarking(refs.OMD) : (refs.OMD ? refs.OMD.replace(/\.$/, '').replace(/\s*\u2014\s*/g, ' - ') : null)].filter(Boolean).join(' · ') || null;
    const main = variants[0];
    const keyToken = header.key || estimateKey(header.keySig, finalBass(variants[variants.length - 1].notes));
    const entry = {
      id,
      kind: 'score',
      composer,
      coComposers,
      attributedTo,
      composerFull: composers.join('; ') || null,
      composerDates: (refs.COM ? refs.CDT : refs.CDT1) || null,
      title: (src.title && src.title(relFile, keyLabel(keyToken))) || (src.personal ? personalTitle(refs, base) : (refs.OTL || base).trim()),
      movement,
      catalogNo,
      year: refs.ODT || refs.PDT || null,
      key: keyLabel(keyToken),
      keyEstimated: !header.key && !!keyToken,
      mode: keyToken ? (keyToken[0] === keyToken[0].toUpperCase() ? 'major' : 'minor') : null,
      meter: header.meter,
      tempoBpm: header.mm,
      durationMs: main.durationMs,
      durationNoRepeatMs: variants.length > 1 ? variants[1].durationMs : main.durationMs,
      hasRepeats: variants.length > 1,
      measures: variants[variants.length - 1].measures.length,
      noteCount: main.sounding,
      maxNotesPerSecond: main.peakRate,
      handSource: header.explicitHands ? 'explicit' : 'staff',
      crossStaffNotes: parsed.crossStaff,
      dynamicsMarks: parsed.dynamics.length,
      pedalMarks: parsed.pedals,
      license: cc ? 'CC BY-NC-SA 4.0' : UNLICENSED,
      licenseUrl: cc ? 'https://creativecommons.org/licenses/by-nc-sa/4.0/' : null,
      attribution: cc ? `${refs.YEC || 'Craig Stuart Sapp'}. ${src.provider}.`
        : `Encoded by ${refs.ENC || src.provider}${refs.YEC ? ` (${refs.YEC})` : ''}. ${src.provider}. ${refs.YEM ? refs.YEM + ' ' : ''}No licence is stated: kept for the owner's personal listening, not redistributed.`,
      provider: src.provider,
      sourceUrl: `${src.repo}/blob/${commit}/${rel.slice(repo.length + 1)}`,
      sourceCommit: commit,
      collection: 'classical',
      moods: suggestMoods({ title: refs.OTL || base, movement, tempoBpm: header.mm, mode: keyToken ? (keyToken[0] === keyToken[0].toUpperCase() ? 'major' : 'minor') : null, maxNotesPerSecond: main.peakRate }),
      personalUse: !cc,
      score: { path: `scores/${id}.krn`, format: 'humdrum', sha256: sha256(bytes), bytes: bytes.length },
      notes: { path: `notes/${id}.pln`, sha256: sha256(pln), bytes: pln.length },
    };
    catalog.push(entry);
    if (workKey) claimedWorks.set(workKey, id);
    report.included.push({ file: rel, id, variants: variants.map(v => ({ name: v.name, durationMs: v.durationMs, notes: v.notes.length, sounding: v.sounding, tieMerged: v.tieMerged, measures: v.measures.length, peakRate: v.peakRate })), warnings: [...notes, ...main.warnings], verovioWarnings: Object.fromEntries(vlog) });
    process.stdout.write(`OK ${id} ${(main.durationMs / 1000).toFixed(1)}s notes=${main.sounding} peak=${main.peakRate}/s\n`);
  }
}

// Mutopia MIDI-only editions verified earlier (per-edition Public Domain RDF).
if (!only) {
  const inventory = JSON.parse(fs.readFileSync(path.join(root, 'data/research/inventory.json'), 'utf8'));
  for (const piece of inventory.pieces) {
    const midiFile = piece.files.find(f => f.path.endsWith('.mid'));
    const bytes = fs.readFileSync(path.join(root, 'data/research', midiFile.path));
    if (sha256(bytes) !== midiFile.sha256) throw new Error(`hash mismatch ${midiFile.path}`);
    const id = `mutopia-${piece.id}`;
    fs.writeFileSync(path.join(outDir, 'midi', `${id}.mid`), bytes);
    const tracks = piece.midi_inventory.tracks.filter(t => t.note_on_count > 0).map(t => ({
      index: t.index, name: t.names[0] || `Track ${t.index}`,
      handHint: piece.candidate_staff_track_mapping_0based.right.includes(t.index) ? 'right' : piece.candidate_staff_track_mapping_0based.left.includes(t.index) ? 'left' : null,
      notes: t.note_on_count,
    }));
    catalog.push({
      id, kind: 'midi', composer: piece.composer, coComposers: [], attributedTo: null, composerFull: piece.composer, composerDates: null, keyEstimated: false,
      title: piece.title, movement: null, catalogNo: null, year: null, key: null, mode: null, meter: null, tempoBpm: null,
      durationMs: Math.round(piece.duration_micros ? piece.duration_micros / 1000 : 0), durationNoRepeatMs: null, hasRepeats: false,
      measures: null, noteCount: tracks.reduce((a, t) => a + t.notes, 0), maxNotesPerSecond: null,
      handSource: 'track-hint', tracks,
      license: piece.license, licenseUrl: piece.license_url,
      attribution: `Mutopia Project edition. ${piece.license}.`, provider: 'Mutopia Project', sourceUrl: piece.source_url, sourceCommit: null,
      collection: 'classical', moods: suggestMoods({ title: piece.title }), personalUse: false,
      midi: { path: `midi/${id}.mid`, sha256: midiFile.sha256, bytes: bytes.length },
    });
    report.included.push({ file: midiFile.path, id, kind: 'midi' });
  }
}

// Personal-use imports: scores the owner downloaded with their own account
// (imports/<source>/manifest.json + <scoreId>/score.mxl). Bundled into the
// owner's private build only; never published or redistributed.
// Collections a personal import can belong to, with the catalog id prefix.
const COLLECTION_PREFIX = { film: 'film', vietnam: 'vn', modern: 'piano' };
const mxlTitle = (mei) => (mei.match(/<title[^>]*>([^<]+)</) || [])[1]?.trim() || null;
function meiFacts(mei) {
  const sig = (mei.match(/\bkey\.sig="(\d+)([sf])"/) || mei.match(/<keySig[^>]*\bsig="(\d+)([sf])"/) || []);
  const keySig = sig[1] ? (sig[2] === 's' ? '#' : '-').repeat(Number(sig[1])) : (/key\.sig="0"|<keySig[^>]*sig="0"/.test(mei) ? '' : null);
  const count = (mei.match(/\bmeter\.count="(\d+)"/) || mei.match(/<meterSig[^>]*\bcount="(\d+)"/) || [])[1];
  const unit = (mei.match(/\bmeter\.unit="(\d+)"/) || mei.match(/<meterSig[^>]*\bunit="(\d+)"/) || [])[1];
  const tempo = mei.match(/<tempo\b[^>]*>/)?.[0] || '';
  const mm = Number((tempo.match(/\bmm="([\d.]+)"/) || [])[1]) || Number((tempo.match(/midi\.bpm="([\d.]+)"/) || [])[1]) || null;
  const staves = new Set([...mei.matchAll(/<staffDef\b[^>]*\bn="(\d+)"/g)].map(m => m[1]));
  return { keySig, meter: count && unit ? `${count}/${unit}` : null, mm: mm ? Math.round(mm) : null, staves: [...staves].sort() };
}
const usedIds = new Set(catalog.map(e => e.id));
if (fs.existsSync(importsDir)) {
  for (const source of fs.readdirSync(importsDir).sort()) {
    const manifestPath = path.join(importsDir, source, 'manifest.json');
    if (!fs.existsSync(manifestPath)) continue;
    const manifest = JSON.parse(fs.readFileSync(manifestPath, 'utf8'));
    for (const item of manifest.entries) {
      const rel = `imports/${source}/${item.scoreId}/score.mxl`;
      if (only && !rel.includes(only)) continue;
      const exclude = (reason) => { report.excluded.push({ file: rel, reason }); };
      const file = path.join(root, rel);
      if (!fs.existsSync(file)) { exclude('file missing'); continue; }
      const bytes = fs.readFileSync(file);
      const tk = new VerovioToolkit(plainModule);
      const loaded = tk.loadZipDataBuffer(bytes.buffer.slice(bytes.byteOffset, bytes.byteOffset + bytes.byteLength));
      const mei = loaded ? tk.getMEI() : null;
      tk.destroy();
      if (!mei) { exclude('Verovio MusicXML import failed'); continue; }
      const facts = meiFacts(mei);
      if (facts.staves.join(',') !== '1,2') { exclude(`unsupported staff layout: ${facts.staves.join(',')}`); continue; }
      let built;
      try { built = variantsFor(mei, { 1: 'RH', 2: 'LH' }); } catch (e) { exclude(e.message); continue; }
      const { parsed, variants, vlog, notes } = built;
      { const problem = handProblem(variants[0].notes); if (problem) { exclude(problem); continue; } }
      const collection = item.collection || 'film';
      if (!COLLECTION_PREFIX[collection]) { exclude(`unknown collection: ${collection}`); continue; }
      let id = `${COLLECTION_PREFIX[collection]}-${slug(item.title)}`;
      if (usedIds.has(id)) id = `${id}-${item.scoreId}`;
      usedIds.add(id);
      const meiBytes = Buffer.from(mei, 'utf8');
      const pln = encodePln(parsed.ids, variants);
      fs.writeFileSync(path.join(outDir, 'scores', `${id}.mei`), meiBytes);
      fs.writeFileSync(path.join(outDir, 'notes', `${id}.pln`), pln);
      const main = variants[0];
      const keyToken = facts.keySig == null ? null : estimateKey(facts.keySig, finalBass(variants[variants.length - 1].notes));
      const moods = [...new Set([...(item.moods || []), ...(collection === 'film' ? ['film'] : [])])].filter(m => MOODS.includes(m));
      catalog.push({
        id, kind: 'score', composer: item.composer, coComposers: [], attributedTo: null, composerFull: item.composer, composerDates: null,
        title: item.title, movement: item.work || null, catalogNo: null, year: item.year || null,
        key: keyLabel(keyToken), keyEstimated: !!keyToken, mode: keyToken ? (keyToken[0] === keyToken[0].toUpperCase() ? 'major' : 'minor') : null,
        meter: facts.meter, tempoBpm: facts.mm,
        durationMs: main.durationMs, durationNoRepeatMs: variants.length > 1 ? variants[1].durationMs : main.durationMs, hasRepeats: variants.length > 1,
        measures: variants[variants.length - 1].measures.length, noteCount: main.sounding, maxNotesPerSecond: main.peakRate,
        handSource: 'staff', crossStaffNotes: parsed.crossStaff, dynamicsMarks: parsed.dynamics.length, pedalMarks: parsed.pedals,
        license: 'Chỉ dùng cá nhân', licenseUrl: null,
        attribution: `Arrangement by ${item.arranger} on MuseScore.com (${item.level}, ${item.rating}★ / ${item.votes} votes). Downloaded with the owner's account for personal use; not redistributed.`,
        provider: manifest.provider, sourceUrl: item.url, sourceCommit: null,
        collection, work: item.work || null, arranger: item.arranger, moods, personalUse: true,
        score: { path: `scores/${id}.mei`, format: 'mei', sha256: sha256(meiBytes), bytes: meiBytes.length, sourceSha256: sha256(bytes) },
        notes: { path: `notes/${id}.pln`, sha256: sha256(pln), bytes: pln.length },
      });
      report.included.push({ file: rel, id, variants: variants.map(v => ({ name: v.name, durationMs: v.durationMs, notes: v.notes.length, sounding: v.sounding, measures: v.measures.length, peakRate: v.peakRate })), warnings: [...notes, ...main.warnings], verovioWarnings: Object.fromEntries(vlog) });
      process.stdout.write(`OK ${id} ${(main.durationMs / 1000).toFixed(1)}s notes=${main.sounding} peak=${main.peakRate}/s\n`);
    }
  }
}

// Manual mood overrides: { "<id>": ["relax", ...] }.
if (fs.existsSync(moodOverridesPath)) {
  const overrides = JSON.parse(fs.readFileSync(moodOverridesPath, 'utf8'));
  for (const e of catalog) if (overrides[e.id]) e.moods = overrides[e.id].filter(m => MOODS.includes(m));
}

// One spelling per composer across sources ("F. Chopin", "Fryderyk] [Chopin", Mutopia's "Frederic Chopin").
for (const e of catalog) if (/chopin/i.test(e.composer) && !/[&,]/.test(e.composer)) e.composer = 'Frédéric Chopin';

catalog.sort((a, b) => a.composer.localeCompare(b.composer) || a.id.localeCompare(b.id, 'en', { numeric: true }));
if (!only) {
  // Drop generated files of pieces that are no longer in the catalog (excluded or renamed).
  const referenced = new Set(catalog.flatMap(e => [e.score?.path, e.notes?.path, e.midi?.path].filter(Boolean)));
  for (const sub of ['scores', 'notes', 'midi']) {
    for (const f of fs.readdirSync(path.join(outDir, sub))) {
      if (!referenced.has(`${sub}/${f}`)) { fs.rmSync(path.join(outDir, sub, f)); report.removedOrphans = (report.removedOrphans || 0) + 1; }
    }
  }
  fs.writeFileSync(path.join(outDir, 'catalog.json'), JSON.stringify({ version: 1, verovio: report.verovio, generatedBy: 'tools/score-pipeline/build-corpus.mjs', entries: catalog }, null, 1) + '\n');
  fs.writeFileSync(reportPath, JSON.stringify(report, null, 1) + '\n');
}
if (only) console.log(JSON.stringify(report.included, null, 1));
console.log(`DONE included=${report.included.length} excluded=${report.excluded.length}`);
for (const e of report.excluded) console.log('EXCLUDED', e.file, '-', e.reason);
