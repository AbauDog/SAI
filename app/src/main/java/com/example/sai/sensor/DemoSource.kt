package com.example.sai.sensor

import android.os.Handler
import android.os.SystemClock
import com.example.sai.attitude.AttitudeEngine
import com.example.sai.attitude.SourceKind
import com.example.sai.math.Quat
import com.example.sai.math.Vec3
import kotlin.math.PI
import kotlin.math.sin

/** 演示模式：不讀感測器，以正弦波產生載具姿態（開發與模擬器測試用）。 */
class DemoSource : AttitudeSource {

    override val kind = SourceKind.DEMO

    private var handler: Handler? = null
    private var engine: AttitudeEngine? = null
    private var startNanos = 0L

    private val tick = object : Runnable {
        override fun run() {
            val e = engine ?: return
            val now = SystemClock.elapsedRealtimeNanos()
            val t = (now - startNanos) / 1e9
            val pitchDeg = 15.0 * sin(2 * PI * t / 11.0) + 3.0 * sin(2 * PI * t / 2.7)
            val rollDeg = 35.0 * sin(2 * PI * t / 8.0) + 4.0 * sin(2 * PI * t / 1.9)
            val q = Quat.fromAxisAngle(Vec3.X, Math.toRadians(pitchDeg)) *
                Quat.fromAxisAngle(Vec3.Y, Math.toRadians(rollDeg))
            e.onDeviceAttitude(q, now, false, kind, vehicleFrame = true)
            handler?.postDelayed(this, PERIOD_MS)
        }
    }

    override fun start(handler: Handler, engine: AttitudeEngine) {
        this.handler = handler
        this.engine = engine
        startNanos = SystemClock.elapsedRealtimeNanos()
        handler.post(tick)
    }

    override fun stop() {
        handler?.removeCallbacks(tick)
        handler = null
        engine = null
    }

    companion object {
        const val PERIOD_MS = 16L
    }
}
