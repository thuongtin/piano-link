package com.alittlewin.pianolink.learn

import com.alittlewin.pianolink.practice.PracticeConfig
import com.alittlewin.pianolink.practice.PracticeSession

/** One step of a lesson: listen to the model ([config] null), or play the given hands in a mode. */
data class LessonStep(val key: String, val title: String, val detail: String, val config: PracticeConfig?)

/**
 * The fixed path through every lesson, from listening to playing both hands in time.
 * A step is "passed" by one complete run (no loop) that meets [passed]; the result stays on this device.
 */
object LessonSteps {
    const val LISTEN = "listen"
    private const val WAIT = PracticeSession.MODE_WAIT
    private const val RHYTHM = PracticeSession.MODE_RHYTHM

    fun key(config: PracticeConfig?): String = if (config == null) LISTEN else "m${config.mode}h${config.hands}"

    fun of(lesson: Lesson): List<LessonStep> {
        val listen = LessonStep(LISTEN, "Nghe mẫu",
            if (lesson.isLibraryPiece) "App đàn cả bài trên FP-30. Nghe trước để biết bài sẽ vang lên thế nào."
            else "App đàn cả bài trên FP-30. Nhìn phím sáng lên và số ngón trên phím.", null)
        val hands = if (lesson.isLibraryPiece) 0b11 else lesson.hands
        fun step(title: String, detail: String, mode: Int, h: Int) = PracticeConfig(mode, h).let { LessonStep(key(it), title, detail, it) }
        if (hands != 0b11) return listOf(
            listen,
            step("Chờ nốt", "Bài dừng ở từng nốt cho tới khi bạn bấm đúng. Đạt khi đúng từ 90%, được 1 sao.", WAIT, hands),
            step("Theo nhịp", "Bài chạy đều, bạn đàn theo tiếng gõ nhịp. Đạt khi đúng nốt từ 80% và phần lớn đúng nhịp, " +
                "tốc độ từ 75%: 2 sao. Ở tốc độ 100%: 3 sao.", RHYTHM, hands),
        )
        return listOf(
            listen,
            step("Tay phải · chờ nốt", "Bạn đàn tay phải, app đàn tay trái và chờ bạn ở từng nốt.", WAIT, 0b01),
            step("Tay trái · chờ nốt", "Bạn đàn tay trái, app đàn tay phải.", WAIT, 0b10),
            step("Hai tay · chờ nốt", "Ghép hai tay, chưa cần đúng nhịp. Đạt khi đúng từ 90%, được 1 sao.", WAIT, 0b11),
            step("Hai tay · theo nhịp", "Đàn đều theo tiếng gõ nhịp. Đúng nốt từ 80% và phần lớn đúng nhịp ở tốc độ từ 75%: 2 sao. " +
                "Ở tốc độ 100%: 3 sao.", RHYTHM, 0b11),
        )
    }

    /** The first step not passed yet (listening included); null when all are passed. */
    fun next(steps: List<LessonStep>, done: Set<String>): LessonStep? = steps.firstOrNull { it.key !in done }

    /** Whether a complete run passes its step. Rhythm steps also need timing and at least 75% speed. */
    fun passed(complete: Boolean, mode: Int, accuracy: Int, onTimePercent: Int, speedPermille: Int): Boolean {
        if (!complete) return false
        return if (mode == RHYTHM) accuracy >= LearnProgress.RHYTHM_ACCURACY && onTimePercent >= LearnProgress.RHYTHM_ON_TIME &&
            speedPermille >= LearnProgress.RHYTHM_MIN_SPEED
        else accuracy >= LearnProgress.PASS_ACCURACY
    }
}
