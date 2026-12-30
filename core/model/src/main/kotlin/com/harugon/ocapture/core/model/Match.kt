package com.harugon.ocapture.core.model

import kotlinx.serialization.Serializable
import kotlin.math.abs

/** 許容誤差（仕様書8.2節の初期値）。 */
@Serializable
data class Tolerance(
    val positionXYMm: Double = 5.0,
    val positionZMm: Double = 5.0,
    val pitchDeg: Double = 0.5,
    val yawDeg: Double = 0.5,
    val rollDeg: Double = 0.5,
    val scalePercent: Double = 1.0,
    val minInliers: Int = 20,
    val minInlierRatio: Double = 0.60,
    val maxReprojectionErrorPx: Double = 2.0,
    val exposureEv: Double = 0.2,
    val stillDurationMs: Long = 500,
    /** 特徴点による構図のずれ（画面幅・高さに対する%）。 */
    val compositionShiftPercent: Double = 1.0,
    /** 特徴点による画像上の回転（度）。 */
    val imageRotationDeg: Double = 0.5,
    /** アンカー誤差（画面対角に対する%）。 */
    val anchorErrorPercent: Double = 1.0,
    /** これ未満の推定信頼度は LOW_CONFIDENCE とする。 */
    val minConfidence: Double = 0.6,
)

@Serializable
enum class MatchState { MATCHED, ADJUSTMENT_REQUIRED, LOW_CONFIDENCE, NOT_APPLICABLE, UNKNOWN }

@Serializable
enum class MatchItemKind {
    POSITION_X, POSITION_Y, POSITION_Z, PITCH, YAW, ROLL,
    SCALE, COMPOSITION, IMAGE_ROTATION, FEATURE_INLIERS, FEATURE_INLIER_RATIO, REPROJECTION,
    ANCHORS, LENS, EXPOSURE, WHITE_BALANCE, FOCUS, STILLNESS, QUALITY,
}

@Serializable
data class MatchItem(
    val kind: MatchItemKind,
    val state: MatchState,
    val value: Double? = null,
    val tolerance: Double? = null,
    val unit: String? = null,
)

@Serializable
data class MatchReport(
    val items: List<MatchItem>,
    val required: Set<MatchItemKind>,
    /** 補助指標（0〜1）。自動シャッターの単独判定には用いない（8.3節）。 */
    val overallScore: Double?,
) {
    fun item(kind: MatchItemKind) = items.firstOrNull { it.kind == kind }

    /**
     * 必須項目がすべて MATCHED（対象外の NOT_APPLICABLE は除く）。
     * 未計測（UNKNOWN）・低信頼（LOW_CONFIDENCE）は一致とみなさない。
     */
    val allRequiredMatched: Boolean
        get() {
            if (required.isEmpty()) return false
            val states = required.map { item(it)?.state }
            return states.all { it == MatchState.MATCHED || it == MatchState.NOT_APPLICABLE } &&
                states.any { it == MatchState.MATCHED }
        }

    val hasLowConfidence: Boolean get() = items.any { it.kind in required && it.state == MatchState.LOW_CONFIDENCE }
}

/** 一致度判定の入力。null は未計測。 */
data class MatchInput(
    val feature: FeatureMetrics? = null,
    val pose: CameraPose? = null,
    val poseDelta: PoseDelta? = null,
    val anchors: List<AnchorObservation>? = null,
    val lensMatches: Boolean? = null,
    val exposureDiffEv: Double? = null,
    val whiteBalanceMatches: Boolean? = null,
    val focusReady: Boolean? = null,
    val stillForMs: Long? = null,
    val qualityAcceptable: Boolean? = null,
)

object MatchEvaluator {

    /** 有効なモードから必須項目の既定値を決める。 */
    fun defaultRequired(modes: AlignmentModes, precision: Boolean): Set<MatchItemKind> = buildSet {
        if (AlignmentMode.MARKER in modes) {
            addAll(listOf(MatchItemKind.POSITION_X, MatchItemKind.POSITION_Y, MatchItemKind.POSITION_Z,
                MatchItemKind.PITCH, MatchItemKind.YAW, MatchItemKind.ROLL, MatchItemKind.REPROJECTION))
        }
        if (AlignmentMode.FEATURE in modes) {
            addAll(listOf(MatchItemKind.COMPOSITION, MatchItemKind.SCALE, MatchItemKind.IMAGE_ROTATION,
                MatchItemKind.FEATURE_INLIERS, MatchItemKind.FEATURE_INLIER_RATIO))
        }
        if (AlignmentMode.ANCHOR in modes) add(MatchItemKind.ANCHORS)
        if (isNotEmpty()) {
            add(MatchItemKind.STILLNESS)
            add(MatchItemKind.FOCUS)
        }
        if (precision) {
            add(MatchItemKind.LENS)
            add(MatchItemKind.EXPOSURE)
        }
    }

    fun evaluate(input: MatchInput, tolerance: Tolerance, required: Set<MatchItemKind>): MatchReport {
        val items = mutableListOf<MatchItem>()

        // --- マーカー姿勢 ---
        val pose = input.pose
        val delta = input.poseDelta
        val poseReliable = pose != null && pose.confidence >= tolerance.minConfidence
        fun poseItem(kind: MatchItemKind, value: Double?, tol: Double, unit: String) {
            items += when {
                pose == null || delta == null || value == null -> MatchItem(kind, MatchState.UNKNOWN, null, tol, unit)
                !poseReliable -> MatchItem(kind, MatchState.LOW_CONFIDENCE, value, tol, unit)
                abs(value) <= tol -> MatchItem(kind, MatchState.MATCHED, value, tol, unit)
                else -> MatchItem(kind, MatchState.ADJUSTMENT_REQUIRED, value, tol, unit)
            }
        }
        poseItem(MatchItemKind.POSITION_X, delta?.rightMm, tolerance.positionXYMm, "mm")
        poseItem(MatchItemKind.POSITION_Y, delta?.downMm, tolerance.positionXYMm, "mm")
        poseItem(MatchItemKind.POSITION_Z, delta?.forwardMm, tolerance.positionZMm, "mm")
        poseItem(MatchItemKind.PITCH, delta?.tiltUpDeg, tolerance.pitchDeg, "deg")
        poseItem(MatchItemKind.YAW, delta?.panRightDeg, tolerance.yawDeg, "deg")
        poseItem(MatchItemKind.ROLL, delta?.rollClockwiseDeg, tolerance.rollDeg, "deg")
        items += when {
            pose == null -> MatchItem(MatchItemKind.REPROJECTION, MatchState.UNKNOWN, null, tolerance.maxReprojectionErrorPx, "px")
            pose.reprojectionErrorPx <= tolerance.maxReprojectionErrorPx ->
                MatchItem(MatchItemKind.REPROJECTION, MatchState.MATCHED, pose.reprojectionErrorPx, tolerance.maxReprojectionErrorPx, "px")
            else -> MatchItem(MatchItemKind.REPROJECTION, MatchState.ADJUSTMENT_REQUIRED, pose.reprojectionErrorPx, tolerance.maxReprojectionErrorPx, "px")
        }

        // --- 特徴点 ---
        val f = input.feature
        val featureReliable = f != null && f.inliers >= tolerance.minInliers &&
            f.inlierRatio >= tolerance.minInlierRatio && f.confidence >= tolerance.minConfidence
        fun featureItem(kind: MatchItemKind, value: Double?, tol: Double, unit: String) {
            items += when {
                f == null || value == null -> MatchItem(kind, MatchState.UNKNOWN, null, tol, unit)
                !featureReliable -> MatchItem(kind, MatchState.LOW_CONFIDENCE, value, tol, unit)
                abs(value) <= tol -> MatchItem(kind, MatchState.MATCHED, value, tol, unit)
                else -> MatchItem(kind, MatchState.ADJUSTMENT_REQUIRED, value, tol, unit)
            }
        }
        val shiftPercent = f?.let { maxOf(abs(it.dxRatio), abs(it.dyRatio)) * 100.0 }
        featureItem(MatchItemKind.COMPOSITION, shiftPercent, tolerance.compositionShiftPercent, "%")
        featureItem(MatchItemKind.SCALE, f?.let { (it.scale - 1.0) * 100.0 }, tolerance.scalePercent, "%")
        featureItem(MatchItemKind.IMAGE_ROTATION, f?.rotationDeg, tolerance.imageRotationDeg, "deg")
        items += when {
            f == null -> MatchItem(MatchItemKind.FEATURE_INLIERS, MatchState.UNKNOWN, null, tolerance.minInliers.toDouble())
            f.inliers >= tolerance.minInliers -> MatchItem(MatchItemKind.FEATURE_INLIERS, MatchState.MATCHED, f.inliers.toDouble(), tolerance.minInliers.toDouble())
            else -> MatchItem(MatchItemKind.FEATURE_INLIERS, MatchState.LOW_CONFIDENCE, f.inliers.toDouble(), tolerance.minInliers.toDouble())
        }
        items += when {
            f == null -> MatchItem(MatchItemKind.FEATURE_INLIER_RATIO, MatchState.UNKNOWN, null, tolerance.minInlierRatio)
            f.inlierRatio >= tolerance.minInlierRatio -> MatchItem(MatchItemKind.FEATURE_INLIER_RATIO, MatchState.MATCHED, f.inlierRatio, tolerance.minInlierRatio)
            else -> MatchItem(MatchItemKind.FEATURE_INLIER_RATIO, MatchState.LOW_CONFIDENCE, f.inlierRatio, tolerance.minInlierRatio)
        }

        // --- アンカー（FIXED のみを位置合わせの基準とする：ALN-031） ---
        val anchors = input.anchors
        items += when {
            anchors == null -> MatchItem(MatchItemKind.ANCHORS, MatchState.UNKNOWN, null, tolerance.anchorErrorPercent, "%")
            anchors.isEmpty() -> MatchItem(MatchItemKind.ANCHORS, MatchState.NOT_APPLICABLE, null, tolerance.anchorErrorPercent, "%")
            anchors.any { it.confidence < tolerance.minConfidence } ->
                MatchItem(MatchItemKind.ANCHORS, MatchState.LOW_CONFIDENCE, anchors.maxOf { it.errorRatio } * 100.0, tolerance.anchorErrorPercent, "%")
            else -> {
                val worst = anchors.maxOf { it.errorRatio } * 100.0
                MatchItem(MatchItemKind.ANCHORS, if (worst <= tolerance.anchorErrorPercent) MatchState.MATCHED else MatchState.ADJUSTMENT_REQUIRED, worst, tolerance.anchorErrorPercent, "%")
            }
        }

        // --- カメラ設定・状態 ---
        items += boolItem(MatchItemKind.LENS, input.lensMatches)
        items += when (val ev = input.exposureDiffEv) {
            null -> MatchItem(MatchItemKind.EXPOSURE, MatchState.UNKNOWN, null, tolerance.exposureEv, "EV")
            else -> MatchItem(MatchItemKind.EXPOSURE, if (abs(ev) <= tolerance.exposureEv) MatchState.MATCHED else MatchState.ADJUSTMENT_REQUIRED, ev, tolerance.exposureEv, "EV")
        }
        items += boolItem(MatchItemKind.WHITE_BALANCE, input.whiteBalanceMatches)
        items += boolItem(MatchItemKind.FOCUS, input.focusReady)
        items += when (val still = input.stillForMs) {
            null -> MatchItem(MatchItemKind.STILLNESS, MatchState.UNKNOWN, null, tolerance.stillDurationMs.toDouble(), "ms")
            else -> MatchItem(MatchItemKind.STILLNESS, if (still >= tolerance.stillDurationMs) MatchState.MATCHED else MatchState.ADJUSTMENT_REQUIRED, still.toDouble(), tolerance.stillDurationMs.toDouble(), "ms")
        }
        items += boolItem(MatchItemKind.QUALITY, input.qualityAcceptable)

        return MatchReport(items, required, overallScore(items, required))
    }

    private fun boolItem(kind: MatchItemKind, value: Boolean?) = when (value) {
        null -> MatchItem(kind, MatchState.UNKNOWN)
        true -> MatchItem(kind, MatchState.MATCHED, 1.0)
        false -> MatchItem(kind, MatchState.ADJUSTMENT_REQUIRED, 0.0)
    }

    /**
     * 必須項目の一致度の平均（0〜1）。各項目は誤差/許容誤差から算出し、
     * 未計測・低信頼は0点として扱う（未計測を一致とみなさない）。
     */
    private fun overallScore(items: List<MatchItem>, required: Set<MatchItemKind>): Double? {
        if (required.isEmpty()) return null
        val scores = required.map { kind ->
            val item = items.firstOrNull { it.kind == kind } ?: return@map 0.0
            when (item.state) {
                MatchState.MATCHED -> 1.0
                MatchState.ADJUSTMENT_REQUIRED -> {
                    val v = item.value
                    val t = item.tolerance
                    if (v != null && t != null && t > 0 && kind !in setOf(MatchItemKind.FEATURE_INLIERS, MatchItemKind.FEATURE_INLIER_RATIO, MatchItemKind.STILLNESS)) {
                        (t / abs(v)).coerceIn(0.0, 0.99)
                    } else 0.0
                }
                MatchState.NOT_APPLICABLE -> 1.0
                else -> 0.0
            }
        }
        return scores.average()
    }
}
