import fs from 'node:fs';
import assert from 'node:assert/strict';
import createModule from 'verovio/wasm';
import { VerovioToolkit } from 'verovio/esm';

const root = new URL('.', import.meta.url);
const toolkit = new VerovioToolkit(await createModule());
assert.ok(toolkit.loadData(fs.readFileSync(new URL('fixture.mei', root), 'utf8')));
const svg = toolkit.renderToSVG(1);
assert.ok(svg.includes('<svg'));
const midi = Buffer.from(toolkit.renderToMIDI(), 'base64');
assert.equal(midi.subarray(0, 4).toString(), 'MThd');
const first = toolkit.getElementsAtTime(500);
const repeat = toolkit.getElementsAtTime(2500);
assert.deepEqual(first.notes.sort(), ['l1', 'r1']);
assert.deepEqual(repeat.notes.map(id => toolkit.getNotatedIdForElement(id)).sort(), ['l1', 'r1']);
assert.equal(toolkit.getMIDIValuesForElement('r1').pitch, 60);
assert.equal(toolkit.getMIDIValuesForElement('l1').pitch, 60);
const timemap = toolkit.renderToTimemap({ includeMeasures: true });
const output = new URL('evidence/', root);
fs.mkdirSync(output, { recursive: true });
fs.writeFileSync(new URL('grand-staff.svg', output), svg);
fs.writeFileSync(new URL('fixture.mid', output), midi);
fs.writeFileSync(new URL('timemap.json', output), JSON.stringify(timemap, null, 2) + '\n');
fs.writeFileSync(new URL('probe.json', output), JSON.stringify({
  version: toolkit.getVersion(), first, repeat,
  normalizedRepeatIds: repeat.notes.map(id => toolkit.getNotatedIdForElement(id)),
  source: 'synthetic two-staff MEI fixture; not downloaded catalog music',
  androidWebViewVerified: false,
  handMuteVerified: false,
}, null, 2) + '\n');
console.log('PASS Verovio WASM: SVG, MIDI, repeated note IDs, same-pitch two-staff identity');
