package com.example.sai

import com.example.sai.math.Mat3
import com.example.sai.math.Quat
import com.example.sai.math.Vec3
import org.junit.Assert.assertEquals

fun rad(deg: Double) = Math.toRadians(deg)

/** 繞世界 Z 軸（偏航）。 */
fun yaw(deg: Double) = Quat.fromAxisAngle(Vec3.Z, rad(deg))

/** 繞載具 X 軸（右翼軸）：正值機頭朝上。 */
fun pitchQ(deg: Double) = Quat.fromAxisAngle(Vec3.X, rad(deg))

/** 繞載具 Y 軸（機頭軸）：正值右翼朝下。 */
fun rollQ(deg: Double) = Quat.fromAxisAngle(Vec3.Y, rad(deg))

fun assertVecEquals(expected: Vec3, actual: Vec3, delta: Double = 1e-9) {
    assertEquals("x", expected.x, actual.x, delta)
    assertEquals("y", expected.y, actual.y, delta)
    assertEquals("z", expected.z, actual.z, delta)
}

fun assertMatEquals(expected: Mat3, actual: Mat3, delta: Double = 1e-9) {
    for (r in 0..2) for (c in 0..2) assertEquals("[$r,$c]", expected[r, c], actual[r, c], delta)
}
