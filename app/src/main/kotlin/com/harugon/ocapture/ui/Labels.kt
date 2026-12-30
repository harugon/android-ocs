package com.harugon.ocapture.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import com.harugon.ocapture.R
import com.harugon.ocapture.core.designsystem.OColors
import com.harugon.ocapture.core.model.AlignmentMode
import com.harugon.ocapture.core.model.AnchorRole
import com.harugon.ocapture.core.model.AnchorType
import com.harugon.ocapture.core.model.CaptureFormat
import com.harugon.ocapture.core.model.CaptureMode
import com.harugon.ocapture.core.model.CaptureReview
import com.harugon.ocapture.core.model.CompatibilityIssueKind
import com.harugon.ocapture.core.model.CompositeOperation
import com.harugon.ocapture.core.model.FocusMode
import com.harugon.ocapture.core.model.GuidanceAction
import com.harugon.ocapture.core.model.GuidanceInstruction
import com.harugon.ocapture.core.model.GuidanceUnit
import com.harugon.ocapture.core.model.LensCapability
import com.harugon.ocapture.core.model.LensType
import com.harugon.ocapture.core.model.MatchItem
import com.harugon.ocapture.core.model.MatchItemKind
import com.harugon.ocapture.core.model.MatchState
import com.harugon.ocapture.core.model.OverlayStyle
import com.harugon.ocapture.core.model.QualityCheckKind
import com.harugon.ocapture.core.model.QualityState
import com.harugon.ocapture.core.model.TaskStatus
import com.harugon.ocapture.core.model.WhiteBalanceMode
import kotlin.math.roundToInt

@Composable
fun label(m: AlignmentMode): String = stringResource(when (m) {
    AlignmentMode.FREE -> R.string.mode_free
    AlignmentMode.OVERLAY -> R.string.mode_overlay
    AlignmentMode.FEATURE -> R.string.mode_feature
    AlignmentMode.MARKER -> R.string.mode_marker
    AlignmentMode.ANCHOR -> R.string.mode_anchor
})

@Composable
fun label(f: CaptureFormat): String = stringResource(when (f) {
    CaptureFormat.JPEG -> R.string.format_jpeg
    CaptureFormat.RAW -> R.string.format_raw
    CaptureFormat.RAW_JPEG -> R.string.format_raw_jpeg
})

@Composable
fun label(m: CaptureMode): String = stringResource(when (m) {
    CaptureMode.STANDARD -> R.string.capture_mode_standard
    CaptureMode.PRECISION -> R.string.capture_mode_precision
    CaptureMode.MAXIMUM_RESOLUTION -> R.string.capture_mode_max_resolution
})

@Composable
fun label(m: WhiteBalanceMode): String = stringResource(when (m) {
    WhiteBalanceMode.AUTO -> R.string.wb_auto
    WhiteBalanceMode.LOCKED -> R.string.wb_locked
    WhiteBalanceMode.MANUAL_GAINS -> R.string.wb_manual_gains
    WhiteBalanceMode.COLOR_TEMPERATURE -> R.string.wb_color_temperature
})

@Composable
fun label(m: FocusMode): String = stringResource(when (m) {
    FocusMode.CONTINUOUS_AF -> R.string.focus_continuous
    FocusMode.AF_LOCK -> R.string.focus_af_lock
    FocusMode.MANUAL -> R.string.focus_manual
})

@Composable
fun label(s: OverlayStyle): String = stringResource(when (s) {
    OverlayStyle.NORMAL -> R.string.overlay_normal
    OverlayStyle.GRAYSCALE -> R.string.overlay_grayscale
    OverlayStyle.EDGES -> R.string.overlay_edges
    OverlayStyle.DIFFERENCE -> R.string.overlay_difference
})

@Composable
fun label(k: MatchItemKind): String = stringResource(when (k) {
    MatchItemKind.POSITION_X -> R.string.match_position_x
    MatchItemKind.POSITION_Y -> R.string.match_position_y
    MatchItemKind.POSITION_Z -> R.string.match_position_z
    MatchItemKind.PITCH -> R.string.match_pitch
    MatchItemKind.YAW -> R.string.match_yaw
    MatchItemKind.ROLL -> R.string.match_roll
    MatchItemKind.SCALE -> R.string.match_scale
    MatchItemKind.COMPOSITION -> R.string.match_composition
    MatchItemKind.IMAGE_ROTATION -> R.string.match_image_rotation
    MatchItemKind.FEATURE_INLIERS -> R.string.match_inliers
    MatchItemKind.FEATURE_INLIER_RATIO -> R.string.match_inlier_ratio
    MatchItemKind.REPROJECTION -> R.string.match_reprojection
    MatchItemKind.ANCHORS -> R.string.match_anchors
    MatchItemKind.LENS -> R.string.match_lens
    MatchItemKind.EXPOSURE -> R.string.match_exposure
    MatchItemKind.WHITE_BALANCE -> R.string.match_white_balance
    MatchItemKind.FOCUS -> R.string.match_focus
    MatchItemKind.STILLNESS -> R.string.match_stillness
    MatchItemKind.QUALITY -> R.string.match_quality
})

@Composable
fun label(s: MatchState): String = stringResource(when (s) {
    MatchState.MATCHED -> R.string.state_matched
    MatchState.ADJUSTMENT_REQUIRED -> R.string.state_adjust
    MatchState.LOW_CONFIDENCE -> R.string.state_low_confidence
    MatchState.NOT_APPLICABLE -> R.string.state_not_applicable
    MatchState.UNKNOWN -> R.string.state_unknown
})

@Composable
@ReadOnlyComposable
fun color(s: MatchState): Color = when (s) {
    MatchState.MATCHED -> OColors.Matched
    MatchState.ADJUSTMENT_REQUIRED -> OColors.Adjust
    MatchState.LOW_CONFIDENCE -> OColors.LowConfidence
    MatchState.NOT_APPLICABLE, MatchState.UNKNOWN -> OColors.Unknown
}

@Composable
@ReadOnlyComposable
fun color(s: QualityState): Color = when (s) {
    QualityState.PASS -> OColors.Matched
    QualityState.WARNING -> OColors.Adjust
    QualityState.FAIL -> OColors.Error
    QualityState.UNKNOWN -> OColors.Unknown
}

@Composable
fun label(s: QualityState): String = stringResource(when (s) {
    QualityState.PASS -> R.string.quality_pass
    QualityState.WARNING -> R.string.quality_warning
    QualityState.FAIL -> R.string.quality_fail
    QualityState.UNKNOWN -> R.string.state_unknown
})

@Composable
fun label(k: QualityCheckKind): String = stringResource(when (k) {
    QualityCheckKind.FOCUS_BLUR -> R.string.qc_focus_blur
    QualityCheckKind.MOTION_BLUR -> R.string.qc_motion_blur
    QualityCheckKind.HIGHLIGHT_CLIPPING -> R.string.qc_highlight
    QualityCheckKind.SHADOW_CLIPPING -> R.string.qc_shadow
    QualityCheckKind.UNDEREXPOSED -> R.string.qc_under
    QualityCheckKind.OVEREXPOSED -> R.string.qc_over
    QualityCheckKind.SPECULAR_REFLECTION -> R.string.qc_specular
    QualityCheckKind.FRAMING -> R.string.qc_framing
    QualityCheckKind.LENS_MISMATCH -> R.string.qc_lens
})

@Composable
fun label(s: TaskStatus): String = stringResource(when (s) {
    TaskStatus.PENDING -> R.string.task_pending
    TaskStatus.CAPTURED -> R.string.task_captured
    TaskStatus.NEEDS_RETAKE -> R.string.task_needs_retake
    TaskStatus.ACCEPTED -> R.string.task_accepted
    TaskStatus.SKIPPED -> R.string.task_skipped
})

@Composable
@ReadOnlyComposable
fun color(s: TaskStatus): Color = when (s) {
    TaskStatus.PENDING -> OColors.Unknown
    TaskStatus.CAPTURED -> OColors.Primary
    TaskStatus.NEEDS_RETAKE -> OColors.Adjust
    TaskStatus.ACCEPTED -> OColors.Matched
    TaskStatus.SKIPPED -> OColors.LowConfidence
}

@Composable
fun label(r: CaptureReview): String = stringResource(when (r) {
    CaptureReview.NONE -> R.string.review_none
    CaptureReview.ACCEPTED -> R.string.review_accepted
    CaptureReview.NEEDS_RETAKE -> R.string.review_retake
})

@Composable
fun label(t: AnchorType): String = stringResource(when (t) {
    AnchorType.POINT -> R.string.anchor_point
    AnchorType.LINE -> R.string.anchor_line
    AnchorType.HORIZONTAL_LINE -> R.string.anchor_hline
    AnchorType.VERTICAL_LINE -> R.string.anchor_vline
    AnchorType.CENTER -> R.string.anchor_center
    AnchorType.BOUNDING_BOX -> R.string.anchor_bbox
    AnchorType.ROI -> R.string.anchor_roi
    AnchorType.REFERENCE_SCALE -> R.string.anchor_scale
})

@Composable
fun label(r: AnchorRole): String = stringResource(when (r) {
    AnchorRole.FIXED -> R.string.role_fixed
    AnchorRole.REFERENCE -> R.string.role_reference
    AnchorRole.MEASUREMENT -> R.string.role_measurement
    AnchorRole.IGNORE -> R.string.role_ignore
})

@Composable
fun label(o: CompositeOperation): String = stringResource(when (o) {
    CompositeOperation.FOCUS_STACK -> R.string.op_focus_stack
    CompositeOperation.EXPOSURE_FUSION -> R.string.op_exposure_fusion
    CompositeOperation.HDR_MERGE -> R.string.op_hdr
    CompositeOperation.MULTI_FRAME_DENOISE -> R.string.op_denoise
    CompositeOperation.MULTI_FRAME_SUPER_RESOLUTION -> R.string.op_super_resolution
})

@Composable
fun label(k: CompatibilityIssueKind): String = stringResource(when (k) {
    CompatibilityIssueKind.DEVICE_MODEL -> R.string.compat_device
    CompatibilityIssueKind.LENS_NOT_FOUND -> R.string.compat_lens
    CompatibilityIssueKind.FOCAL_LENGTH -> R.string.compat_focal
    CompatibilityIssueKind.FIELD_OF_VIEW -> R.string.compat_fov
    CompatibilityIssueKind.RESOLUTION -> R.string.compat_resolution
    CompatibilityIssueKind.FORMAT -> R.string.compat_format
    CompatibilityIssueKind.ISO_RANGE -> R.string.compat_iso
    CompatibilityIssueKind.EXPOSURE_RANGE -> R.string.compat_exposure
    CompatibilityIssueKind.MANUAL_FOCUS -> R.string.compat_mf
    CompatibilityIssueKind.MANUAL_WB -> R.string.compat_wb
    CompatibilityIssueKind.CALIBRATION -> R.string.compat_calibration
    CompatibilityIssueKind.MAX_RESOLUTION -> R.string.compat_max_res
})

@Composable
fun lensLabel(l: LensCapability): String {
    val type = stringResource(when (l.lens.lensType) {
        LensType.ULTRA_WIDE -> R.string.lens_ultra_wide
        LensType.WIDE -> R.string.lens_wide
        LensType.TELEPHOTO -> R.string.lens_tele
        LensType.SUPER_TELEPHOTO -> R.string.lens_super_tele
        LensType.UNKNOWN -> R.string.lens_unknown
    })
    val zoom = l.lens.nominalZoom?.let { " %.1fx".format(it) } ?: ""
    val phys = if (l.lens.physicalId != null) " ·P${l.lens.physicalId}" else ""
    return "$type$zoom$phys"
}

@Composable
fun guidanceText(g: GuidanceInstruction): String = guidanceText(
    g.action,
    when (g.unit) {
        GuidanceUnit.MILLIMETER -> "%.1f mm".format(g.amount)
        GuidanceUnit.DEGREE -> "%.2f°".format(g.amount)
        GuidanceUnit.PERCENT -> "%.1f%%".format(g.amount)
    },
)

/** 案内を1つだけ出すとき用の文。端数は丸め、1未満のずれも「1」と示す。 */
@Composable
fun shortGuidanceText(g: GuidanceInstruction): String {
    val n = g.amount.roundToInt().coerceAtLeast(1)
    return guidanceText(
        g.action,
        when (g.unit) {
            GuidanceUnit.MILLIMETER -> "$n mm"
            GuidanceUnit.DEGREE -> "$n°"
            GuidanceUnit.PERCENT -> "$n%"
        },
    )
}

@Composable
private fun guidanceText(action: GuidanceAction, amount: String): String {
    return stringResource(when (action) {
        GuidanceAction.MOVE_RIGHT -> R.string.guide_move_right
        GuidanceAction.MOVE_LEFT -> R.string.guide_move_left
        GuidanceAction.MOVE_UP -> R.string.guide_move_up
        GuidanceAction.MOVE_DOWN -> R.string.guide_move_down
        GuidanceAction.MOVE_CLOSER -> R.string.guide_move_closer
        GuidanceAction.MOVE_BACK -> R.string.guide_move_back
        GuidanceAction.TILT_UP -> R.string.guide_tilt_up
        GuidanceAction.TILT_DOWN -> R.string.guide_tilt_down
        GuidanceAction.PAN_RIGHT -> R.string.guide_pan_right
        GuidanceAction.PAN_LEFT -> R.string.guide_pan_left
        GuidanceAction.ROLL_CLOCKWISE -> R.string.guide_roll_cw
        GuidanceAction.ROLL_COUNTERCLOCKWISE -> R.string.guide_roll_ccw
    }, amount)
}

fun matchValue(i: MatchItem): String {
    val v = i.value ?: return "—"
    val unit = i.unit ?: ""
    val tol = i.tolerance?.let { " / ±%.2f".format(it) } ?: ""
    return when (unit) {
        "count" -> "%d%s".format(v.toInt(), tol)
        else -> "%.2f%s %s".format(v, tol, unit).trim()
    }
}

/**
 * プリセットの表示名。標準プリセットは端末に保存された英語名ではなく、表示言語に合わせた短い名前にする
 * （構図カードの小さな枠に収まるように）。ユーザーのプリセットは保存された名前のまま。
 */
@Composable
fun presetName(p: com.harugon.ocapture.core.model.CapturePreset): String {
    if (!p.builtIn) return p.name
    val res = when (p.id) {
        com.harugon.ocapture.core.model.BuiltInPresets.FREE -> R.string.preset_builtin_free
        com.harugon.ocapture.core.model.BuiltInPresets.FRONT -> R.string.preset_builtin_front
        com.harugon.ocapture.core.model.BuiltInPresets.BACK -> R.string.preset_builtin_back
        com.harugon.ocapture.core.model.BuiltInPresets.SIDE -> R.string.preset_builtin_side
        com.harugon.ocapture.core.model.BuiltInPresets.OBLIQUE_45 -> R.string.preset_builtin_oblique45
        com.harugon.ocapture.core.model.BuiltInPresets.TOP_DOWN -> R.string.preset_builtin_topdown
        com.harugon.ocapture.core.model.BuiltInPresets.MACRO -> R.string.preset_builtin_macro
        com.harugon.ocapture.core.model.BuiltInPresets.SAME_SUBJECT -> R.string.preset_builtin_same_subject
        com.harugon.ocapture.core.model.BuiltInPresets.PRODUCT_COMPARISON -> R.string.preset_builtin_product_comparison
        com.harugon.ocapture.core.model.BuiltInPresets.COLOR_CHART -> R.string.preset_builtin_color_chart
        else -> return p.name
    }
    return stringResource(res)
}

/** 撮り方の説明（撮影のしかた）。標準のものは保存された英語の文ではなく、表示言語の文にする。 */
@Composable
fun presetInstructions(p: com.harugon.ocapture.core.model.CapturePreset): String {
    if (!p.builtIn) return p.instructions
    val res = when (p.id) {
        com.harugon.ocapture.core.model.BuiltInPresets.FREE -> R.string.preset_about_free
        com.harugon.ocapture.core.model.BuiltInPresets.FRONT -> R.string.preset_about_front
        com.harugon.ocapture.core.model.BuiltInPresets.BACK -> R.string.preset_about_back
        com.harugon.ocapture.core.model.BuiltInPresets.SIDE -> R.string.preset_about_side
        com.harugon.ocapture.core.model.BuiltInPresets.OBLIQUE_45 -> R.string.preset_about_oblique45
        com.harugon.ocapture.core.model.BuiltInPresets.TOP_DOWN -> R.string.preset_about_topdown
        com.harugon.ocapture.core.model.BuiltInPresets.MACRO -> R.string.preset_about_macro
        com.harugon.ocapture.core.model.BuiltInPresets.SAME_SUBJECT -> R.string.preset_about_same_subject
        com.harugon.ocapture.core.model.BuiltInPresets.PRODUCT_COMPARISON -> R.string.preset_about_product_comparison
        com.harugon.ocapture.core.model.BuiltInPresets.COLOR_CHART -> R.string.preset_about_color_chart
        else -> return p.instructions
    }
    return stringResource(res)
}

/** レンズの名前（倍率だけの短い形）。カメラの内部番号は出さない。 */
@Composable
fun lensName(l: LensCapability): String = lensLabel(l).substringBefore(" ·P")

/** 撮り方を選ぶ欄での並び。自分の撮り方を先に、標準のものは決まった順（英語の名前の順ではなく）で後に並べる。 */
fun List<com.harugon.ocapture.core.model.CapturePreset>.inDisplayOrder(): List<com.harugon.ocapture.core.model.CapturePreset> {
    val order = com.harugon.ocapture.core.model.BuiltInPresets.all().map { it.id }
    val (builtIn, own) = partition { it.builtIn }
    return own + builtIn.sortedBy { p -> order.indexOf(p.id).let { if (it < 0) Int.MAX_VALUE else it } }
}
