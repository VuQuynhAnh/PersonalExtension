package com.personalextension.navrelay

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings

/**
 * Thông báo chỉ dẫn rẽ phát lại cho đồng hồ (NAV-UC01/BR-3). App đồng hồ (Huawei Health…) thường bỏ qua thông báo
 * thường trực của Google Maps, nhưng chuyển thông báo thường của app đã bật trong danh sách của nó.
 */
object RelayNotify {
    const val CHANNEL = "navrelay_steps"
    private const val TAG = "navrelay"
    private const val TIMEOUT_MS = 15 * 60 * 1000L

    /** Id thông báo đang hiện; mỗi chỉ dẫn một id mới vì ghi đè chỉ là cập nhật, đồng hồ có thể không nhận lại. */
    @Volatile
    private var currentId = 0

    fun canPost(context: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /**
     * Kênh mức mặc định (kênh im lặng thì app đồng hồ có thể bỏ qua) nhưng không tiếng, không rung trên điện thoại:
     * Google Maps đã đọc chỉ dẫn, đồng hồ tự rung. Người dùng đổi được trong cài đặt kênh.
     */
    private fun channel(context: Context) {
        context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(
            NotificationChannel(CHANNEL, "Chỉ dẫn rẽ", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Chỉ dẫn của Google Maps gửi sang đồng hồ"
                setSound(null, null)
                enableVibration(false)
                setShowBadge(false)
            },
        )
    }

    /** Phát chỉ dẫn mới và gỡ chỉ dẫn trước, để điện thoại chỉ giữ chỉ dẫn hiện tại. */
    fun post(context: Context, content: RelayContent) {
        if (!canPost(context)) return
        channel(context)
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val previous = currentId
        val id = ((System.currentTimeMillis() % Int.MAX_VALUE).toInt()).let { if (it == 0 || it == previous) it + 1 else it }
        val n = Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.navrelay_ic_notify)
            .setContentTitle(content.title)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            // Chuyến đi bị bỏ dở mà Maps không gỡ thông báo: chỉ dẫn cũ tự biến mất
            .setTimeoutAfter(TIMEOUT_MS)
        if (content.text != null) n.setContentText(content.text)
        openMaps(context)?.let { n.setContentIntent(it) }
        nm.notify(TAG, id, n.build())
        currentId = id
        if (previous != 0) nm.cancel(TAG, previous)
    }

    /** Hết dẫn đường hay tắt chuyển: gỡ chỉ dẫn đang hiện. */
    fun clear(context: Context) {
        val id = currentId
        currentId = 0
        if (id != 0) context.getSystemService(NotificationManager::class.java)?.cancel(TAG, id)
    }

    /** Trang cài đặt kênh Chỉ dẫn rẽ: bật tiếng hay rung trên điện thoại nếu đồng hồ không nhận thông báo không tiếng. */
    fun channelSettingsIntent(context: Context): Intent {
        channel(context)
        return Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            .putExtra(Settings.EXTRA_CHANNEL_ID, CHANNEL)
    }

    /** Bấm chỉ dẫn trên điện thoại thì về Google Maps. */
    private fun openMaps(context: Context): PendingIntent? {
        val intent = context.packageManager.getLaunchIntentForPackage(NavParser.MAPS_PACKAGE) ?: return null
        return PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }
}
