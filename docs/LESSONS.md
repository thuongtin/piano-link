# Lessons learned

Ghi lại các lỗi đã gặp để lần sau không lặp lại.

## Verovio (npm `verovio` 6.4.1, Node 26)

- **Toolkit phải `destroy()` sau mỗi file.** Tạo `new VerovioToolkit(module)` liên tục mà không giải phóng làm WASM heap rò rỉ. Sau khoảng 60 file, build crash với `TypeError: Cannot read properties of undefined (reading 'sounding')`. Fix: `try { ... } finally { tk.destroy(); }` trong `build-corpus.mjs`.
- **Log buffer bị reset ở mỗi lệnh toolkit.** `enableLogToBuffer(1, module)` chỉ giữ log của lần gọi gần nhất, nên phải đọc `getLog()` ngay sau `renderToMIDI` và ngay sau `renderToTimemap`, nếu không cảnh báo (ví dụ FTrem, tie mồ côi) bị mất.
- Cần bật log buffer cho cả hai module (Humdrum và MEI) nếu dùng cả hai.
- Trailer `!!!YEM` nằm sau body: parser header không được `break` khi gặp dòng data đầu tiên, dùng cờ `inBody`.
- **Barline trong header Humdrum.** Joplin có file đặt `=1-` trước `*k[f#]`. Parser cũ coi barline là hết header nên 8 bài (cascades, chrysanthemum, countryclub, heliotrope, nonpareil, palmleaf, pineapple, roseleaf) mất giọng. Chỉ dòng data mới kết thúc header; barline thì bỏ qua.
- **Ngày sinh/mất theo số thứ tự tác giả.** `CDT1` đi với `COM1`, không phải với `COM` không đánh số. Sonata16 của Mozart-ausgabe có `COM` (Müller), `COA` (Mozart), `CDT1` là ngày của Mozart, `CDT2` của Müller. Quy tắc: có `COM` thì dùng `CDT`, có `COM1` thì dùng `CDT1`, nếu không thì để trống.
- Timemap không có `qstamp` trên measure nếu không tự lấy từ entry; `buildVariant` cần `measures[].q`.

## Đo độ trễ playback (virtual clock)

- Outlier 299 ms ở `scarlatti-l154k235` **không phải lỗi player** mà là lỗi cách đo: test cũ ghép message đã gửi với event đã lên lịch theo thứ tự và bỏ qua khi không khớp, nên một lần lệch làm sai toàn bộ phần còn lại.
- Cách đúng: chỉ đo Note On, ghép chính xác theo từng pitch (mỗi Note On lên lịch được gửi đúng một lần, theo thứ tự cho từng pitch). Kết quả sau khi sửa: 398,273 Note On của 179 bản, worst 48 ms (Joplin ragtime dày hợp âm), late>20ms = 85,243.
- Với BLE payload 20 byte (MTU mặc định), gom nhiều message vào một packet giảm late>20ms từ 357,684 xuống ~85k. Packet nhiều message trên FP-30 thật **chưa được nghiệm thu trên thiết bị**.

## Test runner

- `node --test test/` với đường dẫn thư mục fail `MODULE_NOT_FOUND`; truyền file cụ thể `node --test test/lib.test.mjs`.

## Android build

- **Compose BOM 2026.09.00 (Compose 1.12.x) đòi AGP 9.1+ và compileSdk 37.** `checkDebugAarMetadata` báo 18 lỗi trên AGP 8.13.2/compileSdk 36. Đọc `aar-metadata.properties` trong AAR (`minCompileSdk`, `minAndroidGradlePluginVersion`) trước khi nâng BOM. BOM 2026.06.01 (Compose 1.11.4) chỉ cần compileSdk 35, AGP 8.6.
- Plugin marker `org.jetbrains.kotlin.android` 2.3.21 chưa có trong cache nên build `--offline` lần đầu fail; cần build có mạng một lần. Build phải đặt `ANDROID_HOME=$HOME/Library/Android/sdk` (không có `local.properties`).

## Sheet highlight (score.css)

- Selector tô màu tay `body.tint g.note.rh` có specificity cao hơn `g.note.on.rh`, nên khi bật tô màu thì nốt đang phát giữ nguyên màu nhạt. Phát hiện bằng `getComputedStyle(n).fill` trên trình duyệt headless, không phải bằng mắt. Rule highlight phải viết `body.tint g.note.on.rh` (và bản không tint) để luôn thắng.
- Thử `score.html` ngoài máy: `python3 -I -m http.server` trong `app/src/main/assets`, gọi `PL.load(id, '/library/scores/<id>.krn', hands)` rồi `PL.setActive`. Nhớ cache-bust CSS khi sửa.

## Thiết bị và kiểm thử trên Pixel

- Wireless debugging đổi port mỗi lần bật lại và mDNS từ Mac không thấy (mạng Tailscale 100.x). Tìm port bằng quét TCP 1024-65535 trên IP của Pixel (script asyncio, ~800 kết nối song song, timeout 1,5 s); port mở duy nhất là port ADB. Không cần pair lại nếu máy Mac đã được tin cậy.
- Artemis có thể chưa kịp xong khi người dùng cũng đang cầm máy. Trước khi kết luận Artemis bấm sai, đối chiếu dòng `[ADB] input tap` kèm giờ trong `traces/<session>/stdout.log` với log `PianoLinkPlayer PLAY` trong logcat. Lần 2026-11-14 lúc 17:59:49 có lệnh PLAY mà Artemis không chạm gì vào lúc đó.
- Bản chỉ có MIDI không có hàng tab "Bản nhạc / Piano roll"; đề kiểm thử phải ghi đúng điều đó (hoặc UI v2 hiện tab bị khóa).
- Trang MIDI cộng đồng (midishow.com) trả 403 cho client tự động (Cloudflare). Không vượt cơ chế chặn; dùng file người dùng tự tải về.

## BLE: GATT 133 khi mở kết nối (2026-11-15)

- Triệu chứng: Xiaomi Pad Mini báo "GATT lỗi 133"; log Bluetooth ghi `BLE-DISCONNECTED ... FP-30 status = Connection Failed Establishment` (HCI 0x3E). Đàn không trả lời gói kết nối: thường do FP-30 đang nối với máy khác (BLE-MIDI chỉ nhận một central), đang tắt hoặc ở xa.
- Cộng đồng (Nordic DevZone, RxAndroidBle, Stack Overflow) thống nhất: 133 là `GATT_ERROR` chung, chỉ xử lý được bằng `close()` client cũ rồi thử lại sau một khoảng trễ.
- Cách làm trong app: khi chưa sẵn sàng, `close()` GATT lỗi và thử lại tối đa 2 lần (1 s, 2 s), rồi báo lý do dễ hiểu kèm nút Kết nối. Không unpair, không `createBond`, không bật/tắt Bluetooth. Mất kết nối khi đang phát thì không tự nối lại.

## Roland: ghi DT1 âm lượng bị bỏ qua (2026-11-15)

- Triệu chứng: kéo thanh "Âm lượng đàn", log có `TX_PARAM master_volume=13`, nhưng RQ1 đọc lại vẫn là 10. Đàn trả lời lệnh đọc, chỉ bỏ qua lệnh ghi.
- Nguyên nhân (đối chiếu `midiConnector.js` của Roland Piano App 1.5.9): sau khi nối, app Roland gửi `sendConnection(1)` = DT1 `01000306` 01 rồi mới điều khiển đàn. Frame DT1 của mình đã đúng.
- Cách sửa: gửi DT1 connection = 1 một lần trên mỗi kết nối GATT, ngay trước lần ghi âm lượng đầu tiên do người dùng kéo. Đã kiểm tra trên FP-30 qua tablet: 10 lên 11 đọc lại 11, trả về 10 đọc lại 10.

## Practice flag survived a piece change (2026-11-15)

- Symptom: after the play queue moved to the next piece, the app left the right hand to the user ("Tay phải · bạn đàn"), no practice bar showed, and "Tắt luyện tập" did nothing.
- Cause: `PianoViewModel.load()` ended the practice session but kept `PlayerState.practice`, so `muteMask()` still muted the practised hand; `stopPractice()` returned early because the session was already null.
- Fix: `load()` sets `practice = null`; `stopPractice()` always clears the state. Rule: anything derived from a session must be cleared together with the session.
- 2026-11-16: giới hạn đã hết. Bài 1630171 có nút Download bấm được, hộp thoại "Download this score" hiện PDF, MusicXML, MIDI. Trang vẫn qua Cloudflare "Just a moment..." khoảng vài giây khi mở, tự qua.
- 2026-11-16: user báo cửa sổ trình duyệt chiếm focus khi tải. Luôn truyền `--no-focus` cho `bsk session start` và `bsk open`, dùng lại một session và một Agent Window cho cả đợt, không mở thêm cửa sổ hay tab.

## Ô vuông trên bản nhạc: CSP chặn font Leipzig nhúng + font serif thiếu ♭ (2026-11-17)

- Triệu chứng: ô chữ nhật có dấu X (tofu) ở tên hợp âm (B♭, E♭) và ở dấu tempo (nốt đen có chấm trước "= 140"). Thấy trên tablet Xiaomi, WebView.
- Nguyên nhân 1: Verovio nhúng font Leipzig vào SVG dưới dạng `url(data:application/font-woff2...)` cho chữ-glyph SMuFL (tempo `mm.unit`, ký hiệu trong text). `score.html` có CSP `default-src 'self'` mà không có `font-src`, nên font `data:` bị chặn. Sửa: thêm `font-src 'self' data:`.
- Nguyên nhân 2: chữ hợp âm vẽ bằng font `Times` (serif hệ thống), không có U+266D/U+266F. Sửa: `plainChordAccidentals()` trong `score.js` đổi ♭/♯ thành b/# trong `<harm>` trước `loadData`.
- Cách kiểm tra không cần thiết bị: render SVG bằng Verovio trong Node, rút `<text>`/`<tspan>` và `font-family`, đối chiếu cmap font (fontTools) với font kéo từ `/system/fonts` của máy. Quét 761 bài: 98 ký tự khác ASCII, chỉ `⚠` (U+26A0, marker "problem" của Verovio trong 107 bài Chopin first edition) thiếu trong NotoSerif; 15 mã PUA SMuFL cần Leipzig nhúng (đã có trong font, đủ sau khi sửa CSP).
- Không dùng `sed -i` kiểu GNU trên macOS (BSD sed lỗi, build no-op, cài lại bản cũ): sửa file bằng Python hoặc Edit rồi kiểm tra nội dung trong APK (`unzip -p`).

## Kiểm giao diện trên emulator (2026-12-22)

- Bản nhạc trong WebView vẽ hỏng (mất dòng kẻ, mảng đen) khi emulator dùng GPU phần mềm (`-gpu auto` không cửa sổ, lavapipe). Đây không phải lỗi app: chạy lại với `-gpu host` thì đúng.
- `SegmentedButton` đo bề rộng tối thiểu theo từ dài nhất, nên nhãn hai từ ("Piano roll") bị cắt còn một từ khi chữ lớn. Đặt `softWrap = false` cho nhãn.
- Kiểm header với chữ 1.3 và máy dọc: so bề rộng đã chia cho `fontScale`, không chỉ so bề rộng dp.

## Bảng trượt tự dịch chuyển khi gần cao bằng màn hình (2026-12-28)

- Triệu chứng: không ai chạm mà `ModalBottomSheet` vẫn tự di chuyển. Trên emulator tablet, đặt `wm size 2560x615` rồi mở bảng "Nối đàn": mép trên còn bò từ 19 px về 0 sau khi bảng đã mở được 2 giây.
- Nguyên nhân: material3 1.4 mặc định cho `contentWindowInsets` cả cạnh Top, và lượng đệm Top phụ thuộc vị trí bảng. Đệm đổi thì chiều cao đổi, anchor đổi theo, vị trí lại đổi.
- Cách sửa: mọi bảng đi qua `AppModalBottomSheet`. Nội dung chỉ nhận inset Bottom; inset Top đặt ở `modifier` của bảng, ngoài phần tính anchor. `tests/ui/run.sh` chặn gọi `ModalBottomSheet` trần.
- Thay đổi nhìn thấy được: bảng cao nhất dừng ngay dưới thanh trạng thái thay vì kéo nền lên tới mép màn hình. Nội dung giữ nguyên vị trí.
- Đo: `adb shell screenrecord` chỉ sinh khung khi màn hình đổi; tách khung bằng `ffmpeg -fps_mode passthrough` rồi tìm mép trên của bảng ở từng khung.

