package com.personalextension.navrelay

import android.content.Context

/** Cài đặt của tiện ích Chỉ đường lên đồng hồ, SharedPreferences theo id tiện ích (R-PREF-01). */
class NavSettings(context: Context) {
    private val sp = context.applicationContext.getSharedPreferences(NavRelayPlugin.ID, Context.MODE_PRIVATE)

    /** Người dùng bật chuyển chỉ dẫn (NAV-UC01/BR-1); tắt thì app thôi đọc thông báo. Mặc định bật. */
    var relayOn: Boolean
        get() = sp.getBoolean(KEY_ON, true)
        set(value) = sp.edit().putBoolean(KEY_ON, value).apply()

    /** Mũi tên chữ đầu tiêu đề (NAV-UC01/BR-3). */
    var arrows: Boolean
        get() = sp.getBoolean(KEY_ARROWS, true)
        set(value) = sp.edit().putBoolean(KEY_ARROWS, value).apply()

    /** Các mốc khoảng cách (mét) báo thêm khi tới gần chỗ rẽ (NAV-UC01/BR-4); giá trị lạ bị bỏ. */
    var marks: Set<Int>
        get() {
            val saved = sp.getString(KEY_MARKS, null) ?: return RelayRules.DEFAULT_MARKS
            return saved.split(',').mapNotNull { it.trim().toIntOrNull() }.filter { it in RelayRules.MARK_OPTIONS }.toSet()
        }
        set(value) = sp.edit().putString(KEY_MARKS, value.filter { it in RelayRules.MARK_OPTIONS }.joinToString(",")).apply()

    private companion object {
        const val KEY_ON = "relay_on"
        const val KEY_ARROWS = "arrows"
        const val KEY_MARKS = "marks"
    }
}
