package com.example.sai.math

import com.example.sai.assertMatEquals
import com.example.sai.assertVecEquals
import com.example.sai.rad
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Random

class QuatTest {

    private fun randomQuat(rnd: Random) =
        Quat(rnd.nextGaussian(), rnd.nextGaussian(), rnd.nextGaussian(), rnd.nextGaussian()).normalized()

    @Test
    fun rotateAboutZ90MapsXToY() {
        val q = Quat.fromAxisAngle(Vec3.Z, rad(90.0))
        assertVecEquals(Vec3.Y, q.rotate(Vec3.X))
    }

    @Test
    fun productMatchesMatrixProduct() {
        val rnd = Random(1)
        repeat(50) {
            val a = randomQuat(rnd)
            val b = randomQuat(rnd)
            assertMatEquals(a.toMat3() * b.toMat3(), (a * b).toMat3())
        }
    }

    @Test
    fun fromMat3RoundTrip() {
        val rnd = Random(2)
        repeat(200) {
            val q = randomQuat(rnd)
            assertMatEquals(q.toMat3(), Quat.fromMat3(q.toMat3()).toMat3())
        }
    }

    @Test
    fun fromTwoVectorsMapsFromToTo() {
        val rnd = Random(3)
        repeat(100) {
            val a = Vec3(rnd.nextGaussian(), rnd.nextGaussian(), rnd.nextGaussian()).normalized()
            val b = Vec3(rnd.nextGaussian(), rnd.nextGaussian(), rnd.nextGaussian()).normalized()
            assertVecEquals(b, Quat.fromTwoVectors(a, b).rotate(a), 1e-9)
        }
        // 相反方向
        assertVecEquals(-Vec3.Z, Quat.fromTwoVectors(Vec3.Z, -Vec3.Z).rotate(Vec3.Z), 1e-9)
        assertVecEquals(-Vec3.X, Quat.fromTwoVectors(Vec3.X, -Vec3.X).rotate(Vec3.X), 1e-9)
    }

    @Test
    fun angleBetweenTreatsNegatedAsSame() {
        val q = Quat.fromAxisAngle(Vec3.X, rad(30.0))
        assertEquals(0.0, Quat.angleBetween(q, -q), 1e-6)
        assertEquals(rad(30.0), Quat.angleBetween(Quat.IDENTITY, q), 1e-9)
    }
}
