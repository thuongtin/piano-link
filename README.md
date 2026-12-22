# Piano Link

[English](README.en.md) | **Tiếng Việt**

Piano Link là ứng dụng Android phát nhạc lên đàn **Roland FP-30** qua BLE-MIDI, kèm thư viện bản nhạc để duyệt và lọc, bản nhạc (sheet) hiển thị tay phải và tay trái theo thời gian thực, chế độ luyện tập có chấm điểm và một khóa học nhập môn cho người mới.

Ứng dụng đi cùng, không thay thế, Roland Piano App: Piano Link mở GATT client riêng trên đàn đã ghép đôi sẵn, nên bạn không phải ghép đôi lại hay reset Bluetooth, và Roland Piano App vẫn giữ nguyên.

> Đây là dự án cá nhân, không liên kết với Roland Corporation. "Roland" và "FP-30" là nhãn hiệu của chủ sở hữu tương ứng. Xem [Giới hạn và lưu ý](#giới-hạn-và-lưu-ý).

## Mục lục

- [Tính năng](#tính-năng)
- [Cách hoạt động](#cách-hoạt-động)
- [Yêu cầu](#yêu-cầu)
- [Bắt đầu nhanh](#bắt-đầu-nhanh)
- [Kho nhạc và giấy phép](#kho-nhạc-và-giấy-phép)
- [Cấu trúc thư mục](#cấu-trúc-thư-mục)
- [Kiểm thử](#kiểm-thử)
- [An toàn với đàn](#an-toàn-với-đàn)
- [Giới hạn và lưu ý](#giới-hạn-và-lưu-ý)
- [Tài liệu chi tiết](#tài-liệu-chi-tiết)
- [Đóng góp](#đóng-góp)
- [Giấy phép](#giấy-phép)

## Tính năng

**Trang chủ và điều hướng**
- Chơi tiếp bài đang dở, học tiếp bài kế, luyện theo nhịp và bài yêu thích ngay khi mở app; bốn nơi chính luôn cách nhau một chạm.
- Giao diện sáng, tối hoặc theo máy; bố cục riêng cho ngang và dọc. Xem [docs/DESIGN-UI-V3.md](docs/DESIGN-UI-V3.md).

**Thư viện**
- Duyệt và tìm kiếm không dấu; lọc theo tác giả, giọng, độ dài, mật độ nốt, giấy phép, có bản nhạc hay không, yêu thích; 6 kiểu sắp xếp.
- Danh sách phát: "Phát tất cả" và "Ngẫu nhiên" trên đúng tập bài đang lọc, tự chuyển bài.
- Thêm file MIDI của riêng bạn từ bộ nhớ máy.

**Phát nhạc**
- Phát lên FP-30 qua BLE-MIDI; tạm dừng, tua, tốc độ 25 đến 200%, lực nhấn 25 đến 200%, tắt từng tay, lặp đoạn A-B, bật tắt pedal.
- Phát ở nền bằng foreground service, có thông báo và MediaSession (Phát, Tạm dừng, Dừng, Bài tiếp).
- Nhớ vị trí từng bài và hiện banner "Tiếp tục từ m:ss".
- Điều chỉnh âm lượng đàn (chỉ ghi khi bạn kéo thanh trượt) và đọc metronome của đàn.

**Bản nhạc và piano roll**
- Bản nhạc vẽ bằng [Verovio](https://www.verovio.org) (WebAssembly) trong một WebView: nốt đang phát được tô theo tay (xanh là tay phải, cam là tay trái), có con trỏ ô nhịp và tự cuộn theo hệ khuông. Chạm vào ô nhịp để tua.
- Piano roll và bàn phím 88 phím vẽ bằng Canvas, nội suy mượt giữa hai frame.

**Đàn trực tiếp**
- Chỉ nhận, không gửi: hiện phím đang giữ, tên nốt, quãng, tên hợp âm, pedal (kể cả nửa pedal), lực nhấn và vệt nốt bay lên.

**Luyện tập**
- Bạn đàn một tay trên FP-30, app phát tay còn lại và chấm điểm.
- Chế độ Chờ nốt (dừng đồng hồ tới khi bạn đàn đúng) và Theo nhịp (chấm độ đúng và độ đúng nhịp, báo hay trễ hay sớm).
- Phản hồi ngay trên bản nhạc: nốt đúng tô xanh, nốt sai vẽ đỏ đúng dòng kẻ, nốt giữ ngắn tô tím.
- Lịch sử từng bài, tăng tốc dần, đo độ trễ Bluetooth của chính thiết bị.

**Khóa học nhập môn**
- 95 bài học trong 11 giai đoạn từ làm quen phím đàn, đọc nốt, nhịp, hai tay, pedal đến các bản cầu nối; mỗi bài có các bước: nghe, từng tay chờ nốt, hai tay chờ nốt, hai tay đúng nhịp.
- Hệ thống sao (1 đến 3), mở khóa bài tiếp theo, ôn tập theo lịch 1, 3, 7, 14, 30 ngày, nhiều học viên với tiến trình riêng.
- Metronome và đếm nhịp phát ra loa điện thoại.

## Cách hoạt động

```
+-----------------------+        BLE-MIDI (GATT riêng)         +------------+
|  Piano Link (Android) | <------------------------------------> |  Roland    |
|                       |                                        |  FP-30     |
|  Compose UI           |   Note On/Off, CC 64/66/67 (phát)      +------------+
|  PianoViewModel       |   Note On/Off, CC (nhận, Đàn trực tiếp)
|  PlaybackController   |   SysEx: chỉ âm lượng và metronome
|  BluetoothMidiTransport
|  WebView + Verovio    |   Bản nhạc: Humdrum -> SVG, tô nốt qua PL.setActive
+-----------------------+
        ^
        | assets: catalog.json, scores/*.krn, notes/*.pln, midi/*.mid
        |
+-----------------------+
| tools/score-pipeline  |   Node + Verovio: Humdrum -> timemap -> .pln
+-----------------------+
```

Điểm chính của thiết kế:

- **Một nguồn sự thật cho nốt.** Mọi nốt có thời điểm đều do Verovio sinh ra từ chính bản nhạc đang hiển thị, nên bộ phát native và phần tô nốt trên sheet dùng chung một định danh nốt.
- **Chỉ phát những gì an toàn.** Danh sách sự kiện phát chỉ chứa Note On, Note Off và CC 64, 66, 67. Program Change, Bank Select, volume và SysEx trong MIDI cộng đồng bị bỏ, nên một file MIDI lạ không đổi được âm sắc hay cài đặt của đàn.
- **Không giành đàn của app khác.** Ưu tiên thiết bị đã kết nối hoặc đã ghép đôi. Chỉ quét BLE-MIDI một lượt ngắn (6 giây) và chỉ ghép đôi khi bạn bấm nút; hộp thoại ghép đôi do Android hiện và bạn xác nhận. App không tự hủy ghép đôi.

Chi tiết ở [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).

## Yêu cầu

| Thành phần | Phiên bản |
|---|---|
| Thiết bị chạy app | Android 12 (API 31) trở lên, có Bluetooth LE |
| Đàn | Roland FP-30 đã ghép đôi với điện thoại (tên Bluetooth `FP-30`) |
| JDK | 17 |
| Android SDK | compileSdk và targetSdk 36 |
| Android Gradle Plugin | 8.13.2, Kotlin 2.3.21, Compose BOM 2026.06.01 |
| Node.js | Đã dùng bản 26, chưa kiểm bản khác (chỉ khi chạy pipeline kho nhạc) |

Các phiên bản trên là bản đã dùng để phát triển và kiểm thử. Ứng dụng nhắm đúng FP-30; các đàn Roland khác chưa được kiểm thử.

## Bắt đầu nhanh

```sh
git clone https://github.com/thuongtin/piano-link.git
cd piano-link

# Build APK debug
export ANDROID_HOME=$HOME/Library/Android/sdk     # chỉnh theo máy của bạn
./gradlew :app:assembleDebug

# Cài lên điện thoại (luôn chỉ định serial rõ ràng)
adb devices -l
adb -s <SERIAL> install -r app/build/outputs/apk/debug/app-debug.apk
```

Trước khi mở app, hãy ghép đôi FP-30 với điện thoại trong cài đặt Bluetooth của Android như bình thường và để đàn kết nối. Mở Piano Link, cấp quyền Bluetooth khi được hỏi, rồi chọn bài trong Thư viện. Hướng dẫn từng màn hình ở [docs/USER-GUIDE.md](docs/USER-GUIDE.md), build chi tiết ở [docs/BUILDING.md](docs/BUILDING.md).

## Kho nhạc và giấy phép

Bản phát hành công khai của repo này chỉ chứa các bản nhạc được phép phân phối lại:

| Nguồn | Số bài | Giấy phép |
|---|---|---|
| Mozart, sonata piano (Alte Mozart-Ausgabe, Humdrum của Craig Stuart Sapp) | 69 | CC BY-NC-SA 4.0 |
| Scarlatti, sonata phím đàn (ấn bản Longo, Humdrum) | 65 | CC BY-NC-SA 4.0 |
| Scott Joplin (Humdrum) | 46 | CC BY-NC-SA 4.0 |
| Haydn, sonata piano (ấn bản Universal Edition, Humdrum) | 23 | CC BY-NC-SA 4.0 |
| Mutopia Project (chỉ MIDI) | 4 | Public Domain |
| Bài học của khóa nhập môn | 95 | Do dự án tạo, giấy phép như phần mã |

Các bản số hóa không có giấy phép rõ ràng (nhiều tập Humdrum khác) và các bản phối từ cộng đồng chỉ dùng cá nhân **không** nằm trong repo. Pipeline vẫn hỗ trợ chúng cho người tự build bản riêng; chi tiết và cách tự nhập nhạc ở [docs/CORPUS-AND-LICENSES.md](docs/CORPUS-AND-LICENSES.md). Mỗi mục trong `catalog.json` ghi sẵn nguồn, giấy phép, URL và hash.

Khóa học nhập môn có 10 bài trỏ tới các bản nhạc của thư viện; bản công khai chỉ giữ những bài có nhạc đi kèm, các bài còn lại tự ẩn.

## Cấu trúc thư mục

```
app/                       Ứng dụng Android (Kotlin + Jetpack Compose, một phần Java)
  src/main/java/.../app        PianoViewModel, PlaybackService, NoteTimeline
  src/main/java/.../ui         Màn hình: Library, Player, Live, Learn, About
  src/main/java/.../library    Catalog, bộ lọc, lưu cài đặt
  src/main/java/.../learn      Khóa học, tiến trình, metronome
  src/main/java/.../practice   Chấm điểm luyện tập, lịch sử
  src/main/java/.../input      Đàn trực tiếp, tên hợp âm
  src/main/java/.../score      Performance (danh sách sự kiện phát)
  src/main/assets/web          score.html, score.js, Verovio WASM
  src/main/assets/library      catalog.json, scores, notes, midi, learn
tools/score-pipeline/      Pipeline Node: Humdrum -> Verovio -> .pln + catalog
tools/score-probe/         Thử nghiệm Verovio ban đầu
tests/                     Test Java/JS chạy không cần thiết bị
docs/                      Tài liệu thiết kế và hướng dẫn
scripts/                   Tạo demo.mid, xuất bản repo công khai
```

## Kiểm thử

Test không cần điện thoại hay đàn:

```sh
sh tests/midi/run.sh        # parser MIDI và kiểm tra asset
sh tests/sysex/run.sh       # codec SysEx, Roland DT1/RQ1
sh tests/input/run.sh       # giải mã BLE-MIDI, Đàn trực tiếp, tên hợp âm
sh tests/playback/run.sh    # bộ phát, luyện tập, đo độ trễ (đồng hồ ảo)

cd tools/score-pipeline && npm ci
node --test test/*.test.mjs # test pipeline
node verify-corpus.mjs      # kiểm tra chéo .pln, timemap và catalog

./gradlew :app:assembleDebug :app:lintDebug
```

Kiểm thử trên đàn thật (ghi BLE, nghe tiếng đàn, luyện tập với phím thật) là bước thủ công; xem [docs/TESTING.md](docs/TESTING.md) để biết phần nào đã được kiểm chứng và phần nào chưa.

## An toàn với đàn

Ứng dụng được thiết kế để không thay đổi cài đặt của đàn ngoài ý muốn:

- Chỉ quét BLE-MIDI một lượt ngắn (6 giây) và chỉ ghép đôi khi bạn bấm nút; hộp thoại ghép đôi do Android hiện và bạn xác nhận. Không hủy ghép đôi, không bật tắt Bluetooth, không ngắt app khác.
- SysEx ghi duy nhất là Master Volume, và chỉ khi bạn kéo thanh trượt. Metronome của đàn chỉ được ghi khi bạn bấm điều khiển tương ứng, sau đó đọc lại để xác nhận.
- MIDI cộng đồng không thể chèn Program Change, Bank Select, volume hay SysEx tới đàn.
- Dừng, hết bài, mất Bluetooth hoặc đóng app đều nhả mọi nốt đang ngân và pedal. App không tự phát lại khi kết nối lại.

Chi tiết giao thức ở [docs/ROLAND-FP30.md](docs/ROLAND-FP30.md).

## Giới hạn và lưu ý

- Chỉ nhắm FP-30; chưa kiểm thử với đàn khác.
- Các hành vi sau chưa được nghiệm thu với phím FP-30 thật: chấm điểm luyện tập, ghi metronome, đồng bộ tiếng click với bài phát, đo độ trễ, kiểm tra pedal và kết nối lại giữa chừng. Phần logic có test bằng đồng hồ ảo.
- Bản dựng debug, chưa có bản ký phát hành hay cửa hàng ứng dụng.
- Địa chỉ SysEx của Roland lấy từ hành vi quan sát của Roland Piano App để tương tác với chính đàn của bạn. Repo không chứa mã hay tài nguyên của Roland.
- Giao diện và nội dung khóa học bằng tiếng Việt.

## Tài liệu chi tiết

| Tài liệu | Nội dung |
|---|---|
| [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) | Kiến trúc, luồng dữ liệu, các thành phần chính |
| [docs/BUILDING.md](docs/BUILDING.md) | Môi trường, build, cài, chạy pipeline |
| [docs/USER-GUIDE.md](docs/USER-GUIDE.md) | Hướng dẫn dùng từng màn hình |
| [docs/CORPUS-AND-LICENSES.md](docs/CORPUS-AND-LICENSES.md) | Nguồn nhạc, giấy phép, tự nhập nhạc |
| [docs/ROLAND-FP30.md](docs/ROLAND-FP30.md) | BLE-MIDI, SysEx, chính sách an toàn |
| [docs/TESTING.md](docs/TESTING.md) | Các tầng kiểm thử và phạm vi đã kiểm chứng |
| [docs/FORMAT-PLN.md](docs/FORMAT-PLN.md) | Định dạng nhị phân dòng thời gian nốt |
| [docs/DESIGN.md](docs/DESIGN.md) | Ghi chú thiết kế chi tiết theo từng mảng |
| [docs/LESSONS.md](docs/LESSONS.md) | Bài học kỹ thuật và lỗi đã gặp |
| [docs/research/](docs/research) | Khảo sát stack và kho nhạc |

## Đóng góp

Xem [CONTRIBUTING.md](CONTRIBUTING.md). Tóm tắt: chạy đủ test ở trên, giữ nguyên các quy tắc an toàn với đàn, không thêm nhạc không rõ giấy phép vào repo.

## Giấy phép

- **Mã nguồn** (app, pipeline, test, tài liệu): [MIT](LICENSE).
- **Dữ liệu nhạc trong `app/src/main/assets/library`**: theo giấy phép ghi trong từng mục của `catalog.json` (CC BY-NC-SA 4.0 hoặc Public Domain), chỉ dùng phi thương mại.
- **Verovio** (nhúng trong `app/src/main/assets/web/verovio`): LGPL-3.0-only.

Xem [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
