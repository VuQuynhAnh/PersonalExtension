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

    @Test
    fun `SWP-UC01-SC2 lộ trình có ba chặng kèm pin đầu và cuối chặng`() {
        // SC: SWP-UC01-SC2
        val params = SwapParams(80, 70, 20)
        val plan = SwapPlanner.plan(150.0, params)
        val legs = SwapPlanner.legs(plan.totalKm, params, plan.stops)
        assertEquals(listOf(42.0, 56.0, 52.0), legs.map { it.lengthKm })
        assertEquals(listOf(80, 100, 100), legs.map { it.startPercent })
        assertEquals(listOf(20, 20, 26), legs.map { it.endPercent })
        // Pin cuối chặng cuối khớp pin ước còn khi tới nơi
        assertEquals(plan.arrivePercent, legs.last().endPercent)
    }

    @Test
    fun `không cần đổi thì một chặng, đổi ngay thì chặng đầu dài 0 km`() {
        val short = SwapParams(90, 70, 20)
        val one = SwapPlanner.legs(40.0, short, SwapPlanner.plan(40.0, short).stops)
        assertEquals(1, one.size)
        assertEquals(90, one[0].startPercent)
        assertEquals(33, one[0].endPercent)

        val low = SwapParams(15, 70, 20)
        val legs = SwapPlanner.legs(100.0, low, SwapPlanner.plan(100.0, low).stops)
        assertEquals(0.0, legs[0].lengthKm, 0.0)
        assertEquals(100, legs[1].startPercent)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `lập chặng với thông số sai thì từ chối`() {
        SwapPlanner.plan(100.0, SwapParams(80, 5, 20))
    }
}
