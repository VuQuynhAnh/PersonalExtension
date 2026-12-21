package com.personalextension.swapplan

import android.content.Context
import android.content.Intent
import com.personalextension.core.Plugin

/** Tiện ích Chặng đổi pin: đi xa bằng xe máy điện thì biết trước khoảng nào trên đường phải đổi pin (SWP-UC01). */
object SwapPlanPlugin : Plugin {
    const val ID = "swapplan"

    override val id = ID
    override val title = "Chặng đổi pin"
    override val description = "Đi xa bằng xe máy điện: biết trước khoảng nào trên đường phải đổi pin, rồi xem tủ còn pin quanh đó trong VinFast E-Scooter."
    override val icon = R.drawable.swapplan_ic_launcher_fg
    override val iconColor = 0xFF2E7D32

    // Không có việc nền, receiver hay widget: tắt tiện ích chỉ là không mở được màn của nó (SWP-UC01/BR-8)
    override val components = emptyList<String>()

    override fun launchIntent(context: Context) = Intent(context, MainActivity::class.java)
}
