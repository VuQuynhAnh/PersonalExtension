package com.personalextension.gmail

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Chữ trên thông báo tin Google Chat (NTF-UC01/BR-5). */
class ChatTextTest {
    @Test
    fun `tin nhắn riêng lấy người gửi làm tiêu đề`() {
        val s = ChatText.shown(ChatFilter.DM, "", "Nguyễn Văn A", "Chiều nay họp nhé")
        assertEquals("Nguyễn Văn A", s.title)
        assertEquals("Chiều nay họp nhé", s.text)
    }

    @Test
    fun `phòng lấy tên phòng làm tiêu đề, dòng chính có người gửi`() {
        val s = ChatText.shown(ChatFilter.SPACE, "Nhóm Dự án", "Nguyễn Văn A", "Họp lúc 3h")
        assertEquals("Nhóm Dự án", s.title)
        assertEquals("Nguyễn Văn A: Họp lúc 3h", s.text)
    }

    @Test
    fun `nhóm chat không có tên thì ghi Nhóm chat`() {
        val s = ChatText.shown("GROUP_CHAT", "  ", "Trần B", "Ok")
        assertEquals("Nhóm chat", s.title)
        assertEquals("Trần B: Ok", s.text)
    }

    @Test
    fun `chưa tra được tên người gửi vẫn báo như cũ`() {
        assertEquals(ChatText.Shown("Tin nhắn riêng", "Chào"), ChatText.shown(ChatFilter.DM, "", null, "Chào"))
        assertEquals(ChatText.Shown("Nhóm Dự án", "Chào"), ChatText.shown(ChatFilter.SPACE, "Nhóm Dự án", " ", "Chào"))
    }

    @Test
    fun `tin không có chữ thì ghi loại tin`() {
        val s = ChatText.shown(ChatFilter.SPACE, "Nhóm Dự án", "Trần B", "   ")
        assertEquals("Trần B: (tin có tệp, thẻ hoặc hình)", s.text)
    }

    @Test
    fun `nội dung dài bị cắt`() {
        val s = ChatText.shown(ChatFilter.DM, "", "Trần B", "x".repeat(500))
        assertEquals(ChatText.MAX_TEXT, s.text.length)
    }

    @Test
    fun `mã người dùng Chat đổi sang mã của People API`() {
        assertEquals("people/123", PeopleApi.personName("users/123"))
        assertEquals("users/123", PeopleApi.userName("people/123"))
        assertNull(PeopleApi.personName("users/"))
        assertNull(PeopleApi.personName("users/all"))
        assertNull(PeopleApi.personName(""))
        assertNull(PeopleApi.userName("people/me"))
    }
}
