package com.example.sai.sensor

import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.SystemClock
import com.example.sai.attitude.AttitudeEngine
import com.example.sai.attitude.SourceKind
import com.example.sai.math.Quat
import com.example.sai.math.Vec3
import kotlin.math.exp
import kotlin.math.sqrt

/**
 * 最後備援：只用加速度計（一階低通）。
 * 水平方向任意，但取角只用 z 分量，所以歸零與取角仍正確；任何加速、震動都會讓畫面晃。
 */
class AccelOnlySource(
    private val sm: SensorManager,
    private val samplingPeriod: Int,
) : AttitudeSource, SensorEventListener {

    override val kind = SourceKind.ACCEL_ONLY

    private var engine: AttitudeEngine? = null
    private var lx = 0.0
    private var ly = 0.0
    private var lz = 0.0
    private var lastTs = 0L
    private var accuracyLow = false

    override fun start(handler: Handler, engine: AttitudeEngine) {
        this.engine = engine
        lastTs = 0L
        val accel = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return
        sm.registerListener(this, accel, samplingPeriod, 0, handler)
    }

    override fun stop() {
        sm.unregisterListener(this)
        engine = null
    }

    override fun onSensorChanged(event: SensorEvent) {
        val x = event.values[0].toDouble()
        val y = event.values[1].toDouble()
        val z = event.values[2].toDouble()
        if (lastTs == 0L) {
            lx = x; ly = y; lz = z
        } else {
            val dt = ((event.timestamp - lastTs) / 1e9).coerceIn(0.0, 0.5)
            val a = 1.0 - exp(-dt / TAU_SEC)
            lx += (x - lx) * a; ly += (y - ly) * a; lz += (z - lz) * a
        }
        lastTs = event.timestamp
        if (sqrt(lx * lx + ly * ly + lz * lz) < 1e-3) return
        val q = Quat.fromTwoVectors(Vec3(lx, ly, lz), Vec3.Z)
        engine?.onDeviceAttitude(q, SystemClock.elapsedRealtimeNanos(), accuracyLow, kind)
    }

    override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) {
        accuracyLow = accuracy == SensorManager.SENSOR_STATUS_UNRELIABLE
    }

    companion object {
        const val TAU_SEC = 0.2
    }
}
