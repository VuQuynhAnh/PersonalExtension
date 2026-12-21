package com.personalextension.gmail

import android.content.Context
import android.content.SharedPreferences

/**
 * Cài đặt và trạng thái lưu trên máy (SharedPreferences riêng của tiện ích, tên theo id tiện ích; không sao lưu
 * lên đám mây).
 * Không lưu token: token do Google Play services giữ, app xin lại mỗi lần kiểm.
 */
class Prefs(context: Context) {
    private val sp = storage(context)

    var enabled: Boolean
        get() = sp.getBoolean("enabled", false)
        set(v) = sp.edit().putBoolean("enabled", v).apply()

    /**
     * Cách chạy nền: [MODE_ALARM] (Ưu tiên tối ưu pin) hoặc [MODE_DAY_SERVICE] (Ưu tiên thông báo chính xác).
     * Chưa chọn thì ưu tiên thông báo chính xác, vì ổn định quan trọng hơn pin (NTF-UC02/BR-10).
     */
    var mode: String
        get() = sp.getString("mode", MODE_DAY_SERVICE) ?: MODE_DAY_SERVICE
        set(v) = sp.edit().putString("mode", v).apply()

    /**
     * Bấm thông báo tin Chat thì mở app Gmail (mặc định: Gmail có sẵn mục Chat của tài khoản công ty, mọi thông báo
     * về một chỗ) hay app Google Chat (NTF-UC01/BR-6).
     */
    var chatOpensGmail: Boolean
        get() = sp.getBoolean("chat_opens_gmail", true)
        set(v) = sp.edit().putBoolean("chat_opens_gmail", v).apply()

    /** Chu kỳ mục tiêu trong giờ thông báo, 1 hoặc 2 phút; chưa chọn thì 1 phút (NTF-UC01/BR-1). */
    var dayMinutes: Int
        get() = sp.getInt("day_minutes", 1)
        set(v) = sp.edit().putInt("day_minutes", v).apply()

    /** Giờ thông báo, dùng chung cho mọi ngày (NTF-UC01/BR-1); chưa đặt thì mọi ngày 06:30–22:00. */
    var schedule: NotifySchedule
        get() = NotifySchedule.parse(sp.getString("schedule", null))
        set(v) = sp.edit().putString("schedule", v.serialize()).apply()

    /** Lần dọn nhật ký gần nhất (giữ 7 ngày). */
    var lastLogPruneAt: Long
        get() = sp.getLong("last_log_prune_at", 0)
        set(v) = sp.edit().putLong("last_log_prune_at", v).apply()

    var lastRunAt: Long
        get() = sp.getLong("last_run_at", 0)
        set(v) = sp.edit().putLong("last_run_at", v).apply()

    var nextAlarmAt: Long
        get() = sp.getLong("next_alarm_at", 0)
        set(v) = sp.edit().putLong("next_alarm_at", v).apply()

    /** Mốc thời gian của lý do process chết đã ghi vào nhật ký, để không ghi lặp. */
    var lastExitTs: Long
        get() = sp.getLong("last_exit_ts", 0)
        set(v) = sp.edit().putLong("last_exit_ts", v).apply()

    var accounts: List<String>
        get() = sp.getString("accounts", "")!!.split("\n").filter { it.isNotBlank() }
        set(v) = sp.edit().putString("accounts", v.joinToString("\n")).apply()

    fun addAccount(email: String) {
        if (accounts.none { it.equals(email, ignoreCase = true) }) accounts = accounts + email
    }

    /** Xoá tài khoản cùng mốc đồng bộ và trạng thái đăng nhập của nó. */
    fun removeAccount(email: String) {
        accounts = accounts.filterNot { it == email }
        sp.edit().remove("hid_$email").remove("reauth_$email").remove("blocked_$email")
            .remove("chat_since_$email").remove("chat_me_$email").remove("chat_blocked_$email")
            .remove("chat_names_$email").apply()
        clearBackoff(gmailSource(email))
        clearBackoff(chatSource(email))
    }

    /** Nguồn có giãn lần thử riêng: Gmail và Chat của cùng tài khoản giãn độc lập (NTF-UC01/BR-12). */
    fun gmailSource(email: String) = email

    fun chatSource(email: String) = "chat:$email"

    /** Lần tự kiểm được gọi lại [source] từ thời điểm này; 0 khi không giãn. */
    fun backoffUntil(source: String): Long = sp.getLong("backoff_until_$source", 0)

    /** Số lần liền nhau Google giới hạn hoặc lỗi máy chủ với [source]. */
    fun backoffFailures(source: String): Int = sp.getInt("backoff_failures_$source", 0)

    fun setBackoff(source: String, untilMs: Long, failures: Int) =
        sp.edit().putLong("backoff_until_$source", untilMs).putInt("backoff_failures_$source", failures).apply()

    fun clearBackoff(source: String) {
        if (sp.contains("backoff_failures_$source")) {
            sp.edit().remove("backoff_until_$source").remove("backoff_failures_$source").apply()
        }
    }

    fun historyId(email: String): String? = sp.getString("hid_$email", null)

    fun setHistoryId(email: String, id: String) = sp.edit().putString("hid_$email", id).apply()

    fun needsReauth(email: String): Boolean = sp.getBoolean("reauth_$email", false)

    fun setNeedsReauth(email: String, v: Boolean) = sp.edit().putBoolean("reauth_$email", v).apply()

    /** Tài khoản đang bị IT công ty chặn và đã được báo (NTF-UC01/BR-10). */
    fun adminBlocked(email: String): Boolean = sp.getBoolean("blocked_$email", false)

    fun setAdminBlocked(email: String, v: Boolean) = sp.edit().putBoolean("blocked_$email", v).apply()

    /** Mốc đã xét tin Chat của tài khoản; `null` khi chưa kiểm Chat lần nào (lần đầu chỉ lấy mốc, NTF-UC01/BR-8). */
    fun chatSince(email: String): Long? = sp.getLong("chat_since_$email", 0).takeIf { it > 0 }

    fun setChatSince(email: String, ms: Long) = sp.edit().putLong("chat_since_$email", ms).apply()

    /** Tên của chính người dùng trong Chat (`users/…`), để bỏ tin mình gửi và nhận ra tin @nhắc mình. */
    fun chatMe(email: String): String? = sp.getString("chat_me_$email", null)

    fun setChatMe(email: String, name: String) = sp.edit().putString("chat_me_$email", name).apply()

    /** Google từ chối đọc Chat của tài khoản (thường do IT chặn) và đã báo; tự kiểm bỏ qua Chat (NTF-UC01/BR-10). */
    /**
     * Tên người gửi tin Chat đã tra được (mã `users/…` → tên), theo tài khoản: tên đồng nghiệp ít đổi nên nhớ lại,
     * mỗi người chỉ tra một lần (NTF-UC01/BR-5).
     */
    fun chatNames(email: String): Map<String, String> {
        val raw = sp.getString("chat_names_$email", null) ?: return emptyMap()
        return raw.split("\n").mapNotNull { line ->
            val i = line.indexOf('\t')
            if (i <= 0 || i == line.length - 1) null else line.substring(0, i) to line.substring(i + 1)
        }.toMap()
    }

    /** Quá [MAX_CHAT_NAMES] người thì bỏ bộ nhớ cũ, chỉ giữ [names] mới tra, để kho cài đặt không phình mãi. */
    fun addChatNames(email: String, names: Map<String, String>) {
        if (names.isEmpty()) return
        val old = chatNames(email)
        val all = if (old.size + names.size > MAX_CHAT_NAMES) names else old + names
        val text = all.entries.joinToString("\n") { (id, name) ->
            id + "\t" + name.replace('\t', ' ').replace('\n', ' ')
        }
        sp.edit().putString("chat_names_$email", text).apply()
    }

    fun chatBlocked(email: String): Boolean = sp.getBoolean("chat_blocked_$email", false)

    fun setChatBlocked(email: String, v: Boolean) = sp.edit().putBoolean("chat_blocked_$email", v).apply()

    /** Tóm tắt lần kiểm gần nhất cho tab Tổng quan và tiện ích (NTF-UC02); `null` khi chưa kiểm lần nào. */
    var lastSummary: RunSummary?
        get() = RunSummary.parse(sp.getString(KEY_LAST_SUMMARY, null))
        set(v) = sp.edit().putString(KEY_LAST_SUMMARY, v?.serialize()).apply()

    fun loadSeen(): SeenIds = SeenIds.parse(sp.getString("seen", null))

    /**
     * Ghi đồng bộ (commit) trước khi phát thông báo: app bị giết ngay sau đó cũng không báo lại (BR-7).
     * Khoá theo [seen]: các tài khoản kiểm cùng lúc thì bản ghi cũ hơn không được đè lên bản mới hơn.
     */
    fun saveSeen(seen: SeenIds) {
        synchronized(seen) {
            sp.edit().putString("seen", seen.serialize()).commit()
        }
    }

    companion object {
        /** Khoá của tóm tắt lần kiểm gần nhất: màn hình theo dõi khoá này để tự vẽ lại khi lần kiểm nền xong. */
        const val KEY_LAST_SUMMARY = "last_summary"

        /** Kho cài đặt của tiện ích (tên theo id tiện ích). */
        fun storage(context: Context): SharedPreferences =
            context.applicationContext.getSharedPreferences(GmailPlugin.ID, Context.MODE_PRIVATE)

        const val MODE_ALARM = "A"
        const val MODE_DAY_SERVICE = "B"

        private const val MAX_CHAT_NAMES = 500
    }
}
