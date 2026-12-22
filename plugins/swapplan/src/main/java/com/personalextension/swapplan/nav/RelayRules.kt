package com.personalextension.swapplan.nav

/** Việc chuyển của chuyến đang dẫn: chỉ dẫn đã phát gần nhất và các mốc khoảng cách đã báo cho chỉ dẫn đó. */
data class RelayState(val instruction: String? = null, val firedMarks: Set<Int> = emptySet())

/** Kết quả xét một lần Maps cập nhật thông báo: có phát cho đồng hồ không, và trạng thái mới. */
data class RelayDecision(val send: Boolean, val state: RelayState)

/**
 * Khi nào phát lại cho đồng hồ (NAV-UC01/BR-4). Maps cập nhật thông báo dẫn đường mỗi giây; phát mỗi lần thì đồng hồ
 * rung liên tục, nên chỉ phát khi có chỉ dẫn mới, hoặc khi khoảng cách tới chỗ rẽ vừa xuống tới một mốc người dùng chọn.
 */
object RelayRules {
    /** Các mốc người dùng chọn được, tính bằng mét. */
    val MARK_OPTIONS = listOf(1000, 500, 200, 50)
    val DEFAULT_MARKS = setOf(500, 200, 50)

    fun decide(state: RelayState, step: NavStep, marks: Set<Int>): RelayDecision {
        val meters = step.meters
        if (step.instruction != state.instruction) {
            // Chỉ dẫn mới: báo ngay. Mốc đã ở xa phía sau (chỉ dẫn mới xuất hiện khi đã sát chỗ rẽ) coi như đã báo,
            // để lần cập nhật kế tiếp không rung thêm lần nữa
            val passed = if (meters == null) emptySet() else marks.filter { meters <= it }.toSet()
            return RelayDecision(true, RelayState(step.instruction, passed))
        }
        if (meters == null) return RelayDecision(false, state)
        // Đi lạc rồi quay lại (khoảng cách tăng gấp đôi mốc) thì mốc đó được báo lại; gấp đôi để sai số GPS quanh mốc
        // không làm rung lặp
        val stillFired = state.firedMarks.filter { meters < it * 2 }.toSet()
        val crossed = marks.filter { it !in stillFired && meters <= it }
        if (crossed.isEmpty()) return RelayDecision(false, state.copy(firedMarks = stillFired))
        return RelayDecision(true, state.copy(firedMarks = stillFired + crossed))
    }
}
