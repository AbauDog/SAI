package com.example.sai.attitude

import com.example.sai.math.Quat
import com.example.sai.math.Vec3
import com.example.sai.pitchQ
import com.example.sai.rollQ
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.acos

class MahonyFilterTest {

    private val g = MahonyFilter.G
    private val dt = 0.01

    /** 依姿態算出靜止時加速度計讀值（手機座標的「上」× g）。 */
    private fun accelFor(q: Quat): Vec3 = q.toMat3().transpose() * Vec3.Z * g

    /** 估計與真實姿態的傾斜誤差（「上」方向夾角，度）；偏航無法觀測，不計。 */
    private fun tiltErrorDeg(est: Quat, truth: Quat): Double {
        val a = est.toMat3().row(2)
        val b = truth.toMat3().row(2)
        return Math.toDegrees(acos((a dot b).coerceIn(-1.0, 1.0)))
    }

    private fun run(f: MahonyFilter, seconds: Double, gyro: Vec3, accel: Vec3) {
        repeat((seconds / dt).toInt()) { f.update(gyro, accel, dt) }
    }

    @Test
    fun initFromAccelMatchesTilt() {
        val truth = pitchQ(20.0) * rollQ(-15.0)
        val f = MahonyFilter()
        f.initFromAccel(accelFor(truth))
        assertEquals(0.0, tiltErrorDeg(f.q, truth), 1e-6)
    }

    @Test
    fun convergesFromWrongInitialAttitude() {
        val truth = pitchQ(20.0)
        val f = MahonyFilter()
        f.resetTo(truth * rollQ(30.0))
        assertTrue(tiltErrorDeg(f.q, truth) > 25.0)   // 已俯仰 20° 時再繞機頭軸 30°，傾斜差約 28°
        run(f, 3.0, Vec3.ZERO, accelFor(truth))
        val err = tiltErrorDeg(f.q, truth)
        assertTrue("誤差 $err°", err < 0.5)
    }

    @Test
    fun rejectsConstantGyroBias() {
        val truth = Quat.IDENTITY
        val f = MahonyFilter()
        f.resetTo(truth)
        run(f, 180.0, Vec3(0.01, -0.006, 0.0), accelFor(truth))
        val err = tiltErrorDeg(f.q, truth)
        assertTrue("誤差 $err°", err < 0.5)
    }

    @Test
    fun shortLateralAccelerationHasLimitedEffect() {
        val truth = Quat.IDENTITY
        val f = MahonyFilter()
        f.resetTo(truth)
        run(f, 5.0, Vec3.ZERO, accelFor(truth))           // 度過快速收斂期
        // 過彎：側向 0.3 g 持續 2 秒（未加速度計誤導時會偏 16.7°）
        run(f, 2.0, Vec3.ZERO, accelFor(truth) + Vec3(0.3 * g, 0.0, 0.0))
        val err = tiltErrorDeg(f.q, truth)
        assertTrue("誤差 $err°", err < 5.0)
    }

    @Test
    fun accelWeightGating() {
        assertEquals(1.0, MahonyFilter.accelWeight(g, 0.0), 1e-9)
        assertEquals(1.0, MahonyFilter.accelWeight(g * 1.05, 1.0), 1e-9)
        assertEquals(0.5, MahonyFilter.accelWeight(g * 1.15, 0.0), 1e-9)
        assertEquals(0.0, MahonyFilter.accelWeight(g * 1.3, 0.0), 1e-9)
        assertEquals(0.0, MahonyFilter.accelWeight(g, 3.5), 1e-9)
        assertEquals(0.5, MahonyFilter.accelWeight(g, 2.5), 1e-9)
    }

    @Test
    fun followsGyroRotation() {
        // 以 0.5 rad/s 繞 X 轉 1 秒，加速度計同步給正確讀值
        val f = MahonyFilter()
        f.resetTo(Quat.IDENTITY)
        var truth = Quat.IDENTITY
        val step = Quat.fromAxisAngle(Vec3.X, 0.5 * dt)
        repeat(100) {
            truth = truth * step
            f.update(Vec3(0.5, 0.0, 0.0), accelFor(truth), dt)
        }
        val err = tiltErrorDeg(f.q, truth)
        assertTrue("誤差 $err°", err < 0.5)
    }
}
