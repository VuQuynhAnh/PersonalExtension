package com.personalextension.swapplan

import android.content.Context
import android.content.Intent
import com.personalextension.core.Plugin
import com.personalextension.swapplan.nav.NavListenerService
import com.personalextension.swapplan.nav.NavSettings

/**
 * Tiện ích Chặng đổi pin: đi xa bằng xe máy điện thì biết trước khoảng nào trên đường phải đổi pin (SWP-UC01), rồi
 * dẫn đường bằng Google Maps với chỉ dẫn rẽ hiện trên đồng hồ (NAV-UC01).
 */
object SwapPlanPlugin : Plugin {
    const val ID = "swapplan"

    override val id = ID
    override val title = "Chặng đổi pin"
    override val description = "Đi xa bằng xe máy điện: biết trước khoảng nào trên đường phải đổi pin, rồi dẫn đường bằng Google Maps với chỉ dẫn rẽ và cảnh báo tốc độ trên đồng hồ."
    override val icon = R.drawable.swapplan_ic_launcher_fg
    override val iconColor = 0xFF2E7D32

    // Việc nền duy nhất là đọc thông báo dẫn đường của Google Maps (SWP-UC01/BR-8, NAV-UC01/BR-7)
    override val components = listOf(NavListenerService::class.java.name)

    override fun launchIntent(context: Context) = Intent(context, MainActivity::class.java)

    /** Bật lại tiện ích: nghe lại Google Maps nếu chuyển chỉ dẫn đang bật (NAV-UC01/BR-7) */
    override fun onEnable(context: Context) {
        if (NavSettings(context).relayOn) NavListenerService.rebind(context)
    }

    /** Tắt tiện ích: thôi nghe, gỡ chỉ dẫn đang hiện; chuyến gần nhất và lựa chọn bên trong giữ nguyên */
    override fun onDisable(context: Context) {
        NavListenerService.unbind(context)
    }
}
