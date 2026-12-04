package com.example.sai

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorManager
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.example.sai.attitude.AttitudeEngine
import com.example.sai.attitude.AttitudeSolver
import com.example.sai.display.BrightnessCurve
import com.example.sai.display.DayNightStateMachine
import com.example.sai.display.LightFilter
import com.example.sai.attitude.HeadingSolver
import com.example.sai.sensor.AttitudeSource
import com.example.sai.sensor.HeadingSource
import com.example.sai.sensor.LightSource
import com.example.sai.sensor.SensorSelector
import com.example.sai.settings.Settings
import com.example.sai.settings.SettingsStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 診斷頁：感測器清單、目前來源、即時數值、光照值。 */
class DiagnosticsActivity : AppCompatActivity() {

    private lateinit var live: TextView
    private lateinit var sensorsText: TextView
    private lateinit var sm: SensorManager
    private lateinit var store: SettingsStore
    private lateinit var settings: Settings

    private val engine = AttitudeEngine()
    private var thread: HandlerThread? = null
    private var source: AttitudeSource? = null
    private var light: LightSource? = null
    private var heading: HeadingSource? = null
    private val lightFilter = LightFilter()
    private val dayNight = DayNightStateMachine()

    private val handler = Handler(Looper.getMainLooper())
    private var lastCount = 0L
    private var lastCountMs = 0L
    private var rateHz = 0.0

    private val tick = object : Runnable {
        override fun run() {
            refresh()
            handler.postDelayed(this, 200)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_diagnostics)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        live = findViewById(R.id.live)
        sensorsText = findViewById(R.id.sensors)
        sm = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        store = SettingsStore(this)
        sensorsText.text = buildSensorList()
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }

    override fun onResume() {
        super.onResume()
        settings = store.load()
        engine.calibration = store.loadCalibration()
        @Suppress("DEPRECATION")
        engine.displayRotation = windowManager.defaultDisplay.rotation
        dayNight.nightThresholdLux = settings.nightThresholdLux
        dayNight.dayThresholdLux = maxOf(settings.dayThresholdLux, settings.nightThresholdLux)
        dayNight.reset()
        lightFilter.reset()

        val kind = SensorSelector.select(sm, settings.source)
        val t = HandlerThread("diag-sensor").also { it.start() }
        thread = t
        source = SensorSelector.create(sm, kind, settings).also { it.start(Handler(t.looper), engine) }
        light = LightSource(sm).also { it.start() }
        heading = HeadingSource(sm).also { if (it.available) it.start(Handler(t.looper), engine) }
        lastCount = 0L
        lastCountMs = SystemClock.elapsedRealtime()
        handler.post(tick)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(tick)
        source?.stop(); source = null
        light?.stop(); light = null
        heading?.stop(); heading = null
        thread?.quitSafely(); thread = null
    }

    private fun refresh() {
        val now = SystemClock.elapsedRealtime()
        val count = engine.sampleCount
        if (now - lastCountMs >= 1000) {
            rateHz = (count - lastCount) * 1000.0 / (now - lastCountMs)
            lastCount = count
            lastCountMs = now
        }

        val sb = StringBuilder()
        sb.append("姿態來源：").append(source?.kind?.label ?: "-").append('\n')
        sb.append("取樣頻率：").append(fmt(rateHz, 1)).append(" Hz\n")
        val s = engine.latest
        if (s != null) {
            val d = s.device
            sb.append("手機四元數 w,x,y,z：\n  ")
                .append(fmt(d.w, 4)).append(", ").append(fmt(d.x, 4)).append(", ")
                .append(fmt(d.y, 4)).append(", ").append(fmt(d.z, 4)).append('\n')
            val a = AttitudeSolver.solve(s.vehicle)
            sb.append("俯仰：").append(fmt(a.pitchDeg + settings.pitchTrimDeg, 2)).append("°（含微調 ")
                .append(fmt(settings.pitchTrimDeg, 1)).append("°）\n")
            sb.append("滾轉：").append(fmt(a.rollDeg, 2)).append("°\n")
            sb.append("轉動速率：").append(fmt(s.motionRadPerSec, 3)).append(" rad/s\n")
            sb.append("精度：").append(if (s.accuracyLow) "低（UNRELIABLE）" else "正常").append('\n')
        } else {
            sb.append("尚未收到姿態資料\n")
        }
        val cal = engine.calibration
        sb.append("歸零：")
        if (cal == null) {
            sb.append("未歸零（以手機平放為水平）\n")
        } else {
            sb.append(if (engine.calibrationActive) "有效" else "失效（畫面方向不同）")
                .append("，方向 ").append(cal.displayRotation * 90).append("°，")
                .append(SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.TAIWAN).format(Date(cal.timeMs)))
                .append('\n')
        }

        val hs = heading
        sb.append("羅盤來源：").append(
            when (hs?.mode) {
                HeadingSource.Mode.ROTATION_VECTOR -> "系統融合（含磁力計）"
                HeadingSource.Mode.ACCEL_MAG -> "加速度計＋磁力計"
                else -> "無磁力計"
            }
        ).append('\n')
        val h = engine.latestHeading
        if (h != null) {
            val deg = HeadingSolver.headingDeg(h.vehicle) + settings.declinationDeg
            sb.append("航向：").append(fmt(HeadingSolver.normalize(deg), 1)).append("° ")
                .append(HeadingSolver.direction(deg))
                .append("（磁偏角 ").append(fmt(settings.declinationDeg, 1)).append("°）\n")
            sb.append("磁力計精度：").append(
                when (h.magAccuracy) {
                    SensorManager.SENSOR_STATUS_ACCURACY_HIGH -> "高"
                    SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM -> "中"
                    SensorManager.SENSOR_STATUS_ACCURACY_LOW -> "低（請以 8 字形晃動手機校正）"
                    else -> "不可靠（請以 8 字形晃動手機校正）"
                }
            ).append('\n')
        }

        sb.append('\n')
        val lightSrc = light
        if (lightSrc == null || !lightSrc.available) {
            sb.append("光線感應器：無\n")
        } else {
            val raw = lightSrc.lastLux
            if (raw.isNaN()) {
                sb.append("光線：尚未收到資料\n")
            } else {
                val lux = lightFilter.update(raw.toDouble(), now)
                val state = dayNight.update(lux, now)
                val night = state == DayNightStateMachine.State.NIGHT
                sb.append("光線原始值：").append(fmt(raw.toDouble(), 1)).append(" lux\n")
                sb.append("光線平滑值：").append(fmt(lux, 1)).append(" lux\n")
                sb.append("自動亮度：").append(fmt(BrightnessCurve.fromLux(lux, settings.brightnessOffsetStops, night), 3)).append('\n')
                sb.append("日夜狀態：").append(if (night) "夜間" else "日間")
                val pending = dayNight.pendingMs(now)
                if (pending > 0) sb.append("（切換計時 ").append(pending).append(" ms）")
                sb.append('\n')
            }
        }
        live.text = sb
    }

    private fun buildSensorList(): String {
        val sb = StringBuilder("手機感測器清單\n")
        for (k in com.example.sai.attitude.SourceKind.values()) {
            sb.append("  ").append(if (SensorSelector.isAvailable(sm, k)) "✔ " else "✘ ").append(k.label).append('\n')
        }
        sb.append('\n')
        for (sensor in sm.getSensorList(Sensor.TYPE_ALL)) {
            sb.append("• ").append(sensor.name).append('\n')
            sb.append("  類型：").append(sensor.stringType).append('\n')
            sb.append("  廠商：").append(sensor.vendor).append("　版本：").append(sensor.version).append('\n')
            sb.append("  解析度：").append(sensor.resolution).append("　範圍：").append(sensor.maximumRange).append('\n')
            sb.append("  最短間隔：").append(sensor.minDelay).append(" µs　耗電：").append(sensor.power).append(" mA\n")
        }
        return sb.toString()
    }

    private fun fmt(v: Double, digits: Int) = String.format(Locale.US, "%.${digits}f", v)
}
