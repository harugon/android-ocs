package com.harugon.ocapture.core.model

/**
 * 撮影画面に一度に1つだけ出す、短い案内（UI-006）。
 * 数値や専門用語の代わりに「次に何をすればよいか」を伝える。
 */
enum class CaptureHint(val tone: Tone) {
    /** カメラを使えない。 */
    CAMERA_ERROR(Tone.ERROR),
    /** 必須項目がすべてそろった。 */
    READY(Tone.GOOD),
    /** 位置のずれを直す。文は [Guidance] の案内を使う。 */
    MOVE(Tone.ADJUST),
    /** 撮り方が別のレンズ用に作られている。 */
    WRONG_LENS(Tone.ADJUST),
    /** 参考画像と縦横比が違う。 */
    ASPECT_MISMATCH(Tone.ADJUST),
    TOO_DARK(Tone.ADJUST),
    TOO_BRIGHT(Tone.ADJUST),
    MOVING(Tone.ADJUST),
    BLURRY(Tone.ADJUST),
    /** 今の設定では位置を測れない。 */
    ALIGN_UNAVAILABLE(Tone.INFO),
    /** マーカーがまだ写っていない。 */
    SHOW_MARKER(Tone.INFO),
    /** 参考画像とまだ重なっていない。 */
    MATCH_REFERENCE(Tone.INFO),
    ;

    enum class Tone { GOOD, ADJUST, INFO, ERROR }
}

/** [CaptureHints.pick] に渡す、いまの撮影画面の状態。 */
data class CaptureHintInput(
    val cameraError: Boolean = false,
    val modes: AlignmentModes = AlignmentModes(),
    val match: MatchReport? = null,
    val guidance: List<GuidanceInstruction> = emptyList(),
    val quality: QualityReport? = null,
    val aspectMismatch: Boolean = false,
    /** 解析が止まっている、または設定でオフになっている。 */
    val analysisStopped: Boolean = false,
    val markerBoardSelected: Boolean = false,
    /** マーカーの位置を測れている。 */
    val poseFound: Boolean = false,
    val referenceSelected: Boolean = false,
)

object CaptureHints {
    /** ピンぼけの警告は模様の少ない商品でも出やすいため、しきい値をこの割合まで下回ったときだけ伝える。 */
    private const val BLUR_MARGIN = 0.5

    fun pick(i: CaptureHintInput): CaptureHint? {
        if (i.cameraError) return CaptureHint.CAMERA_ERROR
        val marker = AlignmentMode.MARKER in i.modes && i.markerBoardSelected
        val feature = AlignmentMode.FEATURE in i.modes && i.referenceSelected
        val aligning = marker || feature
        val match = i.match
        if (!i.analysisStopped) {
            // 位置を測る相手がないとき（フリー・オーバーレイだけ・参考画像なし）は「そろった」と言わない
            if ((aligning || AlignmentMode.ANCHOR in i.modes) && match != null && match.allRequiredMatched && !match.hasLowConfidence) return CaptureHint.READY
            if (i.guidance.isNotEmpty()) return CaptureHint.MOVE
            quality(i.quality)?.let { return it }
        }
        if (i.aspectMismatch && i.referenceSelected) return CaptureHint.ASPECT_MISMATCH
        return when {
            aligning && i.analysisStopped -> CaptureHint.ALIGN_UNAVAILABLE
            marker && !i.poseFound -> CaptureHint.SHOW_MARKER
            feature || (AlignmentMode.OVERLAY in i.modes && i.referenceSelected) -> CaptureHint.MATCH_REFERENCE
            else -> null
        }
    }

    private fun quality(q: QualityReport?): CaptureHint? {
        q ?: return null
        fun bad(kind: QualityCheckKind) = q.check(kind)?.state.let { it == QualityState.WARNING || it == QualityState.FAIL }
        val blur = q.check(QualityCheckKind.FOCUS_BLUR)
        val clearlyBlurry = blur != null && bad(QualityCheckKind.FOCUS_BLUR) &&
            blur.value != null && blur.threshold != null && blur.value < blur.threshold * BLUR_MARGIN
        return when {
            bad(QualityCheckKind.LENS_MISMATCH) -> CaptureHint.WRONG_LENS
            bad(QualityCheckKind.UNDEREXPOSED) -> CaptureHint.TOO_DARK
            bad(QualityCheckKind.OVEREXPOSED) -> CaptureHint.TOO_BRIGHT
            bad(QualityCheckKind.MOTION_BLUR) -> CaptureHint.MOVING
            clearlyBlurry -> CaptureHint.BLURRY
            else -> null
        }
    }
}
