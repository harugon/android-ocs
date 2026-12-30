package com.harugon.ocapture.core.model

import kotlinx.serialization.Serializable

/**
 * 要求値と実測値の組（仕様書13.2節：推定値・要求値・実測値を区別する）。
 * 取得できない値は null。
 */
@Serializable
data class Observed<T>(val requested: T? = null, val actual: T? = null)

@Serializable
enum class FileRole { ORIGINAL_JPEG, ORIGINAL_RAW, METADATA, DERIVED_CROP, DERIVED_RESIZE, DERIVED_ALIGNED, DERIVED_COMPOSITE, COMPARISON }

/** 原本・派生ファイル情報。 */
@Serializable
data class FileRecord(
    val role: FileRole,
    val fileName: String,
    val mimeType: String,
    /** content:// URI（MediaStore）またはアプリ専用領域の相対パス。 */
    val uri: String,
    val sizeBytes: Long? = null,
    val width: Int? = null,
    val height: Int? = null,
    val sha256: String? = null,
)

/** 合成・派生処理の履歴（Phase 4：合成画像は原本と区別し処理履歴を記録する）。 */
@Serializable
data class ProcessingStep(
    val operation: String,
    val parameters: Map<String, String> = emptyMap(),
    val sourceCaptureIds: List<String> = emptyList(),
    val atEpochMs: Long,
)

/** 撮影メタデータ（仕様書13.2節）。撮影IDごとにJSONとして保存する。 */
@Serializable
data class CaptureMetadata(
    val schema: String = SchemaIds.CAPTURE,
    val schemaVersion: Int = SchemaIds.CURRENT_VERSION,
    val captureId: String,
    val capturedAtEpochMs: Long,
    val timeZone: String,
    val appVersion: String,
    val device: DeviceInfo,
    val cameraId: String,
    val physicalCameraId: Observed<String> = Observed(),
    val mode: CaptureMode,
    val format: CaptureFormat,
    val resolution: Size2?,
    val sensorPixelMode: Observed<SensorPixelMode> = Observed(),
    val focalLengthMm: Observed<Float> = Observed(),
    val aperture: Observed<Float> = Observed(),
    val iso: Observed<Int> = Observed(),
    val exposureTimeNs: Observed<Long> = Observed(),
    val frameDurationNs: Long? = null,
    val evCompensation: Int? = null,
    val whiteBalanceMode: Observed<WhiteBalanceMode> = Observed(),
    val wbGains: Observed<WbGains> = Observed(),
    val colorTransform: ColorTransform? = null,
    val colorTemperatureK: Int? = null,
    val focusMode: Observed<FocusMode> = Observed(),
    val focusDistanceDiopter: Observed<Float> = Observed(),
    val afState: String? = null,
    val aeState: String? = null,
    val awbState: String? = null,
    val noiseReductionMode: Observed<Int> = Observed(),
    val edgeMode: Observed<Int> = Observed(),
    val distortionCorrectionMode: Observed<Int> = Observed(),
    val oisMode: Observed<Int> = Observed(),
    val flashMode: FlashMode? = null,
    val jpegQuality: Int? = null,
    val zoomRatio: Observed<Float> = Observed(),
    /** センサー座標でのクロップ範囲。 */
    val cropRegion: Observed<RectI> = Observed(),
    val jpegOrientation: Int? = null,
    val sensorTimestampNs: Long? = null,
    /** 推定値：姿勢推定結果。 */
    val pose: CameraPose? = null,
    val poseDelta: PoseDelta? = null,
    /** 推定値：特徴点誤差。 */
    val feature: FeatureMetrics? = null,
    val anchors: List<AnchorObservation> = emptyList(),
    val match: MatchReport? = null,
    val quality: QualityReport? = null,
    val deviceAttitudeDeg: Vec3? = null,
    val referenceImageId: String? = null,
    val presetId: String? = null,
    val presetSnapshot: CapturePreset? = null,
    val calibrationProfileId: String? = null,
    val projectId: String? = null,
    val sessionId: String? = null,
    val taskId: String? = null,
    val cut: String? = null,
    val files: List<FileRecord> = emptyList(),
    val processing: List<ProcessingStep> = emptyList(),
    val warnings: List<String> = emptyList(),
    val note: String = "",
)
