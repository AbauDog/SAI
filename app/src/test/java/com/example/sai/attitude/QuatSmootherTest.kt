package com.example.sai.attitude

import com.example.sai.math.Quat
import com.example.sai.pitchQ
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QuatSmootherTest {

    private fun QuatSmoother.q() = Quat(w, x, y, z)

    private fun QuatSmoother.update(q: Quat, dt: Double, tau: Double) = update(q.w, q.x, q.y, q.z, dt, tau)

    @Test
    fun firstValueIsTakenDirectly() {
        val s = QuatSmoother()
        val t = pitchQ(30.0)
        s.update(t, 0.016, 0.1)
        assertEquals(0.0, Quat.angleBetween(t, s.q()), 1e-9)
    }

    @Test
    fun zeroTauDisablesSmoothing() {
        val s = QuatSmoother()
        s.update(Quat.IDENTITY, 0.016, 0.0)
        s.update(pitchQ(40.0), 0.016, 0.0)
        assertEquals(0.0, Quat.angleBetween(pitchQ(40.0), s.q()), 1e-9)
    }

    @Test
    fun convergesAndMovesPartially() {
        val s = QuatSmoother()
        s.update(Quat.IDENTITY, 0.016, 0.1)
        s.update(pitchQ(20.0), 0.016, 0.1)
        val partial = Math.toDegrees(Quat.angleBetween(Quat.IDENTITY, s.q()))
        assertTrue("應只移動一部分：$partial", partial > 1.0 && partial < 10.0)
        repeat(200) { s.update(pitchQ(20.0), 0.016, 0.1) }
        assertEquals(0.0, Quat.angleBetween(pitchQ(20.0), s.q()), 1e-4)
    }

    @Test
    fun negatedTargetIsSameRotation() {
        val s = QuatSmoother()
        val t = pitchQ(10.0)
        s.update(t, 0.016, 0.1)
        s.update(-t, 0.016, 0.1)
        assertEquals(0.0, Quat.angleBetween(t, s.q()), 1e-9)
    }
}
