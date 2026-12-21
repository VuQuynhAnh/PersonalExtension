package com.personalextension.gmail

import android.accounts.Account
import android.app.PendingIntent
import android.content.Context
import com.google.android.gms.auth.GoogleAuthUtil
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Lấy quyền đọc Gmail qua Google Play services (AuthorizationClient), gắn với tài khoản Google đã có trên máy.
 * App chỉ nhận access token ngắn hạn; quyền lâu dài do Play services giữ, nên app không lưu bí mật nào.
 */
object GoogleAuth {
    /** Chỉ quyền đọc: không gửi, sửa hay xoá thư. */
    const val GMAIL_READONLY = "https://www.googleapis.com/auth/gmail.readonly"

    val GMAIL = listOf(GMAIL_READONLY)

    /**
     * Quyền đọc Google Chat (chỉ tài khoản Workspace): danh sách phòng, tin, mình là thành viên nào,
     * cài đặt thông báo và mốc đã đọc của từng phòng. Xin riêng với Gmail: chưa cấp quyền Chat thì Gmail vẫn chạy.
     */
    val CHAT = listOf(
        "https://www.googleapis.com/auth/chat.spaces.readonly",
        "https://www.googleapis.com/auth/chat.messages.readonly",
        "https://www.googleapis.com/auth/chat.memberships.readonly",
        "https://www.googleapis.com/auth/chat.users.spacesettings",
        "https://www.googleapis.com/auth/chat.users.readstate.readonly",
    )

    /**
     * Quyền chỉ đọc danh bạ công ty, để thông báo Chat hiện tên người gửi (NTF-UC01/BR-5). Xin cùng màn đồng ý với
     * [CHAT] nhưng lấy token riêng: chưa cấp hay IT chặn quyền này thì Chat vẫn báo, chỉ thiếu tên người gửi.
     */
    val CHAT_NAMES = listOf("https://www.googleapis.com/auth/directory.readonly")

    sealed class Token {
        data class Ok(val accessToken: String) : Token()
        /** Cần người dùng thao tác (đồng ý lại, chọn tài khoản…): không làm được từ nền. */
        data class NeedsUi(val pendingIntent: PendingIntent?) : Token()
        data class Failed(val reason: String) : Token()
    }

    private fun request(email: String, scopes: List<String>): AuthorizationRequest = AuthorizationRequest.builder()
        .setRequestedScopes(scopes.map { Scope(it) })
        .setAccount(Account(email, "com.google"))
        .build()

    suspend fun authorize(context: Context, email: String, scopes: List<String> = GMAIL): AuthorizationResult =
        Identity.getAuthorizationClient(context).authorize(request(email, scopes)).await()

    /**
     * Play services có lúc không trả lời (hay gặp khi máy hạn chế Play services chạy nền): quá ngần này thì bỏ lần lấy
     * token, để lần kiểm không treo mãi và chặn mọi lần kiểm sau (NTF-UC01/BR-13).
     */
    private const val TOKEN_TIMEOUT_MS = 15_000L

    /**
     * Lấy token không mở giao diện; dùng được từ nền khi người dùng đã đồng ý trước đó. Play services quá
     * [TOKEN_TIMEOUT_MS] không trả lời thì `Failed("timeout")` (mã kết quả [ResultText.AUTH_TIMEOUT]).
     */
    suspend fun silentToken(context: Context, email: String, scopes: List<String> = GMAIL): Token = try {
        val result = withTimeoutOrNull(TOKEN_TIMEOUT_MS) { authorize(context, email, scopes) }
        val token = result?.accessToken
        when {
            result == null -> Token.Failed("timeout")
            result.hasResolution() -> Token.NeedsUi(result.pendingIntent)
            token != null -> Token.Ok(token)
            else -> Token.Failed("no_token")
        }
    } catch (e: Exception) {
        Token.Failed(e.javaClass.simpleName)
    }

    /** Bỏ token Google trả 401 khỏi bộ nhớ đệm của Play services để lần sau lấy token mới. */
    suspend fun clearToken(context: Context, token: String) = withContext(Dispatchers.IO) {
        try {
            GoogleAuthUtil.clearToken(context, token)
        } catch (e: Exception) {
            // Không xoá được thì lần sau Google vẫn trả 401 và lại vào đây; không chặn lần kiểm
        }
    }
}
