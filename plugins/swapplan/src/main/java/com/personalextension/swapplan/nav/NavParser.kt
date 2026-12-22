package com.personalextension.swapplan.nav

import kotlin.math.roundToInt

/** Một chỉ dẫn rẽ đọc từ thông báo dẫn đường của Google Maps. */
data class NavStep(
    /** Câu chỉ dẫn như Maps viết, vd "Rẽ trái vào Đường Láng"; rỗng nếu thông báo chỉ có khoảng cách. */
    val instruction: String,
    /** Khoảng cách tới chỗ rẽ như Maps viết, vd "200 m", "1,2 km". */
    val distanceText: String?,
    /** Khoảng cách quy ra mét để so với các mốc báo; null khi không đọc được. */
    val meters: Int?,
)

/** Nội dung thông báo phát lại cho đồng hồ: tiêu đề ngắn để liếc là hiểu, dòng dưới là câu chỉ dẫn đầy đủ. */
data class RelayContent(val title: String, val text: String?)

/**
 * Hướng rẽ đoán từ câu chỉ dẫn, kèm hành động ngắn cho tiêu đề. Đồng hồ không vẽ được mũi tên hay bản đồ, nên chỉ dẫn
 * gói trong vài chữ để vừa dòng chữ to của thông báo.
 */
enum class Turn(val action: String) {
    LEFT("rẽ trái"), RIGHT("rẽ phải"), SLIGHT_LEFT("chếch trái"), SLIGHT_RIGHT("chếch phải"), STRAIGHT("đi thẳng"),
    UTURN("quay đầu"), ROUNDABOUT("vòng xuyến"), ARRIVE("tới nơi"), UNKNOWN(""),
}

/**
 * Đọc thông báo dẫn đường của Google Maps (NAV-UC01/BR-2). Maps không công bố định dạng, và trường chứa khoảng cách
 * đổi theo phiên bản, ngôn ngữ (tiêu đề "200 m" + nội dung "Rẽ trái…", hoặc ngược lại, hoặc gộp một dòng), nên khoảng
 * cách được dò ở đầu mọi trường, phần còn lại là câu chỉ dẫn.
 */
object NavParser {
    const val MAPS_PACKAGE = "com.google.android.apps.maps"

    // Số rồi đơn vị ở đầu chuỗi; "mi" đứng trước "m" để "0,3 mi" không bị đọc thành mét; đơn vị không được dính chữ
    // phía sau (tránh "5 mét…" hay tên đường bắt đầu bằng số)
    private val DISTANCE = Regex("""^\s*(\d+(?:[.,]\d+)?)\s*(km|mi|ft|dặm|m)(?!\p{L})\s*[·•,:\-–—]?\s*""", RegexOption.IGNORE_CASE)

    // Dấu phẩy/chấm ngăn hàng nghìn (1,200 ft) chỉ gặp ở đơn vị nhỏ; với km, mi đó là phần thập phân (1,2 km)
    private val THOUSANDS = Regex("""^\d{1,3}[.,]\d{3}$""")

    /** Trả null khi thông báo không có chữ nào đọc được. */
    fun parse(vararg fields: String?): NavStep? {
        var distanceText: String? = null
        var meters: Int? = null
        val rest = mutableListOf<String>()
        for (raw in fields) {
            val field = raw?.trim().orEmpty()
            if (field.isEmpty()) continue
            val match = if (distanceText == null) DISTANCE.find(field) else null
            if (match == null) {
                rest += field
                continue
            }
            val number = match.groupValues[1]
            val unit = match.groupValues[2]
            distanceText = "$number $unit"
            meters = toMeters(number, unit.lowercase())
            val remainder = field.substring(match.range.last + 1).trim()
            if (remainder.isNotEmpty()) rest += remainder
        }
        val instruction = rest.distinct().joinToString(" · ")
        if (instruction.isEmpty() && distanceText == null) return null
        return NavStep(instruction, distanceText, meters)
    }

    private fun toMeters(number: String, unit: String): Int? {
        val small = unit == "m" || unit == "ft"
        val value = (if (small && THOUSANDS.matches(number)) number.replace(",", "").replace(".", "") else number.replace(',', '.'))
            .toDoubleOrNull() ?: return null
        val factor = when (unit) {
            "km" -> 1000.0
            "mi", "dặm" -> 1609.344
            "ft" -> 0.3048
            else -> 1.0
        }
        return (value * factor).roundToInt()
    }

    /** Hướng rẽ theo từ khoá tiếng Việt và tiếng Anh (ngôn ngữ của Google Maps trên máy). */
    fun turn(instruction: String): Turn {
        val s = instruction.lowercase()
        fun has(vararg words: String) = words.any { s.contains(it) }
        val left = has("trái") || Regex("""\bleft\b""").containsMatchIn(s)
        val right = has("phải") || Regex("""\bright\b""").containsMatchIn(s)
        return when {
            has("điểm đến", "đã đến", "arrive", "destination") -> Turn.ARRIVE
            has("quay đầu", "u-turn", "make a u") -> Turn.UTURN
            has("vòng xuyến", "bùng binh", "vòng xoay", "roundabout") -> Turn.ROUNDABOUT
            has("chếch", "slight", "keep", "giữ") && left -> Turn.SLIGHT_LEFT
            has("chếch", "slight", "keep", "giữ") && right -> Turn.SLIGHT_RIGHT
            left -> Turn.LEFT
            right -> Turn.RIGHT
            has("đi thẳng", "tiếp tục", "đi về hướng", "continue", "straight", "head ") -> Turn.STRAIGHT
            else -> Turn.UNKNOWN
        }
    }

    /**
     * Thông báo phát lại (NAV-UC01/BR-3): tiêu đề là khoảng cách và hành động ngắn ("200 m rẽ trái"), dòng dưới là câu
     * đầy đủ của Maps để biết tên đường, lối ra vòng xuyến. Không đoán được hướng thì câu của Maps lên tiêu đề; dòng dưới
     * chỉ có khi nó nói thêm điều tiêu đề chưa nói.
     */
    fun content(step: NavStep): RelayContent {
        val action = turn(step.instruction).action
        val head = action.ifEmpty { step.instruction }
        val title = if (step.distanceText == null) {
            head.replaceFirstChar { it.uppercase() }
        } else {
            listOf(step.distanceText, head).filter { it.isNotEmpty() }.joinToString(" ")
        }
        val text = step.instruction.takeIf { action.isNotEmpty() && !it.equals(action, ignoreCase = true) }
        return RelayContent(title, text)
    }
}
