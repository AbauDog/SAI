package com.example.sai.attitude

import com.example.sai.math.Quat
import com.example.sai.math.Vec3
import kotlin.math.abs

/**
 * 自建陀螺儀＋加速度計融合（Mahony 互補濾波器）。
 *
 * - 四元數 [q]：手機座標 → 世界座標（Z 朝天，水平方向任意）。
 * - 加速度計讀值在靜止時指向「上」（Android 量的是比力）。
 * - 加速中或快速轉動時降低加速度計權重（[accelWeight]），以陀螺儀為主。
 * - 啟動後 [startupSec] 秒內使用較大的 [kpStartup] 快速收斂。
 */
class MahonyFilter(
    var kp: Double = DEFAULT_KP,
    var ki: Double = DEFAULT_KI,
    var kpStartup: Double = 2.0,
    var startupSec: Double = 3.0,
) {
    var q: Quat = Quat.IDENTITY
        private set
    var initialized = false
        private set
    var lastAccelWeight = 0.0
        private set

    private var ix = 0.0
    private var iy = 0.0
    private var iz = 0.0
    private var elapsed = 0.0

    fun reset() {
        q = Quat.IDENTITY
        initialized = false
        ix = 0.0; iy = 0.0; iz = 0.0
        elapsed = 0.0
    }

    /** 直接由加速度方向決定初始姿態（不從單位四元數慢慢收斂）。 */
    fun initFromAccel(accel: Vec3) {
        if (accel.norm() < 1e-6) return
        resetTo(Quat.fromTwoVectors(accel.normalized(), Vec3.Z))
    }

    /** 設定姿態並重新進入快速收斂期（測試與重設用）。 */
    fun resetTo(attitude: Quat) {
        q = attitude.normalized()
        initialized = true
        ix = 0.0; iy = 0.0; iz = 0.0
        elapsed = 0.0
    }

    /**
     * @param gyro 角速度（手機座標，rad/s）
     * @param accel 加速度（手機座標，m/s²）
     * @param dt 時間間隔（秒）；超過 0.1 秒視為掉資料，不積分
     */
    fun update(gyro: Vec3, accel: Vec3, dt: Double) {
        if (!initialized) {
            initFromAccel(accel)
            return
        }
        if (dt <= 0.0 || dt > 0.1) return
        elapsed += dt

        var ox = gyro.x
        var oy = gyro.y
        var oz = gyro.z

        val an = accel.norm()
        val weight = if (an > 1e-6) accelWeight(an, gyro.norm()) else 0.0
        lastAccelWeight = weight
        val (w, x, y, z) = q
        if (weight > 0.0) {
            val ax = accel.x / an
            val ay = accel.y / an
            val az = accel.z / an
            // 依目前估計，「上」方向在手機座標中的向量（旋轉矩陣第 3 列）
            val vx = 2 * (x * z - w * y)
            val vy = 2 * (y * z + w * x)
            val vz = 1 - 2 * (x * x + y * y)
            // 誤差 e = â × v̂
            val ex = ay * vz - az * vy
            val ey = az * vx - ax * vz
            val ez = ax * vy - ay * vx
            if (ki > 0.0) {
                ix += ki * weight * ex * dt
                iy += ki * weight * ey * dt
                iz += ki * weight * ez * dt
            }
            val k = (if (elapsed < startupSec) kpStartup else kp) * weight
            ox += k * ex
            oy += k * ey
            oz += k * ez
        }
        ox += ix
        oy += iy
        oz += iz

        // q̇ = ½ q ⊗ (0, ω)
        val dw = 0.5 * (-x * ox - y * oy - z * oz)
        val dx = 0.5 * (w * ox + y * oz - z * oy)
        val dy = 0.5 * (w * oy - x * oz + z * ox)
        val dz = 0.5 * (w * oz + x * oy - y * ox)
        q = Quat(w + dw * dt, x + dx * dt, y + dy * dt, z + dz * dt).normalized()
    }

    companion object {
        const val G = 9.80665
        const val DEFAULT_KP = 0.15
        const val DEFAULT_KI = 0.02

        /**
         * 加速度計權重：|a| 偏離 1 g 超過 10% 開始降低、20% 歸零；
         * 角速度超過 2 rad/s 開始降低、3 rad/s 歸零。
         */
        fun accelWeight(accelNorm: Double, gyroNorm: Double): Double {
            val dev = abs(accelNorm - G) / G
            return ramp(dev, 0.10, 0.20) * ramp(gyroNorm, 2.0, 3.0)
        }

        private fun ramp(v: Double, lo: Double, hi: Double) = when {
            v <= lo -> 1.0
            v >= hi -> 0.0
            else -> (hi - v) / (hi - lo)
        }
    }
}
