package com.example.sai.sensor

import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.SystemClock
import com.example.sai.attitude.AttitudeEngine
import com.example.sai.math.Vec3

/** 離心力來源：訂閱加速度計，交給 [AttitudeEngine.onAccelerometer] 扣重力、轉載具座標。 */
class GForceSource(private val sm: SensorManager) : SensorEventListener {

    val available: Boolean get() = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) != null

    private var engine: AttitudeEngine? = null

    fun start(handler: Handler, engine: AttitudeEngine) {
        this.engine = engine
        val s = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return
        sm.registerListener(this, s, SensorManager.SENSOR_DELAY_GAME, 0, handler)
    }

    fun stop() {
        sm.unregisterListener(this)
        engine?.clearG()
        engine = null
    }

    override fun onSensorChanged(event: SensorEvent) {
        val v = event.values
        engine?.onAccelerometer(Vec3(v[0].toDouble(), v[1].toDouble(), v[2].toDouble()), SystemClock.elapsedRealtimeNanos())
    }

    override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit
}
