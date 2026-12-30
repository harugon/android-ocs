package com.harugon.ocapture.data

import android.content.Context
import android.os.PowerManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 熱状態に応じて解析負荷を下げる（15.2節）。撮影画質は下げない。 */
class ThermalMonitor(private val context: Context) {
    private val power = context.getSystemService(PowerManager::class.java)
    private val _status = MutableStateFlow(power.currentThermalStatus)
    val status: StateFlow<Int> = _status.asStateFlow()

    private val listener = PowerManager.OnThermalStatusChangedListener { _status.value = it }

    private var running = false

    /** 何度呼んでもよい。同じ listener を2回登録すると例外になるため、動いている間は何もしない（カメラを許可した直後は続けて呼ばれる）。 */
    fun start() {
        if (running) return
        running = true
        power.addThermalStatusListener(context.mainExecutor, listener)
    }

    fun stop() {
        if (!running) return
        running = false
        power.removeThermalStatusListener(listener)
    }

    /** 解析FPSの上限。 */
    fun analysisFps(base: Int): Int = when (_status.value) {
        PowerManager.THERMAL_STATUS_NONE, PowerManager.THERMAL_STATUS_LIGHT -> base
        PowerManager.THERMAL_STATUS_MODERATE -> (base * 2 / 3).coerceAtLeast(5)
        PowerManager.THERMAL_STATUS_SEVERE -> (base / 3).coerceAtLeast(3)
        else -> 1
    }

    val isSevere: Boolean get() = _status.value >= PowerManager.THERMAL_STATUS_SEVERE
}
