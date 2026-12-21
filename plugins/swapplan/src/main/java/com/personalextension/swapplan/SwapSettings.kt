package com.personalextension.swapplan

import android.content.Context

/** Cài đặt và chuyến gần nhất của tiện ích Chặng đổi pin, SharedPreferences theo id tiện ích (R-PREF-01). */
class SwapSettings(context: Context) {
    private val sp = context.applicationContext.getSharedPreferences(SwapPlanPlugin.ID, Context.MODE_PRIVATE)

    /** Tầm đi khi pin đầy, km (SWP-UC01/BR-2); giá trị ngoài khoảng đọc thành mặc định. */
    var fullRangeKm: Int
        get() = sp.getInt(KEY_RANGE, SwapPlanner.RANGE_DEFAULT).takeIf { SwapPlanner.rangeError(it) == null } ?: SwapPlanner.RANGE_DEFAULT
        set(value) = sp.edit().putInt(KEY_RANGE, value).apply()

    /** Đổi pin khi còn bao nhiêu % (SWP-UC01/BR-2); giá trị ngoài khoảng đọc thành mặc định. */
    var swapAtPercent: Int
        get() = sp.getInt(KEY_SWAP_AT, SwapPlanner.SWAP_DEFAULT).takeIf { SwapPlanner.swapAtError(it) == null } ?: SwapPlanner.SWAP_DEFAULT
        set(value) = sp.edit().putInt(KEY_SWAP_AT, value).apply()

    /** Chuyến lập chặng gần nhất, để xem lại khi mất mạng giữa đường (SWP-UC01/BR-6). Chỉ lưu trên máy. */
    var lastTrip: Trip?
        get() = Trip.fromJson(sp.getString(KEY_TRIP, null))
        set(value) = sp.edit().putString(KEY_TRIP, value?.toJson()).apply()

    private companion object {
        const val KEY_RANGE = "full_range_km"
        const val KEY_SWAP_AT = "swap_at_percent"
        const val KEY_TRIP = "last_trip"
    }
}
