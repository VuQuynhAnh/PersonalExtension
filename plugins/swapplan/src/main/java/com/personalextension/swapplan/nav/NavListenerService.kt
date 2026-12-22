package com.personalextension.swapplan.nav

import android.app.Notification
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.personalextension.core.PluginSwitch
import com.personalextension.swapplan.SwapPlanPlugin

/**
 * Đọc thông báo dẫn đường của Google Maps rồi phát lại cho đồng hồ (NAV-UC01/BR-2..BR-4). Android cho dịch vụ này
 * thấy thông báo của mọi app: chỉ xét gói Google Maps, bỏ qua app khác ngay; không lưu, không ghi log nội dung.
 * Tắt chuyển chỉ dẫn thì xin hệ thống ngắt kết nối, không giữ dịch vụ chạy khi không dùng.
 */
class NavListenerService : NotificationListenerService() {

    override fun onListenerConnected() {
        instance = this
        // Tiện ích đã tắt từ trước khi có phần chỉ đường thì dịch vụ vẫn ở trạng thái khai trong manifest: không nghe
        if (!NavSettings(this).relayOn || !PluginSwitch.isEnabled(this, SwapPlanPlugin.ID)) {
            requestUnbind()
            return
        }
        connected = true
    }

    override fun onListenerDisconnected() {
        connected = false
        SpeedWatch.stop(this)
        if (instance === this) instance = null
    }

    override fun onDestroy() {
        connected = false
        if (instance === this) instance = null
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName != NavParser.MAPS_PACKAGE) return
        val n = sbn.notification ?: return
        val ex = n.extras ?: return
        val title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString()
        val text = (ex.getCharSequence(Notification.EXTRA_TEXT) ?: ex.getCharSequence(Notification.EXTRA_BIG_TEXT))?.toString()
        // Bản Maps vẽ thông báo bằng giao diện riêng có thể để trống tiêu đề/nội dung: thử dòng chữ chạy
        val step = NavParser.parse(title, text) ?: NavParser.parse(n.tickerText?.toString()) ?: return
        if (!isNavigation(n, step)) return
        val settings = NavSettings(this)
        if (!settings.relayOn) return
        SpeedWatch.onNavigation(this)
        lastRaw = listOfNotNull(title, text).joinToString(" | ").ifEmpty { n.tickerText?.toString().orEmpty() }
        val decision = RelayRules.decide(state, step, settings.marks)
        state = decision.state
        if (decision.send) {
            val content = NavParser.content(step)
            RelayNotify.post(this, content)
            lastSent = content
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        if (sbn.packageName != NavParser.MAPS_PACKAGE || !isOngoingNavigation(sbn.notification)) return
        // Kết thúc dẫn đường: chuyến sau báo lại từ đầu, chỉ dẫn cũ không nằm lại trên đồng hồ
        state = RelayState()
        RelayNotify.clear(this)
        SpeedWatch.stop(this)
    }

    /**
     * Chỉ nhận thông báo dẫn đường: Maps gắn loại "navigation"; bản không gắn loại thì nhận thông báo thường trực có
     * khoảng cách, để thông báo khác của Maps (chia sẻ vị trí, giao thông) không bị chuyển nhầm.
     */
    private fun isNavigation(n: Notification, step: NavStep): Boolean =
        n.category == CATEGORY_NAVIGATION || (n.category == null && isOngoing(n) && step.meters != null)

    private fun isOngoingNavigation(n: Notification?): Boolean =
        n != null && (n.category == CATEGORY_NAVIGATION || (n.category == null && isOngoing(n)))

    private fun isOngoing(n: Notification) = (n.flags and Notification.FLAG_ONGOING_EVENT) != 0

    companion object {
        // Notification.CATEGORY_NAVIGATION chỉ có từ Android 9; giá trị chuỗi dùng được trên mọi bản
        private const val CATEGORY_NAVIGATION = "navigation"

        @Volatile
        private var instance: NavListenerService? = null

        /** Đang nối với hệ thống và nghe thông báo (màn tiện ích hiện trạng thái). */
        @Volatile
        var connected = false
            private set

        /** Chữ của thông báo Maps gần nhất đọc được, chỉ giữ trong bộ nhớ để kiểm trên máy (NAV-UC01/BR-6). */
        @Volatile
        var lastRaw: String? = null
            private set

        @Volatile
        var lastSent: RelayContent? = null
            private set

        private var state = RelayState()

        private fun component(context: Context) = ComponentName(context, NavListenerService::class.java)

        /** Người dùng đã cho phép app đọc thông báo trong cài đặt Android. */
        fun hasAccess(context: Context): Boolean {
            if (Build.VERSION.SDK_INT >= 27) {
                return context.getSystemService(NotificationManager::class.java)?.isNotificationListenerAccessGranted(component(context)) == true
            }
            val enabled = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners") ?: return false
            return enabled.split(':').any { ComponentName.unflattenFromString(it) == component(context) }
        }

        /** Bật lại chuyển chỉ dẫn: xin hệ thống nối lại (đã có quyền). */
        fun rebind(context: Context) {
            if (hasAccess(context)) NotificationListenerService.requestRebind(component(context))
        }

        /** Tắt chuyển chỉ dẫn hay tắt tiện ích: ngắt kết nối, gỡ chỉ dẫn đang hiện. */
        fun unbind(context: Context) {
            state = RelayState()
            RelayNotify.clear(context)
            SpeedWatch.stop(context)
            instance?.requestUnbind()
            connected = false
        }
    }
}
