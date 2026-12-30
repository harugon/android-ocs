package com.harugon.ocapture.core.model

import kotlinx.serialization.Serializable

/** 撮影補助表示（仕様書9.2節）。 */
@Serializable
data class AssistSettings(
    val grid: Boolean = true,
    val centerLines: Boolean = false,
    val safeArea: Boolean = false,
    val level: Boolean = true,
    val histogram: Boolean = false,
    val rgbHistogram: Boolean = false,
    val zebra: Boolean = false,
    val zebraThreshold: Float = 0.95f,
    val focusPeaking: Boolean = false,
    val showFeatures: Boolean = false,
    val cropAspect: AspectRatioOption? = null,
    /** 構図ガイド（UI-003）の表示。基準画像を選んでいる間は表示しない。 */
    val compositionGuide: Boolean = true,
)

/** 撮影プリセット（仕様書10.2節）。 */
@Serializable
data class CapturePreset(
    val schema: String = SchemaIds.PRESET,
    val schemaVersion: Int = SchemaIds.CURRENT_VERSION,
    val id: String,
    val name: String,
    val description: String = "",
    val builtIn: Boolean = false,
    /** 対象端末モデル（参考情報。移行時の差異確認に用いる）。 */
    val deviceModel: String? = null,
    /** 物理レンズの特性。端末移行時の互換性確認（10.4節）に用いる。 */
    val lens: CameraLens? = null,
    val capture: CaptureConfig = CaptureConfig(),
    val alignment: AlignmentModes = AlignmentModes(),
    val overlay: OverlaySettings = OverlaySettings(),
    val featureParams: FeatureParams = FeatureParams(),
    val referenceImageId: String? = null,
    val featureSetId: String? = null,
    val anchors: AnchorSet = AnchorSet(),
    /** 構図ガイド（UI-003）。空なら標準プリセットの既定ガイドを使う。 */
    val guide: CompositionGuide = CompositionGuide(),
    val markerBoard: MarkerBoard? = null,
    val referencePose: CameraPose? = null,
    val shootingDistanceMm: Double? = null,
    val calibrationProfileId: String? = null,
    val tolerance: Tolerance = Tolerance(),
    val requiredItems: Set<MatchItemKind>? = null,
    val quality: QualityThresholds = QualityThresholds(),
    val assist: AssistSettings = AssistSettings(),
    val autoShutter: Boolean = false,
    val lightingNote: String = "",
    val instructions: String = "",
    val tags: List<String> = emptyList(),
    val createdAtEpochMs: Long = 0,
    val updatedAtEpochMs: Long = 0,
) {
    fun effectiveRequired(): Set<MatchItemKind> =
        requiredItems ?: MatchEvaluator.defaultRequired(alignment, capture.mode == CaptureMode.PRECISION)
}

/** 標準プリセット（仕様書10.3節）。 */
object BuiltInPresets {
    const val FREE = "builtin.free"
    const val FRONT = "builtin.front"
    const val BACK = "builtin.back"
    const val SIDE = "builtin.side"
    const val OBLIQUE_45 = "builtin.oblique45"
    const val TOP_DOWN = "builtin.topdown"
    const val MACRO = "builtin.macro"
    const val SAME_SUBJECT = "builtin.same_subject"
    const val PRODUCT_COMPARISON = "builtin.product_comparison"
    const val COLOR_CHART = "builtin.color_chart"

    fun all(now: Long = 0): List<CapturePreset> = listOf(
        CapturePreset(id = FREE, name = "Free", builtIn = true, createdAtEpochMs = now, updatedAtEpochMs = now),
        CapturePreset(id = FRONT, name = "Front", builtIn = true,
            capture = CaptureConfig(mode = CaptureMode.PRECISION),
            alignment = AlignmentModes(setOf(AlignmentMode.OVERLAY)),
            assist = AssistSettings(grid = true, centerLines = true, level = true),
            instructions = "Shoot the subject straight on. Keep the camera level.", createdAtEpochMs = now, updatedAtEpochMs = now),
        CapturePreset(id = BACK, name = "Back", builtIn = true,
            capture = CaptureConfig(mode = CaptureMode.PRECISION),
            alignment = AlignmentModes(setOf(AlignmentMode.OVERLAY)),
            assist = AssistSettings(grid = true, centerLines = true, level = true),
            instructions = "Rotate the subject 180° and keep the camera position.", createdAtEpochMs = now, updatedAtEpochMs = now),
        CapturePreset(id = SIDE, name = "Side", builtIn = true,
            capture = CaptureConfig(mode = CaptureMode.PRECISION),
            alignment = AlignmentModes(setOf(AlignmentMode.OVERLAY)),
            assist = AssistSettings(grid = true, centerLines = true, level = true),
            instructions = "Shoot the subject from the side at 90°.", createdAtEpochMs = now, updatedAtEpochMs = now),
        CapturePreset(id = OBLIQUE_45, name = "Oblique 45°", builtIn = true,
            capture = CaptureConfig(mode = CaptureMode.PRECISION),
            alignment = AlignmentModes(setOf(AlignmentMode.OVERLAY, AlignmentMode.MARKER)),
            instructions = "Place the subject on the marker board and shoot from 45°.", createdAtEpochMs = now, updatedAtEpochMs = now),
        CapturePreset(id = TOP_DOWN, name = "Top-down", builtIn = true,
            capture = CaptureConfig(mode = CaptureMode.PRECISION),
            alignment = AlignmentModes(setOf(AlignmentMode.MARKER)),
            assist = AssistSettings(grid = true, level = true, centerLines = true),
            instructions = "Hold the camera parallel to the table.", createdAtEpochMs = now, updatedAtEpochMs = now),
        CapturePreset(id = MACRO, name = "Macro", builtIn = true,
            capture = CaptureConfig(mode = CaptureMode.PRECISION, settings = CameraSettings(focusMode = FocusMode.MANUAL)),
            assist = AssistSettings(focusPeaking = true, grid = false, level = true),
            instructions = "Use manual focus and focus peaking.", createdAtEpochMs = now, updatedAtEpochMs = now),
        CapturePreset(id = SAME_SUBJECT, name = "Same subject retake", builtIn = true,
            capture = CaptureConfig(mode = CaptureMode.PRECISION),
            alignment = AlignmentModes(setOf(AlignmentMode.OVERLAY, AlignmentMode.FEATURE)),
            instructions = "Select a reference image and match the composition.", createdAtEpochMs = now, updatedAtEpochMs = now),
        CapturePreset(id = PRODUCT_COMPARISON, name = "Product comparison", builtIn = true,
            capture = CaptureConfig(mode = CaptureMode.PRECISION),
            alignment = AlignmentModes(setOf(AlignmentMode.MARKER, AlignmentMode.ANCHOR)),
            instructions = "Keep the camera pose on the marker board. Align only Fixed anchors.", createdAtEpochMs = now, updatedAtEpochMs = now),
        CapturePreset(id = COLOR_CHART, name = "Color chart calibration", builtIn = true,
            capture = CaptureConfig(mode = CaptureMode.PRECISION, format = CaptureFormat.RAW_JPEG),
            assist = AssistSettings(histogram = true, rgbHistogram = true, zebra = true),
            instructions = "Shoot a gray card or color chart under the session lighting.", createdAtEpochMs = now, updatedAtEpochMs = now),
    )
}

/** プリセット検証（インポート時：10.5節）。 */
object PresetValidator {
    fun validate(preset: CapturePreset): List<String> = buildList {
        if (preset.schema != SchemaIds.PRESET) add("schema must be ${SchemaIds.PRESET} (was ${preset.schema})")
        if (preset.schemaVersion > SchemaIds.CURRENT_VERSION) add("unsupported schemaVersion ${preset.schemaVersion}")
        if (preset.id.isBlank()) add("id is empty")
        if (preset.name.isBlank()) add("name is empty")
        val s = preset.capture.settings
        if (s.jpegQuality !in 1..100) add("jpegQuality must be 1..100")
        if (s.iso != null && s.iso <= 0) add("iso must be positive")
        if (s.exposureTimeNs != null && s.exposureTimeNs <= 0) add("exposureTimeNs must be positive")
        if (s.focusDistanceDiopter != null && s.focusDistanceDiopter < 0f) add("focusDistanceDiopter must be >= 0")
        if (s.zoomRatio < 1f && s.digitalZoomEnabled) add("zoomRatio must be >= 1")
        if (preset.overlay.opacity !in 0f..1f) add("overlay.opacity must be 0..1")
        val t = preset.tolerance
        if (listOf(t.positionXYMm, t.positionZMm, t.pitchDeg, t.yawDeg, t.rollDeg, t.scalePercent, t.exposureEv).any { it < 0 }) add("tolerance must be >= 0")
        if (t.minInlierRatio !in 0.0..1.0) add("tolerance.minInlierRatio must be 0..1")
        preset.markerBoard?.let { b ->
            if (b.markers.isEmpty()) add("markerBoard has no markers")
            if (b.markers.map { it.id }.toSet().size != b.markers.size) add("markerBoard has duplicate marker ids")
            if (b.markers.any { it.sizeMm <= 0 }) add("marker size must be positive")
        }
        preset.anchors.anchors.forEach { a ->
            if (a.points.any { it.x !in 0f..1f || it.y !in 0f..1f }) add("anchor ${a.id} has points out of range")
        }
        preset.guide.shapes.forEachIndexed { i, g ->
            if (!g.isComplete) add("guide shape $i (${g.type}) needs ${g.requiredPointCount} points")
            if (g.points.any { it.x !in 0f..1f || it.y !in 0f..1f }) add("guide shape $i has points out of range")
        }
    }
}

@Serializable
enum class CompatibilityIssueKind {
    DEVICE_MODEL, LENS_NOT_FOUND, FOCAL_LENGTH, FIELD_OF_VIEW, RESOLUTION, FORMAT, ISO_RANGE, EXPOSURE_RANGE,
    MANUAL_FOCUS, MANUAL_WB, CALIBRATION, MAX_RESOLUTION,
}

@Serializable
data class CompatibilityIssue(val kind: CompatibilityIssueKind, val expected: String?, val actual: String?)

/**
 * 端末間のプリセット互換性確認（10.4節）。差異を列挙するだけで、近似設定への自動変更はしない。
 */
object PresetCompatibility {
    fun check(
        preset: CapturePreset,
        deviceModel: String,
        target: LensCapability?,
        calibrationAvailable: Boolean,
    ): List<CompatibilityIssue> = buildList {
        if (preset.deviceModel != null && preset.deviceModel != deviceModel) {
            add(CompatibilityIssue(CompatibilityIssueKind.DEVICE_MODEL, preset.deviceModel, deviceModel))
        }
        val needsLens = preset.capture.lensKey != null || preset.lens != null
        if (target == null) {
            if (needsLens) add(CompatibilityIssue(CompatibilityIssueKind.LENS_NOT_FOUND, preset.capture.lensKey, null))
            return@buildList
        }
        val expectedLens = preset.lens
        if (expectedLens != null) {
            val ef = expectedLens.focalLengthsMm.minOrNull()
            val af = target.lens.focalLengthsMm.minOrNull()
            if (ef != null && af != null && kotlin.math.abs(ef - af) > 0.05f) {
                add(CompatibilityIssue(CompatibilityIssueKind.FOCAL_LENGTH, "%.2fmm".format(ef), "%.2fmm".format(af)))
            }
            val efov = expectedLens.horizontalFovDeg
            val afov = target.lens.horizontalFovDeg
            if (efov != null && afov != null && kotlin.math.abs(efov - afov) > 0.5) {
                add(CompatibilityIssue(CompatibilityIssueKind.FIELD_OF_VIEW, "%.1f°".format(efov), "%.1f°".format(afov)))
            }
        }
        val cap = preset.capture
        cap.resolution?.let { res ->
            val sizes = when {
                cap.sensorPixelMode == SensorPixelMode.MAXIMUM_RESOLUTION && cap.format.needsRaw && !cap.format.needsJpeg -> target.maxResolutionRawSizes
                cap.sensorPixelMode == SensorPixelMode.MAXIMUM_RESOLUTION -> target.maxResolutionJpegSizes
                cap.format == CaptureFormat.RAW -> target.rawSizes
                else -> target.jpegSizes
            }
            if (res !in sizes) add(CompatibilityIssue(CompatibilityIssueKind.RESOLUTION, res.toString(), sizes.maxByOrNull { it.pixels }?.toString()))
        }
        if (cap.format.needsRaw && !target.rawSupported) add(CompatibilityIssue(CompatibilityIssueKind.FORMAT, cap.format.name, "RAW unsupported"))
        if (cap.sensorPixelMode == SensorPixelMode.MAXIMUM_RESOLUTION && !target.ultraHighResolutionSensor) {
            add(CompatibilityIssue(CompatibilityIssueKind.MAX_RESOLUTION, "MAXIMUM_RESOLUTION", "unsupported"))
        }
        val s = cap.settings
        if (s.iso != null) {
            val r = target.isoRange
            if (r == null || s.iso !in r) add(CompatibilityIssue(CompatibilityIssueKind.ISO_RANGE, s.iso.toString(), r?.let { "${it.lower}-${it.upper}" }))
        }
        if (s.exposureTimeNs != null) {
            val r = target.exposureTimeRangeNs
            if (r == null || s.exposureTimeNs !in r) add(CompatibilityIssue(CompatibilityIssueKind.EXPOSURE_RANGE, s.exposureTimeNs.toString(), r?.let { "${it.lower}-${it.upper}" }))
        }
        if (s.focusMode == FocusMode.MANUAL && !target.manualFocus) add(CompatibilityIssue(CompatibilityIssueKind.MANUAL_FOCUS, "MANUAL", "unsupported"))
        if ((s.whiteBalanceMode == WhiteBalanceMode.MANUAL_GAINS || s.whiteBalanceMode == WhiteBalanceMode.COLOR_TEMPERATURE) && !target.manualWhiteBalance) {
            add(CompatibilityIssue(CompatibilityIssueKind.MANUAL_WB, s.whiteBalanceMode.name, "unsupported"))
        }
        if (preset.calibrationProfileId != null && !calibrationAvailable) {
            add(CompatibilityIssue(CompatibilityIssueKind.CALIBRATION, preset.calibrationProfileId, null))
        }
    }
}
