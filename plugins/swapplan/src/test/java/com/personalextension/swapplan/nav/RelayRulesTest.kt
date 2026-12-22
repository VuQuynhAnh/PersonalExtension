package com.personalextension.swapplan.nav

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Khi nào phát lại cho đồng hồ (NAV-UC01/BR-4) */
class RelayRulesTest {
    private val marks = RelayRules.DEFAULT_MARKS
    private fun step(instruction: String, meters: Int?) = NavStep(instruction, meters?.let { "$it m" }, meters)

    /** Chạy lần lượt các lần Maps cập nhật, trả về khoảng cách ở những lần được phát. */
    private fun run(vararg updates: Pair<String, Int?>): List<Int?> {
        var state = RelayState()
        val sent = mutableListOf<Int?>()
        for ((instruction, meters) in updates) {
            val d = RelayRules.decide(state, step(instruction, meters), marks)
            state = d.state
            if (d.send) sent += meters
        }
        return sent
    }

    // SC: NAV-UC01-SC2
    @Test
    fun chiDanMoi_baoNgay() {
        assertTrue(RelayRules.decide(RelayState(), step("Rẽ trái", 800), marks).send)
    }

    // SC: NAV-UC01-SC2
    @Test
    fun cungChiDan_chiBaoKhiXuongToiMoc() {
        assertEquals(listOf(800, 500, 200, 50), run("Rẽ trái" to 800, "Rẽ trái" to 700, "Rẽ trái" to 500, "Rẽ trái" to 450, "Rẽ trái" to 200, "Rẽ trái" to 120, "Rẽ trái" to 50, "Rẽ trái" to 20))
    }

    @Test
    fun capNhatNhayQuaNhieuMoc_chiBaoMotLan() {
        assertEquals(listOf(800, 150), run("Rẽ trái" to 800, "Rẽ trái" to 150, "Rẽ trái" to 140))
    }

    @Test
    fun chiDanMoiXuatHienKhiDaSatCho_moc_khongBaoLai() {
        // Chỉ dẫn mới hiện khi còn 180 m: mốc 500, 200 coi như đã qua, chỉ còn mốc 50
        assertEquals(listOf(180, 50), run("Rẽ phải" to 180, "Rẽ phải" to 150, "Rẽ phải" to 50))
    }

    @Test
    fun saiSoGpsQuanhMoc_khongRungLap() {
        assertEquals(listOf(800, 200), run("Rẽ trái" to 800, "Rẽ trái" to 200, "Rẽ trái" to 220, "Rẽ trái" to 200))
    }

    @Test
    fun diLacRoiQuayLai_mocDuocBaoLai() {
        assertEquals(listOf(800, 200, 200), run("Rẽ trái" to 800, "Rẽ trái" to 200, "Rẽ trái" to 450, "Rẽ trái" to 200))
    }

    @Test
    fun khongDocDuocKhoangCach_chiBaoKhiDoiChiDan() {
        assertEquals(listOf(null, null), run("Rẽ trái" to null, "Rẽ trái" to null, "Rẽ phải" to null))
    }

    // SC: NAV-UC01-SC3
    @Test
    fun boChonMoc_chiConBaoKhiCoChiDanMoi() {
        val d1 = RelayRules.decide(RelayState(), step("Rẽ trái", 800), emptySet())
        assertFalse(RelayRules.decide(d1.state, step("Rẽ trái", 50), emptySet()).send)
    }
}
