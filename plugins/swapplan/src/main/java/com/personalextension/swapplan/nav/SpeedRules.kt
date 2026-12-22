package com.personalextension.swapplan.nav

import kotlin.math.roundToInt

/** [overCount]: số lần đọc liền nhau vượt ngưỡng; [alerted]: đã báo trong lần quá tốc độ này. */
data class SpeedState(val overCount: Int = 0, val alerted: Boolean = false, val lastAlertMs: Long = 0)

/** [alertKmh] khác `null` khi phải phát cảnh báo với tốc độ đó. */
data class SpeedDecision(val state: SpeedState, val alertKmh: Int?)

/**
 * Cảnh báo quá tốc độ khi đang dẫn đường (NAV-UC01/BR-9), logic thuần để JUnit chạy được:
 * - vượt ngưỡng (lớn hơn hẳn) [CONFIRM_READINGS] lần đọc GPS liền nhau mới báo, để một lần nhảy số không làm đồng hồ rung;
 * - còn quá tốc độ thì nhắc lại sau mỗi [REMIND_MS];
 * - giảm xuống dưới ngưỡng trừ [RESET_MARGIN_KMH] mới coi là hết quá tốc độ: dao động quanh ngưỡng không báo lặp.
 */
object SpeedRules {
    /** Ngưỡng 0 là tắt cảnh báo. */
    const val OFF = 0
    val LIMIT_OPTIONS = listOf(40, 50, 60, 70, 80, 90, 100, 120)

    const val CONFIRM_READINGS = 3
    const val REMIND_MS = 60_000L
    const val RESET_MARGIN_KMH = 5

    /** Sai số tốc độ lớn hơn ngần này (≈ 9 km/h) thì lần đọc không đáng tin. */
    private const val MAX_SPEED_ERROR_MPS = 2.5f

    /** Tốc độ GPS (m/s) sang km/h; không có tốc độ, số âm hay sai số lớn thì `null` (lần đọc bị bỏ qua). */
    fun kmh(speedMps: Float?, speedErrorMps: Float?): Int? {
        if (speedMps == null || speedMps < 0f) return null
        if (speedErrorMps != null && speedErrorMps > MAX_SPEED_ERROR_MPS) return null
        return (speedMps * 3.6f).roundToInt()
    }

    /** [kmh] `null`: lần đọc bị bỏ qua, giữ nguyên trạng thái (mất GPS chốc lát không ngắt chuỗi vượt ngưỡng). */
    fun decide(state: SpeedState, kmh: Int?, limit: Int, nowMs: Long): SpeedDecision {
        if (limit <= OFF) return SpeedDecision(SpeedState(), null)
        if (kmh == null) return SpeedDecision(state, null)
        if (kmh <= limit) {
            val calm = kmh <= limit - RESET_MARGIN_KMH
            return SpeedDecision(state.copy(overCount = 0, alerted = state.alerted && !calm), null)
        }
        val over = state.overCount + 1
        val due = over >= CONFIRM_READINGS && (!state.alerted || nowMs - state.lastAlertMs >= REMIND_MS)
        if (!due) return SpeedDecision(state.copy(overCount = over), null)
        return SpeedDecision(SpeedState(overCount = over, alerted = true, lastAlertMs = nowMs), kmh)
    }

    /** Chữ cảnh báo: không dùng ký tự đặc biệt vì phông của đồng hồ có thể không hiện được. */
    fun content(kmh: Int, limit: Int) = RelayContent("Quá tốc độ: $kmh km/h", "Giới hạn $limit km/h")
}
