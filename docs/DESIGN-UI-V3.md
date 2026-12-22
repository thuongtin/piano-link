# Giao diện v3: Ngà và Mun

Trạng thái: đang dùng từ bản thiết kế lại ngày 22/12/2026. Mốc trước khi thiết kế lại: commit `feat: FP-30 pairing, volume sync and rhythm practice baseline`.

## 1. Điểm yếu của bản trước

Chụp trên emulator cỡ 1880x3008, 400 dpi (752 x 1203 dp), ngang và dọc.

| # | Màn hình | Vấn đề |
|---|----------|--------|
| 1 | Thư viện | Bốn hàng nút và chip trước bài đầu tiên. Ở chiều ngang chỉ còn thấy khoảng 5 hàng bài. |
| 2 | Thư viện | Ô tìm kiếm ở chiều dọc hẹp tới mức cắt chữ gợi ý ("Tìm bài, ..."). |
| 3 | Thư viện | Hình tròn viết tắt tên tác giả lặp lại ở mọi hàng, ngay dưới tiêu đề đã ghi tên tác giả. Nhãn "Sheet" cũng lặp ở gần như mọi bài. |
| 4 | Điều hướng | Học đàn, Đàn trực tiếp và Luyện theo nhịp nằm sau nút nhỏ ở góc. Muốn đổi chỗ phải quay lại Thư viện trước. |
| 5 | Mở app | Không có chỗ chơi tiếp bài đang dở hay học tiếp bài kế. Lần nào cũng bắt đầu bằng danh sách 776 bài xếp theo tên tác giả. |
| 6 | Player | Lỗi "Chưa thấy FP-30" màu đỏ luôn chiếm một hàng, kể cả khi chỉ muốn đọc bản nhạc. |
| 7 | Bài học | Các nút Nghe, Tập bị mờ khi chưa nối đàn. Các bước phải làm nằm dưới phần tùy chỉnh. |
| 8 | Đàn trực tiếp | Khối đỏ lớn khi chưa nối; bảng nhịp chen chúc trong cột 318 dp, có nút Bắt đầu nhưng không thấy được phách. |
| 9 | Bộ lọc | Gần 30 chip tác giả đẩy giọng, độ dài, giấy phép ra khỏi màn hình. |
| 10 | Chung | Chữ nhỏ (11 đến 12 sp) cho thông tin cần đọc từ ghế đàn. Nền xanh lá sẫm tách khỏi màu giấy của bản nhạc. Không chọn được sáng hay tối. |

## 2. Nguyên tắc

1. **Nhạc là nhân vật chính.** Khung app dùng màu trung tính, bản nhạc và bàn phím mới có màu.
2. **Đọc được từ ghế đàn.** Thông tin cần khi đang chơi từ 14 sp trở lên, nút chính cao từ 48 dp, nút Phát 64 dp.
3. **Mỗi việc hằng ngày cách màn hình chính một chạm:** chơi tiếp, học tiếp, tập nhịp, yêu thích.
4. **Không có nút mờ câm.** Nút chưa dùng được thì đổi thành việc cần làm (ví dụ "Nối đàn"), hoặc có dòng lý do ngay cạnh.
5. **Màu đỏ chỉ dành cho lỗi thật.** Chưa nối đàn là trạng thái bình thường, hiển thị trung tính.
6. **Header một hàng.** Nút Back, tiêu đề và hành động nằm chung hàng.

## 3. Điều hướng

Bốn nơi ngang hàng, luôn thấy: **Trang chủ, Thư viện, Học đàn, Đàn trực tiếp** (nhãn ngắn "Trực tiếp").

- Chiều ngang (rộng từ 840 dp): thanh dọc bên trái. Chiều dọc và máy hẹp: thanh dưới.
- Player mở toàn màn hình, không có thanh điều hướng. Back về đúng nơi đã mở.
- Thanh đang phát (mini player) nằm trên thanh điều hướng ở mọi nơi trừ Đàn trực tiếp.
- Đang luyện nhịp thì thanh điều hướng ẩn, bàn phím chiếm cả bề ngang.
- Nút trạng thái đàn và nút Cài đặt có ở header của cả bốn nơi.
- Back ở ba nơi còn lại về Trang chủ, Back ở Trang chủ thoát app.

## 4. Token

### Màu

Nền là ngà (sáng) và mun (tối), không ngả xanh. Màu nhấn là xanh nỉ đàn. Màu tay phải, tay trái và hai tay giữ nguyên vì người dùng đã quen và bản nhạc đang dùng.

| Vai trò | Sáng | Tối |
|---------|------|-----|
| Nền | `#FAF7F0` | `#121211` |
| Bề mặt 1 / 2 / 3 | `#F3EFE6` / `#ECE7DC` / `#E4DED1` | `#1B1B19` / `#232320` / `#2E2D2A` |
| Chữ chính / phụ | `#1C1B18` / `#57534A` | `#EDEAE2` / `#B9B4A8` |
| Nhấn | `#0E6552` | `#86D6BE` |
| Lỗi | `#B3261E` | `#FFB4AB` |
| Tay phải / tay trái / hai tay | `#1D5FD1` / `#C2410C` / `#7E3FB5` | `#5B9BFF` / `#FF9452` / `#C08BEA` |

Bản nhạc luôn là giấy ngà, kể cả ở nền tối: màu nốt đã được chọn trên nền giấy này.

### Chữ

Tiêu đề màn hình và tên bài dùng serif của hệ thống, gợi bản nhạc in. Mọi thứ còn lại dùng sans. Cỡ nhỏ nhất là 12 sp, chỉ cho nhãn phụ.

| Vai trò | Cỡ |
|---------|----|
| Tiêu đề màn hình, tên hợp âm | 28 sp serif |
| Tên bài ở thẻ lớn | 24 sp serif |
| Tiêu đề khối | 18 sp đậm vừa |
| Tên bài trong danh sách | 17 sp |
| Nội dung | 16 / 14 sp |
| Nhãn | 14 / 13 / 12 sp |

### Khoảng cách và hình

- Bậc 4, 8, 12, 16, 24, 32 dp. Lề màn hình 24 dp khi rộng từ 600 dp, 16 dp khi hẹp hơn.
- Bo góc: thẻ 20 dp, hàng trong danh sách 14 dp, chip và nút bo tròn.
- Vùng chạm tối thiểu 48 dp.

## 5. Từng màn hình

**Trang chủ (mới).** Ba thẻ việc: *Chơi tiếp* (bài mở gần nhất, có vị trí đang dở), *Học tiếp* (bài học kế và tiến độ), *Luyện theo nhịp* (BPM lần trước, chạm là chạy). Dưới là *Yêu thích* (chuyển qua lại bản nhạc và bài học) và *Mở gần đây*.

**Thư viện.** Chiều ngang: cột duyệt bên trái (Tất cả, Yêu thích, Gần đây, bộ sưu tập, tâm trạng, từng tác giả kèm số bài), danh sách bên phải. Chiều dọc: một hàng chip duy nhất, tác giả mở bằng bảng chọn. Tìm kiếm luôn đủ rộng. Hàng bài bỏ hình tròn viết tắt; chỉ ghi "Chỉ có MIDI" khi thiếu bản nhạc.

**Player.** Header một hàng; ở chiều dọc máy đếm nhịp nằm trong menu ba chấm để tên bài có chỗ, và khi chữ lớn thì nút đổi Bản nhạc / Piano roll xuống hàng riêng (`WindowSize.wideHeader`). Điều khiển gom một hàng ở chiều ngang, tốc độ chỉnh trực tiếp bằng nút trừ và cộng, âm lượng đàn mở bằng một chạm. Chưa nối đàn thì có nút "Nối đàn" trung tính. Nút danh sách mở bảng *Đổi bài nhanh* gồm Yêu thích, Gần đây và Bài học.

**Đàn trực tiếp và luyện theo nhịp.** Một thanh nhịp gọn: Bắt đầu/Dừng, BPM, số phách, phách đang chạy, nút mở mixer. Bấm Bắt đầu thì mixer tự gập để thấy trọn bàn phím, mở lại được khi đang chạy. Dưới 900 dp thanh nhịp chia hai hàng để chấm phách đủ to.

**Học đàn.** Chiều ngang: cột trái là 11 chặng kèm tiến độ, cột phải là bài của chặng đang chọn. Chiều dọc: danh sách gập mở. Bài học kế luôn ở đầu. Yêu thích và Gần đây là hai chip có số đếm ở đầu hàng lọc.

**Bài học.** Các bước đứng trước, tùy chỉnh đứng sau. Chưa nối đàn thì có một nút "Nối đàn" thay cho các nút mờ.

**Kết nối đàn.** Một bảng duy nhất, mở từ nút trạng thái ở mọi màn hình: trạng thái hiện tại, việc cần làm kế tiếp, tìm đàn, ghép đôi, âm lượng khi đã nối.

**Cài đặt (mới).** Sáng / tối / theo máy, kết nối đàn, hiển thị bản nhạc, đếm nhịp, độ trễ Bluetooth, người học, nguồn và giấy phép.

## 6. Tính năng thêm hoặc dời chỗ

| Tính năng | Lý do |
|-----------|-------|
| Trang chủ | Vào app là chơi tiếp hoặc học tiếp được, không phải tìm lại trong 776 bài. |
| Đổi bài nhanh trong Player | Yêu thích phải với tới được khi đang tập, không phải thoát ra Thư viện. |
| Lọc "Gần đây" ở Thư viện | Trước đây chỉ là một kiểu sắp xếp nằm trong menu. |
| Chọn sáng, tối, theo máy | Phòng tập ban đêm và ban ngày cần khác nhau, không phụ thuộc cài đặt máy. |
| Nhớ BPM, số phách và mixer của luyện nhịp | Trước đây mở lại app là về 80 BPM. |
| Bảng kết nối chung | Trước đây mỗi màn hình tự hiện một kiểu, và nút trạng thái không làm gì khi đã nối. |
| Màn hình Cài đặt | Gom các tùy chọn đang rải ở Player, Học đàn và menu ba chấm. Chỗ cũ trong Player và bài học vẫn còn. |
| Thanh đang phát có nút Phát | Chưa nối đàn thì nút này mở bảng kết nối, không bị mờ. |
| Máy đếm nhịp ở header Học đàn | Trước đây phải mở một bài mới thấy. |

| Dời chỗ | Trước | Nay |
|---------|-------|-----|
| Mở file MIDI | Menu ba chấm ở Thư viện | Nút "Mở file" ở header Thư viện |
| Nguồn và giấy phép | Menu ba chấm ở Thư viện | Cài đặt |
| Người học, đo độ trễ | Chip ở Học đàn | Nút người học ở header Học đàn; đo độ trễ ở Cài đặt |
| Lọc tác giả, tâm trạng | Hai hàng chip | Cột duyệt, bảng tác giả, bảng Bộ lọc |
| Dải truy cập nhanh ở Học đàn | Một hàng thẻ riêng | Chip "Yêu thích" và "Gần đây", khối Yêu thích ở Trang chủ, tab Bài học trong Đổi bài nhanh |
| Đếm vào một ô nhịp | Máy đếm nhịp | Bảng bài học và Cài đặt |
| Luyện theo nhịp | Nút mở bảng trong Đàn trực tiếp | Thanh nhịp luôn có ở Đàn trực tiếp, thẻ ở Trang chủ |

Vào Học đàn không còn làm mất bài kế tiếp đang chờ của danh sách phát; vào Đàn trực tiếp thì vẫn dừng danh sách.

## 7. Dữ liệu

Không đổi key hay định dạng cũ. Chỉ thêm key mới trong `library`: `theme_mode`, `rhythm_bpm`, `rhythm_beats`, `rhythm_piano`, `rhythm_click`. Bản cũ bỏ qua các key này nên cài ngược lại vẫn mở được.
