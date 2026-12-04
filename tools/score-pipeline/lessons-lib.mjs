// Pure helpers for the lesson generator: spelled pitches, keys, fingering rules and
// Humdrum output. Kept free of Verovio so they can be unit tested.

export const TICKS = 96; // per quarter note
const STEPS = 'cdefgab';
const SEMITONES = [0, 2, 4, 5, 7, 9, 11];
const SHARP_ORDER = [3, 0, 4, 1, 5, 2, 6]; // f c g d a e b
const FLAT_ORDER = [6, 2, 5, 1, 4, 0, 3]; // b e a d g c f
const MAJOR_FIFTHS = { c: 0, g: 1, d: 2, a: 3, e: 4, b: 5, 'f#': 6, f: -1, bb: -2, eb: -3, ab: -4, db: -5, gb: -6 };
const MINOR_FIFTHS = { a: 0, e: 1, b: 2, 'f#': 3, 'c#': 4, 'g#': 5, d: -1, g: -2, c: -3, f: -4, bb: -5, eb: -6 };
const VI_NAMES = ['Đô', 'Rê', 'Mi', 'Fa', 'Sol', 'La', 'Si'];

/** "c4", "f#4", "bb3" -> { step, alter, oct }. */
export function pitch(name) {
  const m = /^([a-g])(#{1,2}|b{1,2})?(-?\d)$/.exec(name);
  if (!m) throw new Error(`bad pitch "${name}"`);
  const acc = m[2] || '';
  return { step: STEPS.indexOf(m[1]), alter: acc.startsWith('#') ? acc.length : -acc.length, oct: Number(m[3]) };
}

export const midi = (p) => 12 * (p.oct + 1) + SEMITONES[p.step] + p.alter;

/** Key from "c", "bb", "f#" and a mode ("major" | "minor"). */
export function key(tonic, mode = 'major') {
  const fifths = (mode === 'major' ? MAJOR_FIFTHS : MINOR_FIFTHS)[tonic];
  if (fifths === undefined) throw new Error(`unsupported key ${tonic} ${mode}`);
  const alters = [0, 0, 0, 0, 0, 0, 0];
  for (let i = 0; i < Math.abs(fifths); i++) alters[(fifths > 0 ? SHARP_ORDER : FLAT_ORDER)[i]] = fifths > 0 ? 1 : -1;
  const t = pitch(tonic + '4');
  return { tonic, mode, fifths, alters, tonicStep: t.step, tonicAlter: t.alter };
}

/** Vietnamese key name, e.g. "Si giáng trưởng". */
export function keyName(k) {
  const acc = k.tonicAlter > 0 ? ' thăng' : k.tonicAlter < 0 ? ' giáng' : '';
  return `${VI_NAMES[k.tonicStep]}${acc} ${k.mode === 'major' ? 'trưởng' : 'thứ'}`;
}

/** English key label in the catalog style, e.g. "B♭ major". */
export function keyLabel(k) {
  const acc = k.tonicAlter > 0 ? '♯' : k.tonicAlter < 0 ? '♭' : '';
  return `${STEPS[k.tonicStep].toUpperCase()}${acc} ${k.mode}`;
}

/** Scale degree (0 = tonic in octave `oct`, may be negative) as a spelled pitch. */
export function degree(k, d, oct, harmonic = false) {
  const abs = k.tonicStep + d;
  const step = ((abs % 7) + 7) % 7;
  let alter = k.alters[step];
  if (harmonic && k.mode === 'minor' && ((d % 7) + 7) % 7 === 6) alter += 1;
  return { step, alter, oct: oct + Math.floor(abs / 7) };
}

/** Move a spelled pitch from one key to another, keeping its scale degree and chromatic offset. */
export function transposePitch(p, from, to, octShift = 0) {
  const d = p.step - from.tonicStep; // degree relative to the tonic of the same octave
  const abs = to.tonicStep + d;
  const step = ((abs % 7) + 7) % 7;
  return { step, alter: to.alters[step] + (p.alter - from.alters[p.step]), oct: p.oct + octShift + Math.floor(abs / 7) };
}

function kernPitch(p, k) {
  const letter = STEPS[p.step];
  const name = p.oct >= 4 ? letter.repeat(p.oct - 3) : letter.toUpperCase().repeat(4 - p.oct);
  if (p.alter > 0) return name + '#'.repeat(p.alter);
  if (p.alter < 0) return name + '-'.repeat(-p.alter);
  return name + (k.alters[p.step] !== 0 ? 'n' : ''); // explicit natural against the key signature
}

const RECIP = new Map([[576, '1.'], [384, '1'], [288, '2.'], [192, '2'], [144, '4.'], [96, '4'], [72, '8.'], [48, '8'], [36, '16.'], [24, '16'], [12, '32'], [64, '6'], [32, '12'], [16, '24']]);

export function recipTicks(recip) {
  const m = /^(\d+)(\.*)$/.exec(recip);
  if (!m) throw new Error(`bad duration "${recip}"`);
  const base = (4 * TICKS) / Number(m[1]);
  const ticks = base * (2 - 0.5 ** m[2].length);
  if (!Number.isInteger(ticks) || !RECIP.has(ticks)) throw new Error(`unsupported duration "${recip}"`);
  return ticks;
}

/** One event of a voice: a note, a chord or a rest. */
export function note(recip, pitches, fingers = [], { slurOpen = 0, slurClose = 0 } = {}) {
  const list = Array.isArray(pitches) ? pitches : [pitches];
  if (fingers.length && fingers.length !== list.length) throw new Error('finger count does not match chord size');
  for (const f of fingers) if (!(f >= 1 && f <= 5)) throw new Error(`bad finger ${f}`);
  if (!Number.isInteger(slurOpen) || slurOpen < 0 || !Number.isInteger(slurClose) || slurClose < 0) {
    throw new Error(`bad slur count (${slurOpen}, ${slurClose})`);
  }
  return { ticks: recipTicks(recip), pitches: list, fingers, slurOpen, slurClose };
}
export const rest = (recip) => ({ ticks: recipTicks(recip), pitches: [], fingers: [], slurOpen: 0, slurClose: 0 });

/**
 * Voice shorthand: "4c4:1 d4:2 (2e4+g4:13 2f4+a4:24) 4r |". The duration carries over until
 * changed, fingers are one digit per chord note, "(" and ")" open and close slurs,
 * and "|" is an optional bar check.
 */
export function voice(text) {
  const out = [];
  let recip = null;
  for (const tok of text.trim().split(/\s+/)) {
    if (tok === '|') { out.push({ bar: true }); continue; }
    const m = /^(\(*)(\d+\.*)?(r|[a-g](?:#{1,2}|b{1,2})?\d(?:\+[a-g](?:#{1,2}|b{1,2})?\d)*)(?::([1-5]+))?(\)*)$/.exec(tok);
    if (!m) throw new Error(`bad token "${tok}"`);
    if (m[2]) recip = m[2];
    if (!recip) throw new Error(`no duration before "${tok}"`);
    if (m[3] === 'r') {
      if (m[1] || m[5]) throw new Error(`slur on rest "${tok}"`);
      if (m[4]) throw new Error(`finger on rest "${tok}"`);
      out.push(rest(recip));
      continue;
    }
    out.push(note(recip, m[3].split('+').map(pitch), m[4] ? [...m[4]].map(Number) : [], {
      slurOpen: m[1].length,
      slurClose: m[5].length,
    }));
  }
  return out;
}

export function meterTicks(meter) {
  const [n, d] = meter.split('/').map(Number);
  return { bar: (n * 4 * TICKS) / d, beat: d === 8 && n % 3 === 0 ? (3 * TICKS) / 2 : d === 8 ? (n * TICKS) / 2 : TICKS };
}

/** Places events on the bar grid; validates bar checks, slurs and that nothing crosses a barline. */
function layout(events, meter, label) {
  const { bar, beat } = meterTicks(meter);
  const placed = [];
  let t = 0;
  let slurDepth = 0;
  for (const e of events) {
    if (e.bar) { if (t % bar !== 0) throw new Error(`${label}: bar check fails at tick ${t} (bar ${Math.floor(t / bar) + 1})`); continue; }
    const barNum = Math.floor(t / bar) + 1;
    if (Math.floor(t / bar) !== Math.floor((t + e.ticks - 1) / bar)) throw new Error(`${label}: event crosses a barline in bar ${barNum}`);
    const open = e.slurOpen || 0, close = e.slurClose || 0;
    if (!e.pitches.length && (open || close)) throw new Error(`${label}: slur on rest in bar ${barNum}`);
    if (close > slurDepth) throw new Error(`${label}: unexpected ")" without open slur in bar ${barNum}`);
    slurDepth = slurDepth - close + open;
    placed.push({ ...e, at: t, beam: '' });
    t += e.ticks;
  }
  if (t % bar !== 0) throw new Error(`${label}: last bar is incomplete (${t % bar} of ${bar} ticks)`);
  if (slurDepth !== 0) throw new Error(`${label}: unclosed slur (${slurDepth} remaining)`);
  // Beam runs of flagged notes inside one beat.
  let run = [];
  const flush = () => { if (run.length > 1) { run[0].beam = 'L'; run[run.length - 1].beam = 'J'; } run = []; };
  for (const e of placed) {
    const beamable = e.pitches.length > 0 && e.ticks < TICKS;
    if (run.length && (!beamable || Math.floor(run[0].at / beat) !== Math.floor(e.at / beat) || Math.floor(run[0].at / bar) !== Math.floor(e.at / bar))) flush();
    if (beamable) run.push(e);
  }
  flush();
  return { placed, total: t };
}

function keySignature(k) {
  const order = k.fifths > 0 ? SHARP_ORDER : FLAT_ORDER;
  let s = '';
  for (let i = 0; i < Math.abs(k.fifths); i++) s += STEPS[order[i]] + (k.fifths > 0 ? '#' : '-');
  return `*k[${s}]`;
}

function keyToken(k) {
  const letter = STEPS[k.tonicStep];
  const acc = k.tonicAlter > 0 ? '#' : k.tonicAlter < 0 ? '-' : '';
  return `*${k.mode === 'major' ? letter.toUpperCase() : letter}${acc}:`;
}

/**
 * Builds a grand-staff Humdrum score with fingering spines.
 * Returns the text plus `fingerAt`: "line:field" -> fingers of the token on that line,
 * which matches Verovio's note ids (note-L<line>F<field>[S<n>]).
 */
export function toHumdrum({ title, k, meter, bpm, rh, lh, clefs = {} }) {
  const { bar } = meterTicks(meter);
  const R = rh ? layout(rh, meter, 'RH') : null;
  const L = lh ? layout(lh, meter, 'LH') : null;
  if (!R && !L) throw new Error('lesson has no notes');
  if (R && L && R.total !== L.total) throw new Error(`hands differ in length (RH ${R.total / bar} bars, LH ${L.total / bar} bars)`);
  const total = (R || L).total;
  const fill = () => { const out = []; for (let t = 0; t < total; t += bar) out.push({ ticks: bar, pitches: [], fingers: [], slurOpen: 0, slurClose: 0, at: t, beam: '' }); return out; };
  const right = R ? R.placed : fill();
  const left = L ? L.placed : fill();
  const lines = [`!!!COM: Piano Link`, `!!!OTL: ${title}`];
  const row = (a, b, c, d) => lines.push([a, b, c, d].join('\t'));
  row('**kern', '**fing', '**kern', '**fing');
  row('*staff2', '*staff2', '*staff1', '*staff1');
  row('*', '*below', '*', '*above');
  row(`*clef${clefs.lh || 'F4'}`, '*', `*clef${clefs.rh || 'G2'}`, '*');
  row(keySignature(k), '*', keySignature(k), '*');
  row(keyToken(k), '*', keyToken(k), '*');
  row(`*M${meter}`, '*', `*M${meter}`, '*');
  row(`*MM${bpm}`, '*', `*MM${bpm}`, '*');
  const fingerAt = new Map();
  const token = (e) => {
    const recip = RECIP.get(e.ticks);
    if (!e.pitches.length) return `${recip}r`;
    const open = '('.repeat(e.slurOpen || 0);
    const close = ')'.repeat(e.slurClose || 0);
    const last = e.pitches.length - 1;
    return e.pitches.map((p, i) => `${i === 0 ? open : ''}${recip}${kernPitch(p, k)}${i === 0 ? e.beam : ''}${i === last ? close : ''}`).join(' ');
  };
  const starts = [...new Set([...right, ...left].map(e => e.at))].sort((a, b) => a - b);
  const byAt = (list) => new Map(list.map(e => [e.at, e]));
  const rightAt = byAt(right), leftAt = byAt(left);
  let barNo = 0;
  for (const t of starts) {
    if (t % bar === 0) { barNo++; const b = `=${barNo}`; row(b, b, b, b); }
    const l = leftAt.get(t), r = rightAt.get(t);
    // Verovio stacks chord fingers outwards from the staff: below the staff the top note comes first.
    row(l ? token(l) : '.', l && l.fingers.length ? [...l.fingers].reverse().join(' ') : '.', r ? token(r) : '.', r && r.fingers.length ? r.fingers.join(' ') : '.');
    const line = lines.length;
    if (l && l.pitches.length) fingerAt.set(`${line}:1`, l.fingers);
    if (r && r.pitches.length) fingerAt.set(`${line}:3`, r.fingers);
  }
  row('==', '==', '==', '==');
  row('*-', '*-', '*-', '*-');
  return { kern: lines.join('\n') + '\n', fingerAt, bars: total / bar, hands: R && L ? 'both' : R ? 'right' : 'left' };
}

/** Finger for a Verovio note id, or 0 when the note carries none. */
export function fingerForId(id, fingerAt) {
  const m = /^note-L(\d+)F(\d+)(?:S(\d+))?$/.exec(id);
  if (!m) return null;
  const fingers = fingerAt.get(`${m[1]}:${m[2]}`);
  if (!fingers) return null;
  return fingers[m[3] ? Number(m[3]) - 1 : 0] ?? 0;
}

// ---- Fingering rules ----

/**
 * Standard scale fingering from the letters the thumb plays.
 * `steps` are the letter indices (0 = c) of an ascending scale run; returns one finger per note.
 */
export function scaleFingering(steps, thumbs, hand) {
  const isThumb = (s) => thumbs.includes(s);
  const n = steps.length;
  const out = new Array(n).fill(0);
  if (hand === 'right') {
    for (let i = 0; i < n; i++) {
      if (isThumb(steps[i])) { out[i] = 1; continue; }
      if (i > 0) { out[i] = out[i - 1] + 1; continue; }
      // Start below the first thumb: count back to the previous thumb letter.
      let back = 0;
      while (!isThumb((((steps[0] - back) % 7) + 7) % 7)) back++;
      out[0] = back + 1;
    }
    if (out[n - 1] === 1 && n > 1) out[n - 1] = out[n - 2] + 1; // finish on an outer finger
  } else {
    for (let i = n - 1; i >= 0; i--) {
      if (isThumb(steps[i])) { out[i] = 1; continue; }
      if (i < n - 1) { out[i] = out[i + 1] + 1; continue; }
      let fwd = 0;
      while (!isThumb((steps[n - 1] + fwd) % 7)) fwd++;
      out[n - 1] = fwd + 1;
    }
    if (out[0] === 1 && n > 1) out[0] = out[1] + 1; // start on an outer finger
  }
  for (const f of out) if (!(f >= 1 && f <= 5)) throw new Error(`scale fingering out of range: ${out.join(' ')}`);
  return out;
}

const L = (s) => [...s].map(c => STEPS.indexOf(c));
/** Thumb letters per key: [right hand, left hand]. */
export const SCALE_THUMBS = {
  major: {
    c: [L('cf'), L('gc')], g: [L('gc'), L('dg')], d: [L('dg'), L('ad')], a: [L('ad'), L('ea')], e: [L('ea'), L('be')],
    b: [L('be'), L('eb')], 'f#': [L('be'), L('be')], f: [L('fc'), L('cf')], bb: [L('cf'), L('da')], eb: [L('fc'), L('gd')],
    ab: [L('cf'), L('cg')], db: [L('fc'), L('fc')],
  },
  minor: {
    a: [L('ad'), L('ea')], e: [L('ea'), L('be')], d: [L('dg'), L('ad')], g: [L('gc'), L('dg')], c: [L('cf'), L('gc')],
    f: [L('fc'), L('cf')], b: [L('be'), L('eb')],
  },
};

/** Chromatic fingering: 3 on black keys, thumb on white keys, 2 where two white keys meet. */
export function chromaticFinger(midiPitch, hand) {
  const pc = ((midiPitch % 12) + 12) % 12;
  if ([1, 3, 6, 8, 10].includes(pc)) return 3;
  if (hand === 'right') return pc === 5 || pc === 0 ? 2 : 1;
  return pc === 4 || pc === 11 ? 2 : 1;
}
