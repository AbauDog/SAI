package com.example.sai.attitude

import com.example.sai.math.Quat
import com.example.sai.math.Vec3
import com.example.sai.pitchQ
import com.example.sai.rad
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AttitudeEngineTest {

    private val upright = Quat.fromAxisAngle(Vec3.X, rad(90.0))

    @Test
    fun noDataCannotCalibrate() {
        assertTrue(AttitudeEngine().calibrateNow(0) is CalibrationResult.NoData)
    }

    @Test
    fun calibrateThenTilt() {
        val e = AttitudeEngine()
        e.onDeviceAttitude(upright, 1_000_000_000L, false, SourceKind.GAME_ROTATION_VECTOR)
        val r = e.calibrateNow(0)
        assertTrue(r is CalibrationResult.Ok)
        assertFalse((r as CalibrationResult.Ok).wasMoving)
        e.onDeviceAttitude(pitchQ(-8.0) * upright, 1_020_000_000L, false, SourceKind.GAME_ROTATION_VECTOR)
        val a = AttitudeSolver.solve(e.latest!!.vehicle)
        assertEquals(-8.0, a.pitchDeg, 0.01)
        assertEquals(0.0, a.rollDeg, 0.01)
    }

    @Test
    fun rotationMismatchDisablesCalibration() {
        val e = AttitudeEngine()
        e.onDeviceAttitude(upright, 0L, false, SourceKind.GAME_ROTATION_VECTOR)
        e.calibrateNow(0)
        assertTrue(e.calibrationActive)
        e.displayRotation = 1
        assertFalse(e.calibrationActive)
        assertTrue(e.calibrationMismatch)
        e.onDeviceAttitude(upright, 20_000_000L, false, SourceKind.GAME_ROTATION_VECTOR)
        // 失效時以手機平放為水平：直立手機 = 機頭朝上 90°
        assertEquals(90.0, AttitudeSolver.solve(e.latest!!.vehicle).pitchDeg, 0.01)
    }

    @Test
    fun vehicleFrameSkipsCalibration() {
        val e = AttitudeEngine()
        e.onDeviceAttitude(upright, 0L, false, SourceKind.GAME_ROTATION_VECTOR)
        e.calibrateNow(0)
        e.onDeviceAttitude(pitchQ(5.0), 20_000_000L, false, SourceKind.DEMO, vehicleFrame = true)
        assertEquals(5.0, AttitudeSolver.solve(e.latest!!.vehicle).pitchDeg, 1e-6)
    }

    @Test
    fun movingDetection() {
        val e = AttitudeEngine()
        var t = 0L
        // 以 1 rad/s 持續轉動 1 秒
        for (i in 0..50) {
            e.onDeviceAttitude(Quat.fromAxisAngle(Vec3.X, i * 0.02), t, false, SourceKind.GAME_ROTATION_VECTOR)
            t += 20_000_000L
        }
        val r = e.calibrateNow(0) as CalibrationResult.Ok
        assertTrue(r.wasMoving)
    }
}
