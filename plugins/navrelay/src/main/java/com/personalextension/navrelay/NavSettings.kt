package com.personalextension.navrelay

import android.content.Context

/** Cài đặt của tiện ích Chỉ đường lên đồng hồ, SharedPreferences theo id tiện ích (R-PREF-01). */
class NavSettings(context: Context) {
    private val sp = context.applicationContext.getSharedPreferences(NavRelayPlugin.ID, Context.MODE_PRIVATE)

    /** Người dùng bật chuyển chỉ dẫn (NAV-UC01/BR-1); tắt thì app thôi đọc thông báo. Mặc định bật. */
    var relayOn: Boolean
        get() = sp.getBoolean(KEY_ON, true)
        set(value) = sp.edit().putBoolean(KEY_ON, value).apply()

    /** Kiểu mũi tên đầu tiêu đề (NAV-UC01/BR-3). Bản 0.2.48 lưu bật/tắt: tắt đọc thành Tắt, còn lại là mũi tên mảnh. */
    var arrowStyle: ArrowStyle
        get() {
            val saved = sp.getString(KEY_ARROW_STYLE, null)
                ?: return if (sp.getBoolean(KEY_LEGACY_ARROWS, true)) ArrowStyle.THIN else ArrowStyle.OFF
            return ArrowStyle.values().firstOrNull { it.name == saved } ?: ArrowStyle.THIN
        }
        set(value) = sp.edit().putString(KEY_ARROW_STYLE, value.name).remove(KEY_LEGACY_ARROWS).apply()

    /** Kiểu thanh tiến độ tới chỗ rẽ (NAV-UC01/BR-8), mặc định ô vuông. */
    var barStyle: BarStyle
        get() = BarStyle.values().firstOrNull { it.name == sp.getString(KEY_BAR_STYLE, null) } ?: BarStyle.SQUARE
        set(value) = sp.edit().putString(KEY_BAR_STYLE, value.name).apply()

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
        const val KEY_ON = "relay_on"
        const val KEY_ARROW_STYLE = "arrow_style"
        const val KEY_BAR_STYLE = "bar_style"
        /** Bản 0.2.48: mũi tên chỉ có bật/tắt */
        const val KEY_LEGACY_ARROWS = "arrows"
        const val KEY_MARKS = "marks"
        const val KEY_SPEED_LIMIT = "speed_limit"
    }
}
