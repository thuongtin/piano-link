# Đóng góp cho Piano Link

Cảm ơn bạn quan tâm. Vài quy ước ngắn để pull request dễ duyệt.

## Trước khi bắt đầu

- Đọc [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) và [docs/LESSONS.md](docs/LESSONS.md): nhiều lỗi khó đã được ghi lại ở đó.
- Mở issue trước nếu thay đổi lớn (giao thức, định dạng `.pln`, kho nhạc).

## Môi trường và kiểm tra

Xem [docs/BUILDING.md](docs/BUILDING.md) và [docs/TESTING.md](docs/TESTING.md). Trước khi gửi PR, chạy:

```sh
./tests/playback/run.sh && ./tests/midi/run.sh && ./tests/sysex/run.sh && ./tests/input/run.sh && ./tests/ui/run.sh
cd tools/score-pipeline && node --test test/lib.test.mjs test/lessons.test.mjs
./gradlew :app:assembleDebug :app:lintDebug
```

## Quy tắc quan trọng

1. **An toàn thiết bị.** Không thêm loại message gửi xuống đàn ngoài danh sách trong [docs/ROLAND-FP30.md](docs/ROLAND-FP30.md). Không scan, pair hay bond Bluetooth.
2. **Giấy phép dữ liệu.** Chỉ thêm bản nhạc cho phép phân phối lại và ghi đủ nguồn (xem [docs/CORPUS-AND-LICENSES.md](docs/CORPUS-AND-LICENSES.md)). Không đưa nhạc chép từ dịch vụ cấm phân phối lại.
3. **Không có bí mật.** Không commit serial thiết bị, địa chỉ IP, token, keystore hay đường dẫn cá nhân.
4. **Kèm test** cho logic Java và pipeline. Điều gì chỉ kiểm được với đàn thật thì nói rõ trong PR là đã thử hay chưa.
5. **Ghi bài học** vào `docs/LESSONS.md` khi sửa một lỗi khó chẩn đoán.

## Phong cách

- Code, tên biến, comment, log: tiếng Anh. Tài liệu: tiếng Việt có dấu hoặc tiếng Anh.
- Commit ngắn, nói rõ việc đã làm.
