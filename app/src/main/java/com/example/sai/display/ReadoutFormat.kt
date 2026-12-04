package com.example.sai.display

import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * 讀數文字 `R:+9.9° P:-5.1°`，直接寫進預先配置的 CharArray（繪製迴圈不配置字串）。
 */
object ReadoutFormat {

    /** 足夠容納讀數的緩衝區長度。 */
    const val BUFFER_SIZE = 32

    /** @return 寫入的字元數 */
    fun format(rollDeg: Double, pitchDeg: Double, buf: CharArray): Int {
        var p = 0
        buf[p++] = 'R'; buf[p++] = ':'
        p = writeAngle(rollDeg, buf, p)
        buf[p++] = ' '
        buf[p++] = 'P'; buf[p++] = ':'
        p = writeAngle(pitchDeg, buf, p)
        return p
    }

    /** 帶正負號、一位小數、度符號。-0.0 顯示為 +0.0。 */
    fun writeAngle(value: Double, buf: CharArray, start: Int): Int {
        var p = start
        val tenths = (abs(value) * 10.0).roundToLong()
        buf[p++] = if (value < 0 && tenths != 0L) '-' else '+'
        p = writeLong(tenths / 10, buf, p)
        buf[p++] = '.'
        buf[p++] = ('0' + (tenths % 10).toInt())
        buf[p++] = '°'
        return p
    }

    /** 寫入非負整數，回傳新位置。 */
    fun writeLong(value: Long, buf: CharArray, start: Int): Int {
        var v = value
        if (v == 0L) {
            buf[start] = '0'
            return start + 1
        }
        var digits = 0
        var t = v
        while (t > 0) { digits++; t /= 10 }
        var p = start + digits - 1
        while (v > 0) {
            buf[p--] = ('0' + (v % 10).toInt())
            v /= 10
        }
        return start + digits
    }
}
