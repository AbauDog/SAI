package com.example.sai.sensor

import android.os.Handler
import com.example.sai.attitude.AttitudeEngine
import com.example.sai.attitude.SourceKind

/** 姿態來源：在 [handler] 所屬的執行緒回呼，把手機姿態送進 [AttitudeEngine]。 */
interface AttitudeSource {
    val kind: SourceKind
    fun start(handler: Handler, engine: AttitudeEngine)
    fun stop()
}
