package com.example.sai.attitude

import kotlin.math.exp
import kotlin.math.sqrt

/**
 * 四元數指數平滑（nlerp）。在繪製端依實際影格間隔使用。
 * 用四元數而不是角度平滑，可避免 ±180° 折返與俯仰接近 ±90° 時滾轉亂跳。
 * 欄位是基本型別，更新時不配置新物件。
 */
class QuatSmoother {
    var w = 1.0; private set
    var x = 0.0; private set
    var y = 0.0; private set
    var z = 0.0; private set
    var hasValue = false; private set

    fun reset() {
        w = 1.0; x = 0.0; y = 0.0; z = 0.0
        hasValue = false
    }

    fun update(tw: Double, tx: Double, ty: Double, tz: Double, dtSec: Double, tauSec: Double) {
        if (!hasValue || tauSec <= 0.0) {
            set(tw, tx, ty, tz)
            hasValue = true
            return
        }
        if (dtSec <= 0.0) return
        var sw = tw; var sx = tx; var sy = ty; var sz = tz
        if (w * sw + x * sx + y * sy + z * sz < 0) {   // 取最短路徑
            sw = -sw; sx = -sx; sy = -sy; sz = -sz
        }
        val a = 1.0 - exp(-dtSec / tauSec)
        set(w + (sw - w) * a, x + (sx - x) * a, y + (sy - y) * a, z + (sz - z) * a)
    }

    private fun set(nw: Double, nx: Double, ny: Double, nz: Double) {
        val n = sqrt(nw * nw + nx * nx + ny * ny + nz * nz)
        if (n < 1e-12) return
        w = nw / n; x = nx / n; y = ny / n; z = nz / n
    }
}
