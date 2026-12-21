package com.personalextension.swapplan

import org.junit.Assert.assertEquals
import org.junit.Test

class RouteLineTest {

    @Test
    fun `giải mã polyline 6 chữ số`() {
        // Chuỗi mẫu của Google (5 chữ số) đọc theo 6 chữ số thì mọi toạ độ nhỏ đi 10 lần
        val points = RouteLine.decodePolyline6("_p~iF~ps|U_ulLnnqC_mqNvxq`@")
        assertEquals(listOf(LatLng(3.85, -12.02), LatLng(4.07, -12.095), LatLng(4.3252, -12.6453)), points)
    }

    @Test
    fun `giải mã điểm đầu tuyến thật của Valhalla`() {
        assertEquals(listOf(LatLng(21.024498, 105.841306)), RouteLine.decodePolyline6("cnfbg@sh`{hE"))
    }

    @Test
    fun `chuỗi hỏng ở cuối thì bỏ phần dở dang`() {
        assertEquals(1, RouteLine.decodePolyline6("cnfbg@sh`{hEc").size)
        assertEquals(0, RouteLine.decodePolyline6("").size)
    }

    @Test
    fun `độ dài và điểm ở giữa tuyến`() {
        // Một độ kinh trên xích đạo dài khoảng 111,195 km
        val line = RouteLine(listOf(LatLng(0.0, 0.0), LatLng(0.0, 0.5), LatLng(0.0, 1.0)))
        assertEquals(111.195, line.lengthKm, 0.001)
        val mid = line.pointAt(line.lengthKm * 0.75)
        assertEquals(0.0, mid.lat, 1e-9)
        assertEquals(0.75, mid.lon, 1e-6)
    }

    @Test
    fun `km ngoài tuyến lấy điểm đầu hoặc điểm cuối`() {
        val line = RouteLine(listOf(LatLng(21.0, 105.8), LatLng(20.5, 105.9)))
        assertEquals(LatLng(21.0, 105.8), line.pointAt(-1.0))
        assertEquals(LatLng(20.5, 105.9), line.pointAt(1000.0))
        assertEquals(LatLng(21.0, 105.8), RouteLine(listOf(LatLng(21.0, 105.8))).pointAt(5.0))
    }
}
