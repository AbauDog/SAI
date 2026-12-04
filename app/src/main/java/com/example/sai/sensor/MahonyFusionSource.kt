package com.example.sai.sensor

import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.SystemClock
import com.example.sai.attitude.AttitudeEngine
import com.example.sai.attitude.MahonyFilter
import com.example.sai.attitude.SourceKind
import com.example.sai.math.Vec3

/** 自建融合：陀螺儀＋加速度計，交給 [MahonyFilter]。 */
class MahonyFusionSource(
    private val sm: SensorManager,
    private val samplingPeriod: Int,
    kp: Double,
    ki: Double,
) : AttitudeSource, SensorEventListener {

    override val kind = SourceKind.MAHONY

    private val filter = MahonyFilter(kp, ki)
    private var engine: AttitudeEngine? = null
    private var ax = 0.0
    private var ay = 0.0
    private var az = 0.0
    private var hasAccel = false
    private var lastGyroTs = 0L
    private var accuracyLow = false

    override fun start(handler: Handler, engine: AttitudeEngine) {
        this.engine = engine
        filter.reset()
        hasAccel = false
        lastGyroTs = 0L
        val gyro = sm.getDefaultSensor(Sensor.TYPE_GYROSCOPE) ?: return
        val accel = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return
        sm.registerListener(this, accel, samplingPeriod, 0, handler)
        sm.registerListener(this, gyro, samplingPeriod, 0, handler)
    }

    override fun stop() {
        sm.unregisterListener(this)
        engine = null
    }

    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_ACCELEROMETER -> {
                ax = event.values[0].toDouble()
                ay = event.values[1].toDouble()
                az = event.values[2].toDouble()
                if (!hasAccel) {
                    hasAccel = true
                    filter.initFromAccel(Vec3(ax, ay, az))
                }
            }
            Sensor.TYPE_GYROSCOPE -> {
                if (!hasAccel) return
                val ts = event.timestamp
                if (lastGyroTs == 0L) {
                    lastGyroTs = ts
                    return
                }
                val dt = (ts - lastGyroTs) / 1e9
                lastGyroTs = ts
                filter.update(
                    Vec3(event.values[0].toDouble(), event.values[1].toDouble(), event.values[2].toDouble()),
                    Vec3(ax, ay, az), dt,
                )
                engine?.onDeviceAttitude(filter.q, SystemClock.elapsedRealtimeNanos(), accuracyLow, kind)
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) {
        if (sensor.type == Sensor.TYPE_GYROSCOPE) {
            accuracyLow = accuracy == SensorManager.SENSOR_STATUS_UNRELIABLE
        }
    }
}
