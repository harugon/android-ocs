package com.harugon.ocapture.core.model

import kotlinx.serialization.Serializable
import kotlin.math.abs

/** 撮影位置誘導の方向（ALN-022）。文言はUI側で多言語化する。 */
@Serializable
enum class GuidanceAction {
    MOVE_RIGHT, MOVE_LEFT, MOVE_UP, MOVE_DOWN, MOVE_CLOSER, MOVE_BACK,
    TILT_UP, TILT_DOWN, PAN_RIGHT, PAN_LEFT, ROLL_CLOCKWISE, ROLL_COUNTERCLOCKWISE,
}

@Serializable
enum class GuidanceUnit { MILLIMETER, DEGREE, PERCENT }

@Serializable
data class GuidanceInstruction(
    val action: GuidanceAction,
    val amount: Double,
    val unit: GuidanceUnit,
    /** 許容誤差に対する比。大きいほど優先して表示する。 */
    val severity: Double,
)

object Guidance {

    /** マーカー姿勢差分からの誘導。許容誤差内の項目は出力しない。 */
    fun fromPose(delta: PoseDelta, tolerance: Tolerance): List<GuidanceInstruction> = buildList {
        addAxis(delta.rightMm, tolerance.positionXYMm, GuidanceAction.MOVE_RIGHT, GuidanceAction.MOVE_LEFT, GuidanceUnit.MILLIMETER)
        addAxis(delta.downMm, tolerance.positionXYMm, GuidanceAction.MOVE_DOWN, GuidanceAction.MOVE_UP, GuidanceUnit.MILLIMETER)
        addAxis(delta.forwardMm, tolerance.positionZMm, GuidanceAction.MOVE_CLOSER, GuidanceAction.MOVE_BACK, GuidanceUnit.MILLIMETER)
        addAxis(delta.tiltUpDeg, tolerance.pitchDeg, GuidanceAction.TILT_UP, GuidanceAction.TILT_DOWN, GuidanceUnit.DEGREE)
        addAxis(delta.panRightDeg, tolerance.yawDeg, GuidanceAction.PAN_RIGHT, GuidanceAction.PAN_LEFT, GuidanceUnit.DEGREE)
        addAxis(delta.rollClockwiseDeg, tolerance.rollDeg, GuidanceAction.ROLL_CLOCKWISE, GuidanceAction.ROLL_COUNTERCLOCKWISE, GuidanceUnit.DEGREE)
    }.sortedByDescending { it.severity }

    /**
     * 特徴点（2D）からの誘導。距離の絶対値は求められないため、画面比（%）で示す。
     * 基準→現在の変換で被写体が右にずれている場合、カメラを右へ動かすと戻る。
     * 被写体が大きく写っている（scale>1）場合は離れる。
     */
    fun fromFeature(metrics: FeatureMetrics, tolerance: Tolerance): List<GuidanceInstruction> = buildList {
        addAxis(metrics.dxRatio * 100.0, tolerance.compositionShiftPercent, GuidanceAction.MOVE_RIGHT, GuidanceAction.MOVE_LEFT, GuidanceUnit.PERCENT)
        addAxis(metrics.dyRatio * 100.0, tolerance.compositionShiftPercent, GuidanceAction.MOVE_DOWN, GuidanceAction.MOVE_UP, GuidanceUnit.PERCENT)
        addAxis((metrics.scale - 1.0) * 100.0, tolerance.scalePercent, GuidanceAction.MOVE_BACK, GuidanceAction.MOVE_CLOSER, GuidanceUnit.PERCENT)
        addAxis(metrics.rotationDeg, tolerance.imageRotationDeg, GuidanceAction.ROLL_CLOCKWISE, GuidanceAction.ROLL_COUNTERCLOCKWISE, GuidanceUnit.DEGREE)
    }.sortedByDescending { it.severity }

    private fun MutableList<GuidanceInstruction>.addAxis(
        value: Double, tolerance: Double, positive: GuidanceAction, negative: GuidanceAction, unit: GuidanceUnit,
    ) {
        if (value.isNaN() || abs(value) <= tolerance) return
        add(GuidanceInstruction(if (value > 0) positive else negative, abs(value), unit, abs(value) / tolerance.coerceAtLeast(1e-9)))
    }
}
