package com.personalextension.swapplan.nav

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Cảnh báo quá tốc độ (NAV-UC01/BR-9). */
class SpeedRulesTest {
    private val limit = 60

    /** Chạy lần lượt các lần đọc (km/h, `null` là lần đọc bỏ qua), mỗi lần cách 1 giây; trả về các lần báo. */
    private fun run(vararg speeds: Int?, limit: Int = this.limit, startMs: Long = 0, gapMs: Long = 1_000): List<Int> {
        var state = SpeedState()
        val alerts = mutableListOf<Int>()
        speeds.forEachIndexed { i, kmh ->
            val d = SpeedRules.decide(state, kmh, limit, startMs + i * gapMs)
            state = d.state
            d.alertKmh?.let { alerts.add(it) }
        }
        return alerts
    }

    @Test
    fun `NAV-UC01-SC9 vượt ngưỡng ba lần đọc liền thì báo một lần`() {
        assertEquals(listOf(63), run(55, 61, 62, 63, 64, 65))
    }

    @Test
    fun `NAV-UC01-SC10 một lần nhảy số GPS không báo`() {
        assertEquals(emptyList<Int>(), run(55, 75, 55, 56, 80, 58))
    }

    @Test
    fun `đúng bằng ngưỡng không báo`() {
        assertEquals(emptyList<Int>(), run(60, 60, 60, 60))
    }

    @Test
    fun `NAV-UC01-SC11 vẫn quá tốc độ thì nhắc lại sau 60 giây`() {
        val speeds = Array<Int?>(70) { 70 }
        // Báo ở lần đọc thứ 3 (giây 2), nhắc ở giây 62
        assertEquals(listOf(70, 70), run(*speeds))
    }

    @Test
    fun `dao động quanh ngưỡng không báo lặp`() {
        assertEquals(listOf(62), run(61, 61, 62, 58, 59, 61, 62, 63, 57, 61, 62, 64))
    }

    @Test
    fun `giảm hẳn dưới ngưỡng thì lần vượt sau báo ngay`() {
        assertEquals(listOf(62, 63), run(61, 61, 62, 50, 61, 62, 63))
    }

    @Test
    fun `lần đọc bỏ qua không ngắt chuỗi vượt ngưỡng`() {
        assertEquals(listOf(63), run(61, null, 62, 63))
    }

    @Test
    fun `NAV-UC01-SC12 ngưỡng tắt thì không báo`() {
        assertEquals(emptyList<Int>(), run(120, 130, 140, 150, limit = SpeedRules.OFF))
    }

    @Test
    fun `đổi mét mỗi giây sang km mỗi giờ`() {
        assertEquals(36, SpeedRules.kmh(10f, null))
        assertEquals(62, SpeedRules.kmh(17.2f, 1f))
    }

    @Test
    fun `lần đọc sai số lớn hay không có tốc độ bị bỏ qua`() {
        assertNull(SpeedRules.kmh(null, null))
        assertNull(SpeedRules.kmh(20f, 3f))
        assertNull(SpeedRules.kmh(-1f, null))
    }

    @Test
    fun `chữ cảnh báo không có ký tự đặc biệt`() {
        val c = SpeedRules.content(62, 60)
        assertEquals("Quá tốc độ: 62 km/h", c.title)
        assertEquals("Giới hạn 60 km/h", c.text)
    }
}
