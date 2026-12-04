package com.example.sai.attitude

import com.example.sai.math.Quat
import com.example.sai.math.Vec3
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

/** 一筆羅盤用的載具姿態（世界座標以磁北為準）。 */
class HeadingSample(
    /** 載具姿態（載具座標 → 世界座標，世界 Y 指磁北）。 */
    val vehicle: Quat,
    val receivedNanos: Long,
    /** 磁力計精度（SensorManager.SENSOR_STATUS_*，0 不可靠 … 3 高）。 */
    val magAccuracy: Int,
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

    /** 羅盤最新資料（羅盤關閉或沒有磁力計時為 null）。 */
    @Volatile
    var latestHeading: HeadingSample? = null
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

    /**
     * 羅盤來源送來的手機姿態（世界座標以磁北為準）。套用同一個歸零安裝矩陣，
     * 因為安裝矩陣只描述手機與載具的相對角度，與世界座標的水平方向無關。
     */
    fun onMagneticAttitude(q: Quat, receivedNanos: Long, magAccuracy: Int) {
        val qn = q.normalized()
        val cal = calibration
        val vehicle = if (cal != null && cal.displayRotation == displayRotation) cal.vehicle(qn) else qn
        latestHeading = HeadingSample(vehicle, receivedNanos, magAccuracy)
    }

    fun clearHeading() {
        latestHeading = null
    }

    /** 離心力（載具線性加速度）最新資料。 */
    @Volatile
    var latestG: GForceSample? = null
        private set

    /**
     * 加速度計讀值（手機座標，m/s²）。用目前姿態扣掉重力、套用歸零換到載具座標。
     * 演示模式沒有真實姿態，不計算。
     */
    fun onAccelerometer(f: Vec3, receivedNanos: Long) {
        val s = latest ?: return
        if (s.source == SourceKind.DEMO) {
            latestG = null
            return
        }
        val cal = calibration
        val c = if (cal != null && cal.displayRotation == displayRotation) cal.c else Quat.IDENTITY
        val a = GForceSolver.vehicleLinearAccel(f, s.device, c)
        latestG = GForceSample(a.x, a.y, a.z, receivedNanos)
    }

    fun clearG() {
        latestG = null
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
