package com.personalextension.gmail

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.provider.Settings
import java.time.LocalDateTime

object Notifier {
    const val CH_MAIL = "mail"
    const val CH_CHAT = "chat"
    private const val CHAT_PACKAGE = "com.google.android.apps.dynamite"
    private const val TAG_CHAT = "chat"
    private const val TAG_CHAT_SUMMARY = "chat-summary"
    private const val CH_STATUS = "status"
    const val SERVICE_ID = 1
    private const val GMAIL_PACKAGE = "com.google.android.gm"
    private const val CHROME_PACKAGE = "com.android.chrome"
    private const val TAG_MAIL = "mail"
    private const val TAG_SUMMARY = "mail-summary"
    private const val TAG_BLOCKED = "admin-blocked"
    private const val TAG_MORE = "mail-more"
    private const val TAG_RESYNC = "resync"
    private const val TAG_STALE = "stale"

    /** Màu nhấn của app (xanh của icon), cho tên app và nút trên thông báo. */
    const val ACCENT = 0xFF1A73E8.toInt()

    /** Bảng màu ảnh đại diện người gửi: đủ tương phản với chữ trắng. */
    private val AVATAR_COLORS = intArrayOf(
        0xFF1A73E8.toInt(), 0xFFD93025.toInt(), 0xFF188038.toInt(),
        0xFFE37400.toInt(), 0xFF9334E6.toInt(), 0xFF007B83.toInt(),
    )

    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH_MAIL, "Thư mới", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Mỗi thư mới cần báo một thông báo"
                // Màn hình khoá theo cài đặt ẩn nội dung nhạy cảm của Android (NTF-UC01/BR-5)
                lockscreenVisibility = Notification.VISIBILITY_PRIVATE
            },
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_CHAT, "Tin Chat mới", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Tin Google Chat mới của tài khoản công ty"
                lockscreenVisibility = Notification.VISIBILITY_PRIVATE
            },
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_STATUS, "Trạng thái theo dõi", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Cần cấp lại quyền, dịch vụ nền đang chạy"
            },
        )
    }

    fun canPost(context: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /**
     * Thông báo của [channel] thực sự hiện được: có quyền, thông báo của app không bị tắt, kênh không bị tắt.
     * Chưa hiện được thì app chưa xét thư/tin của kênh đó, để không đánh dấu "đã báo" mà người dùng không thấy (NTF-UC01/BR-7).
     */
    fun channelOn(context: Context, channel: String): Boolean {
        if (!canPost(context)) return false
        val nm = context.getSystemService(NotificationManager::class.java)
        if (!nm.areNotificationsEnabled()) return false
        // Kênh chưa tạo (chưa mở app lần nào sau khi cài) thì lần phát đầu tạo với mức mặc định của app: coi như bật
        return nm.getNotificationChannel(channel)?.importance != NotificationManager.IMPORTANCE_NONE
    }

    /** Kênh [channel] bật nhưng im lặng: thông báo vẫn hiện trên điện thoại nhưng đồng hồ có thể không nhận (NTF-UC02/BR-2). */
    fun channelQuiet(context: Context, channel: String): Boolean {
        val importance = context.getSystemService(NotificationManager::class.java)
            .getNotificationChannel(channel)?.importance ?: return false
        return NotifyRules.quiet(importance)
    }

    /**
     * Trang cài đặt của một kênh ("Thư mới" mặc định): ColorOS thường tắt sẵn thông báo nổi và thông báo màn khoá
     * cho app mới cài.
     */
    fun channelSettingsIntent(context: Context, channel: String = CH_MAIL): Intent =
        Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            .putExtra(Settings.EXTRA_CHANNEL_ID, channel)

    /**
     * Thư mới vượt giới hạn của một lần kiểm (NTF-UC01/BR-11): các thư cũ hơn không báo từng thư mà gom vào một
     * thông báo trong nhóm thư của tài khoản. [alert]: kêu khi lần này không có thư lẻ nào được báo (các thư vừa lấy
     * đều bị lọc), còn không thì im vì thư lẻ / tóm tắt đã kêu.
     */
    fun moreMails(context: Context, email: String, count: Int, alert: Boolean) {
        if (count <= 0 || !canPost(context)) return
        val text = "Mở Gmail để xem; app chỉ báo riêng ${SyncRules.MAX_MAIL_PER_RUN} thư mới nhất mỗi lần kiểm."
        val n = Notification.Builder(context, CH_MAIL)
            .setSmallIcon(R.drawable.gmail_ic_notify)
            .setColor(ACCENT)
            .setContentTitle("Còn $count thư mới khác")
            .setContentText(text)
            .setSubText(email)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setCategory(Notification.CATEGORY_EMAIL)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setPublicVersion(publicVersion(context, "Có thư mới", email))
            .setGroup("mail:$email")
            .setGroupAlertBehavior(if (alert) Notification.GROUP_ALERT_ALL else Notification.GROUP_ALERT_SUMMARY)
            .setContentIntent(openPackage(context, "$email|more".hashCode(), true, GMAIL_PACKAGE))
            .setAutoCancel(true)
            .build()
        context.getSystemService(NotificationManager::class.java).notify(TAG_MORE, email.hashCode(), n)
    }

    /**
     * Mốc đồng bộ hết hạn (app lâu không kiểm được tài khoản): không báo dồn thư cũ nhưng nói để người dùng tự mở
     * Gmail xem, vì app không còn biết thư nào tới trong khoảng đó (NTF-UC01/BR-8).
     */
    fun resynced(context: Context, email: String) {
        if (!canPost(context)) return
        val n = Notification.Builder(context, CH_STATUS)
            .setSmallIcon(R.drawable.gmail_ic_notify)
            .setColor(ACCENT)
            .setContentTitle("Có thể đã bỏ lỡ thư")
            .setContentText(email)
            .setStyle(
                Notification.BigTextStyle().bigText(
                    "$email\nApp quá lâu không kiểm được tài khoản này nên Google không còn giữ danh sách thư mới " +
                        "trong khoảng đó. Mở Gmail để xem thư có thể đã bỏ lỡ; từ giờ app báo thư mới như thường.",
                ),
            )
            .setContentIntent(openPackage(context, "$email|resync".hashCode(), true, GMAIL_PACKAGE))
            .setAutoCancel(true)
            .build()
        context.getSystemService(NotificationManager::class.java).notify(TAG_RESYNC, email.hashCode(), n)
    }

    /**
     * Trong giờ thông báo đã [minutes] phút không có lần kiểm nào (NTF-UC01/BR-13): báo để người dùng biết thông báo
     * thư đang không đáng tin. Cập nhật cùng một thông báo, chỉ kêu lần đầu; lần kiểm kế tiếp gỡ đi.
     */
    fun stale(context: Context, minutes: Long) {
        if (!canPost(context)) return
        val n = Notification.Builder(context, CH_STATUS)
            .setSmallIcon(R.drawable.gmail_ic_notify)
            .setColor(ACCENT)
            .setContentTitle("Lâu chưa kiểm được thư")
            .setContentText("Đã $minutes phút app không kiểm được thư trong giờ thông báo")
            .setStyle(
                Notification.BigTextStyle().bigText(
                    "Đã $minutes phút app không kiểm được thư trong giờ thông báo, có thể hệ thống đang chặn chạy nền. " +
                        "Mở app → Tổng quan → Cần xử lý để đặt lại lịch kiểm; lặp lại thì xem tab Hướng dẫn → " +
                        "Giữ app chạy nền trên ColorOS.",
                ),
            )
            .setOnlyAlertOnce(true)
            .setContentIntent(openApp(context))
            .setAutoCancel(true)
            .build()
        context.getSystemService(NotificationManager::class.java).notify(TAG_STALE, 0, n)
    }

    fun cancelStale(context: Context) =
        context.getSystemService(NotificationManager::class.java).cancel(TAG_STALE, 0)

    /**
     * Báo các thư mới của một tài khoản trong một lần kiểm (NTF-UC01/BR-1, BR-5, BR-6):
     * - tiêu đề là tên người gửi, dòng chính là tiêu đề thư, mở rộng ra thì thấy thêm đoạn trích;
     * - thiếu người gửi hay tiêu đề vẫn báo, vì ưu tiên phát được thông báo;
     * - bấm vào mở app Gmail; Gmail Assistant không tự hiển thị nội dung;
     * - thư của cùng tài khoản gom thành nhóm. Nhiều thư một lúc (vd thư dồn trong giờ nghỉ) thì chỉ kêu một lần,
     *   bằng thông báo của thư mới nhất (phát sau cùng); các thư khác và thông báo tóm tắt "n thư mới" im lặng.
     * Trả về số thư đã báo (0 khi chưa có quyền thông báo).
     */
    fun mails(context: Context, email: String, metas: List<GmailApi.Meta>): Int {
        if (metas.isEmpty() || !canPost(context)) return 0
        val loud = NotifyRules.loudIndex(metas.map { it.internalDate })
        metas.withIndex().sortedBy { it.index == loud }.forEach { (i, m) ->
            post(context, email, m.id, m.from, m.subject, m.snippet, m.internalDate, silent = i != loud)
        }
        postSummary(context, email, chat = false)
        return metas.size
    }

    /**
     * Tin Google Chat mới của một tài khoản (NTF-UC01/BR-5): tin nhắn riêng lấy người gửi làm tiêu đề, phòng lấy tên
     * phòng làm tiêu đề và dòng chính "Người gửi: nội dung" ([ChatText]); [names] là tên theo mã người gửi, thiếu thì
     * báo như chưa biết tên. Nhiều tin một lần kiểm thì chỉ tin mới nhất kêu, như thư.
     * Trả về số tin đã báo (0 khi chưa có quyền thông báo).
     */
    fun chats(
        context: Context,
        email: String,
        items: List<Pair<ChatApi.Space, ChatApi.Message>>,
        names: Map<String, String>,
    ): Int {
        if (items.isEmpty() || !canPost(context)) return 0
        val nm = context.getSystemService(NotificationManager::class.java)
        val group = "chat:$email"
        val apps = chatApps(context)
        val loud = NotifyRules.loudIndex(items.map { (_, m) -> m.msg.createTimeMs })
        items.withIndex().sortedBy { it.index == loud }.forEach { (i, item) ->
            val (space, m) = item
            val (title, text) = ChatText.shown(space.type, space.title, names[m.msg.sender], m.text)
            val n = Notification.Builder(context, CH_CHAT)
                .setSmallIcon(R.drawable.gmail_ic_notify)
                .setColor(ACCENT)
                .setLargeIcon(avatar(context, title))
                .setContentTitle(title)
                .setContentText(text)
                .setSubText(email)
                .setStyle(Notification.BigTextStyle().setBigContentTitle(title).bigText(text))
                .setWhen(if (m.msg.createTimeMs > 0) m.msg.createTimeMs else System.currentTimeMillis())
                .setShowWhen(true)
                .setCategory(Notification.CATEGORY_MESSAGE)
                .setVisibility(Notification.VISIBILITY_PRIVATE)
                .setPublicVersion(publicVersion(context, "Có tin Chat mới", email))
                .setGroup(group)
                .setGroupAlertBehavior(if (i == loud) Notification.GROUP_ALERT_ALL else Notification.GROUP_ALERT_SUMMARY)
                .setContentIntent(openPackage(context, m.msg.name.hashCode(), false, *apps))
                .setAutoCancel(true)
                .build()
            nm.notify(TAG_CHAT, "$email|${m.msg.name}".hashCode(), n)
        }
        postSummary(context, email, chat = true)
        return items.size
    }

    /**
     * Thông báo thử với dữ liệu giả, để xem cách hiển thị và quyền thông báo mà không cần thư thật (NTF-UC02/BR-7).
     * Mỗi lần là một thông báo mới, không ghi đè lần trước: thông báo ghi đè chỉ là cập nhật, đồng hồ có thể không
     * nhận lại.
     */
    fun test(context: Context): Boolean = post(
        context,
        email = "thông báo thử",
        messageId = "test-${System.currentTimeMillis()}",
        from = "Người gửi thử <thu@example.com>",
        subject = "Đây là thông báo thử của Gmail Assistant",
        snippet = "Thấy thông báo này nổi lên đầu màn hình và trên màn khoá là cài đặt thông báo đã ổn.",
        receivedAt = System.currentTimeMillis(),
        silent = false,
    )

    private fun post(
        context: Context,
        email: String,
        messageId: String,
        from: String?,
        subject: String?,
        snippet: String?,
        receivedAt: Long,
        silent: Boolean,
    ): Boolean {
        if (!canPost(context)) return false
        val nm = context.getSystemService(NotificationManager::class.java)
        val sender = MailText.senderName(from) ?: "Người gửi không rõ"
        val title = subject?.takeIf { it.isNotBlank() } ?: "(không tiêu đề)"
        val excerpt = snippet?.let { MailText.decodeEntities(it).trim() }?.takeIf { it.isNotEmpty() }
        val group = "mail:$email"

        val n = Notification.Builder(context, CH_MAIL)
            .setSmallIcon(R.drawable.gmail_ic_notify)
            .setColor(ACCENT)
            .setLargeIcon(avatar(context, sender))
            .setContentTitle(sender)
            .setContentText(title)
            .setSubText(email)
            .setStyle(
                Notification.BigTextStyle()
                    .setBigContentTitle(sender)
                    .bigText(if (excerpt != null) "$title\n$excerpt" else title),
            )
            .setWhen(if (receivedAt > 0) receivedAt else System.currentTimeMillis())
            .setShowWhen(true)
            .setCategory(Notification.CATEGORY_EMAIL)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setPublicVersion(publicVersion(context, "Có thư mới", email))
            .setGroup(group)
            // Trong nhóm: thư lẻ im lặng khi báo gộp, để tóm tắt kêu thay
            .setGroupAlertBehavior(if (silent) Notification.GROUP_ALERT_SUMMARY else Notification.GROUP_ALERT_ALL)
            .setContentIntent(openPackage(context, messageId.hashCode(), true, GMAIL_PACKAGE))
            .setAutoCancel(true)
        MailText.webUrl(email, messageId)?.let { url ->
            val view = PendingIntent.getActivity(
                context, "$email|$messageId|web".hashCode(), browserIntent(context, url),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            n.addAction(Notification.Action.Builder(Icon.createWithResource(context, R.drawable.gmail_ic_notify), "Xem thư", view).build())
        }
        nm.notify(TAG_MAIL, "$email|$messageId".hashCode(), n.build())
        return true
    }

    /**
     * Các kiểu thông báo thử cho đồng hồ (NTF-UC02/BR-7). Từng thành phần đứng riêng đều tới được Band 10, nên các kiểu
     * cộng dồn: kiểu 1 tối giản, mỗi kiểu sau giữ mọi thành phần của kiểu trước và thêm một, kiểu cuối giống thư thật.
     * Kiểu đầu tiên không tới đồng hồ chỉ ra thành phần làm app đồng hồ bỏ thông báo. Tiêu đề ghi số kiểu để đối chiếu.
     */
    val WATCH_TESTS = listOf(
        "tối giản", "+ màu", "+ ảnh lớn", "+ dòng phụ", "+ chữ mở rộng", "+ loại email, giờ", "+ ẩn màn khoá", "+ nhóm, nút",
    )

    /** Phát kiểu thử thứ [index] trong [WATCH_TESTS]. */
    fun watchTest(context: Context, index: Int) {
        if (!canPost(context) || index !in WATCH_TESTS.indices) return
        val title = "Thử đồng hồ ${index + 1}/${WATCH_TESTS.size} · ${WATCH_TESTS[index]}"
        val text = "Thấy dòng này trên đồng hồ thì kiểu ${index + 1} chuyển được."
        val n = Notification.Builder(context, CH_MAIL)
            .setSmallIcon(R.drawable.gmail_ic_notify)
            .setContentTitle(title)
            .setContentText(text)
            .setAutoCancel(true)
            .setContentIntent(openApp(context))
            // Mặc định của Android đã là ẩn nội dung: kiểu tối giản phải đặt rõ là hiện
            .setVisibility(Notification.VISIBILITY_PUBLIC)
        if (index >= 1) n.setColor(ACCENT)
        if (index >= 2) n.setLargeIcon(avatar(context, "Thử"))
        if (index >= 3) n.setSubText("thông báo thử")
        if (index >= 4) n.setStyle(Notification.BigTextStyle().setBigContentTitle(title).bigText(text))
        if (index >= 5) n.setCategory(Notification.CATEGORY_EMAIL).setWhen(System.currentTimeMillis()).setShowWhen(true)
        if (index >= 6) n.setVisibility(Notification.VISIBILITY_PRIVATE)
            .setPublicVersion(publicVersion(context, "Có thư mới", "thông báo thử"))
        if (index >= 7) n.setGroup("mail:thông báo thử").setGroupAlertBehavior(Notification.GROUP_ALERT_ALL)
            .addAction(Notification.Action.Builder(Icon.createWithResource(context, R.drawable.gmail_ic_notify), "Xem thư", openApp(context)).build())
        // Kiểu cuối đã đủ mọi thành phần của thư thật (trừ nội dung thật)
        context.getSystemService(NotificationManager::class.java)
            .notify("watch-test", (System.currentTimeMillis() % Int.MAX_VALUE).toInt(), n.build())
    }

    /**
     * Từ hai thư (hoặc hai tin Chat) trở lên của một tài khoản: một thông báo tóm tắt "n thư mới" / "n tin Chat mới"
     * liệt kê từng dòng. Tóm tắt luôn im lặng: tiếng kêu nằm ở thông báo của thư/tin mới nhất, vì app đồng hồ thường bỏ
     * qua thông báo tóm tắt (NTF-UC01/BR-1).
     */
    private fun postSummary(context: Context, email: String, chat: Boolean) {
        val nm = context.getSystemService(NotificationManager::class.java)
        val group = (if (chat) "chat:" else "mail:") + email
        val tag = if (chat) TAG_CHAT else TAG_MAIL
        val channel = if (chat) CH_CHAT else CH_MAIL
        val items = nm.activeNotifications.filter {
            it.tag == tag && it.notification.group == group &&
                (it.notification.flags and Notification.FLAG_GROUP_SUMMARY) == 0
        }
        if (items.size < 2) return
        val style = Notification.InboxStyle().setSummaryText(email)
        items.sortedByDescending { it.notification.`when` }.take(6).forEach {
            val ex = it.notification.extras
            style.addLine("${ex.getCharSequence(Notification.EXTRA_TITLE) ?: ""}  ${ex.getCharSequence(Notification.EXTRA_TEXT) ?: ""}")
        }
        val text = "${items.size} " + (if (chat) "tin Chat mới" else "thư mới")
        val apps = if (chat) chatApps(context) else arrayOf(GMAIL_PACKAGE)
        val summary = Notification.Builder(context, channel)
            .setSmallIcon(R.drawable.gmail_ic_notify)
            .setColor(ACCENT)
            .setContentTitle(text)
            .setContentText(email)
            .setSubText(email)
            .setStyle(style)
            .setCategory(if (chat) Notification.CATEGORY_MESSAGE else Notification.CATEGORY_EMAIL)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setPublicVersion(publicVersion(context, text, email))
            .setGroup(group)
            .setGroupSummary(true)
            .setGroupAlertBehavior(Notification.GROUP_ALERT_CHILDREN)
            .setContentIntent(openPackage(context, group.hashCode(), !chat, *apps))
            .setAutoCancel(true)
            .build()
        nm.notify(if (chat) TAG_CHAT_SUMMARY else TAG_SUMMARY, email.hashCode(), summary)
    }

    /** Bản hiện trên màn khoá khi Android ẩn nội dung nhạy cảm: không lộ người gửi hay tiêu đề. */
    private fun publicVersion(context: Context, title: String, email: String): Notification =
        Notification.Builder(context, CH_MAIL)
            .setSmallIcon(R.drawable.gmail_ic_notify)
            .setColor(ACCENT)
            .setContentTitle(title)
            .setContentText(email)
            .build()

    /** Ảnh đại diện tròn có chữ cái đầu của người gửi, màu cố định theo người gửi. */
    private fun avatar(context: Context, name: String): Icon {
        val size = (48 * context.resources.displayMetrics.density).toInt().coerceAtLeast(48)
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = AVATAR_COLORS[MailText.colorIndex(name, AVATAR_COLORS.size)]
        canvas.drawCircle(size / 2f, size / 2f, size / 2f, paint)
        paint.color = Color.WHITE
        paint.textSize = size * 0.45f
        paint.textAlign = Paint.Align.CENTER
        paint.typeface = Typeface.DEFAULT_BOLD
        val baseline = size / 2f - (paint.descent() + paint.ascent()) / 2f
        canvas.drawText(MailText.initial(name), size / 2f, baseline, paint)
        return Icon.createWithBitmap(bmp)
    }

    /** App mở khi bấm thông báo tin Chat, theo cài đặt; máy không có app đã chọn thì mở app còn lại (NTF-UC01/BR-6). */
    private fun chatApps(context: Context): Array<String> =
        if (Prefs(context).chatOpensGmail) arrayOf(GMAIL_PACKAGE, CHAT_PACKAGE) else arrayOf(CHAT_PACKAGE, GMAIL_PACKAGE)

    /**
     * Mở app đầu tiên trong [pkgs] có trên máy (NTF-UC01/BR-6); không có app nào thì mở Gmail Assistant.
     * [fresh]: mở app từ đầu (bỏ màn đang xem dở) để Gmail hiện danh sách thư có thư mới trên cùng, thay vì mở lại
     * thư người dùng xem lần trước.
     */
    private fun openPackage(context: Context, requestCode: Int, fresh: Boolean, vararg pkgs: String): PendingIntent {
        val open = pkgs.firstNotNullOfOrNull { context.packageManager.getLaunchIntentForPackage(it) }
            ?.apply { if (fresh) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK) }
            ?: Intent(context, MainActivity::class.java)
        return PendingIntent.getActivity(
            context, requestCode, open,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    /**
     * Mở link Gmail web bằng trình duyệt (NTF-UC01/BR-6). Phải chỉ đích danh trình duyệt: để Android tự chọn thì link
     * mail.google.com bị chuyển sang app Gmail và app chỉ mở hộp thư đến. Dùng trình duyệt mặc định; chưa chọn mặc
     * định thì Chrome; không có cả hai thì để Android chọn.
     */
    private fun browserIntent(context: Context, url: String): Intent {
        val pm = context.packageManager
        val probe = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")).addCategory(Intent.CATEGORY_BROWSABLE)
        val default = pm.resolveActivity(probe, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
            // "android" là hộp chọn app khi chưa có trình duyệt mặc định
            ?.takeIf { it != "android" && it != GMAIL_PACKAGE }
        val browser = default ?: CHROME_PACKAGE.takeIf { pm.getLaunchIntentForPackage(it) != null }
        return Intent(Intent.ACTION_VIEW, Uri.parse(url))
            .addCategory(Intent.CATEGORY_BROWSABLE)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .apply { if (browser != null) setPackage(browser) }
    }

    /** Tài khoản cần cấp lại quyền: chỉ làm được trong app, nên báo một lần để người dùng mở app. */
    fun reauth(context: Context, email: String) {
        if (!canPost(context)) return
        val n = Notification.Builder(context, CH_STATUS)
            .setSmallIcon(R.drawable.gmail_ic_notify)
            .setColor(ACCENT)
            .setContentTitle("Cần cấp lại quyền đọc thư")
            .setContentText(email)
            .setStyle(Notification.BigTextStyle().bigText("$email\nMở Personal Extension → Gmail Assistant → Tổng quan → bấm tài khoản → Cấp lại quyền Gmail."))
            .setContentIntent(openApp(context))
            .setAutoCancel(true)
            .build()
        context.getSystemService(NotificationManager::class.java).notify("reauth", email.hashCode(), n)
    }

    /**
     * IT công ty chặn app đọc Gmail ([chat] `false`) hoặc Google Chat ([chat] `true`) của tài khoản: báo để người dùng
     * biết vì sao không còn thông báo (NTF-UC01/BR-10).
     */
    fun adminBlocked(context: Context, email: String, chat: Boolean = false) {
        if (!canPost(context)) return
        val what = if (chat) "Google Chat" else "Gmail"
        val n = Notification.Builder(context, CH_STATUS)
            .setSmallIcon(R.drawable.gmail_ic_notify)
            .setColor(ACCENT)
            .setContentTitle(if (chat) "Google từ chối đọc Chat (thường do IT chặn)" else "IT công ty đã chặn quyền đọc thư")
            .setContentText(email)
            .setStyle(
                Notification.BigTextStyle().bigText(
                    "$email\nQuản trị viên Google Workspace không cho app đọc $what của tài khoản này, chỉ IT mở lại được. " +
                        "App đã ngừng tự kiểm $what của tài khoản này; bấm Kiểm ngay trong app để thử lại.",
                ),
            )
            .setContentIntent(openApp(context))
            .setAutoCancel(true)
            .build()
        context.getSystemService(NotificationManager::class.java).notify(blockedTag(chat), email.hashCode(), n)
    }

    fun cancelAdminBlocked(context: Context, email: String, chat: Boolean = false) =
        context.getSystemService(NotificationManager::class.java).cancel(blockedTag(chat), email.hashCode())

    private fun blockedTag(chat: Boolean) = if (chat) "$TAG_BLOCKED-chat" else TAG_BLOCKED

    /** Thông báo thường trực bắt buộc của dịch vụ nền trong giờ thông báo (chế độ B). */
    fun serviceNotification(context: Context): Notification =
        Notification.Builder(context, CH_STATUS)
            .setSmallIcon(R.drawable.gmail_ic_notify)
            .setColor(ACCENT)
            .setContentTitle("Đang theo dõi thư")
            .setContentText(serviceText(context))
            .setShowWhen(false)
            .setContentIntent(openApp(context))
            .setOngoing(true)
            .build()

    private fun serviceText(context: Context): String {
        val prefs = Prefs(context)
        val end = prefs.schedule.currentEnd(LocalDateTime.now())
        val until = if (end != null) " tới %02d:%02d".format(end.hour, end.minute) else ""
        return "Kiểm mỗi ${prefs.dayMinutes} phút$until"
    }

    private fun openApp(context: Context): PendingIntent = PendingIntent.getActivity(
        context, 0, Intent(context, MainActivity::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
}
