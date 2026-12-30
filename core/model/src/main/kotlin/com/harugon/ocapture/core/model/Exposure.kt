package com.harugon.ocapture.core.model

import kotlin.math.abs
import kotlin.math.log2
import kotlin.math.pow

/** 露出計算のユーティリティ。 */
object ExposureMath {
    /**
     * ISO100基準の露出値 EV100 = log2(N^2 / t) - log2(ISO/100)。
     * 同じ明るさの被写体なら、値が等しいほど露出条件が近い。
     */
    fun ev100(aperture: Double, exposureTimeNs: Long, iso: Int): Double {
        require(aperture > 0 && exposureTimeNs > 0 && iso > 0)
        val t = exposureTimeNs / 1e9
        return log2(aperture * aperture / t) - log2(iso / 100.0)
    }

    /** 2つの露出条件の差（EV）。正なら [current] の方が明るく写る（露光量が多い）。 */
    fun exposureDifferenceEv(
        referenceIso: Int, referenceExposureNs: Long, referenceAperture: Double,
        currentIso: Int, currentExposureNs: Long, currentAperture: Double,
    ): Double = ev100(referenceAperture, referenceExposureNs, referenceIso) -
        ev100(currentAperture, currentExposureNs, currentIso)

    /** 平均輝度（0〜1）の比をEVに換算する。 */
    fun luminanceDifferenceEv(reference: Double, current: Double): Double? {
        if (reference <= 1e-6 || current <= 1e-6) return null
        return log2(current / reference)
    }

    /** 1/xxx 形式の表示。 */
    fun formatShutter(exposureTimeNs: Long): String {
        val seconds = exposureTimeNs / 1e9
        return if (seconds >= 0.3) {
            String.format(java.util.Locale.US, "%.1fs", seconds)
        } else {
            "1/${(1.0 / seconds).let { if (abs(it - it.toLong()) < 0.05) it.toLong().toString() else "%.0f".format(java.util.Locale.US, it) }}"
        }
    }

    /** 標準的なシャッター速度の段階（1/3段刻み）。範囲外は除外。 */
    fun shutterStops(range: LongRange2?): List<Long> {
        val stops = mutableListOf<Long>()
        var t = 1e9 * 30.0 // 30s
        while (t >= 1e9 / 16000.0) {
            stops += t.toLong()
            t /= 2.0.pow(1.0 / 3.0)
        }
        val list = stops.reversed()
        return if (range == null) list else list.filter { it in range.lower..range.upper }
    }

    fun isoStops(range: IntRange2?): List<Int> {
        val base = listOf(25, 32, 40, 50, 64, 80, 100, 125, 160, 200, 250, 320, 400, 500, 640, 800, 1000, 1250, 1600, 2000, 2500, 3200, 4000, 5000, 6400, 8000, 10000, 12800, 25600, 51200)
        return if (range == null) base else base.filter { it in range.lower..range.upper }
    }

    /** ジオプター → 距離(mm)。0は無限遠。 */
    fun diopterToMm(diopter: Float): Double? = if (diopter <= 0f) null else 1000.0 / diopter
}
