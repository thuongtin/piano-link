# Kiểm thử

Phần giao thức và phát nhạc viết bằng Java thuần nên chạy test được bằng `javac`, không cần Android SDK, Gradle, thiết bị hay mạng.

## 1. Chạy nhanh

Từ thư mục gốc của repo (cần JDK 17 và Node):

```sh
./tests/playback/run.sh    # PlaybackController, BleMidiCodec, MidiFile, luyện tập, khóa học
./tests/transport/run.sh   # BluetoothMidiTransport: discovery, write-with-response, callback, timeout, ngắt kết nối
./tests/midi/run.sh        # parser MIDI (có fuzz) và kiểm tra tài nguyên MIDI
./tests/sysex/run.sh       # khung SysEx Roland, checksum, ghép packet
./tests/rhythm/run.sh      # Luyện theo nhịp: đồng hồ, mixer, hàng đợi phiên
./tests/input/run.sh       # Đàn trực tiếp: phím, pedal, tên hợp âm
./tests/ui/run.sh          # bảng trượt chỉ được đi qua AppModalBottomSheet

cd tools/score-pipeline
npm ci
node --test test/lib.test.mjs test/lessons.test.mjs
node verify-corpus.mjs     # kiểm tra chéo .pln, timemap, catalog
```

Hãy truyền tên file cụ thể cho `node --test`; truyền thư mục báo `MODULE_NOT_FOUND`.

Build và lint Android:

```sh
export ANDROID_HOME=$HOME/Library/Android/sdk
./gradlew :app:assembleDebug :app:lintDebug
```

## 2. Các bộ test

| Bộ | Phạm vi |
|---|---|
| `tests/playback` | Điều khiển phát theo đồng hồ ảo: mốc timestamp 0, 127, 128, 8191, 8192; mọi họ status; dữ liệu hỏng; dọn nốt khi dừng, mất kết nối, hết bài; hạn mức dọn 4096; chấm điểm luyện tập; `PracticeMarks` (18 kiểm tra); khóa học và sao |
| `tests/transport` | `BluetoothMidiTransport` thật trên Android BLE stub đồng hồ ảo: phân biệt thiếu service/characteristic/properties, retry discovery giới hạn, `onServiceChanged`, chọn `WRITE_TYPE_NO_RESPONSE` vs `WRITE_TYPE_DEFAULT`, thứ tự callback, timeout ghi 2,5 giây, ngắt kết nối giữa lượt ghi và nối lại |
| `tests/midi` | `MidiFile` với dữ liệu hỏng và fuzz; `verify-assets.js` kiểm tra các MIDI đóng gói |
| `tests/sysex` | `encodeSysEx`, `SysExAssembler`, checksum, chia packet RQ1 |
| `tests/input` | `LiveInput` (giữ phím, Vang, Giữ, Mềm, CC 120 và 123, lịch sử 12 giây), `ChordName` |
| `tests/ui` | Quét mã nguồn: không gọi `ModalBottomSheet` trần ngoài `AppModalBottomSheet` |
| `tools/score-pipeline/test` | Hàm thư viện của pipeline và nội dung khóa học |

## 3. Giả định của test đồng hồ ảo

Các test `tests/playback` thay lớp truyền vận (transport) bằng bản giả:

- Một handler MIDI tuần tự, callback FIFO ở cùng thời điểm ảo.
- Ghi nhận (ack) thành công và đến sau một độ trễ cố định (thường 12 ms, 100 ms, 1000 ms ở kịch bản xấu).
- `discardPending` chỉ xóa hàng đợi, không hủy ghi đã gửi.
- Ngắt kết nối xóa ghi đang chờ nhưng giữ sổ nốt đã gửi của controller.

Đây là kết quả ở mức controller trên JVM. Chúng **không** chứng minh hành vi callback GATT thật, nhịp ghi của transport, việc gói tin đến đàn, firmware chấp nhận hay có tiếng. Khi sửa mã transport, phải kiểm lại các giả định trên. Chi tiết: [tests/playback/README.md](../tests/playback/README.md).

## 4. Đo độ trễ phát

Test độ trễ chỉ đo Note On, ghép chính xác theo từng cao độ. Số liệu trên toàn bộ bản có sheet: 398.273 Note On của 179 bản, trễ xấu nhất 48 ms (ragtime Joplin nhiều hợp âm). Bản đo cũ ghép theo thứ tự đã tạo ra một outlier 299 ms giả; xem [LESSONS.md](LESSONS.md).

## 5. Kiểm thử trên thiết bị

Những phần sau chỉ kiểm được với phần cứng thật và chưa có test tự động:

- Âm thanh thực của FP-30, gói nhiều message trong một packet.
- Chấm điểm luyện tập với phím thật, độ lệch đồng hồ giữa gõ nhịp loa điện thoại và tiếng đàn.
- Bài kiểm tra độ trễ Bluetooth, kiểm tra pedal, ghi metronome.
- Nối lại ở giữa bài.

Với các phần này, hãy ghi lại bằng chứng (log `adb logcat`, ảnh chụp màn hình, ghi chú nghe thử) trong issue hoặc pull request.

## 6. Kiểm tra giao diện bản nhạc

`score.html` chạy được trong trình duyệt (xem [BUILDING.md](BUILDING.md) mục 5). Khi nghi ngờ lỗi hiển thị, đọc `getComputedStyle` của phần tử thay vì chỉ nhìn bằng mắt: nhiều lỗi CSS chỉ lộ ra ở specificity. Với ký tự bị thay bằng ô vuông, quét glyph: lấy cmap của font hệ thống trên thiết bị và đối chiếu với tập ký tự trong SVG.
