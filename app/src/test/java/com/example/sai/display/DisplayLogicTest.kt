package com.example.sai.display

import com.example.sai.display.DayNightStateMachine.State
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DayNightStateMachineTest {

    @Test
    fun initialStateFromFirstReading() {
        assertEquals(State.NIGHT, DayNightStateMachine().update(2.0, 0))
        assertEquals(State.DAY, DayNightStateMachine().update(100.0, 0))
        assertEquals(State.DAY, DayNightStateMachine().update(15.0, 0))   // 介於兩門檻 → 日間
    }

    @Test
    fun switchesToNightAfterHold() {
        val m = DayNightStateMachine()
        m.update(100.0, 0)
        assertEquals(State.DAY, m.update(2.0, 1000))
        assertEquals(State.DAY, m.update(2.0, 3900))
        assertEquals(State.NIGHT, m.update(2.0, 4000))
    }

    @Test
    fun interruptionResetsTimer() {
        val m = DayNightStateMachine()
        m.update(100.0, 0)
        m.update(2.0, 1000)
        m.update(100.0, 3000)                     // 中斷
        assertEquals(State.DAY, m.update(2.0, 3500))
        assertEquals(State.DAY, m.update(2.0, 6400))
        assertEquals(State.NIGHT, m.update(2.0, 6500))
    }

    @Test
    fun betweenThresholdsNeverSwitches() {
        val m = DayNightStateMachine()
        m.update(2.0, 0)
        var t = 0L
        repeat(100) {
            t += 500
            assertEquals(State.NIGHT, m.update(if (it % 2 == 0) 10.0 else 20.0, t))
        }
    }

    @Test
    fun switchesBackToDayAfterHold() {
        val m = DayNightStateMachine()
        m.update(2.0, 0)
        assertEquals(State.NIGHT, m.update(30.0, 100))
        assertEquals(State.NIGHT, m.update(30.0, 3000))
        assertEquals(State.DAY, m.update(30.0, 3100))
    }
}

class BrightnessCurveTest {

    @Test
    fun boundsAndTable() {
        assertEquals(0.02, BrightnessCurve.fromLux(0.0), 1e-9)
        assertEquals(0.02, BrightnessCurve.fromLux(2.0), 1e-9)
        assertEquals(0.22, BrightnessCurve.fromLux(10.0), 0.01)
        assertEquals(0.55, BrightnessCurve.fromLux(100.0), 0.01)
        assertEquals(0.90, BrightnessCurve.fromLux(1000.0), 0.01)
        assertEquals(1.0, BrightnessCurve.fromLux(2000.0), 1e-9)
        assertEquals(1.0, BrightnessCurve.fromLux(50000.0), 1e-9)
    }

    @Test
    fun monotonic() {
        var last = 0.0
        var lux = 0.0
        while (lux < 5000) {
            val b = BrightnessCurve.fromLux(lux)
            assertTrue(b >= last)
            last = b
            lux += 7.3
        }
    }

    @Test
    fun offsetAndNightCap() {
        assertEquals(2 * BrightnessCurve.fromLux(10.0), BrightnessCurve.fromLux(10.0, offsetStops = 1.0), 1e-9)
        assertEquals(1.0, BrightnessCurve.fromLux(100.0, offsetStops = 1.0), 1e-9)   // 0.55×2 超過上限
        assertEquals(0.01, BrightnessCurve.fromLux(0.0, offsetStops = -2.0), 1e-9)
        assertEquals(0.15, BrightnessCurve.fromLux(1000.0, night = true), 1e-9)
        assertEquals(0.02, BrightnessCurve.fromLux(0.0, night = true), 1e-9)
    }
}

class LightFilterTest {

    @Test
    fun firstValueIsTaken() {
        val f = LightFilter()
        assertEquals(50.0, f.update(50.0, 0), 1e-9)
    }

    @Test
    fun fallsSlowerThanRises() {
        val up = LightFilter().apply { update(10.0, 0) }
        val down = LightFilter().apply { update(1000.0, 0) }
        val u = up.update(1000.0, 1000)
        val d = down.update(10.0, 1000)
        // 對數域進度：上升 1-e^-1 ≈ 63%，下降 1-e^-0.5 ≈ 39%
        val upProgress = (Math.log(1 + u) - Math.log(11.0)) / (Math.log(1001.0) - Math.log(11.0))
        val downProgress = (Math.log(1001.0) - Math.log(1 + d)) / (Math.log(1001.0) - Math.log(11.0))
        assertEquals(0.632, upProgress, 0.01)
        assertEquals(0.393, downProgress, 0.01)
    }
}

class ReadoutFormatTest {

    private fun fmt(roll: Double, pitch: Double): String {
        val buf = CharArray(ReadoutFormat.BUFFER_SIZE)
        val n = ReadoutFormat.format(roll, pitch, buf)
        return String(buf, 0, n)
    }

    @Test
    fun formats() {
        assertEquals("R:+9.9° P:-5.1°", fmt(9.94, -5.06))
        assertEquals("R:+0.0° P:+0.0°", fmt(-0.04, 0.0))
        assertEquals("R:-180.0° P:+90.0°", fmt(-179.96, 90.0))
        assertEquals("R:+12.0° P:-0.5°", fmt(11.96, -0.5))
    }
}
