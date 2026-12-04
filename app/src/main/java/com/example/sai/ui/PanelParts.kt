package com.example.sai.ui

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import com.example.sai.attitude.HeadingSolver
import com.example.sai.display.ReadoutFormat
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToInt

/** 儀表上下（或左右）的常用開關；順序即畫面上的位置。 */
enum class PanelSwitch(val label: String) {
    // 上排（橫式時左欄）
    COMPASS("羅盤"),
    READOUT("讀數"),
    DAY_NIGHT("日夜"),
    SUPER_DIM("超暗"),
    // 下排（橫式時右欄）
    ZERO("歸零"),
    ORIENTATION("方向"),
    G_FORCE("離心力"),
    SETTINGS("設定"),
}

/** 本格使用的顏色（由日夜配色內插而來，每格更新，不配置物件）。 */
class PanelColors {
    var line = 0
    var symbol = 0
    var outline = 0
    var face = 0
    var border = 0
    var led = 0
    var offText = 0
    var north = 0
    var readoutBg = 0
}

private fun stroke() = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
private fun fill() = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
private fun text() = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.FILL
    textAlign = Paint.Align.CENTER
}

/**
 * 羅盤刻度帶：水平捲動的航向刻度，可見 ±60°。
 * 每 5° 短刻度、10° 中刻度、30° 長刻度＋度數（0–330），每 45° 標八方位（北、東北…）。
 * 中央固定指標與讀數框（例：275° 西）。
 */
class CompassTapeRenderer {

    val rect = RectF()

    private val box = RectF()
    private val pointer = Path()
    private var corner = 0f
    private var pxPerDeg = 0f
    private var tickTop = 0f
    private var shortLen = 0f
    private var midLen = 0f
    private var longLen = 0f
    private var numBaseline = 0f
    private var dirBaseline = 0f
    private var boxHeadingBaseline = 0f
    private var boxDirBaseline = 0f

    private val facePaint = fill()
    private val borderPaint = stroke()
    private val tickPaint = stroke()
    private val numPaint = text()
    private val dirPaint = text().apply { typeface = Typeface.DEFAULT_BOLD }
    private val boxPaint = fill()
    private val boxBorder = stroke()
    private val boxHeadingPaint = text().apply { typeface = Typeface.MONOSPACE }
    private val boxDirPaint = text().apply { typeface = Typeface.DEFAULT_BOLD }
    private val pointerFill = fill()
    private val pointerStroke = stroke()
    private val warnPaint = text().apply { color = 0xFFFFB300.toInt() }

    private val degLabels = Array(12) { (it * 30).toString() }
    private val headingBuf = CharArray(8)

    fun layout(left: Float, top: Float, right: Float, bottom: Float) {
        rect.set(left, top, right, bottom)
        val w = rect.width()
        val h = rect.height()
        corner = 0.08f * h
        pxPerDeg = (w / (2 * HALF_SPAN_DEG)).toFloat()
        val pad = 0.06f * h
        val pointerH = 0.13f * h
        tickTop = rect.top + pad + pointerH
        shortLen = 0.10f * h
        midLen = 0.16f * h
        longLen = 0.24f * h

        pointer.reset()
        pointer.moveTo(rect.centerX(), tickTop)
        pointer.lineTo(rect.centerX() - 0.08f * h, rect.top + pad)
        pointer.lineTo(rect.centerX() + 0.08f * h, rect.top + pad)
        pointer.close()

        borderPaint.strokeWidth = 0.02f * h
        tickPaint.strokeWidth = 0.022f * h
        numPaint.textSize = 0.19f * h
        dirPaint.textSize = 0.21f * h
        numBaseline = tickTop + longLen + 0.04f * h - numPaint.ascent()
        dirBaseline = rect.bottom - pad - dirPaint.descent()
        pointerStroke.strokeWidth = 0.015f * h
        warnPaint.textSize = 0.16f * h

        box.set(rect.centerX() - 0.13f * w, tickTop + midLen + 0.03f * h, rect.centerX() + 0.13f * w, rect.bottom - 0.04f * h)
        boxBorder.strokeWidth = 0.02f * h
        val bh = box.height()
        boxHeadingPaint.textSize = 0.44f * bh
        boxDirPaint.textSize = 0.32f * bh
        boxHeadingBaseline = box.top + 0.40f * bh - (boxHeadingPaint.ascent() + boxHeadingPaint.descent()) / 2f
        boxDirBaseline = box.top + 0.78f * bh - (boxDirPaint.ascent() + boxDirPaint.descent()) / 2f
    }

    /**
     * @param headingDeg 航向（0–360），[valid] 為 false 時忽略
     * @param needsCalibration 磁力計精度低
     * @param showBox 顯示中央讀數框（關閉時刻度與方位字照常顯示）
     */
    fun draw(canvas: Canvas, headingDeg: Double, valid: Boolean, needsCalibration: Boolean, showBox: Boolean, c: PanelColors) {
        facePaint.color = c.face
        borderPaint.color = c.border
        canvas.drawRoundRect(rect, corner, corner, facePaint)
        canvas.drawRoundRect(rect, corner, corner, borderPaint)

        tickPaint.color = c.line
        numPaint.color = c.line
        if (valid) {
            canvas.save()
            canvas.clipRect(rect.left + corner, rect.top, rect.right - corner, rect.bottom)
            val cx = rect.centerX()
            var d = floor((headingDeg - HALF_SPAN_DEG - 5) / 5).toInt() * 5
            val end = ceil((headingDeg + HALF_SPAN_DEG + 5) / 5).toInt() * 5
            while (d <= end) {
                val x = cx + ((d - headingDeg) * pxPerDeg).toFloat()
                val n = ((d % 360) + 360) % 360
                val len = when {
                    n % 30 == 0 -> longLen
                    n % 10 == 0 -> midLen
                    else -> shortLen
                }
                canvas.drawLine(x, tickTop, x, tickTop + len, tickPaint)
                if (n % 30 == 0) canvas.drawText(degLabels[n / 30], x, numBaseline, numPaint)
                if (n % 45 == 0) {
                    dirPaint.color = if (n == 0) c.north else c.line
                    canvas.drawText(HeadingSolver.DIRECTIONS[n / 45], x, dirBaseline, dirPaint)
                }
                d += 5
            }
            canvas.restore()
        }

        // 中央讀數框
        boxHeadingPaint.color = c.line
        if (!showBox) {
            if (!valid) canvas.drawText("---", box.centerX(), boxHeadingBaseline, boxHeadingPaint)
        } else {
        boxPaint.color = c.readoutBg or 0xFF000000.toInt()     // 不透明，避免後面的刻度字透出來
        boxBorder.color = c.border
        canvas.drawRoundRect(box, corner, corner, boxPaint)
        canvas.drawRoundRect(box, corner, corner, boxBorder)
        if (valid) {
            val deg = headingDeg.roundToInt() % 360
            var p = ReadoutFormat.writeLong(deg.toLong(), headingBuf, 0)
            headingBuf[p++] = '°'
            canvas.drawText(headingBuf, 0, p, box.centerX(), boxHeadingBaseline, boxHeadingPaint)
            val idx = HeadingSolver.directionIndex(headingDeg)
            boxDirPaint.color = if (idx == 0) c.north else c.line
            canvas.drawText(HeadingSolver.DIRECTIONS[idx], box.centerX(), boxDirBaseline, boxDirPaint)
        } else {
            canvas.drawText("---", box.centerX(), boxHeadingBaseline, boxHeadingPaint)
        }
        }

        pointerFill.color = c.symbol
        pointerStroke.color = c.outline
        canvas.drawPath(pointer, pointerFill)
        canvas.drawPath(pointer, pointerStroke)

        if (needsCalibration) {
            canvas.drawText("需校正", (rect.left + box.left) / 2f, rect.top + 0.06f * rect.height() - warnPaint.ascent(), warnPaint)
        }
    }

    companion object {
        const val HALF_SPAN_DEG = 60.0
    }
}

/**
 * 常用開關面板：駕駛艙按鈕樣式。按鈕上方指示燈（開＝亮），按鈕內顯示狀態，按鈕下方標示中文用途。
 */
class SwitchPanelRenderer {

    val cells = Array(PanelSwitch.values().size) { RectF() }
    private val faces = Array(cells.size) { RectF() }
    private val leds = Array(cells.size) { RectF() }
    private val progress = RectF()

    private val texts = Array(cells.size) { "" }
    private val lit = BooleanArray(cells.size)
    private val labels = PanelSwitch.values().map { it.label }.toTypedArray()

    private val facePaint = fill()
    private val borderPaint = stroke()
    private val ledPaint = fill()
    private val statePaint = text().apply { typeface = Typeface.DEFAULT_BOLD }
    private val labelPaint = text()
    /** 按下時頂面稍微變暗（離開光源）。 */
    private val pressPaint = fill().apply { color = 0x26000000 }
    private val progressPaint = fill()

    private var corner = 0f
    private val stateBaseline = FloatArray(cells.size)
    private val labelBaseline = FloatArray(cells.size)

    fun setState(sw: PanelSwitch, text: String, on: Boolean) {
        texts[sw.ordinal] = text
        lit[sw.ordinal] = on
    }

    // ---- 機械立體感：凹槽、按鍵側面（厚度）、頂面光影、斜角邊 ----
    private val sockets = Array(cells.size) { RectF() }
    private val sides = Array(cells.size) { RectF() }
    private val shadows = Array(cells.size) { RectF() }
    private val socketShaders = arrayOfNulls<Shader>(cells.size)
    private val faceShaders = arrayOfNulls<Shader>(cells.size)
    private val bevelShaders = arrayOfNulls<Shader>(cells.size)
    private val socketPaint = fill()
    private val socketRimPaint = stroke()
    private val shadowPaint = fill().apply { color = 0x70000000 }
    private val sideDarkPaint = fill().apply { color = 0x8C000000.toInt() }
    private val shadePaint = fill()
    private val bevelPaint = stroke()
    private val engravePaint = text().apply { typeface = Typeface.DEFAULT_BOLD; color = 0x99000000.toInt() }
    private var depth = 0f
    private var socketCorner = 0f

    /** 設定一格的範圍並算出按鈕與文字位置（漸層在此建立，繪製時不配置物件）。 */
    fun layoutCell(index: Int, left: Float, top: Float, right: Float, bottom: Float) {
        val cell = cells[index]
        cell.set(left, top, right, bottom)
        val cw = cell.width()
        val ch = cell.height()
        val fh = 0.50f * ch
        val fw = min(0.78f * cw, 1.65f * fh)
        depth = 0.10f * fh
        val face = faces[index]
        val faceTop = cell.top + 0.08f * ch
        face.set(cell.centerX() - fw / 2, faceTop, cell.centerX() + fw / 2, faceTop + fh)
        sides[index].set(face.left, face.top + depth, face.right, face.bottom + depth)
        shadows[index].set(face.left + 0.02f * fw, face.top + depth * 1.8f, face.right + 0.02f * fw, face.bottom + depth * 1.8f)
        val pad = 0.09f * fh
        sockets[index].set(face.left - pad, face.top - pad, face.right + pad, face.bottom + depth + pad)
        leds[index].set(face.left + 0.22f * fw, face.top + 0.10f * fh, face.right - 0.22f * fw, face.top + 0.19f * fh)
        corner = 0.14f * fh
        socketCorner = corner + pad
        borderPaint.strokeWidth = 0.03f * fh
        bevelPaint.strokeWidth = 0.035f * fh
        socketRimPaint.strokeWidth = 0.025f * fh
        statePaint.textSize = 0.30f * fh
        engravePaint.textSize = statePaint.textSize
        labelPaint.textSize = min(0.19f * ch, 0.22f * cw)
        stateBaseline[index] = face.top + 0.60f * fh - (statePaint.ascent() + statePaint.descent()) / 2f
        labelBaseline[index] = sockets[index].bottom + 0.05f * ch - labelPaint.ascent()

        val s = sockets[index]
        // 凹槽：上暗下亮（光從上方來，凹進去的上緣在陰影裡）
        socketShaders[index] = LinearGradient(0f, s.top, 0f, s.bottom,
            intArrayOf(0xFF030304.toInt(), 0xFF0B0C0E.toInt(), 0xFF1C1F24.toInt()),
            floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        // 頂面：上方受光、中段平、下方轉暗
        faceShaders[index] = LinearGradient(0f, face.top, 0f, face.bottom,
            intArrayOf(0x40FFFFFF, 0x10FFFFFF, 0x00000000, 0x4D000000),
            floatArrayOf(0f, 0.35f, 0.6f, 1f), Shader.TileMode.CLAMP)
        // 斜角邊：上緣亮、下緣暗
        bevelShaders[index] = LinearGradient(0f, face.top, 0f, face.bottom,
            intArrayOf(0x80FFFFFF.toInt(), 0x20FFFFFF, 0x30000000, 0x99000000.toInt()),
            floatArrayOf(0f, 0.3f, 0.7f, 1f), Shader.TileMode.CLAMP)
    }

    private val glowPaint = fill()
    private val glowRect = RectF()

    /**
     * 亮燈：外圈多層半透明光暈（由外而內疊加，越靠近燈越亮）＋燈本體＋偏白的燈心高光，
     * 模擬燈泡發亮。不用 BlurMaskFilter／setShadowLayer（硬體加速在舊版 Android 不支援）。
     */
    private fun drawLitLed(canvas: Canvas, led: RectF, color: Int) {
        val rgb = color and 0x00FFFFFF
        val step = GLOW_STEP * led.height()
        for (k in GLOW_LAYERS downTo 1) {
            val grow = step * k
            glowRect.set(led.left - grow, led.top - grow, led.right + grow, led.bottom + grow)
            glowPaint.color = rgb or (GLOW_ALPHA shl 24)
            val rr = led.height() / 2 + grow
            canvas.drawRoundRect(glowRect, rr, rr, glowPaint)
        }
        ledPaint.color = color
        canvas.drawRoundRect(led, led.height() / 2, led.height() / 2, ledPaint)
        // 燈心高光
        val inset = led.height() * 0.30f
        glowRect.set(led.left + inset * 2, led.top + inset, led.right - inset * 2, led.bottom - inset)
        glowPaint.color = Palettes.lerpColor(color, 0xFFFFFFFF.toInt(), 0.6f)
        canvas.drawRoundRect(glowRect, glowRect.height() / 2, glowRect.height() / 2, glowPaint)
    }

    /** @return 觸碰到的開關序號，沒有時為 -1。 */
    fun hit(x: Float, y: Float): Int {
        for (i in cells.indices) if (cells[i].contains(x, y)) return i
        return -1
    }

    /**
     * @param pressed 正在按的開關序號（-1 沒有）
     * @param zeroProgress 歸零開關長按進度（0–1）
     */
    fun draw(canvas: Canvas, pressed: Int, zeroProgress: Float, c: PanelColors) {
        facePaint.color = c.face
        borderPaint.color = c.border
        labelPaint.color = c.line
        socketRimPaint.color = c.border
        for (i in cells.indices) {
            val face = faces[i]
            val isPressed = i == pressed
            // 1. 凹槽（固定不動）
            socketPaint.shader = socketShaders[i]
            canvas.drawRoundRect(sockets[i], socketCorner, socketCorner, socketPaint)
            canvas.drawRoundRect(sockets[i], socketCorner, socketCorner, socketRimPaint)
            // 2. 按鍵陰影與側面（厚度）；按下時側面被頂面蓋住
            if (!isPressed) canvas.drawRoundRect(shadows[i], corner, corner, shadowPaint)
            canvas.drawRoundRect(sides[i], corner, corner, facePaint)
            canvas.drawRoundRect(sides[i], corner, corner, sideDarkPaint)

            // 3. 頂面：按下時往下沉
            canvas.save()
            if (isPressed) canvas.translate(0f, depth * 0.85f)
            canvas.drawRoundRect(face, corner, corner, facePaint)
            shadePaint.shader = faceShaders[i]
            canvas.drawRoundRect(face, corner, corner, shadePaint)
            if (isPressed) canvas.drawRoundRect(face, corner, corner, pressPaint)
            bevelPaint.shader = bevelShaders[i]
            canvas.drawRoundRect(face, corner, corner, bevelPaint)

            if (lit[i]) drawLitLed(canvas, leds[i], c.led) else {
                ledPaint.color = 0xFF0A0B0D.toInt()
                canvas.drawRoundRect(leds[i], leds[i].height() / 2, leds[i].height() / 2, ledPaint)
                ledPaint.color = c.border
                glowRect.set(leds[i].left, leds[i].centerY(), leds[i].right, leds[i].bottom)
                canvas.drawRoundRect(glowRect, glowRect.height() / 2, glowRect.height() / 2, ledPaint)
            }
            // 狀態字：刻印感（下方先畫一道暗影）
            val shift = 0.02f * face.height()
            canvas.drawText(texts[i], face.centerX(), stateBaseline[i] + shift, engravePaint)
            statePaint.color = if (lit[i]) c.line else c.offText
            canvas.drawText(texts[i], face.centerX(), stateBaseline[i], statePaint)
            if (i == PanelSwitch.ZERO.ordinal && zeroProgress > 0f) {
                progressPaint.color = c.led
                progress.set(face.left + corner, face.bottom - 0.10f * face.height(),
                    face.left + corner + (face.width() - 2 * corner) * zeroProgress, face.bottom - 0.04f * face.height())
                canvas.drawRect(progress, progressPaint)
            }
            canvas.restore()

            canvas.drawText(labels[i], face.centerX(), labelBaseline[i], labelPaint)
        }
    }

    companion object {
        /** 光暈層數、每層外擴（燈高的倍數）、每層透明度（0–255）。 */
        private const val GLOW_LAYERS = 14
        private const val GLOW_STEP = 0.18f
        private const val GLOW_ALPHA = 11
    }
}
