package com.example.sai.attitude

import com.example.sai.math.Quat
import com.example.sai.math.Vec3
import com.example.sai.pitchQ
import com.example.sai.rad
import com.example.sai.rollQ
import com.example.sai.yaw
import org.junit.Assert.assertEquals
import org.junit.Test

class HeadingSolverTest {

    private val eps = 1e-6

    /** 世界 Y 指北；yaw(-θ) 讓機頭順時針轉 θ（從上往下看）。 */
    private fun headingOf(q: Quat) = HeadingSolver.headingDeg(q)

    @Test
    fun cardinalHeadings() {
        assertEquals(0.0, headingOf(Quat.IDENTITY), eps)
        assertEquals(90.0, headingOf(yaw(-90.0)), eps)
        assertEquals(180.0, headingOf(yaw(180.0)), eps)
        assertEquals(270.0, headingOf(yaw(90.0)), eps)
        assertEquals(30.0, headingOf(yaw(-30.0)), eps)
    }

    @Test
    fun pitchAndRollDoNotChangeHeading() {
        assertEquals(45.0, headingOf(yaw(-45.0) * pitchQ(20.0) * rollQ(-35.0)), eps)
        assertEquals(300.0, headingOf(yaw(60.0) * pitchQ(-15.0) * rollQ(10.0)), eps)
    }

    @Test
    fun verticalNoseUsesBodyAxis() {
        // 機頭朝東後再抬頭 90°：機頭朝天，機背朝西，航向仍應為東
        assertEquals(90.0, headingOf(yaw(-90.0) * pitchQ(90.0)), 1e-4)
        // 機頭朝東後低頭 90°：機背朝東
        assertEquals(90.0, headingOf(yaw(-90.0) * pitchQ(-90.0)), 1e-4)
    }

    @Test
    fun uprightMountedPhoneAfterCalibration() {
        // 手機直立面向駕駛（螢幕朝後），車頭朝東
        val mount = Quat.fromAxisAngle(Vec3.X, rad(90.0))
        val vehicle = yaw(-90.0)
        val cal = MountCalibration.compute(vehicle * mount, 0, 0L)!!
        assertEquals(90.0, headingOf(cal.vehicle(vehicle * mount)), 1e-6)
        // 車子右轉到南
        val south = yaw(180.0)
        assertEquals(180.0, headingOf(cal.vehicle(south * mount)), 1e-6)
    }

    @Test
    fun directions() {
        assertEquals("北", HeadingSolver.direction(0.0))
        assertEquals("北", HeadingSolver.direction(22.4))
        assertEquals("東北", HeadingSolver.direction(22.6))
        assertEquals("東", HeadingSolver.direction(90.0))
        assertEquals("東南", HeadingSolver.direction(135.0))
        assertEquals("南", HeadingSolver.direction(180.0))
        assertEquals("西南", HeadingSolver.direction(225.0))
        assertEquals("西", HeadingSolver.direction(270.0))
        assertEquals("西北", HeadingSolver.direction(315.0))
        assertEquals("北", HeadingSolver.direction(350.0))
        assertEquals("北", HeadingSolver.direction(-5.0))
    }

    @Test
    fun normalize() {
        assertEquals(350.0, HeadingSolver.normalize(-10.0), eps)
        assertEquals(0.0, HeadingSolver.normalize(360.0), eps)
        assertEquals(10.0, HeadingSolver.normalize(730.0), eps)
    }
}

class HeadingSmootherTest {

    @Test
    fun wrapsAroundNorth() {
        val s = HeadingSmoother()
        s.update(350.0, 0.016, 0.25)
        repeat(300) { s.update(10.0, 0.016, 0.25) }
        assertEquals(10.0, s.headingDeg, 1e-3)
    }

    @Test
    fun passesThroughNorthNotSouth() {
        val s = HeadingSmoother()
        s.update(350.0, 0.016, 0.25)
        s.update(10.0, 0.05, 0.25)
        val h = s.headingDeg
        // 走最短路徑（經過北），中途值應在 350–10 之間，而不是 180 附近
        assert(h > 345.0 || h < 15.0) { "中途航向 $h" }
    }
}
