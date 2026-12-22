package com.personalextension.swapplan

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OsmJsonTest {

    @Test
    fun `SWP-UC01-SC4 tìm nơi theo tên, thành phố đứng trước đường cùng tên`() {
        // SC: SWP-UC01-SC4 (rút gọn từ kết quả thật của Photon, 2026-12-22)
        val placeBody = """{"type":"FeatureCollection","features":[
            {"type":"Feature","properties":{"name":"Phủ Lý","countrycode":"VN","state":"Tỉnh Ninh Bình","type":"city"},
             "geometry":{"type":"Point","coordinates":[105.9139,20.5411]}},
            {"type":"Feature","properties":{"name":"Phủ Lý","countrycode":"VN","city":"Phủ Lý","state":"Tỉnh Ninh Bình","type":"district"},
             "geometry":{"type":"Point","coordinates":[105.92,20.54]}}
        ]}"""
        val otherBody = """{"type":"FeatureCollection","features":[
            {"type":"Feature","properties":{"name":"Cầu Phủ Lý","countrycode":"VN","district":"Hà Nam","state":"Tỉnh Ninh Bình"},
             "geometry":{"type":"Point","coordinates":[105.916028,20.5491399]}},
            {"type":"Feature","properties":{"name":"Phủ Lý","countrycode":"VN","state":"Tỉnh Ninh Bình"},
             "geometry":{"type":"Point","coordinates":[105.9139,20.5411]}}
        ]}"""
        val places = OsmJson.mergePlaces(OsmJson.parsePhoton(placeBody), OsmJson.parsePhoton(otherBody))
        assertEquals(
            listOf("Phủ Lý, Tỉnh Ninh Bình", "Cầu Phủ Lý, Hà Nam, Tỉnh Ninh Bình"),
            places.map { it.label },
        )
        // GeoJSON ghi kinh độ trước
        assertEquals(LatLng(20.5411, 105.9139), places[0].point)
    }

    @Test
    fun `nhãn Photon ghép số nhà, đường, tổ dân phố, quận, thành phố, bỏ nơi ngoài Việt Nam`() {
        val body = """{"features":[
            {"properties":{"name":"Chợ Đồng Xuân","street":"Phố Cầu Đông","locality":"Tổ dân phố Đồng Xuân 1","district":"Hoàn Kiếm","city":"Hà Nội","countrycode":"VN"},
             "geometry":{"coordinates":[105.849671,21.0382556]}},
            {"properties":{"housenumber":"18","street":"Phố Huế","city":"Hà Nội","countrycode":"VN"},
             "geometry":{"coordinates":[105.85,21.01]}},
            {"properties":{"name":"จังหวัดหนองบัวลำภู","countrycode":"TH"},"geometry":{"coordinates":[102.3,17.2]}},
            {"properties":{"name":"Hỏng","countrycode":"VN"},"geometry":{"coordinates":[105.8]}}
        ]}"""
        val places = OsmJson.parsePhoton(body)
        assertEquals(
            listOf("Chợ Đồng Xuân, Phố Cầu Đông, Tổ dân phố Đồng Xuân 1, Hoàn Kiếm, Hà Nội", "18 Phố Huế, Hà Nội"),
            places.map { it.label },
        )
        assertTrue(OsmJson.parsePhoton("""{"message":"bad request"}""").isEmpty())
    }

    @Test
    fun `gộp kết quả tìm tối đa 5 nơi`() {
        val many = (1..8).map { Place("Nơi $it", LatLng(21.0, 105.0 + it / 100.0)) }
        assertEquals(5, OsmJson.mergePlaces(many.take(3), many.drop(2)).size)
        assertEquals("Nơi 4", OsmJson.mergePlaces(many.take(3), many.drop(2))[3].label)
    }

    @Test
    fun `SWP-UC01-SC9 tự tìm khi ngừng gõ khi đủ hai chữ, không tự nhận toạ độ đang gõ`() {
        // SC: SWP-UC01-SC9
        assertEquals("Phủ Lý", OsmJson.autoSearchText("  Phủ Lý "))
        assertEquals("18 Phố Huế", OsmJson.autoSearchText("18 Phố Huế"))
        assertNull(OsmJson.autoSearchText("P"))
        assertNull(OsmJson.autoSearchText("   "))
        assertNull(OsmJson.autoSearchText("21.02, 105.8"))
        assertNull(OsmJson.autoSearchText("21."))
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
