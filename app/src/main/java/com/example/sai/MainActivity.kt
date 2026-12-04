package com.example.sai

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.hardware.SensorManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.View
import android.view.WindowManager
import android.widget.ImageButton
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.preference.PreferenceManager
import com.example.sai.attitude.AttitudeEngine
import com.example.sai.attitude.CalibrationResult
import com.example.sai.attitude.SourceKind
import com.example.sai.display.BrightnessCurve
import com.example.sai.display.DayNightStateMachine
import com.example.sai.display.LightFilter
import com.example.sai.sensor.AttitudeSource
import com.example.sai.sensor.LightSource
import com.example.sai.sensor.SensorSelector
import com.example.sai.settings.DisplayMode
import com.example.sai.settings.NightPalette
import com.example.sai.settings.OrientationSetting
import com.example.sai.settings.Settings
import com.example.sai.settings.SettingsStore
import com.example.sai.ui.AttitudeView
import com.example.sai.ui.Palettes
import kotlin.math.abs

class MainActivity : AppCompatActivity(), AttitudeView.Listener {

    private lateinit var attitudeView: AttitudeView
    private lateinit var gear: ImageButton
    private lateinit var store: SettingsStore
    private lateinit var sensorManager: SensorManager
    private lateinit var settings: Settings

    private val engine = AttitudeEngine()
    private var sensorThread: HandlerThread? = null
    private var source: AttitudeSource? = null
    private var lightSource: LightSource? = null

    private val lightFilter = LightFilter()
    private val dayNight = DayNightStateMachine()
    private var paletteApplied = false
    private var lastBrightness = -1.0
    private var lastBrightnessApplyMs = 0L

    private val mainHandler = Handler(Looper.getMainLooper())
    private val lightTick = object : Runnable {
        override fun run() {
            updateLightAndTheme()
            mainHandler.postDelayed(this, LIGHT_TICK_MS)
        }
    }
    private val hideGear = Runnable {
        gear.animate().alpha(0f).setDuration(300).withEndAction { gear.visibility = View.INVISIBLE }.start()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        PreferenceManager.setDefaultValues(this, R.xml.preferences, false)
        setContentView(R.layout.activity_main)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        store = SettingsStore(this)
        sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        engine.calibration = store.loadCalibration()

        attitudeView = findViewById(R.id.attitude)
        attitudeView.engine = engine
        attitudeView.listener = this
        gear = findViewById(R.id.gear)
        gear.setOnClickListener { startActivity(Intent(this, SettingsActivity::class.java)) }

        if (!store.firstRunDone) showDisclaimer()
    }

    override fun onResume() {
        super.onResume()
        settings = store.load()
        engine.calibration = store.loadCalibration()      // 設定頁可能清除了歸零
        applySettings()
        hideSystemBars()
        engine.displayRotation = currentRotation()
        startSources()
        attitudeView.start()
        paletteApplied = false
        lightFilter.reset()
        dayNight.reset()
        mainHandler.post(lightTick)
        if (engine.calibrationMismatch) toast(R.string.calibration_mismatch)
    }

    override fun onPause() {
        super.onPause()
        mainHandler.removeCallbacks(lightTick)
        attitudeView.stop()
        stopSources()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val rotation = currentRotation()
        if (rotation != engine.displayRotation) {
            engine.displayRotation = rotation
            if (engine.calibrationMismatch) toast(R.string.calibration_mismatch)
        }
    }

    // ================= 設定 =================

    private fun applySettings() {
        requestedOrientation = when (settings.orientation) {
            OrientationSetting.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            OrientationSetting.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            OrientationSetting.SYSTEM -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
        attitudeView.rollScaleStyle = settings.rollScaleStyle
        attitudeView.pitchScale = settings.pitchScale
        attitudeView.smoothingTauSec = settings.smoothingTauSec
        attitudeView.showReadout = settings.showReadout
        attitudeView.pitchTrimDeg = settings.pitchTrimDeg
        attitudeView.fps30 = settings.fps30
        attitudeView.showFps = settings.showFps
        attitudeView.pixelShift = settings.pixelShift
        dayNight.nightThresholdLux = settings.nightThresholdLux
        dayNight.dayThresholdLux = maxOf(settings.dayThresholdLux, settings.nightThresholdLux)
    }

    private fun hideSystemBars() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    @Suppress("DEPRECATION")
    private fun currentRotation(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) display?.rotation ?: 0
        else windowManager.defaultDisplay.rotation

    // ================= 感測器 =================

    private fun startSources() {
        val kind = SensorSelector.select(sensorManager, settings.source)
        if (settings.source != null && kind != settings.source) {
            toast(getString(R.string.source_fallback, kind.label))
        } else if (kind == SourceKind.DEMO && settings.source != SourceKind.DEMO) {
            toast(R.string.no_attitude_sensor)
        }
        val thread = HandlerThread("sensor").also { it.start() }
        sensorThread = thread
        engine.resetStream()
        source = SensorSelector.create(sensorManager, kind, settings).also {
            it.start(Handler(thread.looper), engine)
        }
        lightSource = LightSource(sensorManager).also { it.start() }

        if (engine.calibration == null && kind != SourceKind.DEMO && store.firstRunDone) {
            toast(R.string.hint_calibrate)
        }
    }

    private fun stopSources() {
        source?.stop()
        source = null
        lightSource?.stop()
        lightSource = null
        sensorThread?.quitSafely()
        sensorThread = null
    }

    // ================= 光線與配色 =================

    private fun updateLightAndTheme() {
        val now = SystemClock.elapsedRealtime()
        val raw = lightSource?.lastLux ?: Float.NaN
        val lux = if (!raw.isNaN()) lightFilter.update(raw.toDouble(), now)
        else if (lightFilter.initialized) lightFilter.lux else null

        val night = when (settings.displayMode) {
            DisplayMode.DAY -> false
            DisplayMode.NIGHT -> true
            DisplayMode.AUTO -> lux != null && dayNight.update(lux, now) == DayNightStateMachine.State.NIGHT
        }
        val palette = if (!night) Palettes.DAY
        else if (settings.nightPalette == NightPalette.RED) Palettes.NIGHT_RED
        else Palettes.NIGHT_BLUE
        attitudeView.setPalette(palette, animate = paletteApplied)
        paletteApplied = true

        val brightness = if (settings.brightnessFollowLight && lux != null) {
            BrightnessCurve.fromLux(lux, settings.brightnessOffsetStops, night)
        } else {
            settings.brightnessManual
        }
        applyBrightness(brightness, now)
        attitudeView.superDimAlpha = if (settings.superDim && night) SUPER_DIM_ALPHA else 0f
    }

    private fun applyBrightness(b: Double, nowMs: Long) {
        if (abs(b - lastBrightness) < 0.02 && lastBrightness >= 0) return
        if (nowMs - lastBrightnessApplyMs < 200) return
        lastBrightness = b
        lastBrightnessApplyMs = nowMs
        window.attributes = window.attributes.apply { screenBrightness = b.toFloat() }
    }

    // ================= 操作 =================

    override fun onZeroRequested() {
        if (source?.kind == SourceKind.DEMO) {
            toast(R.string.zero_demo)
            return
        }
        when (val r = engine.calibrateNow(System.currentTimeMillis())) {
            is CalibrationResult.Ok -> {
                store.saveCalibration(r.calibration)
                vibrate()
                toast(if (r.wasMoving) R.string.zeroed_moving else R.string.zeroed)
            }
            CalibrationResult.ScreenRightNotHorizontal -> toast(R.string.zero_rejected)
            CalibrationResult.NoData -> toast(R.string.zero_no_data)
        }
    }

    override fun onSingleTap() {
        mainHandler.removeCallbacks(hideGear)
        gear.animate().cancel()
        gear.visibility = View.VISIBLE
        gear.animate().alpha(1f).setDuration(150).start()
        mainHandler.postDelayed(hideGear, GEAR_VISIBLE_MS)
    }

    override fun onDoubleTap() {
        val show = !attitudeView.showReadout
        attitudeView.showReadout = show
        store.setShowReadout(show)
    }

    private fun showDisclaimer() {
        AlertDialog.Builder(this)
            .setTitle(R.string.disclaimer_title)
            .setMessage(R.string.disclaimer_text)
            .setCancelable(false)
            .setPositiveButton(R.string.disclaimer_ok) { _, _ ->
                store.firstRunDone = true
                toast(R.string.hint_calibrate)
                hideSystemBars()
            }
            .show()
    }

    @Suppress("DEPRECATION")
    private fun vibrate() {
        val v = getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator ?: return
        if (!v.hasVibrator()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            v.vibrate(VibrationEffect.createOneShot(50, VibrationEffect.DEFAULT_AMPLITUDE))
        } else {
            v.vibrate(50)
        }
    }

    private fun toast(resId: Int) = Toast.makeText(this, resId, Toast.LENGTH_SHORT).show()
    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()

    companion object {
        private const val LIGHT_TICK_MS = 100L
        private const val GEAR_VISIBLE_MS = 3000L
        private const val SUPER_DIM_ALPHA = 0.5f
    }
}
