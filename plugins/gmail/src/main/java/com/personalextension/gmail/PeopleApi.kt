package com.personalextension.gmail

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

/**
 * Tra tên hiển thị của người gửi tin Google Chat qua People API, quyền chỉ đọc danh bạ công ty (NTF-UC01/BR-5):
 * Chat API đọc bằng quyền người dùng chỉ trả mã người gửi (`users/<id>`), không trả tên; mã đó trùng `people/<id>`.
 * Lỗi HTTP ném [GmailApi.HttpError]. Tên chỉ để hiện trên thông báo, không ghi nhật ký.
 */
class PeopleApi(private val http: OkHttpClient) {
    /** Tên theo mã người dùng Chat; người không có trong danh bạ (vd người ngoài công ty) không có trong kết quả. */
    fun names(token: String, users: Collection<String>): Map<String, String> {
        val people = users.mapNotNull { personName(it) }.distinct().take(MAX_BATCH)
        if (people.isEmpty()) return emptyMap()
        val url = "https://people.googleapis.com/v1/people:batchGet".toHttpUrl().newBuilder()
            .addQueryParameter("personFields", "names")
            .apply { people.forEach { addQueryParameter("resourceNames", it) } }
            .build()
        val request = Request.Builder().url(url).header("Authorization", "Bearer $token").build()
        val json = http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw GmailApi.httpError(response)
            JSONObject(response.body?.string().orEmpty())
        }
        val out = mutableMapOf<String, String>()
        val arr = json.optJSONArray("responses") ?: return out
        for (i in 0 until arr.length()) {
            val r = arr.getJSONObject(i)
            val user = userName(r.optString("requestedResourceName")) ?: continue
            val name = r.optJSONObject("person")?.optJSONArray("names")?.optJSONObject(0)
                ?.optString("displayName")?.trim()
            if (!name.isNullOrEmpty()) out[user] = name
        }
        return out
    }

    companion object {
        /** People API nhận tối đa 200 mã một lần. */
        private const val MAX_BATCH = 200

        /** `users/<id>` của Chat → `people/<id>`; `users/all` (@mọi người) hay mã rỗng thì `null`. */
        fun personName(user: String): String? {
            val id = user.removePrefix("users/")
            return if (id == user || id.isEmpty() || id == "all") null else "people/$id"
        }

        /** `people/<id>` → `users/<id>`; `people/me` thì `null`. */
        fun userName(person: String): String? {
            val id = person.removePrefix("people/")
            return if (id == person || id.isEmpty() || id == "me") null else "users/$id"
        }
    }
}
