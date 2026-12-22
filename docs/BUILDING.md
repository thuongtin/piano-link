# Build, cài đặt và chạy pipeline

## 1. Môi trường

| Công cụ | Phiên bản đã dùng | Ghi chú |
|---|---|---|
| JDK | 17 | `gradle` dùng `jvmToolchain(17)`; test Java dùng `javac --release 17` |
| Android SDK | compileSdk 36, minSdk 31 | Đặt biến `ANDROID_HOME` (repo không có `local.properties`) |
| Android Gradle Plugin | 8.13.2 | Khai báo ở `build.gradle` gốc |
| Kotlin | 2.3.21 | Kèm plugin Compose |
| Compose BOM | 2026.06.01 | Compose 1.11.4, material3 1.4.0 |
| Node.js | 26 (đã dùng) | Chỉ cần cho `tools/` |
| `adb` | bản bất kỳ trong platform-tools | Cài APK và kiểm tra thiết bị |

Không nâng Compose BOM lên 2026.09.00 nếu chưa nâng AGP lên 9.1 và compileSdk lên 37; xem [LESSONS.md](LESSONS.md).

Build lần đầu cần có mạng để Gradle tải plugin và thư viện.

## 2. Build APK

```sh
export ANDROID_HOME=$HOME/Library/Android/sdk     # chỉnh theo máy của bạn
./gradlew :app:assembleDebug                      # APK: app/build/outputs/apk/debug/app-debug.apk
./gradlew :app:lintDebug                          # lint (abortOnError = true)
```

Đừng nối kết quả `gradlew` vào `tail` hoặc `head` để đọc mã thoát: pipe che mất exit code. Ghi log ra file rồi đọc mã thoát riêng.

Cấu hình đáng chú ý trong `app/build.gradle`:

- `applicationId` và `namespace`: `com.alittlewin.pianolink`.
- `androidResources { noCompress += ['pln'] }`: giữ file `.pln` không nén để đọc trực tiếp.
- `minifyEnabled false` cho bản release; repo chưa cấu hình ký phát hành (`*.keystore` nằm trong `.gitignore`).

### Ghép thêm kho nhạc cục bộ (`libraryOverlayDir`)

Nếu bạn có một thư mục kho nhạc riêng ngoài repo (cùng cấu trúc `catalog.json`, `scores/`, `notes/`, `midi/`), có thể ghép vào APK khi build mà không chỉnh sửa `app/src/main/assets/`:

```sh
./gradlew :app:assembleDebug -PlibraryOverlayDir=/path/to/extra-library
```

Hoặc khai báo trong `local.properties` ở thư mục gốc repo (file này đã nằm trong `.gitignore`):

```properties
libraryOverlayDir=/path/to/extra-library
```

Cơ chế hoạt động:

- Khi không truyền `libraryOverlayDir` (hoặc truyền rỗng `-PlibraryOverlayDir=` để tạm tắt giá trị trong `local.properties`), bản build dùng nguyên kho nhạc công khai trong `app/src/main/assets/library`.
- Khi có `libraryOverlayDir`, Gradle trộn `app/src/main/assets` với phần kho nhạc thư viện (`catalog.json`, `scores/`, `notes/`, `midi/`) từ thư mục overlay vào thư mục sinh tạm dưới `app/build/generated/`, gộp `catalog.json` theo từng `id` (mục trong overlay ghi đè mục trùng `id` và bổ sung mục mới), kiểm tra các đường dẫn file tham chiếu tồn tại, và vẫn giữ nguyên quy tắc `noCompress` cho mọi file `.pln`.
- Thư mục `learn/` (khóa học và `curriculum.json`) **luôn được giữ nguyên từ Git repo** và không bị ghi đè ngay cả khi thư mục overlay có chứa thư mục con `learn/`.
- Thư mục nguồn overlay chỉ được đọc, không bị sửa đổi; build sẽ báo lỗi rõ ràng nếu đường dẫn không tồn tại hoặc thiếu `catalog.json`.

## 3. Cài lên thiết bị

```sh
adb devices -l                                   # xác nhận đúng thiết bị
adb -s <SERIAL> install -r app/build/outputs/apk/debug/app-debug.apk
```

- Luôn dùng `adb -s <SERIAL>`, đặc biệt khi nhiều thiết bị đang kết nối.
- Với kết nối không dây, serial và cổng thay đổi mỗi lần bật lại; hãy nhận dạng lại bằng `adb devices -l` thay vì dùng giá trị cũ.
- Ghép đôi FP-30 trong cài đặt Bluetooth của Android, hoặc bấm **Kết nối** rồi **Ghép đôi** ngay trong app.

## 4. Pipeline kho nhạc

Chỉ cần khi bạn muốn thêm hoặc dựng lại thư viện. Bản công khai đã có sẵn kho nhạc đóng gói.

```sh
cd tools/score-pipeline
npm ci                          # cài verovio 6.4.1
node sync-verovio.mjs           # chép module WASM vào app/src/main/assets/web/verovio
node build-corpus.mjs           # dựng catalog.json, scores/, notes/, midi/
node verify-corpus.mjs          # kiểm tra chéo
node build-lessons.mjs          # dựng khóa học nhập môn
```

Lưu ý khi chạy:

- `build-corpus.mjs` đọc nguồn từ `data/corpus/raw/<kho>/...` và `imports/`, những thư mục **không có trong repo công khai** (xem [CORPUS-AND-LICENSES.md](CORPUS-AND-LICENSES.md)). Bạn cần tự đặt nguồn của mình vào đó.
- **Không truyền đối số** khi muốn ghi lại `catalog.json`: truyền một id (`node build-corpus.mjs <id>`) chỉ dựng thử và bỏ qua bước ghi.
- Dựng toàn bộ mất khoảng 2 phút. Khi chạy nền, hãy chuyển hướng log ra file thay vì pipe qua `tail`, vì `tail` làm mất dòng `DONE`.
- Mỗi `VerovioToolkit` phải `destroy()` sau từng file, nếu không bộ nhớ WASM rò rỉ và build lỗi sau khoảng 60 file.

Chạy test pipeline bằng file cụ thể (thư mục cho `node --test` lỗi `MODULE_NOT_FOUND`):

```sh
node --test test/lib.test.mjs test/lessons.test.mjs
```

## 5. Thử bản nhạc ngoài điện thoại

`score.html` chạy được trong trình duyệt để gỡ lỗi hiển thị:

```sh
cd app/src/main/assets
python3 -I -m http.server 8000
```

Mở trang `web/score.html`, rồi gọi `PL.load(id, '/library/scores/<id>.krn', hands)` và `PL.setActive(...)` trong console. Nhớ phá cache CSS khi sửa `score.css`.

## 6. Xuất bản repo công khai (dành cho người bảo trì)

Cây làm việc gốc chứa cả dữ liệu không được phép công bố. Script `scripts/export-public.py` tạo một bản sạch:

```sh
python3 scripts/export-public.py ../piano-link
```

Script chỉ chép mã nguồn, test, tài liệu và các mục thư viện có giấy phép cho phép phân phối lại (CC BY-NC-SA 4.0 và Public Domain), rồi ghi lại `catalog.json` tương ứng.
