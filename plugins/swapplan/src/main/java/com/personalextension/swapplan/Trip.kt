package com.personalextension.swapplan

import org.json.JSONArray
import org.json.JSONObject

/** Một lần đổi pin của chuyến kèm toạ độ trên tuyến và tên nơi gần đó (`null` khi không tra được tên). */
data class TripStop(val stop: SwapStop, val point: LatLng, val placeName: String?)

/** Chuyến đã lập chặng, lưu trên máy để xem lại khi mất mạng giữa đường (SWP-UC01/BR-6). */
data class Trip(
    val from: Place,
    val to: Place,
    val params: SwapParams,
    val totalKm: Double,
    val stops: List<TripStop>,
    val arrivePercent: Int,
) {
    fun toJson(): String = JSONObject()
        .put("from", placeJson(from))
        .put("to", placeJson(to))
        .put("battery", params.batteryPercent)
        .put("range", params.fullRangeKm)
        .put("swapAt", params.swapAtPercent)
        .put("totalKm", totalKm)
        .put("arrive", arrivePercent)
        .put("stops", JSONArray().also { array ->
            for (s in stops) {
                array.put(
                    JSONObject()
                        .put("km", s.stop.km)
                        .put("from", s.stop.searchFromKm)
                        .put("lat", s.point.lat)
                        .put("lon", s.point.lon)
                        .put("name", s.placeName ?: JSONObject.NULL),
                )
            }
        })
        .toString()

    companion object {
        /** Đọc chuyến đã lưu; dữ liệu hỏng (vd từ bản app cũ) thì coi như chưa có chuyến. */
        fun fromJson(text: String?): Trip? {
            if (text.isNullOrEmpty()) return null
            return try {
                val o = JSONObject(text)
                val array = o.getJSONArray("stops")
                val stops = (0 until array.length()).map { i ->
                    val s = array.getJSONObject(i)
                    TripStop(
                        SwapStop(i + 1, s.getDouble("km"), s.getDouble("from")),
                        LatLng(s.getDouble("lat"), s.getDouble("lon")),
                        if (s.isNull("name")) null else s.getString("name"),
                    )
                }
                Trip(
                    place(o.getJSONObject("from")),
                    place(o.getJSONObject("to")),
                    SwapParams(o.getInt("battery"), o.getInt("range"), o.getInt("swapAt")),
                    o.getDouble("totalKm"),
                    stops,
                    o.getInt("arrive"),
                )
            } catch (_: Exception) {
                null
            }
        }

        fun placeJson(p: Place): JSONObject = JSONObject().put("label", p.label).put("lat", p.point.lat).put("lon", p.point.lon)

        fun place(o: JSONObject): Place = Place(o.getString("label"), LatLng(o.getDouble("lat"), o.getDouble("lon")))
    }
}
