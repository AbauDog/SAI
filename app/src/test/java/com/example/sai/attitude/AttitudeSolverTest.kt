package com.example.sai.attitude

import com.example.sai.math.Quat
import com.example.sai.pitchQ
import com.example.sai.rollQ
import com.example.sai.yaw
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.abs

class AttitudeSolverTest {

    private val eps = 1e-6

    @Test
    fun levelIsZero() {
        val a = AttitudeSolver.solve(Quat.IDENTITY)
        assertEquals(0.0, a.pitchDeg, eps)
        assertEquals(0.0, a.rollDeg, eps)
    }

    @Test
    fun noseUpIsPositivePitch() {
        val a = AttitudeSolver.solve(pitchQ(10.0))
        assertEquals(10.0, a.pitchDeg, eps)
        assertEquals(0.0, a.rollDeg, eps)
    }

    @Test
    fun rightWingDownIsPositiveRoll() {
        val q = rollQ(15.0)
        // 右翼向量 z 分量應為負（朝下）
        assert(q.rotate(com.example.sai.math.Vec3.X).z < 0)
        val a = AttitudeSolver.solve(q)
        assertEquals(15.0, a.rollDeg, eps)
        assertEquals(0.0, a.pitchDeg, eps)
    }

    @Test
    fun combinedPitchRollWithAnyYaw() {
        for (y in listOf(0.0, 37.0, -120.0, 179.0)) {
            val a = AttitudeSolver.solve(yaw(y) * pitchQ(20.0) * rollQ(-30.0))
            assertEquals(20.0, a.pitchDeg, eps)
            assertEquals(-30.0, a.rollDeg, eps)
        }
    }

    @Test
    fun invertedFlightGivesRoll180() {
        val a = AttitudeSolver.solve(rollQ(180.0))
        assertEquals(180.0, abs(a.rollDeg), eps)
        assertEquals(0.0, a.pitchDeg, eps)
        val b = AttitudeSolver.solve(rollQ(120.0))
        assertEquals(120.0, b.rollDeg, eps)
    }

    @Test
    fun verticalPitchKeepsLastRoll() {
        val out = AttitudeAngles()
        val q = pitchQ(90.0)
        AttitudeSolver.solve(q.w, q.x, q.y, q.z, 12.5, out)
        assertEquals(90.0, out.pitchDeg, 1e-4)
        assertEquals(12.5, out.rollDeg, eps)
    }
}
