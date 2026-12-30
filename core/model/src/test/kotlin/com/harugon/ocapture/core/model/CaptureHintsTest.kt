package com.harugon.ocapture.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CaptureHintsTest {
    private val move = listOf(GuidanceInstruction(GuidanceAction.MOVE_RIGHT, 12.0, GuidanceUnit.MILLIMETER, 3.0))
    private val marker = AlignmentModes(setOf(AlignmentMode.MARKER))
    private val feature = AlignmentModes(setOf(AlignmentMode.FEATURE, AlignmentMode.OVERLAY))
    private val matched = MatchReport(listOf(MatchItem(MatchItemKind.COMPOSITION, MatchState.MATCHED)), setOf(MatchItemKind.COMPOSITION), 1.0)

    private fun quality(vararg bad: QualityCheck) = QualityReport(bad.toList())
    private fun warn(kind: QualityCheckKind, value: Double? = null, threshold: Double? = null) = QualityCheck(kind, QualityState.WARNING, value, threshold)

    @Test
    fun staysQuietWhenNothingNeedsAttention() {
        assertNull(CaptureHints.pick(CaptureHintInput()))
        // フリーでは、判定がそろっていても「ぴったり」とは言わない
        assertNull(CaptureHints.pick(CaptureHintInput(match = matched)))
        // 白い背景の白飛びや商品の黒い部分では知らせない
        assertNull(CaptureHints.pick(CaptureHintInput(quality = quality(warn(QualityCheckKind.HIGHLIGHT_CLIPPING), warn(QualityCheckKind.SHADOW_CLIPPING), warn(QualityCheckKind.SPECULAR_REFLECTION)))))
    }

    @Test
    fun oneHintInOrderOfImportance() {
        val dark = quality(warn(QualityCheckKind.UNDEREXPOSED))
        assertEquals(CaptureHint.CAMERA_ERROR, CaptureHints.pick(CaptureHintInput(cameraError = true, guidance = move)))
        assertEquals(CaptureHint.READY, CaptureHints.pick(CaptureHintInput(modes = feature, referenceSelected = true, match = matched, quality = dark)))
        assertEquals(CaptureHint.MOVE, CaptureHints.pick(CaptureHintInput(modes = feature, guidance = move, quality = dark)))
        assertEquals(CaptureHint.TOO_DARK, CaptureHints.pick(CaptureHintInput(modes = feature, referenceSelected = true, quality = dark)))
        assertEquals(CaptureHint.MATCH_REFERENCE, CaptureHints.pick(CaptureHintInput(modes = feature, referenceSelected = true)))
    }

    @Test
    fun saysWhatToDoWhileNothingIsMeasured() {
        assertEquals(CaptureHint.SHOW_MARKER, CaptureHints.pick(CaptureHintInput(modes = marker, markerBoardSelected = true)))
        assertNull(CaptureHints.pick(CaptureHintInput(modes = marker, markerBoardSelected = true, poseFound = true)))
        // ボードや参考画像を選んでいなければ、合わせる相手がないので何も言わない
        assertNull(CaptureHints.pick(CaptureHintInput(modes = marker)))
        assertNull(CaptureHints.pick(CaptureHintInput(modes = feature)))
        assertEquals(CaptureHint.ALIGN_UNAVAILABLE, CaptureHints.pick(CaptureHintInput(modes = marker, markerBoardSelected = true, analysisStopped = true)))
    }

    @Test
    fun overlayOnlyAsksToMatchButNeverSaysItIsAligned() {
        val overlay = AlignmentModes(setOf(AlignmentMode.OVERLAY))
        assertEquals(CaptureHint.MATCH_REFERENCE, CaptureHints.pick(CaptureHintInput(modes = overlay, referenceSelected = true, match = matched)))
        assertNull(CaptureHints.pick(CaptureHintInput(modes = overlay)))
        assertNull(CaptureHints.pick(CaptureHintInput(modes = feature, match = matched)))
    }

    @Test
    fun blurOnlyWhenClearlyBelowTheThreshold() {
        assertNull(CaptureHints.pick(CaptureHintInput(quality = quality(warn(QualityCheckKind.FOCUS_BLUR, 45.0, 60.0)))))
        assertEquals(CaptureHint.BLURRY, CaptureHints.pick(CaptureHintInput(quality = quality(warn(QualityCheckKind.FOCUS_BLUR, 20.0, 60.0)))))
    }
}
