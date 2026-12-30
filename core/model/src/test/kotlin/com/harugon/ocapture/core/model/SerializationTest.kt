package com.harugon.ocapture.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SerializationTest {
    @Test
    fun presetRoundTrip() {
        val board = MarkerBoard.grid("b1", "Board", MarkerDictionary.ARUCO_4X4_50, 2, 2, 30.0, 10.0)
        val preset = CapturePreset(id = "p1", name = "Test", markerBoard = board,
            alignment = AlignmentModes(setOf(AlignmentMode.MARKER, AlignmentMode.OVERLAY)),
            anchors = AnchorSet(listOf(Anchor("a", "edge", AnchorType.HORIZONTAL_LINE, AnchorRole.FIXED, listOf(NormalizedPoint(0.1f, 0.5f))))),
            assist = AssistSettings(cropAspect = AspectRatioOption.R4_3))
        val json = OCaptureJson.default.encodeToString(CapturePreset.serializer(), preset)
        assertTrue(json.contains("\"schema\":\"com.harugon.ocapture.preset\""))
        val back = OCaptureJson.default.decodeFromString(CapturePreset.serializer(), json)
        assertEquals(preset, back)
        assertTrue(PresetValidator.validate(back).isEmpty())
    }

    @Test
    fun builtInPresetsAreValid() {
        BuiltInPresets.all().forEach { assertTrue(it.name, PresetValidator.validate(it).isEmpty()) }
        assertEquals(10, BuiltInPresets.all().size)
    }

    @Test
    fun invalidPresetDetected() {
        val p = CapturePreset(id = "", name = "x", capture = CaptureConfig(settings = CameraSettings(jpegQuality = 120)),
            markerBoard = MarkerBoard("b", "b", markers = listOf(MarkerPlacement(1, 0.0, 0.0, 10.0), MarkerPlacement(1, 20.0, 0.0, 10.0))))
        val errors = PresetValidator.validate(p)
        assertTrue(errors.any { it.contains("id") })
        assertTrue(errors.any { it.contains("jpegQuality") })
        assertTrue(errors.any { it.contains("duplicate") })
    }

    @Test
    fun taskImport() {
        val json = """
            {"schema":"com.harugon.ocapture.tasks","schemaVersion":1,
             "session":{"name":"S"},
             "tasks":[{"id":"A","subject":"Item A","cuts":["front","back"]},{"subject":"Item B"}],
             "extra":"ignored"}
        """.trimIndent()
        val r = TaskImporter.parse(json)
        assertTrue(r is TaskImportResult.Success)
        assertEquals(2, (r as TaskImportResult.Success).file.tasks.size)
        assertTrue(TaskImporter.parse("{not json") is TaskImportResult.Failure)
        assertTrue(TaskImporter.parse("""{"schema":"x","tasks":[]}""") is TaskImportResult.Failure)
    }

    @Test
    fun compatibilityReportsDifferencesWithoutChanging() {
        val lens = CameraLens("0", focalLengthsMm = listOf(6.3f), sensorSizeMm = SizeF2(9.8f, 7.4f))
        val preset = CapturePreset(id = "p", name = "p", deviceModel = "SM-S938", lens = lens,
            capture = CaptureConfig(lensKey = "0", format = CaptureFormat.RAW, resolution = Size2(4000, 3000),
                settings = CameraSettings(iso = 50)))
        val target = LensCapability(CameraLens("0", focalLengthsMm = listOf(5.4f), sensorSizeMm = SizeF2(9.8f, 7.4f)),
            jpegSizes = listOf(Size2(4000, 3000)), rawSizes = listOf(Size2(4080, 3060)), isoRange = IntRange2(100, 3200))
        val issues = PresetCompatibility.check(preset, "SM-S948", target, calibrationAvailable = true).map { it.kind }.toSet()
        assertTrue(CompatibilityIssueKind.DEVICE_MODEL in issues)
        assertTrue(CompatibilityIssueKind.FOCAL_LENGTH in issues)
        assertTrue(CompatibilityIssueKind.RESOLUTION in issues)
        assertTrue(CompatibilityIssueKind.FORMAT in issues)
        assertTrue(CompatibilityIssueKind.ISO_RANGE in issues)
    }

    @Test
    fun exposureMath() {
        val ev = ExposureMath.exposureDifferenceEv(100, 10_000_000, 1.8, 200, 10_000_000, 1.8)
        assertEquals(1.0, ev, 1e-9) // ISO200の方が1段明るい
        assertEquals("1/100", ExposureMath.formatShutter(10_000_000))
        assertEquals(listOf(-1.0, 0.0, 1.0), BracketPlan.exposure(1.0, 3).evSteps)
        val (t, clamped) = BracketMath.exposureFor(10_000_000, 1.0, LongRange2(1000, 15_000_000))
        assertEquals(15_000_000, t)
        assertTrue(clamped)
    }

    @Test
    fun lensClassification() {
        // メイン広角 6.3mm / 1/1.3型相当
        val wide = CameraLens("0", focalLengthsMm = listOf(6.3f), sensorSizeMm = SizeF2(9.8f, 7.35f))
        assertEquals(LensType.WIDE, wide.lensType)
        val uw = CameraLens("2", focalLengthsMm = listOf(2.2f), sensorSizeMm = SizeF2(6.4f, 4.8f))
        assertEquals(LensType.ULTRA_WIDE, uw.lensType)
    }
}
