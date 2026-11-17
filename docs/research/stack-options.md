# Notation stack cho Piano Link

Ngày kiểm chứng: 2026-11-14. Nghiên cứu đã dừng theo yêu cầu chuyển handoff cho Claude Code. Không sửa app, không chạy ADB và không thao tác FP-30.

## Kết luận triển khai

Chọn **Android-native host + Verovio 6.4.1 trong WebView offline** cho đường MusicXML/MEI có grand staff và highlight đồng bộ. Giữ nguyên Java BLE transport/player đã được root xác minh trên đàn và khả năng dùng chung kết nối Roland. Không giao quyền Bluetooth hoặc playback cho JavaScript; không thay player bằng Web Audio.

Đây là lựa chọn kỹ thuật dựa trên API và probe Node/WASM, **chưa phải nghiệm thu Android WebView hoặc đồng bộ FP-30**. OSMD là phương án renderer BSD nếu ưu tiên giấy phép permissive; cần làm nhiều mapping/scheduling hơn. alphaTab đáng cân nhắc nhưng chưa kiểm đủ chất lượng piano engraving và external-player integration để đổi stack.

## Phiên bản và nguồn sơ cấp đã đọc

| Thành phần | Snapshot hiện tại | Bằng chứng |
| --- | --- | --- |
| Verovio | npm 6.4.1, LGPL-3.0-only; GitHub release 2026-11-03 | [release](https://github.com/rism-digital/verovio/releases/tag/version-6.4.1), [npm metadata](https://registry.npmjs.org/verovio/latest), [package đã inspect](https://registry.npmjs.org/verovio/-/verovio-6.4.1.tgz), [license](https://github.com/rism-digital/verovio/blob/version-6.4.1/COPYING.LESSER) |
| OpenSheetMusicDisplay | npm 2.3.1, BSD-3-Clause; release 2026-11-12 | [release](https://github.com/opensheetmusicdisplay/opensheetmusicdisplay/releases/tag/2.3.1), [metadata](https://registry.npmjs.org/opensheetmusicdisplay/latest), [package đã inspect](https://registry.npmjs.org/opensheetmusicdisplay/-/opensheetmusicdisplay-2.3.1.tgz) |
| alphaTab | npm 1.9.0, MPL-2.0; release 2026-10-31 | [release](https://github.com/CoderLine/alphaTab/releases/tag/v1.9.0), [metadata](https://registry.npmjs.org/@coderline/alphatab/latest), [package đã inspect](https://registry.npmjs.org/@coderline/alphatab/-/alphatab-1.9.0.tgz) |
| Room | stable 2.8.5 trên trang release, cập nhật 2026-09-09 | [AndroidX Room release](https://developer.android.com/jetpack/androidx/releases/room) |
| Compose | trang BOM liệt kê 2026.09.00 đầu tiên tại thời điểm kiểm | [BOM mapping](https://developer.android.com/develop/ui/compose/bom/bom-mapping) |

Không coi tên version trên tài liệu installation là chắc chắn đồng nhất với package mới nhất. Cụ thể [alphaTab Android installation](https://alphatab.net/docs/getting-started/installation-android) vẫn có ví dụ `net.alphatab:alphaTab:1.6.1`, trong khi footer/site khác nhắc 1.9.0. Chưa xác minh Maven coordinates/casing/version Android hiện hành; không copy dependency 1.9.0 vào Gradle từ suy đoán.

## So sánh theo yêu cầu sản phẩm

### Verovio

Đã inspect `dist/types/verovio-toolkit.d.ts`, wrapper `dist/verovio.mjs`, WASM module `dist/verovio-module.mjs` trong đúng tarball 6.4.1:

- `loadData(string)` nhận score; `loadZipDataBuffer(ArrayBuffer)` và `loadZipDataBase64(string)` là đường compressed MusicXML.
- `renderToSVG(pageNo)` render từng trang; `renderToMIDI()` trả SMF base64. Hai output sinh từ cùng score/options, không ghép MIDI của edition khác.
- `renderToTimemap({includeMeasures:true})` trả mốc `tstamp` milliseconds, `qstamp`, `on`, `off`, tempo và measure.
- `getElementsAtTime(milliseconds)` trả note IDs/page; `getMIDIValuesForElement(id)` trả pitch/time/duration. Type docs yêu cầu gọi `renderToMIDI()` trước `getMIDIValuesForElement`.
- `getNotatedIdForElement(id)` giải expanded repeat ID về ID gốc để tìm SVG. `renderToExpansionMap()` và `getTimesForElement(id)` phục vụ đối chiếu repeat; không strip suffix bằng regex và không dùng một onset duy nhất cho mọi lần lặp.
- `getElementAttr(noteId)` chỉ trả thuộc tính note trong probe, không chứa staff. Dùng `getMEI()` rồi duyệt XML `note` tới ancestor `staff@n`/`layer@n` để tạo mapping. Trong cross-staff notation cần xét staff override và voice/hand assignment; staff hiển thị không mặc nhiên là tay chơi.
- LGPL khác BSD/MIT: giữ license/notice và chuẩn bị phân phối source/build tương ứng theo license; kiểm nghĩa vụ đóng gói/khả năng thay thế module trước release. Đóng gói JS riêng khỏi Java native host là boundary kiến trúc hữu ích, không tự chứng minh tuân thủ.

Nguồn authored docs: [npm README và example imports](https://github.com/rism-digital/verovio/tree/version-6.4.1/bindings/javascript), [MIDI/highlight tutorial đã đọc](https://www.verovio.org/tutorials/06_playing_midi/03_midi_highlighting.html), [implementation toolkit](https://github.com/rism-digital/verovio/blob/version-6.4.1/src/toolkit.cpp).

### OpenSheetMusicDisplay

API 2.3.1 đã inspect trong package:

- `OpenSheetMusicDisplay.load()`/`render()` cho MusicXML; renderer không thay thế player BLE.
- `Cursor.reset()/next()/show()`, `NotesUnderCursor()`, `VoicesUnderCursor()` và `GNotesUnderCursor()` có thật.
- `MusicPartManagerIterator` có `CurrentEnrolledTimestamp`, `CurrentSourceTimestamp`, `moveToNext()`, đồng thời có xử lý repetitions/endings/D.C./D.S. Không kết luận OSMD bỏ qua repeats.
- Nhưng API đã đọc chưa có equivalent trực tiếp được xác minh cho cả `renderToMIDI()` và `getElementsAtTime(ms)`. Phải tự xây tempo/repeat-aware timeline từ iterator hoặc dùng engine MIDI khác rồi chứng minh khớp. Không đồng bộ bằng `cursor.next()` theo interval cố định.
- BSD-3-Clause là lợi thế đóng gói. MEI input, MIDI-only transcription và export MIDI không được xác minh ở scope này; không coi đó là capability sẵn có.

Nguồn: [repository/release](https://github.com/opensheetmusicdisplay/opensheetmusicdisplay/tree/2.3.1), tarball pin bên trên, đặc biệt `build/dist/src/OpenSheetMusicDisplay/Cursor.d.ts` và `build/dist/src/MusicalScore/MusicParts/MusicPartManagerIterator.d.ts`.

### alphaTab

- Package 1.9.0 có `MidiFileGenerator.generate()`, `MidiFile.toBinary(): Uint8Array`, `MidiTickLookup.findBeat(...)`, lookup bar/beat và pitch/model data. `MidiFile.tickShift` tồn tại để xử lý grace beats đầu bài; không giả định notation tick 0 luôn trùng MIDI tick 0.
- [tickCache docs](https://alphatab.net/docs/reference/api/tickcache), [playerPositionChanged docs](https://alphatab.net/docs/reference/api/playerpositionchanged) và type declarations cho thấy API theo dõi tick/playback. Điều này không chứng minh đã nối đúng với player Java hiện tại.
- Có Android Kotlin/`AlphaTabView` theo installation docs, không chỉ JavaScript. Native path còn cần spike độc lập để xác minh artifact/version và ảnh hưởng kiến trúc.
- [Attribution docs](https://alphatab.net/docs/attribution) mô tả attribution được render. MPL-2.0 và attribution cần đọc riêng; không khẳng định npm license cho phép xóa attribution theo suy đoán.
- Chưa chạy piano grand-staff fixture, repeat fixture, MusicXML import roundtrip hoặc external-clock highlight bằng alphaTab. Chưa chứng minh lợi hơn Verovio cho classical piano; chưa xác minh MEI input.

## Probe thực tế đã chạy, không phải mock

Dùng đúng hai file JS trong npm Verovio 6.4.1 tarball, instantiate WASM bằng Node. Source/module chạy trong RAM qua Python -> Node subprocess, không ghi app hoặc thư viện vào workspace. Thay `import.meta.url` chỉ để module chạy trong môi trường probe ảo; không sửa thuật toán engine.

Fixture MEI có hai staff brace, bass/treble clef, hai half notes mỗi staff, tempo 120, một repeat cuối ô nhịp. Cả RH `r1` và LH `l1` cùng MIDI pitch 60 để kiểm phân biệt theo identity/staff thay vì threshold.

Kết quả literal quan trọng:

```text
EXIT 0
VERSION 6.4.1-fbe8f46
LOAD 1
SVG true STAFF_COUNT 2
MIDI_HEADER 4d54686400000006000100030078
AT 500 {"chords":[],"measure":"f1lnqxhi","notes":["r1","l1"],"page":1,"rests":[]}
AT 2500 {"chords":[],"measure":"f1lnqxhi-rend2","notes":["r1-rend2","l1-rend2"],"page":1,"rests":[]}
VALUES {"duration":1000,"pitch":60,"time":0} {"duration":1000,"pitch":60,"time":0}
```

Random measure ID chỉ thuộc lần chạy này. Timemap có onset 0/1000/2000/3000 ms và final off 4000 ms; lần lặp mang `-rend2`. Expansion map liên kết từng expanded ID với original. Không dùng 60 làm ranh giới RH/LH.

Module `verovio-module.mjs` đã kiểm có 7.041.493 bytes, wrapper 25.813 bytes; không thấy tên file `.wasm` ngoài và module chạy được không cần tải WASM phụ trong probe Node. Đây không phải số APK compressed hoặc tổng assets/font footprint. Android offline cold-start và packaging thực tế vẫn cần đo.

## Tích hợp tối thiểu có thể chạy

Đặt hai file npm pin vào assets/notation/vendor với nguyên license. Dùng [WebViewAssetLoader](https://developer.android.com/develop/ui/views/layout/webapps/load-local-content) để mở `https://appassets.androidplatform.net/assets/notation/index.html`, không dùng CDN hoặc `file://` cho app. Bản WebView bridge production cần origin allowlist và không cho arbitrary remote navigation; chưa implement/kiểm bridge ở task này.

HTML tối thiểu bên dưới chạy được khi serve cùng hai file module đã pin. Không phát audio; `prepareScore` trả MIDI để native host parse bằng parser hiện có. Gọi `showAt(positionMs)` bằng position của **native scheduler**, không dùng một timer playback riêng trong WebView. Đối với tempo multiplier, truyền score-time đã quy đổi hoặc regenerate mọi artifact cùng tempo; không chỉ thay tốc độ cursor.

```html
<!doctype html>
<meta charset="utf-8">
<div id="score"></div>
<script type="module">
import createVerovioModule from './vendor/verovio-module.mjs';
import { VerovioToolkit } from './vendor/verovio.mjs';
const toolkit = new VerovioToolkit(await createVerovioModule());
const host = document.querySelector('#score');
let currentPage = 0;
let highlighted = [];
let generation = 0;
function drawPage(page) {
  if (page < 1 || page === currentPage) return;
  host.innerHTML = toolkit.renderToSVG(page);
  currentPage = page;
}
globalThis.prepareScore = (xml) => {
  const token = ++generation;
  if (!toolkit.loadData(xml)) throw new Error('Score import failed');
  currentPage = 0;
  drawPage(1);
  const midiBase64 = toolkit.renderToMIDI();
  const timemap = toolkit.renderToTimemap({ includeMeasures: true });
  return { generation: token, midiBase64, timemap, mei: toolkit.getMEI() };
};
globalThis.showAt = (positionMs, token = generation) => {
  if (token !== generation) return;
  const active = toolkit.getElementsAtTime(positionMs);
  // Expanded repeat IDs do not necessarily exist in the rendered SVG.
  const ids = active.notes.map(id => toolkit.getNotatedIdForElement(id));
  for (const id of highlighted) {
    host.querySelector(`[id="${CSS.escape(id)}"]`)?.classList.remove('playing');
  }
  const first = ids[0];
  const page = first ? toolkit.getPageWithElement(first) : active.page;
  drawPage(page);
  for (const id of ids) {
    host.querySelector(`[id="${CSS.escape(id)}"]`)?.classList.add('playing');
  }
  highlighted = ids;
};
const fixture = `<mei xmlns="http://www.music-encoding.org/ns/mei" meiversion="5.0"><meiHead/><music><body><mdiv><score><scoreDef meter.count="4" meter.unit="4" midi.bpm="120"><staffGrp symbol="brace" bar.thru="true"><staffDef n="1" lines="5" clef.shape="G" clef.line="2"/><staffDef n="2" lines="5" clef.shape="F" clef.line="4"/></staffGrp></scoreDef><section><measure n="1" right="rptend"><staff n="1"><layer n="1"><note xml:id="r1" pname="c" oct="4" dur="2"/><note xml:id="r2" pname="e" oct="4" dur="2"/></layer></staff><staff n="2"><layer n="1"><note xml:id="l1" pname="c" oct="4" dur="2"/><note xml:id="l2" pname="c" oct="3" dur="2"/></layer></staff></measure></section></score></mdiv></body></music></mei>`;
globalThis.fixtureResult = prepareScore(fixture);
showAt(2500);
console.log('notation-ready', fixtureResult.timemap.length);
</script>
<style>
.playing, .playing * { fill: #ea580c !important; stroke: #ea580c !important; }
svg { max-width: 100%; height: auto; }
</style>
```

Snippet đã kiểm JavaScript syntax bằng `node --check --input-type=module`, không kiểm browser DOM/WebView trong task này. Probe engine phía trên chạy trực tiếp WASM với cùng fixture.

Giới hạn snippet: chưa gán màu RH/LH, chưa có file picker/native bridge, chưa xử lý stop/seek cleanup UI đầy đủ; layout cố định mặc định. Đây là adapter spike, không phải app hoàn chỉnh. Native callback phải clear highlight khi stop/error/load mới, giữ generation token và cập nhật khoảng 30 Hz từ clock player monotonic.

## Kiến trúc tối thiểu và dữ liệu thư viện

1. Native host quản lý browse/filter/search/download, permissions, Bluetooth, playback state và offline storage. Có thể giữ Java Activity hiện tại ở bước đầu. Nếu làm Compose, thêm Kotlin shell/ViewModel và `AndroidView` cho WebView; không rewrite transport chỉ để đổi UI.
2. Room lưu Work, Edition/Arrangement, Asset, DownloadState, UserHandMapping. Tách work khỏi edition: cùng tác phẩm có nhiều bản phối, staff assignment, tempo và source khác nhau. Room hỗ trợ Java annotationProcessor hoặc Kotlin KSP theo release docs; chưa thêm Gradle hay kiểm compatibility.
3. Asset gồm source URL/provider ID, license/attribution, content SHA-256, format, local path, download status. Không lưu binary MIDI/SVG lớn vào Room. Ghi tải file qua staging rồi atomic finalize; chỉ cập nhật ready sau checksum và parser pass.
4. Edition chọn canonical score MusicXML/MEI; tạo `scoreHash + rendererVersion + renderOptions` cache key cho MIDI/timemap/SVG/hand mapping. Một bundle/generation nhất quán; không ghép score A với MIDI B chỉ vì cùng tên tác phẩm.
5. Renderer không mở mạng cộng đồng. Native catalog adapter kiểm và tải assets, rồi chuyển local content đã giới hạn kích thước qua bridge. Xem XML/SVG tải về là dữ liệu không tin cậy; giới hạn tài nguyên, xử lý external references và navigation trước khi ship.
6. MIDI-only import vẫn được phát bằng parser/player hiện có. UI phải ghi rõ chưa có bản nhạc chuẩn khi thiếu score. MIDI không chứa đầy đủ spelling/enharmonic, clef, beams, voice/staff, phrasing, fingering hoặc hand intent. Staff/tay phải dựa dữ liệu edition/voice và cho user override, không chia pitch <60/>=60. Nếu cần transcription MIDI->score, coi đó là tính năng riêng có provenance và đánh giá chất lượng; không gọi skeleton nốt là sheet hoàn chỉnh.
7. Chọn/mute tay cần mapping event occurrence -> note ID -> hand, kể cả repeat/tie/unison. `getMIDIValuesForElement` không trả hand/channel. Hai note cùng pitch/time khác staff là collision thật; không join bằng `(pitch,time)` rồi nhận là exact. Trước mắt có thể highlight hai tay từ score mà vẫn phát cả bài; hand-isolated playback chưa được chứng minh và không được quảng cáo là đã có.

## Acceptance bắt buộc trước nghiệm thu

- Browse/filter/community library tải bài thực, metadata attribution/license đầy đủ, tải lại/cancel/error/offline list và mở asset sau restart. Chưa có provider nào được xác minh ở scope nghiên cứu này.
- Một MusicXML piano grand staff thực và MEI fixture ở trên: SVG hiển thị đúng hai staff, MIDI qua native parser, playback FP-30 bằng transport cũ, highlight theo cùng clock. Kiểm âm thanh/nhả nốt trên đàn là boundary riêng với probe Node.
- Repeat đơn, first/second ending, D.C./D.S., pickup, ties qua barline, tempo changes, triplets, grace notes, rests, cross-staff và RH/LH crossover. Đánh dấu unsupported cụ thể nếu fixture không khớp, không đoán từ API.
- Hai tay cùng pitch/time và repeat occurrence phải map không nhầm. Nếu chưa event-level provenance thì chỉ cho highlight hand, không bật hand mute.
- Seek/pause/resume/stop/background/rotation/reconnect giữ generation, không treo nốt, không disconnect/reset Roland app. Đảm bảo không có browser audio tự phát song song FP-30.
- Airplane mode sau khi cài và tải bài: render lạnh hoàn toàn offline, không request CDN; đo cold start, render thời gian và memory với score piano dài.
- Giấy phép engine và từng score/MIDI edition được rà trước phát hành. Public-domain composition không tự làm mọi recording/engraving/arrangement trở thành public-domain asset.

## Gaps bàn giao cho Claude Code

Chưa nghiên cứu/đối chiếu nguồn community/catalog và quyền download/API, chưa chọn provider hoặc schema search/filter cụ thể. Chưa có Android WebView spike, packaged APK, Compose/Room build, measured memory/performance, hoặc live score-highlight FP-30. Chưa chứng minh event-to-note exact provenance cho hand mute, ornaments/articulations hoặc repeat phức tạp. Giữ các điểm này làm acceptance thực, không đánh dấu xong từ research.
