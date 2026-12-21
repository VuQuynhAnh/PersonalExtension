package com.personalextension.gmail

/**
 * Chữ trên thông báo tin Google Chat (NTF-UC01/BR-5). Tin Chat là tin của từng người nên người gửi phải thấy ngay:
 * - tin nhắn riêng: tiêu đề là tên người gửi, dòng chính là nội dung;
 * - phòng, nhóm chat: tiêu đề là tên phòng (nhóm chat không đặt tên thì "Nhóm chat"), dòng chính "Người gửi: nội dung";
 * - chưa tra được tên người gửi: tin nhắn riêng ghi "Tin nhắn riêng", phòng chỉ hiện nội dung — vẫn báo, vì ưu tiên
 *   phát được thông báo.
 */
object ChatText {
    /** Số ký tự nội dung tối đa trên thông báo (đồng hồ chỉ hiện vài dòng). */
    const val MAX_TEXT = 300

    data class Shown(val title: String, val text: String)

    fun shown(spaceType: String, spaceTitle: String, sender: String?, text: String): Shown {
        val name = sender?.trim()?.takeIf { it.isNotEmpty() }
        val body = text.trim().ifEmpty { "(tin có tệp, thẻ hoặc hình)" }
        if (spaceType == ChatFilter.DM) return Shown(name ?: "Tin nhắn riêng", body.take(MAX_TEXT))
        val room = spaceTitle.trim().ifEmpty { "Nhóm chat" }
        return Shown(room, (if (name != null) "$name: $body" else body).take(MAX_TEXT))
    }
}
