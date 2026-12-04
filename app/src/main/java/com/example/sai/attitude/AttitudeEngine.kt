package com.example.sai.attitude

import com.example.sai.math.Quat
import kotlin.math.exp

/** 姿態來源種類。 */
enum class SourceKind(val label: String) {
    GAME_ROTATION_VECTOR("系統融合（陀螺儀＋加速度計）"),
    MAHONY("自建融合（抗加速度）"),
    ROTATION_VECTOR("系統融合（含磁力計）"),
    ACCEL_ONLY("僅加速度計"),
    DEMO("演示模式"),
}

/** 一筆已套用歸零的姿態（不可變，跨執行緒傳遞）。 */
class AttitudeSample(
    /** 載具姿態（載具座標 → 世界座標）。 */
    val vehicle: Quat,
    /** 手機原始姿態（手機座標 → 世界座標），歸零時使用。 */
    val device: Quat,
    /** 收到時間（elapsedRealtimeNanos）。 */
    val receivedNanos: Long,
    /** 手機轉動速率（rad/s，平滑後），判斷歸零時是否在晃動。 */
    val motionRadPerSec: Double,
    val accuracyLow: Boolean,
    val source: SourceKind,
)

sealed class CalibrationResult {
    class Ok(val calibration: MountCalibration, val wasMoving: Boolean) : CalibrationResult()
    object ScreenRightNotHorizontal : CalibrationResult()
    object NoData : CalibrationResult()
}

/**
 * 姿態引擎：接收手機姿態、套用歸零、發布最新結果。
 * 寫入只在感測執行緒；讀取（[latest]）在主執行緒。不依賴 Android。
 */
class AttitudeEngine {

    /** 已存檔的歸零值（可能因畫面方向不同而暫時失效）。 */
    @Volatile
    var calibration: MountCalibration? = null

    /** 目前畫面方向（0–3）。 */
    @Volatile
    var displayRotation: Int = 0

    @Volatile
    var latest: AttitudeSample? = null
        private set

    /** 收到的樣本數（診斷頁算頻率用）。 */
    @Volatile
    var sampleCount: Long = 0
        private set

    private var prevDevice: Quat? = null
    private var prevNanos = 0L
    private var motion = 0.0

    /** 歸零值存在且畫面方向相同時才有效。 */
    val calibrationActive: Boolean
        get() = calibration?.displayRotation == displayRotation

    /** 有存檔的歸零值，但畫面方向不同而失效。 */
    val calibrationMismatch: Boolean
        get() {
            val c = calibration ?: return false
            return c.displayRotation != displayRotation
        }

    /**
     * @param vehicleFrame true 表示 [q] 已經是載具姿態（演示模式），不套用歸零。
     */
    fun onDeviceAttitude(q: Quat, receivedNanos: Long, accuracyLow: Boolean, source: SourceKind, vehicleFrame: Boolean = false) {
        val qn = q.normalized()
        val prev = prevDevice
        if (prev != null && receivedNanos > prevNanos) {
            val dt = (receivedNanos - prevNanos) / 1e9
            if (dt < 0.5) {
                val rate = Quat.angleBetween(prev, qn) / dt
                motion += (rate - motion) * (1 - exp(-dt / MOTION_TAU_SEC))
            }
        }
        prevDevice = qn
        prevNanos = receivedNanos

        val cal = calibration
        val vehicle = when {
            vehicleFrame -> qn
            cal != null && cal.displayRotation == displayRotation -> cal.vehicle(qn)
            else -> qn
        }
        latest = AttitudeSample(vehicle, qn, receivedNanos, motion, accuracyLow, source)
        sampleCount++
    }

    fun calibrateNow(timeMs: Long): CalibrationResult {
        val s = latest ?: return CalibrationResult.NoData
        val cal = MountCalibration.compute(s.device, displayRotation, timeMs)
            ?: return CalibrationResult.ScreenRightNotHorizontal
        calibration = cal
        return CalibrationResult.Ok(cal, s.motionRadPerSec > MOVING_THRESHOLD)
    }

    fun clearCalibration() {
        calibration = null
    }

    /** 換來源時清除舊資料。 */
    fun resetStream() {
        latest = null
        prevDevice = null
        motion = 0.0
    }

    companion object {
        const val MOTION_TAU_SEC = 0.25
        /** 歸零時轉動速率超過此值（rad/s）就提示「手機在晃動」。 */
        const val MOVING_THRESHOLD = 0.2
    }
}
