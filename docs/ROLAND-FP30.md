# Giao thức Roland FP-30 qua BLE-MIDI

Tài liệu này ghi lại những gì Piano Link gửi và nhận với đàn Roland FP-30, và những gì được cố ý **không** làm.

> Piano Link là dự án độc lập, không liên kết với Roland. Mọi thông số dưới đây quan sát trên một cây FP-30 thật; hãy xem đây là ghi chú kỹ thuật chứ không phải tài liệu chính thức.

## 1. Kết nối

| Mục | Giá trị |
|---|---|
| BLE-MIDI service | `03b80e5a-ede8-4b33-a751-6ce34ec4c700` |
| Characteristic I/O | `7772e5db-3868-4112-a1a9-f2669d106bf3` |
| Quyền Android | `BLUETOOTH_CONNECT`, `BLUETOOTH_SCAN` (`neverForLocation`, không vị trí) |
| Cách chọn thiết bị | Thiết bị đã kết nối hoặc đã bond trước; không có thì quét BLE-MIDI một lượt 6 giây khi người dùng bấm Kết nối |

Ứng dụng mở một GATT client riêng trên liên kết vật lý dùng chung. FP-30 chỉ nhận một thiết bị trung tâm BLE tại một thời điểm, nên nếu một máy khác đang nối, kết nối sẽ thất bại.

**Lỗi GATT 133** là mã chung `GATT_ERROR`. Cách xử lý duy nhất đã được cộng đồng xác nhận là `close()` client cũ rồi thử lại sau một khoảng trễ. Piano Link thử lại tối đa 2 lần (cách 1 giây rồi 2 giây) và sau đó báo lý do kèm nút Kết nối. Không unpair, không tạo bond, không bật tắt Bluetooth.

## 2. Gói BLE-MIDI

- Mỗi packet bắt đầu bằng byte header (bit 7 bật, 6 bit cao của timestamp), rồi mỗi message có byte timestamp (bit 7 bật, 7 bit thấp). Timestamp 13 bit, đơn vị mili giây.
- `BleMidiCodec.takePacket` gom nhiều message vào một packet trong giới hạn 20 byte (MTU mặc định).
- SysEx luôn đi riêng trong packet; timestamp đứng ngay trước `F7` trong cùng packet. Một RQ1 dài 18 byte được chia thành 2 packet.
- Phía nhận: giải mã nhiều message mỗi packet, running status (kể cả qua packet), realtime xen giữa; ghép SysEx nhiều packet, giới hạn 512 byte.
- Gói nhiều message trong một packet **chưa được nghiệm thu trên FP-30 thật**.

## 3. Những gì được gửi xuống đàn

| Loại | Khi nào | Ghi chú |
|---|---|---|
| Note On / Note Off | Khi phát bài | Lực nhấn theo hệ số 25 đến 200% của người dùng |
| CC 64, 66, 67 | Khi bài có pedal và người dùng bật pedal | Vang, Giữ, Mềm |
| Master Volume | Chỉ khi người dùng kéo thanh trượt | SysEx DT1 địa chỉ `01 00 02 13`, giá trị 0 đến 100, tối đa mỗi 80 ms, sau đó đọc lại để xác nhận |
| Lệnh "connection" | Một lần trên mỗi kết nối, ngay trước lần ghi âm lượng đầu | DT1 `01 00 03 06` = 1 |
| Metronome | Chỉ khi người dùng bấm điều khiển trên sheet | Ghi rồi đọc lại |
| Khóa luyện tập đo độ trễ | Khi người dùng bấm Bắt đầu | 12 nốt Đô quãng 6, cách nhau 750 ms |

Mọi thứ khác bị loại bỏ ngay ở `score/Performance` (Program Change, Bank Select, volume trong bài, SysEx...), và được đếm trong `droppedMessages`. Nhờ vậy MIDI từ cộng đồng không thể đổi âm sắc hay cài đặt của đàn.

Khi dừng, mất kết nối hoặc gạt app khỏi danh sách gần đây, app gửi Note Off cho đúng những nốt nó đã phát và nhả pedal ở các channel đã dùng.

## 4. Những gì được đọc từ đàn

| Dữ liệu | Cách đọc |
|---|---|
| Phím và pedal đang chơi (màn Đàn trực tiếp, Luyện tập) | Notification BLE-MIDI, chỉ nhận |
| Âm lượng chính | RQ1 `01 00 02 13` |
| Giới hạn tham số liên quan, bước 20% (0 đến 4) | RQ1 `01 00 02 14` |
| Metronome | RQ1 khi mở sheet |

## 5. Khung SysEx Roland

```
F0 41 10 00 00 00 28 <cmd> <addr: 4 byte> <data...> <checksum> F7
```

- `41` hãng Roland, `10` device ID, `00 00 00 28` model ID của FP-30.
- `cmd`: `11` = RQ1 (đọc), `12` = DT1 (ghi).
- `checksum = (128 - (tổng các byte địa chỉ và dữ liệu) % 128) & 0x7F`.

## 6. Bài học: DT1 âm lượng bị bỏ qua

Triệu chứng: kéo thanh "Âm lượng đàn", log báo đã gửi `master_volume=13` nhưng đọc lại vẫn là 10. Đàn vẫn trả lời lệnh đọc, chỉ bỏ qua lệnh ghi.

Nguyên nhân: ứng dụng của Roland luôn gửi DT1 `01 00 03 06` = 1 ngay sau khi nối rồi mới điều khiển đàn. Frame của Piano Link đã đúng, thiếu mỗi lệnh khởi đầu này. Sau khi thêm, âm lượng 10 lên 11 đọc lại 11, trả về 10 đọc lại 10.

## 7. Chính sách an toàn

- Chỉ quét BLE-MIDI một lượt ngắn (6 giây) và chỉ ghép đôi khi bạn bấm nút; hộp thoại ghép đôi do Android hiện và bạn xác nhận. Không hủy ghép đôi, không reset adapter, không bật tắt Bluetooth.
- Không ép ngắt kết nối của thiết bị khác.
- Không gửi Program Change, Bank Select hay SysEx nào ngoài danh sách ở mục 3.
- Không có quyền mạng.

## 8. Giới hạn đã biết

- Chỉ thử với FP-30; đàn khác chưa kiểm.
- Gói nhiều message trong một packet, ghi metronome, độ trễ và kiểm tra pedal chưa được nghiệm thu với đàn thật trong mọi tình huống (xem phần cuối của [DESIGN.md](DESIGN.md)).
- Chưa kiểm thử mất kết nối giữa bài ở thời gian dài.
