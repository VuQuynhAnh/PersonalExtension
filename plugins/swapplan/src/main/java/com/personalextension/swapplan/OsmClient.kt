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
 * Gọi Nominatim (tìm nơi, tra tên nơi) và Valhalla của FOSSGIS (tìm đường xe máy) (SWP-UC01/BR-1, BR-3, BR-5).
 * Đây là máy chủ miễn phí dùng chung: các truy vấn cách nhau ít nhất 1 giây, gửi kèm tên app, không gửi thông tin cá
 * nhân (SWP-UC01/BR-7).
 */
class OsmClient(private val userAgent: String) {

    suspend fun search(query: String): List<Place> =
        call("$NOMINATIM/search?format=jsonv2&countrycodes=vn&limit=5&accept-language=vi&q=" + encode(query), OsmJson::parseSearch)

    /** Tên nơi gần một điểm; lỗi mạng hay máy chủ thì `null` (vẫn hiện toạ độ, không làm hỏng cả chuyến). */
    suspend fun placeName(point: LatLng): String? = try {
        call("$NOMINATIM/reverse?format=jsonv2&zoom=14&accept-language=vi&lat=${point.lat}&lon=${point.lon}", OsmJson::parsePlaceName)
    } catch (_: OsmException) {
        null
    }

    suspend fun route(from: LatLng, to: LatLng): RouteResponse =
        call("$VALHALLA/route?json=" + encode(OsmJson.routeRequest(from, to)), OsmJson::parseRoute)

    /** Gọi rồi đọc kết quả; máy chủ trả thứ không phải JSON mong đợi (trang lỗi, bảo trì) là lỗi máy chủ. */
    private suspend fun <T> call(url: String, parse: (String) -> T): T {
        val body = get(url)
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
        const val NOMINATIM = "https://nominatim.openstreetmap.org"
        const val VALHALLA = "https://valhalla1.openstreetmap.de"
        const val MIN_GAP_MS = 1_100L
        const val CONNECT_TIMEOUT_MS = 15_000
        const val READ_TIMEOUT_MS = 30_000

        /** Dùng chung cho mọi lần gọi trong tiến trình, để cả hai máy chủ không bị gọi dồn. */
        val gate = Mutex()
        var lastRequestAt = 0L
    }
}
