const fs = require('node:fs');
const crypto = require('node:crypto');
const assert = require('node:assert/strict');
const demo = fs.readFileSync('demo/demo.mid');
assert.deepEqual(demo, fs.readFileSync('app/src/main/assets/demo.mid'));
const hash = crypto.createHash('sha256').update(demo).digest('hex');
assert.equal(hash, 'f2027449c15d268d3aaea92f0dbb29dc26808fc66d3ca15b1c85a57e579b3a3d');
console.log(`PASS demo assets: ${demo.length} bytes SHA256=${hash}`);
