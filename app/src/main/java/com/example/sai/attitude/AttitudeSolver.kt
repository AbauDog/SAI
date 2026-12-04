package com.example.sai.attitude

import com.example.sai.math.Quat
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.hypot

/** 可重複使用的輸出物件（繪製迴圈中不配置新物件）。 */
class AttitudeAngles {
    var pitchDeg = 0.0
    var rollDeg = 0.0
}

/**
 * 由載具姿態（載具座標 → 世界座標）取出俯仰與滾轉。
 *
 * 載具座標：X 右翼、Y 機頭、Z 機背。
 * - 俯仰：機頭朝上為正，`asin(f.z)`。
 * - 滾轉：右翼朝下為正，`atan2(-r.z, u.z)`。
 */
object AttitudeSolver {

    /** 俯仰接近 ±90° 時滾轉無法定義的門檻。 */
    private const val GIMBAL_EPS = 1e-3

    fun solve(w: Double, x: Double, y: Double, z: Double, lastRollDeg: Double, out: AttitudeAngles) {
        // 旋轉矩陣第 3 列（z 分量）：r.z、f.z、u.z
        val rz = 2 * (x * z - w * y)
        val fz = 2 * (y * z + w * x)
        val uz = 1 - 2 * (x * x + y * y)
        out.pitchDeg = Math.toDegrees(asin(fz.coerceIn(-1.0, 1.0)))
        out.rollDeg = if (hypot(rz, uz) < GIMBAL_EPS) lastRollDeg else Math.toDegrees(atan2(-rz, uz))
    }

    fun solve(q: Quat, lastRollDeg: Double = 0.0): AttitudeAngles {
        val out = AttitudeAngles()
        solve(q.w, q.x, q.y, q.z, lastRollDeg, out)
        return out
    }
}
