# Kiến trúc

Tài liệu này mô tả cấu trúc của Piano Link: các tầng, luồng dữ liệu từ file nhạc tới tiếng đàn, và lý do của những lựa chọn chính. Ghi chú thiết kế chi tiết theo từng mảng nằm ở [DESIGN.md](DESIGN.md).

## 1. Bức tranh tổng thể

Hệ thống gồm hai nửa tách biệt:

1. **Pipeline kho nhạc** (`tools/score-pipeline`, Node + Verovio) chạy trên máy phát triển. Nó biến bản nhạc nguồn thành tài nguyên đã tính sẵn (`catalog.json`, `scores/`, `notes/`, `midi/`) nằm trong `app/src/main/assets/library`.
2. **Ứng dụng Android** (`app/`) chỉ đọc các tài nguyên đó khi chạy, phát lên đàn và vẽ bản nhạc. Không có mạng, không có máy chủ.

```
 nguồn nhạc (.krn, .mid)
        |
        v
 tools/score-pipeline  -- Verovio (Node/WASM) -->  scores/*.krn   (bản nhạc để vẽ)
                                              -->  notes/*.pln    (dòng thời gian nốt)
                                              -->  catalog.json   (siêu dữ liệu, giấy phép, hash)
        |
        v   (đóng gói vào APK dưới dạng assets)
 app/ : CatalogLoader -> LoadedPiece -> NoteTimeline -> PlaybackController -> BLE-MIDI -> FP-30
                                   \
                                    -> WebView (Verovio WASM) vẽ sheet, tô nốt theo LiveFrame
```

## 2. Nguyên tắc thiết kế

| Nguyên tắc | Cách thực hiện |
|---|---|
| Một định danh nốt duy nhất | Pipeline lấy mọi nốt có thời điểm từ Verovio (`renderToMIDI`, `renderToTimemap`) trên chính bản nhạc sẽ được vẽ. Id nốt theo dòng Humdrum nên không đổi khi đổi bố cục. |
| Đồng hồ phát tách khỏi UI | `PlaybackController` chạy trên `HandlerThread` riêng, dùng đồng hồ đơn điệu. UI chỉ nhận `LiveFrame` khoảng 30 Hz. |
| Chỉ gửi nhóm message an toàn | `Performance` là danh sách bất biến chỉ có Note On, Note Off và CC 64, 66, 67. Phần còn lại bị bỏ và đếm trong `droppedMessages`. |
| Không giành quyền của app khác | Ưu tiên thiết bị đã kết nối hoặc đã bond; chỉ quét (6 giây) và ghép đôi khi người dùng bấm, không hủy ghép đôi, không bật tắt Bluetooth. |
| Mọi thứ chạy ngoại tuyến | Verovio là WASM nằm trong assets; WebView chặn mọi request ngoài asset loader. |

## 3. Ứng dụng Android

### 3.1 Các gói (package)

| Gói | Vai trò |
|---|---|
| `app/` | `PianoViewModel` (trung tâm trạng thái, sở hữu transport và controller, phát `LiveFrame`), `PlaybackService` (foreground service), `PlaybackBridge` (đồng bộ trạng thái giữa ViewModel và service), `LoadedPiece`, `NoteTimeline` |
| `ui/` | Compose: `AppShell` (điều hướng), `HomeScreen`, `LibraryScreen`, `PlayerScreen`, `LiveScreen`, `LearnScreen`, `LessonUi`, `PracticeUi`, `SettingsScreen`, `AboutScreen`, `ConnectionSheet`, `RhythmBar`, `PianoVisuals` (bàn phím, piano roll), `ScoreWebHost` (WebView) |
| `library/` | `CatalogLoader`, `LibraryFilter`, `LibraryPrefs`, `UserLibrary` (MIDI do người dùng thêm) |
| `score/` | `Performance` (danh sách sự kiện phát), `PlnFile` (đọc định dạng `.pln`, xem [FORMAT-PLN.md](FORMAT-PLN.md)) |
| `midi/` | `MidiFile` (parser MIDI chịu lỗi, có test fuzz) |
| `input/` | `LiveInput` (theo dõi phím, pedal, lịch sử 12 giây), `ChordName` (tên nốt, quãng, hợp âm) |
| `practice/` | `PracticeSession` (chấm điểm), `PracticeMarks` (phản hồi trên sheet), `PedalCheck`, `LatencyEstimate`, `PracticeHistory` |
| `learn/` | `Curriculum`, `LearnProgress`, `LessonSteps`, `LearnerProfiles`, `Metronome`, `ClickPlayer`, `BeatGrid` |
| gốc | `MainActivity`, `BleMidiCodec`, `BluetoothMidiTransport`, `PlaybackController`, `RolandParam` |

Phần giao thức và phát nhạc viết bằng Java thuần (kiểm thử được bằng `javac`, không cần Android SDK); giao diện và trạng thái viết bằng Kotlin.

### 3.2 Luồng phát

1. `CatalogLoader` đọc `catalog.json`; người dùng mở một bài trong `LibraryScreen`.
2. `PianoViewModel` nạp bài thành `LoadedPiece`: với bản có sheet, đọc `notes/<id>.pln` (dòng thời gian nốt gồm cao độ, tay, trường độ ký âm, id nốt); với MIDI thuần, phân tích bằng `MidiFile` và ghép cặp Note On/Off.
3. `NoteTimeline` tính vị trí và nốt đang sáng cho UI.
4. `PlaybackController` biến thời gian bản nhạc thành thời gian thực theo tốc độ, tắt tay được chọn, áp lực nhấn, lặp A-B, pedal; rồi ghi từng sự kiện qua `BluetoothMidiTransport`.
5. `BluetoothMidiTransport` gom các message thành packet BLE-MIDI (timestamp 13 bit), ghi tuần tự qua hàng đợi có timeout. Khi mất kết nối, bài tạm dừng ở vị trí hiện tại (`STATE_INTERRUPTED`); sau khi nối lại, người dùng phải bấm Phát (`STATE_RECONNECTED`).
6. `PlaybackService` phản chiếu trạng thái qua `PlaybackBridge` để phát tiếp khi app ở nền; nó giữ partial wakelock vì `Handler` dùng uptime, và tự dừng khi transport về trạng thái rảnh. `onTaskRemoved` gọi Stop để nhả nốt và pedal.

### 3.3 Hiển thị bản nhạc

- Một `WebView` duy nhất cho cả Activity (`ScoreWebHost`). `WebViewAssetLoader` phục vụ `https://appassets.androidplatform.net/assets/web/score.html`; mọi request khác trả 403 và không có điều hướng.
- `score.js` nạp bản nhạc cho Verovio, dàn trang theo bề rộng thật, rồi mở API `PL` cho phía native: `PL.setActive(ids, measureId)` tô nốt đang phát và con trỏ ô nhịp, `PL.setPractice(...)` vẽ phản hồi luyện tập.
- Nội dung chữ trong SVG (tempo, tên hợp âm) cần hai điều: CSP phải có `font-src 'self' data:` để font Leipzig nhúng của Verovio được nạp, và dấu `♭`, `♯` trong tên hợp âm được đổi thành `b`, `#` vì font serif của Android thiếu hai ký tự này. Xem [LESSONS.md](LESSONS.md).
- Tô màu tay: lớp `tint` đặt màu nhạt cho nốt chưa phát; nốt đang phát đậm hơn kèm viền sáng. Vì style nhúng của Verovio đặt `stroke: currentColor` theo id, màu nét của lớp vẽ thêm phải đi qua thuộc tính `color`.

### 3.4 Luyện tập và khóa học

- `PracticeSession` nhận Note On từ FP-30 (cùng luồng với Đàn trực tiếp, chỉ đọc), gộp phím trùng và gom hợp âm, rồi chấm theo hai chế độ: Chờ nốt (controller giữ đồng hồ tại hợp âm chưa xong) và Theo nhịp (khớp phím với nốt chưa đàn gần nhất trong ±350 ms, đúng nhịp nếu trong ±120 ms).
- Chấm theo thời điểm nhận phím, không theo lúc luồng MIDI xử lý tới; độ lệch có dấu được lưu để báo "hay trễ" hoặc "hay sớm". Phím trùng nốt app vừa gửi trong 60 ms bị coi là tiếng vọng.
- Khóa học nằm trong `assets/library/learn/` (`curriculum.json` cùng các bản nhạc ngắn) do `build-lessons.mjs` sinh ra. `Curriculum.available()` ẩn các bài trỏ tới bản nhạc không có trong thư viện, nên bản công khai (ít bản nhạc hơn) vẫn chạy bình thường.

### 3.5 Lưu trữ

Chỉ dùng `SharedPreferences` (cục bộ trên máy): vị trí từng bài (`positions`), yêu thích và bộ lọc (`LibraryPrefs`), lịch sử luyện tập (`practice`, 30 lượt mỗi bài), tiến trình học (`learn`), và độ trễ Bluetooth của từng thiết bị. Mỗi học viên có bộ prefs riêng. Không có đồng bộ đám mây.

### 3.6 Quyền Android

| Quyền | Lý do |
|---|---|
| `BLUETOOTH_CONNECT` | Chọn thiết bị đã kết nối hoặc đã bond và mở GATT |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MEDIA_PLAYBACK` | Phát ở nền |
| `POST_NOTIFICATIONS` | Thông báo điều khiển phát |
| `WAKE_LOCK` | Giữ đồng hồ phát chạy khi tắt màn hình |

Không có quyền mạng và không có quyền vị trí hay scan Bluetooth.

## 4. Pipeline kho nhạc

| Script | Việc làm |
|---|---|
| `build-corpus.mjs` | Đọc bản nguồn (Humdrum `**kern`, MusicXML nhập tay, MIDI), lấy header (tác giả, giọng, nhịp, tempo), Verovio dựng timemap cho hai biến thể có và không nhắc lại, gán tay theo khuông, rồi ghi `scores/`, `notes/`, `midi/` và `catalog.json` |
| `verify-corpus.mjs` | Kiểm tra chéo `.pln` với timemap và catalog (số nốt, hash, đường dẫn) |
| `build-lessons.mjs` | Sinh khóa học (`learn/`) từ `lessons-content.mjs` và `lessons-lib.mjs` |
| `sync-verovio.mjs` | Chép module WASM của Verovio vào `assets/web/verovio` cùng `manifest.json` (SHA-256) |
| `lib.mjs` | Thư viện dùng chung: parse header, dựng biến thể, mã hóa `.pln`, ước lượng giọng, gợi ý tâm trạng |

Mỗi mục catalog giữ nguồn, giấy phép, URL commit, hash và cờ `personalUse`. Chi tiết ở [CORPUS-AND-LICENSES.md](CORPUS-AND-LICENSES.md).

## 5. Quyết định thiết kế đáng chú ý

- **BLE-MIDI trực tiếp thay vì Android MIDI API.** Roland Piano App giữ GATT riêng của nó; Android MIDI API không tái sử dụng được handle đó. Piano Link mở GATT client riêng trên liên kết vật lý dùng chung do Android quản lý. Khả năng hai app cùng giữ kết nối được kiểm bằng dump trạng thái Bluetooth trước và sau.
- **Verovio WASM trong WebView thay vì tự vẽ.** Tự vẽ ký âm chuẩn (hóa biểu, nốt nối, dây luyến, nhịp phức) tốn công và dễ sai. Verovio cho SVG chất lượng in và id nốt ổn định.
- **Tính sẵn dòng thời gian nốt.** Đọc `.pln` nhị phân nhanh và cho cùng kết quả mọi lần; app không phải phân tích Humdrum lúc chạy.
- **Java cho tầng giao thức.** Cho phép chạy test trong vài giây bằng `javac` mà không cần Android toolchain.
