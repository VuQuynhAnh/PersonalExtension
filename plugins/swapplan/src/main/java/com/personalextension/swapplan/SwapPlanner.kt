package com.personalextension.swapplan

import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt

/** Thông số pin người dùng nhập (SWP-UC01/BR-2). */
data class SwapParams(val batteryPercent: Int, val fullRangeKm: Int, val swapAtPercent: Int)

/**
 * Một lần đổi pin: phải đổi trước km [km] của tuyến, nên bắt đầu tìm tủ từ km [searchFromKm].
 * [index] đếm từ 1.
 */
data class SwapStop(val index: Int, val km: Double, val searchFromKm: Double)

/** Một chặng của lộ trình, từ km [fromKm] tới km [toKm], pin ước từ [startPercent] xuống [endPercent]. */
data class SwapLeg(val fromKm: Double, val toKm: Double, val startPercent: Int, val endPercent: Int) {
    val lengthKm: Double get() = toKm - fromKm
}

/** Kết quả chia chặng: các lần đổi theo thứ tự trên tuyến và % pin ước còn khi tới nơi. */
data class SwapPlan(val totalKm: Double, val stops: List<SwapStop>, val arrivePercent: Int)

/** Chia tuyến thành các chặng đổi pin, chỉ ước theo quãng đường (SWP-UC01/BR-4, BR-5). */
object SwapPlanner {
    const val BATTERY_DEFAULT = 100
    const val RANGE_MIN = 10
    const val RANGE_MAX = 300
    const val RANGE_DEFAULT = 70
    const val SWAP_MIN = 5
    const val SWAP_MAX = 50
    const val SWAP_DEFAULT = 20

    /** Bắt đầu tìm tủ từ 10 km trước điểm phải đổi, để còn chọn tủ còn pin (SWP-UC01/BR-5). */
    const val SEARCH_WINDOW_KM = 10.0

    /** Câu báo dưới ô Pin hiện tại; `null` là hợp lệ. Ô trống hay không phải số cũng báo. */
    fun batteryError(value: Int?): String? = rangeText(value, 0, 100, "%")

    /** Câu báo dưới ô Tầm đi khi pin đầy (SWP-UC01-SC6). */
    fun rangeError(value: Int?): String? = rangeText(value, RANGE_MIN, RANGE_MAX, "km")

    /** Câu báo dưới ô Đổi khi còn. */
    fun swapAtError(value: Int?): String? = rangeText(value, SWAP_MIN, SWAP_MAX, "%")

    private fun rangeText(value: Int?, min: Int, max: Int, unit: String): String? =
        if (value != null && value in min..max) null else "Từ $min đến $max $unit"

    /**
     * Quãng đi được trước lần đổi đầu là tầm × (pin hiện tại − ngưỡng) / 100. Đổi xong coi như pin đầy, nên mỗi chặng
     * sau dài tầm × (100 − ngưỡng) / 100. Còn lại tới nơi không quá quãng đi được thì không đổi thêm. Pin đã ở ngưỡng
     * hoặc thấp hơn thì đổi ngay ở km 0. Thông số phải hợp lệ theo các hàm kiểm ở trên.
     */
    fun plan(totalKm: Double, params: SwapParams): SwapPlan {
        require(batteryError(params.batteryPercent) == null && rangeError(params.fullRangeKm) == null &&
            swapAtError(params.swapAtPercent) == null) { "Thông số pin ngoài khoảng cho phép" }
        val range = params.fullRangeKm.toDouble()
        val legKm = range * (100 - params.swapAtPercent) / 100
        var nextKm = max(range * (params.batteryPercent - params.swapAtPercent) / 100, 0.0)
        var lastKm = 0.0
        val stops = mutableListOf<SwapStop>()
        while (totalKm > nextKm) {
            // Không bắt tìm tủ trước lần đổi trước đó: chặng ngắn hơn khoảng tìm thì tìm từ chỗ vừa đổi
            stops += SwapStop(stops.size + 1, nextKm, max(nextKm - SEARCH_WINDOW_KM, lastKm))
            lastKm = nextKm
            nextKm += legKm
        }
        val arrive = if (stops.isEmpty()) {
            params.batteryPercent - totalKm / range * 100
        } else {
            100 - (totalKm - lastKm) / range * 100
        }
        return SwapPlan(totalKm, stops, arrive.roundToInt())
    }

    /**
     * Các chặng của lộ trình, chặng i kết thúc ở lần đổi i, chặng cuối kết thúc ở điểm đến, nên luôn có số lần đổi + 1
     * chặng. Chặng đầu bắt đầu ở pin hiện tại, các chặng sau ở 100 % (vừa đổi); pin cuối chặng ước theo quãng đường
     * (SWP-UC01/BR-4). Đổi ngay ở km 0 thì chặng đầu dài 0 km: màn hình bỏ qua chặng đó.
     */
    fun legs(totalKm: Double, params: SwapParams, stops: List<SwapStop>): List<SwapLeg> {
        val range = params.fullRangeKm.toDouble()
        val ends = stops.map { it.km } + totalKm
        var fromKm = 0.0
        return ends.mapIndexed { i, toKm ->
            val start = if (i == 0) params.batteryPercent else 100
            val end = (start - (toKm - fromKm) / range * 100).roundToInt()
            SwapLeg(fromKm, toKm, start, end).also { fromKm = toKm }
        }
    }

    /** Số km hiện cho người dùng: làm tròn xuống, để "đổi trước km X" không trễ hơn điểm tính được. */
    fun kmText(km: Double): Int = floor(km).toInt()
}
