package com.personalextension.swapplan

import org.json.JSONArray
import org.json.JSONObject

/** Một nơi người dùng chọn làm điểm đi hay điểm đến (SWP-UC01/BR-1). */
data class Place(val label: String, val point: LatLng)

/** Kết quả tìm đường của Valhalla. */
sealed class RouteResponse {
    data class Found(val points: List<LatLng>) : RouteResponse()

    /** Máy chủ trả lời nhưng không có đường: [code] là mã lỗi Valhalla (vd 442 không có đường, 154 quá xa). */
    data class NoRoute(val code: Int) : RouteResponse()
}

/**
 * Dựng truy vấn và đọc kết quả của Photon (tìm nơi), Nominatim (tra tên nơi) và Valhalla (tìm đường) (SWP-UC01/BR-1,
 * BR-3, BR-5). Không đụng Android để JUnit chạy được.
 */
object OsmJson {
    /** Mã lỗi Valhalla khi quãng đường vượt giới hạn của máy chủ. */
    const val CODE_TOO_FAR = 154

    // Bắt buộc có phần thập phân để chữ như "18 25" (số nhà) vẫn được tìm như tên nơi
    private val COORDINATE = Regex("""^\s*(-?\d{1,3}\.\d+)\s*[,;\s]\s*(-?\d{1,3}\.\d+)\s*$""")
    private val POSTCODE = Regex("""^\d{4,6}$""")
    private const val COUNTRY = "Việt Nam"

    /** Chữ chỉ gồm số và dấu của toạ độ: có thể là toạ độ đang gõ dở. */
    private val NUMERIC = Regex("""^[-\d.,;\s]+$""")
    private const val AUTO_SEARCH_MIN_CHARS = 2
    private const val SEARCH_LIMIT = 5

    /** Ô nhập là toạ độ "vĩ độ, kinh độ" (dấu chấm thập phân) thì trả toạ độ, không thì `null` (SWP-UC01/BR-1). */
    fun parseCoordinate(text: String): LatLng? {
        val m = COORDINATE.matchEntire(text) ?: return null
        val lat = m.groupValues[1].toDoubleOrNull() ?: return null
        val lon = m.groupValues[2].toDoubleOrNull() ?: return null
        if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return null
        return LatLng(lat, lon)
    }

    /** Nhãn của một nơi chọn bằng toạ độ hay vị trí hiện tại: 5 chữ số thập phân (khoảng 1 m). */
    fun coordinateLabel(point: LatLng): String = "%.5f, %.5f".format(java.util.Locale.US, point.lat, point.lon)

    /**
     * Chữ đang gõ có nên tự tìm khi người dùng ngừng gõ không (SWP-UC01/BR-1): trả chữ đã cắt khoảng trắng, hoặc `null`
     * khi quá ngắn hay trông như toạ độ (toạ độ chỉ nhận khi bấm Tìm, để không nhận nhầm toạ độ đang gõ dở).
     */
    fun autoSearchText(text: String): String? {
        val t = text.trim()
        if (t.length < AUTO_SEARCH_MIN_CHARS || NUMERIC.matches(t)) return null
        return t
    }

    /**
     * Kết quả tìm nơi của Photon (GeoJSON): chỉ giữ nơi ở Việt Nam (khung tìm hình chữ nhật lấn sang nước bên cạnh).
     * Nhãn ghép tên, đường, phường/xã, quận/huyện, thành phố, tỉnh, bỏ phần lặp (SWP-UC01/BR-1).
     */
    fun parsePhoton(body: String): List<Place> {
        val features = JSONObject(body).optJSONArray("features") ?: return emptyList()
        val places = mutableListOf<Place>()
        for (i in 0 until features.length()) {
            val f = features.optJSONObject(i) ?: continue
            val p = f.optJSONObject("properties") ?: continue
            if (!p.optString("countrycode").equals("VN", ignoreCase = true)) continue
            val c = f.optJSONObject("geometry")?.optJSONArray("coordinates") ?: continue
            // GeoJSON ghi kinh độ trước vĩ độ
            val lon = c.optDouble(0).takeUnless { it.isNaN() } ?: continue
            val lat = c.optDouble(1).takeUnless { it.isNaN() } ?: continue
            val street = listOf(text(p, "housenumber"), text(p, "street")).filterNotNull().joinToString(" ").ifEmpty { null }
            val parts = listOf(text(p, "name"), street, text(p, "locality"), text(p, "district"), text(p, "city"), text(p, "county"), text(p, "state"))
            val label = parts.filterNotNull().distinctBy { it.lowercase() }.joinToString(", ")
            places += Place(label.ifEmpty { coordinateLabel(LatLng(lat, lon)) }, LatLng(lat, lon))
        }
        return places
    }

    /**
     * Gộp kết quả tìm nơi chốn (thành phố, phường, xã) với kết quả tìm mọi thứ: Photon xếp đường, cầu mang tên thành
     * phố lên trước chính thành phố đó, nên nơi chốn đứng đầu. Nhãn trùng chỉ giữ một, tối đa [SEARCH_LIMIT] nơi.
     */
    fun mergePlaces(places: List<Place>, others: List<Place>): List<Place> =
        (places + others).distinctBy { it.label.lowercase() }.take(SEARCH_LIMIT)

    private fun text(o: JSONObject, key: String): String? = o.optString(key).trim().takeIf { it.isNotEmpty() }

    /**
     * Tên nơi gần một điểm đổi pin, từ kết quả tra ngược của Nominatim: hai phần cuối của địa chỉ sau khi bỏ mã bưu
     * chính và tên nước, thường là xã/phường và tỉnh/thành phố (SWP-UC01/BR-5). Không có địa chỉ thì `null`.
     */
    fun parsePlaceName(body: String): String? {
        val o = JSONObject(body)
        if (o.has("error")) return null
        val parts = nameParts(o.optString("display_name"))
        if (parts.isEmpty()) return null
        return parts.takeLast(2).joinToString(", ")
    }

    private fun nameParts(displayName: String): List<String> =
        displayName.split(',').map { it.trim() }.filter { it.isNotEmpty() && it != COUNTRY && !POSTCODE.matches(it) }

    /**
     * Truy vấn Valhalla: xe máy (`motor_scooter`, không đi đường cao tốc), ưu tiên đường ngắn nhất, không cần câu chỉ
     * dẫn từng bước (SWP-UC01/BR-3).
     */
    fun routeRequest(from: LatLng, to: LatLng): String {
        val locations = JSONArray()
            .put(JSONObject().put("lat", from.lat).put("lon", from.lon))
            .put(JSONObject().put("lat", to.lat).put("lon", to.lon))
        val options = JSONObject().put("motor_scooter", JSONObject().put("shortest", true))
        return JSONObject()
            .put("locations", locations)
            .put("costing", "motor_scooter")
            .put("costing_options", options)
            .put("directions_type", "none")
            .put("units", "kilometers")
            .toString()
    }

    /** Kết quả tìm đường của Valhalla: nối điểm của mọi chặng; có `error_code` là không có đường. */
    fun parseRoute(body: String): RouteResponse {
        val o = JSONObject(body)
        if (o.has("error_code")) return RouteResponse.NoRoute(o.optInt("error_code"))
        val legs = o.optJSONObject("trip")?.optJSONArray("legs") ?: return RouteResponse.NoRoute(0)
        val points = mutableListOf<LatLng>()
        for (i in 0 until legs.length()) {
            val shape = legs.optJSONObject(i)?.optString("shape").orEmpty()
            val legPoints = RouteLine.decodePolyline6(shape)
            // Điểm đầu chặng sau trùng điểm cuối chặng trước
            points += if (points.isNotEmpty() && legPoints.firstOrNull() == points.last()) legPoints.drop(1) else legPoints
        }
        return if (points.isEmpty()) RouteResponse.NoRoute(0) else RouteResponse.Found(points)
    }
}
