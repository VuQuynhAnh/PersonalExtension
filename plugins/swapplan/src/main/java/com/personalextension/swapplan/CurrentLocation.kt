package com.personalextension.swapplan

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Looper
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * Vị trí hiện tại cho điểm đi (SWP-UC01/BR-1). Chỉ đọc khi màn tiện ích đang mở và người dùng bấm nút, nên chỉ cần
 * quyền vị trí lúc đang dùng app. Vị trí chỉ dùng làm điểm đi của chuyến, không gửi đi đâu khác.
 */
object CurrentLocation {
    /** Vị trí cũ hơn mức này thì đọc mới, vì người dùng có thể đã đi xa. */
    private const val FRESH_MS = 2 * 60_000L
    private const val TIMEOUT_MS = 30_000L

    fun hasPermission(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    fun isEnabled(context: Context): Boolean {
        val lm = context.getSystemService(LocationManager::class.java) ?: return false
        return if (Build.VERSION.SDK_INT >= 28) lm.isLocationEnabled else lm.getProviders(true).isNotEmpty()
    }

    /** Vị trí mới nhất, hoặc `null` khi không có quyền, vị trí của máy tắt, hay quá 30 giây chưa bắt được. */
    @SuppressLint("MissingPermission")
    suspend fun read(context: Context): LatLng? {
        if (!hasPermission(context)) return null
        val lm = context.getSystemService(LocationManager::class.java) ?: return null
        val providers = buildList {
            if (Build.VERSION.SDK_INT >= 31) add(LocationManager.FUSED_PROVIDER)
            add(LocationManager.GPS_PROVIDER)
            add(LocationManager.NETWORK_PROVIDER)
        }.filter { lm.isProviderEnabled(it) }
        if (providers.isEmpty()) return null

        val now = System.currentTimeMillis()
        providers.mapNotNull { lm.getLastKnownLocation(it) }
            .filter { now - it.time < FRESH_MS }
            .maxByOrNull { it.time }
            ?.let { return LatLng(it.latitude, it.longitude) }

        val location = withTimeoutOrNull(TIMEOUT_MS) { requestOnce(lm, providers.first()) } ?: return null
        return LatLng(location.latitude, location.longitude)
    }

    @SuppressLint("MissingPermission")
    private suspend fun requestOnce(lm: LocationManager, provider: String): Location? =
        suspendCancellableCoroutine { cont ->
            try {
                listen(lm, provider, cont)
            } catch (_: SecurityException) {
                // Người dùng vừa thu hồi quyền
                if (cont.isActive) cont.resume(null)
            } catch (_: IllegalArgumentException) {
                // Máy không có nguồn vị trí này
                if (cont.isActive) cont.resume(null)
            }
        }

    @SuppressLint("MissingPermission")
    private fun listen(lm: LocationManager, provider: String, cont: CancellableContinuation<Location?>) {
        if (Build.VERSION.SDK_INT >= 30) {
            val signal = CancellationSignal()
            lm.getCurrentLocation(provider, signal, { it.run() }) { location -> if (cont.isActive) cont.resume(location) }
            cont.invokeOnCancellation { signal.cancel() }
        } else {
            // Android 10 trở xuống gọi cả các hàm trạng thái của listener: phải viết đủ
            val listener = object : LocationListener {
                override fun onLocationChanged(location: Location) {
                    if (cont.isActive) cont.resume(location)
                }

                @Deprecated("Android 10 trở xuống vẫn gọi")
                override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}

                override fun onProviderEnabled(provider: String) {}

                override fun onProviderDisabled(provider: String) {
                    if (cont.isActive) cont.resume(null)
                }
            }
            @Suppress("DEPRECATION")
            lm.requestSingleUpdate(provider, listener, Looper.getMainLooper())
            cont.invokeOnCancellation { lm.removeUpdates(listener) }
        }
    }
}
