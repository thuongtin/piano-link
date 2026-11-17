# Kho nhạc và giấy phép

Piano Link đóng gói sẵn một thư viện bản nhạc trong `app/src/main/assets/library`. Tài liệu này nói rõ thư viện đến từ đâu, mỗi phần dùng giấy phép nào và những gì **không** nằm trong repo công khai.

## 1. Nội dung của bản công khai

| Nguồn | Số mục | Định dạng | Giấy phép |
|---|---|---|---|
| Craig Stuart Sapp, Humdrum (Mozart, Haydn, Scarlatti, Joplin) | 203 | `**kern` đã dàn trang, kèm `.pln` | CC BY-NC-SA 4.0 |
| Mutopia Project | 4 | MIDI | Public Domain |
| Khóa học nhập môn (`learn/`) | 95 bài | bản nhạc ngắn do dự án tự soạn | cùng giấy phép mã nguồn (MIT) |

Phân bố 203 bản Humdrum: Mozart 69, Scarlatti 65, Joplin 46, Haydn 23.

Mỗi mục trong `catalog.json` ghi nguồn gốc đầy đủ: `license`, `licenseUrl`, `attribution`, `provider`, `sourceUrl`, hash SHA-256 và kích thước của từng file (`score`, `notes`, `midi`). Màn hình **Giới thiệu** trong app hiển thị thông tin này.

## 2. Điều khoản CC BY-NC-SA 4.0

Phần dữ liệu Humdrum được phát hành theo CC BY-NC-SA 4.0:

- **BY**: giữ nguyên ghi công (đã có trong `attribution` của từng mục).
- **NC**: không dùng cho mục đích thương mại.
- **SA**: sản phẩm phái sinh phải dùng cùng giấy phép.

Vì vậy **thư mục `app/src/main/assets/library/scores` và `notes` mang giấy phép CC BY-NC-SA 4.0**, riêng biệt với mã nguồn (MIT). Xem [LICENSE](../LICENSE) và [THIRD_PARTY_NOTICES.md](../THIRD_PARTY_NOTICES.md).

## 3. Những gì không có trong repo

Cây làm việc của dự án còn chứa các tài nguyên không được phép phân phối lại, và chúng đã bị loại khỏi bản công khai bằng `scripts/export-public.py`:

- Bản số hóa nhạc cổ điển chưa rõ giấy phép phân phối lại.
- Bản nhạc cá nhân được lưu từ dịch vụ bên thứ ba chỉ cho phép dùng cá nhân.
- Các thư mục nguồn thô `data/` và `imports/`.
- Tài nguyên trích từ ứng dụng của nhà sản xuất đàn dùng để đối chiếu giao thức.

Hệ quả: bản công khai có ít bản nhạc hơn bản dùng cá nhân. Một số bài của khóa học trỏ tới bản nhạc không còn trong thư viện thì tự ẩn nhờ `Curriculum.available()`; script xuất in ra số bài bị ẩn. Ứng dụng vẫn build và chạy bình thường.

## 4. Thêm nhạc của riêng bạn

Có hai cách:

1. **Trong app**: dùng nút **Thêm MIDI** để chọn file `.mid` từ máy. File được lưu cục bộ, không rời khỏi thiết bị.
2. **Qua pipeline**: đặt nguồn của bạn vào `data/corpus/raw/<kho>/` (Humdrum `**kern` hoặc MusicXML) và chạy `node build-corpus.mjs` (xem [BUILDING.md](BUILDING.md)). Hãy tự kiểm tra giấy phép của nguồn; với nhạc chỉ dùng cá nhân, đặt `personal: true` để `build-corpus.mjs` đánh dấu "không phân phối lại", và đừng đưa kết quả vào repo công khai.

## 5. Quy ước khi đóng góp dữ liệu

- Chỉ nhận bản nhạc có giấy phép cho phép phân phối lại (CC BY, CC BY-SA, CC BY-NC-SA, CC0, Public Domain), kèm đường dẫn nguồn.
- Ghi đủ `license`, `licenseUrl`, `attribution`, `sourceUrl` trong catalog.
- Không đưa nội dung chép từ dịch vụ có điều khoản cấm phân phối lại.
