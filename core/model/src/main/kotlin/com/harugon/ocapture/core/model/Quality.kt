package com.harugon.ocapture.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class QualityCheckKind {
    FOCUS_BLUR, MOTION_BLUR, HIGHLIGHT_CLIPPING, SHADOW_CLIPPING, UNDEREXPOSED, OVEREXPOSED,
    SPECULAR_REFLECTION, FRAMING, LENS_MISMATCH,
}

@Serializable
enum class QualityState { PASS, WARNING, FAIL, UNKNOWN }

@Serializable
data class QualityCheck(val kind: QualityCheckKind, val state: QualityState, val value: Double? = null, val threshold: Double? = null)

/** 撮影品質判定のしきい値（仕様書9.1節）。端末・用途により調整可能。 */
@Serializable
data class QualityThresholds(
    /** ラプラシアン分散（解析解像度基準）。これ未満でピンぼけ警告。 */
    val minSharpness: Double = 60.0,
    /** 基準画像に対する鮮鋭度比。これ未満でピンぼけ警告。 */
    val minRelativeSharpness: Double = 0.7,
    /** 白飛び画素率（%）。 */
    val maxHighlightClipPercent: Double = 1.0,
    /** 黒つぶれ画素率（%）。 */
    val maxShadowClipPercent: Double = 2.0,
    /** 平均輝度の下限・上限（0〜1）。 */
    val minMeanLuminance: Double = 0.12,
    val maxMeanLuminance: Double = 0.85,
    /** 鏡面反射とみなす飽和ブロブの面積率（%）。 */
    val maxSpecularPercent: Double = 0.5,
    /** 手ぶれ警告の角速度（rad/s）と露光時間の積のしきい値（rad）。 */
    val maxMotionBlurRad: Double = 0.0005,
    /** フレーミング逸脱（ROIが画面外へはみ出した割合 %）。 */
    val maxFramingOutPercent: Double = 2.0,
)

/** 画像統計（解析画像・撮影画像の縮小版から算出）。 */
@Serializable
data class ImageStats(
    val width: Int,
    val height: Int,
    val meanLuminance: Double,
    val highlightClipPercent: Double,
    val shadowClipPercent: Double,
    val sharpness: Double,
    val specularPercent: Double,
    val lumaHistogram: List<Int> = emptyList(),
)

@Serializable
data class QualityReport(
    val checks: List<QualityCheck>,
    val stats: ImageStats? = null,
    val evaluatedAtEpochMs: Long = 0,
) {
    val worst: QualityState
        get() = when {
            checks.any { it.state == QualityState.FAIL } -> QualityState.FAIL
            checks.any { it.state == QualityState.WARNING } -> QualityState.WARNING
            checks.isNotEmpty() && checks.all { it.state == QualityState.PASS } -> QualityState.PASS
            else -> QualityState.UNKNOWN
        }
    val acceptable: Boolean get() = checks.none { it.state == QualityState.FAIL } && checks.any { it.state == QualityState.PASS }
    fun check(kind: QualityCheckKind) = checks.firstOrNull { it.kind == kind }
}

object QualityEvaluator {
    fun evaluate(
        stats: ImageStats?,
        thresholds: QualityThresholds,
        referenceSharpness: Double? = null,
        angularVelocityRadPerSec: Double? = null,
        exposureTimeNs: Long? = null,
        roiOutOfFramePercent: Double? = null,
        lensMatches: Boolean? = null,
        nowMs: Long = 0,
    ): QualityReport {
        val checks = mutableListOf<QualityCheck>()
        if (stats == null) {
            checks += QualityCheckKind.entries.map { QualityCheck(it, QualityState.UNKNOWN) }
            return QualityReport(checks, null, nowMs)
        }
        // ピンぼけ：基準画像がある場合は相対値、なければ絶対値
        if (referenceSharpness != null && referenceSharpness > 0) {
            val ratio = stats.sharpness / referenceSharpness
            checks += QualityCheck(QualityCheckKind.FOCUS_BLUR,
                if (ratio >= thresholds.minRelativeSharpness) QualityState.PASS else QualityState.WARNING, ratio, thresholds.minRelativeSharpness)
        } else {
            checks += QualityCheck(QualityCheckKind.FOCUS_BLUR,
                if (stats.sharpness >= thresholds.minSharpness) QualityState.PASS else QualityState.WARNING, stats.sharpness, thresholds.minSharpness)
        }
        checks += if (angularVelocityRadPerSec != null && exposureTimeNs != null) {
            val blur = angularVelocityRadPerSec * exposureTimeNs / 1e9
            QualityCheck(QualityCheckKind.MOTION_BLUR, if (blur <= thresholds.maxMotionBlurRad) QualityState.PASS else QualityState.WARNING, blur, thresholds.maxMotionBlurRad)
        } else QualityCheck(QualityCheckKind.MOTION_BLUR, QualityState.UNKNOWN)
        checks += QualityCheck(QualityCheckKind.HIGHLIGHT_CLIPPING,
            if (stats.highlightClipPercent <= thresholds.maxHighlightClipPercent) QualityState.PASS else QualityState.WARNING,
            stats.highlightClipPercent, thresholds.maxHighlightClipPercent)
        checks += QualityCheck(QualityCheckKind.SHADOW_CLIPPING,
            if (stats.shadowClipPercent <= thresholds.maxShadowClipPercent) QualityState.PASS else QualityState.WARNING,
            stats.shadowClipPercent, thresholds.maxShadowClipPercent)
        checks += QualityCheck(QualityCheckKind.UNDEREXPOSED,
            if (stats.meanLuminance >= thresholds.minMeanLuminance) QualityState.PASS else QualityState.WARNING,
            stats.meanLuminance, thresholds.minMeanLuminance)
        checks += QualityCheck(QualityCheckKind.OVEREXPOSED,
            if (stats.meanLuminance <= thresholds.maxMeanLuminance) QualityState.PASS else QualityState.WARNING,
            stats.meanLuminance, thresholds.maxMeanLuminance)
        checks += QualityCheck(QualityCheckKind.SPECULAR_REFLECTION,
            if (stats.specularPercent <= thresholds.maxSpecularPercent) QualityState.PASS else QualityState.WARNING,
            stats.specularPercent, thresholds.maxSpecularPercent)
        checks += if (roiOutOfFramePercent != null) {
            QualityCheck(QualityCheckKind.FRAMING, if (roiOutOfFramePercent <= thresholds.maxFramingOutPercent) QualityState.PASS else QualityState.WARNING,
                roiOutOfFramePercent, thresholds.maxFramingOutPercent)
        } else QualityCheck(QualityCheckKind.FRAMING, QualityState.UNKNOWN)
        checks += when (lensMatches) {
            null -> QualityCheck(QualityCheckKind.LENS_MISMATCH, QualityState.UNKNOWN)
            true -> QualityCheck(QualityCheckKind.LENS_MISMATCH, QualityState.PASS)
            false -> QualityCheck(QualityCheckKind.LENS_MISMATCH, QualityState.FAIL)
        }
        return QualityReport(checks, stats, nowMs)
    }
}
