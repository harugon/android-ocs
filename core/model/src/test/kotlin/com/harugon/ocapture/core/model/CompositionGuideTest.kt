package com.harugon.ocapture.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class CompositionGuideTest {
    private val custom = CompositionGuide(
        listOf(GuideShape(GuideShapeType.SUBJECT_BOX, listOf(NormalizedPoint(0.1f, 0.1f), NormalizedPoint(0.5f, 0.5f)))),
    )

    @Test
    fun builtInPresetsGetDefaultGuide() {
        val front = BuiltInPresets.all().first { it.id == BuiltInPresets.FRONT }
        assertFalse(CompositionGuides.forPreset(front).isEmpty)
    }

    @Test
    fun freePresetHasNoGuide() {
        val free = BuiltInPresets.all().first { it.id == BuiltInPresets.FREE }
        assertTrue(CompositionGuides.forPreset(free).isEmpty)
        assertTrue(CompositionGuides.forPreset(null).isEmpty)
    }

    @Test
    fun presetGuideWins() {
        val front = BuiltInPresets.all().first { it.id == BuiltInPresets.FRONT }.copy(guide = custom)
        assertSame(custom, CompositionGuides.forPreset(front))
    }

    @Test
    fun userPresetWithoutGuideHasNone() {
        assertTrue(CompositionGuides.forPreset(CapturePreset(id = "user_x", name = "x")).isEmpty)
    }

    @Test
    fun incompleteShapesAreIgnored() {
        val g = CompositionGuide(listOf(GuideShape(GuideShapeType.POLYLINE, listOf(NormalizedPoint(0f, 0f), NormalizedPoint(1f, 1f)))))
        assertTrue(g.isEmpty)
    }

    @Test
    fun builtInGuidesAreInRange() {
        BuiltInPresets.all().forEach { p ->
            val withGuide = p.copy(guide = CompositionGuides.builtInFor(p.id))
            assertEquals(p.id, emptyList<String>(), PresetValidator.validate(withGuide))
        }
    }

    @Test
    fun validatorRejectsBadGuide() {
        val bad = CapturePreset(
            id = "user_bad", name = "bad",
            guide = CompositionGuide(listOf(GuideShape(GuideShapeType.LINE, listOf(NormalizedPoint(0f, 0f), NormalizedPoint(1.5f, 0f))))),
        )
        assertTrue(PresetValidator.validate(bad).any { it.contains("guide") })
    }

    @Test
    fun guideSurvivesJsonRoundTrip() {
        val p = CapturePreset(id = "user_g", name = "g", guide = custom)
        val json = OCaptureJson.default.encodeToString(CapturePreset.serializer(), p)
        assertEquals(custom, OCaptureJson.default.decodeFromString(CapturePreset.serializer(), json).guide)
    }

    @Test
    fun oldJsonWithoutGuideStillDecodes() {
        val json = """{"schema":"${SchemaIds.PRESET}","id":"old","name":"old"}"""
        val p = OCaptureJson.default.decodeFromString(CapturePreset.serializer(), json)
        assertTrue(p.guide.isEmpty)
        assertTrue(p.assist.compositionGuide)
    }
}
