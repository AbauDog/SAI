package com.example.sai.attitude

import com.example.sai.math.Mat3
import com.example.sai.math.Quat
import com.example.sai.math.Vec3
import kotlin.math.abs

/**
 * 歸零（安裝校正）：記錄手機相對載具的安裝角度。
 *
 * [c] 是安裝矩陣 C 的四元數（載具座標 → 手機座標），執行時 `R_vehicle = R_device · C`。
 * [displayRotation] 是歸零時的畫面方向（0、1、2、3 對應 Surface.ROTATION_0／90／180／270），
 * 畫面方向不同時「螢幕右方」就不同，歸零必須視為失效。
 */
class MountCalibration(val c: Quat, val displayRotation: Int, val timeMs: Long) {

    fun vehicle(qDevice: Quat): Quat = (qDevice * c).normalized()

    /** 存檔格式：`版本;w;x;y;z;畫面方向;時間毫秒`。 */
    fun serialize(): String =
        listOf(VERSION, c.w, c.x, c.y, c.z, displayRotation, timeMs).joinToString(";")

    companion object {
        const val VERSION = 1

        /** 螢幕右方投影前的 z 分量上限；超過代表螢幕右方太接近垂直。 */
        const val MAX_SCREEN_RIGHT_TILT = 0.7

        /** 依畫面方向取「螢幕右方」在手機座標的向量。 */
        fun screenRight(displayRotation: Int): Vec3 = when (displayRotation) {
            0 -> Vec3(1.0, 0.0, 0.0)
            1 -> Vec3(0.0, -1.0, 0.0)
            2 -> Vec3(-1.0, 0.0, 0.0)
            3 -> Vec3(0.0, 1.0, 0.0)
            else -> throw IllegalArgumentException("未知的畫面方向：$displayRotation")
        }

        /**
         * 以目前手機姿態為水平算出安裝矩陣。
         * 螢幕右方太接近垂直時回傳 null（拒絕歸零）。
         */
        fun compute(qDevice: Quat, displayRotation: Int, timeMs: Long): MountCalibration? {
            val r0 = qDevice.normalized().toMat3()
            val r = r0 * screenRight(displayRotation)
            if (abs(r.z) > MAX_SCREEN_RIGHT_TILT) return null
            val xh = Vec3(r.x, r.y, 0.0).normalized()          // 載具右翼（水平）
            val zh = Vec3.Z                                     // 載具機背（朝天）
            val yh = zh cross xh                                // 載具機頭
            val v0 = Mat3.fromColumns(xh, yh, zh)
            val c = r0.transpose() * v0
            return MountCalibration(Quat.fromMat3(c), displayRotation, timeMs)
        }

        /** 讀取存檔；格式錯誤或版本不符回傳 null（視為未歸零）。 */
        fun deserialize(text: String?): MountCalibration? {
            if (text.isNullOrBlank()) return null
            val parts = text.split(";")
            if (parts.size != 7) return null
            return try {
                if (parts[0].toInt() != VERSION) return null
                val q = Quat(parts[1].toDouble(), parts[2].toDouble(), parts[3].toDouble(), parts[4].toDouble())
                val n = q.norm()
                if (n !in 0.9..1.1) return null
                val rotation = parts[5].toInt()
                if (rotation !in 0..3) return null
                MountCalibration(q.normalized(), rotation, parts[6].toLong())
            } catch (e: NumberFormatException) {
                null
            }
        }
    }
}
