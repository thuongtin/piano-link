const fs = require('node:fs');
const crypto = require('node:crypto');
for (const name of ['PlaybackController', 'BleMidiCodec']) {
  const path = `app/src/main/java/com/alittlewin/pianolink/${name}.java`;
  console.log(`${name} SHA256=${crypto.createHash('sha256').update(fs.readFileSync(path)).digest('hex')}`);
}
