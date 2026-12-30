package com.harugon.ocapture.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MatchEvaluatorTest {
    private val tol = Tolerance()
    private val required = setOf(MatchItemKind.COMPOSITION, MatchItemKind.SCALE, MatchItemKind.FEATURE_INLIERS, MatchItemKind.STILLNESS)

    private fun metrics(dx: Double = 0.0, scale: Double = 1.0, inliers: Int = 100, ratio: Double = 0.8, conf: Double = 0.9) =
        FeatureMetrics(dx, 0.0, 0.0, scale, inliers, 120, ratio, 1.0, 0.6, conf, Size2(1000, 750))

    @Test
    fun unknownIsNeverMatched() {
        val r = MatchEvaluator.evaluate(MatchInput(), tol, required)
        assertFalse(r.allRequiredMatched)
        assertTrue(r.items.filter { it.kind in required }.all { it.state == MatchState.UNKNOWN })
        assertEquals(0.0, r.overallScore!!, 1e-9)
    }

    @Test
    fun allWithinToleranceMatches() {
        val r = MatchEvaluator.evaluate(MatchInput(feature = metrics(dx = 5.0), stillForMs = 800), tol, required)
        assertTrue(r.allRequiredMatched)
        assertEquals(1.0, r.overallScore!!, 1e-9)
    }

    @Test
    fun lowInliersIsLowConfidenceNotMatched() {
        val r = MatchEvaluator.evaluate(MatchInput(feature = metrics(inliers = 10), stillForMs = 800), tol, required)
        assertFalse(r.allRequiredMatched)
        assertEquals(MatchState.LOW_CONFIDENCE, r.item(MatchItemKind.COMPOSITION)!!.state)
        assertTrue(r.hasLowConfidence)
    }

    @Test
    fun scaleOutOfTolerance() {
        val r = MatchEvaluator.evaluate(MatchInput(feature = metrics(scale = 1.03), stillForMs = 800), tol, required)
        assertEquals(MatchState.ADJUSTMENT_REQUIRED, r.item(MatchItemKind.SCALE)!!.state)
        assertFalse(r.allRequiredMatched)
    }

    @Test
    fun poseLowConfidence() {
        val pose = CameraPose(PoseMath.identity(), listOf(0.0, 0.0, 500.0), 0.5, 0.3, 1, 4)
        val r = MatchEvaluator.evaluate(MatchInput(pose = pose, poseDelta = PoseDelta(0.0, 0.0, 0.0, 0.0, 0.0, 0.0)), tol,
            setOf(MatchItemKind.POSITION_X))
        assertEquals(MatchState.LOW_CONFIDENCE, r.item(MatchItemKind.POSITION_X)!!.state)
    }

    @Test
    fun defaultRequiredForMarker() {
        val req = MatchEvaluator.defaultRequired(AlignmentModes(setOf(AlignmentMode.MARKER)), precision = true)
        assertTrue(MatchItemKind.POSITION_Z in req)
        assertTrue(MatchItemKind.EXPOSURE in req)
        assertTrue(MatchItemKind.STILLNESS in req)
        assertTrue(MatchEvaluator.defaultRequired(AlignmentModes(), precision = false).isEmpty())
    }

    @Test
    fun hybridModes() {
        val m = AlignmentModes().toggle(AlignmentMode.OVERLAY).toggle(AlignmentMode.FEATURE)
        assertTrue(m.isHybrid)
        assertFalse(AlignmentMode.FREE in m)
        assertEquals(AlignmentModes(), m.toggle(AlignmentMode.FREE))
    }
}
