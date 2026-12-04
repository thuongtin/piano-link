// Curriculum for the "Học đàn" section. All exercises are written here or generated
// from standard technique (scales, arpeggios, cadences). Tunes are traditional or
// public-domain melodies; Hanon No. 1 is from "Le Pianiste virtuose" (1873, public domain).

import { voice, note, key, degree, pitch, midi, scaleFingering, SCALE_THUMBS, chromaticFinger, transposePitch, keyName } from './lessons-lib.mjs';

const C = key('c');

const lesson = (id, title, goal, tips, music) => ({ id, title, goal, tips, k: C, meter: '4/4', bpm: 72, ...music, rh: typeof music.rh === 'string' ? voice(music.rh) : music.rh, lh: typeof music.lh === 'string' ? voice(music.lh) : music.lh });
const piece = (libraryId, title, goal, tips) => ({ id: `piece-${libraryId}`, libraryId, title, goal, tips });

/** Equal notes followed by a longer final note. */
function run(recip, pitches, fingers, lastRecip) {
  return pitches.map((p, i) => note(i === pitches.length - 1 ? lastRecip : recip, p, [fingers[i]]));
}
const upDown = (list) => [...list, ...list.slice(0, -1).reverse()];
const times = (n, events) => Array.from({ length: n }, () => events).flat();

// ---- Stage 1: first steps ----

const RH_FIVE = '4c4:1 d4:2 e4:3 f4:4 | 2g4:5 g4:5 | 4g4:5 f4:4 e4:3 d4:2 | 1c4:1 |';
const LH_FIVE = '4c3:5 d3:4 e3:3 f3:2 | 2g3:1 g3:1 | 4g3:1 f3:2 e3:3 d3:4 | 1c3:5 |';
const RH_SKIPS = '4c4:1 e4:3 d4:2 f4:4 | e4:3 g4:5 2e4:3 | 4g4:5 e4:3 f4:4 d4:2 | e4:3 c4:1 2c4:1 | 4c4:1 e4:3 g4:5 e4:3 | c4:1 e4:3 2g4:5 | 4g4:5 e4:3 c4:1 e4:3 | 1c4:1 |';
const LH_SKIPS = '4c3:5 e3:3 d3:4 f3:2 | e3:3 g3:1 2e3:3 | 4g3:1 e3:3 f3:2 d3:4 | e3:3 c3:5 2c3:5 | 4c3:5 e3:3 g3:1 e3:3 | c3:5 e3:3 2g3:1 | 4g3:1 e3:3 c3:5 e3:3 | 1c3:5 |';

const basics = [
  lesson('basics-rh-cde', 'Tay phải: Đô, Rê, Mi', 'Làm quen ba nốt đầu tiên bằng ngón 1, 2, 3 của tay phải.', [
    'Ngón tay được đánh số từ 1 (ngón cái) đến 5 (ngón út) ở cả hai tay.',
    'Tìm Đô giữa: phím trắng nằm ngay bên trái nhóm hai phím đen ở giữa đàn.',
    'Giữ cổ tay ngang mặt phím, các ngón cong tự nhiên như đang cầm một quả bóng nhỏ.',
  ], { bpm: 60, rh: '4c4:1 d4:2 e4:3 d4:2 | c4:1 d4:2 2e4:3 | 4e4:3 d4:2 c4:1 d4:2 | 1c4:1 | 4c4:1 c4:1 d4:2 d4:2 | e4:3 e4:3 2d4:2 | 4e4:3 d4:2 c4:1 d4:2 | 1c4:1 |' }),
  lesson('basics-rh-five', 'Tay phải: thế tay năm ngón', 'Đặt năm ngón lên năm phím Đô, Rê, Mi, Fa, Sol và đi lên rồi đi xuống.', [
    'Mỗi ngón giữ một phím, không nhấc cả bàn tay khi đổi nốt.',
    'Nhấc ngón cũ đúng lúc ngón mới chạm phím để tiếng đàn liền nhau.',
    'Ngón 4 và 5 thường yếu hơn: đàn chậm và đều, không cần mạnh.',
  ], { bpm: 60, rh: times(2, voice(RH_FIVE)) }),
  lesson('basics-lh-five', 'Tay trái: thế tay năm ngón', 'Tay trái đàn năm nốt Đô đến Sol ở quãng thấp, bắt đầu bằng ngón út.', [
    'Ở tay trái, ngón 5 (ngón út) nằm ở nốt thấp nhất, ngón 1 (ngón cái) ở nốt cao nhất.',
    'Nhìn khóa Fa ở khuông dưới: đó là khuông của tay trái.',
    'Thả lỏng vai và khuỷu tay, không gồng ngón út.',
  ], { bpm: 60, lh: times(2, voice(LH_FIVE)) }),
  lesson('basics-rh-skips', 'Tay phải: bước liền và bước nhảy', 'Phân biệt đi liền bậc (sang phím kế bên) và nhảy quãng ba (bỏ qua một phím).', [
    'Bước nhảy quãng ba dùng cách ngón: 1 sang 3, 2 sang 4, 3 sang 5.',
    'Trên khuông nhạc, bước liền đi từ dòng sang khe; bước nhảy đi từ dòng sang dòng hoặc khe sang khe.',
    'Giữ bàn tay yên trong thế năm ngón, chỉ ngón tay chuyển động.',
  ], { bpm: 66, rh: RH_SKIPS }),
  lesson('basics-lh-skips', 'Tay trái: bước liền và bước nhảy', 'Lặp lại bài bước nhảy cho tay trái.', [
    'Tay trái nhảy quãng ba bằng ngón 5 sang 3, 4 sang 2, 3 sang 1.',
    'Đàn chậm hơn tay phải nếu cần: đều nhịp quan trọng hơn nhanh.',
  ], { bpm: 66, lh: LH_SKIPS }),
  lesson('basics-both-alternate', 'Hai tay luân phiên', 'Tay phải đàn một ô nhịp, tay trái trả lời ở ô nhịp kế tiếp; hai ô nhịp cuối hai tay đàn cùng nhau.', [
    'Đặt sẵn cả hai tay vào thế năm ngón trước khi bắt đầu.',
    'Khi một tay nghỉ, giữ tay đó chờ trên phím, không rút về.',
    'Đếm thầm 1, 2, 3, 4 trong cả ô nhịp nghỉ.',
  ], { bpm: 63,
    rh: '4c4:1 d4:2 e4:3 f4:4 | 1r | 4g4:5 f4:4 e4:3 d4:2 | 1r | 4c4:1 e4:3 g4:5 e4:3 | 1r | 2c4:1 e4:3 | 1c4:1 |',
    lh: '1r | 4c3:5 d3:4 e3:3 f3:2 | 1r | 4g3:1 f3:2 e3:3 d3:4 | 1r | 4c3:5 e3:3 g3:1 e3:3 | 2c3:5 g3:1 | 1c3:5 |' }),
  lesson('basics-both-contrary', 'Hai tay ngược chiều', 'Hai tay đi ngược hướng nhau nhưng dùng cùng số ngón.', [
    'Ngược chiều dễ hơn song song vì hai tay dùng cùng ngón: 1 với 1, 2 với 2. Bài kế tiếp sẽ là song song.',
    'Tay phải đặt ngón 1 ở Đô giữa, tay trái đặt ngón 1 ở Sol bên dưới.',
  ], { bpm: 56,
    rh: '4c4:1 d4:2 e4:3 f4:4 | 1g4:5 | 4g4:5 f4:4 e4:3 d4:2 | 1c4:1 | 4c4:1 e4:3 d4:2 f4:4 | 2e4:3 g4:5 | 4g4:5 f4:4 e4:3 d4:2 | 1c4:1 |',
    lh: '4g3:1 f3:2 e3:3 d3:4 | 1c3:5 | 4c3:5 d3:4 e3:3 f3:2 | 1g3:1 | 4g3:1 e3:3 f3:2 d3:4 | 2e3:3 c3:5 | 4c3:5 d3:4 e3:3 f3:2 | 1g3:1 |' }),
  lesson('basics-both-parallel', 'Hai tay song song', 'Hai tay cùng đàn một giai điệu, cách nhau một quãng tám.', [
    'Khó hơn ngược chiều: hai tay dùng số ngón khác nhau, tay phải bắt đầu bằng ngón 1, tay trái bằng ngón 5.',
    'Tập riêng từng tay cho thuộc rồi mới ghép hai tay.',
    'Nghe xem hai nốt có vang lên cùng lúc không; nếu lệch thì giảm tốc độ.',
  ], { bpm: 56, rh: times(2, voice(RH_FIVE)), lh: times(2, voice(LH_FIVE)) }),
];

// ---- Stage 2: rhythm ----

const rhythmLater = [
  lesson('rhythm-sixteenths', 'Móc kép', 'Chia một phách thành bốn nốt móc kép đều nhau.', [
    'Đếm "một-ơ-và-ơ" cho bốn nốt trong một phách.',
    'Bắt đầu ở tốc độ rất chậm; chỉ tăng khi bốn nốt đã đều nhau.',
  ], { meter: '2/4', bpm: 56, rh: '8c4:1 16d4:2 d4:2 8e4:3 16f4:4 f4:4 | 4g4:5 g4:5 | 16g4:5 f4:4 e4:3 d4:2 8c4:1 e4:3 | 2c4:1 | 16c4:1 d4:2 e4:3 f4:4 4g4:5 | 16g4:5 f4:4 e4:3 d4:2 4c4:1 | 16c4:1 d4:2 e4:3 f4:4 g4:5 f4:4 e4:3 d4:2 | 2c4:1 |' }),
  lesson('rhythm-six-eight', 'Nhịp 6/8', 'Sáu nốt móc đơn chia thành hai nhóm ba: cảm nhận hai phách lớn mỗi ô nhịp.', [
    'Đếm 1 2 3, 4 5 6 và nhấn vào 1 và 4. Máy đếm nhịp gõ từng nốt móc đơn; mỗi ô nhịp có hai phách lớn.',
    'Nốt đen chấm dôi bằng trọn một nhóm ba móc đơn.',
  ], { meter: '6/8', bpm: 96, rh: '4c4:1 8d4:2 4e4:3 8f4:4 | 4.g4:5 e4:3 | 8g4:5 f4:4 e4:3 f4:4 e4:3 d4:2 | 2.c4:1 | 8c4:1 e4:3 g4:5 g4:5 e4:3 c4:1 | 4d4:2 8e4:3 4.f4:4 | 8g4:5 f4:4 e4:3 4d4:2 8d4:2 | 2.c4:1 |' }),
];

// ---- Stage 3: first tunes ----

const ODE_RH = '4e4:3 e4:3 f4:4 g4:5 | g4:5 f4:4 e4:3 d4:2 | c4:1 c4:1 d4:2 e4:3 | 4.e4:3 8d4:2 2d4:2 | 4e4:3 e4:3 f4:4 g4:5 | g4:5 f4:4 e4:3 d4:2 | c4:1 c4:1 d4:2 e4:3 | 4.d4:2 8c4:1 2c4:1 |';
const MARY_RH = '4e4:3 d4:2 c4:1 d4:2 | e4:3 e4:3 2e4:3 | 4d4:2 d4:2 2d4:2 | 4e4:3 g4:5 2g4:5 | 4e4:3 d4:2 c4:1 d4:2 | e4:3 e4:3 e4:3 e4:3 | d4:2 d4:2 e4:3 d4:2 | 1c4:1 |';
const TWINKLE_A = '4c4:1 c4:1 g4:4 g4:4 | a4:5 a4:5 2g4:4 | 4f4:4 f4:4 e4:3 e4:3 | d4:2 d4:2 2c4:1 |';
const TWINKLE_B = '4g4:5 g4:5 f4:4 f4:4 | e4:3 e4:3 2d4:2 |';
const TWINKLE_RH = `${TWINKLE_A} ${TWINKLE_B} ${TWINKLE_B} ${TWINKLE_A}`;
const JINGLE_A = '4e4:3 e4:3 2e4:3 | 4e4:3 e4:3 2e4:3 | 4e4:3 g4:5 4.c4:1 8d4:2 | 1e4:3 | 4f4:4 f4:4 4.f4:4 8f4:4 | 4f4:4 e4:3 e4:3 8e4:3 e4:3 |';
const JINGLE_RH = `${JINGLE_A} 4e4:3 d4:2 d4:2 e4:3 | 2d4:2 g4:5 | ${JINGLE_A} 4g4:5 g4:5 f4:4 d4:2 | 1c4:1 |`;

// Each rhythm lesson is followed by tunes that use it.
const rhythm = [
  lesson('rhythm-values', 'Nốt tròn, nốt trắng, nốt đen', 'Giữ đúng độ dài: nốt tròn 4 phách, nốt trắng 2 phách, nốt đen 1 phách.', [
    'Bật gõ nhịp và đếm thành tiếng 1, 2, 3, 4 theo tiếng gõ.',
    'Nốt tròn giữ phím đủ cả 4 tiếng gõ rồi mới nhấc.',
    'Chọn chế độ "Theo nhịp" để ứng dụng chấm bạn đàn sớm hay muộn.',
  ], { bpm: 66, rh: '1c4:1 | 2d4:2 e4:3 | 4f4:4 f4:4 f4:4 f4:4 | 1g4:5 | 2g4:5 f4:4 | 4e4:3 e4:3 d4:2 d4:2 | 2c4:1 d4:2 | 1c4:1 |' }),
  lesson('tune-mary', 'Mary Had a Little Lamb', 'Giai điệu đầu tiên, chủ yếu với ba ngón 1, 2, 3; ngón 5 chỉ dùng cho nốt Sol.', [
    'Tay phải giữ nguyên thế năm ngón Đô đến Sol trong cả bài.',
    'Nghe mẫu trước một lần để nhớ giai điệu rồi mới đàn.',
  ], { bpm: 84, rh: MARY_RH }),
  lesson('rhythm-three-four', 'Nhịp 3/4', 'Mỗi ô nhịp có 3 phách, phách đầu mạnh hơn hai phách sau.', [
    'Đếm 1, 2, 3 và nhấn nhẹ vào phách 1 như nhịp điệu van-xơ.',
    'Nốt trắng chấm dôi kéo dài đủ 3 phách, tức trọn một ô nhịp.',
  ], { meter: '3/4', bpm: 84, rh: '4c4:1 e4:3 g4:5 | 2.e4:3 | 4d4:2 f4:4 g4:5 | 2.e4:3 | 4g4:5 f4:4 e4:3 | 2f4:4 4d4:2 | 4e4:3 d4:2 d4:2 | 2.c4:1 |' }),
  lesson('tune-au-clair', 'Au clair de la lune', 'Dân ca Pháp, đi liền bậc trong ba nốt đầu.', [
    'Ba nốt Đô liên tiếp dùng cùng ngón 1: nhấc nhẹ ngón giữa các lần nhấn.',
    'Nốt trắng giữ đủ hai phách.',
  ], { bpm: 80, rh: times(2, voice('4c4:1 c4:1 c4:1 d4:2 | 2e4:3 d4:2 | 4c4:1 e4:3 d4:2 d4:2 | 1c4:1 |')) }),
  lesson('rhythm-rests', 'Dấu lặng', 'Nghỉ cũng là một phần của nhịp: nhấc tay đúng lúc và đếm qua chỗ nghỉ.', [
    'Ở dấu lặng, nhấc ngón khỏi phím nhưng giữ tay tại chỗ.',
    'Tiếp tục đếm trong lúc nghỉ để vào lại đúng phách.',
  ], { bpm: 66, rh: '4c4:1 r e4:3 r | g4:5 r 2r | 4g4:5 f4:4 r d4:2 | 2c4:1 r | 4c4:1 e4:3 r g4:5 | r f4:4 e4:3 r | 8c4:1 d4:2 4e4:3 r d4:2 | 2c4:1 r |' }),
  lesson('tune-lightly-row', 'Lightly Row (Hänschen klein)', 'Dân ca Đức với nhiều bước nhảy quãng ba giữa ngón 5, 3 và 1.', [
    'Chuẩn bị sẵn ngón 5 trên Sol trước khi bắt đầu.',
    'Ô nhịp 7 nhảy Đô, Mi, Sol: đó chính là hợp âm Đô trưởng rải ra.',
  ], { bpm: 88, rh: '4g4:5 e4:3 2e4:3 | 4f4:4 d4:2 2d4:2 | 4c4:1 d4:2 e4:3 f4:4 | g4:5 g4:5 2g4:5 | 4g4:5 e4:3 2e4:3 | 4f4:4 d4:2 2d4:2 | 4c4:1 e4:3 g4:5 g4:5 | 1c4:1 |' }),
];

const tunes = [
  lesson('rhythm-eighths', 'Móc đơn', 'Chia đôi một phách: hai nốt móc đơn bằng một nốt đen.', [
    'Đếm "một và, hai và, ba và, bốn và": nốt móc đơn rơi vào cả số lẫn chữ "và".',
    'Giữ tiếng gõ nhịp làm phách chính, không tăng tốc khi gặp nốt ngắn.',
  ], { bpm: 63, rh: '4c4:1 8d4:2 d4:2 4e4:3 8f4:4 f4:4 | 4g4:5 8f4:4 f4:4 2e4:3 | 8c4:1 d4:2 e4:3 f4:4 4g4:5 g4:5 | 8g4:5 f4:4 e4:3 d4:2 2c4:1 | 4e4:3 8d4:2 c4:1 4d4:2 8e4:3 f4:4 | 4g4:5 8e4:3 e4:3 2c4:1 | 8c4:1 e4:3 d4:2 f4:4 e4:3 g4:5 4f4:4 | 8e4:3 d4:2 c4:1 d4:2 2c4:1 |' }),
  lesson('tune-twinkle', 'Twinkle, Twinkle, Little Star', 'Giai điệu có nốt La nằm ngoài thế năm ngón: tập mở rộng bàn tay.', [
    'Hai ô nhịp đầu mở rộng bàn tay: ngón 4 ở Sol, ngón 5 ở La.',
    'Từ ô nhịp 3, thu tay về thế năm ngón: ngón 4 trở lại Fa.',
    'Mỗi câu kết thúc bằng một nốt trắng, giữ đủ hai phách.',
  ], { bpm: 88, rh: TWINKLE_RH }),
  lesson('tune-frere', 'Frère Jacques', 'Bài luân khúc Pháp, có hai chỗ dời thế tay: cùng một nốt được đàn bằng ngón khác để với tới nốt mới.', [
    'Ô nhịp 5: đàn Sol bằng ngón 4 (thay vì ngón 5) để ngón 5 với tới La.',
    'Ô nhịp 7: đổi sang ngón 2 ở Đô để ngón 1 với xuống Sol bên dưới.',
    'Tập riêng ô nhịp 5 và 6 thật chậm vì có nốt móc đơn.',
  ], { bpm: 88, rh: '4c4:1 d4:2 e4:3 c4:1 | c4:1 d4:2 e4:3 c4:1 | e4:3 f4:4 2g4:5 | 4e4:3 f4:4 2g4:5 | 8g4:4 a4:5 g4:4 f4:3 4e4:2 c4:1 | 8g4:4 a4:5 g4:4 f4:3 4e4:2 c4:1 | 4c4:2 g3:1 2c4:2 | 4c4:2 g3:1 2c4:2 |' }),
  lesson('rhythm-dotted', 'Nốt chấm dôi', 'Dấu chấm kéo dài nốt thêm một nửa: đen chấm dôi bằng một phách rưỡi.', [
    'Với nốt đen chấm dôi, đếm "một và hai" rồi đàn nốt móc đơn vào chữ "và" tiếp theo.',
    'Nốt trắng chấm dôi giữ 3 phách, nốt đen sau đó rơi vào phách 4.',
  ], { bpm: 66, rh: '4.c4:1 8d4:2 2e4:3 | 4.e4:3 8f4:4 2g4:5 | 4.g4:5 8f4:4 4e4:3 d4:2 | 1c4:1 | 2.c4:1 4d4:2 | 2.e4:3 4f4:4 | 4.g4:5 8f4:4 4e4:3 d4:2 | 1c4:1 |' }),
  lesson('tune-ode', 'Ode to Joy (Beethoven)', 'Chủ đề "Khúc hoan ca" trong Giao hưởng số 9, nằm trọn trong thế năm ngón.', [
    'Ô nhịp 4 và 8 có nốt đen chấm dôi: giữ một phách rưỡi rồi mới đàn nốt móc đơn.',
    'Đàn liền tiếng, mỗi câu bốn ô nhịp như một hơi hát.',
  ], { bpm: 88, rh: ODE_RH }),
  lesson('tune-jingle', 'Jingle Bells', 'Điệp khúc quen thuộc với nốt lặp lại và nốt đen chấm dôi.', [
    'Nốt Mi lặp lại nhiều lần: giữ ngón 3 sát phím, chỉ nhấc vừa đủ.',
    'Ô nhịp 3 nhảy từ Sol xuống Đô: chuẩn bị ngón 1 trước.',
  ], { bpm: 96, rh: JINGLE_RH }),
];

const bothHands = [
  lesson('rhythm-lh-steady', 'Tay trái giữ nhịp', 'Tay trái giữ nốt dài làm nền trong khi tay phải đàn giai điệu.', [
    'Tay trái nhấn và giữ, không nhấc theo tay phải.',
    'Tập tay trái cùng tiếng gõ nhịp trước, sau đó thêm tay phải.',
  ], { bpm: 60,
    rh: '4e4:3 e4:3 f4:4 g4:5 | g4:5 f4:4 e4:3 d4:2 | 8c4:1 d4:2 e4:3 f4:4 4g4:5 e4:3 | 2d4:2 c4:1 | 4c4:1 c4:1 d4:2 e4:3 | 4e4:3 8d4:2 c4:1 2d4:2 | 4e4:3 g4:5 8f4:4 e4:3 4d4:2 | 1c4:1 |',
    lh: '1c3:5 | 1g3:1 | 2c3:5 e3:3 | g3:1 c3:5 | c3:5 g3:1 | c3:5 g3:1 | c3:5 g3:1 | 1c3:5 |' }),
  lesson('tune-mary-both', 'Mary Had a Little Lamb (hai tay)', 'Thêm tay trái giữ nốt nền Đô và Sol dưới giai điệu.', [
    'Tay trái chỉ đổi nốt ở đầu ô nhịp: nhìn trước ô nhịp sắp tới.',
    'Tập bước "Tay trái" trước; ứng dụng sẽ đàn giúp tay phải.',
  ], { bpm: 76, rh: MARY_RH, lh: '1c3:5 | c3:5 | g3:1 | c3:5 | c3:5 | c3:5 | g3:1 | c3:5 |' }),
  lesson('tune-ode-both', 'Ode to Joy (hai tay)', 'Giai điệu tay phải trên nền nốt tròn của tay trái.', [
    'Tay trái xen kẽ Đô (ngón 5) và Sol (ngón 1) mỗi ô nhịp.',
    'Ô nhịp cuối tay trái đàn hai nốt trắng: Sol rồi Đô.',
  ], { bpm: 80, rh: ODE_RH, lh: '1c3:5 | g3:1 | c3:5 | g3:1 | c3:5 | g3:1 | c3:5 | 2g3:1 c3:5 |' }),
  lesson('tune-twinkle-both', 'Twinkle, Twinkle (hai tay)', 'Tay trái đàn nốt trắng, đổi nốt hai lần mỗi ô nhịp.', [
    'Tay trái dùng ngón 5 ở Đô, ngón 2 ở Fa, ngón 1 ở Sol.',
    'Hai tay cùng nhấn ở phách 1 và phách 3.',
  ], { bpm: 76, rh: TWINKLE_RH, lh: '2c3:5 c3:5 | f3:2 c3:5 | f3:2 c3:5 | g3:1 c3:5 | c3:5 f3:2 | c3:5 g3:1 | c3:5 f3:2 | c3:5 g3:1 | c3:5 c3:5 | f3:2 c3:5 | f3:2 c3:5 | g3:1 c3:5 |' }),
  lesson('tune-jingle-both', 'Jingle Bells (hai tay)', 'Bài dài 16 ô nhịp với tay trái giữ nốt tròn.', [
    'Chia bài thành hai nửa 8 ô nhịp và dùng vòng lặp A-B để tập từng nửa.',
    'Tay trái đổi sang Fa (ngón 2) ở ô nhịp 5 và 13.',
  ], { bpm: 88, rh: JINGLE_RH, lh: '1c3:5 | c3:5 | c3:5 | c3:5 | f3:2 | c3:5 | g3:1 | g3:1 | c3:5 | c3:5 | c3:5 | c3:5 | f3:2 | c3:5 | g3:1 | c3:5 |' }),
];

// ---- Stage: note reading ----
// While practising these, the app lights no keys and names no notes: the staff is the only guide.
// Only the first note carries a finger, to place the hand.

const read = (id, title, goal, tips, music) => ({ ...lesson(id, title, goal, [
  'Trong bài này phím không sáng và app không nói tên nốt: chỉ nhìn khuông nhạc để tìm phím.',
  ...tips,
], music), reading: true });

const reading = [
  read('reading-treble-c', 'Đọc nốt khóa Sol: Đô đến Sol', 'Đọc năm nốt từ Đô giữa đến Sol trên khuông trên, theo thứ tự lạ.', [
    'Đô giữa nằm trên một dòng kẻ phụ dưới khuông. Mi ở dòng 1, Sol ở dòng 2; Rê và Fa nằm ở khe.',
    'Đặt ngón 1 lên Đô giữa và giữ thế năm ngón: mỗi nốt trên khuông ứng với một ngón.',
    'Dùng chế độ "Chờ nốt" trước: app chờ đến khi bạn tìm ra phím.',
  ], { bpm: 60, rh: '4c4:1 e4 d4 f4 | 2e4 g4 | 4f4 d4 e4 c4 | 2d4 g4 | 4e4 g4 f4 d4 | 2c4 e4 | 4g4 f4 e4 d4 | 1c4 |' }),
  read('reading-bass-c', 'Đọc nốt khóa Fa: Đô đến Sol', 'Đọc năm nốt Đô đến Sol ở khuông dưới bằng tay trái.', [
    'Ở khóa Fa, Đô nằm ở khe thứ 2, Mi ở khe 3, Sol ở khe 4 (đếm từ dưới lên); Rê, Fa nằm trên dòng.',
    'Ngón 5 tay trái đặt ở Đô thấp, ngón 1 ở Sol.',
  ], { bpm: 60, lh: '4c3:5 d3 f3 e3 | 2g3 e3 | 4d3 f3 e3 g3 | 2f3 d3 | 4e3 c3 d3 f3 | 2e3 g3 | 4f3 e3 d3 e3 | 1c3 |' }),
  read('reading-intervals', 'Đọc theo khoảng cách', 'Không cần gọi tên từng nốt: nhìn nốt sau cao hơn hay thấp hơn nốt trước bao nhiêu bậc.', [
    'Dòng sang khe kế bên là bước liền (sang phím kế bên). Dòng sang dòng là nhảy quãng ba (bỏ một phím).',
    'Nốt cách xa trên khuông thì cũng cách xa trên phím: quãng năm là từ ngón 1 sang ngón 5.',
  ], { bpm: 60, rh: '4c4:1 g4 e4 c4 | 2d4 f4 | 4e4 c4 g4 d4 | 2f4 e4 | 4c4 f4 d4 g4 | 2e4 c4 | 4d4 g4 c4 e4 | 1c4 |' }),
  read('reading-treble-g', 'Đọc nốt khóa Sol: Sol đến Rê', 'Dời tay phải lên thế Sol: ngón 1 ở Sol, ngón 5 ở Rê cao.', [
    'Sol nằm ở dòng 2, Si ở dòng 3, Rê ở dòng 4; La, Đô nằm ở khe.',
    'Nhìn nốt đầu tiên để đặt tay, sau đó chỉ nhìn khuông.',
  ], { bpm: 60, rh: '4g4:1 b4 a4 c5 | 2b4 d5 | 4c5 a4 b4 g4 | 2a4 d5 | 4b4 d5 c5 a4 | 2g4 b4 | 4d5 c5 b4 a4 | 1g4 |' }),
  read('reading-bass-high', 'Đọc nốt khóa Fa: Fa đến Đô giữa', 'Tay trái lên thế Fa: ngón 5 ở Fa, ngón 1 ở Đô giữa trên dòng kẻ phụ.', [
    'Fa nằm ở dòng 4 của khóa Fa (dòng có hai chấm của khóa). La ở dòng 5.',
    'Đô giữa ở khuông dưới nằm trên một dòng kẻ phụ phía trên khuông: cùng một phím với Đô giữa của khuông trên.',
  ], { bpm: 60, lh: '4f3:5 a3 g3 b3 | 2c4 a3 | 4b3 g3 a3 f3 | 2g3 c4 | 4a3 c4 b3 g3 | 2f3 a3 | 4c4 b3 a3 g3 | 1f3 |' }),
  read('reading-both-alternate', 'Đọc hai khuông luân phiên', 'Mắt chuyển giữa khuông trên và khuông dưới: mỗi ô nhịp chỉ một tay đàn, hai ô cuối hai tay cùng đàn.', [
    'Khuông trên cho tay phải, khuông dưới cho tay trái. Trong lúc một tay đàn, nhìn trước ô nhịp của tay kia.',
  ], { bpm: 56,
    rh: '4e4:3 g4 f4 d4 | 1r | 4c4 e4 2g4 | 1r | 4f4 e4 d4 f4 | 1r | 2e4 d4 | 1c4 |',
    lh: '1r | 4c3:5 e3 d3 f3 | 1r | 4g3 e3 2c3 | 1r | 4d3 f3 e3 g3 | 2f3 g3 | 1c3 |' }),
  read('reading-both-together', 'Đọc hai khuông cùng lúc', 'Tay phải đọc giai điệu, tay trái đọc nốt tròn ở đầu mỗi ô nhịp.', [
    'Đọc nốt tay trái trước khi vào ô nhịp: nó giữ cả ô, nên chỉ cần nhìn một lần.',
  ], { bpm: 56,
    rh: '4e4:3 f4 g4 e4 | 2d4 c4 | 4f4 e4 d4 g4 | 1e4 | 4g4 e4 f4 d4 | 2e4 g4 | 4f4 d4 e4 d4 | 1c4 |',
    lh: '1c3:5 | g3 | f3 | c3 | c3 | c3 | g3 | c3 |' }),
];

// ---- Stage 4: finger exercises ----

const flip = (fingers) => fingers.map(f => 6 - f);

/**
 * Hanon-style sequence: an eight-note figure climbing one scale step per bar, then
 * its mirror descending, ending on the tonic.
 */
function hanon(offsets, rhFingers, octaves, rhOct, lhOct) {
  const down = offsets.map(o => -o);
  const top = 7 * octaves - 1 + Math.max(...offsets);
  const build = (oct, up, dn) => {
    const out = [];
    for (let start = 0; start < 7 * octaves; start++) offsets.forEach((o, i) => out.push(note('16', degree(C, start + o, oct), [up[i]])));
    for (let start = top; start >= Math.max(...offsets) - 1; start--) down.forEach((o, i) => out.push(note('16', degree(C, start + o, oct), [dn[i]])));
    out.push(note('2', degree(C, 0, oct), [up[0]]));
    return out;
  };
  return { rh: rhOct == null ? null : build(rhOct, rhFingers, flip(rhFingers)), lh: lhOct == null ? null : build(lhOct, flip(rhFingers), rhFingers) };
}
const HANON_1 = [[0, 2, 3, 4, 5, 4, 3, 2], [1, 2, 3, 4, 5, 4, 3, 2]];
const HANON_TIPS = [
  'Nhấc từng ngón cao và rõ, nhấn xuống đều lực; cổ tay và cánh tay thả lỏng.',
  'Bắt đầu thật chậm với máy đếm nhịp, mỗi tiếng gõ bốn nốt. Chỉ tăng tốc khi tất cả các nốt đều nhau.',
  'Mỗi ô nhịp lặp lại cùng một mẫu ngón, dời lên một phím so với ô nhịp trước.',
];

const five = (hand) => (hand === 'rh'
  ? '8c4:1 d4:2 e4:3 f4:4 g4:5 f4:4 e4:3 d4:2 |'
  : '8c3:5 d3:4 e3:3 f3:2 g3:1 f3:2 e3:3 d3:4 |');
const FIVE_RH = `${five('rh')} ${five('rh')} ${five('rh')} 1c4:1 |`;
const FIVE_LH = `${five('lh')} ${five('lh')} ${five('lh')} 1c3:5 |`;
const THIRDS_RH = '8c4:1 e4:3 d4:2 f4:4 e4:3 g4:5 f4:4 d4:2 | g4:5 e4:3 f4:4 d4:2 e4:3 c4:1 d4:2 e4:3 | c4:1 e4:3 d4:2 f4:4 e4:3 g4:5 f4:4 d4:2 | g4:5 e4:3 f4:4 d4:2 2c4:1 |';
const THIRDS_LH = '8c3:5 e3:3 d3:4 f3:2 e3:3 g3:1 f3:2 d3:4 | g3:1 e3:3 f3:2 d3:4 e3:3 c3:5 d3:4 e3:3 | c3:5 e3:3 d3:4 f3:2 e3:3 g3:1 f3:2 d3:4 | g3:1 e3:3 f3:2 d3:4 2c3:5 |';
const PAIRS_RH = '8c4:1 d4:2 c4:1 d4:2 c4:1 d4:2 4c4:1 | 8d4:2 e4:3 d4:2 e4:3 d4:2 e4:3 4d4:2 | 8e4:3 f4:4 e4:3 f4:4 e4:3 f4:4 4e4:3 | 8f4:4 g4:5 f4:4 g4:5 f4:4 g4:5 4f4:4 | 1g4:5 |';
const PAIRS_LH = '8c3:5 d3:4 c3:5 d3:4 c3:5 d3:4 4c3:5 | 8d3:4 e3:3 d3:4 e3:3 d3:4 e3:3 4d3:4 | 8e3:3 f3:2 e3:3 f3:2 e3:3 f3:2 4e3:3 | 8f3:2 g3:1 f3:2 g3:1 f3:2 g3:1 4f3:2 | 1g3:1 |';

const fingers = [
  lesson('finger-five-rh', 'Năm ngón tay phải', 'Chạy năm ngón lên xuống liên tục bằng nốt móc đơn.', [
    'Các ngón cong, đầu ngón chạm phím; không để ngón út duỗi thẳng.',
    'Giữ âm lượng năm ngón bằng nhau, nhất là ngón 4 và 5.',
  ], { bpm: 66, rh: FIVE_RH }),
  lesson('finger-five-lh', 'Năm ngón tay trái', 'Bài chạy năm ngón cho tay trái.', [
    'Tay trái thường yếu hơn: tập số lần gấp đôi tay phải.',
    'Giữ ngón cái thả lỏng, không đè nặng lên phím.',
  ], { bpm: 66, lh: FIVE_LH }),
  lesson('finger-five-both', 'Năm ngón hai tay', 'Hai tay chạy năm ngón song song.', [
    'Nghe hai tay vang cùng lúc ở từng nốt.',
    'Nếu một tay chậm hơn, quay lại tập riêng tay đó.',
  ], { bpm: 60, rh: FIVE_RH, lh: FIVE_LH }),
  lesson('finger-thirds', 'Quãng ba xen kẽ', 'Đan xen các cặp ngón 1-3, 2-4, 3-5 để các ngón độc lập hơn.', [
    'Ngón không đàn nằm yên trên phím của nó, không vung lên.',
    'Tập từng tay ở bước "Tay phải" và "Tay trái" trước khi ghép.',
  ], { bpm: 60, rh: THIRDS_RH, lh: THIRDS_LH }),
  lesson('finger-pairs', 'Luyến hai ngón', 'Lặp nhanh từng cặp ngón kề nhau, chuẩn bị cho nốt láy.', [
    'Cặp 3-4 và 4-5 khó nhất: giảm tốc độ nếu nghe không đều.',
    'Xoay nhẹ cổ tay theo hướng nốt thay vì gồng ngón.',
  ], { bpm: 60, rh: PAIRS_RH, lh: PAIRS_LH }),
  lesson('finger-thumb-under-rh', 'Luồn ngón cái (tay phải)', 'Luồn ngón 1 xuống dưới ngón 3 để đi tiếp, và vắt ngón 3 qua ngón 1 khi đi xuống.', [
    'Khi ngón 2 đang đàn, ngón cái đã bắt đầu di chuyển dưới lòng bàn tay.',
    'Giữ cổ tay yên và ngang, không xoay khuỷu tay ra ngoài.',
    'Đây là kỹ thuật nền của mọi âm giai.',
  ], { bpm: 60, rh: '4c4:1 d4:2 e4:3 f4:1 | g4:2 f4:1 e4:3 d4:2 | c4:1 d4:2 e4:3 f4:1 | g4:2 a4:3 2g4:2 | 4g4:2 f4:1 e4:3 d4:2 | 1c4:1 |' }),
  lesson('finger-thumb-under-lh', 'Vắt ngón (tay trái)', 'Tay trái vắt ngón 3 qua ngón cái khi đi lên và luồn ngón cái khi đi xuống.', [
    'Sau khi ngón 1 đàn Sol, đưa ngón 3 vắt qua để đàn La.',
    'Khi đi xuống, ngón cái luồn dưới ngón 3 để về lại Sol.',
  ], { bpm: 60, lh: '4c3:5 d3:4 e3:3 f3:2 | g3:1 a3:3 g3:1 a3:3 | g3:1 a3:3 b3:2 c4:1 | b3:2 a3:3 g3:1 f3:2 | e3:3 d3:4 2c3:5 |' }),
  lesson('finger-hanon1-rh', 'Hanon số 1 (tay phải)', 'Bài luyện ngón nổi tiếng của Hanon, bản rút gọn một quãng tám.', HANON_TIPS,
    { meter: '2/4', bpm: 54, ...hanon(...HANON_1, 1, 4, null) }),
  lesson('finger-hanon1-lh', 'Hanon số 1 (tay trái)', 'Cùng mẫu ngón cho tay trái.', HANON_TIPS,
    { meter: '2/4', bpm: 54, ...hanon(...HANON_1, 1, null, 2) }),
  lesson('finger-hanon1-both', 'Hanon số 1 (hai tay)', 'Hai tay đàn song song cách nhau hai quãng tám.', HANON_TIPS,
    { meter: '2/4', bpm: 50, ...hanon(...HANON_1, 1, 4, 2) }),
  lesson('finger-pattern-a', 'Luyện ngón kiểu Hanon: mở quãng sáu', 'Mẫu 1-2-5-4-3-4-3-2: mở rộng giữa ngón 2 và ngón 5.', HANON_TIPS,
    { meter: '2/4', bpm: 50, ...hanon([0, 2, 5, 4, 3, 4, 3, 2], [1, 2, 5, 4, 3, 4, 3, 2], 1, 4, 2) }),
  lesson('finger-pattern-b', 'Luyện ngón kiểu Hanon: ngón 3 và 4', 'Mẫu 1-2-5-4-3-2-3-4: tăng độc lập cho ngón 3 và ngón 4.', HANON_TIPS,
    { meter: '2/4', bpm: 50, ...hanon([0, 2, 5, 4, 3, 2, 3, 4], [1, 2, 5, 4, 3, 2, 3, 4], 1, 4, 2) }),
  lesson('finger-pattern-c', 'Luyện ngón kiểu Hanon: ngón 4 và 5', 'Mẫu 1-5-4-5-3-4-2-3: luyện hai ngón yếu nhất.', HANON_TIPS,
    { meter: '2/4', bpm: 46, ...hanon([0, 5, 4, 5, 3, 4, 2, 3], [1, 5, 4, 5, 3, 4, 2, 3], 1, 4, 2) }),
];

// ---- Stage 5: scales ----

function scaleRun(k, octaves, oct, hand, harmonic) {
  const up = [];
  for (let d = 0; d <= 7 * octaves; d++) up.push(degree(k, d, oct, harmonic));
  const thumbs = SCALE_THUMBS[k.mode][k.tonic][hand === 'right' ? 0 : 1];
  const f = scaleFingering(up.map(p => p.step), thumbs, hand);
  return { pitches: upDown(up), fingers: upDown(f) };
}

const SCALE_TIPS = [
  'Số ngón là phần quan trọng nhất: đàn chậm và luôn dùng đúng ngón ghi trên bản nhạc.',
  'Tay phải luồn ngón cái khi đi lên; tay trái luồn ngón cái khi đi xuống.',
  'Tập riêng từng tay cho đến khi không cần nhìn số ngón, sau đó mới ghép hai tay.',
];

function scaleLesson(tonic, mode, octaves, hands = 'both') {
  const k = key(tonic, mode);
  const harmonic = mode === 'minor';
  const low = k.tonicStep >= 4; // G, A, B start lower so the top stays readable
  const rhOct = octaves === 2 && low ? 3 : 4;
  const lhOct = octaves === 2 ? 2 : 3;
  const recip = octaves === 2 ? '8' : '4';
  const part = (oct, hand) => { const r = scaleRun(k, octaves, oct, hand, harmonic); return run(recip, r.pitches, r.fingers, '2'); };
  const name = keyName(k);
  const sig = k.fifths === 0 ? 'không có dấu hóa' : `${Math.abs(k.fifths)} dấu ${k.fifths > 0 ? 'thăng' : 'giáng'}`;
  const handName = { both: 'hai tay', right: 'tay phải', left: 'tay trái' }[hands];
  return {
    id: `scale-${tonic.replace('#', 's')}-${mode}-${octaves}${hands === 'both' ? '' : '-' + hands}`,
    title: `Âm giai ${name}${harmonic ? ' hòa thanh' : ''} (${octaves === 1 ? 'một' : 'hai'} quãng tám, ${handName})`,
    goal: `Giọng ${name}${harmonic ? ' (dạng hòa thanh)' : ''}, hóa biểu ${sig}.`,
    tips: harmonic ? [...SCALE_TIPS, 'Âm giai thứ hòa thanh nâng bậc 7 lên nửa cung: chú ý dấu hóa bất thường gần cuối mỗi quãng tám.'] : SCALE_TIPS,
    k, meter: '4/4', bpm: octaves === 2 ? 72 : 80,
    rh: hands === 'left' ? null : part(rhOct, 'right'),
    lh: hands === 'right' ? null : part(lhOct, 'left'),
  };
}

function contraryLesson() {
  const r = scaleRun(C, 1, 4, 'right', false);
  // Left hand mirrors the right: same fingers, opposite direction, starting on C3.
  const down = [];
  for (let d = 0; d >= -7; d--) down.push(degree(C, d, 3));
  return {
    id: 'scale-c-contrary', title: 'Âm giai Đô trưởng ngược chiều',
    goal: 'Hai tay cùng bắt đầu bằng ngón cái và đi ra hai phía, rồi quay về.',
    tips: ['Hai tay dùng cùng số ngón ở mọi nốt nên luồn ngón cái cùng lúc.', 'Mắt nhìn vào giữa hai tay, không nhìn theo một tay.'],
    k: C, meter: '4/4', bpm: 72,
    rh: run('4', r.pitches, r.fingers, '2'),
    lh: run('4', upDown(down), r.fingers, '2'),
  };
}

function chromaticLesson() {
  const sharp = ['c', 'c#', 'd', 'd#', 'e', 'f', 'f#', 'g', 'g#', 'a', 'a#', 'b'];
  const flat = ['c', 'db', 'd', 'eb', 'e', 'f', 'gb', 'g', 'ab', 'a', 'bb', 'b'];
  const part = (oct, hand) => {
    const names = [];
    for (let i = 0; i <= 12; i++) names.push(sharp[i % 12] + (oct + Math.floor(i / 12)));
    for (let i = 11; i >= 0; i--) names.push(flat[i] + oct);
    const ps = names.map(pitch);
    const f = ps.map(p => chromaticFinger(midi(p), hand));
    if (hand === 'right') f[0] = f[f.length - 1] = 1; // the run starts and ends on the thumb
    return run('8', ps, f, '1');
  };
  return {
    id: 'scale-chromatic', title: 'Âm giai nửa cung',
    goal: 'Đi qua tất cả 12 phím trắng và đen trong một quãng tám.',
    tips: [
      'Ngón 3 luôn đàn phím đen, ngón 1 đàn phím trắng.',
      'Ở chỗ hai phím trắng liền nhau (Mi-Fa và Si-Đô) dùng thêm ngón 2.',
      'Giữ bàn tay gần các phím đen để không phải đưa tay ra vào.',
    ],
    k: C, meter: '4/4', bpm: 66, rh: part(4, 'right'), lh: part(3, 'left'),
  };
}

const scales = [
  scaleLesson('c', 'major', 1, 'right'),
  scaleLesson('c', 'major', 1, 'left'),
  scaleLesson('c', 'major', 1),
  contraryLesson(),
  ...['c', 'g', 'd', 'a', 'e', 'f', 'bb', 'eb', 'ab', 'b', 'db', 'f#'].map(t => scaleLesson(t, 'major', 2)),
  ...['a', 'e', 'd', 'g', 'c', 'f', 'b'].map(t => scaleLesson(t, 'minor', 2)),
  chromaticLesson(),
];

// ---- Stage 6: chords and arpeggios ----

const tr = (events, to, octShift = 0) => events.map(e => (e.bar ? e : { ...e, pitches: e.pitches.map(p => transposePitch(p, C, to, octShift)) }));

function cadenceLesson(tonic, rhShift, lhShift) {
  const k = key(tonic);
  const rh = voice('1c4+e4+g4:135 | c4+f4+a4:135 | b3+d4+g4:125 | c4+e4+g4:135 | 2c4+e4+g4:135 c4+f4+a4:135 | c4+e4+g4:135 b3+d4+g4:125 | 1c4+e4+g4:135 |');
  const lh = voice('1c3:5 | f3:2 | g3:1 | c3:5 | 2c3:5 f3:2 | c3:5 g3:1 | 1c3:5 |');
  return {
    id: `chord-cadence-${tonic}`, title: `Vòng hợp âm I-IV-V-I giọng ${keyName(k)}`,
    goal: 'Nối ba hợp âm chính của một giọng mà gần như không phải dời tay.',
    tips: [
      'Nốt chung giữa hai hợp âm được giữ nguyên ngón; chỉ các nốt còn lại di chuyển.',
      'Hợp âm V dùng ngón 1-2-5 ở tay phải.',
      'Nhấn ba nốt cùng lúc, nghe sao cho không nốt nào đến trước.',
    ],
    k, meter: '4/4', bpm: 66, rh: tr(rh, k, rhShift), lh: tr(lh, k, lhShift),
  };
}

function arpeggioLesson(tonic, mode) {
  const k = key(tonic, mode);
  const low = k.tonicStep >= 4;
  const degs = [0, 2, 4, 7, 9, 11, 14];
  const blackThird = degree(k, 2, 4).alter !== 0 && k.tonicAlter === 0;
  const rf = [1, 2, 3, 1, 2, 3, 5];
  const lf = blackThird ? [5, 3, 2, 1, 3, 2, 1] : [5, 4, 2, 1, 4, 2, 1];
  const part = (oct, f) => times(2, run('8', upDown(degs.map(d => degree(k, d, oct))), upDown(f), '2'));
  return {
    id: `arp-${tonic}-${mode}`, title: `Hợp âm rải ${keyName(k)} (hai quãng tám)`,
    goal: 'Rải ba nốt của hợp âm qua hai quãng tám, luồn ngón cái sau ngón 3.',
    tips: [
      'Tay phải: 1-2-3 rồi luồn ngón 1 lên nốt gốc kế tiếp.',
      `Tay trái dùng ngón ${lf.slice(0, 4).join('-')} rồi vắt ngón ${lf[4]} qua ngón cái.`,
      'Cổ tay dẫn bàn tay di chuyển ngang theo hướng nốt, không vặn khuỷu tay.',
    ],
    k, meter: '4/4', bpm: 63, rh: part(low ? 3 : 4, rf), lh: part(2, lf),
  };
}

const chords = [
  lesson('chord-c-triad', 'Hợp âm ba Đô trưởng', 'Ghép ba nốt Đô, Mi, Sol thành hợp âm: rải từng nốt rồi nhấn cùng lúc.', [
    'Hợp âm ba gồm nốt gốc, quãng ba và quãng năm, đàn bằng ngón 1-3-5 (tay phải) hoặc 5-3-1 (tay trái).',
    'Khi nhấn hợp âm, ba ngón xuống cùng lúc từ cổ tay, không phải từng ngón.',
  ], { bpm: 66,
    rh: '4c4:1 e4:3 g4:5 e4:3 | 2c4+e4+g4:135 c4+e4+g4:135 | 1r | r | 4c4:1 e4:3 g4:5 e4:3 | 1c4+e4+g4:135 |',
    lh: '1r | r | 4c3:5 e3:3 g3:1 e3:3 | 2c3+e3+g3:531 c3+e3+g3:531 | 4c3:5 e3:3 g3:1 e3:3 | 1c3+e3+g3:531 |' }),
  lesson('chord-primary', 'Ba hợp âm chính: Đô, Fa, Sol', 'Dời cả bàn tay giữ nguyên hình hợp âm 1-3-5 qua ba vị trí.', [
    'Giữ nguyên hình bàn tay khi dời vị trí, nhìn trước nốt gốc sắp tới.',
    'Tay trái đàn nốt gốc của từng hợp âm.',
  ], { bpm: 60,
    rh: '2c4+e4+g4:135 c4+e4+g4:135 | f4+a4+c5:135 f4+a4+c5:135 | g4+b4+d5:135 g4+b4+d5:135 | 1c4+e4+g4:135 | 2c4+e4+g4:135 f4+a4+c5:135 | g4+b4+d5:135 f4+a4+c5:135 | 1c4+e4+g4:135 |',
    lh: '1c3:5 | f3:2 | g3:1 | c3:5 | 2c3:5 f3:2 | g3:1 f3:2 | 1c3:5 |' }),
  lesson('chord-inversions-rh', 'Thể đảo hợp âm (tay phải)', 'Cùng ba nốt Đô, Mi, Sol nhưng đổi nốt nằm dưới cùng.', [
    'Thể gốc và thể đảo hai dùng ngón 1-3-5; thể đảo một dùng 1-2-5.',
    'Khi chuyển thể, nốt thấp nhất nhảy lên trên cùng.',
  ], { bpm: 60, rh: '2c4+e4+g4:135 e4+g4+c5:125 | g4+c5+e5:135 c5+e5+g5:135 | g4+c5+e5:135 e4+g4+c5:125 | 1c4+e4+g4:135 |' }),
  lesson('chord-inversions-lh', 'Thể đảo hợp âm (tay trái)', 'Thể đảo của hợp âm Đô trưởng cho tay trái.', [
    'Tay trái: thể gốc và thể đảo một dùng 5-3-1; thể đảo hai dùng 5-2-1.',
  ], { bpm: 60, lh: '2c3+e3+g3:531 e3+g3+c4:531 | g3+c4+e4:521 c4+e4+g4:531 | g3+c4+e4:521 e3+g3+c4:531 | 1c3+e3+g3:531 |' }),
  cadenceLesson('c', 0, 0),
  cadenceLesson('g', 0, -1),
  cadenceLesson('f', 0, -1),
  lesson('chord-alberti', 'Bè trầm Alberti', 'Tay trái rải hợp âm theo mẫu thấp, cao, giữa, cao dưới giai điệu tay phải.', [
    'Mẫu Alberti rất phổ biến trong nhạc Mozart và Haydn.',
    'Tay trái đàn nhẹ hơn tay phải; ngón cái lặp lại nhiều nên giữ thật mềm.',
    'Tập bước "Tay trái" đến khi tự động rồi mới thêm giai điệu.',
  ], { bpm: 60,
    rh: '2e4:2 g4:4 | a4:5 f4:3 | d4:1 g4:4 | 1e4:2 | 2g4:4 e4:2 | f4:3 a4:5 | g4:4 d4:1 | 1e4:2 |',
    lh: '8c3:5 g3:1 e3:3 g3:1 c3:5 g3:1 e3:3 g3:1 | c3:5 a3:1 f3:2 a3:1 c3:5 a3:1 f3:2 a3:1 | b2:5 g3:1 d3:3 g3:1 b2:5 g3:1 d3:3 g3:1 | c3:5 g3:1 e3:3 g3:1 2c3:5 | 8c3:5 g3:1 e3:3 g3:1 c3:5 g3:1 e3:3 g3:1 | c3:5 a3:1 f3:2 a3:1 c3:5 a3:1 f3:2 a3:1 | b2:5 g3:1 d3:3 g3:1 b2:5 g3:1 d3:3 g3:1 | 1c3+e3+g3:531 |' }),
  lesson('chord-waltz', 'Đệm van-xơ', 'Tay trái đàn nốt trầm ở phách 1 và hợp âm ở phách 2, 3.', [
    'Phách 1 đàn rõ, hai phách sau nhẹ hơn: "bùm, chát, chát".',
    'Ngón 5 giữ vai trò nốt trầm, các ngón còn lại chờ sẵn trên hợp âm.',
  ], { meter: '3/4', bpm: 96,
    rh: '2.e4:3 | f4:4 | d4:2 | e4:3 | 4g4:5 e4:3 c4:1 | f4:4 c4:1 f4:4 | d4:2 g4:5 f4:4 | 2.e4:3 |',
    lh: '4c3:5 e3+g3:31 e3+g3:31 | c3:5 f3+a3:21 f3+a3:21 | b2:5 d3+g3:31 d3+g3:31 | c3:5 e3+g3:31 e3+g3:31 | c3:5 e3+g3:31 e3+g3:31 | c3:5 f3+a3:21 f3+a3:21 | b2:5 d3+g3:31 d3+g3:31 | 2.c3+e3+g3:531 |' }),
  ...[['c', 'major'], ['g', 'major'], ['f', 'major'], ['a', 'minor'], ['e', 'minor'], ['d', 'minor'], ['d', 'major'], ['a', 'major'], ['e', 'major']].map(([t, m]) => arpeggioLesson(t, m)),
];

// ---- Stage: pedal and bridge pieces ----
// Pedal lessons: the app checks that the user's own sustain pedal is changed after each new chord.
// Bridge pieces: public-domain melodies (Row, Row, Row Your Boat; Minuet in G, BWV Anh. 114, attributed to
// Christian Petzold, c. 1725; Ode to Joy) in simple two-hand arrangements written here.

const G = key('g');
const PEDAL_TIPS = [
  'Pedal phải (pedal vang) nằm dưới chân phải. Gót chân đặt trên sàn, chỉ mũi bàn chân nhấn.',
  'Đàn phím trước, rồi mới nhấn pedal ngay sau khi nghe tiếng đàn.',
  'Sang hợp âm mới: nhấn phím mới, cùng lúc nhấc pedal lên, rồi nhấn lại ngay. Tiếng cũ tắt, tiếng mới được giữ.',
  'App đếm mỗi ô nhịp bạn có thay pedal trong phách đầu không. Phím đàn vẫn được chấm như bình thường.',
];

const bridge = [
  { ...lesson('pedal-single', 'Pedal vang: nốt đơn', 'Mỗi ô nhịp một nốt; thay pedal ở mỗi nốt mới để các nốt nối liền mà không lẫn vào nhau.', PEDAL_TIPS,
    { bpm: 60, rh: '1c4:1 | d4:2 | e4:3 | f4:4 | g4:5 | e4:3 | d4:2 | c4:1 |' }), pedal: true },
  { ...lesson('pedal-chords', 'Pedal vang: vòng hợp âm', 'Bốn hợp âm Đô, Fa, Sol, Đô với tay trái giữ nốt gốc; thay pedal ở mỗi hợp âm.', [
    ...PEDAL_TIPS,
    'Nếu nghe tiếng rè lẫn hai hợp âm, pedal được nhấc quá muộn hoặc nhấn quá sớm.',
  ], { bpm: 60,
    rh: '1c4+e4+g4:135 | c4+f4+a4:125 | b3+d4+g4:125 | c4+e4+g4:135 | c4+e4+g4:135 | c4+f4+a4:125 | b3+d4+g4:125 | c4+e4+g4:135 |',
    lh: '1c3:5 | f3:2 | g3:1 | c3:5 | c3:5 | f3:2 | g3:1 | c3:5 |' }), pedal: true },
  lesson('bridge-row-boat', 'Row, Row, Row Your Boat (hai tay)', 'Bài đồng dao nhịp 6/8: tay phải hát giai điệu, tay trái giữ nốt nền.', [
    'Đếm hai phách lớn mỗi ô nhịp: 1 2 3, 4 5 6.',
    'Ô nhịp 5 tay phải nhảy lên Đô cao bằng ngón 5, ô nhịp 6 trở về thế Đô.',
  ], { meter: '6/8', bpm: 96,
    rh: '4.c4:1 c4:1 | 4c4:1 8d4:2 4.e4:3 | 4e4:3 8d4:2 4e4:3 8f4:4 | 2.g4:5 | 8c5:5 c5:5 c5:5 g4:2 g4:2 g4:2 | e4:3 e4:3 e4:3 c4:1 c4:1 c4:1 | 4g4:5 8f4:4 4e4:3 8d4:2 | 2.c4:1 |',
    lh: '2.c3:5 | c3:5 | c3:5 | c3+g3:51 | c3:5 | c3:5 | g3:1 | c3:5 |' }),
  lesson('bridge-ode-alberti', 'Ode to Joy với bè Alberti', 'Giai điệu quen thuộc trên bè trầm rải hợp âm: bước chuẩn bị cho Mozart và Haydn.', [
    'Tập bước "Tay trái" đến khi mẫu Đô, Sol, Mi, Sol chạy đều.',
    'Tay trái đàn nhẹ, tay phải hát rõ.',
  ], { bpm: 72, rh: ODE_RH,
    lh: '8c3:5 g3:1 e3:3 g3:1 c3:5 g3:1 e3:3 g3:1 | b2:5 g3:1 d3:3 g3:1 b2:5 g3:1 d3:3 g3:1 | c3:5 g3:1 e3:3 g3:1 c3:5 g3:1 e3:3 g3:1 | b2:5 g3:1 d3:3 g3:1 b2:5 g3:1 d3:3 g3:1 | c3:5 g3:1 e3:3 g3:1 c3:5 g3:1 e3:3 g3:1 | b2:5 g3:1 d3:3 g3:1 b2:5 g3:1 d3:3 g3:1 | c3:5 g3:1 e3:3 g3:1 c3:5 g3:1 e3:3 g3:1 | b2:5 g3:1 d3:3 g3:1 2c3:5 |' }),
  lesson('bridge-minuet-g', 'Minuet Sol trưởng (Petzold, BWV Anh. 114)', 'Bản minuet nổi tiếng trong "Quyển nhạc của Anna Magdalena Bach", bản rút gọn: tay trái một nốt mỗi ô nhịp.', [
    'Giọng Sol trưởng có Fa thăng: mọi nốt Fa đều đàn phím đen bên phải.',
    'Nốt móc đơn đàn liền và nhẹ, nốt đen hơi tách.',
    'Ô nhịp 3 và 11: dời tay lên để ngón 1 ở Đô, ngón 5 với tới Sol cao ở ô nhịp sau.',
  ], { k: G, meter: '3/4', bpm: 92,
    rh: '4d5:5 8g4:1 a4:2 b4:3 c5:4 | 4d5:5 g4:1 g4:1 | 4e5:3 8c5:1 d5:2 e5:3 f#5:4 | 4g5:5 g4:1 g4:1 | 4c5:4 8d5:5 c5:4 b4:3 a4:2 | 4b4:4 8c5:5 b4:4 a4:3 g4:2 | 4f#4:1 8g4:2 a4:3 b4:4 g4:2 | 2.a4:3 | ' +
      '4d5:5 8g4:1 a4:2 b4:3 c5:4 | 4d5:5 g4:1 g4:1 | 4e5:3 8c5:1 d5:2 e5:3 f#5:4 | 4g5:5 g4:1 g4:1 | 4c5:4 8d5:5 c5:4 b4:3 a4:2 | 4b4:4 8c5:5 b4:4 a4:3 g4:2 | 4a4:3 8b4:4 a4:3 g4:2 f#4:1 | 2.g4:2 |',
    lh: '2.g3:5 | b3:3 | c4:2 | b3:3 | a3:4 | g3:5 | d4:1 | d4:1 | g3:5 | b3:3 | c4:2 | b3:3 | a3:4 | g3:5 | d4:1 | g3:5 |' }),
  lesson('bridge-chant-du-soir', 'Chant du Soir (Khúc chiều tà)', 'Chơi chậm, thật tình cảm ở giọng Sol trưởng (F#), giãn ngón út tay trái xuống F#3 mà vẫn giữ cổ tay và ngón cái thả lỏng.', [
    'Chậm và thật tình cảm (nhịp 4/4, giọng Sol trưởng: nhớ bấm phím đen F#).',
    'Chú ý: Không quặp ngón cái lại khi bấm phím đàn bằng ngón út (nhất là khi tay trái giãn ngón 5 xuống F#3 ở ô nhịp 1, 4, 5, 7).',
    'Ô nhịp 4 tay trái có chùm 4 nốt móc đơn C4-D4-F#3-D4 (ngón 2-1-5-1), giữ đều tay dưới nốt trắng A4 của tay phải.',
    'Ô nhịp 9: tay phải chơi G4 chấm dôi + móc đơn B4 đi lệch ngay sau nốt đen D4 phách 4 của tay trái.',
  ], { k: G, meter: '4/4', bpm: 64,
    rh: '(4.b4:3 8c5:4 4.a4:2 8b4:3 | 8g4:1 a4:2 b4:3 c5:4 2d5:5) | (4.c5:4 8d5:5 4.b4:3 8c5:4 | 8a4:2 b4:3 c5:4 b4:3 2a4:2) | ' +
      '(4.b4:3 8c5:4 4.a4:2 8b4:3 | 8g4:1 a4:2 b4:3 c5:4 2d5:5) | (4.c5:4 8b4:3 4.a4:2 8g4:1 | 8a4:2 g4:1 a4:2 b4:3 4g4:1) (4b4:3 | ' +
      '8a4:2 g4:1 a4:2 b4:3 4.g4:1) (8b4:3 | 8a4:2 g4:1 a4:2 b4:3 4g4:1 b4:3 | 4g4:1 b4:3 2g4:1) |',
    lh: '4g3:5 d4:1 f#3:5 d4:1 | 4g3:5 d4:1 b3:3 d4:1 | 4a3:4 d4:1 g3:5 d4:1 | (4f#3:5 d4:1 8c4:2 d4:1 f#3:5 d4:1) | ' +
      '4g3:5 d4:1 f#3:5 d4:1 | 4g3:5 d4:1 b3:3 d4:1 | 4a3:4 d4:1 f#3:5 d4:1 | (8c4:2 b3:3 c4:2 d4:1 4b3:3) (4d4:1 | ' +
      '8c4:2 b3:3 c4:2 d4:1 4b3:3) (4d4:1 | 8c4:2 b3:3 c4:2 d4:1 4b3:3 d4:1 | 4b3:3 d4:1 2b3:3) |' }),
];

// ---- Stage 7: advanced ----

const advanced = [
  lesson('adv-hanon1-full', 'Hanon số 1 (đầy đủ hai quãng tám)', 'Bản đầy đủ: đi lên hai quãng tám rồi đi xuống, không nghỉ.', [
    ...HANON_TIPS,
    'Mục tiêu kinh điển là tốc độ 60 rồi tăng dần đến 108 nhịp mỗi phút.',
  ], { meter: '2/4', bpm: 60, ...hanon(...HANON_1, 2, 4, 2) }),
  piece('vn-ly-cay-bong', 'Lý cây bông (bản dễ)', 'Bài cầu nối: dân ca quen thuộc, Đô trưởng, 16 ô nhịp, trước khi sang tác phẩm cổ điển.', [
    'Tập từng tay ở chế độ "Chờ nốt" rồi ghép hai tay ở tốc độ 50%.',
    'Bản soạn từ MuseScore, chỉ dùng cá nhân.',
  ]),
  piece('haydn-sonata45-3a', 'Haydn: chủ đề Tempo di Menuetto', 'Tác phẩm thật đầu tiên: một chủ đề ngắn, nhịp 3/4, hai tay rõ ràng.', [
    'Dùng bước "Tay phải" và "Tay trái" trước, sau đó ghép hai tay ở tốc độ 50%.',
    'Đặt vòng lặp A-B cho từng câu 4 ô nhịp.',
  ]),
  piece('chopin-prelude28-07', 'Chopin: Prelude La trưởng, Op. 28 số 7', 'Bản prelude ngắn nhất của Chopin, chỉ 16 ô nhịp, luyện hợp âm và giai điệu hát.', [
    'Tay trái nhảy từ nốt trầm lên hợp âm: tập riêng tay trái trước.',
    'Hợp âm rộng ở ô nhịp 12 có thể rải từ dưới lên nếu tay chưa với tới.',
  ]),
  piece('chopin-prelude28-20', 'Chopin: Prelude Đô thứ, Op. 28 số 20', 'Chuỗi hợp âm chậm và dày, luyện nhấn nhiều nốt cùng lúc.', [
    'Đọc từng hợp âm từ dưới lên, tìm hình bàn tay rồi mới nhấn.',
    'Chế độ "Chờ nốt" phù hợp nhất cho bài này.',
  ]),
  piece('chopin-prelude28-04', 'Chopin: Prelude Mi thứ, Op. 28 số 4', 'Tay trái đổi hợp âm từng chút một dưới giai điệu rất chậm.', [
    'Tay trái lặp hợp âm bằng móc đơn đều và nhẹ.',
    'Theo dõi nốt nào trong hợp âm thay đổi; thường chỉ một nốt dịch nửa cung.',
  ]),
  piece('mozart-sonata11-1a', 'Mozart: chủ đề Sonata La trưởng, K. 331', 'Chủ đề Andante grazioso nhịp 6/8 với nốt chấm dôi.', [
    'Ôn lại bài "Nhịp 6/8" trước khi bắt đầu.',
    'Hai tay cùng tiết tấu ở phần lớn bài nên ghép tay khá sớm.',
  ]),
  piece('bach-inven01', 'Bach: Invention số 1 Đô trưởng, BWV 772', 'Hai bè độc lập đuổi nhau: bài kinh điển để luyện hai tay ngang hàng.', [
    'Tập thuộc từng tay như một giai điệu riêng.',
    'Ghép hai tay từng ô nhịp một với chế độ "Chờ nốt".',
  ]),
  piece('bach-inven08', 'Bach: Invention số 8 Fa trưởng, BWV 779', 'Hợp âm rải và chạy móc kép luân phiên giữa hai tay.', [
    'Ôn hợp âm rải Fa trưởng và âm giai Fa trưởng trước.',
  ]),
  piece('mozart-sonata15-1', 'Mozart: Sonata Đô trưởng, K. 545 (chương 1)', 'Sonata "dễ" nổi tiếng: bè trầm Alberti, âm giai và hợp âm rải trong một bài.', [
    'Mọi kỹ thuật trong bài đã có ở các chặng trước: Alberti, âm giai Đô, Sol, Fa.',
    'Chia bài thành các đoạn 8 ô nhịp và tập từng đoạn bằng vòng lặp A-B.',
  ]),
  piece('joplin-entertainer', 'Joplin: The Entertainer', 'Ragtime với tay trái nhảy quãng và tay phải đảo phách.', [
    'Tay trái nhảy giữa nốt trầm và hợp âm: tập không nhìn tay.',
    'Giữ tốc độ vừa phải; ragtime không đàn nhanh.',
  ]),
];

export const STAGES = [
  { id: 'basics', level: 'Cơ bản', title: 'Làm quen phím đàn', summary: 'Tư thế tay, số ngón và thế tay năm ngón cho từng tay rồi hai tay.', lessons: basics },
  { id: 'rhythm', level: 'Cơ bản', title: 'Nhịp và giai điệu đầu tiên', summary: 'Nốt tròn, trắng, đen, nhịp 3/4 và dấu lặng; mỗi bài nhịp đi kèm một giai điệu dùng nó.', lessons: rhythm },
  { id: 'tunes', level: 'Cơ bản', title: 'Móc đơn và chấm dôi', summary: 'Nốt ngắn hơn một phách và nốt chấm dôi qua các bài quen thuộc.', lessons: tunes },
  { id: 'both-hands', level: 'Cơ bản', title: 'Giai điệu hai tay', summary: 'Tay trái giữ nốt nền dưới giai điệu tay phải.', lessons: bothHands },
  { id: 'reading', level: 'Cơ bản', title: 'Đọc nốt', summary: 'Phím không sáng, không hiện tên nốt: tập tìm phím chỉ bằng cách nhìn khuông nhạc.', lessons: reading },
  { id: 'rhythm-more', level: 'Trung cấp', title: 'Nhịp nâng cao', summary: 'Móc kép và nhịp 6/8, chuẩn bị cho Hanon và các tác phẩm thật.', lessons: rhythmLater },
  { id: 'fingers', level: 'Trung cấp', title: 'Chạy ngón', summary: 'Bài luyện ngón, luồn ngón cái và Hanon để các ngón đều và độc lập.', lessons: fingers },
  { id: 'scales', level: 'Trung cấp', title: 'Âm giai', summary: 'Âm giai trưởng, thứ hòa thanh và nửa cung với số ngón chuẩn.', lessons: scales },
  { id: 'chords', level: 'Trung cấp', title: 'Hợp âm và hợp âm rải', summary: 'Hợp âm ba, thể đảo, vòng I-IV-V-I, hợp âm rải và các kiểu đệm.', lessons: chords },
  { id: 'bridge', level: 'Trung cấp', title: 'Pedal và bài cầu nối', summary: 'Pedal vang và các bài hai tay quen thuộc, nối bài tập với tác phẩm thật.', lessons: bridge },
  { id: 'advanced', level: 'Nâng cao', title: 'Nâng cao', summary: 'Hanon đầy đủ và các tác phẩm thật trong thư viện, xếp từ dễ đến khó.', lessons: advanced },
];
