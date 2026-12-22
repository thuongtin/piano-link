# Nghiệm thu Luyện theo nhịp

**Đường vào:** Trang chủ → thẻ Luyện theo nhịp (chạy luôn), hoặc Trực tiếp → **Bắt đầu** trên thanh nhịp. Máy đếm nhịp dùng được khi chưa nối đàn. Để nhận phím, bấm **Nối đàn** ở góc phải trên cùng và dùng luồng hiện có. Dùng nút âm lượng vật lý để tự hạ tiếng đàn, không đổi thiết lập MIDI của đàn. Chọn loa Pad hoặc tai nghe có dây để đo; báo riêng nếu thử đầu ra Bluetooth.

## Kiểm tra trên Xiaomi Pad Mini + FP-30

0. Khi chưa nối đàn, bấm **Bắt đầu** và nghe click. Bấm **Kết nối**; click tiếp tục khi đang tìm đàn và phím có tiếng khi đã nối. Khi mất link đang sẵn sàng, phiên dừng; có thể nhấn **Bắt đầu** lại để chỉ nghe click.
1. Mở **Tùy chỉnh**, đổi preset và âm lượng, gõ phím trước khi bấm **Bắt đầu**: Pad phải im. Sau khi bấm **Bắt đầu**, kiểm tra bàn phím, phách, BPM, hai thanh âm lượng và nút **Dừng** vẫn thấy. Mở/thu gọn tùy chỉnh và xoay dọc/ngang khi đang chạy; phiên và BPM được giữ nguyên. Thử 60/80/100/120 và BPM lẻ (137), phách 1/2/3/4/6; phách 6 nhấn ở 1 và 4. Khi đổi tempo hoặc số phách, nhịp mới bắt đầu ở xung kế tiếp, không chèn tiếng gõ ngay cạnh xung cũ.
2. Giữ hợp âm, thả từng phím, gõ nhẹ/mạnh, giữ/thả pedal CC64. Phím thả khi đạp pedal còn ngân nếu đàn gửi CC64, nhả pedal thì tắt dần. Thử phím lặp, quãng trầm/cao và hợp âm dày. Tiếng piano là tổng hợp tại chỗ, không phải mẫu FP-30.
3. Đưa từng thanh **Nhịp** và **Piano** về 0, rồi tăng lại: chỉ bus tương ứng đổi. Sau khi kết nối ổn định và không dùng điều khiển đàn khác, so capture chiều app → đàn trước/sau Start/Stop, đổi mọi thiết lập local, đánh phím/pedal. Không được có ghi MIDI/CC/SysEx do chế độ; chức năng ghép đôi, âm lượng và metronome riêng của đàn giữ nguyên.
4. Khi đang giữ nốt và pedal, thử từng ca: **Dừng**, quay lại Thư viện bằng nút Back hoặc mũi tên, Home, ngắt BLE rồi nối lại, và app khác giành audio focus (kể cả yêu cầu duck). Phải dừng click và tiếng piano; không tự chạy lại sau reconnect, trở về app hay được trả focus. Bấm lại **Bắt đầu** và xác nhận không còn nốt/pedal từ phiên trước.
5. Tắt Internet (giữ Bluetooth), lặp lại 1 và 2. Xác nhận không cần bản nhạc hay tải thêm dữ liệu.

## Đo độ trễ và drift

- Để đo đầu-cuối, thu chung một đồng hồ microphone/recorder ở 48 kHz: tiếng chạm phím (hoặc trigger được đồng bộ) và onset loa Pad. Bỏ tiếng nhịp bằng thanh riêng, chọn phím/tư thế cố định và lấy ít nhất 30 lần, báo p50/p95/max và đường ra âm thanh. Tiếng chạm phím là proxy cơ học, không phải timestamp BLE. Nếu dùng thiết bị thu hai kênh, dùng sensor phím + audio out để giảm nhầm onset.
- Tắt tiếng piano, thu 5 phút ở 137 BPM, bỏ khoảng khởi động, ghép từng onset click. Báo số nhịp thiếu/thừa, jitter p95 của khoảng cách onset, drift ms/phút so với recorder, và phiên bản Android. Đối chiếu log tag `PianoLinkRhythm` (`sampleRate`, `bufferFrames`, `underruns` khi dừng). Độ sâu buffer không phải độ trễ đầu-cuối; clock của recorder và Pad có thể lệch nhau.
- `bash tests/rhythm/run.sh` kiểm frame clock, PCM, polyphony, sustain, gain và fencing của hàng đợi phiên. Benchmark là thời gian xử lý PCM trên máy dev, không đo BLE, loa, interrupt/focus của Android hoặc chất lượng tiếng trên Pad. Không dùng drift logic của test để suy ra drift đầu ra vật lý.

Âm piano và click được tổng hợp từ mã nguồn của repo, theo license của repo, không đóng gói sample, bài nhạc hoặc tài nguyên bên ngoài cho chế độ này.

## A/B offline

`tests/rhythm/RhythmAudioFixture.java` tạo một MIDI gốc, rồi render cùng tệp thành WAV mono PCM 16-bit qua mixer trước/sau. Fixture gồm hợp âm thường, velocity thay đổi, nốt lặp có pedal, và 48 nốt trùng phách mạnh. So sánh peak, số mẫu chạm biên PCM và sai số sample ngay thời điểm thay voice so với một render không thay voice. Nghe hai bản ở cùng mức playback; PCM host không đi qua BLE, AudioTrack hay loa Pad.

### Đo mức Piano 100%

**Lực** là velocity MIDI Note On thô (1–127), không phải phần trăm âm lượng. Thanh **Piano** đặt gain tổng hợp trước đường bảo vệ đỉnh; thanh **Nhịp** độc lập. Âm ra theo định tuyến media Android, không đổi volume hệ thống hoặc FP-30.

Tạo MIDI gốc bằng `RhythmAudioFixture level-midi <path.mid>`, rồi render bằng `RhythmAudioFixture level-render <path.mid> <path.wav>`. Hai nốt C4 velocity 99/100 có click tắt; click bật trước phần hợp âm đạp pedal và cụm 48 voice cùng pha. So sánh từng cửa sổ bằng RMS dBFS, peak dBFS, số mẫu chạm rail và LUFS tích hợp K-weighting. Các WAV này chỉ đo tín hiệu số trước AudioTrack; cần nghe lại qua loa Pad ở cùng mức media để xác nhận độ to thực.
