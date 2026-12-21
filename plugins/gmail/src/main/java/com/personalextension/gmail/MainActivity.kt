package com.personalextension.gmail

import android.Manifest
import android.accounts.AccountManager
import android.app.ActivityManager
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.content.SharedPreferences
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.lifecycleScope
import com.personalextension.gmail.ui.AppScreen
import com.personalextension.core.ui.AppTheme
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient

/**
 * Màn hình của tiện ích Gmail Assistant, chia tab (giao diện ở gói `ui`). Activity giữ trạng thái màn hình và mọi
 * hành động; các tab chỉ đọc trạng thái và gọi hành động. Cập nhật app nằm ở màn Cài đặt của Personal Extension.
 */
class MainActivity : ComponentActivity() {
    /** Tăng để vẽ lại phần đọc từ Prefs/hệ thống (quyền, lần kiểm…) sau mỗi hành động và mỗi 5 giây. */
    internal val tick = mutableIntStateOf(0)
    internal val authError = mutableStateOf<String?>(null)
    internal val checking = mutableStateOf(false)
    internal val snackbar = SnackbarHostState()

    /** Tài khoản đang chờ màn đồng ý của Google; giữ qua lúc Activity bị tạo lại khi ColorOS dọn bộ nhớ. */
    private var pendingEmail: String? = null

    /** Màn đồng ý đang chờ là quyền đọc Chat (không phải Gmail). */
    private var pendingChat = false

    /** Màn đồng ý Chat đang chờ có xin kèm quyền danh bạ để hiện tên người gửi (NTF-UC01/BR-5). */
    private var pendingChatNames = false

    private val chooseAccount = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val email = r.data?.getStringExtra(AccountManager.KEY_ACCOUNT_NAME)
        if (r.resultCode == RESULT_OK && email != null) authorizeAccount(email) else say("Chưa chọn tài khoản")
    }

    private val consent = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        val email = pendingEmail ?: return@registerForActivityResult
        pendingEmail = null
        // Đọc data cả khi resultCode không OK: mã lỗi thật của Google (vd 10 = sai cấu hình) nằm trong đó (NTF-UC02/BR-3)
        val data = r.data
        if (data == null) {
            authFailed(email, null)
            return@registerForActivityResult
        }
        try {
            val token = Identity.getAuthorizationClient(this).getAuthorizationResultFromIntent(data).accessToken
            when {
                token == null -> authFailed(email, null)
                pendingChat -> chatGranted(email)
                else -> finishAdd(email, token)
            }
        } catch (e: ApiException) {
            if (pendingChat && pendingChatNames) authorize(email, chat = true, names = false) else authFailed(email, e.statusCode)
        } catch (e: Exception) {
            authError.value = "$email: lỗi ${e.javaClass.simpleName}"
        }
    }

    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { refresh() }

    private val exportCsv = registerForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri == null) return@registerForActivityResult
        try {
            contentResolver.openOutputStream(uri)?.use { out -> RunLog.file(this).inputStream().use { it.copyTo(out) } }
            say("Đã xuất nhật ký")
        } catch (e: Exception) {
            say("Không xuất được: ${e.javaClass.simpleName}")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pendingEmail = savedInstanceState?.getString(KEY_PENDING_EMAIL)
        pendingChat = savedInstanceState?.getBoolean(KEY_PENDING_CHAT) ?: false
        pendingChatNames = savedInstanceState?.getBoolean(KEY_PENDING_CHAT_NAMES) ?: false
        enableEdgeToEdge()
        setContent { AppTheme { AppScreen(this) } }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(KEY_PENDING_EMAIL, pendingEmail)
        outState.putBoolean(KEY_PENDING_CHAT, pendingChat)
        outState.putBoolean(KEY_PENDING_CHAT_NAMES, pendingChatNames)
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    /**
     * Lần kiểm chạy nền (dịch vụ, báo thức) xong thì vẽ lại, để chấm trạng thái không đứng ở kết quả cũ tới lúc mở lại
     * app (NTF-UC02/BR-9). Giữ tham chiếu mạnh: SharedPreferences chỉ giữ listener bằng tham chiếu yếu.
     */
    private val summaryListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == Prefs.KEY_LAST_SUMMARY) refresh()
    }

    override fun onStart() {
        super.onStart()
        Prefs.storage(this).registerOnSharedPreferenceChangeListener(summaryListener)
    }

    override fun onStop() {
        Prefs.storage(this).unregisterOnSharedPreferenceChangeListener(summaryListener)
        super.onStop()
    }

    internal fun refresh() {
        tick.intValue++
    }

    internal fun say(message: String) {
        lifecycleScope.launch { snackbar.showSnackbar(message) }
    }

    // ---------- Theo dõi ----------

    internal fun setEnabled(on: Boolean) {
        Prefs(this).enabled = on
        RunLog.event(this, if (on) "enabled" else "disabled")
        if (on) {
            WatchdogWorker.enqueue(this)
            GmailPlugin.restartSchedule(this)
        } else {
            AlarmScheduler.cancel(this)
            DayService.stop(this)
            WatchdogWorker.cancel(this)
        }
        StatusWidget.update(this)
        refresh()
    }

    internal fun setMode(mode: String) {
        Prefs(this).mode = mode
        RunLog.event(this, "mode", mode)
        GmailPlugin.restartSchedule(this)
        refresh()
    }

    internal fun setChatOpensGmail(v: Boolean) {
        Prefs(this).chatOpensGmail = v
        refresh()
    }

    internal fun setDayMinutes(minutes: Int) {
        Prefs(this).dayMinutes = minutes
        refresh()
    }

    /** Lưu giờ thông báo và áp ngay: báo thức đang chờ được đặt lại theo lịch mới (NTF-UC01/BR-1). */
    internal fun setSchedule(schedule: NotifySchedule) {
        Prefs(this).schedule = schedule
        RunLog.event(this, "schedule")
        GmailPlugin.restartSchedule(this)
        StatusWidget.update(this)
        refresh()
    }

    internal fun checkNow() {
        if (checking.value) return
        checking.value = true
        lifecycleScope.launch {
            CheckRunner.run(this@MainActivity, "manual")
            checking.value = false
            refresh()
        }
    }

    /**
     * Lâu không kiểm được thư: đặt lại lịch kiểm ngay (màn hình đang mở nên được bật cả dịch vụ nền). Lặp lại nhiều
     * lần thì do hệ thống chặn chạy nền, phải chỉnh cài đặt của ColorOS (NTF-UC02/BR-2).
     */
    internal fun restartChecks() {
        RunLog.event(this, "restart", "user")
        GmailPlugin.restartSchedule(this)
        say("Đã đặt lại lịch kiểm. Còn lặp lại thì xem tab Hướng dẫn → Giữ app chạy nền trên ColorOS")
        refresh()
    }

    // ---------- Tài khoản ----------

    internal fun addAccount() {
        authError.value = null
        chooseAccount.launch(AccountManager.newChooseAccountIntent(null, null, arrayOf("com.google"), null, null, null, null))
    }

    internal fun authorizeAccount(email: String) = authorize(email, chat = false)

    /**
     * Xin quyền đọc Google Chat cho tài khoản Workspace (NTF-UC01/BR-4), kèm quyền danh bạ để thông báo hiện tên người
     * gửi (BR-5); quyền Gmail không đổi.
     */
    internal fun authorizeChat(email: String) = authorize(email, chat = true, names = true)

    /**
     * [names]: xin kèm quyền danh bạ. Google từ chối (vd IT chặn quyền danh bạ) thì xin lại chỉ quyền Chat, để Chat vẫn
     * báo được, chỉ thiếu tên người gửi; người dùng huỷ màn đồng ý thì không xin lại.
     */
    private fun authorize(email: String, chat: Boolean, names: Boolean = false) {
        authError.value = null
        pendingEmail = email
        pendingChat = chat
        pendingChatNames = chat && names
        val scopes = when {
            !chat -> GoogleAuth.GMAIL
            names -> GoogleAuth.CHAT + GoogleAuth.CHAT_NAMES
            else -> GoogleAuth.CHAT
        }
        lifecycleScope.launch {
            try {
                val result = GoogleAuth.authorize(this@MainActivity, email, scopes)
                val pi = result.pendingIntent
                val token = result.accessToken
                when {
                    result.hasResolution() && pi != null -> consent.launch(IntentSenderRequest.Builder(pi).build())
                    token == null -> authFailed(email, null)
                    chat -> chatGranted(email)
                    else -> finishAdd(email, token)
                }
            } catch (e: ApiException) {
                if (chat && names) authorize(email, chat = true, names = false) else authFailed(email, e.statusCode)
            } catch (e: Exception) {
                authError.value = "$email: lỗi ${e.javaClass.simpleName} ${e.message ?: ""}"
            }
        }
    }

    /** Lý do kèm cách xử lý; nhật ký chỉ ghi mã, không ghi địa chỉ email. */
    private fun authFailed(email: String, statusCode: Int?) {
        pendingEmail = null
        authError.value = "$email: ${AuthError.message(statusCode, email)}"
        RunLog.event(this, "auth_error", "code=${statusCode ?: "none"}")
        refresh()
    }

    /** Đã cấp quyền Chat: hết bị chặn (nếu có) và kiểm ngay để lấy mốc, từ lần sau báo tin mới. */
    private fun chatGranted(email: String) {
        pendingEmail = null
        val prefs = Prefs(this)
        if (prefs.chatBlocked(email)) {
            prefs.setChatBlocked(email, false)
            Notifier.cancelAdminBlocked(this, email, chat = true)
        }
        say("Đã cấp quyền đọc Chat cho $email")
        checkNow()
    }

    private fun finishAdd(email: String, token: String) {
        lifecycleScope.launch {
            try {
                val profile = withContext(Dispatchers.IO) { GmailApi(OkHttpClient()).profile(token) }
                val prefs = Prefs(this@MainActivity)
                prefs.addAccount(email)
                prefs.setNeedsReauth(email, false)
                // Lấy mốc ngay khi thêm: thư có trước lúc thêm tài khoản không được báo (NTF-UC01/BR-8)
                if (prefs.historyId(email) == null) prefs.setHistoryId(email, profile.historyId)
                // Cấp lại quyền và đọc được Gmail: hết bị IT chặn, tự kiểm lại như thường (NTF-UC01/BR-10)
                if (prefs.adminBlocked(email)) {
                    prefs.setAdminBlocked(email, false)
                    Notifier.cancelAdminBlocked(this@MainActivity, email)
                }
                authError.value = null
                say("Đã thêm $email")
                StatusWidget.update(this@MainActivity)
                // Kiểm ngay tài khoản vừa thêm: chưa kiểm lần nào thì chấm trạng thái là "Chưa kết nối" (NTF-UC02/BR-9)
                checkNow()
            } catch (e: GmailApi.HttpError) {
                if (ResultText.httpResult(e.code, e.reason) == ResultText.ADMIN_BLOCKED) {
                    // Người dùng chủ động thử lại mà vẫn bị chặn: báo lại; tài khoản đã theo dõi thì vẫn ngừng tự kiểm
                    val prefs = Prefs(this@MainActivity)
                    if (email in prefs.accounts) prefs.setAdminBlocked(email, true)
                    Notifier.adminBlocked(this@MainActivity, email)
                    authError.value = "$email: IT công ty đã chặn app đọc Gmail của tài khoản này, chỉ IT mở lại được."
                } else {
                    authError.value = "$email: Gmail API lỗi HTTP ${e.code}. " +
                        if (e.code == 403) "Gmail API chưa bật trong Google Cloud (README Bước 3)." else "Thử lại sau."
                }
            } catch (e: Exception) {
                authError.value = "$email: lỗi ${e.javaClass.simpleName}"
            }
            refresh()
        }
    }

    internal fun removeAccount(email: String) {
        Prefs(this).removeAccount(email)
        StatusWidget.update(this)
        say("Đã xoá $email")
        refresh()
    }

    // ---------- Quyền và cài đặt hệ thống ----------

    internal fun ignoringBattery(): Boolean =
        getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)

    internal fun requestNotifications() {
        if (Build.VERSION.SDK_INT >= 33) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        else openNotificationSettings()
    }

    internal fun requestExactAlarm() {
        if (Build.VERSION.SDK_INT >= 31) openSettings(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
    }

    internal fun requestIgnoreBattery() = openSettings(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)

    internal fun openAppSettings() = openSettings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)

    /**
     * Người dùng (hoặc hệ thống) đặt pin của app là "Hạn chế": Android chặn dịch vụ nền và hoãn báo thức nên app gần
     * như không tự kiểm được (NTF-UC02/BR-2).
     */
    internal fun backgroundRestricted(): Boolean =
        Build.VERSION.SDK_INT >= 28 && getSystemService(ActivityManager::class.java).isBackgroundRestricted

    /** Trình tiết kiệm dữ liệu đang chặn dữ liệu nền của app: lần kiểm lúc app không ở trước có thể mất mạng (NTF-UC02/BR-2). */
    internal fun backgroundDataBlocked(): Boolean =
        getSystemService(ConnectivityManager::class.java).restrictBackgroundStatus ==
            ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED

    internal fun openBackgroundDataSettings() = openSettings(Settings.ACTION_IGNORE_BACKGROUND_DATA_RESTRICTIONS_SETTINGS)

    /**
     * Trang Tự khởi động của ColorOS (NTF-UC02/BR-8): Android không có đường chuẩn tới trang này nên thử lần lượt các
     * màn của trình quản lý bảo mật OPPO qua các đời ColorOS; máy không có hoặc không cho mở thì về trang thông tin app.
     */
    internal fun openAutoStartSettings() {
        for (screen in AUTO_START_SCREENS) {
            try {
                startActivity(Intent().setComponent(ComponentName.unflattenFromString(screen)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            } catch (e: Exception) {
                // Màn không có trên bản ColorOS này hoặc không mở cho app khác: thử màn kế tiếp
            }
        }
        openAppSettings()
    }

    internal fun openNotificationSettings(channel: String = Notifier.CH_MAIL) {
        try {
            startActivity(Notifier.channelSettingsIntent(this, channel))
        } catch (e: Exception) {
            openAppSettings()
        }
    }

    internal fun sendTestNotification() {
        if (!Notifier.canPost(this)) {
            requestNotifications()
            return
        }
        Notifier.test(this)
        say("Đã gửi thông báo thử: kéo thanh thông báo xuống để xem")
    }

    /**
     * Thử cho đồng hồ (NTF-UC02/BR-7): chờ người dùng kịp về màn hình chính và khoá máy (app đồng hồ thường không chuyển
     * khi điện thoại đang dùng) rồi phát lần lượt các kiểu thử. Hẹn giờ nằm trong tiến trình app: vuốt app khỏi đa nhiệm là mất.
     */
    internal fun sendWatchTest() {
        if (!Notifier.canPost(this)) {
            requestNotifications()
            return
        }
        val app = applicationContext
        val handler = Handler(Looper.getMainLooper())
        Notifier.WATCH_TESTS.indices.forEach { i ->
            handler.postDelayed({ Notifier.watchTest(app, i) }, WATCH_TEST_FIRST_MS + i * WATCH_TEST_GAP_MS)
        }
        val seconds = (WATCH_TEST_FIRST_MS + Notifier.WATCH_TESTS.size * WATCH_TEST_GAP_MS) / 1000
        say("Về màn hình chính rồi khoá máy, đừng vuốt app khỏi đa nhiệm. ${Notifier.WATCH_TESTS.size} thông báo thử tới trong khoảng $seconds giây; ghi lại số nào không hiện trên đồng hồ")
    }

    private fun openSettings(action: String) {
        try {
            startActivity(Intent(action, Uri.parse("package:$packageName")))
        } catch (e: Exception) {
            say("Máy không mở được trang cài đặt này")
        }
    }

    // ---------- Tiện ích màn hình chính ----------

    internal fun hasWidget(): Boolean =
        AppWidgetManager.getInstance(this).getAppWidgetIds(ComponentName(this, StatusWidget::class.java)).isNotEmpty()

    /** Nhờ launcher đặt tiện ích; launcher không hỗ trợ thì hướng dẫn thêm bằng tay. */
    internal fun pinWidget() {
        val manager = AppWidgetManager.getInstance(this)
        val pinned = manager.isRequestPinAppWidgetSupported &&
            manager.requestPinAppWidget(ComponentName(this, StatusWidget::class.java), null, null)
        if (!pinned) say("Máy không cho thêm tự động: giữ tay lên chỗ trống ở màn hình chính → Tiện ích → Personal Extension → Gmail Assistant")
    }

    // ---------- Nhật ký ----------

    internal fun exportLog() = exportCsv.launch("gmailassistant-runlog.csv")

    internal fun clearLog() {
        RunLog.clear(this)
        refresh()
    }

    private companion object {
        const val KEY_PENDING_EMAIL = "pending_email"
        const val KEY_PENDING_CHAT = "pending_chat"
        const val KEY_PENDING_CHAT_NAMES = "pending_chat_names"
        const val WATCH_TEST_FIRST_MS = 8_000L
        const val WATCH_TEST_GAP_MS = 6_000L

        /** Màn Tự khởi động của trình quản lý bảo mật OPPO, mới trước cũ sau. */
        val AUTO_START_SCREENS = listOf(
            "com.oplus.safecenter/.permission.startup.StartupAppListActivity",
            "com.coloros.safecenter/.startupapp.StartupAppListActivity",
            "com.coloros.safecenter/.permission.startup.StartupAppListActivity",
            "com.oppo.safe/.permission.startup.StartupAppListActivity",
        )
    }
}
