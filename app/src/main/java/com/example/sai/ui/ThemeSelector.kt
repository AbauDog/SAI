package com.example.sai.ui

import com.example.sai.display.DayNightStateMachine
import com.example.sai.display.LightFilter
import com.example.sai.settings.DisplayMode
import com.example.sai.settings.NightPalette

/** 依顯示模式與環境光決定日／夜與配色。主畫面與背景小視窗共用。 */
class ThemeSelector {
    val lightFilter = LightFilter()
    val dayNight = DayNightStateMachine()

    /** 平滑後的照度；尚無資料時為 null。 */
    var lux: Double? = null
        private set
    var night = false
        private set

    fun reset() {
        lightFilter.reset()
        dayNight.reset()
        lux = null
    }

    /**
     * @param rawLux 最新光線讀值（NaN 表示尚無資料或沒有感應器）
     * @return 本次應使用的配色
     */
    fun update(rawLux: Float, nowMs: Long, mode: DisplayMode, nightPalette: NightPalette): Palette {
        lux = if (!rawLux.isNaN()) lightFilter.update(rawLux.toDouble(), nowMs)
        else if (lightFilter.initialized) lightFilter.lux else null
        val l = lux
        night = when (mode) {
            DisplayMode.DAY -> false
            DisplayMode.NIGHT -> true
            DisplayMode.AUTO -> l != null && dayNight.update(l, nowMs) == DayNightStateMachine.State.NIGHT
        }
        return if (!night) Palettes.DAY
        else if (nightPalette == NightPalette.RED) Palettes.NIGHT_RED
        else Palettes.NIGHT_BLUE
    }
}
