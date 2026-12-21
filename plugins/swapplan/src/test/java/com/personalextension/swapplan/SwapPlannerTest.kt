package com.personalextension.swapplan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SwapPlannerTest {

    private fun kms(plan: SwapPlan) = plan.stops.map { SwapPlanner.kmText(it.km) }
    private fun froms(plan: SwapPlan) = plan.stops.map { SwapPlanner.kmText(it.searchFromKm) }

    @Test
    fun `SWP-UC01-SC1 chuyến ngắn không cần đổi pin`() {
        // SC: SWP-UC01-SC1
        val plan = SwapPlanner.plan(40.0, SwapParams(90, 70, 20))
        assertTrue(plan.stops.isEmpty())
        assertEquals(33, plan.arrivePercent)
    }

    @Test
    fun `SWP-UC01-SC2 chuyến xa đổi hai lần, mỗi lần tìm tủ từ 10 km trước`() {
        // SC: SWP-UC01-SC2
        val plan = SwapPlanner.plan(150.0, SwapParams(80, 70, 20))
        assertEquals(listOf(42, 98), kms(plan))
        assertEquals(listOf(32, 88), froms(plan))
        assertEquals(listOf(1, 2), plan.stops.map { it.index })
        assertEquals(26, plan.arrivePercent)
    }

    @Test
    fun `SWP-UC01-SC3 pin đã tới ngưỡng thì đổi ngay ở km 0`() {
        // SC: SWP-UC01-SC3
        val plan = SwapPlanner.plan(100.0, SwapParams(15, 70, 20))
        assertEquals(0.0, plan.stops.first().km, 0.0)
        assertEquals(0.0, plan.stops.first().searchFromKm, 0.0)
        // Đổi ngay ở km 0, rồi mỗi chặng 56 km
        assertEquals(listOf(0, 56), kms(plan))
    }

    @Test
    fun `còn lại vừa bằng quãng đi được thì không đổi thêm`() {
        val plan = SwapPlanner.plan(42.0, SwapParams(80, 70, 20))
        assertTrue(plan.stops.isEmpty())
        assertEquals(20, plan.arrivePercent)
    }

    @Test
    fun `chặng ngắn hơn khoảng tìm thì tìm từ chỗ vừa đổi`() {
        // Tầm 12 km, đổi khi còn 50 phần trăm: mỗi chặng chỉ 6 km
        val plan = SwapPlanner.plan(20.0, SwapParams(100, 12, 50))
        assertEquals(listOf(6.0, 12.0, 18.0), plan.stops.map { it.km })
        assertEquals(listOf(0.0, 6.0, 12.0), plan.stops.map { it.searchFromKm })
    }

    @Test
    fun `SWP-UC01-SC6 thông số ngoài khoảng báo lỗi`() {
        // SC: SWP-UC01-SC6
        assertEquals("Từ 10 đến 300 km", SwapPlanner.rangeError(5))
        assertNotNull(SwapPlanner.rangeError(301))
        assertNotNull(SwapPlanner.rangeError(null))
        assertNull(SwapPlanner.rangeError(10))
        assertNull(SwapPlanner.rangeError(300))
        assertEquals("Từ 5 đến 50 %", SwapPlanner.swapAtError(4))
        assertNull(SwapPlanner.swapAtError(50))
        assertEquals("Từ 0 đến 100 %", SwapPlanner.batteryError(101))
        assertNull(SwapPlanner.batteryError(0))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `lập chặng với thông số sai thì từ chối`() {
        SwapPlanner.plan(100.0, SwapParams(80, 5, 20))
    }
}
