package com.example.sai

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.hardware.SensorManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.util.Log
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
import com.example.sai.sensor.SensorHub
import com.example.sai.settings.DisplayMode
import com.example.sai.settings.Keys
import com.example.sai.settings.OrientationSetting
import com.example.sai.settings.Settings
import com.example.sai.settings.SettingsStore
import com.example.sai.ui.AttitudeView
import com.example.sai.ui.PanelSwitch
import com.example.sai.ui.ThemeSelector
import kotlin.math.abs

class MainActivity : AppCompatActivity(), AttitudeView.Listener {

    private lateinit var attitudeView: AttitudeView
    private lateinit var gear: ImageButton
    private lateinit var store: SettingsStore
    private lateinit var sensorManager: SensorManager
    private lateinit var settings: Settings
    private lateinit var hub: SensorHub

    private val engine = AttitudeEngine()
    private var hasLightSensor = false
    /** 正在開啟自己的設定頁等畫面（這時離開主畫面不要開小視窗）。 */
    private var launchingInternal = false

    private val theme = ThemeSelector()
    private var paletteApplied = false
    private var lastNight: Boolean? = null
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
        hub = SensorHub(sensorManager, engine)
        engine.calibration = store.loadCalibration()
        hasLightSensor = hub.lightAvailable

        attitudeView = findViewById(R.id.attitude)
        attitudeView.engine = engine
        attitudeView.listener = this
        gear = findViewById(R.id.gear)
        gear.setOnClickListener { openSettings() }

        if (!store.firstRunDone) showDisclaimer()
    }

    override fun onStart() {
        super.onStart()
        launchingInternal = false
        FloatingInstrumentService.stop(this)     // 回到主畫面就關閉小視窗（感測器改由主畫面使用）
    }

    override fun onResume() {
        super.onResume()
        settings = store.load()
        engine.calibration = store.loadCalibration()      // 設定頁可能清除了歸零
        applySettings()
        hideSystemBars()
        engine.displayRotation = currentRotation()
        updateSwitchStates()
        startSources()
        attitudeView.start()
        paletteApplied = false
        theme.reset()
        mainHandler.post(lightTick)
        if (engine.calibrationMismatch) toast(R.string.calibration_mismatch)
        maybeAskOverlayPermission()
    }

    override fun onPause() {
        super.onPause()
        mainHandler.removeCallbacks(lightTick)
        attitudeView.stop()
        hub.stop()
    }

    override fun onStop() {
        super.onStop()
        maybeStartFloating()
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
            updateSwitchStates()
        }
    }

    // ================= 背景小視窗 =================

    /** 按 Home 或切到其他 App 時開啟背景小視窗；按返回結束、旋轉、開自己的設定頁、關螢幕時不開。 */
    private fun maybeStartFloating() {
        if (isFinishing || isChangingConfigurations || launchingInternal) return
        if (!::settings.isInitialized || !settings.floatingWindow) return
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        if (!pm.isInteractive) return
        if (!FloatingInstrumentService.canDrawOverlays(this)) return
        FloatingInstrumentService.start(this)
    }

    private fun openSettings() {
        launchingInternal = true
        startActivity(Intent(this, SettingsActivity::class.java))
    }

    /** 啟用小視窗但尚未授權「顯示在其他應用程式上層」時，提示一次。 */
    private fun maybeAskOverlayPermission() {
        if (!settings.floatingWindow || FloatingInstrumentService.canDrawOverlays(this)) return
        if (store.prefs.getBoolean(Keys.OVERLAY_ASKED, false) || !store.firstRunDone) return
        store.putBoolean(Keys.OVERLAY_ASKED, true)
        AlertDialog.Builder(this)
            .setTitle(R.string.overlay_title)
            .setMessage(R.string.overlay_message)
            .setPositiveButton(R.string.overlay_go) { _, _ ->
                launchingInternal = true
                FloatingInstrumentService.openOverlaySettings(this)
            }
            .setNegativeButton(R.string.overlay_later, null)
            .show()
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
        attitudeView.compassEnabled = settings.compassEnabled
        attitudeView.compassReadout = settings.compassReadout
        attitudeView.gForceEnabled = settings.gForceEnabled
        attitudeView.declinationDeg = settings.declinationDeg
        attitudeView.showPanel = settings.showPanel
        attitudeView.superDimAlpha = if (settings.superDim) SUPER_DIM_ALPHA else 0f
        theme.dayNight.nightThresholdLux = settings.nightThresholdLux
        theme.dayNight.dayThresholdLux = maxOf(settings.dayThresholdLux, settings.nightThresholdLux)
        if (!settings.showPanel) gear.visibility = View.INVISIBLE
        updateSwitchStates()
    }

    /** 依目前設定更新開關面板上的狀態文字與指示燈。 */
    private fun updateSwitchStates() {
        val v = attitudeView
        val compassOk = hub.headingAvailable
        val compassOn = compassOk && settings.compassEnabled && settings.compassReadout
        v.setSwitchState(PanelSwitch.COMPASS, if (!compassOk) "無" else if (compassOn) "開" else "關", compassOn)
        v.setSwitchState(PanelSwitch.READOUT, if (settings.showReadout) "開" else "關", settings.showReadout)
        v.setSwitchState(PanelSwitch.DAY_NIGHT, when (settings.displayMode) {
            DisplayMode.AUTO -> "自動"
            DisplayMode.DAY -> "日間"
            DisplayMode.NIGHT -> "夜間"
        }, settings.displayMode == DisplayMode.AUTO)
        v.setSwitchState(PanelSwitch.SUPER_DIM, if (settings.superDim) "開" else "關", settings.superDim)
        v.setSwitchState(PanelSwitch.ZERO, "長按", engine.calibrationActive)
        v.setSwitchState(PanelSwitch.ORIENTATION, when (settings.orientation) {
            OrientationSetting.PORTRAIT -> "直式"
            OrientationSetting.LANDSCAPE -> "橫式"
            OrientationSetting.SYSTEM -> "自動"
        }, settings.orientation != OrientationSetting.SYSTEM)
        v.setSwitchState(PanelSwitch.G_FORCE, if (settings.gForceEnabled) "開" else "關", settings.gForceEnabled)
        v.setSwitchState(PanelSwitch.SETTINGS, "開啟", false)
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
        val kind = hub.start(settings, settings.compassEnabled, settings.gForceEnabled)
        if (settings.source != null && kind != settings.source) {
            toast(getString(R.string.source_fallback, kind.label))
        } else if (kind == SourceKind.DEMO && settings.source != SourceKind.DEMO) {
            toast(R.string.no_attitude_sensor)
        }
        if (engine.calibration == null && kind != SourceKind.DEMO && store.firstRunDone) {
            toast(R.string.hint_calibrate)
        }
    }

    // ================= 光線與配色 =================

    private fun updateLightAndTheme() {
        val now = SystemClock.elapsedRealtime()
        val raw = hub.lastLux
        val palette = theme.update(raw, now, settings.displayMode, settings.nightPalette)
        val lux = theme.lux
        val night = theme.night
        if (night != lastNight) {
            Log.i(TAG, "日夜切換 → ${if (night) "NIGHT" else "DAY"}（原始 ${raw} lux，平滑 ${lux?.let { "%.1f".format(it) }} lux）")
            lastNight = night
        }
        attitudeView.setPalette(palette, animate = paletteApplied)
        paletteApplied = true

        val brightness = if (settings.brightnessFollowLight && lux != null) {
            BrightnessCurve.fromLux(lux, settings.brightnessOffsetStops, night)
        } else {
            settings.brightnessManual
        }
        applyBrightness(brightness, now)
    }

    private fun applyBrightness(b: Double, nowMs: Long) {
        if (abs(b - lastBrightness) < 0.02 && lastBrightness >= 0) return
        if (nowMs - lastBrightnessApplyMs < 200) return
        lastBrightness = b
        lastBrightnessApplyMs = nowMs
        Log.d(TAG, "視窗亮度 → ${"%.3f".format(b)}")
        window.attributes = window.attributes.apply { screenBrightness = b.toFloat() }
    }

    // ================= 操作 =================

    override fun onZeroRequested() {
        if (hub.source?.kind == SourceKind.DEMO) {
            toast(R.string.zero_demo)
            return
        }
        when (val r = engine.calibrateNow(System.currentTimeMillis())) {
            is CalibrationResult.Ok -> {
                store.saveCalibration(r.calibration)
                vibrate()
                toast(if (r.wasMoving) R.string.zeroed_moving else R.string.zeroed)
                updateSwitchStates()
            }
            CalibrationResult.ScreenRightNotHorizontal -> toast(R.string.zero_rejected)
            CalibrationResult.NoData -> toast(R.string.zero_no_data)
        }
    }

    override fun onSwitch(sw: PanelSwitch) {
        when (sw) {
            PanelSwitch.COMPASS -> {
                if (!hub.headingAvailable) {
                    toast(R.string.compass_unavailable)
                    return
                }
                // 開關羅盤讀數框；刻度帶在設定頁被關掉時，按一下同時打開刻度帶與讀數
                if (!settings.compassEnabled) {
                    store.putBoolean(Keys.COMPASS_ENABLED, true)
                    store.putBoolean(Keys.COMPASS_READOUT, true)
                    hub.setHeading(true)
                } else {
                    store.putBoolean(Keys.COMPASS_READOUT, !settings.compassReadout)
                }
            }
            PanelSwitch.READOUT -> store.setShowReadout(!settings.showReadout)
            PanelSwitch.DAY_NIGHT -> {
                val next = when (settings.displayMode) {
                    DisplayMode.AUTO -> "day"
                    DisplayMode.DAY -> "night"
                    DisplayMode.NIGHT -> if (hasLightSensor) "auto" else "day"
                }
                store.putString(Keys.DISPLAY_MODE, next)
                theme.dayNight.reset()
            }
            PanelSwitch.SUPER_DIM -> store.putBoolean(Keys.SUPER_DIM, !settings.superDim)
            PanelSwitch.ORIENTATION -> store.putString(Keys.ORIENTATION, when (settings.orientation) {
                OrientationSetting.PORTRAIT -> "landscape"
                OrientationSetting.LANDSCAPE -> "system"
                OrientationSetting.SYSTEM -> "portrait"
            })
            PanelSwitch.G_FORCE -> {
                val on = !settings.gForceEnabled
                store.putBoolean(Keys.G_FORCE, on)
                hub.setGForce(on)
            }
            PanelSwitch.SETTINGS -> {
                openSettings()
                return
            }
            PanelSwitch.ZERO -> return      // 歸零走長按（onZeroRequested）
        }
        settings = store.load()
        applySettings()
    }

    override fun onZeroHint() = toast(R.string.zero_hint)

    override fun onSingleTap() {
        if (settings.showPanel) return       // 有開關面板時，設定在面板上
        mainHandler.removeCallbacks(hideGear)
        gear.animate().cancel()
        gear.visibility = View.VISIBLE
        gear.animate().alpha(1f).setDuration(150).start()
        mainHandler.postDelayed(hideGear, GEAR_VISIBLE_MS)
    }

    override fun onDoubleTap() {
        store.setShowReadout(!settings.showReadout)
        settings = store.load()
        applySettings()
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
        private const val TAG = "SAI"
        private const val LIGHT_TICK_MS = 100L
        private const val GEAR_VISIBLE_MS = 3000L
        const val SUPER_DIM_ALPHA = 0.5f
    }
}
