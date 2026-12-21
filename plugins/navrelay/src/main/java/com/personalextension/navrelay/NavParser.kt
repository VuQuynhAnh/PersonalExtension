package com.personalextension.navrelay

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

/** Nội dung thông báo phát lại cho đồng hồ: tiêu đề ngắn để liếc là hiểu, dòng dưới là câu chỉ dẫn. */
data class RelayContent(val title: String, val text: String?)

/** Kiểu mũi tên đầu tiêu đề (NAV-UC01/BR-3): phông chữ mỗi đồng hồ hiện được ký tự khác nhau, nên người dùng chọn. */
enum class ArrowStyle(val label: String) { THIN("Mảnh ←"), BOLD("Đậm ⬅"), OFF("Tắt") }

/** Ký tự ô đầy / ô rỗng của thanh tiến độ tới chỗ rẽ (NAV-UC01/BR-8). */
enum class BarStyle(val full: String, val empty: String) {
    SQUARE("■", "□"), DOT("●", "○"), BLOCK("▰", "▱"), OFF("", "");

    val label: String get() = if (this == OFF) "Tắt" else full + full + empty
}

/**
 * Hướng rẽ đoán từ câu chỉ dẫn, kèm mũi tên chữ mảnh và đậm (đồng hồ không nhận được ảnh mũi tên của Maps). Hướng
 * không có mũi tên đậm riêng thì dùng chung ký tự mảnh.
 */
enum class Turn(private val thin: String, private val bold: String) {
    LEFT("←", "⬅"), RIGHT("→", "➡"), SLIGHT_LEFT("↖", "⬉"), SLIGHT_RIGHT("↗", "⬈"), STRAIGHT("↑", "⬆"),
    UTURN("↩", "↩"), ROUNDABOUT("↻", "↻"), ARRIVE("●", "●"), UNKNOWN("", "");

    fun arrow(style: ArrowStyle): String = when (style) {
        ArrowStyle.THIN -> thin
        ArrowStyle.BOLD -> bold
        ArrowStyle.OFF -> ""
    }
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

    /** Số ô của thanh tiến độ và quãng đường thanh biểu diễn: mỗi ô 200 m, còn 1 km trở lên thì thanh rỗng. */
    const val BAR_CELLS = 5
    const val BAR_SPAN_M = 1000

    /**
     * Thanh tiến độ tới chỗ rẽ (NAV-UC01/BR-8): càng gần càng đầy, liếc là biết sắp tới. Với các mốc mặc định:
     * 500 m ba ô, 200 m bốn ô, 50 m đầy. Không đọc được khoảng cách hay đã tắt thì không có thanh.
     */
    fun progressBar(meters: Int?, style: BarStyle): String? {
        if (meters == null || style == BarStyle.OFF) return null
        val filled = ((BAR_SPAN_M - meters).toDouble() / (BAR_SPAN_M / BAR_CELLS)).roundToInt().coerceIn(0, BAR_CELLS)
        return style.full.repeat(filled) + style.empty.repeat(BAR_CELLS - filled)
    }

    /**
     * Thông báo phát lại (NAV-UC01/BR-3, BR-8): tiêu đề là mũi tên, khoảng cách và thanh tiến độ ("← 200 m ■■■■□") để
     * liếc đồng hồ là biết, dòng dưới là câu chỉ dẫn. Kiểu mũi tên, kiểu thanh do người dùng chọn theo cái đồng hồ hiện được.
     */
    fun content(step: NavStep, arrows: ArrowStyle, bar: BarStyle): RelayContent {
        val arrow = turn(step.instruction).arrow(arrows)
        if (step.distanceText == null) {
            // Không có khoảng cách: câu chỉ dẫn lên tiêu đề, giữ mũi tên phía trước
            return RelayContent(listOf(arrow, step.instruction).filter { it.isNotEmpty() }.joinToString(" "), null)
        }
        val head = listOfNotNull(arrow.ifEmpty { null }, step.distanceText, progressBar(step.meters, bar)).joinToString(" ")
        return RelayContent(head, step.instruction.ifEmpty { null })
    }
}
