package com.example.sai.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.SystemClock
import android.util.AttributeSet
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import com.example.sai.attitude.AttitudeAngles
import com.example.sai.attitude.AttitudeEngine
import com.example.sai.attitude.AttitudeSolver
import com.example.sai.attitude.HeadingSmoother
import com.example.sai.attitude.HeadingSolver
import com.example.sai.attitude.QuatSmoother
import com.example.sai.display.ReadoutFormat
import com.example.sai.settings.RollScaleStyle
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * 姿態儀繪製（規格見 docs/04_儀表繪製規格.md）。
 *
 * 所有尺寸以窗半徑 R 換算；onDraw 內不配置新物件。
 */
class AttitudeView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    interface Listener {
        fun onZeroRequested()
        fun onSingleTap()
        fun onDoubleTap()
        fun onSwitch(sw: PanelSwitch)
        /** 短按「歸零」開關：提示要長按。 */
        fun onZeroHint()
    }

    var listener: Listener? = null
    var engine: AttitudeEngine? = null

    /**
     * 精簡模式（背景小視窗）：只畫姿態儀，不畫羅盤與開關，背景透明；觸控由外層視窗處理。
     */
    var compact = false
        set(value) {
            field = value
            if (value) {
                compassEnabled = false
                showPanel = false
            }
            relayout()
        }

    // ---- 羅盤與開關面板 ----
    var compassEnabled = true
        set(value) {
            if (field == value) return
            field = value
            headingSmoother.reset()
            invalidate()
        }
    var showPanel = true
        set(value) {
            if (field == value) return
            field = value
            relayout()
        }
    /** 顯示羅盤中央讀數框（例：241° 西南）。 */
    var compassReadout = true

    /**
     * 離心力圓圈：儀表中央的空心圓，往加速度的反方向移動（即乘客被甩的方向）；
     * 左右、上下為位移，前後為大小（加速變大、煞車變小）。
     */
    var gForceEnabled = true
        set(value) {
            field = value
            gValid = false
            gHas = false
        }
    private var gRight = 0.0
    private var gForward = 0.0
    private var gUp = 0.0
    private var gHas = false
    private var gValid = false
    private val gRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val gRefPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    /** 目前配色下的圓圈顏色：無離心力（淡灰）與全亮（亮藍）。 */
    private var gRingIdle = 0
    private var gRingFull = 0
    /** 磁偏角（度，東偏為正）：真北航向 = 磁北航向 + 磁偏角。 */
    var declinationDeg = 0.0

    private val compass = CompassTapeRenderer()
    private val panel = SwitchPanelRenderer()
    private val panelColors = PanelColors()
    private val headingSmoother = HeadingSmoother()
    private var headingValid = false
    private var headingNeedsCal = false

    fun setSwitchState(sw: PanelSwitch, text: String, on: Boolean) {
        panel.setState(sw, text, on)
        invalidate()
    }

    // ---- 設定 ----
    var rollScaleStyle = RollScaleStyle.SKY
    var pitchScale = 1.0f
        set(value) {
            field = value.coerceIn(0.5f, 2.0f)
            updatePitchScale()
        }
    var smoothingTauSec = 0.10
    var showReadout = true
    var pitchTrimDeg = 0.0
    var fps30 = false
    var showFps = false
    var pixelShift = false
    /** 超暗模式：整個畫面再蓋一層黑色（0–1）。 */
    var superDimAlpha = 0f

    // ---- 狀態 ----
    private var running = false
    private var startNanos = 0L
    private var lastFrameNanos = 0L
    private val smoother = QuatSmoother()
    private val angles = AttitudeAngles()
    private var lastRoll = 0.0
    private var dispPitch = 0f
    private var dispRoll = 0f
    private var stale = false
    private var accuracyLow = false

    private val readoutBuf = CharArray(ReadoutFormat.BUFFER_SIZE)
    private var readoutLen = 0
    private var lastReadoutNanos = 0L

    private val fpsBuf = CharArray(32)
    private var fpsLen = 0
    private var fpsFrames = 0
    private var fpsWindowStart = 0L
    private var drawNanosSum = 0L

    // ---- 配色 ----
    private var fromPal = Palettes.DAY
    private var toPal = Palettes.DAY
    private var palT = 1f
    private var palStartNanos = 0L

    // ---- 幾何 ----
    private var cx = 0f
    private var cy = 0f
    private var r = 0f
    private var s = 0f
    private var ppd = 0f
    private var big = 0f
    private var caseLeft = 0f
    private var caseTop = 0f
    private var caseBitmap: Bitmap? = null
    private val caseRect = RectF()
    private val readoutRect = RectF()
    private val progressRect = RectF()
    private val flagRect = RectF()
    private var readoutBaseline = 0f
    private var flagBaseline = 0f
    private var ladderTextDy = 0f
    private var scaleLabelBaseline = 0f
    private var shortTick = 0f
    private var longTick = 0f

    private val windowPath = Path()
    private val ladderPath = Path()
    private val zeroTriPath = Path()
    private val smallTriPath = Path()
    private val pointerPath = Path()
    private val aircraftPath = Path()

    private val skyShaders = arrayOfNulls<Shader>(Palettes.ALL.size)
    private val groundShaders = arrayOfNulls<Shader>(Palettes.ALL.size)

    // ---- 畫筆（預先建立） ----
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val skyPaint = Paint()
    private val groundPaint = Paint()
    private val horizonPaint = stroke()
    private val ladderPaint = stroke()
    private val ladderTextLeft = text(Paint.Align.RIGHT)
    private val ladderTextRight = text(Paint.Align.LEFT)
    private val scalePaint = stroke()
    private val scaleFillPaint = fill()
    private val scaleTextPaint = text(Paint.Align.CENTER)
    private val pointerFill = fill()
    private val pointerStroke = stroke()
    private val aircraftOutline = stroke().apply { strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val aircraftStroke = stroke().apply { strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val dotFill = fill()
    private val dotStroke = stroke()
    private val glassPaint = fill()
    private val rimPaint = stroke().apply { color = 0xFF0C0D10.toInt() }
    private val dimPaint = fill().apply { color = Color.BLACK }
    private val readoutBgPaint = fill()
    private val readoutBorderPaint = stroke().apply { color = 0xFF555555.toInt() }
    private val readoutTextPaint = text(Paint.Align.CENTER).apply { typeface = Typeface.MONOSPACE }
    private val flagPaint = fill().apply { color = 0xFFD32F2F.toInt() }
    private val flagTextPaint = text(Paint.Align.CENTER).apply { color = Color.WHITE; typeface = Typeface.DEFAULT_BOLD }
    private val warnPaint = fill().apply { color = 0xFFFFC400.toInt() }
    private val warnTextPaint = text(Paint.Align.CENTER).apply { color = Color.BLACK; typeface = Typeface.DEFAULT_BOLD }
    private val progressPaint = stroke().apply { color = 0xFFFFC400.toInt(); strokeCap = Paint.Cap.ROUND }
    private val fpsPaint = text(Paint.Align.LEFT).apply { color = 0xFF00E676.toInt(); typeface = Typeface.MONOSPACE }

    private val ladderLabels = Array(10) { (it * 10).toString() }

    // ---- 觸控 ----
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var pressActive = false
    private var pressStartNanos = 0L
    private var downX = 0f
    private var downY = 0f
    private var zeroFired = false
    /** 這次觸控的目標：開關序號，或 [TOUCH_INSTRUMENT]。 */
    private var touchTarget = TOUCH_INSTRUMENT
    private var pressedSwitch = -1
    private val zeroRunnable = Runnable {
        pressActive = false
        zeroFired = true
        listener?.onZeroRequested()
    }
    private val gesture = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent) = true
        override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
            if (!zeroFired) {
                performClick()
                listener?.onSingleTap()
            }
            return true
        }

        override fun onDoubleTap(e: MotionEvent) = true

        // 第二次放開手指才算點兩下；若這次按住觸發了長按歸零就不算
        override fun onDoubleTapEvent(e: MotionEvent): Boolean {
            if (e.actionMasked == MotionEvent.ACTION_UP && !zeroFired) listener?.onDoubleTap()
            return true
        }
    }).apply { setIsLongpressEnabled(false) }

    init {
        isClickable = true
    }

    // ================= 公開操作 =================

    fun start() {
        running = true
        startNanos = SystemClock.elapsedRealtimeNanos()
        lastFrameNanos = 0L
        smoother.reset()
        postInvalidateOnAnimation()
    }

    fun stop() {
        running = false
        cancelPress()
    }

    /** 切換配色；[animate] 時 0.5 秒漸變。 */
    fun setPalette(p: Palette, animate: Boolean) {
        if (p === toPal && (palT >= 1f || animate)) return
        if (!animate) {
            fromPal = p; toPal = p; palT = 1f
            return
        }
        fromPal = if (palT >= 0.5f) toPal else fromPal
        toPal = p
        palT = 0f
        palStartNanos = SystemClock.elapsedRealtimeNanos()
    }

    // ================= 幾何 =================

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        relayout()
    }

    /**
     * 版面配置：
     * - 直式：上排開關 → 羅盤刻度帶 → 姿態儀 → 下排開關。
     * - 橫式：左欄開關｜羅盤刻度帶＋姿態儀｜右欄開關。
     * 羅盤關閉時保留位置（開關不跳位）；開關面板關閉時不佔空間。
     */
    private fun relayout() {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        if (compact) {
            setupInstrument(w / 2f, h / 2f, min(w, h))
            invalidate()
            return
        }
        val switches = PanelSwitch.values()
        val half = switches.size / 2
        if (h >= w) {
            val rowH = if (showPanel) 0.20f * w else 0f
            val tapeH = 0.16f * w      // 羅盤關閉時也保留位置，開關才不會跳位
            val gap = 0.02f * w
            val gaps = gap * ((if (showPanel) 2 else 0) + 1)
            val size = min(w, h - 2 * rowH - tapeH - gaps)
            val total = 2 * rowH + size + tapeH + gaps
            var y = (h - total) / 2f
            if (showPanel) {
                for (i in 0 until half) panel.layoutCell(i, w * i / half, y, w * (i + 1) / half, y + rowH)
                y += rowH + gap
            }
            compass.layout(w / 2f - 0.49f * size, y, w / 2f + 0.49f * size, y + tapeH)
            y += tapeH + gap
            setupInstrument(w / 2f, y + size / 2f, size)
            y += size
            if (showPanel) {
                y += gap
                for (i in 0 until half) panel.layoutCell(half + i, w * i / half, y, w * (i + 1) / half, y + rowH)
            }
        } else {
            val colW = if (showPanel) 0.15f * w else 0f
            val tapeH = 0.15f * h
            val gap = 0.02f * h
            val size = min(w - 2 * colW, h - tapeH - gap)
            val block = size + tapeH + gap
            val y0 = (h - block) / 2f
            compass.layout(w / 2f - 0.49f * size, y0, w / 2f + 0.49f * size, y0 + tapeH)
            setupInstrument(w / 2f, y0 + tapeH + gap + size / 2f, size)
            if (showPanel) {
                val cellH = h / half
                for (i in 0 until half) {
                    panel.layoutCell(i, 0f, cellH * i, colW, cellH * (i + 1))
                    panel.layoutCell(half + i, w - colW, cellH * i, w, cellH * (i + 1))
                }
            }
        }
        invalidate()
    }

    /** 以 (icx, icy) 為中心、邊長 size 的正方形配置姿態儀。 */
    private fun setupInstrument(icx: Float, icy: Float, size: Float) {
        s = size
        cx = icx
        cy = icy
        r = 0.425f * s
        updatePitchScale()

        windowPath.reset(); windowPath.addCircle(cx, cy, r, Path.Direction.CW)
        ladderPath.reset(); ladderPath.addCircle(cx, cy, 0.72f * r, Path.Direction.CW)

        val top = cy - r
        zeroTriPath.reset()
        zeroTriPath.moveTo(cx - 0.053f * r, top + 0.006f * r)
        zeroTriPath.lineTo(cx + 0.053f * r, top + 0.006f * r)
        zeroTriPath.lineTo(cx, top + 0.094f * r)
        zeroTriPath.close()

        smallTriPath.reset()
        smallTriPath.moveTo(cx - 0.03f * r, top + 0.006f * r)
        smallTriPath.lineTo(cx + 0.03f * r, top + 0.006f * r)
        smallTriPath.lineTo(cx, top + 0.065f * r)
        smallTriPath.close()

        pointerPath.reset()
        pointerPath.moveTo(cx, top + 0.106f * r)
        pointerPath.lineTo(cx - 0.053f * r, top + 0.194f * r)
        pointerPath.lineTo(cx + 0.053f * r, top + 0.194f * r)
        pointerPath.close()

        aircraftPath.reset()
        aircraftPath.moveTo(cx - 0.547f * r, cy)
        aircraftPath.lineTo(cx - 0.18f * r, cy)
        aircraftPath.lineTo(cx - 0.10f * r, cy + 0.082f * r)
        aircraftPath.moveTo(cx + 0.547f * r, cy)
        aircraftPath.lineTo(cx + 0.18f * r, cy)
        aircraftPath.lineTo(cx + 0.10f * r, cy + 0.082f * r)

        shortTick = 0.06f * r
        longTick = 0.11f * r

        horizonPaint.strokeWidth = 0.012f * r
        ladderPaint.strokeWidth = 0.011f * r
        ladderTextLeft.textSize = 0.07f * r
        ladderTextRight.textSize = 0.07f * r
        ladderTextDy = -(ladderTextLeft.ascent() + ladderTextLeft.descent()) / 2f
        scalePaint.strokeWidth = 0.014f * r
        scaleTextPaint.textSize = 0.065f * r
        scaleLabelBaseline = cy - 0.78f * r - (scaleTextPaint.ascent() + scaleTextPaint.descent()) / 2f
        pointerStroke.strokeWidth = 0.01f * r
        aircraftOutline.strokeWidth = 0.059f * r
        aircraftStroke.strokeWidth = 0.035f * r
        dotStroke.strokeWidth = 0.012f * r
        rimPaint.strokeWidth = 0.012f * r
        readoutBorderPaint.strokeWidth = 0.006f * r
        readoutTextPaint.textSize = 0.085f * r
        flagTextPaint.textSize = 0.08f * r
        warnTextPaint.textSize = 0.08f * r
        progressPaint.strokeWidth = 0.025f * r
        gRingPaint.strokeWidth = 0.018f * r
        gRefPaint.strokeWidth = 0.008f * r
        gRefPaint.pathEffect = DashPathEffect(floatArrayOf(0.03f * r, 0.03f * r), 0f)
        fpsPaint.textSize = 0.05f * s

        readoutRect.set(cx - 0.475f * r, cy + 0.635f * r, cx + 0.475f * r, cy + 0.805f * r)
        readoutBaseline = readoutRect.centerY() - (readoutTextPaint.ascent() + readoutTextPaint.descent()) / 2f
        flagBaseline = -(flagTextPaint.ascent() + flagTextPaint.descent()) / 2f
        progressRect.set(cx - 1.02f * r, cy - 1.02f * r, cx + 1.02f * r, cy + 1.02f * r)

        for (p in Palettes.ALL) {
            skyShaders[p.id] = LinearGradient(0f, cy - r, 0f, cy, p.skyTop, p.skyHorizon, Shader.TileMode.CLAMP)
            groundShaders[p.id] = LinearGradient(0f, cy, 0f, cy + r, p.groundHorizon, p.groundBottom, Shader.TileMode.CLAMP)
        }
        glassPaint.shader = RadialGradient(
            cx, cy, r,
            intArrayOf(0x00000000, 0x00000000, 0x73000000),
            floatArrayOf(0f, 0.88f, 1f), Shader.TileMode.CLAMP,
        )

        buildCaseBitmap()
    }

    private fun updatePitchScale() {
        ppd = r / 25f * pitchScale
        big = 90f * ppd + 2f * r
    }

    /** 儀表殼（靜態，快取成點陣圖）。 */
    private fun buildCaseBitmap() {
        caseBitmap?.recycle()
        val side = 0.98f * s
        caseLeft = cx - side / 2f
        caseTop = cy - side / 2f
        caseRect.set(caseLeft, caseTop, caseLeft + side, caseTop + side)
        val size = ceil(side).toInt().coerceAtLeast(1)
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)                 // 圓角外透明（小視窗時看得到後面的畫面）
        c.translate(-caseLeft, -caseTop)

        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(0f, caseTop, 0f, caseTop + side, 0xFF3A3F47.toInt(), 0xFF1B1E23.toInt(), Shader.TileMode.CLAMP)
        val corner = 0.06f * s
        c.drawRoundRect(caseRect, corner, corner, p)
        p.shader = null

        p.style = Paint.Style.STROKE
        p.strokeWidth = 0.004f * s
        p.color = 0xFF4A505A.toInt()
        val inset = p.strokeWidth / 2f
        val rr = RectF(caseRect.left + inset, caseRect.top + inset, caseRect.right - inset, caseRect.bottom - inset)
        c.drawRoundRect(rr, corner, corner, p)

        // 四角螺絲
        val off = 0.065f * s
        val sr = 0.025f * s
        val slot = 0.015f * s
        for ((sx, sy) in listOf(
            caseRect.left + off to caseRect.top + off, caseRect.right - off to caseRect.top + off,
            caseRect.left + off to caseRect.bottom - off, caseRect.right - off to caseRect.bottom - off,
        )) {
            p.style = Paint.Style.FILL
            p.color = 0xFF8A8F98.toInt()
            c.drawCircle(sx, sy, sr, p)
            p.style = Paint.Style.STROKE
            p.color = 0xFF222222.toInt()
            p.strokeWidth = 0.004f * s
            c.drawCircle(sx, sy, sr, p)
            p.strokeWidth = 0.006f * s
            p.color = 0xFF333333.toInt()
            c.drawLine(sx - slot, sy - slot, sx + slot, sy + slot, p)
        }

        // 圓窗外框
        p.style = Paint.Style.FILL
        p.color = 0xFF0C0D10.toInt()
        c.drawCircle(cx, cy, 1.053f * r, p)
        caseBitmap = bmp
    }

    // ================= 繪製 =================

    override fun onDraw(canvas: Canvas) {
        val t0 = System.nanoTime()
        val now = SystemClock.elapsedRealtimeNanos()
        val dt = if (lastFrameNanos == 0L) 0.0 else (now - lastFrameNanos) / 1e9
        lastFrameNanos = now

        updateAttitude(now, dt)
        updatePaletteColors(now)

        if (compact) canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR) else canvas.drawColor(Color.BLACK)
        canvas.save()
        if (pixelShift) applyPixelShift(canvas)

        caseBitmap?.let { canvas.drawBitmap(it, caseLeft, caseTop, bitmapPaint) }
        val caseDim = fromPal.caseDim + (toPal.caseDim - fromPal.caseDim) * palT
        if (caseDim > 0f) {
            dimPaint.alpha = (caseDim * 255).toInt()
            canvas.drawRect(caseRect, dimPaint)
        }

        val pitch = dispPitch
        val roll = dispRoll

        // ---- 圓窗內：天空／地面 → 離心力圓圈 → 地平線、俯仰梯、（樣式 B）滾轉刻度 ----
        canvas.save()
        canvas.clipPath(windowPath)

        canvas.save()
        canvas.rotate(-roll, cx, cy)
        canvas.translate(0f, pitch * ppd)
        drawSkyGround(canvas)
        canvas.restore()

        // 離心力圓圈在刻度下層（不隨姿態旋轉，以載具方向為準）
        if (gForceEnabled) {
            updateGForce(now, dt)
            drawGForce(canvas)
        }

        canvas.rotate(-roll, cx, cy)
        canvas.save()
        canvas.translate(0f, pitch * ppd)
        canvas.drawLine(cx - big, cy, cx + big, cy, horizonPaint)
        canvas.restore()

        canvas.save()
        canvas.clipPath(ladderPath)
        canvas.translate(0f, pitch * ppd)
        drawLadder(canvas, pitch)
        canvas.restore()

        if (rollScaleStyle == RollScaleStyle.SKY) drawRollScale(canvas)
        canvas.restore()

        if (rollScaleStyle == RollScaleStyle.CASE) drawRollScale(canvas)

        canvas.drawCircle(cx, cy, r, glassPaint)
        canvas.drawCircle(cx, cy, r, rimPaint)          // 蓋住 clipPath 鋸齒
        if (gForceEnabled) drawGForceOutside(canvas)

        // ---- 固定元件 ----
        if (rollScaleStyle == RollScaleStyle.CASE) {
            canvas.save()
            canvas.rotate(-roll, cx, cy)
            drawPointer(canvas)
            canvas.restore()
        } else {
            drawPointer(canvas)
        }
        canvas.drawPath(aircraftPath, aircraftOutline)
        canvas.drawPath(aircraftPath, aircraftStroke)
        canvas.drawCircle(cx, cy, 0.03f * r, dotFill)
        canvas.drawCircle(cx, cy, 0.03f * r, dotStroke)

        if (stale) drawOffFlag(canvas)
        if (showReadout) drawReadout(canvas, now)
        if (pressActive && touchTarget == TOUCH_INSTRUMENT) drawPressProgress(canvas, now)

        // ---- 羅盤刻度帶與開關面板 ----
        if (compassEnabled) {
            updateHeading(now, dt)
            compass.draw(canvas, headingSmoother.headingDeg, headingValid, headingNeedsCal, compassReadout, panelColors)
        }
        if (showPanel) {
            val zeroProgress = if (pressActive && touchTarget == PanelSwitch.ZERO.ordinal) {
                ((now - pressStartNanos) / LONG_PRESS_NANOS.toFloat()).coerceIn(0f, 1f)
            } else 0f
            panel.draw(canvas, pressedSwitch, zeroProgress, panelColors)
        }

        canvas.restore()

        if (superDimAlpha > 0f) {
            dimPaint.alpha = (superDimAlpha * 255).toInt()
            if (compact) {
                canvas.drawRoundRect(caseRect, 0.06f * s, 0.06f * s, dimPaint)
            } else {
                canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), dimPaint)
            }
        }

        if (showFps) drawFps(canvas, now, System.nanoTime() - t0)

        if (running) {
            if (fps30) postInvalidateDelayed(FRAME_30FPS_MS) else postInvalidateOnAnimation()
        }
    }

    private fun updateAttitude(now: Long, dt: Double) {
        val sample = engine?.latest
        stale = if (sample == null) {
            now - startNanos > STALE_NANOS
        } else {
            now - sample.receivedNanos > STALE_NANOS
        }
        if (sample != null && !stale) {
            val q = sample.vehicle
            smoother.update(q.w, q.x, q.y, q.z, dt, smoothingTauSec)
            accuracyLow = sample.accuracyLow
        }
        if (smoother.hasValue) {
            AttitudeSolver.solve(smoother.w, smoother.x, smoother.y, smoother.z, lastRoll, angles)
            lastRoll = angles.rollDeg
            dispPitch = (angles.pitchDeg + pitchTrimDeg).toFloat()
            dispRoll = angles.rollDeg.toFloat()
        }
    }

    private fun updateGForce(now: Long, dt: Double) {
        val g = engine?.latestG
        gValid = g != null && now - g.receivedNanos <= STALE_NANOS
        if (g == null || !gValid) return
        if (!gHas || dt <= 0.0) {
            gRight = g.right; gForward = g.forward; gUp = g.up
            gHas = true
            return
        }
        val a = 1.0 - kotlin.math.exp(-dt / G_TAU_SEC)
        gRight += (g.right - gRight) * a
        gForward += (g.forward - gForward) * a
        gUp += (g.up - gUp) * a
    }

    /** 本格離心力圓圈的位置與大小（窗內、窗外兩次繪製共用）。 */
    private var gDrawX = 0f
    private var gDrawY = 0f
    private var gDrawRad = 0f
    private var gDrawOk = false

    /**
     * 離心力圓圈（窗內部分，刻度下層）：1 G 位移 1.5R，圓心最遠到外殼邊緣；
     * 前後每 1 G 大小 ±240%（限制在 0.4–2.0 倍）。
     * 顏色依總 G 值從淡灰漸變到亮綠（[G_FULL_BRIGHT] 以上全亮）；不畫邊線。
     */
    private fun drawGForce(canvas: Canvas) {
        val base = G_RING_BASE * r
        canvas.drawCircle(cx, cy, base, gRefPaint)             // 0 G 參考（虛線）
        gDrawOk = gValid && gHas
        if (!gDrawOk) return
        val magG = kotlin.math.sqrt(gRight * gRight + gForward * gForward + gUp * gUp) / G_STD
        val t = (magG / G_FULL_BRIGHT).toFloat().coerceIn(0f, 1f)
        gRingPaint.color = Palettes.lerpColor(gRingIdle, gRingFull, t)
        val k = G_MOVE_PER_G * r / G_STD
        val limit = caseRect.width() / 2f                     // 外殼邊緣
        gDrawX = cx + (-gRight * k).toFloat().coerceIn(-limit, limit)
        gDrawY = cy + (gUp * k).toFloat().coerceIn(-limit, limit)
        val scale = (1.0 + gForward / G_STD * G_SIZE_PER_G).toFloat().coerceIn(0.4f, 2.0f)
        gDrawRad = base * scale
        canvas.drawCircle(gDrawX, gDrawY, gDrawRad, gRingPaint)
    }

    /** 離心力圓圈滑出圓窗的部分：畫在外殼上（裁在外殼範圍內、圓窗以外）。 */
    @Suppress("DEPRECATION")
    private fun drawGForceOutside(canvas: Canvas) {
        if (!gDrawOk) return
        if (hypot(gDrawX - cx, gDrawY - cy) + gDrawRad <= r) return   // 整圈都在窗內
        canvas.save()
        canvas.clipRect(caseRect)
        if (android.os.Build.VERSION.SDK_INT >= 26) canvas.clipOutPath(windowPath)
        else canvas.clipPath(windowPath, android.graphics.Region.Op.DIFFERENCE)
        canvas.drawCircle(gDrawX, gDrawY, gDrawRad, gRingPaint)
        canvas.restore()
    }

    private fun updateHeading(now: Long, dt: Double) {
        val h = engine?.latestHeading
        headingValid = h != null && now - h.receivedNanos <= HEADING_STALE_NANOS
        if (h != null && headingValid) {
            val q = h.vehicle
            val deg = HeadingSolver.headingDeg(q.w, q.x, q.y, q.z) + declinationDeg
            headingSmoother.update(deg, dt, HEADING_TAU_SEC)
            headingNeedsCal = h.magAccuracy <= MAG_ACCURACY_LOW
        }
        if (!headingSmoother.hasValue) headingValid = false
    }

    private fun updatePaletteColors(now: Long) {
        if (palT < 1f) {
            palT = ((now - palStartNanos) / PALETTE_ANIM_NANOS.toFloat()).coerceIn(0f, 1f)
            if (palT >= 1f) fromPal = toPal
        }
        val line = Palettes.lerpColor(fromPal.line, toPal.line, palT)
        val symbol = Palettes.lerpColor(fromPal.symbol, toPal.symbol, palT)
        val outline = Palettes.lerpColor(fromPal.outline, toPal.outline, palT)
        horizonPaint.color = line
        ladderPaint.color = line
        ladderTextLeft.color = line
        ladderTextRight.color = line
        scalePaint.color = line
        scaleFillPaint.color = line
        scaleTextPaint.color = line
        pointerFill.color = symbol
        pointerStroke.color = outline
        aircraftOutline.color = outline
        aircraftStroke.color = symbol
        dotFill.color = symbol
        dotStroke.color = outline
        readoutBgPaint.color = Palettes.lerpColor(fromPal.readoutBg, toPal.readoutBg, palT)
        readoutTextPaint.color = Palettes.lerpColor(fromPal.readoutText, toPal.readoutText, palT)

        panelColors.line = line
        panelColors.symbol = symbol
        panelColors.outline = outline
        panelColors.face = Palettes.lerpColor(fromPal.panelFace, toPal.panelFace, palT)
        panelColors.border = Palettes.lerpColor(fromPal.panelBorder, toPal.panelBorder, palT)
        panelColors.led = Palettes.lerpColor(fromPal.led, toPal.led, palT)
        panelColors.offText = Palettes.lerpColor(fromPal.offText, toPal.offText, palT)
        panelColors.north = Palettes.lerpColor(fromPal.north, toPal.north, palT)
        panelColors.readoutBg = readoutBgPaint.color
        gRingFull = Palettes.lerpColor(fromPal.gRing, toPal.gRing, palT)
        gRingIdle = Palettes.lerpColor(fromPal.gRingIdle, toPal.gRingIdle, palT)
        gRefPaint.color = (line and 0x00FFFFFF) or 0x80000000.toInt()
    }

    private fun drawSkyGround(canvas: Canvas) {
        val base = if (palT >= 1f) toPal else fromPal
        skyPaint.shader = skyShaders[base.id]
        skyPaint.alpha = 255
        canvas.drawRect(cx - big, cy - big, cx + big, cy, skyPaint)
        groundPaint.shader = groundShaders[base.id]
        groundPaint.alpha = 255
        canvas.drawRect(cx - big, cy, cx + big, cy + big, groundPaint)
        if (palT < 1f) {
            val a = (palT * 255).toInt()
            skyPaint.shader = skyShaders[toPal.id]
            skyPaint.alpha = a
            canvas.drawRect(cx - big, cy - big, cx + big, cy, skyPaint)
            groundPaint.shader = groundShaders[toPal.id]
            groundPaint.alpha = a
            canvas.drawRect(cx - big, cy, cx + big, cy + big, groundPaint)
        }
    }

    /** 俯仰梯：每 2.5° 一條，只畫目前俯仰 ±30° 內。 */
    private fun drawLadder(canvas: Canvas, pitch: Float) {
        val lo = ceil((pitch - LADDER_RANGE_DEG) / 2.5f).toInt()
        val hi = floor((pitch + LADDER_RANGE_DEG) / 2.5f).toInt()
        val gap = 0.04f * r
        for (i in lo..hi) {
            if (i == 0 || abs(i) > 36) continue
            val y = cy - i * 2.5f * ppd
            val half = when {
                i % 4 == 0 -> 0.40f * r
                i % 2 == 0 -> 0.20f * r
                else -> 0.10f * r
            }
            canvas.drawLine(cx - half, y, cx + half, y, ladderPaint)
            if (i % 4 == 0) {
                val label = ladderLabels[abs(i) / 4]
                canvas.drawText(label, cx - half - gap, y + ladderTextDy, ladderTextLeft)
                canvas.drawText(label, cx + half + gap, y + ladderTextDy, ladderTextRight)
            }
        }
    }

    /** 滾轉刻度：0（空心大三角）、±10/20（短）、±30/60（長＋數字）、±45（小三角）。 */
    private fun drawRollScale(canvas: Canvas) {
        val top = cy - r
        for (a in ROLL_TICKS) {
            canvas.save()
            canvas.rotate(a.toFloat(), cx, cy)
            when (abs(a)) {
                10, 20 -> canvas.drawLine(cx, top, cx, top + shortTick, scalePaint)
                30, 60 -> {
                    canvas.drawLine(cx, top, cx, top + longTick, scalePaint)
                    canvas.drawText(if (abs(a) == 30) "30" else "60", cx, scaleLabelBaseline, scaleTextPaint)
                }
                45 -> canvas.drawPath(smallTriPath, scaleFillPaint)
                0 -> canvas.drawPath(zeroTriPath, scalePaint)
            }
            canvas.restore()
        }
    }

    private fun drawPointer(canvas: Canvas) {
        canvas.drawPath(pointerPath, pointerFill)
        canvas.drawPath(pointerPath, pointerStroke)
    }

    private fun drawReadout(canvas: Canvas, now: Long) {
        if (now - lastReadoutNanos >= READOUT_PERIOD_NANOS || readoutLen == 0) {
            lastReadoutNanos = now
            readoutLen = ReadoutFormat.format(dispRoll.toDouble(), dispPitch.toDouble(), readoutBuf)
        }
        val corner = 0.024f * r
        canvas.drawRoundRect(readoutRect, corner, corner, readoutBgPaint)
        canvas.drawRoundRect(readoutRect, corner, corner, readoutBorderPaint)
        canvas.drawText(readoutBuf, 0, readoutLen, cx, readoutBaseline, readoutTextPaint)
        if (accuracyLow) {
            val wx = readoutRect.left - 0.08f * r
            val wy = readoutRect.centerY()
            canvas.drawCircle(wx, wy, 0.05f * r, warnPaint)
            canvas.drawText("!", wx, wy - (warnTextPaint.ascent() + warnTextPaint.descent()) / 2f, warnTextPaint)
        }
    }

    /** 感測器沒有資料：左上紅色旗標（仿真實儀表的 OFF 旗）。 */
    private fun drawOffFlag(canvas: Canvas) {
        val fx = cx - 0.45f * r
        val fy = cy - 0.45f * r
        canvas.save()
        canvas.rotate(-45f, fx, fy)
        flagRect.set(fx - 0.22f * r, fy - 0.065f * r, fx + 0.22f * r, fy + 0.065f * r)
        canvas.drawRect(flagRect, flagPaint)
        canvas.drawText("無資料", fx, fy + flagBaseline, flagTextPaint)
        canvas.restore()
    }

    private fun drawPressProgress(canvas: Canvas, now: Long) {
        val p = ((now - pressStartNanos) / LONG_PRESS_NANOS.toFloat()).coerceIn(0f, 1f)
        if (p < 0.1f) return       // 一般點擊不顯示
        canvas.drawArc(progressRect, -90f, 360f * p, false, progressPaint)
    }

    private fun drawFps(canvas: Canvas, now: Long, drawNanos: Long) {
        fpsFrames++
        drawNanosSum += drawNanos
        if (fpsWindowStart == 0L) fpsWindowStart = now
        val elapsed = now - fpsWindowStart
        if (elapsed >= 1_000_000_000L) {
            val fps = (fpsFrames * 1e9 / elapsed).roundToInt()
            val ms10 = (drawNanosSum / fpsFrames / 100_000L)   // 0.1 ms 單位
            var p = ReadoutFormat.writeLong(fps.toLong(), fpsBuf, 0)
            for (ch in " fps ") fpsBuf[p++] = ch
            p = ReadoutFormat.writeLong(ms10 / 10, fpsBuf, p)
            fpsBuf[p++] = '.'
            fpsBuf[p++] = '0' + (ms10 % 10).toInt()
            for (ch in " ms") fpsBuf[p++] = ch
            fpsLen = p
            fpsFrames = 0
            drawNanosSum = 0L
            fpsWindowStart = now
        }
        if (fpsLen > 0) canvas.drawText(fpsBuf, 0, fpsLen, 0.03f * s, 0.07f * s, fpsPaint)
    }

    /** 每分鐘換一個微小位移，減少 OLED 烙印。 */
    private fun applyPixelShift(canvas: Canvas) {
        val d = resources.displayMetrics.density   // 約 1 dp
        when ((SystemClock.elapsedRealtime() / 60_000L % 4).toInt()) {
            1 -> canvas.translate(d, 0f)
            2 -> canvas.translate(d, d)
            3 -> canvas.translate(0f, d)
        }
    }

    // ================= 觸控 =================

    /**
     * 觸控分兩種：
     * - 按到開關：放開時（手指仍在該開關上）觸發；「歸零」開關要長按 1 秒，短按只提示。
     * - 其他地方（儀表本體）：長按 1 秒歸零、點一下、點兩下。
     */
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                zeroFired = false
                pressStartNanos = SystemClock.elapsedRealtimeNanos()
                downX = event.x
                downY = event.y
                val hit = if (showPanel) panel.hit(event.x, event.y) else -1
                touchTarget = if (hit >= 0) hit else TOUCH_INSTRUMENT
                pressedSwitch = hit
                if (hit < 0 || hit == PanelSwitch.ZERO.ordinal) {
                    pressActive = true
                    postDelayed(zeroRunnable, LONG_PRESS_MS)
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (pressActive && hypot(event.x - downX, event.y - downY) > touchSlop) cancelPress()
                if (touchTarget >= 0 && !panel.cells[touchTarget].contains(event.x, event.y)) pressedSwitch = -1
            }
            MotionEvent.ACTION_UP -> {
                cancelPress()
                if (touchTarget >= 0 && pressedSwitch == touchTarget && !zeroFired) {
                    val sw = PanelSwitch.values()[touchTarget]
                    if (sw == PanelSwitch.ZERO) listener?.onZeroHint() else listener?.onSwitch(sw)
                }
                pressedSwitch = -1
            }
            MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_CANCEL -> {
                cancelPress()
                pressedSwitch = -1
            }
        }
        if (touchTarget == TOUCH_INSTRUMENT) gesture.onTouchEvent(event)
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    private fun cancelPress() {
        pressActive = false
        removeCallbacks(zeroRunnable)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        stop()
        caseBitmap?.recycle()
        caseBitmap = null
    }

    companion object {
        private val ROLL_TICKS = intArrayOf(-60, -45, -30, -20, -10, 0, 10, 20, 30, 45, 60)
        private const val LADDER_RANGE_DEG = 30f
        private const val STALE_NANOS = 500_000_000L
        private const val READOUT_PERIOD_NANOS = 100_000_000L
        private const val PALETTE_ANIM_NANOS = 500_000_000L
        private const val LONG_PRESS_MS = 1000L
        private const val LONG_PRESS_NANOS = LONG_PRESS_MS * 1_000_000L
        private const val FRAME_30FPS_MS = 33L
        private const val TOUCH_INSTRUMENT = -1
        private const val G_STD = 9.80665f
        private const val G_TAU_SEC = 0.15
        /** 0 G 時圓圈半徑（R 的倍數）。 */
        private const val G_RING_BASE = 0.30f
        /** 每 1 G 位移（R 的倍數）。 */
        private const val G_MOVE_PER_G = 1.5f
        /** 每 1 G（前後）大小變化倍率。 */
        private const val G_SIZE_PER_G = 2.4
        /** 達到全亮的總 G 值。 */
        private const val G_FULL_BRIGHT = 0.8
        private const val HEADING_STALE_NANOS = 1_000_000_000L
        private const val HEADING_TAU_SEC = 0.25
        /** SensorManager.SENSOR_STATUS_ACCURACY_LOW */
        private const val MAG_ACCURACY_LOW = 1

        private fun stroke() = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        private fun fill() = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        private fun text(align: Paint.Align) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            textAlign = align
        }
    }
}
