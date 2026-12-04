package com.example.sai.attitude

import com.example.sai.math.Quat
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin

/**
 * 由載具姿態（載具座標 → 世界座標，世界 Y 指磁北、X 指東、Z 朝天）算出航向。
 *
 * 航向 = 機頭方向在水平面上與北方的夾角，順時針 0–360°（北 0、東 90、南 180、西 270）。
 * 機頭接近垂直（俯仰接近 ±90°）時改用機背方向推算，避免亂跳。
 */
object HeadingSolver {

    /** 八個方位（每 45° 一個），索引 = 方位角 / 45。 */
    val DIRECTIONS = arrayOf("北", "東北", "東", "東南", "南", "西南", "西", "西北")

    private const val MIN_HORIZONTAL = 0.2

    fun headingDeg(w: Double, x: Double, y: Double, z: Double): Double {
        // 旋轉矩陣第 2 行（機頭 f）與第 3 行（機背 u）
        val fx = 2 * (x * y - w * z)
        val fy = 1 - 2 * (x * x + z * z)
        val fz = 2 * (y * z + w * x)
        val rad = if (hypot(fx, fy) >= MIN_HORIZONTAL) {
            atan2(fx, fy)
        } else {
            val ux = 2 * (x * z + w * y)
            val uy = 2 * (y * z - w * x)
            val s = if (fz > 0) -1.0 else 1.0   // 機頭朝上時機背朝後，取反方向
            atan2(s * ux, s * uy)
        }
        return normalize(Math.toDegrees(rad))
    }

    fun headingDeg(q: Quat) = headingDeg(q.w, q.x, q.y, q.z)

    /** 轉成 [0, 360)。 */
    fun normalize(deg: Double): Double {
        var d = deg % 360.0
        if (d < 0) d += 360.0
        if (d >= 360.0) d -= 360.0
        return d
    }

    /** 最接近的八方位（各涵蓋 ±22.5°）。 */
    fun direction(deg: Double): String = DIRECTIONS[directionIndex(deg)]

    fun directionIndex(deg: Double): Int = ((normalize(deg) + 22.5) / 45.0).toInt() % 8
}

/** 航向平滑：對 sin、cos 分別做指數平滑，避免 359°↔0° 折返時亂跳。不配置物件。 */
class HeadingSmoother {
    private var s = 0.0
    private var c = 1.0

    var hasValue = false
        private set

    val headingDeg: Double
        get() = HeadingSolver.normalize(Math.toDegrees(atan2(s, c)))

    fun reset() {
        hasValue = false
    }

    fun update(targetDeg: Double, dtSec: Double, tauSec: Double) {
        val r = Math.toRadians(targetDeg)
        val ts = sin(r)
        val tc = cos(r)
        if (!hasValue || tauSec <= 0.0) {
            s = ts; c = tc
            hasValue = true
            return
        }
        if (dtSec <= 0.0) return
        val a = 1.0 - exp(-dtSec / tauSec)
        s += (ts - s) * a
        c += (tc - c) * a
    }
}
