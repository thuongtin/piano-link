# Kho piano cổ điển: mẫu thật và handoff

## Kết quả đã xác minh

Đã tải 4 MIDI thật cùng nguồn LilyPond và RDF của đúng edition, tổng 46.926 bytes nội dung nguồn. Cả 4 RDF ghi rõ `Public Domain`; không suy luận license từ tuổi tác phẩm. Không thay app, không nạp vào đàn.

| Piece ID | Tác phẩm | MIDI local | Duration | Events | Track gợi ý RH/LH |
| --- | --- | --- | --- | --- | --- |
| bach-bwv846-prelude1 | Bach BWV846 Prelude 1 | `data/research/samples/bach-bwv846-prelude1/wtk1-prelude1.mid` | 140 s | 1098 | 2 / 1 |
| brahms-op39-no15 | Brahms Waltz Op39 No15 | `data/research/samples/brahms-op39-no15/waltz-op39-15.mid` | 67.758571 s | 1440 | 1 / 2 |
| satie-gymnopedie1 | Satie Gymnopedie 1 | `data/research/samples/satie-gymnopedie1/gymnopedie_1.mid` | 141 s | 641 | 1 / 2 |
| chopin-op28-no7 | Chopin Prelude Op28 No7 | `data/research/samples/chopin-op28-no7/Chop-28-7.mid` | 24 s | 373 | 1 / 2 |

Các index track bắt đầu bằng 0; track 0 là control/conductor. Bach cố ý ngược thứ tự RH/LH so với 3 mẫu khác. Tất cả SMF1, PPQ384, parse thành công bằng `MidiFile.java` thật của app. Hash SHA256, URL gốc, byte size, từng file và track/channel/note inventory nằm trong `data/research/inventory.json`.

Chopin có Program Change 0 trên cả hai channel. Đây là source nguyên gốc, không phải bản đã sanitize cho đàn. Chưa quyết định chính sách phát Program Change/CC; không coi các sample đã sẵn sàng phát với setting không đổi.

## 4 nguồn đã kiểm tra trực tiếp

1. **MutopiaProject: phù hợp nhất cho mẫu MIDI + score public domain.** [Repository](https://github.com/MutopiaProject/MutopiaProject), [Bach edition](https://www.mutopiaproject.org/ftp/BachJS/BWV846/wtk1-prelude1/), [Brahms edition](https://www.mutopiaproject.org/ftp/BrahmsJ/O39/waltz-op39-15/), [Satie edition](https://www.mutopiaproject.org/ftp/SatieE/gymnopedie_1/), [Chopin edition](https://www.mutopiaproject.org/ftp/ChopinFF/O28/Chop-28-7/). Mỗi edition đã lưu MIDI, RDF license, LilyPond. Chopin đã lưu cả header.ly và paper-defs.ily; english.ly là thư viện chuẩn LilyPond. License kho không đồng nghĩa mọi edition cùng license; importer phải đọc RDF từng piece. Không có MusicXML tải sẵn trong các mẫu này.
2. **OpenScore:** API official hiện liệt kê Lieder và StringQuartets, không có `OpenScore/piano`. [Lieder README](https://github.com/OpenScore/Lieder#license-and-acknowledgement) ghi CC0 và có MuseScore sources, batch conversion sang MusicXML/MIDI bằng MuseScore CLI. Lieder là vocal + piano, không phải corpus solo piano. Không tải score cụ thể hoặc chuyển định dạng trong lượt này.
3. **DCMLab Mozart Piano Sonatas:** [README](https://github.com/DCMLab/mozart_piano_sonatas), [LICENSE](https://github.com/DCMLab/mozart_piano_sonatas/blob/main/LICENSE). Có MuseScore3 MSCX, notes/measures/harmony TSV và PDF; README xác định 18 sonatas, license CC BY-NC-SA4.0. Hữu ích nghiên cứu cá nhân/annotation nhưng không mặc định làm catalog app unrestricted. Chỉ lưu README/LICENSE evidence; không tải tác phẩm từ nguồn này.
4. **Humdrum Bach WTC:** [Repository](https://github.com/humdrum-tools/bach-wtc), README chỉ rõ Humdrum kern và các công cụ conversion. Repo nằm dưới `humdrum-tools`, không phải guess `humdrum-data/bach-wtc`. Chưa xác nhận explicit redistribution license cho encoding đã kiểm tra; không giữ score này trong bundle. Có thể phù hợp pipeline kern -> MEI/SVG/MIDI sau khi chốt license và test alignment.

`piano-midi.de` chưa đánh giá được nội dung license: HTTPS certificate-chain verification thất bại trong môi trường này. Không bỏ kiểm tra TLS và không tải MIDI từ site đó. Không dùng nguồn này làm căn cứ phân phối.

## Gợi ý tích hợp cho parent/Claude Code, chưa triển khai

- Catalog metadata: `id`, `title`, `composer`, `instrument`, `source_url`, `license`, `license_url`, `files[]` với `sha256`, notation format, duration và mapping status. Inventory hiện tại là input discovery, chưa phải API/schema runtime đã chốt.
- Browse/filter có thể dùng composer, title, solo-piano classification, duration, license và trạng thái score. Chưa có difficulty, key, MusicXML metadata được chuẩn hóa.
- Score renderer cần nguồn có staff/voice, nhịp, rests và measure identity; MIDI không giữ đủ semantics của bản nhạc. Cần một bước offline chuẩn hóa LilyPond thành định dạng renderer chấp nhận, cùng MIDI và timemap phát sinh từ chính score đó. Chưa chọn hoặc cài converter trong ownership này.
- Track không đồng nghĩa tay. Mapping trong inventory chỉ dựa label và PianoStaff của source. Satie có `change Staff`; Bach có đổi clef; không được split tay bằng middle C hoặc mặc định track1=RH.
- Highlight live phải map score note identity sang scheduler event/time theo tempo, repeats, ties, voices và pedal. Ghép theo pitch/time đơn thuần có collision ở unison/chord/repeats; cần kiểm chứng cả2 staff và scroll/highlight với playback clock thật.
- Sample SMF vẫn có MIDI program/controller events gốc. Parent quyết định lọc/giữ trước khi đưa vào app và đàn; corpus download không chứng minh hành vi phát an toàn hoặc âm thanh thực.

## Kiểm chứng và trạng thái dừng

Chạy `python3 data/research/verify_samples.py`: 4 actual SMF + size/hash + explicit per-edition license + app parser PASS. Output đã lưu tại `data/research/VERIFICATION.txt`. Script dùng javac/java17 trong temporary directory và tự xóa build; không sửa app. `data/research/fetch_samples.py` tái tải chỉ 4 pieces, mỗi file giới hạn 256 KiB; không clone corpus lớn.

Đã dừng mở rộng theo yêu cầu handoff. Không có file sample tải dở trong inventory; 4 piece đều đủ MIDI/RDF/LilyPond dependencies riêng. Chưa render score, chưa convert MusicXML/MEI, chưa có note timemap, chưa build catalog/app UI hoặc thử đàn. Evidence API/README nằm cùng `data/research/`; tree Mutopia 7 MiB đã thu gọn thành selection metadata để tránh giữ inventory thừa.

## Mở rộng 2026-11-14: Humdrum không ghi giấy phép

User yêu cầu thêm hàng trăm bài, dùng cá nhân. `build-corpus.mjs` thêm các repo sau (clone nông vào `data/corpus/raw/<repo>`):

| Repo | Ghi chú giấy phép | Xử lý |
|---|---|---|
| craigsapp/haydn-piano-sonatas | `!!!YEM` CC BY-NC-SA 4.0 trong từng file | như Mozart/Scarlatti/Joplin |
| craigsapp/beethoven-piano-sonatas, chopin-mazurkas, chopin-preludes, hummel-preludes, scriabin (Bryan Jacob Bell), chopin-humdrum-nifc (NIFC first editions) | không có LICENSE, README hay `!!!YEM` | nhãn `Bản số hóa chưa cấp phép`, `personalUse: true` |
| humdrum-tools/bach-wtc, inventions (David Huron 1994) | `!!!YEM: Rights to all derivative electronic formats reserved.` | như trên, attribution chép nguyên câu YEM |

Tác phẩm gốc đều thuộc phạm vi công cộng; bản số hóa thì không có giấy phép, nên chỉ nằm trong APK riêng của user, giống các bản MuseScore. Không phát hành APK hoặc file.

Quy tắc chọn bài:
- Bố cục khuông: chấp nhận hai spine không có `*staff` (Verovio đánh staff 1 từ spine phải nhất) và nhiều spine chia hai khối `*staff2 ... *staff1`. Bản 3-4 khuông (fugue/sinfonia open score) chưa hỗ trợ.
- NIFC có nhiều ấn bản mỗi tác phẩm: giữ ấn bản đầu tiên build được theo khóa `chopin-op<opus>-<no>`; bỏ tác phẩm đã lấy từ bản Sapp (mazurka, prelude Op. 28); bỏ bè thính phòng và bản hai đàn.
- `handProblem`: loại bài hai khuông trùng nốt (melody chép cho cả hai tay) và bài có cao độ trung bình tay phải thấp hơn tay trái quá 5 semitone (nhầm tay).
- Tên bài nguồn không giấy phép: ưu tiên `!!!rism-title`, sau đó OTL + `OPS`/`ONM`; Bach WTC đặt tên từ tên file vì có OTL chép nhầm.
