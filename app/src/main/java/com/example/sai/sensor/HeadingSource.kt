package com.example.sai.sensor

import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.SystemClock
import com.example.sai.attitude.AttitudeEngine
import com.example.sai.math.Mat3
import com.example.sai.math.Quat

/**
 * 羅盤來源：需要以磁北為準的手機姿態。
 * - 首選 `TYPE_ROTATION_VECTOR`（系統融合，含磁力計）。
 * - 沒有時改用加速度計＋磁力計（`SensorManager.getRotationMatrix`，含傾斜補償）。
 * 另外訂閱磁力計（低頻）只為了取得精度，提示使用者校正。
 */
class HeadingSource(private val sm: SensorManager) : SensorEventListener {

    enum class Mode { ROTATION_VECTOR, ACCEL_MAG, NONE }

    val mode: Mode = when {
        sm.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD) == null -> Mode.NONE
        sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR) != null -> Mode.ROTATION_VECTOR
        sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) != null -> Mode.ACCEL_MAG
        else -> Mode.NONE
    }

    val available: Boolean get() = mode != Mode.NONE

    private var engine: AttitudeEngine? = null

    @Volatile
    private var magAccuracy = SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM

    private val v3 = FloatArray(3)
    private val v4 = FloatArray(4)
    private val q = FloatArray(4)
    private val gravity = FloatArray(3)
    private val geomagnetic = FloatArray(3)
    private var hasGravity = false
    private var hasMag = false
    private val r = FloatArray(9)
    private val rd = DoubleArray(9)

    fun start(handler: Handler, engine: AttitudeEngine) {
        this.engine = engine
        hasGravity = false
        hasMag = false
        when (mode) {
            Mode.ROTATION_VECTOR -> {
                sm.registerListener(this, sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR), SensorManager.SENSOR_DELAY_GAME, 0, handler)
                sm.registerListener(this, sm.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD), SensorManager.SENSOR_DELAY_NORMAL, 0, handler)
            }
            Mode.ACCEL_MAG -> {
                sm.registerListener(this, sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER), SensorManager.SENSOR_DELAY_GAME, 0, handler)
                sm.registerListener(this, sm.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD), SensorManager.SENSOR_DELAY_GAME, 0, handler)
            }
            Mode.NONE -> Unit
        }
    }

    fun stop() {
        sm.unregisterListener(this)
        engine?.clearHeading()
        engine = null
    }

    override fun onSensorChanged(event: SensorEvent) {
        val e = engine ?: return
        when (event.sensor.type) {
            Sensor.TYPE_ROTATION_VECTOR -> {
                val values = event.values
                val src = if (values.size >= 4) {
                    System.arraycopy(values, 0, v4, 0, 4); v4
                } else {
                    System.arraycopy(values, 0, v3, 0, 3); v3
                }
                SensorManager.getQuaternionFromVector(q, src)
                e.onMagneticAttitude(
                    Quat(q[0].toDouble(), q[1].toDouble(), q[2].toDouble(), q[3].toDouble()),
                    SystemClock.elapsedRealtimeNanos(), magAccuracy,
                )
            }
            Sensor.TYPE_ACCELEROMETER -> {
                lowPass(event.values, gravity, hasGravity)
                hasGravity = true
            }
            Sensor.TYPE_MAGNETIC_FIELD -> {
                magAccuracy = event.accuracy
                if (mode != Mode.ACCEL_MAG) return
                lowPass(event.values, geomagnetic, hasMag)
                hasMag = true
                if (hasGravity && SensorManager.getRotationMatrix(r, null, gravity, geomagnetic)) {
                    for (i in 0..8) rd[i] = r[i].toDouble()
                    e.onMagneticAttitude(Quat.fromMat3(Mat3(rd.copyOf())), SystemClock.elapsedRealtimeNanos(), magAccuracy)
                }
            }
        }
    }

    private fun lowPass(input: FloatArray, out: FloatArray, initialized: Boolean) {
        for (i in 0..2) out[i] = if (initialized) out[i] + (input[i] - out[i]) * ALPHA else input[i]
    }

    override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) {
        if (sensor.type == Sensor.TYPE_MAGNETIC_FIELD) magAccuracy = accuracy
    }

    companion object {
        private const val ALPHA = 0.15f
    }
}
