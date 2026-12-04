package com.example.sai.sensor

import android.hardware.Sensor
import android.hardware.SensorManager
import com.example.sai.attitude.SourceKind
import com.example.sai.settings.Settings

/** 依手機能力挑選姿態來源，並建立來源物件。 */
object SensorSelector {

    /** 自動模式的優先順序。 */
    private val AUTO_ORDER = listOf(
        SourceKind.GAME_ROTATION_VECTOR,
        SourceKind.MAHONY,
        SourceKind.ROTATION_VECTOR,
        SourceKind.ACCEL_ONLY,
    )

    fun isAvailable(sm: SensorManager, kind: SourceKind): Boolean = when (kind) {
        SourceKind.GAME_ROTATION_VECTOR -> sm.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR) != null
        SourceKind.MAHONY -> sm.getDefaultSensor(Sensor.TYPE_GYROSCOPE) != null &&
            sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) != null
        SourceKind.ROTATION_VECTOR -> sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR) != null
        SourceKind.ACCEL_ONLY -> sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) != null
        SourceKind.DEMO -> true
    }

    /** @param preferred null 表示自動 */
    fun select(sm: SensorManager, preferred: SourceKind?): SourceKind {
        if (preferred != null && isAvailable(sm, preferred)) return preferred
        return AUTO_ORDER.firstOrNull { isAvailable(sm, it) } ?: SourceKind.DEMO
    }

    fun create(sm: SensorManager, kind: SourceKind, settings: Settings): AttitudeSource {
        val rate = if (settings.fastestRate) SensorManager.SENSOR_DELAY_FASTEST else SensorManager.SENSOR_DELAY_GAME
        return when (kind) {
            SourceKind.GAME_ROTATION_VECTOR ->
                RotationVectorSource(sm, kind, Sensor.TYPE_GAME_ROTATION_VECTOR, rate)
            SourceKind.ROTATION_VECTOR ->
                RotationVectorSource(sm, kind, Sensor.TYPE_ROTATION_VECTOR, rate)
            SourceKind.MAHONY -> MahonyFusionSource(sm, rate, settings.mahonyKp, settings.mahonyKi)
            SourceKind.ACCEL_ONLY -> AccelOnlySource(sm, rate)
            SourceKind.DEMO -> DemoSource()
        }
    }
}
