package com.personalextension.gmail

import android.content.Context
import android.net.TrafficStats
import android.os.Process
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit

/** Một lần kiểm: hỏi mọi tài khoản theo dõi trong cùng một lần thức dậy, báo thư mới, ghi một dòng nhật ký. */
object CheckRunner {
    private val mutex = Mutex()

    // Một client dùng chung: các request của một lần kiểm đi chung kết nối HTTP/2, đỡ tốn dữ liệu và pin
    private val http by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .callTimeout(12, TimeUnit.SECONDS)
            .build()
    }

    /**
     * Báo thức chỉ giữ máy thức một lúc: tài khoản nào phần Gmail đã quá ngân sách này thì bỏ phần Chat tới lần sau.
     * Các tài khoản chạy cùng lúc nên ngân sách tính từ đầu lần kiểm cho mọi tài khoản.
     */
    private const val TIME_BUDGET_MS = 40_000L

    /**
     * Lưới cuối cho cả phần kiểm một tài khoản: bước nào treo thì bỏ tài khoản đó ở lần này để khoá được nhả và các lần
     * kiểm sau vẫn chạy (NTF-UC01/BR-13). Chỉ cắt được ở chỗ chờ (lấy token, chờ các phòng Chat); gọi Google đã có giới
     * hạn riêng. Đoạn ghi "đã báo", phát thông báo, dời mốc không có chỗ chờ nên không bị cắt giữa chừng (BR-7).
     */
    private const val ACCOUNT_TIMEOUT_MS = 60_000L

    /** [retryAfterMs]: Google bảo chờ bao lâu (header `Retry-After`) khi giới hạn tần suất (NTF-UC01/BR-12). */
    private data class AccountResult(
        val code: String,
        val newCount: Int = 0,
        val notified: Int = 0,
        val maxLatencySec: Long = -1,
        val retryAfterMs: Long = 0,
    )

    /** Tối đa số phòng Chat đọc tin trong một lần kiểm, và số tin mỗi phòng: giữ lần kiểm ngắn. */
    private const val MAX_CHAT_SPACES = 15
    private const val MAX_CHAT_MESSAGES = 30

    /** Số phòng Chat đọc cùng lúc trong một tài khoản: đủ nhanh mà không mở quá nhiều request một lúc. */
    private const val CHAT_PARALLEL_SPACES = 5

    /** Tra tên người gửi không được giữ chân thông báo Chat quá lâu (NTF-UC01/BR-5). */
    private const val NAMES_TIMEOUT_MS = 6_000L

    /** Lùi mốc Chat một chút để không sót tin khi đồng hồ máy lệch với Google; tin trùng đã có SeenIds chặn. */
    private const val CHAT_SKEW_MS = 2 * 60_000L

    suspend fun run(context: Context, trigger: String, scheduledAt: Long = 0) {
        // Báo thức dự phòng và vòng lặp service có thể trùng lúc: lần đang chạy dở thì bỏ lần này
        if (!mutex.tryLock()) {
            RunLog.event(context, "busy", trigger)
            return
        }
        try {
            withContext(Dispatchers.IO) { runLocked(context, trigger, scheduledAt) }
        } finally {
            mutex.unlock()
        }
    }

    private suspend fun runLocked(context: Context, trigger: String, scheduledAt: Long) {
        val start = System.currentTimeMillis()
        val prefs = Prefs(context)
        val state = DeviceState.capture(context)
        // Cột "window" của nhật ký: day = trong giờ thông báo, night = ngoài giờ (chỉ có lần bấm tay)
        val day = prefs.schedule.isActive(LocalDateTime.now())
        val api = GmailApi(http)
        val seen = prefs.loadSeen()

        // Mọi tài khoản kiểm cùng lúc: tài khoản chậm (mạng chập chờn, nhiều phòng Chat) không làm trễ, cũng không
        // làm các tài khoản sau bị bỏ lượt (NTF-UC01/BR-9). Kết quả vẫn gom theo thứ tự tài khoản cho nhật ký.
        val runs = coroutineScope {
            prefs.accounts.mapIndexed { i, email ->
                val tag = "a${i + 1}"
                async {
                    withTimeoutOrNull(ACCOUNT_TIMEOUT_MS) {
                        checkOne(context, api, prefs, seen, state, email, tag, start, trigger)
                    } ?: AccountRun(listOf("$tag:${ResultText.TIMEOUT}"), AccountOutcome(email, ResultText.TIMEOUT))
                }
            }.awaitAll()
        }
        val results = runs.flatMap { it.results }
        val outcomes = runs.map { it.outcome }
        val newCount = runs.sumOf { it.newCount }
        val notified = runs.sumOf { it.notified }
        val maxLatency = runs.maxOfOrNull { it.maxLatencySec } ?: -1L
        // Lưu lần cuối khi mọi tài khoản đã xong, phòng khi một tài khoản không tới bước lưu của nó
        prefs.saveSeen(seen)

        val uid = Process.myUid()
        val last = prefs.lastRunAt
        prefs.lastRunAt = start
        prefs.lastSummary = RunSummary(start, trigger, outcomes)
        RunLog.write(
            context,
            mapOf(
                "event" to "run",
                "ts" to start,
                "scheduled_delay_s" to if (scheduledAt > 0) (start - scheduledAt) / 1000 else null,
                "gap_s" to if (last > 0) (start - last) / 1000 else null,
                "mode" to prefs.mode,
                "trigger" to trigger,
                "window" to if (day) "day" else "night",
                "screen" to if (state.screenOn) "on" else "off",
                "deep_idle" to state.deepIdle,
                "light_idle" to state.lightIdle,
                "power_save" to state.powerSave,
                "bucket" to state.bucket,
                "battery" to state.battery,
                "charging" to state.charging,
                "net" to state.net,
                "results" to results.joinToString(" "),
                "new" to newCount,
                "notified" to notified,
                "max_latency_s" to if (maxLatency >= 0) maxLatency else null,
                // Bộ đếm cộng dồn của app; lưu lượng mỗi ngày tính bằng hiệu giữa các dòng
                "rx" to TrafficStats.getUidRxBytes(uid),
                "tx" to TrafficStats.getUidTxBytes(uid),
                "duration_ms" to System.currentTimeMillis() - start,
            ),
        )
        // App vừa kiểm được: bỏ cảnh báo lâu không kiểm được (NTF-UC01/BR-13)
        Notifier.cancelStale(context)
        StatusWidget.update(context)
        RunLog.pruneIfDue(context)
    }

    /** Kết quả kiểm một tài khoản (Gmail rồi Chat) trong một lần kiểm. */
    private class AccountRun(
        val results: List<String>,
        val outcome: AccountOutcome,
        val newCount: Int = 0,
        val notified: Int = 0,
        val maxLatencySec: Long = -1,
    )

    /** Kiểm một tài khoản: Gmail rồi Chat (nếu là Workspace); lỗi của tài khoản này không lan sang tài khoản khác. */
    private suspend fun checkOne(
        context: Context,
        api: GmailApi,
        prefs: Prefs,
        seen: SeenIds,
        state: DeviceState,
        email: String,
        tag: String,
        start: Long,
        trigger: String,
    ): AccountRun {
        if (ResultText.skipBlocked(prefs.adminBlocked(email), trigger)) {
            return AccountRun(listOf("$tag:admin_skip"), AccountOutcome(email, ResultText.ADMIN_BLOCKED))
        }
        val results = mutableListOf<String>()
        val gmailSource = prefs.gmailSource(email)
        val r = if (SyncRules.skipBackoff(prefs.backoffUntil(gmailSource), System.currentTimeMillis(), trigger)) {
            AccountResult(ResultText.BACKOFF)
        } else {
            try {
                checkAccount(context, api, prefs, seen, email)
            } catch (e: GmailApi.HttpError) {
                AccountResult(ResultText.httpResult(e.code, e.reason), retryAfterMs = e.retryAfterMs)
            } catch (e: java.io.IOException) {
                AccountResult(if (state.net == "none") "no_net" else "io_${e.javaClass.simpleName}")
            } catch (e: Exception) {
                // Một tài khoản lỗi không làm dừng các tài khoản khác (NTF-UC01/BR-9)
                AccountResult("err_${e.javaClass.simpleName}")
            }
        }
        results.add("$tag:${r.code}")
        trackAdminBlock(context, prefs, email, r.code, trigger)
        trackBackoff(prefs, gmailSource, r)

        // Chat chỉ có ở tài khoản Workspace; lỗi Chat không ảnh hưởng phần Gmail (NTF-UC01/BR-9)
        var chat = AccountResult("")
        if (ChatFilter.isWorkspace(email)) {
            val chatSource = prefs.chatSource(email)
            chat = when {
                System.currentTimeMillis() - start > TIME_BUDGET_MS -> AccountResult("skip_time")
                ResultText.skipBlocked(prefs.chatBlocked(email), trigger) -> AccountResult(ResultText.CHAT_BLOCKED)
                SyncRules.skipBackoff(prefs.backoffUntil(chatSource), System.currentTimeMillis(), trigger) ->
                    AccountResult(ResultText.BACKOFF)
                else -> try {
                    checkChat(context, prefs, seen, email)
                } catch (e: GmailApi.HttpError) {
                    AccountResult(ResultText.chatHttpResult(e.code, e.reason), retryAfterMs = e.retryAfterMs)
                } catch (e: java.io.IOException) {
                    AccountResult(if (state.net == "none") "no_net" else "io_${e.javaClass.simpleName}")
                } catch (e: Exception) {
                    AccountResult("err_${e.javaClass.simpleName}")
                }
            }
            results.add("${tag}c:${chat.code}")
            trackChatBlock(context, prefs, email, chat.code, trigger)
            trackBackoff(prefs, chatSource, chat)
        }
        return AccountRun(
            results,
            AccountOutcome(email, r.code, r.newCount, r.notified, chat.code, chat.notified),
            r.newCount + chat.newCount,
            r.notified + chat.notified,
            r.maxLatencySec,
        )
    }

    /**
     * Google giới hạn tần suất hoặc máy chủ lỗi: giãn lần tự kiểm sau của nguồn này (2, 4, 8… tối đa 30 phút), để
     * không gọi dồn dập làm tốn pin, dữ liệu và kéo dài giới hạn. Kiểm được bình thường thì về chu kỳ cũ; lỗi khác
     * (mạng…) không đổi trạng thái giãn (NTF-UC01/BR-12).
     */
    private fun trackBackoff(prefs: Prefs, source: String, r: AccountResult) {
        when {
            SyncRules.isThrottle(r.code) -> {
                val failures = prefs.backoffFailures(source) + 1
                prefs.setBackoff(source, System.currentTimeMillis() + SyncRules.backoffMs(failures, r.retryAfterMs), failures)
            }
            !ResultText.isProblem(r.code) -> prefs.clearBackoff(source)
        }
    }

    /**
     * Bị IT chặn: đặt cờ (các lần tự kiểm sau bỏ qua tài khoản này) và báo bằng thông báo hệ thống. Lần thử lại
     * thành công thì bỏ cờ và gỡ thông báo; lỗi khác (mạng…) không đủ để coi là hết bị chặn (NTF-UC01/BR-10).
     */
    private fun trackAdminBlock(context: Context, prefs: Prefs, email: String, code: String, trigger: String) {
        val blocked = prefs.adminBlocked(email)
        if (code == ResultText.ADMIN_BLOCKED) {
            prefs.setAdminBlocked(email, true)
            if (ResultText.notifyBlocked(blocked, trigger)) Notifier.adminBlocked(context, email)
        } else if (blocked && !ResultText.isProblem(code)) {
            prefs.setAdminBlocked(email, false)
            Notifier.cancelAdminBlocked(context, email)
        }
    }

    /** Như [trackAdminBlock], cho phần Chat của tài khoản. */
    private fun trackChatBlock(context: Context, prefs: Prefs, email: String, code: String, trigger: String) {
        val blocked = prefs.chatBlocked(email)
        if (code == ResultText.CHAT_BLOCKED) {
            prefs.setChatBlocked(email, true)
            if (ResultText.notifyBlocked(blocked, trigger)) Notifier.adminBlocked(context, email, chat = true)
        } else if (blocked && !ResultText.isProblem(code)) {
            prefs.setChatBlocked(email, false)
            Notifier.cancelAdminBlocked(context, email, chat = true)
        }
    }

    /**
     * Tin cần báo của một phòng Chat: lọc theo cài đặt thông báo, tắt tiếng, mốc đã đọc, bỏ tin đã báo (NTF-UC01/BR-4).
     * Chưa ghi "đã báo": bên gọi ghi khi mọi phòng đã đọc xong. Không đọc được cài đặt hay mốc đã đọc thì vẫn xét tin,
     * thà báo thừa còn hơn sót.
     */
    private fun chatSpace(
        api: ChatApi,
        token: String,
        space: ChatApi.Space,
        since: Long,
        me: String?,
        seen: SeenIds,
        email: String,
    ): List<Pair<ChatApi.Space, ChatApi.Message>> {
        val setting = try {
            api.setting(token, space.name)
        } catch (e: GmailApi.HttpError) {
            ChatApi.Setting(null, false)
        }
        if (setting.muted || (setting.level == ChatFilter.OFF && space.type != ChatFilter.DM)) return emptyList()
        val readUpTo = try {
            api.readUpTo(token, space.name)
        } catch (e: GmailApi.HttpError) {
            0L
        }
        val after = maxOf(since - CHAT_SKEW_MS, readUpTo)
        return api.messages(token, space, after, MAX_CHAT_MESSAGES)
            .filter { ChatFilter.shouldNotify(it.msg, setting.level, setting.muted, me, readUpTo) }
            .filter { "$email|${it.msg.name}" !in seen }
            .map { space to it }
    }

    /**
     * Tin Google Chat mới của một tài khoản Workspace (NTF-UC01/BR-4). Chỉ đọc tin ở phòng có hoạt động sau mốc;
     * mỗi phòng lọc theo cài đặt thông báo, tắt tiếng và mốc đã đọc của người dùng.
     */
    private suspend fun checkChat(context: Context, prefs: Prefs, seen: SeenIds, email: String): AccountResult {
        val token = when (val t = GoogleAuth.silentToken(context, email, GoogleAuth.CHAT)) {
            is GoogleAuth.Token.Ok -> t.accessToken
            // Quyền Chat cấp trong app (popup tài khoản ở tab Tổng quan); không báo thông báo hệ thống vì Gmail vẫn chạy
            is GoogleAuth.Token.NeedsUi -> return AccountResult(ResultText.CHAT_GRANT)
            is GoogleAuth.Token.Failed -> return AccountResult("auth_${t.reason}")
        }
        val api = ChatApi(http)
        val checkStart = System.currentTimeMillis()
        val spaces = try {
            api.spaces(token)
        } catch (e: GmailApi.HttpError) {
            if (e.code == 401) GoogleAuth.clearToken(context, token)
            throw e
        }

        // Lần đầu chỉ lấy mốc, không báo dồn tin cũ (NTF-UC01/BR-8)
        val since = prefs.chatSince(email)
        if (since == null) {
            prefs.setChatSince(email, checkStart)
            return AccountResult("init")
        }
        // Thông báo Chat đang tắt: chưa xét tin, giữ mốc để cho phép lại thì báo đủ (NTF-UC01/BR-7)
        if (!Notifier.channelOn(context, Notifier.CH_CHAT)) return AccountResult(ResultText.NOTIFY_OFF)

        val active = spaces.filter { it.lastActiveMs > since }.sortedByDescending { it.lastActiveMs }.take(MAX_CHAT_SPACES)
        // Tên thành viên của chính mình (để nhận ra tin mình gửi, lời nhắc mình): tìm một lần rồi nhớ, trước khi đọc
        // các phòng cùng lúc
        var me = prefs.chatMe(email)
        for (space in active) {
            if (me != null) break
            me = try {
                api.myName(token, space.name, email)
            } catch (e: GmailApi.HttpError) {
                null
            }
            me?.let { prefs.setChatMe(email, it) }
        }
        // Đọc các phòng cùng lúc (giới hạn số phòng một lúc): tài khoản nhiều phòng không bị quá ngân sách thời gian
        // rồi dời phần Chat sang lần sau (NTF-UC01/BR-4). Kết quả giữ thứ tự phòng mới hoạt động trước.
        val myName = me
        val gate = Semaphore(CHAT_PARALLEL_SPACES)
        val found = coroutineScope {
            active.map { space ->
                async {
                    gate.withPermit { chatSpace(api, token, space, since, myName, seen, email) }
                }
            }.awaitAll().flatten()
        }
        // Tra tên người gửi trước khi ghi "đã báo": app bị giết giữa lúc tra thì lần sau vẫn báo đủ (NTF-UC01/BR-5, BR-7)
        val names = senderNames(context, prefs, email, found.map { (_, m) -> m.msg.sender })
        // Ghi "đã báo" khi mọi phòng đã đọc được, ngay trước khi phát: một phòng lỗi thì cả lần này không ghi gì, lần
        // sau đọc lại đủ (NTF-UC01/BR-7)
        val toNotify = found.filter { (_, m) -> seen.add("$email|${m.msg.name}") }
        val newCount = toNotify.size
        prefs.saveSeen(seen)
        prefs.setChatSince(email, checkStart)
        val notified = Notifier.chats(context, email, toNotify, names)
        return AccountResult("ok", newCount, notified)
    }

    /**
     * Tên người gửi tin Chat (NTF-UC01/BR-5): người đã tra thì lấy từ bộ nhớ, người mới thì tra People API. Chưa cấp
     * quyền danh bạ, IT chặn, lỗi mạng hay quá [NAMES_TIMEOUT_MS] thì trả phần đã nhớ: thông báo thiếu tên chứ không
     * hỏng lần kiểm. Nhật ký chỉ ghi mã lỗi, không ghi tên.
     */
    private suspend fun senderNames(context: Context, prefs: Prefs, email: String, senders: List<String>): Map<String, String> {
        val known = prefs.chatNames(email)
        val missing = senders.filter { it !in known && PeopleApi.personName(it) != null }.distinct()
        if (missing.isEmpty()) return known
        val found = withTimeoutOrNull(NAMES_TIMEOUT_MS) {
            val token = (GoogleAuth.silentToken(context, email, GoogleAuth.CHAT_NAMES) as? GoogleAuth.Token.Ok)
                ?.accessToken ?: return@withTimeoutOrNull null
            try {
                runInterruptible(Dispatchers.IO) { PeopleApi(http).names(token, missing) }
            } catch (e: GmailApi.HttpError) {
                if (e.code == 401) GoogleAuth.clearToken(context, token)
                RunLog.event(context, "chat_names_error", "code=${e.code} reason=${e.reason ?: ""}")
                null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Mạng, đọc kết quả lỗi: lần sau tra lại
                RunLog.event(context, "chat_names_error", e.javaClass.simpleName)
                null
            }
        } ?: return known
        prefs.addChatNames(email, found)
        return known + found
    }

    private suspend fun checkAccount(context: Context, api: GmailApi, prefs: Prefs, seen: SeenIds, email: String): AccountResult {
        val token = when (val t = GoogleAuth.silentToken(context, email)) {
            is GoogleAuth.Token.Ok -> t.accessToken
            is GoogleAuth.Token.NeedsUi -> {
                if (!prefs.needsReauth(email)) {
                    prefs.setNeedsReauth(email, true)
                    Notifier.reauth(context, email)
                }
                return AccountResult("auth_ui")
            }
            is GoogleAuth.Token.Failed -> return AccountResult("auth_${t.reason}")
        }
        prefs.setNeedsReauth(email, false)

        // Lần đầu chỉ lấy mốc, không báo thư cũ (NTF-UC01/BR-8)
        val startId = prefs.historyId(email)
        if (startId == null) {
            prefs.setHistoryId(email, api.profile(token).historyId)
            return AccountResult("init")
        }
        // Thông báo thư đang tắt: chưa xét thư, không dời mốc. Nếu xét thì thư bị ghi "đã báo" mà người dùng không
        // thấy, cho phép lại cũng không báo nữa (NTF-UC01/BR-7)
        if (!Notifier.channelOn(context, Notifier.CH_MAIL)) return AccountResult(ResultText.NOTIFY_OFF)

        val history = try {
            api.history(token, startId)
        } catch (e: GmailApi.HttpError) {
            when (e.code) {
                // Mốc hết hạn: lấy mốc mới, không báo dồn thư trong khoảng bị mất, nhưng nói để người dùng tự xem (BR-8)
                404 -> {
                    prefs.setHistoryId(email, api.profile(token).historyId)
                    Notifier.resynced(context, email)
                    return AccountResult("resync")
                }
                401 -> GoogleAuth.clearToken(context, token)
            }
            throw e
        }

        var maxLatency = -1L
        val candidates = mutableListOf<GmailApi.Meta>()
        val fresh = history.messageIds.filter { "$email|$it" !in seen }
        // Quá nhiều thư một lần (vd sau khi mất mạng lâu): báo từng thư cho các thư mới nhất, phần còn lại báo chung
        // một thông báo, vì mốc vẫn dời qua chúng (NTF-UC01/BR-11)
        val more = SyncRules.overflow(fresh.size)
        for (id in SyncRules.newest(fresh)) {
            val meta = try {
                api.meta(token, id)
            } catch (e: GmailApi.HttpError) {
                if (e.code == 404) continue // thư đã bị xoá trước khi kịp đọc metadata
                throw e
            }
            if (!MailFilter.shouldNotify(meta.labelIds)) continue
            candidates.add(meta)
        }
        // Ghi "đã báo" khi đã đọc được metadata của mọi thư, ngay trước khi phát: app bị giết giữa chừng thì thà sót
        // một thông báo còn hơn báo lặp; một thư lỗi giữa chừng thì cả lần này không ghi gì, mốc không dời, lần sau
        // đọc lại đủ (BR-7)
        val toNotify = candidates.filter { seen.add("$email|${it.id}") }
        prefs.saveSeen(seen)
        // Nhiều thư một lúc (vd thư đến trong giờ nghỉ) thì báo gộp, chỉ kêu một lần (NTF-UC01/BR-1)
        val notified = Notifier.mails(context, email, toNotify)
        Notifier.moreMails(context, email, more, alert = notified == 0)
        if (notified > 0) {
            toNotify.filter { it.internalDate > 0 }.forEach {
                maxLatency = maxOf(maxLatency, (System.currentTimeMillis() - it.internalDate) / 1000)
            }
        }
        // Chỉ dời mốc sau khi đã xử lý xong các thư của lần này
        prefs.setHistoryId(email, history.historyId)
        return AccountResult("ok", fresh.size, notified, maxLatency)
    }
}
