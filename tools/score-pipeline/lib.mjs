// Pure helpers for the corpus builder. Kept free of Verovio so they can be unit tested.

export function parseKernHeader(kern) {
  const refs = {};
  let spines = null;
  const tokens = [];
  let key = null, keySig = null, meter = null, mm = null, inBody = false;
  const labels = new Set(), expansionRefs = new Set();
  for (const line of kern.split(/\r?\n/)) {
    const ref = line.match(/^!!!([A-Za-z0-9][A-Za-z0-9-]*):\s?(.*)$/);
    if (ref) { if (!(ref[1] in refs)) refs[ref[1]] = ref[2].trim(); continue; }
    if (line.startsWith('*') && !line.startsWith('**')) {
      for (const t of line.split('\t')) {
        const lm = t.match(/^\*>([A-Za-z0-9_]+)$/);
        if (lm && lm[1] !== 'norep') labels.add(lm[1]);
        const em = t.match(/^\*>[A-Za-z0-9_]*\[([^\]]*)\]$/);
        if (em) for (const r of em[1].split(',')) if (r) expansionRefs.add(r.trim());
      }
    }
    if (inBody || line.startsWith('!') || line === '') continue;
    const fields = line.split('\t');
    if (!spines) {
      if (fields[0].startsWith('**')) { spines = fields; fields.forEach(() => tokens.push([])); }
      continue;
    }
    if (fields[0].startsWith('=')) continue; // a pickup barline may precede the clef and key signature
    if (!fields[0].startsWith('*')) { inBody = true; continue; } // first data line ends the header; trailer refs still read
    if (fields.length !== spines.length) continue; // spine split inside header: ignore
    fields.forEach((t, i) => {
      if (spines[i] !== '**kern') return;
      tokens[i].push(t);
      const k = t.match(/^\*([A-Ga-g][#-]*):$/);
      if (k && !key) key = k[1];
      const ks = t.match(/^\*k\[([a-g#-]*)\]$/);
      if (ks && keySig === null) keySig = ks[1];
      const m = t.match(/^\*M(\d+\/\d+)$/);
      if (m && !meter) meter = m[1];
      const t2 = t.match(/^\*MM(\d+(?:\.\d+)?)$/);
      if (t2 && !mm) mm = Number(t2[1]);
    });
  }
  if (!spines) throw new Error('no exclusive interpretation');
  const missingLabels = [...expansionRefs].filter(r => !labels.has(r));
  const kernSpines = spines.map((s, i) => (s === '**kern' ? i : -1)).filter(i => i >= 0);
  const info = kernSpines.map(i => ({
    index: i,
    staff: Number((tokens[i].find(t => /^\*staff\d+$/.test(t)) || '').slice(6)) || null,
    hand: tokens[i].includes('*RH') ? 'RH' : tokens[i].includes('*LH') ? 'LH' : null,
  }));
  const layout = info.map(s => `${s.staff ?? '?'}${s.hand ? '/' + s.hand : ''}`).join(',');
  let staffHands = null, explicitHands = false;
  // Without *staff tokens Verovio gives each kern spine its own staff, numbered from the
  // rightmost spine (staff 1, top) leftwards.
  if (info.every(s => s.staff === null)) info.forEach((s, i) => { s.staff = info.length - i; });
  const staffSet = [...new Set(info.map(s => s.staff))].sort();
  if (info.every(s => s.staff !== null) && staffSet.length === 2 && staffSet[0] === 1 && staffSet[1] === 2) {
    // Several spines may share a staff (voices); each staff must sit as one block, staff 1 rightmost.
    const order = info.map(s => s.staff);
    const blocks = order.filter((st, i) => i === 0 || order[i - 1] !== st);
    if (blocks.length !== 2 || blocks[1] !== 1) return { refs, kernSpines, layout, staffHands: null, explicitHands, key, keySig, meter, mm, missingLabels };
    const handOf = {};
    for (const st of [1, 2]) {
      const hs = [...new Set(info.filter(s => s.staff === st).map(s => s.hand).filter(Boolean))];
      if (hs.length > 1) throw new Error(`staff ${st} claims both hands`);
      handOf[st] = hs[0] || null;
    }
    if (handOf[1] && handOf[2]) {
      if (handOf[1] === handOf[2]) throw new Error('both spines claim the same hand');
      staffHands = handOf;
      explicitHands = true;
    } else if (!handOf[1] && !handOf[2]) {
      staffHands = { 1: 'RH', 2: 'LH' }; // grand-staff convention: upper staff = RH
    }
  }
  return { refs, kernSpines, layout, staffHands, explicitHands, key, keySig, meter, mm, missingLabels };
}

const ENTITIES = { amp: '&', lt: '<', gt: '>', quot: '"', apos: "'", auml: 'ä', ouml: 'ö', uuml: 'ü', Auml: 'Ä', Ouml: 'Ö', Uuml: 'Ü', szlig: 'ß', eacute: 'é', egrave: 'è', aacute: 'á', agrave: 'à', iacute: 'í', oacute: 'ó', uacute: 'ú', ccedil: 'ç', ntilde: 'ñ', nbsp: ' ' };

/** Decodes the HTML entities and <sup> tags that Humdrum reference records use. */
export function decodeRef(text) {
  if (text == null) return null;
  return text
    .replace(/<sup>([^<]*)<\/sup>/g, '$1')
    .replace(/&#(\d+);/g, (_, n) => String.fromCodePoint(Number(n)))
    .replace(/&([A-Za-z]+);/g, (m, name) => ENTITIES[name] ?? m)
    .trim();
}

/** "Joplin, Scott" -> "Scott Joplin"; names without a comma are returned unchanged. */
export function displayName(name) {
  if (!name) return null;
  const m = name.match(/^([^,]+),\s*(.+)$/);
  return m ? `${m[2]} ${m[1]}` : name;
}

const SHARP_MAJOR = ['C', 'G', 'D', 'A', 'E', 'B', 'F#', 'C#'];
const SHARP_MINOR = ['a', 'e', 'b', 'f#', 'c#', 'g#', 'd#', 'a#'];
const FLAT_MAJOR = ['C', 'F', 'B-', 'E-', 'A-', 'D-', 'G-', 'C-'];
const FLAT_MINOR = ['a', 'd', 'g', 'c', 'f', 'b-', 'e-', 'a-'];
const PC = { c: 0, d: 2, e: 4, f: 5, g: 7, a: 9, b: 11 };
function pitchClass(token) {
  let pc = PC[token[0].toLowerCase()];
  for (const ch of token.slice(1)) pc += ch === '#' ? 1 : ch === '-' ? -1 : 0;
  return ((pc % 12) + 12) % 12;
}

/**
 * Estimates the key when the score has no key designation: the key signature
 * gives the major/relative-minor pair, and the lowest note of the final onset
 * picks minor only when it is the minor tonic. Returns a kern key token or null.
 */
export function estimateKey(keySig, finalBassPitch) {
  if (keySig == null || finalBassPitch == null) return null;
  const sharps = (keySig.match(/#/g) || []).length, flats = (keySig.match(/-/g) || []).length;
  if ((sharps && flats) || sharps > 7 || flats > 7) return null;
  const major = sharps ? SHARP_MAJOR[sharps] : FLAT_MAJOR[flats];
  const minor = sharps ? SHARP_MINOR[sharps] : FLAT_MINOR[flats];
  return pitchClass(minor) === finalBassPitch % 12 ? minor : major;
}

/** Lowest pitch among the sounding notes that start at the last onset. */
export function finalBass(notes) {
  let last = -1, low = null;
  for (const n of notes) {
    if (n.sound === 0) continue;
    if (n.on > last) { last = n.on; low = n.pitch; } else if (n.on === last) low = Math.min(low, n.pitch);
  }
  return low;
}

const NAMES = { a: 'A', b: 'B', c: 'C', d: 'D', e: 'E', f: 'F', g: 'G' };
export function keyLabel(token) {
  if (!token) return null;
  const letter = NAMES[token[0].toLowerCase()];
  const acc = token.slice(1).replace(/#/g, '♯').replace(/-/g, '♭');
  return `${letter}${acc} ${token[0] === token[0].toUpperCase() ? 'major' : 'minor'}`;
}

function attrs(text) {
  const out = {};
  for (const m of text.matchAll(/([\w.:-]+)="([^"]*)"/g)) out[m[1]] = m[2];
  return out;
}

/** Walk Verovio MEI: note -> enclosing staff/hand, ties, dynamics, measure numbers. */
export function parseMei(mei, staffHands) {
  const notes = new Map();
  const tieEnd = new Map();
  const measureN = new Map();
  const measureUnit = new Map();
  const dynamics = [];
  const ids = [];
  const idIndex = new Map();
  const intern = (id) => { if (!idIndex.has(id)) { idIndex.set(id, ids.length); ids.push(id); } return idIndex.get(id); };
  const stack = [];
  let meterUnit = 4, pedals = 0, crossStaff = 0, attrTies = 0, unsupportedTrem = 0, dyn = null;
  const re = /<(\/?)([A-Za-z][\w:-]*)((?:\s+[\w.:-]+="[^"]*")*)\s*(\/?)>|([^<]+)/g;
  for (const m of mei.matchAll(re)) {
    if (m[5] !== undefined) { if (dyn) dyn.text += m[5]; continue; }
    const [, close, name, rawAttrs, selfClose] = m;
    if (close) {
      const top = stack.pop();
      if (!top || top.name !== name) throw new Error(`unbalanced </${name}>`);
      if (name === 'dynam' && dyn) { dynamics.push({ ...dyn, text: dyn.text.trim() }); dyn = null; }
      continue;
    }
    const a = attrs(rawAttrs);
    if (a['meter.unit']) meterUnit = Number(a['meter.unit']);
    if (name === 'meterSig' && a.unit) meterUnit = Number(a.unit);
    const staff = () => { for (let i = stack.length - 1; i >= 0; i--) if (stack[i].name === 'staff') return Number(stack[i].a.n); return null; };
    const measure = () => { for (let i = stack.length - 1; i >= 0; i--) if (stack[i].name === 'measure') return stack[i].a['xml:id']; return null; };
    if (name === 'measure') { measureN.set(a['xml:id'], Number.parseInt(a.n, 10) || 0); measureUnit.set(a['xml:id'], meterUnit); intern(a['xml:id']); }
    if (name === 'note') {
      const s = staff();
      const hand = staffHands[s];
      if (!hand) throw new Error(`note ${a['xml:id']} outside a mapped staff (${s})`);
      if (a.staff && Number(a.staff) !== s) crossStaff++;
      if (a.tie) attrTies++;
      let trem = null;
      const parent = stack[stack.length - 1];
      const grand = stack[stack.length - 2];
      if (parent && parent.name === 'fTrem') {
        parent.count = (parent.count || 0) + 1;
        trem = { group: parent.a['xml:id'], unitdur: Number(parent.a.unitdur) || 16, pos: parent.count - 1 };
      } else if (parent && parent.name === 'chord' && grand && grand.name === 'fTrem' && parent.tremPos != null) {
        // Chord tremolo: every note of the chord shares the chord's position in the pair.
        trem = { group: grand.a['xml:id'], unitdur: Number(grand.a.unitdur) || 16, pos: parent.tremPos };
      } else if (parent && (parent.name === 'bTrem' || (parent.name === 'chord' && grand && grand.name === 'bTrem'))) {
        // Measured single-note/chord tremolo: repeat the note at the unit given by its slashes.
        const box = parent.name === 'bTrem' ? parent : grand;
        const holder = parent.name === 'chord' ? parent.a : a;
        const dur = Number(holder.dur || a.dur);
        const dots = Number(holder.dots || a.dots || 0);
        const slashes = Number(((holder['stem.mod'] || a['stem.mod'] || '').match(/^(\d)slash/) || [])[1] || 0);
        const unitdur = Number(box.a.unitdur) || (dur && slashes ? Math.max(4, dur) * 2 ** slashes : 0);
        if (dur && unitdur) trem = { kind: 'b', group: box.a['xml:id'], unitdur, quarters: (4 / dur) * (2 - 0.5 ** dots) };
        else unsupportedTrem++;
      } else if (stack.some(e => e.name === 'fTrem' || e.name === 'bTrem')) {
        unsupportedTrem++;
      }
      notes.set(a['xml:id'], { staff: s, hand, grace: 'grace' in a, cross: !!a.staff && Number(a.staff) !== s, measure: measure(), trem });
      intern(a['xml:id']);
    }
    if (name === 'tie' && a.startid && a.endid) tieEnd.set(a.endid.slice(1), a.startid.slice(1));
    if (name === 'pedal') pedals++;
    if (name === 'dynam' && !selfClose) dyn = { measure: measure(), staff: (a.staff || '').split(/\s+/).map(Number).filter(Boolean), tstamp: Number(a.tstamp || 1), startid: a.startid ? a.startid.slice(1) : null, text: '' };
    if (!selfClose) {
      const entry = { name, a };
      const top = stack[stack.length - 1];
      if (name === 'chord' && top && top.name === 'fTrem') { top.count = (top.count || 0) + 1; entry.tremPos = top.count - 1; }
      stack.push(entry);
    }
  }
  if (stack.length) throw new Error('unclosed elements');
  if (attrTies) throw new Error(`unsupported @tie attributes (${attrTies})`);
  if (unsupportedTrem) throw new Error(`unsupported tremolo content (${unsupportedTrem} notes)`);
  return { notes, tieEnd, measureN, measureUnit, dynamics, ids, idIndex, pedals, crossStaff };
}

const LEVELS = { ppp: 30, pp: 40, p: 52, mp: 64, mf: 76, f: 90, ff: 102, fff: 112 };
const ACCENTS = new Set(['sf', 'sfz', 'fz', 'rf', 'rfz', 'sffz']);
export const DEFAULT_VELOCITY = 70;

/** Velocity per notated note id from MEI dynamics (level marks persist per staff). */
export function velocities(parsed, measureQ, noteQ) {
  const marks = [];
  for (const d of parsed.dynamics) {
    const word = d.text.replace(/[^a-z]/gi, '').toLowerCase();
    if (!(word in LEVELS) && !ACCENTS.has(word) && word !== 'fp') continue;
    let q;
    if (d.startid && noteQ.has(d.startid)) q = noteQ.get(d.startid);
    else if (measureQ.has(d.measure)) q = measureQ.get(d.measure) + (d.tstamp - 1) * 4 / (parsed.measureUnit.get(d.measure) || 4);
    else continue;
    const staffs = d.staff.length ? d.staff : [1, 2];
    for (const s of staffs) marks.push({ q, staff: s, word });
  }
  marks.sort((x, y) => x.q - y.q);
  const result = new Map();
  const EPS = 1e-6;
  for (const [id, info] of parsed.notes) {
    const q = noteQ.get(id);
    if (q === undefined) continue;
    let level = DEFAULT_VELOCITY, accent = 0;
    for (const mk of marks) {
      if (mk.q > q + EPS) break;
      if (mk.staff !== info.staff) continue;
      const at = Math.abs(mk.q - q) < EPS;
      if (mk.word in LEVELS) level = LEVELS[mk.word];
      else if (mk.word === 'fp') { level = LEVELS.p; if (at) accent = LEVELS.f - LEVELS.p; }
      else if (at) accent = 20;
    }
    result.set(id, Math.min(120, level + accent));
  }
  return result;
}

/** Build the playable/highlightable note list for one expansion variant. */
export function buildVariant(t, parsed) {
  const warnings = [];
  const measureQ = new Map();
  for (const m of t.measures) if (!measureQ.has(m.id)) measureQ.set(m.id, m.q ?? null);
  const noteQ = new Map();
  for (const o of t.occurrences) if (!noteQ.has(o.notated)) noteQ.set(o.notated, o.qstamp);
  // measure qstamp: first note qstamp is not reliable for measures starting with rests,
  // so the builder passes measure qstamps through t.measures[].q.
  const vel = velocities(parsed, measureQ, noteQ);
  const occ = expandTremolos([...t.occurrences].sort((a, b) => a.time - b.time || a.pitch - b.pitch), parsed, warnings);
  const notes = [];
  const lastByNotated = new Map();
  let tieMerged = 0;
  for (const o of occ) {
    const info = parsed.notes.get(o.notated);
    if (!info) throw new Error(`timemap note ${o.notated} missing in MEI`);
    if (!(o.pitch >= 0 && o.pitch <= 127)) throw new Error(`pitch out of range for ${o.notated}`);
    const on = Math.max(0, Math.round(o.time));
    const dur = Math.max(1, Math.round(o.duration));
    const record = { on, dur, sound: dur, pitch: o.pitch, vel: vel.get(o.notated) ?? DEFAULT_VELOCITY, hand: info.hand === 'RH' ? 0 : 1,
      flags: (info.grace ? 2 : 0) | (info.cross ? 4 : 0), idIdx: parsed.idIndex.get(o.notated) };
    const start = parsed.tieEnd.get(o.notated);
    if (start !== undefined) {
      const prevIndex = lastByNotated.get(start);
      const prev = prevIndex === undefined ? null : notes[prevIndex];
      if (prev && prev.pitch === o.pitch && on >= prev.on && on <= prev.on + prev.sound + 60) {
        prev.sound = Math.max(prev.sound, on + dur - prev.on);
        record.sound = 0; record.flags |= 1;
        notes.push(record);
        lastByNotated.set(o.notated, prevIndex);
        tieMerged++;
        continue;
      }
      warnings.push(`orphan tie end ${o.notated}`);
    }
    lastByNotated.set(o.notated, notes.length);
    notes.push(record);
  }
  // Second pass: an orphaned continuation pointer must target a sounding note.
  const sounding = notes.filter(n => n.sound > 0);
  const durationMs = Math.max(Math.round(t.end), ...sounding.map(n => n.on + n.sound));
  const measures = t.measures.map(m => ({ ms: Math.round(m.ms), idIdx: parsed.idIndex.get(m.id), n: parsed.measureN.get(m.id) ?? 0 }));
  if (measures.some(m => m.idIdx === undefined)) throw new Error('timemap measure missing in MEI');
  return { durationMs, notes, measures, sounding: sounding.length, tieMerged, peakRate: peakMessageRate(sounding), warnings };
}

/**
 * Verovio's MIDI export plays a fingered tremolo (<fTrem>) as its two notated
 * long notes. Replace each pair with the alternating unit notes it stands for.
 */
export function expandTremolos(occ, parsed, warnings) {
  const out = [];
  const used = new Set();
  // Timing of each expanded tremolo occurrence, so the extra notes of an uneven chord
  // tremolo (e.g. 3 notes alternating with 2) join the same alternation.
  const spans = [];
  const findSpan = (group, pos, time) => spans.find(t => t.group === group && Math.abs((pos === 0 ? t.start : t.second) - time) <= 2);
  const emit = (src, t, parity) => {
    for (let k = parity; k < t.count; k += 2) {
      out.push({ ...src, time: t.start + (k * t.span) / t.count, duration: t.span / t.count, qstamp: t.q0 + (k * t.dq * 2) / t.count, tremUnit: true });
    }
  };
  for (let i = 0; i < occ.length; i++) {
    if (used.has(i)) continue;
    const o = occ[i];
    const trem = parsed.notes.get(o.notated)?.trem;
    if (!trem) { out.push(o); continue; }
    if (trem.kind === 'b') {
      const units = Math.max(1, Math.round((trem.quarters * trem.unitdur) / 4));
      for (let k = 0; k < units; k++) {
        out.push({ ...o, time: o.time + (k * o.duration) / units, duration: o.duration / units, qstamp: o.qstamp + (k * trem.quarters) / units, tremUnit: units > 1 });
      }
      continue;
    }
    if (trem.pos !== 0) {
      const t = findSpan(trem.group, 1, o.time);
      if (t) emit(o, t, 1); else out.push(o);
      continue;
    }
    const j = occ.findIndex((x, k) => k > i && !used.has(k) && parsed.notes.get(x.notated)?.trem?.group === trem.group
      && parsed.notes.get(x.notated).trem.pos === 1 && Math.abs(x.time - (o.time + o.duration)) <= 2);
    if (j < 0 || occ[j].qstamp <= o.qstamp) {
      const t = findSpan(trem.group, 0, o.time);
      if (t) { emit(o, t, 0); continue; }
      warnings.push(`unpaired tremolo ${o.notated}`); out.push(o); continue;
    }
    const b = occ[j];
    used.add(j);
    const span = b.time + b.duration - o.time;
    const unitMs = ((b.time - o.time) / (b.qstamp - o.qstamp)) * 4 / trem.unitdur;
    const t = { group: trem.group, start: o.time, second: b.time, span, count: Math.max(2, Math.round(span / unitMs)), q0: o.qstamp, dq: b.qstamp - o.qstamp };
    spans.push(t);
    emit(o, t, 0);
    emit(b, t, 1);
  }
  return out.sort((a, b) => a.time - b.time || a.pitch - b.pitch);
}

/** Max MIDI messages (note on + note off) in any 1 s window. */
export function peakMessageRate(sounding) {
  const times = [];
  for (const n of sounding) { times.push(n.on, n.on + n.sound); }
  times.sort((a, b) => a - b);
  let best = 0;
  for (let i = 0, j = 0; i < times.length; i++) {
    while (times[i] - times[j] >= 1000) j++;
    best = Math.max(best, i - j + 1);
  }
  return best;
}

/** Binary note timeline, big-endian. Layout documented in docs/FORMAT-PLN.md. */
export function encodePln(ids, variants) {
  const chunks = [];
  const u8 = (v) => { const b = Buffer.alloc(1); b.writeUInt8(v); chunks.push(b); };
  const u16 = (v) => { const b = Buffer.alloc(2); b.writeUInt16BE(v); chunks.push(b); };
  const u32 = (v) => { const b = Buffer.alloc(4); b.writeUInt32BE(v); chunks.push(b); };
  chunks.push(Buffer.from('PLN1', 'ascii'));
  u32(ids.length);
  for (const id of ids) { const s = Buffer.from(id, 'utf8'); if (s.length > 0xffff) throw new Error('id too long'); u16(s.length); chunks.push(s); }
  u8(variants.length);
  for (const v of variants) {
    const name = Buffer.from(v.name, 'ascii'); u8(name.length); chunks.push(name);
    u32(v.durationMs);
    u32(v.notes.length);
    for (const n of v.notes) { u32(n.on); u32(n.dur); u32(n.sound); u8(n.pitch); u8(n.vel); u8(n.hand); u8(n.flags); u32(n.idIdx); }
    u32(v.measures.length);
    for (const m of v.measures) { u32(m.ms); u32(m.idIdx); u16(m.n & 0xffff); }
  }
  return Buffer.concat(chunks);
}

export function decodePln(buf) {
  let p = 0;
  const u8 = () => buf.readUInt8(p++);
  const u16 = () => { const v = buf.readUInt16BE(p); p += 2; return v; };
  const u32 = () => { const v = buf.readUInt32BE(p); p += 4; return v; };
  if (buf.toString('ascii', 0, 4) !== 'PLN1') throw new Error('bad magic');
  p = 4;
  const ids = [];
  for (let i = u32(); i > 0; i--) { const len = u16(); ids.push(buf.toString('utf8', p, p + len)); p += len; }
  const variants = [];
  for (let v = u8(); v > 0; v--) {
    const len = u8(); const name = buf.toString('ascii', p, p + len); p += len;
    const durationMs = u32();
    const notes = [];
    for (let i = u32(); i > 0; i--) notes.push({ on: u32(), dur: u32(), sound: u32(), pitch: u8(), vel: u8(), hand: u8(), flags: u8(), idIdx: u32() });
    const measures = [];
    for (let i = u32(); i > 0; i--) measures.push({ ms: u32(), idIdx: u32(), n: u16() });
    variants.push({ name, durationMs, notes, measures });
  }
  if (p !== buf.length) throw new Error('trailing bytes');
  return { ids, variants };
}

/** Mood labels shown in the app. Keep in sync with `Mood` in library/Catalog.kt. */
export const MOODS = ['relax', 'epic', 'focus', 'romantic', 'playful', 'sad', 'sleep', 'film'];

const SLOW = /\b(adagio|largo|lento|grave|larghetto|andante|andantino|cantabile|gymnop|lullaby|berceuse|wiegenlied|nocturne|reverie|rêverie)/i;
const FAST = /\b(allegro|presto|vivace|vivo|prestissimo|allegretto|rondo|rag|march|polka|galop|scherzo|tarantella|toccata)/i;
const SLEEP = /\b(lullaby|berceuse|wiegenlied|cradle|gymnop|nocturne)/i;

/**
 * Suggests mood labels from the title/movement words, tempo, mode and peak note
 * density. A heuristic only: catalog/moods.json overrides it per id, and the app
 * lets the listener edit labels.
 */
export function suggestMoods({ title = '', movement = '', tempoBpm = null, mode = null, maxNotesPerSecond = null }) {
  const text = `${title} ${movement || ''}`;
  let pace = SLOW.test(text) ? 'slow' : FAST.test(text) ? 'fast' : null;
  if (/allegretto|andantino|moderato/i.test(text)) pace = 'moderate';
  if (!pace && tempoBpm) pace = tempoBpm < 80 ? 'slow' : tempoBpm > 120 ? 'fast' : 'moderate';
  const dense = maxNotesPerSecond != null && maxNotesPerSecond > 40;
  const light = maxNotesPerSecond != null && maxNotesPerSecond <= 25;
  const out = new Set();
  if (pace === 'slow') {
    if (mode === 'minor') out.add('sad'); else out.add('relax');
    if (mode !== 'minor' && /cantabile|nocturne|reverie|rêverie|romance/i.test(text)) out.add('romantic');
    if (SLEEP.test(text) || (light && mode !== 'minor')) out.add('sleep');
  } else if (pace === 'fast') {
    if (mode === 'minor') out.add(dense ? 'epic' : 'focus'); else out.add('playful');
    if (dense) out.add('focus');
  } else {
    out.add('focus');
    if (mode === 'major' && light) out.add('relax');
  }
  return MOODS.filter(m => out.has(m));
}
