package com.example.sai.display

import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max

/**
 * 環境光平滑：在對數域做指數平滑（人眼對亮度的感受接近對數）。
 * 變亮用 [riseTauSec]、變暗用較慢的 [fallTauSec]，避免手或影子掠過就變暗。
 * 以時間為準（光線感應器通常只在數值變化時回報）。
 */
class LightFilter(
    private val riseTauSec: Double = 1.0,
    private val fallTauSec: Double = 2.0,
) {
    private var logLux = 0.0
    private var lastMs = 0L

    var initialized = false
        private set

    /** 平滑後的照度（lux）。 */
    val lux: Double
        get() = exp(logLux) - 1.0

    fun reset() {
        initialized = false
    }

    fun update(rawLux: Double, nowMs: Long): Double {
        val target = ln(1.0 + max(0.0, rawLux))
        if (!initialized) {
            logLux = target
            lastMs = nowMs
            initialized = true
            return lux
        }
        val dt = (nowMs - lastMs) / 1000.0
        lastMs = nowMs
        if (dt <= 0.0) return lux
        val tau = if (target > logLux) riseTauSec else fallTauSec
        logLux += (target - logLux) * (1.0 - exp(-dt / tau))
        return lux
    }
}
