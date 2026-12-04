package com.example.sai.ui

/** 一組儀表配色（ARGB）。 */
class Palette(
    /** 在 [Palettes.ALL] 中的索引，用來找預先建立的漸層。 */
    val id: Int,
    val skyTop: Int,
    val skyHorizon: Int,
    val groundHorizon: Int,
    val groundBottom: Int,
    val line: Int,
    val symbol: Int,
    val outline: Int,
    val readoutBg: Int,
    val readoutText: Int,
    /** 儀表殼調暗比例（0 = 不調暗）。 */
    val caseDim: Float,
    /** 開關按鈕：面板底色、邊框、亮燈、熄燈文字。 */
    val panelFace: Int,
    val panelBorder: Int,
    val led: Int,
    val offText: Int,
    /** 羅盤「北」的顏色。 */
    val north: Int,
    /** 離心力圓圈：無離心力時的顏色（淡灰）與離心力大時的顏色（亮綠）。 */
    val gRingIdle: Int,
    val gRing: Int,
)

object Palettes {
    val DAY = Palette(
        id = 0,
        skyTop = 0xFF1E5FB8.toInt(), skyHorizon = 0xFF6FB2EE.toInt(),
        groundHorizon = 0xFFB06A2C.toInt(), groundBottom = 0xFF6E3D15.toInt(),
        line = 0xFFFFFFFF.toInt(), symbol = 0xFFFFC400.toInt(), outline = 0xFF1A1A1A.toInt(),
        readoutBg = 0xD9000000.toInt(), readoutText = 0xFFFFFFFF.toInt(),
        caseDim = 0f,
        panelFace = 0xFF2A2E35.toInt(), panelBorder = 0xFF4A505A.toInt(),
        led = 0xFF00E676.toInt(), offText = 0xFF8A8F98.toInt(), north = 0xFFFF5252.toInt(),
        gRingIdle = 0xFFC8CCD2.toInt(), gRing = 0xFF00E676.toInt(),
    )

    val NIGHT_BLUE = Palette(
        id = 1,
        skyTop = 0xFF0B1C36.toInt(), skyHorizon = 0xFF1B3A63.toInt(),
        groundHorizon = 0xFF3A220E.toInt(), groundBottom = 0xFF22140A.toInt(),
        line = 0xFF9AA6B2.toInt(), symbol = 0xFFB38900.toInt(), outline = 0xFF000000.toInt(),
        readoutBg = 0xE6000000.toInt(), readoutText = 0xFF9AA6B2.toInt(),
        caseDim = 0.6f,
        panelFace = 0xFF15171B.toInt(), panelBorder = 0xFF2A2E35.toInt(),
        led = 0xFF2E9E5B.toInt(), offText = 0xFF4F555E.toInt(), north = 0xFFB34747.toInt(),
        gRingIdle = 0xFF5A6068.toInt(), gRing = 0xFF2E9E5B.toInt(),
    )

    val NIGHT_RED = Palette(
        id = 2,
        skyTop = 0xFF1E0808.toInt(), skyHorizon = 0xFF2E0E0E.toInt(),
        groundHorizon = 0xFF120505.toInt(), groundBottom = 0xFF0A0303.toInt(),
        line = 0xFFC0392B.toInt(), symbol = 0xFFE67E22.toInt(), outline = 0xFF000000.toInt(),
        readoutBg = 0xE6000000.toInt(), readoutText = 0xFFC0392B.toInt(),
        caseDim = 0.6f,
        panelFace = 0xFF140A0A.toInt(), panelBorder = 0xFF2A1414.toInt(),
        led = 0xFFE67E22.toInt(), offText = 0xFF5A2A2A.toInt(), north = 0xFFE74C3C.toInt(),
        gRingIdle = 0xFF4A3434.toInt(), gRing = 0xFFE67E22.toInt(),
    )

    val ALL = arrayOf(DAY, NIGHT_BLUE, NIGHT_RED)

    /** 兩個 ARGB 顏色線性內插（不配置物件）。 */
    fun lerpColor(a: Int, b: Int, t: Float): Int {
        if (t <= 0f) return a
        if (t >= 1f) return b
        val aa = (a ushr 24) and 0xFF; val ar = (a ushr 16) and 0xFF; val ag = (a ushr 8) and 0xFF; val ab = a and 0xFF
        val ba = (b ushr 24) and 0xFF; val br = (b ushr 16) and 0xFF; val bg = (b ushr 8) and 0xFF; val bb = b and 0xFF
        return ((aa + (ba - aa) * t).toInt() shl 24) or
            ((ar + (br - ar) * t).toInt() shl 16) or
            ((ag + (bg - ag) * t).toInt() shl 8) or
            (ab + (bb - ab) * t).toInt()
    }
}
