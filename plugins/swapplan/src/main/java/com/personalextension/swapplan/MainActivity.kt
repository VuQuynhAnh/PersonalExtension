package com.personalextension.swapplan

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.lifecycleScope
import com.personalextension.core.ui.AppTheme
import com.personalextension.swapplan.nav.NavListenerService
import com.personalextension.swapplan.nav.NavParser
import com.personalextension.swapplan.nav.NavSettings
import com.personalextension.swapplan.nav.NavTab
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

/** Điểm đi hay điểm đến của chuyến. */
internal enum class Endpoint { FROM, TO }

/**
 * Màn tiện ích Chặng đổi pin, hai tab: Lập chặng (SWP-UC01: nhập chuyến, lập chặng, xem chuyến gần nhất, dẫn đường)
 * và Chỉ đường lên đồng hồ (NAV-UC01). Trạng thái màn nằm trong activity; xoay màn hình không dựng lại activity
 * (manifest) nên chữ đang gõ và việc đang tìm không mất.
 */
class MainActivity : ComponentActivity() {

    private lateinit var settings: SwapSettings
    private lateinit var client: OsmClient

    /** Tab Chỉ đường; tạo cùng activity vì nó đăng ký xin quyền. */
    internal val nav = NavTab(this)
    internal var tab by mutableIntStateOf(TAB_PLAN)

    internal var from by mutableStateOf<Place?>(null)
    internal var to by mutableStateOf<Place?>(null)
    internal var fromQuery by mutableStateOf("")
    internal var toQuery by mutableStateOf("")
    internal var fromResults by mutableStateOf<List<Place>>(emptyList())
    internal var toResults by mutableStateOf<List<Place>>(emptyList())
    internal var battery by mutableIntStateOf(SwapPlanner.BATTERY_DEFAULT)
    internal var rangeText by mutableStateOf("")
    internal var swapAtText by mutableStateOf("")

    /** Đang mở ô sửa tầm đi và ngưỡng đổi; bình thường chỉ hiện một dòng tóm tắt (SWP-UC01/BR-2). */
    internal var editingParams by mutableStateOf(false)

    /** Tăng mỗi lần lập chặng xong, để màn hình cuộn tới lộ trình. */
    internal var planCount by mutableIntStateOf(0)

    /** Ô đang tự tìm nơi (vòng xoay nhỏ trong ô, không khoá cả màn). */
    internal var searching by mutableStateOf<Set<Endpoint>>(emptySet())

    /** Lượt tìm đang hẹn hoặc đang chạy của từng ô; gõ tiếp thì huỷ lượt cũ để kết quả cũ không đè kết quả mới. */
    private val searchJobs = mutableMapOf<Endpoint, Job>()

    /** Lập chặng hay lấy vị trí đang chạy (câu hiện cho người dùng); khác `null` thì ô nhập và các nút bị khoá (SWP-UC01/BR-7). */
    internal var busy by mutableStateOf<String?>(null)
    internal var message by mutableStateOf<String?>(null)
    internal var trip by mutableStateOf<Trip?>(null)

    private val askLocation = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (CurrentLocation.hasPermission(this)) {
            useCurrentLocation()
        } else {
            message = "Cần quyền vị trí để lấy điểm đi. Bạn vẫn gõ được tên nơi."
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = SwapSettings(this)
        val version = try {
            packageManager.getPackageInfo(packageName, 0).versionName
        } catch (_: Exception) {
            null
        }
        // Máy chủ OpenStreetMap yêu cầu tên app hợp lệ; không kèm thông tin cá nhân (SWP-UC01/BR-7)
        client = OsmClient("PersonalExtension-Android/${version ?: "0"}")
        rangeText = settings.fullRangeKm.toString()
        swapAtText = settings.swapAtPercent.toString()
        trip = settings.lastTrip
        enableEdgeToEdge()
        setContent {
            AppTheme {
                Surface(Modifier.safeDrawingPadding(), color = MaterialTheme.colorScheme.background) { SwapScreen(this) }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        nav.onResume()
    }

    internal fun place(e: Endpoint) = if (e == Endpoint.FROM) from else to
    internal fun query(e: Endpoint) = if (e == Endpoint.FROM) fromQuery else toQuery
    internal fun results(e: Endpoint) = if (e == Endpoint.FROM) fromResults else toResults

    /** SWP-UC01/BR-1: ghi chữ đang gõ và hẹn tự tìm khi người dùng ngừng gõ [AUTO_SEARCH_DELAY_MS] (SC9). */
    internal fun setQuery(e: Endpoint, text: String) {
        if (e == Endpoint.FROM) fromQuery = text else toQuery = text
        cancelSearch(e)
        val auto = OsmJson.autoSearchText(text)
        if (auto == null) {
            setResults(e, emptyList())
            return
        }
        searchJobs[e] = lifecycleScope.launch {
            delay(AUTO_SEARCH_DELAY_MS)
            runSearch(e, auto)
        }
    }

    private fun cancelSearch(e: Endpoint) {
        searchJobs.remove(e)?.cancel()
        searching = searching - e
    }

    private fun setResults(e: Endpoint, list: List<Place>) {
        if (e == Endpoint.FROM) fromResults = list else toResults = list
    }

    private fun setPlace(e: Endpoint, p: Place?) {
        if (e == Endpoint.FROM) from = p else to = p
    }

    /** Chọn một nơi: bỏ chữ đang gõ và danh sách kết quả của ô đó. */
    internal fun pick(e: Endpoint, p: Place) {
        cancelSearch(e)
        setPlace(e, p)
        setQuery(e, "")
        setResults(e, emptyList())
        message = null
    }

    internal fun clearPlace(e: Endpoint) = setPlace(e, null)

    /** SWP-UC01/BR-1: nút ⇅ đảo điểm đi và điểm đến (cả chữ đang gõ, kết quả tìm), cho chuyến về (SC8). */
    internal fun swapEndpoints() {
        // Lượt tìm đang chạy thuộc về ô cũ: huỷ để kết quả không rơi vào ô đã đảo
        cancelSearch(Endpoint.FROM)
        cancelSearch(Endpoint.TO)
        val p = from
        from = to
        to = p
        val q = fromQuery
        fromQuery = toQuery
        toQuery = q
        val r = fromResults
        fromResults = toResults
        toResults = r
    }

    /** SWP-UC01/BR-1: bấm Tìm: ô là toạ độ thì nhận luôn, không thì tìm ngay theo tên trong Việt Nam (SC4). */
    internal fun search(e: Endpoint) {
        val text = query(e).trim()
        if (text.isEmpty() || busy != null) return
        cancelSearch(e)
        OsmJson.parseCoordinate(text)?.let {
            pick(e, Place(OsmJson.coordinateLabel(it), it))
            return
        }
        searchJobs[e] = lifecycleScope.launch { runSearch(e, text) }
    }

    private suspend fun runSearch(e: Endpoint, text: String) {
        val me = currentCoroutineContext()[Job]
        message = null
        searching = searching + e
        try {
            val found = client.search(text)
            setResults(e, found)
            if (found.isEmpty()) message = "Không tìm thấy \"$text\" ở Việt Nam. Thử tên phường, xã hay thành phố."
        } catch (ex: OsmException) {
            message = errorText(ex)
        } finally {
            // Lượt đã bị huỷ có thể kết thúc sau khi lượt mới bắt đầu: chỉ lượt hiện hành được tắt vòng xoay
            if (searchJobs[e] === me) {
                searchJobs.remove(e)
                searching = searching - e
            }
        }
    }

    /** SWP-UC01/BR-1: điểm đi là vị trí hiện tại; chưa có quyền thì xin (chỉ lúc đang dùng app). */
    internal fun useCurrentLocation() {
        if (busy != null) return
        if (!CurrentLocation.hasPermission(this)) {
            askLocation.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
            return
        }
        if (!CurrentLocation.isEnabled(this)) {
            message = "Vị trí của máy đang tắt. Bật vị trí hoặc gõ tên nơi."
            return
        }
        message = null
        busy = "Đang lấy vị trí hiện tại…"
        lifecycleScope.launch {
            try {
                val p = CurrentLocation.read(this@MainActivity)
                if (p == null) {
                    message = "Chưa lấy được vị trí. Ra chỗ thoáng rồi thử lại, hoặc gõ tên nơi."
                } else {
                    pick(Endpoint.FROM, Place("Vị trí hiện tại (${OsmJson.coordinateLabel(p)})", p))
                }
            } finally {
                busy = null
            }
        }
    }

    /** Ghi thông số hợp lệ ngay khi gõ: tầm đi và ngưỡng đổi được nhớ cho lần sau (SWP-UC01/BR-2). */
    internal fun setParam(field: Int, text: String) {
        val digits = text.filter { it.isDigit() }.take(3)
        val value = digits.toIntOrNull()
        when (field) {
            FIELD_RANGE -> {
                rangeText = digits
                if (value != null && SwapPlanner.rangeError(value) == null) settings.fullRangeKm = value
            }
            FIELD_SWAP_AT -> {
                swapAtText = digits
                if (value != null && SwapPlanner.swapAtError(value) == null) settings.swapAtPercent = value
            }
        }
    }

    /** Thông số hiện tại, `null` khi có ô sai (nút Lập chặng mờ, SC6). */
    internal fun params(): SwapParams? {
        val range = rangeText.toIntOrNull()
        val swapAt = swapAtText.toIntOrNull()
        if (SwapPlanner.batteryError(battery) != null || SwapPlanner.rangeError(range) != null ||
            SwapPlanner.swapAtError(swapAt) != null
        ) return null
        return SwapParams(battery, range!!, swapAt!!)
    }

    internal fun canPlan() = from != null && to != null && params() != null && busy == null

    /**
     * Lập chặng (SWP-UC01/BR-3 … BR-6): tìm đường xe máy, chia chặng, tra tên nơi gần từng điểm đổi, lưu làm chuyến
     * gần nhất. Lỗi thì báo, giữ nguyên ô đã nhập và chuyến cũ (SC5).
     */
    internal fun plan() {
        val start = from ?: return
        val end = to ?: return
        val p = params() ?: return
        if (busy != null) return
        message = null
        busy = "Đang tìm đường xe máy…"
        lifecycleScope.launch {
            try {
                when (val r = client.route(start.point, end.point)) {
                    is RouteResponse.NoRoute -> message = noRouteText(r.code)
                    is RouteResponse.Found -> {
                        val line = RouteLine(r.points)
                        val plan = SwapPlanner.plan(line.lengthKm, p)
                        val stops = plan.stops.map { s ->
                            busy = "Đang tra tên nơi đổi pin (${s.index}/${plan.stops.size})…"
                            val point = line.pointAt(s.km)
                            TripStop(s, point, client.placeName(point))
                        }
                        val t = Trip(start, end, p, plan.totalKm, stops, plan.arrivePercent)
                        settings.lastTrip = t
                        trip = t
                        planCount++
                    }
                }
            } catch (ex: OsmException) {
                message = errorText(ex)
            } finally {
                busy = null
            }
        }
    }

    /** SWP-UC01/BR-5: mở điểm đổi pin trong app bản đồ của máy, có nhãn để nhận ra. */
    internal fun openMap(stop: TripStop) {
        val coords = String.format(Locale.US, "%.6f,%.6f", stop.point.lat, stop.point.lon)
        val label = Uri.encode("Đổi pin lần ${stop.stop.index}")
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:$coords?q=$coords($label)")))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, "Máy không có app bản đồ", Toast.LENGTH_LONG).show()
        }
    }

    /**
     * SWP-UC01/BR-5: dẫn đường tới một điểm bằng Google Maps, kiểu xe hai bánh. Chỉ dẫn rẽ lên đồng hồ nhờ phần Chỉ
     * đường (NAV-UC01); phần đó chưa sẵn sàng thì nhắc mở tab Chỉ đường.
     */
    internal fun navigate(point: LatLng) {
        val coords = String.format(Locale.US, "%.6f,%.6f", point.lat, point.lon)
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=$coords&mode=l")).setPackage(NavParser.MAPS_PACKAGE)
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, "Máy chưa cài Google Maps", Toast.LENGTH_LONG).show()
            return
        }
        if (!NavSettings(this).relayOn || !NavListenerService.hasAccess(this)) {
            Toast.makeText(this, "Chỉ dẫn chưa lên đồng hồ: bật ở tab Chỉ đường", Toast.LENGTH_LONG).show()
        }
    }

    /** SWP-UC01/BR-5: mở VinFast E-Scooter để xem tủ còn pin (SC7: chưa cài thì báo). */
    internal fun openEScooter() {
        val intent = packageManager.getLaunchIntentForPackage(ESCOOTER_PACKAGE)
        if (intent == null) {
            Toast.makeText(this, "Chưa cài VinFast E-Scooter", Toast.LENGTH_LONG).show()
            return
        }
        startActivity(intent)
    }

    internal fun openFixTheMap() {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.openstreetmap.org/fixthemap")))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, "Máy không có trình duyệt", Toast.LENGTH_LONG).show()
        }
    }

    private fun errorText(e: OsmException) = when (e.kind) {
        OsmException.Kind.NETWORK -> "Không kết nối được máy chủ bản đồ. Kiểm tra mạng rồi thử lại."
        OsmException.Kind.SERVER -> "Máy chủ bản đồ đang bận hoặc lỗi. Thử lại sau ít phút."
    }

    private fun noRouteText(code: Int) =
        if (code == OsmJson.CODE_TOO_FAR) {
            "Quãng đường quá dài cho máy chủ tìm đường. Chia chuyến thành hai đoạn."
        } else {
            "Không tìm được đường xe máy giữa hai điểm này."
        }

    internal companion object {
        const val FIELD_RANGE = 1
        const val FIELD_SWAP_AT = 2

        const val TAB_PLAN = 0
        const val TAB_NAV = 1

        /** Ngừng gõ chừng này thì tự tìm (SWP-UC01/BR-1). */
        const val AUTO_SEARCH_DELAY_MS = 1_000L

        /** Gói Android của app VinFast E-Scooter (theo Google Play). */
        const val ESCOOTER_PACKAGE = "vn.vinfast.ecosystem"
    }
}

