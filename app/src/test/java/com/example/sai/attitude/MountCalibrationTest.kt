package com.example.sai.attitude

import com.example.sai.math.Mat3
import com.example.sai.math.Quat
import com.example.sai.math.Vec3
import com.example.sai.pitchQ
import com.example.sai.rad
import com.example.sai.rollQ
import com.example.sai.yaw
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 手機以不同方式固定在載具上：qMount 把手機座標轉成載具座標，
 * 手機姿態 = 載具姿態 × qMount。
 */
class MountCalibrationTest {

    private class Mount(val name: String, val q: Quat, val rotation: Int)

    private val mounts = listOf(
        Mount("平放", Quat.IDENTITY, 0),
        // 直立直式面向駕駛：手機 Y → 載具上、手機 Z → 載具後
        Mount("直立直式", Quat.fromAxisAngle(Vec3.X, rad(90.0)), 0),
        Mount("斜放 45°", Quat.fromAxisAngle(Vec3.X, rad(45.0)), 0),
        // 橫式 ROTATION_90（手機逆時針轉）：螢幕右方 = 手機 -Y
        Mount("直立橫式 90", Quat.fromMat3(Mat3.fromColumns(Vec3(0.0, 0.0, 1.0), Vec3(-1.0, 0.0, 0.0), Vec3(0.0, -1.0, 0.0))), 1),
        // 橫式 ROTATION_270（手機順時針轉）：螢幕右方 = 手機 +Y
        Mount("直立橫式 270", Quat.fromMat3(Mat3.fromColumns(Vec3(0.0, 0.0, -1.0), Vec3(1.0, 0.0, 0.0), Vec3(0.0, -1.0, 0.0))), 3),
        // 倒直式 ROTATION_180：螢幕右方 = 手機 -X
        Mount("倒直式", Quat.fromMat3(Mat3.fromColumns(Vec3(-1.0, 0.0, 0.0), Vec3(0.0, 0.0, -1.0), Vec3(0.0, -1.0, 0.0))), 2),
    )

    private val yaws = listOf(0.0, 73.0, -150.0)
    private val eps = 0.01

    private fun angles(cal: MountCalibration, vehicle: Quat, mount: Mount) =
        AttitudeSolver.solve(cal.vehicle(vehicle * mount.q))

    private fun calibrate(mount: Mount, yawDeg: Double): MountCalibration {
        val cal = MountCalibration.compute(yaw(yawDeg) * mount.q, mount.rotation, 0L)
        assertNotNull("${mount.name} 應可歸零", cal)
        return cal!!
    }

    @Test
    fun screenRightMountsAreConsistent() {
        // 驗證測試本身的安裝定義：螢幕右方對到載具右翼
        for (m in mounts) {
            assertEquals(m.name, 1.0, m.q.rotate(MountCalibration.screenRight(m.rotation)) dot Vec3.X, 1e-9)
        }
    }

    @Test
    fun zeroAfterCalibration() {
        for (m in mounts) for (y in yaws) {
            val cal = calibrate(m, y)
            val a = angles(cal, yaw(y), m)
            assertEquals("${m.name} yaw=$y pitch", 0.0, a.pitchDeg, eps)
            assertEquals("${m.name} yaw=$y roll", 0.0, a.rollDeg, eps)
        }
    }

    @Test
    fun vehiclePitchShowsAsPitch() {
        for (m in mounts) for (y in yaws) {
            val cal = calibrate(m, y)
            val a = angles(cal, yaw(y) * pitchQ(10.0), m)
            assertEquals("${m.name} pitch", 10.0, a.pitchDeg, eps)
            assertEquals("${m.name} roll", 0.0, a.rollDeg, eps)
        }
    }

    @Test
    fun vehicleRollShowsAsRoll() {
        for (m in mounts) for (y in yaws) {
            val cal = calibrate(m, y)
            val a = angles(cal, yaw(y) * rollQ(10.0), m)
            assertEquals("${m.name} roll", 10.0, a.rollDeg, eps)
            assertEquals("${m.name} pitch", 0.0, a.pitchDeg, eps)
        }
    }

    @Test
    fun yawDoesNotAffectReading() {
        for (m in mounts) {
            val cal = calibrate(m, 20.0)
            val a = angles(cal, yaw(110.0), m)
            assertEquals(m.name, 0.0, a.pitchDeg, eps)
            assertEquals(m.name, 0.0, a.rollDeg, eps)
            val b = angles(cal, yaw(-60.0) * pitchQ(-5.0) * rollQ(25.0), m)
            assertEquals(m.name, -5.0, b.pitchDeg, eps)
            assertEquals(m.name, 25.0, b.rollDeg, eps)
        }
    }

    @Test
    fun rejectWhenScreenRightIsVertical() {
        // 手機直立橫式擺放，但畫面方向設成直式：螢幕右方朝上
        val landscape = mounts.first { it.rotation == 1 }
        assertNull(MountCalibration.compute(landscape.q, 0, 0L))
    }

    @Test
    fun serializationRoundTrip() {
        val cal = calibrate(mounts[1], 33.0)
        val back = MountCalibration.deserialize(cal.serialize())
        assertNotNull(back)
        assertEquals(cal.displayRotation, back!!.displayRotation)
        assertEquals(cal.timeMs, back.timeMs)
        assertEquals(0.0, Quat.angleBetween(cal.c, back.c), 1e-9)
    }

    @Test
    fun deserializeRejectsBadData() {
        assertNull(MountCalibration.deserialize(null))
        assertNull(MountCalibration.deserialize(""))
        assertNull(MountCalibration.deserialize("1;a;b;c;d;0;0"))
        assertNull(MountCalibration.deserialize("2;1;0;0;0;0;0"))          // 版本不符
        assertNull(MountCalibration.deserialize("1;5;0;0;0;0;0"))          // 不是單位四元數
        assertNull(MountCalibration.deserialize("1;1;0;0;0;7;0"))          // 畫面方向錯誤
        assertNull(MountCalibration.deserialize("1;1;0;0;0;0"))            // 欄位不足
    }
}
