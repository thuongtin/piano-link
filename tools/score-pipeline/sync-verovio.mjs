// Copies the Verovio browser build (Humdrum-enabled WASM module + ESM toolkit)
// into the app's WebView assets. Files are renamed to .js so the WebView's asset
// loader serves them as JavaScript modules.
import fs from 'node:fs';
import path from 'node:path';
import crypto from 'node:crypto';
import { fileURLToPath } from 'node:url';

const here = path.dirname(fileURLToPath(import.meta.url));
const dist = path.join(here, 'node_modules/verovio/dist');
const pkg = JSON.parse(fs.readFileSync(path.join(here, 'node_modules/verovio/package.json'), 'utf8'));
const out = path.resolve(here, '../../app/src/main/assets/web/verovio');
fs.mkdirSync(out, { recursive: true });
const files = { 'verovio-module-hum.mjs': 'verovio-module-hum.js', 'verovio.mjs': 'verovio.js' };
const manifest = { package: 'verovio', version: pkg.version, license: pkg.license, homepage: 'https://www.verovio.org', files: {} };
for (const [from, to] of Object.entries(files)) {
  const bytes = fs.readFileSync(path.join(dist, from));
  fs.writeFileSync(path.join(out, to), bytes);
  manifest.files[to] = { from: `dist/${from}`, bytes: bytes.length, sha256: crypto.createHash('sha256').update(bytes).digest('hex') };
}
const license = ['LICENSE', 'COPYING', 'COPYING.LESSER'].map(f => path.join(here, 'node_modules/verovio', f)).find(f => fs.existsSync(f));
if (license) fs.copyFileSync(license, path.join(out, 'LICENSE.txt'));
fs.writeFileSync(path.join(out, 'manifest.json'), JSON.stringify(manifest, null, 1) + '\n');
console.log(`verovio ${pkg.version} -> ${path.relative(process.cwd(), out)} license=${license ? path.basename(license) : 'missing'}`);
