package com.example.sai.attitude

import com.example.sai.assertVecEquals
import com.example.sai.math.Quat
import com.example.sai.math.Vec3
import com.example.sai.pitchQ
import com.example.sai.rad
import com.example.sai.rollQ
import com.example.sai.yaw
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GForceTest {

    private val g = GForceSolver.G

    /** 載具加速度 a（載具座標）→ 手機加速度計讀值。 */
    private fun accelReading(vehicle: Quat, mount: Quat, aVehicle: Vec3): Vec3 {
        val device = vehicle * mount
        // 世界座標的比力 f = a − g_vec = R_vehicle·a + (0,0,g)
        val fWorld = vehicle.rotate(aVehicle) + Vec3(0.0, 0.0, g)
        return device.conjugate().rotate(fWorld)
    }

    @Test
    fun staticIsZeroAtAnyTilt() {
        for (q in listOf(Quat.IDENTITY, pitchQ(30.0), rollQ(-50.0), yaw(70.0) * pitchQ(-20.0) * rollQ(15.0))) {
            val f = q.conjugate().rotate(Vec3(0.0, 0.0, g))
            assertVecEquals(Vec3.ZERO, GForceSolver.vehicleLinearAccel(f, q, Quat.IDENTITY), 1e-9)
        }
    }

    @Test
    fun uprightMountTurningAndBraking() {
        val mount = Quat.fromAxisAngle(Vec3.X, rad(90.0))     // 手機直立面向駕駛
        val vehicle = yaw(40.0)
        val cal = MountCalibration.compute(vehicle * mount, 0, 0L)!!
        val cases = listOf(
            Vec3(-0.3 * g, 0.0, 0.0),     // 左轉：向心加速度朝左
            Vec3(0.0, -0.5 * g, 0.0),     // 煞車
            Vec3(0.0, 0.0, 0.2 * g),      // 往上顛
            Vec3(0.2 * g, 0.3 * g, -0.1 * g),
        )
        for (a in cases) {
            val f = accelReading(vehicle, mount, a)
            assertVecEquals(a, GForceSolver.vehicleLinearAccel(f, vehicle * mount, cal.c), 1e-9)
        }
    }

    @Test
    fun engineUsesActiveCalibration() {
        val mount = Quat.fromAxisAngle(Vec3.X, rad(90.0))
        val e = AttitudeEngine()
        e.onDeviceAttitude(mount, 0L, false, SourceKind.GAME_ROTATION_VECTOR)
        e.calibrateNow(0)
        e.onAccelerometer(accelReading(Quat.IDENTITY, mount, Vec3(0.0, 0.4 * g, 0.0)), 1L)
        val s = e.latestG!!
        assertEquals(0.0, s.right, 1e-9)
        assertEquals(0.4 * g, s.forward, 1e-9)
        assertEquals(0.0, s.up, 1e-9)
    }

    @Test
    fun demoSourceHasNoGForce() {
        val e = AttitudeEngine()
        e.onDeviceAttitude(Quat.IDENTITY, 0L, false, SourceKind.DEMO, vehicleFrame = true)
        e.onAccelerometer(Vec3(0.0, 0.0, g), 1L)
        assertNull(e.latestG)
    }
}
