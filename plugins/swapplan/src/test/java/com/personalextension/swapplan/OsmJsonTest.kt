package com.personalextension.swapplan

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OsmJsonTest {

    @Test
    fun `SWP-UC01-SC4 tìm nơi theo tên, bỏ mã bưu chính và tên nước`() {
        // SC: SWP-UC01-SC4 (rút gọn từ kết quả thật của Nominatim)
        val body = """[
            {"lat":"20.5445676","lon":"105.9339242","display_name":"Thành phố Phủ Lý, Phường Phủ Lý, Tỉnh Ninh Bình, Việt Nam"},
            {"lat":"21.0382556","lon":"105.8496710","display_name":"Chợ Đồng Xuân, Phố Cầu Đông, Phường Hoàn Kiếm, Hà Nội, 11024, Việt Nam"},
            {"lat":"x","lon":"105.8","display_name":"Hỏng"}
        ]"""
        val places = OsmJson.parseSearch(body)
        assertEquals(2, places.size)
        assertEquals("Thành phố Phủ Lý, Phường Phủ Lý, Tỉnh Ninh Bình", places[0].label)
        assertEquals(LatLng(20.5445676, 105.9339242), places[0].point)
        assertEquals("Chợ Đồng Xuân, Phố Cầu Đông, Phường Hoàn Kiếm, Hà Nội", places[1].label)
    }

    @Test
    fun `tên nơi gần điểm đổi là xã phường và tỉnh`() {
        val body = """{"display_name":"Xóm Hạ, Xã Chương Dương, Hà Nội, 13632, Việt Nam"}"""
        assertEquals("Xã Chương Dương, Hà Nội", OsmJson.parsePlaceName(body))
        assertNull(OsmJson.parsePlaceName("""{"error":"Unable to geocode"}"""))
        assertNull(OsmJson.parsePlaceName("""{"display_name":"Việt Nam"}"""))
    }

    @Test
    fun `đọc toạ độ người dùng gõ`() {
        assertEquals(LatLng(21.0245, 105.8412), OsmJson.parseCoordinate(" 21.0245, 105.8412 "))
        assertEquals(LatLng(21.0245, 105.8412), OsmJson.parseCoordinate("21.0245 105.8412"))
        assertNull(OsmJson.parseCoordinate("18 25"))
        assertNull(OsmJson.parseCoordinate("Phủ Lý"))
        assertNull(OsmJson.parseCoordinate("95.0, 105.0"))
        assertEquals("21.02450, 105.84120", OsmJson.coordinateLabel(LatLng(21.0245, 105.8412)))
    }

    @Test
    fun `truy vấn Valhalla đi xe máy, đường ngắn nhất`() {
        val o = JSONObject(OsmJson.routeRequest(LatLng(21.0, 105.8), LatLng(20.5, 105.9)))
        assertEquals("motor_scooter", o.getString("costing"))
        assertTrue(o.getJSONObject("costing_options").getJSONObject("motor_scooter").getBoolean("shortest"))
        assertEquals("none", o.getString("directions_type"))
        assertEquals(20.5, o.getJSONArray("locations").getJSONObject(1).getDouble("lat"), 0.0)
    }

    @Test
    fun `đọc tuyến Valhalla, nối các chặng`() {
        val body = """{"trip":{"legs":[{"shape":"_p~iF~ps|U_ulLnnqC"},{"shape":"_mqNvxq`@"}]}}"""
        // Chặng sau là điểm riêng (mã từ gốc 0), không trùng điểm cuối chặng trước
        val route = OsmJson.parseRoute(body) as RouteResponse.Found
        assertEquals(3, route.points.size)
        assertEquals(LatLng(3.85, -12.02), route.points.first())
    }

    @Test
    fun `Valhalla báo lỗi là không có đường`() {
        val body = """{"error_code":442,"error":"No path could be found for input","status_code":400}"""
        assertEquals(RouteResponse.NoRoute(442), OsmJson.parseRoute(body))
        assertEquals(RouteResponse.NoRoute(0), OsmJson.parseRoute("""{"trip":{"legs":[]}}"""))
    }

    @Test
    fun `lưu và đọc lại chuyến gần nhất`() {
        val trip = Trip(
            Place("Hà Nội", LatLng(21.0, 105.8)),
            Place("Phủ Lý", LatLng(20.5, 105.9)),
            SwapParams(80, 70, 20),
            150.0,
            listOf(
                TripStop(SwapStop(1, 42.0, 32.0), LatLng(20.8, 105.88), "Xã Chương Dương, Hà Nội"),
                TripStop(SwapStop(2, 98.0, 88.0), LatLng(20.6, 105.9), null),
            ),
            26,
        )
        assertEquals(trip, Trip.fromJson(trip.toJson()))
        assertNull(Trip.fromJson("""{"from":1}"""))
        assertNull(Trip.fromJson(null))
    }
}
