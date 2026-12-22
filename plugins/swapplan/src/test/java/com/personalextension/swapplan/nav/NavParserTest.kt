package com.personalextension.swapplan.nav

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Đọc thông báo dẫn đường của Google Maps và dựng thông báo cho đồng hồ (NAV-UC01/BR-2, BR-3) */
class NavParserTest {

    // SC: NAV-UC01-SC1
    @Test
    fun khoangCachOTieuDe_chiDanONoiDung() {
        assertEquals(NavStep("Rẽ trái vào Đường Láng", "200 m", 200), NavParser.parse("200 m", "Rẽ trái vào Đường Láng"))
    }

    @Test
    fun khoangCachONoiDung_chiDanOTieuDe() {
        assertEquals(NavStep("Rẽ phải", "50 m", 50), NavParser.parse("Rẽ phải", "50 m"))
    }

    @Test
    fun khoangCachVaChiDanGopMotDong() {
        assertEquals(NavStep("Turn left onto Main St", "0.3 mi", 483), NavParser.parse("0.3 mi · Turn left onto Main St", null))
    }

    @Test
    fun kmVietNamDungDauPhayThapPhan() {
        assertEquals(1200, NavParser.parse("1,2 km", "Đi thẳng")?.meters)
    }

    @Test
    fun ftCoDauNganHangNghin() {
        assertEquals(366, NavParser.parse("1,200 ft", "Turn right")?.meters)
    }

    @Test
    fun chuSauSoKhongPhaiDonVi_khongDocLaKhoangCach() {
        assertEquals(NavStep("5 mét nữa tới nơi", null, null), NavParser.parse("5 mét nữa tới nơi", ""))
    }

    @Test
    fun thongBaoRong_traNull() {
        assertNull(NavParser.parse(null, "  "))
    }

    @Test
    fun huongReTheoTuKhoa() {
        assertEquals(Turn.LEFT, NavParser.turn("Rẽ trái vào Đường Láng"))
        assertEquals(Turn.RIGHT, NavParser.turn("Turn right onto Main St"))
        assertEquals(Turn.SLIGHT_LEFT, NavParser.turn("Chếch sang trái"))
        assertEquals(Turn.SLIGHT_RIGHT, NavParser.turn("Keep right at the fork"))
        assertEquals(Turn.UTURN, NavParser.turn("Quay đầu xe"))
        assertEquals(Turn.ROUNDABOUT, NavParser.turn("Tại vòng xuyến, đi theo lối ra thứ 2"))
        assertEquals(Turn.ARRIVE, NavParser.turn("Điểm đến ở bên phải"))
        assertEquals(Turn.STRAIGHT, NavParser.turn("Đi về hướng bắc trên Đường Láng"))
        assertEquals(Turn.UNKNOWN, NavParser.turn("Đường Láng"))
    }

    private val turnLeft = NavStep("Rẽ trái vào Đường Láng", "200 m", 200)

    // SC: NAV-UC01-SC1
    @Test
    fun noiDungChoDongHo_khoangCachVaHanhDongOTieuDe_cauDayDuODongDuoi() {
        assertEquals(RelayContent("200 m rẽ trái", "Rẽ trái vào Đường Láng"), NavParser.content(turnLeft))
    }

    @Test
    fun hanhDongNganTheoHuong() {
        assertEquals("1,2 km đi thẳng", NavParser.content(NavStep("Đi thẳng", "1,2 km", 1200)).title)
        assertEquals("0.3 mi rẽ phải", NavParser.content(NavStep("Turn right onto Main St", "0.3 mi", 483)).title)
        assertEquals("50 m vòng xuyến", NavParser.content(NavStep("Tại vòng xuyến, đi theo lối ra thứ 2", "50 m", 50)).title)
    }

    // SC: NAV-UC01-SC5
    @Test
    fun chiDanChiCoHanhDong_khongLapLaiODongDuoi() {
        assertEquals(RelayContent("50 m rẽ phải", null), NavParser.content(NavStep("Rẽ phải", "50 m", 50)))
    }

    // SC: NAV-UC01-SC8
    @Test
    fun khongDoanDuocHuong_cauCuaMapsLenTieuDe() {
        assertEquals(RelayContent("200 m Đường Láng", null), NavParser.content(NavStep("Đường Láng", "200 m", 200)))
    }

    @Test
    fun khongCoKhoangCach_hanhDongLenTieuDe() {
        assertEquals(RelayContent("Tới nơi", "Đã đến điểm đến"), NavParser.content(NavStep("Đã đến điểm đến", null, null)))
        assertEquals(RelayContent("Đường Láng", null), NavParser.content(NavStep("Đường Láng", null, null)))
    }

    @Test
    fun chiCoKhoangCach_tieuDeLaKhoangCach() {
        assertEquals(RelayContent("200 m", null), NavParser.content(NavStep("", "200 m", 200)))
    }
}
