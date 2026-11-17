# Plan: Piano Link giao diện v2 và âm lượng đàn

Trạng thái: bản nháp chờ user duyệt (2026-11-14). Chưa sửa code.

## 1. Bằng chứng đầu vào

- Artemis trace `07605969-8be0-4ccb-988e-1b7f6e659566` (Pixel 10 Pro XL): bước 1-6 PASS (thư viện, tìm kiếm, bộ lọc, mở bản có sheet, cài đặt, thông tin). Bước 7 FAIL do đề kiểm: bản chỉ có MIDI hiện thẳng piano roll, không có hàng tab.
- Ảnh chụp thư viện trên máy và log quan sát của Artemis.
- Roland Piano App 1.5.9: `piano-master-volume.js`, `dashboard/index/keyboard.js`, `midiConnector.js` (địa chỉ `masterVolume: '01000213'`, `dt1()`, `rq1()`, `generateSysExMessage`).
- Tài liệu MIDI Implementation chính thức của FP-30 (`artifacts/roland-rea/evidence/FP-30-MIDI.txt`): có Universal Realtime Master Volume `F0 7F 7F 04 01 00 vv F7`.

## 2. Vấn đề trải nghiệm hiện tại

| # | Vấn đề | Nguồn |
|---|--------|-------|
| U1 | Ô tìm kiếm cao, placeholder xuống 2 dòng, chiếm chỗ đầu màn | ảnh chụp |
| U2 | Thư viện có 3 hàng chip (tác giả, bộ lọc, sắp xếp), danh sách bị đẩy xuống | ảnh chụp |
| U3 | Sonata nhiều chương lặp tên 3 lần ("Piano Sonata No. 16" x3) | ảnh chụp |
| U4 | Tìm "mozart" ra nhóm A. E. Müller đầu tiên (bản gán cho Mozart), không giải thích | Artemis bước 2 |
| U5 | Bố cục nhảy khi gõ hoặc xóa tìm kiếm, Artemis chạm "Bộ lọc" trúng một bài | Artemis bước 3 |
| U6 | Bản MIDI không có hàng tab, bản có sheet có tab: hai kiểu màn phát khác nhau | Artemis bước 7 |
| U7 | Khu điều khiển 4 hàng, nút nhỏ; trạng thái kết nối là chữ đỏ và nút chữ "Kết nối" | code `PlayerScreen.Controls` |
| U8 | Không có âm lượng đàn, app Roland thì có | user |
| U9 | Chỉ có một layout dọc; xoay ngang thì sheet bị bóp | code |
| U10 | Mini player ở thư viện chưa mở lại được màn phát bằng cử chỉ, không có hiệu ứng chuyển | code |
| U11 | Chưa có "Nghe gần đây" và "Tiếp tục từ chỗ dừng" | code |

## 3. Âm lượng đàn

### 3.1 App Roland làm thế nào

Roland Piano App ghi tham số của đàn bằng SysEx riêng của Roland (DT1), không dùng Control Change:

```text
Ghi:  F0 41 10 00 00 00 28 12 01 00 02 13 vv cs F7    (DT1, địa chỉ 01000213 = Master Volume)
Đọc:  F0 41 10 00 00 00 28 11 01 00 02 13 00 00 00 01 cs F7  (RQ1, size 1)
cs  = (128 - (sum(địa chỉ + dữ liệu) mod 128)) mod 128
```

Đàn gửi ngược DT1 khi người dùng đổi âm lượng trên đàn, nên thanh trượt của app Roland luôn khớp với đàn (`addMIDICallback(PIANO_ADDR.masterVolume, …)`).

### 3.2 Phương án

- **A (khuyên dùng): DT1 giống app Roland.** Đây là đúng tham số âm lượng mà đàn và app Roland dùng, đọc được giá trị hiện tại và nhận được thay đổi từ đàn.
- **B: Universal Master Volume `F0 7F 7F 04 01 00 vv F7`.** Có trong tài liệu chính thức, nhưng có thể là một hệ số riêng chồng lên âm lượng của đàn, không đọc lại được. Chỉ dùng làm dự phòng.
- **Không dùng CC 7 / CC 11.** Đó là âm lượng theo từng channel, không phải âm lượng đàn, và nó còn giữ nguyên sau khi app thoát.

### 3.3 Việc cần làm

1. `BleMidiCodec`: mã hóa SysEx qua BLE-MIDI. Gói đầu có header và timestamp, các gói tiếp theo chỉ có header, và có timestamp ngay trước `F7`. Không trộn SysEx với Note On trong cùng một gói.
2. `BluetoothMidiTransport`: parse notification (hiện chỉ đếm `rxCount`), ráp SysEx qua nhiều gói, bỏ qua realtime và Active Sensing.
3. `RolandParam` (mới): checksum, dựng DT1/RQ1, parse phản hồi DT1. Chỉ có **một địa chỉ trong whitelist: `01000213`**.
4. Khi kết nối: gửi Identity Request `F0 7E 10 06 01 F7`, chờ phản hồi có manufacturer `41`, rồi gửi RQ1 để đọc âm lượng. Không có phản hồi thì ẩn thanh âm lượng; không đoán.
5. UI: nút loa trên thanh điều khiển của màn phát mở thanh trượt âm lượng; mini player có thêm nút âm lượng. Kéo xong mới ghi (gom tối đa ~10 lần/giây). Đàn đổi âm lượng thì thanh trượt chạy theo.
6. Chính sách: chỉ ghi khi người dùng tự kéo. Không bao giờ ghi từ file MIDI. Không tự đổi khi mở app hoặc khi dừng. Cập nhật mục "Chính sách an toàn" trong màn Giới thiệu.
7. Test: checksum với các vector lấy từ `midiConnector.js`, đóng/mở gói SysEx dài hơn 20 byte, parser chịu dữ liệu hỏng (fuzz như test codec hiện có).

### 3.4 Nghiệm thu trên đàn (cần user có mặt)

1. Chỉ đọc: Identity Request và RQ1, ghi log giá trị trả về. Không ghi gì.
2. Xác định khoảng giá trị (dự kiến 0-100, phải xác nhận bằng giá trị đọc được và bằng cách đổi âm lượng trên đàn).
3. Ghi thử một bước nhỏ (giảm 2-3 nấc rồi trả về giá trị cũ), user xác nhận nghe thay đổi.
4. Đổi âm lượng trên đàn, thanh trượt trong app chạy theo.

## 4. Giao diện v2 (Material 3, Android hiện đại)

### 4.1 Nền tảng

- Material 3 stable `1.4.0` (BOM 2026.06.01). Bản này chưa có các component Expressive (`ButtonGroup`, `LoadingIndicator`, `FloatingToolbar`); chúng còn ở `1.5.0-alpha` và kéo theo AGP 9 / compileSdk 37. **Đề xuất: giữ bản stable**, làm giao diện hiện đại bằng `SearchBar`, `SegmentedButton`, `ListItem`, `ModalBottomSheet`, `ShortNavigationBar`, shape lớn, motion, theo màu hệ thống.
- Dynamic color (Material You) theo hình nền, bật mặc định, có tùy chọn dùng màu thương hiệu xanh piano. Màu tay phải/trái giữ cố định để không lẫn.
- Edge-to-edge, predictive back (cử chỉ quay lại xem trước), font scale đến 200% không vỡ, chạm tối thiểu 48dp, TalkBack đọc đúng nút.
- Navigation: chuyển sang Navigation Compose có kiểu (type-safe routes), giữ trạng thái khi xoay.

### 4.2 Thư viện

- Thanh trên gọn: `SearchBar` một dòng, placeholder ngắn "Tìm bài, tác giả, K." (U1). Chạm vào mở màn tìm kiếm toàn màn với gợi ý (tác giả, giọng, số hiệu) và lịch sử. Không tự focus khi mở app.
- Một hàng chip duy nhất: `Bộ lọc (n)`, `Có sheet`, `Yêu thích`, sắp xếp (U2). Tác giả chuyển vào bộ lọc và vào các thẻ tác giả ở đầu trang.
- Trang đầu khi chưa tìm: "Tiếp tục nghe" (bài đang dở, vị trí), "Nghe gần đây", thẻ tác giả có số bài (U11).
- Gom chương: một thẻ cho cả sonata, bung ra danh sách chương, mỗi chương có giọng, nhịp, thời lượng (U3).
- Tìm kiếm có thứ hạng: khớp tên tác giả chính trước, bản "gán cho" xếp sau và ghi rõ "gán cho Mozart" (U4).
- Bố cục ổn định: hàng chip và tiêu đề nhóm có chiều cao cố định, không nhảy khi gõ hoặc xóa (U5).
- Trạng thái rỗng có hướng dẫn và nút xóa bộ lọc.

### 4.3 Màn phát

```text
┌─────────────────────────────────────┐
│ ←  Sonata No. 11 · III  ♡  ⓘ  ⋮    │  thanh trên gọn
│ [ Bản nhạc | Piano roll ]   FP-30 ● │  segmented, luôn có; chấm trạng thái kết nối
├─────────────────────────────────────┤
│                                     │
│       sheet / piano roll            │  vùng lớn nhất
│                                     │
├─────────────────────────────────────┤
│ ▁▂ bàn phím sáng theo tay ▂▁        │
│ 1:12 ━━━━━━━●──────────── 4:05      │  ô nhịp 42
│  ↻A-B   ⏪   ( ▶ )   ⏹   ⏩   🔊     │  một hàng điều khiển lớn
│ [Tay phải][Tay trái]   Tốc độ 100% ▾ │
└─────────────────────────────────────┘
```

- Segmented button "Bản nhạc / Piano roll" luôn hiện; bản MIDI có nút "Bản nhạc" bị khóa kèm lời giải thích (U6).
- Kết nối: chấm trạng thái trên thanh trên và một banner có nút "Kết nối lại" khi mất kết nối, thay cho chữ đỏ (U7).
- Âm lượng đàn: nút loa mở thanh trượt dọc nổi (mục 3).
- Tốc độ: chip mở menu nhanh (50/75/100/125%) và mục chỉnh chi tiết trong cài đặt.
- Tay phải/trái: segmented chọn nhiều, màu theo tay.
- Ngang: sheet bên trái chiếm 2/3, điều khiển dọc bên phải; hoặc chế độ tập trung chỉ có sheet và một thanh nổi (U9).
- Chạm vào sheet: ẩn/hiện điều khiển; giữ ô nhịp để đặt điểm A-B.
- Mini player ở thư viện: vuốt lên hoặc chạm để mở màn phát với hiệu ứng shared element (U10).

### 4.4 Ghi nhớ trạng thái

- Lưu vị trí cuối của mỗi bài, tốc độ và tay đã tắt của từng bài; mở lại thì hỏi "Tiếp tục từ 1:12?".

## 5. Các giai đoạn

| Giai đoạn | Nội dung | Nghiệm thu |
|-----------|----------|------------|
| P1 | Âm lượng: codec SysEx, parser RX, `RolandParam`, test máy tính | test Java PASS, fuzz PASS |
| P2 | Âm lượng trên đàn: chỉ đọc, rồi ghi một bước nhỏ khi user có mặt | log RQ1/DT1, user nghe |
| P3 | Nền tảng UI: theme động, Navigation, predictive back, edge-to-edge | build/lint, Artemis điều hướng |
| P4 | Thư viện v2 (U1-U5, U11) | Artemis: tìm kiếm, bộ lọc, gom chương, không nhảy bố cục |
| P5 | Màn phát v2 (U6, U7, U9, U10), âm lượng trong UI | Artemis dọc + ngang, TalkBack cơ bản |
| P6 | Ghi nhớ vị trí, hoàn thiện, cập nhật DESIGN/LESSONS | phát thử ngắn trên đàn, user xác nhận |

## 6. Quyết định của user (2026-11-14)

1. **Âm lượng: cho phép** gửi một lệnh SysEx Roland DT1 `01000213` khi người dùng tự kéo thanh trượt. Ngoại lệ duy nhất với chính sách "chỉ gửi nốt và pedal".
2. **Nhạc phim: cả hai đường.** (a) Tính năng Nhập trong app (`.mid`, MusicXML/`.mxl`), lưu vào "Nhạc của tôi", dùng cá nhân. (b) User bỏ file vào `imports/` trong workspace, pipeline đóng gói vào kho kèm nhãn. Không tự tải từ trang chặn client tự động.
3. **Nền UI: Material 3 stable** (BOM 2026.06.01, material3 1.4.0).
4. **Phát ở nền: có.** Foreground service loại `mediaPlayback` + MediaSession, thông báo điều khiển trên màn khóa; xin quyền `POST_NOTIFICATIONS`. Bỏ hành vi tự dừng khi vào nền; vẫn dừng khi mất Bluetooth.

## 7. Nhãn tâm trạng

Nhãn: Thư giãn, Epic, Tập trung, Lãng mạn, Vui tươi, Buồn, Ru ngủ, Nhạc phim. Gợi ý tự động từ tempo, giọng trưởng/thứ, mật độ nốt, lực nhấn trung bình; ghi đè thủ công trong `catalog/moods.json`; người dùng sửa và thêm nhãn riêng trong app (lưu trong prefs).
