# Hướng dẫn sử dụng

## 1. Chuẩn bị

1. Bật FP-30, bật Bluetooth trên đàn theo hướng dẫn của Roland.
2. Ghép đôi FP-30 với điện thoại trong **Cài đặt Bluetooth của Android** như một thiết bị bình thường, hoặc bấm nút trạng thái đàn trong app: **Kết nối** để tìm đàn, rồi **Ghép đôi** nếu đàn chưa ghép.
3. Mở Piano Link và cấp quyền **Thiết bị ở gần (Bluetooth)** và **Thông báo** khi được hỏi.
4. Piano Link tự tìm FP-30 trong danh sách thiết bị đã kết nối hoặc đã ghép đôi. Nếu chưa kết nối, bài vẫn mở được nhưng chưa phát lên đàn.

Nếu thấy "GATT lỗi 133": thường do FP-30 đang nối với máy khác (đàn chỉ nhận một thiết bị BLE-MIDI tại một thời điểm), đang tắt hoặc ở xa. Ngắt máy kia, bật đàn rồi bấm **Kết nối** lại. App tự thử lại tối đa 2 lần.

## 2. Đi lại trong app

Bốn nơi ngang hàng, luôn có ở thanh điều hướng: **Trang chủ**, **Thư viện**, **Học đàn**, **Trực tiếp**. Nút trạng thái đàn và nút **Cài đặt** ở góc phải của cả bốn nơi.

- **Trang chủ**: chơi tiếp bài đang dở, học tiếp bài kế, chạy ngay luyện theo nhịp, danh sách yêu thích và bài mở gần đây.
- **Nút trạng thái đàn** ("Nối đàn", "FP-30"): mở bảng kết nối, gồm tìm đàn, ghép đôi, việc cần làm khi lỗi và âm lượng đàn khi đã nối.
- **Cài đặt**: sáng, tối hoặc theo máy; hiển thị bản nhạc; gõ nhịp và đếm vào; đo độ trễ Bluetooth; người học; nguồn và giấy phép.
- **Thanh đang phát** ở cuối màn hình đưa bạn về bài đang mở.

## 3. Thư viện

- **Duyệt**: chiều ngang có cột bên trái (yêu thích, mở gần đây, bộ sưu tập, tâm trạng, tác giả). Chiều dọc dùng hàng chip và bảng chọn tác giả.
- **Tìm kiếm** không phân biệt dấu và hoa thường.
- **Bộ lọc**: tác giả, giọng, độ dài, mật độ nốt, giấy phép, chỉ bài có bản nhạc, chỉ bài yêu thích, bài mở gần đây. Có 6 kiểu sắp xếp.
- **Yêu thích**: chạm biểu tượng trái tim ở hàng bài hoặc trong màn Phát. Bài yêu thích có ở Trang chủ, Thư viện và bảng **Đổi bài nhanh** của màn Phát.
- **Phát tất cả** và **Ngẫu nhiên**: phát đúng tập bài đang hiện theo bộ lọc. Ngẫu nhiên dùng một hoán vị nên không bài nào lặp. Hết bài tự mở bài tiếp, file lỗi bị bỏ qua. Mở tay bài khác hoặc bắt đầu luyện tập sẽ thoát danh sách phát.
- **Mở file MIDI** (ở đầu màn Thư viện): chọn file `.mid` từ bộ nhớ máy. Bản chỉ có MIDI không có nút chuyển Bản nhạc.

## 4. Màn hình Phát

| Điều khiển | Tác dụng |
|---|---|
| **Đổi bài nhanh** (biểu tượng danh sách) | Sang bài yêu thích, bài gần đây hoặc bài học mà không rời màn Phát |
| **Bản nhạc** / **Piano roll** | Chuyển giữa sheet và các thanh nốt rơi |
| Thanh vị trí | Kéo để tua; chạm vào ô nhịp trên sheet cũng tua |
| **Phải** / **Trái** | Bật hoặc tắt từng tay. Tay bị tắt không phát lên đàn |
| Tốc độ | 25 đến 200% |
| Lực nhấn | 25 đến 200% |
| Lặp A-B | Chọn đoạn để lặp |
| Pedal | Bật hoặc tắt các lệnh pedal trong bài |
| Âm lượng đàn | Chỉ ghi lên đàn khi bạn kéo thanh trượt |

Trên sheet, nốt tay phải màu xanh, tay trái màu cam; nốt đang phát đậm và có viền sáng. Bàn phím phía dưới sáng theo nốt đang phát; phím bạn đang giữ trên đàn hiện màu xanh nếu bài cũng có nốt đó lúc này, màu vàng nếu không.

Phát ở nền: thoát app hoặc tắt màn hình, bài vẫn phát; thông báo có Phát, Tạm dừng, Dừng và Bài tiếp. Gạt app khỏi danh sách gần đây sẽ dừng bài và nhả mọi nốt.

Mở lại một bài đang dở, app hiện banner **Tiếp tục từ m:ss** kèm nút **Phát từ đầu**.

Nếu mất kết nối giữa chừng, bài tạm dừng tại chỗ và nhả mọi nốt. Sau khi nối lại, bạn bấm Phát để tiếp tục; app không tự phát lại.

## 5. Đàn trực tiếp

**Luyện theo nhịp** nằm ngay trên màn này: bấm **Bắt đầu**, chỉnh BPM và số phách trên thanh nhịp, mở phần tùy chỉnh để đổi riêng âm lượng Nhịp và Piano. App nhớ các lựa chọn này.

Màn hình chỉ nhận, không gửi gì xuống đàn. Chơi trên FP-30 và xem:

- tên nốt, solfège và quãng; tên hợp âm (khi có nhiều cách đọc, app ưu tiên gốc là nốt bass rồi tới hợp âm đơn giản hơn);
- pedal Vang (CC 64), Giữ (CC 66) và Mềm (CC 67), có thanh mức cho nửa pedal;
- số nốt, lực nhấn cuối, vệt nốt bay lên trong 6 giây (tay trái màu cam, dưới Đô giữa);
- bàn phím tự nới theo quãng bạn đã đàn, hoặc cố định 88 phím.

## 6. Luyện tập

Bấm biểu tượng mũ tốt nghiệp ở màn Phát, chọn tay bạn sẽ đàn. App phát tay còn lại.

- **Chờ nốt**: đồng hồ dừng cho tới khi bạn bấm đủ phím của hợp âm hiện tại (thứ tự nào cũng được).
- **Theo nhịp**: đồng hồ chạy tự do; app chấm độ đúng nốt và độ đúng nhịp. Khi đang dừng, bấm bắt đầu sẽ đếm vào một ô nhịp.
- **Tăng tốc dần**: lượt lặp đạt từ 90% trở lên thì tăng tốc 5% cho tới 100%.
- **Đo độ trễ Bluetooth** (trong Cài đặt): khi bạn bấm Bắt đầu và không có gì đang phát, đàn chơi 12 nốt Đô quãng 6 ngắn cách nhau 750 ms; bạn bấm theo để app ước lượng độ trễ riêng của thiết bị và chấm sớm đi tương ứng.
- Phản hồi hiện ngay trên sheet: nốt đúng tô xanh; nốt sai vẽ đỏ đúng cao độ bạn bấm; nốt giữ ngắn tô tím.
- Cuối lượt có hộp kết quả (nói "hay trễ" hoặc "hay sớm") và lịch sử trong sheet Thông tin (30 lượt gần nhất mỗi bài).

## 7. Học đàn

Mở **Học đàn**: 95 bài trong 11 giai đoạn, từ làm quen phím đàn, đọc nốt, trường độ và nhịp, hai tay, tới pedal và các bản cầu nối.

Mỗi bài có các bước tuần tự: nghe, từng tay chờ nốt, hai tay chờ nốt, hai tay đúng nhịp. Qua một bước khi hoàn thành trọn lượt theo điều kiện của bước đó.

Hệ thống sao:

| Sao | Điều kiện |
|---|---|
| 1 | Đúng 90% nốt |
| 2 | Chế độ nhịp, đúng 80% nốt, 60% đúng nhịp, tốc độ từ 75% |
| 3 | Chế độ nhịp, đúng 90% nốt, 80% đúng nhịp, tốc độ 100% |

Bài tính là đã học từ 2 sao và mở bài tiếp theo. Chỉ lượt chạy trọn vẹn với đủ các tay của bài mới được tính; vòng lặp không tính.

- **Ôn tập hôm nay** liệt kê bài tới hạn ôn theo lịch 1, 3, 7, 14, 30 ngày; dưới 2 sao thì đặt lại về 1 ngày.
- **Bài đọc nốt**: trong lúc tập, bàn phím không sáng nốt, không có số ngón; bong bóng gợi ý chỉ nói cao hơn hay thấp hơn.
- **Bài pedal**: app đọc CC 64 từ đàn (chỉ đọc) và kiểm tra bạn đổi pedal đúng lúc đổi ô nhịp.
- **Nhiều học viên**: mỗi học viên có tiến trình riêng; xóa học viên (trừ người đầu tiên) sẽ xóa dữ liệu của họ sau khi xác nhận.
- **Metronome và đếm nhịp** phát ra loa điện thoại. Metronome của FP-30 được đọc khi mở sheet và chỉ được ghi khi bạn bấm một điều khiển, sau đó đọc lại để xác nhận.

## 8. Câu hỏi thường gặp

**Bài phát nhưng đàn không kêu?** Kiểm tra đàn có đang kết nối với Piano Link (nút trạng thái đàn ở góc phải trên cùng) và âm lượng đàn không bằng 0.

**Sheet có ô vuông ở chỗ tên hợp âm hoặc dấu tempo?** Đó là lỗi font đã được xử lý từ bản 0.2.0 trở đi; hãy cập nhật.

**Tôi có thể dùng với đàn khác ngoài FP-30 không?** Chưa được kiểm thử; phần SysEx âm lượng và metronome dành riêng cho FP-30.
