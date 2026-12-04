package com.example.sai.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.preference.PreferenceManager
import com.example.sai.attitude.MahonyFilter
import com.example.sai.attitude.MountCalibration
import com.example.sai.attitude.SourceKind

enum class DisplayMode { AUTO, DAY, NIGHT }
enum class NightPalette { BLUE, RED }
enum class OrientationSetting { PORTRAIT, LANDSCAPE, SYSTEM }
enum class RollScaleStyle { SKY, CASE }

/** 目前設定（每次 onResume 重新讀取）。 */
data class Settings(
    val displayMode: DisplayMode,
    val nightPalette: NightPalette,
    val brightnessFollowLight: Boolean,
    val brightnessManual: Double,
    val brightnessOffsetStops: Double,
    val superDim: Boolean,
    val nightThresholdLux: Double,
    val dayThresholdLux: Double,
    val orientation: OrientationSetting,
    val rollScaleStyle: RollScaleStyle,
    val pitchScale: Float,
    val smoothingTauSec: Double,
    val showReadout: Boolean,
    val pitchTrimDeg: Double,
    /** null 表示自動。 */
    val source: SourceKind?,
    val fastestRate: Boolean,
    val mahonyKp: Double,
    val mahonyKi: Double,
    val fps30: Boolean,
    val showFps: Boolean,
    val pixelShift: Boolean,
    val compassEnabled: Boolean,
    val compassReadout: Boolean,
    val gForceEnabled: Boolean,
    /** 離開 App 時顯示背景小視窗。 */
    val floatingWindow: Boolean,
    /** 小視窗邊長佔螢幕短邊的比例。 */
    val floatingSize: Float,
    /** 磁偏角（度，東偏為正）。 */
    val declinationDeg: Double,
    val showPanel: Boolean,
)

object Keys {
    const val DISPLAY_MODE = "display_mode"
    const val NIGHT_PALETTE = "night_palette"
    const val BRIGHTNESS_FOLLOW_LIGHT = "brightness_follow_light"
    const val BRIGHTNESS_MANUAL = "brightness_manual"
    const val BRIGHTNESS_OFFSET = "brightness_offset"
    const val SUPER_DIM = "super_dim"
    const val NIGHT_THRESHOLD = "night_threshold"
    const val DAY_THRESHOLD = "day_threshold"
    const val ORIENTATION = "orientation"
    const val ROLL_SCALE_STYLE = "roll_scale_style"
    const val PITCH_SCALE = "pitch_scale"
    const val SMOOTHING = "smoothing"
    const val SHOW_READOUT = "show_readout"
    const val PITCH_TRIM = "pitch_trim"
    const val SOURCE = "source"
    const val FASTEST_RATE = "fastest_rate"
    const val MAHONY_KP = "mahony_kp"
    const val MAHONY_KI = "mahony_ki"
    const val FPS30 = "fps30"
    const val SHOW_FPS = "show_fps"
    const val PIXEL_SHIFT = "pixel_shift"
    const val COMPASS_ENABLED = "compass_enabled"
    const val COMPASS_READOUT = "compass_readout"
    const val G_FORCE = "g_force_enabled"
    const val FLOATING_WINDOW = "floating_window"
    const val FLOATING_SIZE = "floating_size"
    const val OVERLAY_PERMISSION = "overlay_permission"
    // 內部資料
    const val OVERLAY_ASKED = "overlay_asked"
    const val FLOAT_X = "float_x"
    const val FLOAT_Y = "float_y"
    const val DECLINATION = "magnetic_declination"
    const val SHOW_PANEL = "show_panel"

    const val CLEAR_CALIBRATION = "clear_calibration"
    const val DIAGNOSTICS = "diagnostics"
    const val ABOUT = "about"

    // 內部資料（不在設定頁顯示）
    const val MOUNT_CALIBRATION = "mount_calibration"
    const val FIRST_RUN_DONE = "first_run_done"
}

class SettingsStore(context: Context) {

    val prefs: SharedPreferences = PreferenceManager.getDefaultSharedPreferences(context)

    fun load(): Settings = Settings(
        displayMode = when (str(Keys.DISPLAY_MODE, "auto")) {
            "day" -> DisplayMode.DAY
            "night" -> DisplayMode.NIGHT
            else -> DisplayMode.AUTO
        },
        nightPalette = if (str(Keys.NIGHT_PALETTE, "blue") == "red") NightPalette.RED else NightPalette.BLUE,
        brightnessFollowLight = prefs.getBoolean(Keys.BRIGHTNESS_FOLLOW_LIGHT, true),
        brightnessManual = int(Keys.BRIGHTNESS_MANUAL, 60).coerceIn(1, 100) / 100.0,
        brightnessOffsetStops = int(Keys.BRIGHTNESS_OFFSET, 0).coerceIn(-4, 4) * 0.5,
        superDim = prefs.getBoolean(Keys.SUPER_DIM, false),
        nightThresholdLux = num(Keys.NIGHT_THRESHOLD, 8.0).coerceAtLeast(0.0),
        dayThresholdLux = num(Keys.DAY_THRESHOLD, 25.0).coerceAtLeast(0.0),
        orientation = when (str(Keys.ORIENTATION, "portrait")) {
            "landscape" -> OrientationSetting.LANDSCAPE
            "system" -> OrientationSetting.SYSTEM
            else -> OrientationSetting.PORTRAIT
        },
        rollScaleStyle = if (str(Keys.ROLL_SCALE_STYLE, "sky") == "case") RollScaleStyle.CASE else RollScaleStyle.SKY,
        pitchScale = int(Keys.PITCH_SCALE, 10).coerceIn(7, 15) / 10f,
        smoothingTauSec = when (str(Keys.SMOOTHING, "mid")) {
            "off" -> 0.0
            "low" -> 0.05
            "high" -> 0.20
            else -> 0.10
        },
        showReadout = prefs.getBoolean(Keys.SHOW_READOUT, true),
        pitchTrimDeg = int(Keys.PITCH_TRIM, 0).coerceIn(-20, 20) * 0.5,
        source = when (str(Keys.SOURCE, "auto")) {
            "game_rv" -> SourceKind.GAME_ROTATION_VECTOR
            "mahony" -> SourceKind.MAHONY
            "rotation_vector" -> SourceKind.ROTATION_VECTOR
            "accel" -> SourceKind.ACCEL_ONLY
            "demo" -> SourceKind.DEMO
            else -> null
        },
        fastestRate = prefs.getBoolean(Keys.FASTEST_RATE, false),
        mahonyKp = num(Keys.MAHONY_KP, MahonyFilter.DEFAULT_KP).coerceIn(0.0, 10.0),
        mahonyKi = num(Keys.MAHONY_KI, MahonyFilter.DEFAULT_KI).coerceIn(0.0, 1.0),
        fps30 = prefs.getBoolean(Keys.FPS30, false),
        showFps = prefs.getBoolean(Keys.SHOW_FPS, false),
        pixelShift = prefs.getBoolean(Keys.PIXEL_SHIFT, false),
        compassEnabled = prefs.getBoolean(Keys.COMPASS_ENABLED, true),
        compassReadout = prefs.getBoolean(Keys.COMPASS_READOUT, true),
        gForceEnabled = prefs.getBoolean(Keys.G_FORCE, true),
        floatingWindow = prefs.getBoolean(Keys.FLOATING_WINDOW, true),
        floatingSize = when (str(Keys.FLOATING_SIZE, "medium")) {
            "small" -> 0.34f
            "large" -> 0.60f
            else -> 0.45f
        },
        declinationDeg = num(Keys.DECLINATION, 0.0).coerceIn(-180.0, 180.0),
        showPanel = prefs.getBoolean(Keys.SHOW_PANEL, true),
    )

    fun putBoolean(key: String, value: Boolean) {
        prefs.edit().putBoolean(key, value).apply()
    }

    fun putString(key: String, value: String) {
        prefs.edit().putString(key, value).apply()
    }

    fun putInt(key: String, value: Int) {
        prefs.edit().putInt(key, value).apply()
    }

    fun getInt(key: String, def: Int): Int = int(key, def)

    fun loadCalibration(): MountCalibration? =
        MountCalibration.deserialize(prefs.getString(Keys.MOUNT_CALIBRATION, null))

    fun saveCalibration(c: MountCalibration) {
        prefs.edit().putString(Keys.MOUNT_CALIBRATION, c.serialize()).apply()
    }

    fun clearCalibration() {
        prefs.edit().remove(Keys.MOUNT_CALIBRATION).apply()
    }

    var firstRunDone: Boolean
        get() = prefs.getBoolean(Keys.FIRST_RUN_DONE, false)
        set(value) = prefs.edit().putBoolean(Keys.FIRST_RUN_DONE, value).apply()

    fun setShowReadout(show: Boolean) {
        prefs.edit().putBoolean(Keys.SHOW_READOUT, show).apply()
    }

    private fun str(key: String, def: String) = prefs.getString(key, def) ?: def

    private fun int(key: String, def: Int) = try {
        prefs.getInt(key, def)
    } catch (e: ClassCastException) {
        def
    }

    private fun num(key: String, def: Double) =
        prefs.getString(key, null)?.trim()?.toDoubleOrNull() ?: def
}
