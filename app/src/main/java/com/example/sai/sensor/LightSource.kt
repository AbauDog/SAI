package com.example.sai.sensor

import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager

/** 環境光感應器（lux）。在主執行緒回呼；只保存最後一筆，由呼叫端定時取用。 */
class LightSource(private val sm: SensorManager) : SensorEventListener {

    val sensor: Sensor? = sm.getDefaultSensor(Sensor.TYPE_LIGHT)

    val available: Boolean get() = sensor != null

    /** 最後一筆讀值；尚未收到時為 NaN。 */
    @Volatile
    var lastLux: Float = Float.NaN
        private set

    fun start(): Boolean {
        val s = sensor ?: return false
        lastLux = Float.NaN
        return sm.registerListener(this, s, SensorManager.SENSOR_DELAY_NORMAL)
    }

    fun stop() {
        sm.unregisterListener(this)
    }

    override fun onSensorChanged(event: SensorEvent) {
        lastLux = event.values[0]
    }

    override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit
}
