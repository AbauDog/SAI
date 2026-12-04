package com.example.sai.math

/** 3×3 矩陣（列優先，不可變）。 */
class Mat3(private val m: DoubleArray) {
    init {
        require(m.size == 9)
    }

    operator fun get(row: Int, col: Int) = m[row * 3 + col]

    operator fun times(o: Mat3): Mat3 {
        val out = DoubleArray(9)
        for (r in 0..2) for (c in 0..2) {
            out[r * 3 + c] = this[r, 0] * o[0, c] + this[r, 1] * o[1, c] + this[r, 2] * o[2, c]
        }
        return Mat3(out)
    }

    operator fun times(v: Vec3) = Vec3(
        m[0] * v.x + m[1] * v.y + m[2] * v.z,
        m[3] * v.x + m[4] * v.y + m[5] * v.z,
        m[6] * v.x + m[7] * v.y + m[8] * v.z,
    )

    fun transpose() = Mat3(doubleArrayOf(m[0], m[3], m[6], m[1], m[4], m[7], m[2], m[5], m[8]))

    fun column(c: Int) = Vec3(this[0, c], this[1, c], this[2, c])

    fun row(r: Int) = Vec3(this[r, 0], this[r, 1], this[r, 2])

    companion object {
        val IDENTITY = Mat3(doubleArrayOf(1.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 1.0))

        /** 以三個行向量組成矩陣。 */
        fun fromColumns(a: Vec3, b: Vec3, c: Vec3) = Mat3(
            doubleArrayOf(a.x, b.x, c.x, a.y, b.y, c.y, a.z, b.z, c.z)
        )
    }
}
