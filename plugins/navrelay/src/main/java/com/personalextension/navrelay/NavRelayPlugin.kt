package com.personalextension.navrelay

import android.content.Context
import android.content.Intent
import com.personalextension.core.Plugin

/** Tiện ích Chỉ đường lên đồng hồ: chỉ dẫn rẽ của Google Maps hiện trên đồng hồ qua app đồng hồ (Huawei Health…). */
object NavRelayPlugin : Plugin {
    const val ID = "navrelay"

    override val id = ID
    override val title = "Chỉ đường lên đồng hồ"
    override val description = "Đang dẫn đường bằng Google Maps thì chỉ dẫn rẽ hiện trên đồng hồ (Huawei Band…) và đồng hồ rung khi sắp tới chỗ rẽ."
    override val icon = R.drawable.navrelay_ic_launcher_fg
    override val iconColor = 0xFF3949AB

    override val components = listOf(NavListenerService::class.java.name)

    override fun launchIntent(context: Context) = Intent(context, MainActivity::class.java)

    /** Bật lại tiện ích: nghe lại Google Maps nếu chuyển chỉ dẫn đang bật (NAV-UC01/BR-7) */
    override fun onEnable(context: Context) {
        if (NavSettings(context).relayOn) NavListenerService.rebind(context)
    }

    /** Tắt tiện ích: thôi nghe, gỡ chỉ dẫn đang hiện; lựa chọn bên trong giữ nguyên */
    override fun onDisable(context: Context) {
        NavListenerService.unbind(context)
    }
}
