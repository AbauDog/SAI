package com.example.sai

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.hardware.SensorManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings as SystemSettings
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.sai.attitude.AttitudeEngine
import com.example.sai.sensor.SensorHub
import com.example.sai.settings.Keys
import com.example.sai.settings.Settings
import com.example.sai.settings.SettingsStore
import com.example.sai.ui.AttitudeView
import com.example.sai.ui.ThemeSelector
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min

/**
 * 背景小視窗：離開 App 時以前景服務持續讀感測器，並在其他 App 上層顯示縮小的姿態儀。
 * - 拖曳移動；點一下回到 App；長按關閉小視窗。
 * - 通知列有「關閉小視窗」。
 * Android 9 起背景 App 收不到連續型感測器資料，所以必須是前景服務。
 */
class FloatingInstrumentService : Service() {

    private lateinit var wm: WindowManager
    private lateinit var store: SettingsStore
    private lateinit var settings: Settings
    private lateinit var hub: SensorHub
    private val engine = AttitudeEngine()
    private val theme = ThemeSelector()

    private var container: FloatContainer? = null
    private var attitudeView: AttitudeView? = null
    private var params: WindowManager.LayoutParams? = null
    private var paletteApplied = false

    private val handler = Handler(Looper.getMainLooper())
    private val themeTick = object : Runnable {
        override fun run() {
            val v = attitudeView ?: return
            val p = theme.update(hub.lastLux, SystemClock.elapsedRealtime(), settings.displayMode, settings.nightPalette)
            v.setPalette(p, animate = paletteApplied)
            paletteApplied = true
            handler.postDelayed(this, 200)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        startAsForeground()
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        store = SettingsStore(this)
        settings = store.load()
        hub = SensorHub(getSystemService(Context.SENSOR_SERVICE) as SensorManager, engine)
        engine.calibration = store.loadCalibration()
        engine.displayRotation = currentRotation()
        theme.dayNight.nightThresholdLux = settings.nightThresholdLux
        theme.dayNight.dayThresholdLux = maxOf(settings.dayThresholdLux, settings.nightThresholdLux)

        if (!showWindow()) {
            stopSelf()
            return
        }
        hub.start(settings, withHeading = false, withGForce = settings.gForceEnabled)
        attitudeView?.start()
        handler.post(themeTick)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CLOSE) stopSelf()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacks(themeTick)
        attitudeView?.stop()
        hub.stop()
        container?.let { c ->
            params?.let { p ->
                store.putInt(Keys.FLOAT_X, p.x)
                store.putInt(Keys.FLOAT_Y, p.y)
            }
            try { wm.removeView(c) } catch (e: Exception) { Log.w(TAG, "移除小視窗失敗", e) }
        }
        container = null
        attitudeView = null
        super.onDestroy()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        engine.displayRotation = currentRotation()
        clampAndUpdate()
    }

    // ================= 視窗 =================

    private fun showWindow(): Boolean {
        val dm = resources.displayMetrics
        val size = (min(dm.widthPixels, dm.heightPixels) * settings.floatingSize).toInt()
        val view = AttitudeView(this).apply {
            compact = true
            engine = this@FloatingInstrumentService.engine
            rollScaleStyle = settings.rollScaleStyle
            pitchScale = settings.pitchScale
            smoothingTauSec = settings.smoothingTauSec
            showReadout = settings.showReadout
            pitchTrimDeg = settings.pitchTrimDeg
            fps30 = settings.fps30
            gForceEnabled = settings.gForceEnabled
            superDimAlpha = if (settings.superDim) MainActivity.SUPER_DIM_ALPHA else 0f
        }
        val c = FloatContainer(this).apply { addView(view, FrameLayout.LayoutParams(size, size)) }

        @Suppress("DEPRECATION")
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            WindowManager.LayoutParams.TYPE_PHONE
        }
        val p = WindowManager.LayoutParams(
            size, size, type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = store.getInt(Keys.FLOAT_X, dm.widthPixels - size - (16 * dm.density).toInt())
            y = store.getInt(Keys.FLOAT_Y, (80 * dm.density).toInt())
        }
        return try {
            wm.addView(c, p)
            container = c
            attitudeView = view
            params = p
            clampAndUpdate()
            true
        } catch (e: Exception) {
            Log.w(TAG, "無法顯示小視窗", e)
            Toast.makeText(this, R.string.floating_failed, Toast.LENGTH_LONG).show()
            false
        }
    }

    /** 讓小視窗留在螢幕內。 */
    private fun clampAndUpdate() {
        val c = container ?: return
        val p = params ?: return
        val dm = resources.displayMetrics
        p.x = p.x.coerceIn(0, maxOf(0, dm.widthPixels - p.width))
        p.y = p.y.coerceIn(0, maxOf(0, dm.heightPixels - p.height))
        try { wm.updateViewLayout(c, p) } catch (e: Exception) { Log.w(TAG, "更新小視窗失敗", e) }
    }

    private fun openApp() {
        val i = Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        startActivity(i)
    }

    @Suppress("DEPRECATION")
    private fun currentRotation(): Int = (getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay.rotation

    @Suppress("DEPRECATION")
    private fun vibrate() {
        val v = getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator ?: return
        if (!v.hasVibrator()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            v.vibrate(VibrationEffect.createOneShot(40, VibrationEffect.DEFAULT_AMPLITUDE))
        } else {
            v.vibrate(40)
        }
    }

    /** 外層容器：攔截所有觸控，處理拖曳、點一下（回 App）、長按（關閉）。 */
    @SuppressLint("ViewConstructor")
    private inner class FloatContainer(ctx: Context) : FrameLayout(ctx) {
        private val slop = ViewConfiguration.get(ctx).scaledTouchSlop
        private var downRawX = 0f
        private var downRawY = 0f
        private var startX = 0
        private var startY = 0
        private var dragging = false
        private var longFired = false
        private val longPress = Runnable {
            longFired = true
            vibrate()
            Toast.makeText(context, R.string.floating_closed, Toast.LENGTH_SHORT).show()
            stopSelf()
        }

        override fun onInterceptTouchEvent(ev: MotionEvent) = true

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(ev: MotionEvent): Boolean {
            val p = params ?: return true
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = ev.rawX; downRawY = ev.rawY
                    startX = p.x; startY = p.y
                    dragging = false; longFired = false
                    postDelayed(longPress, LONG_PRESS_MS)
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = ev.rawX - downRawX
                    val dy = ev.rawY - downRawY
                    if (!dragging && hypot(dx, dy) > slop) {
                        dragging = true
                        removeCallbacks(longPress)
                    }
                    if (dragging) {
                        p.x = startX + dx.toInt()
                        p.y = startY + dy.toInt()
                        clampAndUpdate()
                    }
                }
                MotionEvent.ACTION_UP -> {
                    removeCallbacks(longPress)
                    if (!dragging && !longFired && abs(ev.eventTime - ev.downTime) < LONG_PRESS_MS) openApp()
                    if (dragging) {
                        store.putInt(Keys.FLOAT_X, p.x)
                        store.putInt(Keys.FLOAT_Y, p.y)
                    }
                }
                MotionEvent.ACTION_CANCEL -> removeCallbacks(longPress)
            }
            return true
        }
    }

    // ================= 前景服務通知 =================

    private fun startAsForeground() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, getString(R.string.floating_channel), NotificationManager.IMPORTANCE_LOW)
            )
        }
        val piFlags = PendingIntent.FLAG_UPDATE_CURRENT or
            (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0)
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT),
            piFlags,
        )
        val close = PendingIntent.getService(this, 1, Intent(this, FloatingInstrumentService::class.java).setAction(ACTION_CLOSE), piFlags)
        val n: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_sai)
            .setContentTitle(getString(R.string.floating_notif_title))
            .setContentText(getString(R.string.floating_notif_text))
            .setContentIntent(open)
            .addAction(0, getString(R.string.floating_close), close)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        ServiceCompat.startForeground(this, NOTIF_ID, n, type)
    }

    companion object {
        private const val TAG = "SAI"
        private const val CHANNEL_ID = "floating"
        private const val NOTIF_ID = 1
        private const val LONG_PRESS_MS = 800L
        const val ACTION_CLOSE = "com.example.sai.action.CLOSE_FLOATING"

        fun canDrawOverlays(ctx: Context): Boolean =
            Build.VERSION.SDK_INT < Build.VERSION_CODES.M || SystemSettings.canDrawOverlays(ctx)

        fun start(ctx: Context) {
            ContextCompat.startForegroundService(ctx, Intent(ctx, FloatingInstrumentService::class.java))
        }

        fun stop(ctx: Context) {
            ctx.stopService(Intent(ctx, FloatingInstrumentService::class.java))
        }

        /** 開啟「顯示在其他應用程式上層」的系統設定頁。 */
        fun openOverlaySettings(ctx: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                ctx.startActivity(
                    Intent(SystemSettings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + ctx.packageName))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            } else {
                Toast.makeText(ctx, R.string.overlay_old_android, Toast.LENGTH_LONG).show()
            }
        }
    }
}
