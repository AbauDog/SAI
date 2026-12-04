package com.example.sai.attitude

import com.example.sai.math.Quat
import com.example.sai.math.Vec3

/**
 * 載具座標下的線性加速度（m/s²，已扣除重力）：右、前、上為正。
 * 例：左轉時向心加速度朝左 → [right] 為負；加速 → [forward] 為正。
 */
class GForceSample(
    val right: Double,
    val forward: Double,
    val up: Double,
    val receivedNanos: Long,
)

/**
 * 由加速度計讀值算出載具的線性加速度。
 *
 * 加速度計量的是比力 f = a − g（靜止平放時為 (0,0,+g)），所以
 * a_device = f − Rᵀ·(0,0,g)，再以歸零安裝矩陣 C 轉到載具座標：a_vehicle = Cᵀ·a_device。
 */
object GForceSolver {
    const val G = 9.80665

    /**
     * @param fDevice 加速度計讀值（手機座標）
     * @param qDevice 手機姿態（手機座標 → 世界座標）
     * @param c 安裝矩陣（載具座標 → 手機座標）；未歸零時用單位四元數
     * @return 載具座標的線性加速度 (右, 前, 上)
     */
    fun vehicleLinearAccel(fDevice: Vec3, qDevice: Quat, c: Quat): Vec3 {
        val gravityDevice = qDevice.normalized().conjugate().rotate(Vec3(0.0, 0.0, G))
        return c.normalized().conjugate().rotate(fDevice - gravityDevice)
    }
}
