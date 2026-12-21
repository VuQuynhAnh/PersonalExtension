package com.personalextension.app

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import com.personalextension.circlesearch.CirclePlugin
import com.personalextension.core.Plugin
import com.personalextension.core.PluginSwitch
import com.personalextension.gmail.GmailPlugin
import com.personalextension.lunarcalendar.LunarPlugin
import com.personalextension.navrelay.NavRelayPlugin
import com.personalextension.swapplan.SwapPlanPlugin

/** Mọi tiện ích của app và việc bật/tắt chúng (PLG-UC01). */
object PluginRegistry {
    /** Thứ tự hiện trên màn Tiện ích. Thêm tiện ích: thêm module rồi thêm một dòng ở đây. */
    val all: List<Plugin> = listOf(GmailPlugin, LunarPlugin, CirclePlugin, NavRelayPlugin, SwapPlanPlugin)

    /**
     * Bật: bật lại các thành phần rồi để tiện ích chạy lại việc của nó. Tắt: tiện ích dừng việc nền trước, rồi mới
     * tắt các thành phần, để không còn báo thức hay dịch vụ nào trỏ vào thành phần đã tắt.
     */
    fun setEnabled(context: Context, plugin: Plugin, enabled: Boolean) {
        if (enabled) {
            PluginSwitch.setEnabled(context, plugin.id, true)
            setComponents(context, plugin, true)
            plugin.onEnable(context)
        } else {
            plugin.onDisable(context)
            setComponents(context, plugin, false)
            PluginSwitch.setEnabled(context, plugin.id, false)
        }
    }

    private fun setComponents(context: Context, plugin: Plugin, enabled: Boolean) {
        val pm = context.packageManager
        // Bật lại thì trả về trạng thái khai trong manifest thay vì ép bật
        val state = if (enabled) PackageManager.COMPONENT_ENABLED_STATE_DEFAULT else PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        for (name in plugin.components) {
            pm.setComponentEnabledSetting(ComponentName(context, name), state, PackageManager.DONT_KILL_APP)
        }
    }
}
