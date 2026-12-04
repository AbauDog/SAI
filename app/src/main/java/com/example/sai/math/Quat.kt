package com.example.sai.math

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 單位四元數（Hamilton 慣例），表示「把局部座標的向量轉到世界座標」的旋轉：
 * `v_world = q.toMat3() * v_local`，且 `(a * b).toMat3() == a.toMat3() * b.toMat3()`。
 */
data class Quat(val w: Double, val x: Double, val y: Double, val z: Double) {

    operator fun times(o: Quat) = Quat(
        w * o.w - x * o.x - y * o.y - z * o.z,
        w * o.x + x * o.w + y * o.z - z * o.y,
        w * o.y - x * o.z + y * o.w + z * o.x,
        w * o.z + x * o.y - y * o.x + z * o.w,
    )

    operator fun unaryMinus() = Quat(-w, -x, -y, -z)

    fun conjugate() = Quat(w, -x, -y, -z)

    fun norm() = sqrt(w * w + x * x + y * y + z * z)

    fun normalized(): Quat {
        val n = norm()
        require(n > 1e-12) { "零四元數無法正規化" }
        return Quat(w / n, x / n, y / n, z / n)
    }

    infix fun dot(o: Quat) = w * o.w + x * o.x + y * o.y + z * o.z

    fun toMat3(): Mat3 {
        val xx = x * x; val yy = y * y; val zz = z * z
        val xy = x * y; val xz = x * z; val yz = y * z
        val wx = w * x; val wy = w * y; val wz = w * z
        return Mat3(
            doubleArrayOf(
                1 - 2 * (yy + zz), 2 * (xy - wz), 2 * (xz + wy),
                2 * (xy + wz), 1 - 2 * (xx + zz), 2 * (yz - wx),
                2 * (xz - wy), 2 * (yz + wx), 1 - 2 * (xx + yy),
            )
        )
    }

    fun rotate(v: Vec3): Vec3 = toMat3() * v

    companion object {
        val IDENTITY = Quat(1.0, 0.0, 0.0, 0.0)

        fun fromAxisAngle(axis: Vec3, angleRad: Double): Quat {
            val a = axis.normalized()
            val h = angleRad / 2
            val s = sin(h)
            return Quat(cos(h), a.x * s, a.y * s, a.z * s)
        }

        /** 由旋轉矩陣轉成四元數（Shepperd 法，數值穩定）。 */
        fun fromMat3(m: Mat3): Quat {
            val m00 = m[0, 0]; val m01 = m[0, 1]; val m02 = m[0, 2]
            val m10 = m[1, 0]; val m11 = m[1, 1]; val m12 = m[1, 2]
            val m20 = m[2, 0]; val m21 = m[2, 1]; val m22 = m[2, 2]
            val tr = m00 + m11 + m22
            val q = when {
                tr > 0 -> {
                    val s = sqrt(tr + 1.0) * 2
                    Quat(0.25 * s, (m21 - m12) / s, (m02 - m20) / s, (m10 - m01) / s)
                }
                m00 > m11 && m00 > m22 -> {
                    val s = sqrt(1.0 + m00 - m11 - m22) * 2
                    Quat((m21 - m12) / s, 0.25 * s, (m01 + m10) / s, (m02 + m20) / s)
                }
                m11 > m22 -> {
                    val s = sqrt(1.0 + m11 - m00 - m22) * 2
                    Quat((m02 - m20) / s, (m01 + m10) / s, 0.25 * s, (m12 + m21) / s)
                }
                else -> {
                    val s = sqrt(1.0 + m22 - m00 - m11) * 2
                    Quat((m10 - m01) / s, (m02 + m20) / s, (m12 + m21) / s, 0.25 * s)
                }
            }
            return q.normalized()
        }

        /** 把單位向量 [from] 轉到單位向量 [to] 的最短旋轉。 */
        fun fromTwoVectors(from: Vec3, to: Vec3): Quat {
            val a = from.normalized()
            val b = to.normalized()
            val d = a dot b
            if (d < -0.999999) {
                // 方向相反：任取一條與 a 垂直的軸轉 180°
                var axis = Vec3.X cross a
                if (axis.norm() < 1e-6) axis = Vec3.Y cross a
                val n = axis.normalized()
                return Quat(0.0, n.x, n.y, n.z)
            }
            val c = a cross b
            return Quat(1 + d, c.x, c.y, c.z).normalized()
        }

        /** 兩個旋轉之間的夾角（弧度），q 與 -q 視為相同。 */
        fun angleBetween(a: Quat, b: Quat): Double {
            val d = abs(a.normalized() dot b.normalized()).coerceAtMost(1.0)
            return 2 * kotlin.math.acos(d)
        }
    }
}
