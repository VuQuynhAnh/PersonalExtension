package com.personalextension.swapplan.nav

import android.content.Context
import com.personalextension.swapplan.SwapPlanPlugin

/** Cài đặt phần Chỉ đường lên đồng hồ, chung kho của tiện ích Chặng đổi pin (R-PREF-01), khoá có tiền tố `nav_`. */
class NavSettings(context: Context) {
    private val sp = context.applicationContext.getSharedPreferences(SwapPlanPlugin.ID, Context.MODE_PRIVATE)

    /** Người dùng bật chuyển chỉ dẫn (NAV-UC01/BR-1); tắt thì app thôi đọc thông báo. Mặc định bật. */
    var relayOn: Boolean
        get() = sp.getBoolean(KEY_ON, true)
        set(value) = sp.edit().putBoolean(KEY_ON, value).apply()

    /** Các mốc khoảng cách (mét) báo thêm khi tới gần chỗ rẽ (NAV-UC01/BR-4); giá trị lạ bị bỏ. */
    var marks: Set<Int>
        get() {
            val saved = sp.getString(KEY_MARKS, null) ?: return RelayRules.DEFAULT_MARKS
            return saved.split(',').mapNotNull { it.trim().toIntOrNull() }.filter { it in RelayRules.MARK_OPTIONS }.toSet()
        }
        set(value) = sp.edit().putString(KEY_MARKS, value.filter { it in RelayRules.MARK_OPTIONS }.joinToString(",")).apply()

    /** Ngưỡng cảnh báo quá tốc độ, km/h (NAV-UC01/BR-9); [SpeedRules.OFF] là tắt (mặc định), giá trị lạ đọc thành tắt. */
    var speedLimit: Int
        get() = sp.getInt(KEY_SPEED_LIMIT, SpeedRules.OFF).takeIf { it in SpeedRules.LIMIT_OPTIONS } ?: SpeedRules.OFF
        set(value) = sp.edit().putInt(KEY_SPEED_LIMIT, value).apply()

    private companion object {
        const val KEY_ON = "nav_relay_on"
        const val KEY_MARKS = "nav_marks"
        const val KEY_SPEED_LIMIT = "nav_speed_limit"
    }
}
