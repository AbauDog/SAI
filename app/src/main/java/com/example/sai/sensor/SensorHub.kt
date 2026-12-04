package com.example.sai.sensor

import android.hardware.SensorManager
import android.os.Handler
import android.os.HandlerThread
import com.example.sai.attitude.AttitudeEngine
import com.example.sai.attitude.SourceKind
import com.example.sai.settings.Settings

/**
 * 感測器集中管理：感測執行緒＋姿態來源＋光線＋羅盤＋離心力。
 * 主畫面與背景小視窗服務共用，確保同一時間只有一方在讀感測器。
 */
class SensorHub(private val sm: SensorManager, private val engine: AttitudeEngine) {

    private var thread: HandlerThread? = null
    private var handler: Handler? = null
    private var light: LightSource? = null
    private var heading: HeadingSource? = null
    private var gForce: GForceSource? = null

    var source: AttitudeSource? = null
        private set

    val running: Boolean get() = thread != null

    val headingAvailable: Boolean = HeadingSource(sm).available
    val lightAvailable: Boolean = LightSource(sm).available

    /** 最後一筆光線讀值；尚未收到或沒有感應器時為 NaN。 */
    val lastLux: Float get() = light?.lastLux ?: Float.NaN

    /** @return 實際使用的姿態來源 */
    fun start(settings: Settings, withHeading: Boolean, withGForce: Boolean, withLight: Boolean = true): SourceKind {
        stop()
        val kind = SensorSelector.select(sm, settings.source)
        val t = HandlerThread("sensor").also { it.start() }
        thread = t
        val h = Handler(t.looper)
        handler = h
        engine.resetStream()
        source = SensorSelector.create(sm, kind, settings).also { it.start(h, engine) }
        if (withLight) light = LightSource(sm).also { it.start() }
        setHeading(withHeading)
        setGForce(withGForce)
        return kind
    }

    fun setHeading(on: Boolean) {
        if (!on) {
            heading?.stop()
            heading = null
            return
        }
        val h = handler ?: return
        if (heading != null || !headingAvailable) return
        heading = HeadingSource(sm).also { it.start(h, engine) }
    }

    fun setGForce(on: Boolean) {
        if (!on) {
            gForce?.stop()
            gForce = null
            return
        }
        val h = handler ?: return
        if (gForce != null) return
        val gs = GForceSource(sm)
        if (!gs.available) return
        gForce = gs.also { it.start(h, engine) }
    }

    fun stop() {
        setHeading(false)
        setGForce(false)
        source?.stop()
        source = null
        light?.stop()
        light = null
        thread?.quitSafely()
        thread = null
        handler = null
    }
}
