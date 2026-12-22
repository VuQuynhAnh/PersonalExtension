package com.personalextension.swapplan.nav

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock

/**
 * Đọc tốc độ GPS khi Google Maps đang dẫn đường và cảnh báo quá tốc độ sang đồng hồ (NAV-UC01/BR-9). Chỉ chạy giữa
 * lúc có thông báo dẫn đường và lúc Maps gỡ nó; vị trí chỉ dùng trong bộ nhớ, không lưu, không ghi log, không gửi đi.
 */
object SpeedWatch {
    /** Một lần đọc mỗi giây: đủ để xác nhận vượt ngưỡng trong ~3 giây. */
    private const val INTERVAL_MS = 1_000L

    /** Maps bị giết mà không gỡ thông báo dẫn đường: quá ngần này không có chỉ dẫn thì thôi đọc GPS. */
    private const val NAV_STALE_MS = 5 * 60 * 1000L

    private var manager: LocationManager? = null
    private var listener: LocationListener? = null
    private var state = SpeedState()
    private var lastNavMs = 0L

    /** Tốc độ gần nhất đọc được (km/h), chỉ trong bộ nhớ để kiểm trên máy (NAV-UC01/BR-6). */
    @Volatile
    var lastKmh: Int? = null
        private set

    @Volatile
    var running = false
        private set

    fun hasLocation(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    /** Android 10+: đọc vị trí lúc app không hiện màn hình nào cần quyền "Luôn cho phép". */
    fun hasBackgroundLocation(context: Context): Boolean =
        Build.VERSION.SDK_INT < 29 ||
            context.checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED

    fun gpsOn(context: Context): Boolean =
        context.getSystemService(LocationManager::class.java)?.isProviderEnabled(LocationManager.GPS_PROVIDER) == true

    /**
     * Có chỉ dẫn dẫn đường mới (gọi trên luồng chính, mỗi lần Maps cập nhật): bắt đầu đọc GPS nếu đã chọn ngưỡng và có
     * quyền; đang đọc thì chỉ ghi nhận Maps còn dẫn đường.
     */
    fun onNavigation(context: Context) {
        lastNavMs = SystemClock.elapsedRealtime()
        if (running) return
        if (NavSettings(context).speedLimit == SpeedRules.OFF || !hasLocation(context) || !hasBackgroundLocation(context)) return
        val lm = context.getSystemService(LocationManager::class.java) ?: return
        val app = context.applicationContext
        val l = object : LocationListener {
            override fun onLocationChanged(location: Location) = onReading(app, location)

            // Android 10 trở xuống gọi các hàm này, thiếu thì lỗi AbstractMethodError
            @Deprecated("API cũ")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
            override fun onProviderEnabled(provider: String) = Unit
            override fun onProviderDisabled(provider: String) = Unit
        }
        try {
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, INTERVAL_MS, 0f, l, Looper.getMainLooper())
        } catch (e: SecurityException) {
            return
        } catch (e: IllegalArgumentException) {
            // Máy không có GPS
            return
        }
        manager = lm
        listener = l
        state = SpeedState()
        running = true
    }

    /** Hết dẫn đường, tắt chuyển hay tắt tiện ích: thôi đọc GPS, gỡ cảnh báo đang hiện. */
    fun stop(context: Context) {
        listener?.let { l -> manager?.removeUpdates(l) }
        listener = null
        manager = null
        running = false
        state = SpeedState()
        lastKmh = null
        RelayNotify.clearSpeed(context)
    }

    private fun onReading(context: Context, location: Location) {
        val limit = NavSettings(context).speedLimit
        if (limit == SpeedRules.OFF || SystemClock.elapsedRealtime() - lastNavMs > NAV_STALE_MS) {
            stop(context)
            return
        }
        val error = if (location.hasSpeedAccuracy()) location.speedAccuracyMetersPerSecond else null
        val kmh = SpeedRules.kmh(if (location.hasSpeed()) location.speed else null, error)
        if (kmh != null) lastKmh = kmh
        val decision = SpeedRules.decide(state, kmh, limit, SystemClock.elapsedRealtime())
        state = decision.state
        decision.alertKmh?.let { RelayNotify.postSpeed(context, SpeedRules.content(it, limit)) }
    }
}
