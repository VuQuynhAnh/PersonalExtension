package com.personalextension.swapplan

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Một điểm trên mặt đất, độ thập phân. */
data class LatLng(val lat: Double, val lon: Double)

/**
 * Đường đi dạng dãy điểm, biết km cộng dồn tới từng điểm, để tìm toạ độ của một điểm đổi pin theo km trên tuyến
 * (SWP-UC01/BR-5). Độ dài tuyến tính bằng chính các điểm này, nên km của điểm đổi và độ dài tuyến luôn khớp nhau.
 */
class RouteLine(private val points: List<LatLng>) {
    private val cumulativeKm: DoubleArray = DoubleArray(points.size).also { acc ->
        for (i in 1 until points.size) acc[i] = acc[i - 1] + distanceKm(points[i - 1], points[i])
    }

    init {
        require(points.isNotEmpty()) { "Tuyến không có điểm nào" }
    }

    val lengthKm: Double get() = cumulativeKm.last()

    /** Toạ độ ở km [km] tính từ điểm đầu; ngoài tuyến thì lấy điểm đầu hoặc điểm cuối. */
    fun pointAt(km: Double): LatLng {
        if (km <= 0.0 || points.size == 1) return points.first()
        if (km >= lengthKm) return points.last()
        // Điểm đầu tiên có km cộng dồn >= km cần tìm
        var lo = 1
        var hi = points.size - 1
        while (lo < hi) {
            val mid = (lo + hi) / 2
            if (cumulativeKm[mid] < km) lo = mid + 1 else hi = mid
        }
        val start = cumulativeKm[lo - 1]
        val segment = cumulativeKm[lo] - start
        if (segment <= 0.0) return points[lo]
        // Đoạn giữa hai điểm của tuyến rất ngắn: nội suy thẳng theo độ là đủ
        val t = (km - start) / segment
        val a = points[lo - 1]
        val b = points[lo]
        return LatLng(a.lat + (b.lat - a.lat) * t, a.lon + (b.lon - a.lon) * t)
    }

    companion object {
        private const val EARTH_RADIUS_KM = 6371.0088

        /** Khoảng cách theo mặt cầu (haversine). */
        fun distanceKm(a: LatLng, b: LatLng): Double {
            val dLat = Math.toRadians(b.lat - a.lat)
            val dLon = Math.toRadians(b.lon - a.lon)
            val h = sin(dLat / 2) * sin(dLat / 2) +
                cos(Math.toRadians(a.lat)) * cos(Math.toRadians(b.lat)) * sin(dLon / 2) * sin(dLon / 2)
            return 2 * EARTH_RADIUS_KM * asin(sqrt(h.coerceIn(0.0, 1.0)))
        }

        /**
         * Giải mã chuỗi polyline của Valhalla: cùng cách mã của Google nhưng 6 chữ số thập phân (độ × 10⁶).
         * Chuỗi hỏng ở cuối thì bỏ phần dở dang.
         */
        fun decodePolyline6(encoded: String): List<LatLng> {
            val result = mutableListOf<LatLng>()
            var index = 0
            var lat = 0L
            var lon = 0L
            while (index < encoded.length) {
                val dLat = readValue(encoded, index) ?: break
                index = dLat.second
                val dLon = readValue(encoded, index) ?: break
                index = dLon.second
                lat += dLat.first
                lon += dLon.first
                result += LatLng(lat / 1e6, lon / 1e6)
            }
            return result
        }

        /** Đọc một số đã mã; trả số và vị trí ký tự kế tiếp, `null` nếu chuỗi hết giữa chừng. */
        private fun readValue(s: String, start: Int): Pair<Long, Int>? {
            var index = start
            var shift = 0
            var value = 0L
            while (true) {
                if (index >= s.length) return null
                val b = s[index++].code - 63
                value = value or ((b and 0x1f).toLong() shl shift)
                shift += 5
                if (b < 0x20) break
            }
            val decoded = if (value and 1L != 0L) (value shr 1).inv() else value shr 1
            return decoded to index
        }
    }
}
