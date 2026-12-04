package com.example.sai

import android.content.Context
import android.content.Intent
import android.hardware.SensorManager
import android.os.Bundle
import android.text.InputType
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.preference.EditTextPreference
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.SwitchPreferenceCompat
import com.example.sai.sensor.HeadingSource
import com.example.sai.sensor.LightSource
import com.example.sai.settings.Keys
import com.example.sai.settings.SettingsStore

class SettingsActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        if (savedInstanceState == null) {
            supportFragmentManager.beginTransaction()
                .replace(android.R.id.content, SettingsFragment())
                .commit()
        }
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }

    class SettingsFragment : PreferenceFragmentCompat() {

        override fun onResume() {
            super.onResume()
            // 從系統設定頁回來時更新授權狀態
            findPreference<Preference>(Keys.OVERLAY_PERMISSION)?.summary = getString(
                if (FloatingInstrumentService.canDrawOverlays(requireContext())) R.string.overlay_granted
                else R.string.overlay_not_granted
            )
        }

        override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
            setPreferencesFromResource(R.xml.preferences, rootKey)
            val ctx = requireContext()

            findPreference<Preference>(Keys.CLEAR_CALIBRATION)?.setOnPreferenceClickListener {
                SettingsStore(ctx).clearCalibration()
                Toast.makeText(ctx, R.string.calibration_cleared, Toast.LENGTH_SHORT).show()
                true
            }
            findPreference<Preference>(Keys.OVERLAY_PERMISSION)?.setOnPreferenceClickListener {
                FloatingInstrumentService.openOverlaySettings(ctx)
                true
            }
            findPreference<Preference>(Keys.DIAGNOSTICS)?.setOnPreferenceClickListener {
                startActivity(Intent(ctx, DiagnosticsActivity::class.java))
                true
            }
            findPreference<Preference>(Keys.ABOUT)?.summary =
                getString(R.string.about_summary, BuildConfigCompat.versionName(ctx))

            for (key in listOf(Keys.NIGHT_THRESHOLD, Keys.DAY_THRESHOLD, Keys.MAHONY_KP, Keys.MAHONY_KI, Keys.DECLINATION)) {
                findPreference<EditTextPreference>(key)?.setOnBindEditTextListener {
                    it.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or
                        InputType.TYPE_NUMBER_FLAG_SIGNED
                    it.setSelection(it.text.length)
                }
            }

            if (!HeadingSource(ctx.getSystemService(Context.SENSOR_SERVICE) as SensorManager).available) {
                findPreference<SwitchPreferenceCompat>(Keys.COMPASS_ENABLED)?.apply {
                    isEnabled = false
                    summary = "這支手機沒有磁力計，無法顯示羅盤"
                }
            }

            // 沒有光線感應器：自動模式與亮度跟著環境光都無效
            val sm = ctx.getSystemService(Context.SENSOR_SERVICE) as SensorManager
            if (!LightSource(sm).available) {
                findPreference<SwitchPreferenceCompat>(Keys.BRIGHTNESS_FOLLOW_LIGHT)?.apply {
                    isEnabled = false
                    summary = "這支手機沒有光線感應器"
                }
                findPreference<ListPreference>(Keys.DISPLAY_MODE)?.apply {
                    if (value == "auto") value = "day"
                    entries = arrayOf("日間", "夜間")
                    entryValues = arrayOf("day", "night")
                }
            }
        }
    }
}

/** 取版本名稱（不啟用 BuildConfig）。 */
object BuildConfigCompat {
    fun versionName(ctx: Context): String = try {
        @Suppress("DEPRECATION")
        ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "?"
    } catch (e: Exception) {
        "?"
    }
}
