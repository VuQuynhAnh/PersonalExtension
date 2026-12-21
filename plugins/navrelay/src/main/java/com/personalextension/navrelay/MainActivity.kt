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

/** Màn tiện ích Chỉ đường lên đồng hồ: quyền, bật/tắt, mốc báo, mũi tên, thử cho đồng hồ (NAV-UC01). */
class MainActivity : ComponentActivity() {

    /** Tăng mỗi lần quay lại màn để đọc lại quyền và chỉ dẫn gần nhất (người dùng vừa cấp quyền ở Cài đặt) */
    internal val tick = mutableIntStateOf(0)

    private val askNotify = registerForActivityResult(ActivityResultContracts.RequestPermission()) { tick.intValue++ }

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

    internal fun setArrows(on: Boolean) {
        NavSettings(this).arrows = on
        tick.intValue++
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
     * điện thoại khoá) rồi phát hai chỉ dẫn mẫu, có và không có mũi tên, để biết đồng hồ hiện được mũi tên không.
     * Hẹn giờ nằm trong tiến trình app: vuốt app khỏi đa nhiệm là mất.
     */
    internal fun sendWatchTest() {
        if (!canNotify()) {
            requestNotify()
            return
        }
        val app = applicationContext
        val handler = Handler(Looper.getMainLooper())
        handler.postDelayed({ RelayNotify.post(app, RelayContent("← 200 m", "Thử 1/2: có mũi tên. Thấy ô vuông thì tắt Mũi tên")) }, TEST_FIRST_MS)
        handler.postDelayed({ RelayNotify.post(app, RelayContent("200 m", "Thử 2/2: không mũi tên")) }, TEST_FIRST_MS + TEST_GAP_MS)
        handler.postDelayed({ RelayNotify.clear(app) }, TEST_FIRST_MS + 2 * TEST_GAP_MS)
        Toast.makeText(this, "Về màn hình chính rồi khoá máy. Hai chỉ dẫn mẫu tới đồng hồ trong khoảng ${(TEST_FIRST_MS + TEST_GAP_MS) / 1000} giây", Toast.LENGTH_LONG).show()
    }

    private companion object {
        const val TEST_FIRST_MS = 8_000L
        const val TEST_GAP_MS = 6_000L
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
    val arrows = settings.arrows
    val lastRaw = NavListenerService.lastRaw
    val lastSent = NavListenerService.lastSent
    val ok = Color(0xFF2E7D32)
    val off = MaterialTheme.colorScheme.outline

    TabPage("Chỉ đường lên đồng hồ") {
        Text(
            "Bắt đầu dẫn đường trong Google Maps như bình thường. Mỗi chỉ dẫn rẽ được gửi thành một thông báo ngắn (vd \"← 200 m · Rẽ trái vào Đường Láng\"), app đồng hồ chuyển sang đồng hồ và đồng hồ rung khi sắp tới chỗ rẽ.",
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
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Mũi tên đầu dòng")
                    Text("Tắt nếu đồng hồ hiện mũi tên thành ô vuông", style = MaterialTheme.typography.bodySmall)
                }
                Switch(checked = arrows, onCheckedChange = { a.setArrows(it) })
            }
        }

        SectionCard("Thử cho đồng hồ") {
            Text(
                "Bấm thử, về màn hình chính rồi khoá máy (đừng vuốt app khỏi đa nhiệm): hai chỉ dẫn mẫu tới đồng hồ. Không thấy gì thì kiểm Huawei Health → Thông báo → bật Personal Extension; vẫn không tới thì bật tiếng cho kênh Chỉ dẫn rẽ.",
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
