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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.personalextension.core.ui.AppTheme
import com.personalextension.core.ui.InfoRow
import com.personalextension.core.ui.SectionCard
import com.personalextension.core.ui.TabPage
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

/** Điểm đi hay điểm đến của chuyến. */
internal enum class Endpoint { FROM, TO }

/**
 * Màn tiện ích Chặng đổi pin (SWP-UC01): nhập chuyến, lập chặng, xem chuyến gần nhất. Trạng thái màn nằm trong
 * activity; xoay màn hình không dựng lại activity (manifest) nên chữ đang gõ và việc đang tìm không mất.
 */
class MainActivity : ComponentActivity() {

    private lateinit var settings: SwapSettings
    private lateinit var client: OsmClient

    internal var from by mutableStateOf<Place?>(null)
    internal var to by mutableStateOf<Place?>(null)
    internal var fromQuery by mutableStateOf("")
    internal var toQuery by mutableStateOf("")
    internal var fromResults by mutableStateOf<List<Place>>(emptyList())
    internal var toResults by mutableStateOf<List<Place>>(emptyList())
    internal var batteryText by mutableStateOf(SwapPlanner.BATTERY_DEFAULT.toString())
    internal var rangeText by mutableStateOf("")
    internal var swapAtText by mutableStateOf("")

    /** Việc đang chạy (câu hiện cho người dùng); khác `null` thì các nút tìm bị khoá (SWP-UC01/BR-7). */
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

    internal fun place(e: Endpoint) = if (e == Endpoint.FROM) from else to
    internal fun query(e: Endpoint) = if (e == Endpoint.FROM) fromQuery else toQuery
    internal fun results(e: Endpoint) = if (e == Endpoint.FROM) fromResults else toResults

    internal fun setQuery(e: Endpoint, text: String) {
        if (e == Endpoint.FROM) fromQuery = text else toQuery = text
    }

    private fun setResults(e: Endpoint, list: List<Place>) {
        if (e == Endpoint.FROM) fromResults = list else toResults = list
    }

    private fun setPlace(e: Endpoint, p: Place?) {
        if (e == Endpoint.FROM) from = p else to = p
    }

    /** Chọn một nơi: bỏ chữ đang gõ và danh sách kết quả của ô đó. */
    internal fun pick(e: Endpoint, p: Place) {
        setPlace(e, p)
        setQuery(e, "")
        setResults(e, emptyList())
        message = null
    }

    internal fun clearPlace(e: Endpoint) = setPlace(e, null)

    /** SWP-UC01/BR-1: ô là toạ độ thì nhận luôn, không thì tìm theo tên trong Việt Nam (SC4). */
    internal fun search(e: Endpoint) {
        val text = query(e).trim()
        if (text.isEmpty() || busy != null) return
        OsmJson.parseCoordinate(text)?.let {
            pick(e, Place(OsmJson.coordinateLabel(it), it))
            return
        }
        message = null
        busy = "Đang tìm \"$text\"…"
        lifecycleScope.launch {
            try {
                val found = client.search(text)
                setResults(e, found)
                if (found.isEmpty()) message = "Không tìm thấy \"$text\" ở Việt Nam. Thử tên phường, xã hay thành phố."
            } catch (ex: OsmException) {
                message = errorText(ex)
            } finally {
                busy = null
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
            FIELD_BATTERY -> batteryText = digits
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
        val battery = batteryText.toIntOrNull()
        val range = rangeText.toIntOrNull()
        val swapAt = swapAtText.toIntOrNull()
        if (SwapPlanner.batteryError(battery) != null || SwapPlanner.rangeError(range) != null ||
            SwapPlanner.swapAtError(swapAt) != null
        ) return null
        return SwapParams(battery!!, range!!, swapAt!!)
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
        const val FIELD_BATTERY = 0
        const val FIELD_RANGE = 1
        const val FIELD_SWAP_AT = 2

        /** Gói Android của app VinFast E-Scooter (theo Google Play). */
        const val ESCOOTER_PACKAGE = "vn.vinfast.ecosystem"
    }
}

@Composable
private fun SwapScreen(a: MainActivity) {
    val busy = a.busy
    TabPage("Chặng đổi pin") {
        Text(
            "Biết trước khoảng nào trên đường phải đổi pin, rồi xem tủ còn pin quanh đó trong app VinFast E-Scooter.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SectionCard("Chuyến đi") {
            PlaceInput(a, Endpoint.FROM, "Điểm đi", busy == null)
            HorizontalDivider()
            PlaceInput(a, Endpoint.TO, "Điểm đến", busy == null)
        }
        SectionCard("Pin") {
            NumberField("Pin hiện tại (%)", a.batteryText, SwapPlanner.batteryError(a.batteryText.toIntOrNull())) {
                a.setParam(MainActivity.FIELD_BATTERY, it)
            }
            NumberField("Tầm đi khi pin đầy (km)", a.rangeText, SwapPlanner.rangeError(a.rangeText.toIntOrNull())) {
                a.setParam(MainActivity.FIELD_RANGE, it)
            }
            NumberField("Đổi khi còn (%)", a.swapAtText, SwapPlanner.swapAtError(a.swapAtText.toIntOrNull())) {
                a.setParam(MainActivity.FIELD_SWAP_AT, it)
            }
        }
        Button(onClick = { a.plan() }, enabled = a.canPlan(), modifier = Modifier.fillMaxWidth()) { Text("Lập chặng") }
        if (busy != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                Text(busy)
            }
        }
        a.message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        a.trip?.let { TripCard(a, it) }
        Text(
            "Dữ liệu bản đồ © OpenStreetMap. Tìm đường xe máy bằng Valhalla trên máy chủ của FOSSGIS.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TextButton(onClick = { a.openFixTheMap() }) { Text("Báo lỗi bản đồ") }
    }
}

@Composable
private fun PlaceInput(a: MainActivity, e: Endpoint, label: String, enabled: Boolean) {
    Text(label, style = MaterialTheme.typography.labelLarge)
    val place = a.place(e)
    if (place != null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(place.label, Modifier.weight(1f), fontWeight = FontWeight.Medium)
            TextButton(onClick = { a.clearPlace(e) }) { Text("Đổi") }
        }
        return
    }
    OutlinedTextField(
        value = a.query(e),
        onValueChange = { a.setQuery(e, it) },
        modifier = Modifier.fillMaxWidth(),
        placeholder = { Text("Tên nơi, địa chỉ hoặc vĩ độ, kinh độ") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { a.search(e) }),
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { a.search(e) }, enabled = enabled && a.query(e).isNotBlank()) { Text("Tìm") }
        if (e == Endpoint.FROM) {
            OutlinedButton(onClick = { a.useCurrentLocation() }, enabled = enabled) { Text("Vị trí hiện tại") }
        }
    }
    for (p in a.results(e)) {
        Text(
            p.label,
            Modifier.fillMaxWidth().clickable { a.pick(e, p) }.padding(vertical = 10.dp),
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

@Composable
private fun NumberField(label: String, value: String, error: String?, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(label) },
        singleLine = true,
        isError = error != null,
        supportingText = if (error != null) {
            { Text(error) }
        } else {
            null
        },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
    )
}

@Composable
private fun TripCard(a: MainActivity, trip: Trip) {
    SectionCard("Chuyến gần nhất") {
        Text("${trip.from.label} → ${trip.to.label}", fontWeight = FontWeight.Medium)
        InfoRow("Quãng đường", "${trip.totalKm.roundToInt()} km")
        InfoRow(
            "Pin lúc đi · tầm đi · đổi khi còn",
            "${trip.params.batteryPercent} % · ${trip.params.fullRangeKm} km · ${trip.params.swapAtPercent} %",
        )
        if (trip.stops.isEmpty()) {
            Text("Không cần đổi pin", style = MaterialTheme.typography.titleMedium)
        } else {
            InfoRow("Số lần đổi", trip.stops.size.toString())
        }
        for (s in trip.stops) {
            HorizontalDivider()
            val km = SwapPlanner.kmText(s.stop.km)
            val title = if (s.stop.km <= 0.0) "Lần ${s.stop.index}: đổi ngay gần điểm đi" else "Lần ${s.stop.index}: đổi trước km $km"
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            if (s.stop.km > 0.0) Text("Tìm tủ từ km ${SwapPlanner.kmText(s.stop.searchFromKm)} tới km $km")
            Text(s.placeName ?: OsmJson.coordinateLabel(s.point), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { a.openMap(s) }) { Text("Bản đồ") }
                OutlinedButton(onClick = { a.openEScooter() }) { Text("E-Scooter") }
            }
        }
        HorizontalDivider()
        InfoRow("Pin ước còn khi tới nơi", "${trip.arrivePercent} %")
        Text(
            "Số km chỉ ước theo quãng đường: chở nặng, lên dốc thì tầm đi ngắn hơn. Khi sắp tới, mở E-Scooter xem tủ nào còn pin.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
