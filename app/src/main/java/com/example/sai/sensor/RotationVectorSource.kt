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

/**
 * 系統融合的旋轉向量：`TYPE_GAME_ROTATION_VECTOR`（不用磁力計）或 `TYPE_ROTATION_VECTOR`。
 */
class RotationVectorSource(
    private val sm: SensorManager,
    override val kind: SourceKind,
    private val sensorType: Int,
    private val samplingPeriod: Int,
) : AttitudeSource, SensorEventListener {

    private var engine: AttitudeEngine? = null
    private val v3 = FloatArray(3)
    private val v4 = FloatArray(4)
    private val q = FloatArray(4)

    @Volatile
    private var accuracyLow = false

    override fun start(handler: Handler, engine: AttitudeEngine) {
        this.engine = engine
        val sensor = sm.getDefaultSensor(sensorType) ?: return
        sm.registerListener(this, sensor, samplingPeriod, 0, handler)
    }

    override fun stop() {
        sm.unregisterListener(this)
        engine = null
    }

    override fun onSensorChanged(event: SensorEvent) {
        val values = event.values
        // 部分機種陣列長度為 5，直接丟給 SensorManager 會丟例外：只取前 3 或 4 個
        val src = if (values.size >= 4) {
            System.arraycopy(values, 0, v4, 0, 4); v4
        } else {
            System.arraycopy(values, 0, v3, 0, 3); v3
        }
        SensorManager.getQuaternionFromVector(q, src)   // [w, x, y, z]
        engine?.onDeviceAttitude(
            Quat(q[0].toDouble(), q[1].toDouble(), q[2].toDouble(), q[3].toDouble()),
            SystemClock.elapsedRealtimeNanos(), accuracyLow, kind,
        )
    }

    override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) {
        accuracyLow = accuracy == SensorManager.SENSOR_STATUS_UNRELIABLE
    }
}
