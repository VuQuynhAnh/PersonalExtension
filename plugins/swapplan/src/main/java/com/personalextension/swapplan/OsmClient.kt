package com.personalextension.swapplan

import android.os.SystemClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONException
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Lỗi gọi máy chủ bản đồ, chia theo câu báo người dùng thấy (SWP-UC01/BR-7). */
class OsmException(val kind: Kind, cause: Throwable? = null) : Exception(kind.name, cause) {
    enum class Kind { NETWORK, SERVER }
}

/**
 * Gọi Photon (tìm nơi), Nominatim (tra tên nơi) và Valhalla của FOSSGIS (tìm đường xe máy) (SWP-UC01/BR-1, BR-3,
 * BR-5). Đây là máy chủ miễn phí dùng chung: gửi kèm tên app, không gửi thông tin cá nhân; Nominatim và FOSSGIS đòi
 * các truy vấn cách nhau ít nhất 1 giây (SWP-UC01/BR-7).
 */
class OsmClient(private val userAgent: String) {

    /**
     * Tìm nơi trong Việt Nam theo chữ đang gõ (SWP-UC01/BR-1). Nominatim cấm tự tìm khi đang gõ nên dùng Photon, máy
     * chủ làm cho việc đó; Photon không đặt giới hạn 1 giây nên không chờ khoá chung, chỉ cần dùng vừa phải (một lượt
     * tìm sau khi ngừng gõ, hai truy vấn).
     */
    suspend fun search(query: String): List<Place> {
        val base = "$PHOTON/api/?bbox=$VN_BBOX&q=" + encode(query)
        val places = call("$base&limit=$PLACE_LIMIT&osm_tag=place", OsmJson::parsePhoton, gated = false)
        val others = call("$base&limit=$OTHER_LIMIT", OsmJson::parsePhoton, gated = false)
        return OsmJson.mergePlaces(places, others)
    }

    /** Tên nơi gần một điểm; lỗi mạng hay máy chủ thì `null` (vẫn hiện toạ độ, không làm hỏng cả chuyến). */
    suspend fun placeName(point: LatLng): String? = try {
        call("$NOMINATIM/reverse?format=jsonv2&zoom=14&accept-language=vi&lat=${point.lat}&lon=${point.lon}", OsmJson::parsePlaceName)
    } catch (_: OsmException) {
        null
    }

    suspend fun route(from: LatLng, to: LatLng): RouteResponse =
        call("$VALHALLA/route?json=" + encode(OsmJson.routeRequest(from, to)), OsmJson::parseRoute)

    /** Gọi rồi đọc kết quả; máy chủ trả thứ không phải JSON mong đợi (trang lỗi, bảo trì) là lỗi máy chủ. */
    private suspend fun <T> call(url: String, parse: (String) -> T, gated: Boolean = true): T {
        val body = if (gated) get(url) else withContext(Dispatchers.IO) { fetch(url) }
        return try {
            parse(body)
        } catch (e: JSONException) {
            throw OsmException(OsmException.Kind.SERVER, e)
        }
    }

    private suspend fun get(url: String): String = gate.withLock {
        val wait = lastRequestAt + MIN_GAP_MS - SystemClock.elapsedRealtime()
        if (wait > 0) delay(wait)
        try {
            withContext(Dispatchers.IO) { fetch(url) }
        } finally {
            lastRequestAt = SystemClock.elapsedRealtime()
        }
    }

    private fun fetch(url: String): String {
        val conn = try {
            (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("User-Agent", userAgent)
                setRequestProperty("Accept", "application/json")
            }
        } catch (e: IOException) {
            throw OsmException(OsmException.Kind.NETWORK, e)
        }
        try {
            val code = try {
                conn.responseCode
            } catch (e: IOException) {
                throw OsmException(OsmException.Kind.NETWORK, e)
            }
            // Valhalla trả "không có đường" bằng mã 400 kèm JSON lỗi: vẫn đọc thân để biết lý do
            val stream = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?: throw OsmException(OsmException.Kind.SERVER)
            val body = try {
                stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            } catch (e: IOException) {
                throw OsmException(OsmException.Kind.NETWORK, e)
            }
            if (code !in 200..299 && code != 400) throw OsmException(OsmException.Kind.SERVER)
            return body
        } finally {
            conn.disconnect()
        }
    }

    private fun encode(text: String): String = URLEncoder.encode(text, "UTF-8")

    private companion object {
        const val PHOTON = "https://photon.komoot.io"

        /** Khung chữ nhật bao Việt Nam (kinh độ, vĩ độ tây nam rồi đông bắc); lấn sang nước bên cạnh nên còn lọc theo mã nước. */
        const val VN_BBOX = "102.1,8.2,109.5,23.4"
        const val PLACE_LIMIT = 3
        const val OTHER_LIMIT = 8
        const val NOMINATIM = "https://nominatim.openstreetmap.org"
        const val VALHALLA = "https://valhalla1.openstreetmap.de"
        const val MIN_GAP_MS = 1_100L
        const val CONNECT_TIMEOUT_MS = 15_000
        const val READ_TIMEOUT_MS = 30_000

        /** Dùng chung cho mọi lần gọi Nominatim và Valhalla trong tiến trình, để hai máy chủ không bị gọi dồn. */
        val gate = Mutex()
        var lastRequestAt = 0L
    }
}
