package com.example.sai.display

/**
 * 日／夜自動切換：兩個門檻（遲滯）＋持續時間，避免在門檻附近閃爍。
 * - 日 → 夜：照度 < [nightThresholdLux] 持續 [holdMs]。
 * - 夜 → 日：照度 > [dayThresholdLux] 持續 [holdMs]。
 * 第一次更新直接依當下照度決定初始狀態。
 */
class DayNightStateMachine(
    var nightThresholdLux: Double = 8.0,
    var dayThresholdLux: Double = 25.0,
    var holdMs: Long = 3000L,
) {
    enum class State { DAY, NIGHT }

    var state: State? = null
        private set

    private var pendingSinceMs = -1L

    fun reset() {
        state = null
        pendingSinceMs = -1L
    }

    fun update(lux: Double, nowMs: Long): State {
        val s = state
        if (s == null) {
            val init = if (lux < nightThresholdLux) State.NIGHT else State.DAY
            state = init
            pendingSinceMs = -1L
            return init
        }
        val wantsSwitch = when (s) {
            State.DAY -> lux < nightThresholdLux
            State.NIGHT -> lux > dayThresholdLux
        }
        if (!wantsSwitch) {
            pendingSinceMs = -1L
            return s
        }
        if (pendingSinceMs < 0) pendingSinceMs = nowMs
        if (nowMs - pendingSinceMs >= holdMs) {
            val next = if (s == State.DAY) State.NIGHT else State.DAY
            state = next
            pendingSinceMs = -1L
            return next
        }
        return s
    }

    /** 等待切換已累積的毫秒數（沒有等待時為 0），診斷頁用。 */
    fun pendingMs(nowMs: Long): Long = if (pendingSinceMs < 0) 0 else nowMs - pendingSinceMs
}
