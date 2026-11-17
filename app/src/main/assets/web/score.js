// Sheet view for Piano Link. Renders a bundled Humdrum score with Verovio and
// applies the live right/left-hand highlight that the native player sends.
// Native -> JS: window.PL.load / setActive / setTint / setScale / setFollow / setPractice.
// JS -> native: window.Android.onReady / onRendered / onMeasureTap / onError.
import createVerovioModule from './verovio/verovio-module-hum.js';
import { VerovioToolkit } from './verovio/verovio.js';

const bridge = window.Android || { onReady() {}, onRendered() {}, onMeasureTap() {}, onError(m) { console.error(m); }, onLog() {} };
const statusEl = document.getElementById('status');
const pagesEl = document.getElementById('pages');
const cursorEl = document.getElementById('cursor');
const hintEl = document.getElementById('hint');

let toolkit = null;
let current = null;          // { id, path, kern, hands }
let scale = 38;
let renderedWidth = 0;
let elements = new Map();    // id -> element cache
let active = new Set();
let activeMeasure = null;
let follow = true;
let userScrollUntil = 0;
let renderToken = 0;

function status(text, error = false) {
  statusEl.textContent = text || '';
  statusEl.hidden = !text;
  statusEl.classList.toggle('error', error);
}

function el(id) {
  let e = elements.get(id);
  if (e === undefined) { e = document.getElementById(id); elements.set(id, e); }
  return e;
}

function options(width) {
  // Verovio page units: rendered px = units * scale / 100.
  return {
    scale, pageWidth: Math.max(500, Math.round(width * 100 / scale)), pageHeight: 60000,
    adjustPageHeight: true, breaks: 'auto', header: 'none', footer: 'none',
    pageMarginLeft: 40, pageMarginRight: 40, pageMarginTop: 40, pageMarginBottom: 20,
    svgViewBox: true, svgRemoveXlink: true, spacingSystem: 14,
  };
}

function applyHands() {
  if (!current?.hands) return;
  for (const id of current.hands.rh) el(id)?.classList.add('rh');
  for (const id of current.hands.lh) el(id)?.classList.add('lh');
}

// Verovio draws chord text in a serif face that lacks U+266D/U+266F on Android, so B\u266D shows as a box.
function plainChordAccidentals(mei) {
  return mei.replace(/(<harm\b[^>]*>)([^<]*)/g,
    (_, open, text) => open + text.replace(/\u266D/g, 'b').replace(/\u266F/g, '#'));
}

async function render() {
  if (!toolkit || !current) return;
  const token = ++renderToken;
  const width = Math.max(320, document.documentElement.clientWidth);
  status('Đang dàn trang bản nhạc…');
  await new Promise(r => requestAnimationFrame(() => setTimeout(r, 0)));
  if (token !== renderToken) return;
  const started = performance.now();
  try {
    toolkit.setOptions(options(width));
    if (!current.loaded) {
      if (!toolkit.loadData(plainChordAccidentals(current.kern))) throw new Error('Verovio không đọc được bản nhạc');
      current.loaded = true;
    } else {
      toolkit.redoLayout();
    }
    const pages = toolkit.getPageCount();
    let html = '';
    for (let p = 1; p <= pages; p++) html += toolkit.renderToSVG(p);
    if (token !== renderToken) return;
    pagesEl.innerHTML = html;
    elements = new Map();
    active = new Set();
    activeMeasure = null;
    cursorEl.hidden = true;
    renderedWidth = width;
    applyHands();
    keyAlter = readKeySignature();
    drawPractice();
    status('');
    bridge.onRendered(JSON.stringify({ id: current.id, pages, ms: Math.round(performance.now() - started), width }));
  } catch (e) {
    status('Không hiển thị được bản nhạc: ' + (e?.message || e), true);
    bridge.onError(String(e?.stack || e));
  }
}

function placeCursor(measure) {
  if (!measure) { cursorEl.hidden = true; return; }
  const box = measure.getBoundingClientRect();
  const sheet = pagesEl.getBoundingClientRect();
  cursorEl.style.top = (box.top - sheet.top) + 'px';
  cursorEl.style.left = (box.left - sheet.left) + 'px';
  cursorEl.style.width = box.width + 'px';
  cursorEl.style.height = box.height + 'px';
  cursorEl.hidden = false;
  if (!follow || Date.now() < userScrollUntil) return;
  const system = measure.closest('g.system') || measure;
  const sbox = system.getBoundingClientRect();
  const vh = window.innerHeight;
  if (sbox.top < vh * 0.08 || sbox.bottom > vh * 0.92) {
    window.scrollTo({ top: window.scrollY + sbox.top - vh * 0.12, behavior: 'smooth' });
  }
}

window.PL = {
  async load(id, path, handsJson) {
    try {
      status('Đang tải bản nhạc…');
      pagesEl.innerHTML = '';
      cursorEl.hidden = true;
      resetPractice();
      const response = await fetch(path);
      if (!response.ok) throw new Error('HTTP ' + response.status);
      const kern = await response.text();
      current = { id, path, kern, hands: handsJson ? JSON.parse(handsJson) : null, loaded: false };
      window.scrollTo(0, 0);
      await render();
    } catch (e) {
      status('Không tải được bản nhạc: ' + (e?.message || e), true);
      bridge.onError(String(e?.stack || e));
    }
  },
  setActive(ids, measureId) {
    const next = new Set(ids);
    for (const id of active) if (!next.has(id)) el(id)?.classList.remove('on');
    for (const id of next) if (!active.has(id)) el(id)?.classList.add('on');
    active = next;
    if (measureId !== activeMeasure) {
      activeMeasure = measureId;
      placeCursor(measureId ? el(measureId) : null);
    }
  },
  setPractice(json) {
    try { updatePractice(JSON.parse(json)); } catch (e) { bridge.onError(String(e?.stack || e)); }
  },
  setTint(on) { document.body.classList.toggle('tint', !!on); },
  setFollow(on) { follow = !!on; if (follow) userScrollUntil = 0; },
  setScale(next) {
    const clamped = Math.max(20, Math.min(70, Math.round(next)));
    if (clamped === scale) return;
    scale = clamped;
    render();
  },
};

pagesEl.addEventListener('click', (event) => {
  const measure = event.target.closest?.('g.measure');
  if (measure?.id) bridge.onMeasureTap(measure.id);
});
for (const type of ['touchmove', 'wheel']) {
  window.addEventListener(type, () => { userScrollUntil = Date.now() + 4000; }, { passive: true });
}
let resizeTimer = 0;
window.addEventListener('resize', () => {
  clearTimeout(resizeTimer);
  resizeTimer = setTimeout(() => {
    const width = document.documentElement.clientWidth;
    if (current && Math.abs(width - renderedWidth) > 24) render();
    else { if (activeMeasure) placeCursor(el(activeMeasure)); placeHint(); }
  }, 250);
});

// ---- Practice feedback drawn on the sheet ----
// What the player struck on the FP-30 is drawn where the eye already is: the notes to play
// next get a ring, correct notes turn green, a wrong key appears as a red note on its own
// line or space (with accidental and ledger lines) next to the note it should have been,
// and once the key comes up that note takes the value it was held for (tròn, trắng, đen,
// móc đơn, móc kép, chấm dôi). Hints sit in a bubble above the staff, not in the bottom bar.
const SVG_NS = 'http://www.w3.org/2000/svg';
const LETTERS = 'cdefgab';
const SOLFEGE = { c: 'Đô', d: 'Rê', e: 'Mi', f: 'Fa', g: 'Sol', a: 'La', b: 'Si' };
const NATURAL_PC = { c: 0, d: 2, e: 4, f: 5, g: 7, a: 9, b: 11 };
// Pitch class -> [letter index, alteration], spelled with sharps or with flats.
const SHARP_SPELL = [[0, 0], [0, 1], [1, 0], [1, 1], [2, 0], [3, 0], [3, 1], [4, 0], [4, 1], [5, 0], [5, 1], [6, 0]];
const FLAT_SPELL = [[0, 0], [1, -1], [1, 0], [2, -1], [2, 0], [3, 0], [4, -1], [4, 0], [5, -1], [5, 0], [6, -1], [6, 0]];
// [quarter notes, Verovio @dur, dots, name]
const VALUES = [
  [4, 1, 0, 'nốt tròn'], [3, 2, 1, 'nốt trắng chấm dôi'], [2, 2, 0, 'nốt trắng'], [1.5, 4, 1, 'nốt đen chấm dôi'],
  [1, 4, 0, 'nốt đen'], [0.75, 8, 1, 'móc đơn chấm dôi'], [0.5, 8, 0, 'nốt móc đơn'], [0.25, 16, 0, 'nốt móc kép'],
  [0.125, 32, 0, 'nốt móc ba'],
];
const WRONG_SHOW_MS = 3500;     // a wrong note stays this long after its last change, then fades
const HINT_MS = 2600;           // a "wrong key" or "hold longer" bubble stays this long

let practice = null;            // last payload from native
let practiceRun = -1;
let okIds = new Map();          // written notes played right in this run: id -> timeline index
let targetIds = [];
let changedAt = new Map();      // mark seq -> time its data last changed
let markState = new Map();      // mark seq -> serialized data, to see changes
let attrCache = new Map();      // note id -> Verovio attributes (layout independent)
let keyAlter = {};              // letter -> key signature alteration
let hint = null;                // { kind, text, id, until }
let hintTimer = 0;

function resetPractice() {
  practice = null; practiceRun = -1; okIds = new Map(); targetIds = []; changedAt = new Map(); markState = new Map();
  attrCache = new Map(); hint = null; hintEl.hidden = true;
}

function svg(tag, attrs, parent) {
  const e = document.createElementNS(SVG_NS, tag);
  for (const k in attrs) e.setAttribute(k, attrs[k]);
  if (parent) parent.appendChild(e);
  return e;
}

function readKeySignature() {
  const out = {};
  const sig = pagesEl.querySelector('g.keySig');
  if (!sig) return out;
  let sharps = 0, flats = 0;
  for (const u of sig.querySelectorAll('use')) {
    const href = u.getAttribute('href') || u.getAttribute('xlink:href') || '';
    if (href.startsWith('#E262')) sharps++;
    else if (href.startsWith('#E260')) flats++;
  }
  for (let i = 0; i < sharps; i++) out['fcgdaeb'[i]] = 1;
  for (let i = 0; i < flats; i++) out['beadgcf'[i]] = -1;
  return out;
}

function attrsOf(id) {
  let a = attrCache.get(id);
  if (a !== undefined) return a;
  a = {};
  try {
    a = toolkit.getElementAttr(id) || {};
    if (!a.dur) {
      const chord = el(id)?.parentElement?.closest('g.chord');
      if (chord?.id) { const c = toolkit.getElementAttr(chord.id) || {}; a = { ...a, dur: c.dur, dots: c.dots }; }
    }
  } catch (e) { a = {}; }
  attrCache.set(id, a);
  return a;
}

function alterOf(id, a) {
  let v = a['accid'] || a['accid.ges'];
  if (!v) {
    // MEI keeps the accidental in a child <accid> (written or implied by the key signature).
    const child = el(id)?.querySelector('g.accid');
    if (child?.id) {
      let c = attrCache.get(child.id);
      if (c === undefined) { try { c = toolkit.getElementAttr(child.id) || {}; } catch (e) { c = {}; } attrCache.set(child.id, c); }
      v = c['accid'] || c['accid.ges'];
    }
  }
  if (!v) return keyAlter[a.pname] || 0;
  return v === 's' ? 1 : v === 'f' ? -1 : v === 'ss' || v === 'x' ? 2 : v === 'ff' ? -2 : 0;
}

/** Geometry of a written note in its page's coordinates (Verovio units). */
function geom(id, soundingPitch) {
  const n = el(id);
  const use = n?.querySelector('.notehead use');
  const staff = n?.closest('g.staff');
  const layer = n?.closest('g.page-margin');
  const t = /translate\(\s*([-\d.]+)[\s,]+([-\d.]+)\s*\)/.exec(use?.getAttribute('transform') || '');
  if (!t || !staff || !layer) return null;
  const ys = [];
  for (const c of staff.children) {
    if (c.tagName.toLowerCase() !== 'path') continue;
    const m = /^M\s*[-\d.]+[\s,]+([-\d.]+)/.exec(c.getAttribute('d') || '');
    if (m) ys.push(+m[1]);
    if (ys.length === 5) break;
  }
  if (ys.length < 2) return null;
  const top = Math.min(...ys), bottom = Math.max(...ys);
  const sp = (bottom - top) / (ys.length - 1);
  const a = attrsOf(id);
  const letter = LETTERS.indexOf(a.pname);
  const oct = parseInt(a.oct, 10);
  if (letter < 0 || !Number.isFinite(oct)) return null;
  const alter = alterOf(id, a);
  const writtenMidi = (oct + 1) * 12 + NATURAL_PC[a.pname] + alter;
  // Under an ottava line the written octave differs from the sounding one.
  const shift = Number.isFinite(soundingPitch) ? Math.round((soundingPitch - writtenMidi) / 12) : 0;
  const dur = parseInt(a.dur, 10);
  const dots = parseInt(a.dots || '0', 10) || 0;
  const quarters = dur > 0 ? (4 / dur) * (dots === 1 ? 1.5 : dots >= 2 ? 1.75 : 1) : null;
  return {
    n, layer, staff, x: +t[1], y: +t[2], top, bottom, sp, step: (oct + shift) * 7 + letter, quarters,
    name: SOLFEGE[a.pname] + (alter > 0 ? '♯' : alter < 0 ? '♭' : ''),
  };
}

function spell(pitch) {
  const flats = Object.values(keyAlter).some(v => v < 0);
  const [letter, alter] = (flats ? FLAT_SPELL : SHARP_SPELL)[((pitch % 12) + 12) % 12];
  const oct = Math.floor(pitch / 12) - 1;
  const name = SOLFEGE[LETTERS[letter]] + (alter > 0 ? '♯' : alter < 0 ? '♭' : '');
  return { step: oct * 7 + letter, letter: LETTERS[letter], alter, name };
}

function valueFor(quarters) {
  let best = VALUES[0], bestCost = Infinity;
  for (const v of VALUES) {
    const cost = Math.abs(Math.log(Math.max(quarters, 0.06) / v[0]));
    if (cost < bestCost) { best = v; bestCost = cost; }
  }
  return best;
}

function valueName(quarters) {
  const exact = VALUES.find(v => Math.abs(v[0] - quarters) < 0.01);
  return (exact || valueFor(quarters))[3];
}

function fxLayer(page) {
  let g = page.querySelector(':scope > g.pl-fx');
  if (!g) g = svg('g', { class: 'pl-fx' }, page);
  return g;
}

/**
 * Draws a note head (with stem, flags, dot, accidental, ledger lines and a name label) at
 * score step [step] on the staff of [at], centred at [cx]. [value] null: the key is still
 * down, only the head is drawn.
 */
function drawGhost(at, cx, step, value, accid, label, kind, delayMs) {
  const sp = at.sp;
  const y = at.y - (step - at.step) * sp / 2;
  const g = svg('g', { class: 'pl-ghost ' + kind + (value ? '' : ' held') }, fxLayer(at.layer));
  if (delayMs != null) g.style.animationDelay = Math.max(0, delayMs) + 'ms';
  const line = sp * 0.13;
  for (let ly = at.top - sp; ly >= y - sp * 0.01; ly -= sp) {
    svg('line', { x1: cx - sp * 0.95, x2: cx + sp * 0.95, y1: ly, y2: ly, 'stroke-width': line, class: 'ledger' }, g);
  }
  for (let ly = at.bottom + sp; ly <= y + sp * 0.01; ly += sp) {
    svg('line', { x1: cx - sp * 0.95, x2: cx + sp * 0.95, y1: ly, y2: ly, 'stroke-width': line, class: 'ledger' }, g);
  }
  const dur = value ? value[1] : 4;
  const whole = dur === 1, hollow = dur <= 2;
  const rx = sp * (whole ? 0.78 : 0.6), ry = sp * (whole ? 0.5 : 0.42);
  svg('ellipse', {
    cx, cy: y, rx, ry, transform: whole ? '' : `rotate(-20 ${cx} ${y})`,
    'stroke-width': hollow ? sp * (whole ? 0.24 : 0.16) : 0, class: hollow ? 'head hollow' : 'head',
  }, g);
  let stemUp = y >= (at.top + at.bottom) / 2;
  if (value && !whole) {
    const sx = stemUp ? cx + rx - sp * 0.07 : cx - rx + sp * 0.07;
    const end = stemUp ? y - sp * 3.5 : y + sp * 3.5;
    svg('line', { x1: sx, x2: sx, y1: y, y2: end, 'stroke-width': sp * 0.12, class: 'stem' }, g);
    const flags = dur >= 32 ? 3 : dur >= 16 ? 2 : dur >= 8 ? 1 : 0;
    for (let i = 0; i < flags; i++) {
      const dir = stemUp ? 1 : -1, fy = end + dir * i * sp * 0.75;
      svg('path', {
        d: `M${sx} ${fy} c${sp * 0.15} ${dir * sp * 0.9} ${sp * 1.25} ${dir * sp * 1.15} ${sp * 0.85} ${dir * sp * 2.5}`,
        'stroke-width': sp * 0.24, class: 'flag',
      }, g);
    }
    if (value[2] > 0) {
      const onLine = Math.round((y - at.top) / (sp / 2)) % 2 === 0;
      svg('circle', { cx: cx + rx + sp * 0.5, cy: onLine ? y - sp / 2 : y, r: sp * 0.19, class: 'dot' }, g);
    }
  }
  if (accid != null) drawAccidental(g, cx - rx - sp * 0.55, y, sp, accid);
  if (label) {
    const ly = stemUp || !value ? y + sp * 2.2 : y - sp * 1.5;
    const text = svg('text', { x: cx, y: ly, 'font-size': sp * 1.3, 'text-anchor': 'middle', class: 'label' }, g);
    text.textContent = label;
  }
  return g;
}

/** Sharp (1), flat (-1) or natural (0) drawn with strokes, right edge at [right]. */
function drawAccidental(g, right, y, sp, alter) {
  const thin = sp * 0.13, thick = sp * 0.26;
  const stroke = (d, w) => svg('path', { d, 'stroke-width': w, class: 'accid' }, g);
  if (alter > 0) {
    const x1 = right - sp * 0.85, x2 = right - sp * 0.3;
    stroke(`M${x1} ${y - sp * 1.2} V${y + sp * 1.4} M${x2} ${y - sp * 1.4} V${y + sp * 1.2}`, thin);
    stroke(`M${x1 - sp * 0.28} ${y - sp * 0.3} L${x2 + sp * 0.28} ${y - sp * 0.6} M${x1 - sp * 0.28} ${y + sp * 0.6} L${x2 + sp * 0.28} ${y + sp * 0.3}`, thick);
  } else if (alter < 0) {
    const x = right - sp * 0.8;
    stroke(`M${x} ${y - sp * 2.1} V${y + sp * 0.55}`, thin);
    stroke(`M${x} ${y + sp * 0.5} C${x + sp * 0.35} ${y + sp * 0.25} ${x + sp * 0.95} ${y - sp * 0.15} ${x + sp * 0.7} ${y - sp * 0.5}`
      + ` C${x + sp * 0.5} ${y - sp * 0.8} ${x + sp * 0.1} ${y - sp * 0.55} ${x} ${y - sp * 0.3}`, thin * 1.4);
  } else {
    const x1 = right - sp * 0.75, x2 = right - sp * 0.2;
    stroke(`M${x1} ${y - sp * 1.5} V${y + sp * 0.55} M${x2} ${y - sp * 0.55} V${y + sp * 1.5}`, thin);
    stroke(`M${x1} ${y - sp * 0.3} L${x2} ${y - sp * 0.5} M${x1} ${y + sp * 0.5} L${x2} ${y + sp * 0.3}`, thick);
  }
}

function updatePractice(data) {
  const now = Date.now();
  if (data.run !== practiceRun) {
    practiceRun = data.run;
    for (const id of okIds.keys()) el(id)?.classList.remove('pl-ok');
    okIds = new Map(); changedAt = new Map(); markState = new Map(); hint = null;
  }
  // A written note met again at a later timeline index: a repeat began, the first pass is no longer "played".
  const seen = (id, n) => {
    const prev = okIds.get(id);
    if (prev == null || n == null || n <= prev) return;
    for (const [k, v] of [...okIds]) if (v < n) { el(k)?.classList.remove('pl-ok'); okIds.delete(k); }
  };
  for (const t of data.targets || []) seen(t.id, t.n);
  let latest = null;
  for (const m of data.marks || []) {
    const key = JSON.stringify(m);
    if (markState.get(m.seq) !== key) {
      const fresh = !markState.has(m.seq);
      markState.set(m.seq, key);
      changedAt.set(m.seq, now);
      if (fresh || m.q >= 0) latest = m;
    }
    if (m.id) seen(m.id, m.n);
    if (m.ok && m.id) okIds.set(m.id, m.n);
  }
  practice = data;
  if (latest) {
    if (!latest.ok && latest.id) {
      const at = geom(latest.id, latest.ap);
      if (at) hint = { kind: 'bad', id: latest.id, until: now + HINT_MS, text: wrongText(at.name, latest.ap, latest.pitch, data.reading) };
    } else if (latest.ok && latest.q < 0) {
      if (hint?.kind === 'bad') hint = null; // put right: the "wrong key" bubble has done its job
    } else if (latest.ok && latest.id) {
      const at = geom(latest.id, latest.ap);
      if (at && shortHold(at, latest.q)) {
        hint = { kind: 'warn', id: latest.id, until: now + HINT_MS,
          text: `Giữ đủ ${valueName(at.quarters)} · bạn giữ ${valueFor(latest.q)[3]}` };
      }
    }
  }
  drawPractice();
}

/** What to tell about a wrong key: a wrong octave of the right note reads differently from a wrong note. */
function wrongText(name, wanted, played, reading) {
  const diff = wanted - played;
  if (diff !== 0 && diff % 12 === 0) {
    const n = Math.abs(diff / 12);
    if (reading) return `Đúng tên nốt, sai quãng tám · đàn ${diff > 0 ? 'cao' : 'thấp'} hơn ${n} quãng tám`;
    return `Đúng nốt ${name}, sai quãng tám · đàn ${diff > 0 ? 'cao' : 'thấp'} hơn ${n} quãng tám`;
  }
  // Note reading: the staff is the answer, so only say which way to go.
  if (reading) return `Chưa đúng · bạn đánh ${spell(played).name}, nốt cần đàn ${diff > 0 ? 'cao' : 'thấp'} hơn`;
  return `Cần ${name} · bạn đánh ${spell(played).name} (${diff > 0 ? 'thấp' : 'cao'} quá)`;
}

/** A written note of a quarter or longer released clearly early. */
function shortHold(at, held) {
  return at.quarters != null && at.quarters >= 1 && held < at.quarters * 0.7 && valueFor(held)[0] < at.quarters;
}

function drawPractice() {
  for (const g of pagesEl.querySelectorAll('g.pl-fx')) g.remove();
  for (const id of targetIds) el(id)?.classList.remove('pl-target');
  targetIds = [];
  if (!practice) { placeHint(); return; }
  const now = Date.now();
  for (const id of okIds.keys()) el(id)?.classList.add('pl-ok');
  // A frame around the notes to play next, one per staff and chord.
  const frames = new Map();
  for (const t of practice.targets || []) {
    const at = geom(t.id, t.pitch);
    if (!at) continue;
    el(t.id).classList.add('pl-target');
    targetIds.push(t.id);
    const key = at.staff.id + ':' + Math.round(at.x / at.sp);
    const f = frames.get(key);
    if (f) { f.y0 = Math.min(f.y0, at.y); f.y1 = Math.max(f.y1, at.y); }
    else frames.set(key, { at, y0: at.y, y1: at.y });
  }
  for (const { at, y0, y1 } of frames.values()) {
    const sp = at.sp, pad = sp * 0.95;
    svg('rect', { x: at.x - sp * 0.45, y: y0 - pad, width: sp * 2.1, height: y1 - y0 + 2 * pad, rx: sp * 0.9,
      'stroke-width': sp * 0.2, class: 'pl-ring' + (practice.waiting ? ' wait' : '') }, fxLayer(at.layer));
  }
  // Wrong keys beside the note they stand for; early releases beside the note held too short.
  // Marks of one chord share a column: count per staff and x, not per note.
  const besideCount = new Map();
  const column = at => at.staff.id + ':' + Math.round(at.x / at.sp);
  for (const m of practice.marks || []) {
    if (!m.id) continue;
    const age = now - (changedAt.get(m.seq) || now);
    const held = m.q < 0;
    if (m.ok) {
      if (held) continue;
      const at = geom(m.id, m.ap);
      if (!at || !shortHold(at, m.q) || age > WRONG_SHOW_MS + 800) continue;
      const k = besideCount.get(column(at)) || 0; besideCount.set(column(at), k + 1);
      drawGhost(at, at.x + at.sp * (3.0 + 3.3 * k), at.step, valueFor(m.q), null, 'giữ ngắn', 'warn', WRONG_SHOW_MS - age);
      continue;
    }
    if (!held && age > WRONG_SHOW_MS + 800) continue;
    const at = geom(m.id, m.ap);
    if (!at) continue;
    const played = spell(m.pitch);
    const accid = played.alter !== (keyAlter[played.letter] || 0) ? played.alter : null;
    const k = besideCount.get(column(at)) || 0; besideCount.set(column(at), k + 1);
    drawGhost(at, at.x + at.sp * (3.0 + 3.3 * k) + (accid ? at.sp * 0.9 : 0), played.step,
      held ? null : valueFor(m.q), accid, played.name, 'bad', held ? null : WRONG_SHOW_MS - age);
  }
  if (hint && (hint.kind === 'wait' || now > hint.until)) hint = null;
  if (!hint) {
    const first = (practice.targets || [])[0];
    if (practice.waiting && first && !practice.reading) {
      // Right hand (upper staff) first, each hand from low to high.
      const hands = [[], []];
      for (const t of practice.targets) {
        const at = geom(t.id, t.pitch);
        if (!at) continue;
        const staves = [...at.staff.parentElement.children].filter(c => c.classList?.contains('staff'));
        const lower = staves.length > 1 && staves[staves.length - 1] === at.staff;
        hands[lower ? 1 : 0].push({ step: at.step, text: at.name + (t.finger ? ` (ngón ${t.finger})` : '') });
      }
      const list = h => h.sort((a, b) => a.step - b.step).map(e => e.text).join(', ');
      const parts = hands[0].length && hands[1].length
        ? ['Tay phải: ' + list(hands[0]), 'Tay trái: ' + list(hands[1])]
        : hands[0].length || hands[1].length ? ['Đàn ' + list(hands[0].length ? hands[0] : hands[1])] : [];
      if (parts.length) hint = { kind: 'wait', id: first.id, until: Infinity, text: parts.join('\n') };
    }
  }
  placeHint();
  clearTimeout(hintTimer);
  if (hint && hint.until !== Infinity) hintTimer = setTimeout(drawPractice, Math.max(50, hint.until - now + 20));
}

function placeHint() {
  const n = hint ? el(hint.id) : null;
  if (!hint || !n) { hintEl.hidden = true; return; }
  const staff = n.closest('g.staff');
  const sheet = hintEl.parentElement.getBoundingClientRect();
  const nb = n.getBoundingClientRect();
  // Keep clear of the whole system (fingerings, ledger notes) and of the drawn keys: the bubble
  // goes above the system for the upper staff when there is room, otherwise below it.
  const system = n.closest('g.system') || staff || n;
  let top0 = system.getBoundingClientRect().top, bottom0 = system.getBoundingClientRect().bottom;
  for (const fx of document.querySelectorAll('.pl-fx > *')) {
    const r = fx.getBoundingClientRect();
    if (r.bottom < top0 - 40 || r.top > bottom0 + 40) continue;
    top0 = Math.min(top0, r.top); bottom0 = Math.max(bottom0, r.bottom);
  }
  const staves = staff?.parentElement ? [...staff.parentElement.children].filter(c => c.classList?.contains('staff')) : [];
  const lower = staves.length > 1 && staves[staves.length - 1] === staff;
  hintEl.textContent = hint.text;
  hintEl.hidden = false;
  hintEl.className = 'hint ' + hint.kind;
  const w = hintEl.offsetWidth, h = hintEl.offsetHeight;
  const above = top0 - sheet.top - h - 10;
  const below = lower || above < 0;
  if (below) hintEl.classList.add('below');
  const cx = nb.left + nb.width / 2 - sheet.left;
  const left = Math.max(8, Math.min(sheet.width - w - 8, cx - w / 2));
  hintEl.style.left = left + 'px';
  hintEl.style.top = Math.max(0, below ? bottom0 - sheet.top + 12 : above) + 'px';
  hintEl.style.setProperty('--arrow', Math.max(12, Math.min(w - 12, cx - left)) + 'px');
}

(async () => {
  try {
    const started = performance.now();
    const module = await createVerovioModule();
    toolkit = new VerovioToolkit(module);
    status('');
    bridge.onReady(JSON.stringify({ version: toolkit.getVersion(), ms: Math.round(performance.now() - started) }));
  } catch (e) {
    status('Không khởi động được Verovio: ' + (e?.message || e), true);
    bridge.onError(String(e?.stack || e));
  }
})();
