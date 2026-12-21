package com.personalextension.navrelay

import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.personalextension.core.ui.AppTheme
import com.personalextension.core.ui.SectionCard
import com.personalextension.core.ui.StatusDot
import com.personalextension.core.ui.TabPage

/** Màn tiện ích Chỉ đường lên đồng hồ: quyền, bật/tắt, mốc báo, mũi tên, cảnh báo tốc độ, thử cho đồng hồ (NAV-UC01). */
class MainActivity : ComponentActivity() {

    /** Tăng mỗi lần quay lại màn để đọc lại quyền và chỉ dẫn gần nhất (người dùng vừa cấp quyền ở Cài đặt) */
    internal val tick = mutableIntStateOf(0)

    private val askNotify = registerForActivityResult(ActivityResultContracts.RequestPermission()) { tick.intValue++ }

    /** Bước 2 của quyền vị trí: Android 11+ mở trang cài đặt để chọn "Luôn cho phép" (NAV-UC01/BR-9). */
    private val askBackgroundLocation = registerForActivityResult(ActivityResultContracts.RequestPermission()) { tick.intValue++ }

    /** Bước 1: vị trí chính xác lúc đang dùng app; Android không cho xin "Luôn cho phép" cùng lúc. */
    private val askLocation = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        tick.intValue++
        if (SpeedWatch.hasLocation(this) && !SpeedWatch.hasBackgroundLocation(this)) requestBackgroundLocation()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AppTheme {
                Surface(Modifier.safeDrawingPadding(), color = MaterialTheme.colorScheme.background) { NavScreen(this) }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Vừa cho phép đọc thông báo mà chuyển chỉ dẫn đang bật: nối ngay, không chờ hệ thống
        if (NavSettings(this).relayOn && !NavListenerService.connected) NavListenerService.rebind(this)
        tick.intValue++
    }

    internal fun canNotify() = RelayNotify.canPost(this)

    internal fun mapsInstalled(): Boolean = try {
        packageManager.getPackageInfo(NavParser.MAPS_PACKAGE, 0)
        true
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }

    /** NAV-UC01/BR-1: bật mà chưa có quyền đọc thông báo thì dẫn tới trang cấp quyền */
    internal fun setRelayOn(on: Boolean) {
        NavSettings(this).relayOn = on
        if (on) {
            if (NavListenerService.hasAccess(this)) NavListenerService.rebind(this) else openListenerSettings()
        } else {
            NavListenerService.unbind(this)
        }
        tick.intValue++
    }

    internal fun toggleMark(mark: Int, on: Boolean) {
        val s = NavSettings(this)
        s.marks = if (on) s.marks + mark else s.marks - mark
        tick.intValue++
    }

    internal fun setArrowStyle(style: ArrowStyle) {
        NavSettings(this).arrowStyle = style
        tick.intValue++
    }

    internal fun setBarStyle(style: BarStyle) {
        NavSettings(this).barStyle = style
        tick.intValue++
    }

    /** NAV-UC01/BR-9: chọn ngưỡng mà chưa có quyền vị trí thì xin luôn */
    internal fun setSpeedLimit(limit: Int) {
        NavSettings(this).speedLimit = limit
        if (limit == SpeedRules.OFF) SpeedWatch.stop(this) else requestLocation()
        tick.intValue++
    }

    internal fun requestLocation() {
        when {
            !SpeedWatch.hasLocation(this) ->
                askLocation.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
            !SpeedWatch.hasBackgroundLocation(this) -> requestBackgroundLocation()
        }
    }

    private fun requestBackgroundLocation() {
        if (Build.VERSION.SDK_INT >= 29) askBackgroundLocation.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
    }

    /** Thử cảnh báo tốc độ: như Thử cho đồng hồ, chờ người dùng khoá máy rồi phát một cảnh báo mẫu. */
    internal fun sendSpeedTest() {
        if (!canNotify()) {
            requestNotify()
            return
        }
        val app = applicationContext
        val limit = NavSettings(this).speedLimit.takeIf { it != SpeedRules.OFF } ?: SpeedRules.LIMIT_OPTIONS[2]
        val handler = Handler(Looper.getMainLooper())
        handler.postDelayed({ RelayNotify.postSpeed(app, SpeedRules.content(limit + 5, limit)) }, TEST_FIRST_MS)
        Toast.makeText(this, "Về màn hình chính rồi khoá máy. Cảnh báo mẫu tới đồng hồ sau ${TEST_FIRST_MS / 1000} giây", Toast.LENGTH_LONG).show()
    }

    /** Android 11+ mở thẳng trang của dịch vụ này; máy cũ hơn mở danh sách app được đọc thông báo */
    internal fun openListenerSettings() {
        val component = ComponentName(this, NavListenerService::class.java).flattenToString()
        val intents = buildList {
            if (Build.VERSION.SDK_INT >= 30) {
                add(Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, component))
            }
            add(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
        for (intent in intents) {
            try {
                startActivity(intent)
                return
            } catch (_: Exception) {
            }
        }
        Toast.makeText(this, "Máy không mở được trang quyền đọc thông báo", Toast.LENGTH_LONG).show()
    }

    internal fun openAppSettings() {
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
    }

    internal fun openChannelSettings() {
        try {
            startActivity(RelayNotify.channelSettingsIntent(this))
        } catch (_: Exception) {
            openAppSettings()
        }
    }

    internal fun requestNotify() {
        if (Build.VERSION.SDK_INT >= 33) askNotify.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    /**
     * Thử cho đồng hồ (NAV-UC01/BR-5): chờ người dùng về màn hình chính và khoá máy (app đồng hồ thường chỉ chuyển khi
     * điện thoại khoá) rồi phát lần lượt các chỉ dẫn mẫu, mỗi mẫu một kiểu mũi tên và một kiểu thanh tiến độ, để người
     * dùng chọn kiểu đồng hồ hiện được. Hẹn giờ nằm trong tiến trình app: vuốt app khỏi đa nhiệm là mất.
     */
    internal fun sendWatchTest() {
        if (!canNotify()) {
            requestNotify()
            return
        }
        val app = applicationContext
        val handler = Handler(Looper.getMainLooper())
        val step = NavStep("Rẽ trái", "200 m", 200)
        TEST_STYLES.forEachIndexed { i, (arrow, bar) ->
            // Dòng dưới nói rõ kiểu của mẫu này để đối chiếu với cái đồng hồ hiện ra
            val content = NavParser.content(step, arrow, bar).copy(text = "Thử ${i + 1}/${TEST_STYLES.size}: mũi tên ${arrow.label}, thanh ${bar.label}")
            handler.postDelayed({ RelayNotify.post(app, content) }, TEST_FIRST_MS + i * TEST_GAP_MS)
        }
        handler.postDelayed({ RelayNotify.clear(app) }, TEST_FIRST_MS + TEST_STYLES.size * TEST_GAP_MS)
        val seconds = (TEST_FIRST_MS + (TEST_STYLES.size - 1) * TEST_GAP_MS) / 1000
        Toast.makeText(this, "Về màn hình chính rồi khoá máy. ${TEST_STYLES.size} chỉ dẫn mẫu tới đồng hồ trong khoảng $seconds giây; ghi lại mẫu nào hiện đúng", Toast.LENGTH_LONG).show()
    }

    private companion object {
        const val TEST_FIRST_MS = 8_000L
        const val TEST_GAP_MS = 6_000L

        /** Mỗi kiểu mũi tên và mỗi kiểu thanh xuất hiện ít nhất một lần */
        val TEST_STYLES = listOf(
            ArrowStyle.THIN to BarStyle.SQUARE,
            ArrowStyle.BOLD to BarStyle.DOT,
            ArrowStyle.THIN to BarStyle.BLOCK,
        )
    }
}

@Composable
private fun NavScreen(a: MainActivity) {
    // Đọc tick để vẽ lại khi quay về màn; mọi giá trị từ hệ thống tính ở đây, trước các khối nội dung
    a.tick.intValue
    val settings = NavSettings(a)
    val relayOn = settings.relayOn
    val access = NavListenerService.hasAccess(a)
    val connected = NavListenerService.connected
    val notify = a.canNotify()
    val maps = a.mapsInstalled()
    val marks = settings.marks
    val arrowStyle = settings.arrowStyle
    val barStyle = settings.barStyle
    val lastRaw = NavListenerService.lastRaw
    val speedLimit = settings.speedLimit
    val location = SpeedWatch.hasLocation(a)
    val backgroundLocation = SpeedWatch.hasBackgroundLocation(a)
    val gps = SpeedWatch.gpsOn(a)
    val speedRunning = SpeedWatch.running
    val lastKmh = SpeedWatch.lastKmh
    val lastSent = NavListenerService.lastSent
    val ok = Color(0xFF2E7D32)
    val off = MaterialTheme.colorScheme.outline

    TabPage("Chỉ đường lên đồng hồ") {
        Text(
            "Bắt đầu dẫn đường trong Google Maps như bình thường. Mỗi chỉ dẫn rẽ được gửi thành một thông báo ngắn (vd \"← 200 m ■■■■□ · Rẽ trái vào Đường Láng\"), app đồng hồ chuyển sang đồng hồ và đồng hồ rung khi sắp tới chỗ rẽ.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        SectionCard("Chuyển chỉ dẫn") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Chuyển chỉ dẫn lên đồng hồ")
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        StatusDot(if (relayOn && access && connected) ok else off)
                        Text(
                            when {
                                !relayOn -> "Đang tắt"
                                !access -> "Chưa cho phép đọc thông báo"
                                connected -> "Đang nghe Google Maps"
                                else -> "Đang bật, chưa nối: mở lại màn này"
                            },
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                Switch(checked = relayOn, onCheckedChange = { a.setRelayOn(it) })
            }
            if (!access) {
                Text(
                    "App chỉ đọc thông báo của Google Maps, bỏ qua mọi app khác. Nút cho phép bị mờ (app cài từ tệp APK): Cài đặt app → ⋮ → Cho phép cài đặt bị hạn chế, rồi thử lại.",
                    style = MaterialTheme.typography.bodySmall,
                )
                Button(onClick = { a.openListenerSettings() }) { Text("Cho phép đọc thông báo") }
                OutlinedButton(onClick = { a.openAppSettings() }) { Text("Mở cài đặt app") }
            }
            if (!notify) {
                Text("Chưa cho phép thông báo nên không gửi được chỉ dẫn.", style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = { a.requestNotify() }) { Text("Cho phép thông báo") }
            }
            if (!maps) Text("Máy chưa cài Google Maps.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }

        SectionCard("Khi nào báo") {
            Text("Luôn báo khi có chỉ dẫn mới. Báo thêm khi còn cách chỗ rẽ:", style = MaterialTheme.typography.bodyMedium)
            for (mark in RelayRules.MARK_OPTIONS) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = mark in marks, onCheckedChange = { a.toggleMark(mark, it) })
                    Text(if (mark >= 1000) "${mark / 1000} km" else "$mark m")
                }
            }
        }

        SectionCard("Hiển thị trên đồng hồ") {
            Text("Chọn kiểu mà đồng hồ hiện đúng (bấm Thử cho đồng hồ để xem); ký tự hiện thành ô trống hay dấu hỏi thì đổi kiểu khác.", style = MaterialTheme.typography.bodySmall)
            Text("Mũi tên", style = MaterialTheme.typography.titleSmall)
            for (style in ArrowStyle.values()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = style == arrowStyle, onClick = { a.setArrowStyle(style) })
                    Text(style.label)
                }
            }
            Text("Thanh tiến độ tới chỗ rẽ (mỗi ô 200 m, đầy là sắp rẽ)", style = MaterialTheme.typography.titleSmall)
            for (style in BarStyle.values()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = style == barStyle, onClick = { a.setBarStyle(style) })
                    Text(if (style == BarStyle.OFF) style.label else style.full.repeat(3) + style.empty.repeat(2))
                }
            }
        }

        SectionCard("Cảnh báo quá tốc độ") {
            Text(
                "Khi Google Maps đang dẫn đường, app đọc tốc độ GPS; đi nhanh hơn ngưỡng khoảng 3 giây thì đồng hồ rung \"Quá tốc độ: 62 km/h\", còn quá tốc độ thì nhắc lại mỗi phút. Vị trí chỉ dùng trên máy, không lưu, không gửi đi.",
                style = MaterialTheme.typography.bodySmall,
            )
            for (limit in listOf(SpeedRules.OFF) + SpeedRules.LIMIT_OPTIONS) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = limit == speedLimit, onClick = { a.setSpeedLimit(limit) })
                    Text(if (limit == SpeedRules.OFF) "Tắt" else "$limit km/h")
                }
            }
            if (speedLimit != SpeedRules.OFF) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StatusDot(if (location && backgroundLocation && gps) ok else off)
                    Text(
                        when {
                            !location -> "Chưa cho phép vị trí"
                            !backgroundLocation -> "Cần vị trí \"Luôn cho phép\" (lúc lái app không mở)"
                            !gps -> "Vị trí của máy đang tắt"
                            speedRunning -> "Đang đọc GPS" + (lastKmh?.let { ": $it km/h" } ?: "")
                            else -> "Sẵn sàng, chạy khi Google Maps dẫn đường"
                        },
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (!location || !backgroundLocation) {
                    Button(onClick = { a.requestLocation() }) { Text("Cho phép vị trí") }
                    OutlinedButton(onClick = { a.openAppSettings() }) { Text("Mở cài đặt app") }
                }
                OutlinedButton(onClick = { a.sendSpeedTest() }, Modifier.fillMaxWidth()) { Text("Thử cảnh báo tốc độ") }
            }
        }

        SectionCard("Thử cho đồng hồ") {
            Text(
                "Bấm thử, về màn hình chính rồi khoá máy (đừng vuốt app khỏi đa nhiệm): ba chỉ dẫn mẫu với các kiểu mũi tên, thanh tiến độ khác nhau tới đồng hồ. Không thấy gì thì kiểm Huawei Health → Thông báo → bật Personal Extension; vẫn không tới thì bật tiếng cho kênh Chỉ dẫn rẽ.",
                style = MaterialTheme.typography.bodySmall,
            )
            Button(onClick = { a.sendWatchTest() }, Modifier.fillMaxWidth()) { Text("Thử cho đồng hồ") }
            OutlinedButton(onClick = { a.openChannelSettings() }, Modifier.fillMaxWidth()) { Text("Cài đặt kênh Chỉ dẫn rẽ") }
        }

        SectionCard("Chỉ dẫn gần nhất") {
            if (lastRaw == null) {
                Text("Chưa có. Bắt đầu dẫn đường trong Google Maps rồi quay lại đây xem.", style = MaterialTheme.typography.bodySmall)
            } else {
                // Câu dài: mỗi dòng một khối chữ thay cho nhãn bên trái, giá trị bên phải
                Text("Google Maps: $lastRaw", style = MaterialTheme.typography.bodySmall)
                Text("Đã gửi: " + (lastSent?.let { listOfNotNull(it.title, it.text).joinToString(" · ") } ?: "chưa"), style = MaterialTheme.typography.bodySmall)
            }
        }

        SectionCard("Lưu ý") {
            Text(
                "App đồng hồ thường chỉ chuyển thông báo khi điện thoại khoá màn hình. Google Maps phải được phép thông báo. Trên ColorOS nên cho Personal Extension chạy nền để không lỡ chỉ dẫn.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}
