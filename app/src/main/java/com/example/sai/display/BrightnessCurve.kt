package com.example.sai.display

import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * 照度 → 視窗亮度（0.01–1.0）。
 * 2 lux 以下最暗（0.02），2000 lux 以上最亮（1.0），中間依對數線性。
 */
object BrightnessCurve {
    const val MIN = 0.02
    const val ABS_MIN = 0.01
    const val NIGHT_CAP = 0.15

    private val L0 = ln(1.0 + 2.0)
    private val L1 = ln(1.0 + 2000.0)

    /**
     * @param offsetStops 亮度偏移（級），每 +1 級亮度 ×2
     * @param night 夜間模式時亮度上限 [NIGHT_CAP]
     */
    fun fromLux(lux: Double, offsetStops: Double = 0.0, night: Boolean = false): Double {
        val t = ((ln(1.0 + max(0.0, lux)) - L0) / (L1 - L0)).coerceIn(0.0, 1.0)
        var b = MIN + (1.0 - MIN) * t
        b = (b * 2.0.pow(offsetStops)).coerceIn(ABS_MIN, 1.0)
        if (night) b = min(b, NIGHT_CAP)
        return b
    }
}
