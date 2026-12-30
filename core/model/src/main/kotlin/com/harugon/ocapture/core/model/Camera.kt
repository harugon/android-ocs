package com.harugon.ocapture.core.model

import kotlinx.serialization.Serializable
import kotlin.math.atan
import kotlin.math.hypot

@Serializable
data class Size2(val width: Int, val height: Int) {
    val pixels: Long get() = width.toLong() * height.toLong()
    val megapixels: Double get() = pixels / 1_000_000.0
    val aspect: Double get() = if (height == 0) 0.0 else width.toDouble() / height.toDouble()
    val longEdge: Int get() = maxOf(width, height)
    override fun toString(): String = "${width}x$height"

    companion object {
        fun parse(text: String): Size2? {
            val parts = text.lowercase().split('x')
            if (parts.size != 2) return null
            val w = parts[0].trim().toIntOrNull() ?: return null
            val h = parts[1].trim().toIntOrNull() ?: return null
            return if (w > 0 && h > 0) Size2(w, h) else null
        }
    }
}

@Serializable
data class SizeF2(val width: Float, val height: Float)

@Serializable
data class RectI(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
}

@Serializable
enum class LensFacing { BACK, FRONT, EXTERNAL, UNKNOWN }

/** 画角から推定するレンズの種類。カメラIDのハードコードを避けるため、焦点距離・画角から分類する（CAM-010）。 */
@Serializable
enum class LensType { ULTRA_WIDE, WIDE, TELEPHOTO, SUPER_TELEPHOTO, UNKNOWN }

@Serializable
enum class CaptureFormat {
    JPEG, RAW, RAW_JPEG;

    val needsJpeg: Boolean get() = this != RAW
    val needsRaw: Boolean get() = this != JPEG
}

@Serializable
enum class CaptureMode { STANDARD, PRECISION, MAXIMUM_RESOLUTION }

@Serializable
enum class SensorPixelMode { DEFAULT, MAXIMUM_RESOLUTION }

@Serializable
enum class HardwareLevel { LEGACY, LIMITED, FULL, LEVEL_3, EXTERNAL, UNKNOWN }

/**
 * 1つの撮影可能なレンズ。論理カメラ単体、または論理カメラ配下の物理カメラを表す。
 */
@Serializable
data class CameraLens(
    /** CameraManagerで開くID（論理カメラID）。 */
    val cameraId: String,
    /** 物理カメラID。論理カメラ単体を使う場合はnull。 */
    val physicalId: String? = null,
    val facing: LensFacing = LensFacing.BACK,
    val focalLengthsMm: List<Float> = emptyList(),
    val apertures: List<Float> = emptyList(),
    val sensorSizeMm: SizeF2? = null,
    val pixelArraySize: Size2? = null,
    val activeArray: RectI? = null,
    val maxResolutionActiveArray: RectI? = null,
    /** 最短撮影距離（ジオプター）。0は固定焦点。 */
    val minFocusDistanceDiopter: Float? = null,
    val hyperfocalDistanceDiopter: Float? = null,
    val focusDistanceCalibration: String? = null,
) {
    val key: String get() = if (physicalId == null) cameraId else "$cameraId/$physicalId"

    /** 水平画角（度）。 */
    val horizontalFovDeg: Double?
        get() {
            val f = focalLengthsMm.minOrNull() ?: return null
            val w = sensorSizeMm?.width ?: return null
            if (f <= 0f) return null
            return Math.toDegrees(2.0 * atan(w / (2.0 * f)))
        }

    /** 35mm判換算焦点距離（対角基準）。 */
    val equivalentFocalLengthMm: Double?
        get() {
            val f = focalLengthsMm.minOrNull() ?: return null
            val s = sensorSizeMm ?: return null
            val diag = hypot(s.width.toDouble(), s.height.toDouble())
            if (diag <= 0.0) return null
            return f * FULL_FRAME_DIAGONAL_MM / diag
        }

    val lensType: LensType
        get() {
            val eq = equivalentFocalLengthMm ?: return LensType.UNKNOWN
            return when {
                eq < 18.0 -> LensType.ULTRA_WIDE
                eq < 40.0 -> LensType.WIDE
                eq < 100.0 -> LensType.TELEPHOTO
                else -> LensType.SUPER_TELEPHOTO
            }
        }

    /** 光学倍率の概算（35mm換算24mmを1.0とする）。 */
    val nominalZoom: Double?
        get() = equivalentFocalLengthMm?.let { it / 24.0 }

    companion object {
        const val FULL_FRAME_DIAGONAL_MM = 43.2666
    }
}

/** 解析・出力用ストリームの組み合わせ（CAM-003）。 */
@Serializable
enum class StreamCombination(val hasAnalysis: Boolean, val hasJpeg: Boolean, val hasRaw: Boolean, val maxResolution: Boolean = false) {
    PREVIEW_JPEG(false, true, false),
    PREVIEW_RAW(false, false, true),
    PREVIEW_JPEG_RAW(false, true, true),
    PREVIEW_ANALYSIS_JPEG(true, true, false),
    PREVIEW_ANALYSIS_RAW(true, false, true),
    PREVIEW_ANALYSIS_JPEG_RAW(true, true, true),
    MAX_RESOLUTION_JPEG(false, true, false, true),
    MAX_RESOLUTION_RAW(false, false, true, true),
    MAX_RESOLUTION_ANALYSIS_JPEG(true, true, false, true);

    companion object {
        fun of(analysis: Boolean, jpeg: Boolean, raw: Boolean, maxResolution: Boolean): StreamCombination? =
            entries.firstOrNull {
                it.hasAnalysis == analysis && it.hasJpeg == jpeg && it.hasRaw == raw && it.maxResolution == maxResolution
            }
    }
}

/** ストリーム構成の判定結果。APIの申告値（queried）と実測値（measured）を区別する（CAM-003, CAM-004）。 */
@Serializable
data class StreamProbeResult(
    val combination: StreamCombination,
    val lensKey: String,
    /** isSessionConfigurationSupported 等による申告値。nullは未確認。 */
    val queried: Boolean? = null,
    /** 実際にセッションを生成できたか。nullは未計測。 */
    val sessionCreated: Boolean? = null,
    /** 実際に撮影して画像を受信できたか。nullは未計測。 */
    val captureSucceeded: Boolean? = null,
    val detail: String? = null,
) {
    /** 実測で成功していれば利用可能。実測していなければ申告値に従う。 */
    val usable: Boolean
        get() = when {
            captureSucceeded != null -> captureSucceeded
            sessionCreated != null -> sessionCreated
            else -> queried == true
        }
    val measured: Boolean get() = sessionCreated != null || captureSucceeded != null
}

/** 1レンズあたりの撮影能力（CAM-002）。 */
@Serializable
data class LensCapability(
    val lens: CameraLens,
    val hardwareLevel: HardwareLevel = HardwareLevel.UNKNOWN,
    val capabilities: List<String> = emptyList(),
    val jpegSizes: List<Size2> = emptyList(),
    val rawSizes: List<Size2> = emptyList(),
    val yuvSizes: List<Size2> = emptyList(),
    val previewSizes: List<Size2> = emptyList(),
    val maxResolutionJpegSizes: List<Size2> = emptyList(),
    val maxResolutionRawSizes: List<Size2> = emptyList(),
    val jpegRSupported: Boolean = false,
    val ultraHighResolutionSensor: Boolean = false,
    val isoRange: IntRange2? = null,
    val exposureTimeRangeNs: LongRange2? = null,
    val maxFrameDurationNs: Long? = null,
    val evCompensationRange: IntRange2? = null,
    val evCompensationStep: Double? = null,
    val manualSensor: Boolean = false,
    val manualPostProcessing: Boolean = false,
    val rawSupported: Boolean = false,
    val logicalMultiCamera: Boolean = false,
    val afModes: List<Int> = emptyList(),
    val aeModes: List<Int> = emptyList(),
    val awbModes: List<Int> = emptyList(),
    val noiseReductionModes: List<Int> = emptyList(),
    val edgeModes: List<Int> = emptyList(),
    val distortionCorrectionModes: List<Int> = emptyList(),
    val oisModes: List<Int> = emptyList(),
    val flashAvailable: Boolean = false,
    val maxAfRegions: Int = 0,
    val maxAeRegions: Int = 0,
    val maxAwbRegions: Int = 0,
    val maxDigitalZoom: Float? = null,
    val zoomRatioRange: FloatRange2? = null,
    val intrinsics: CameraIntrinsics? = null,
    val lensDistortion: List<Float>? = null,
    val extensions: List<String> = emptyList(),
    val sensorOrientation: Int = 0,
    val timestampSourceRealtime: Boolean = false,
    val streams: List<StreamProbeResult> = emptyList(),
) {
    val manualFocus: Boolean get() = (lens.minFocusDistanceDiopter ?: 0f) > 0f && manualSensor
    val manualWhiteBalance: Boolean get() = manualPostProcessing
    fun supports(combination: StreamCombination): Boolean? =
        streams.firstOrNull { it.combination == combination }?.let { it.usable }
}

@Serializable
data class IntRange2(val lower: Int, val upper: Int) {
    fun clamp(v: Int) = v.coerceIn(lower, upper)
    operator fun contains(v: Int) = v in lower..upper
}

@Serializable
data class LongRange2(val lower: Long, val upper: Long) {
    fun clamp(v: Long) = v.coerceIn(lower, upper)
    operator fun contains(v: Long) = v in lower..upper
}

@Serializable
data class FloatRange2(val lower: Float, val upper: Float) {
    fun clamp(v: Float) = v.coerceIn(lower, upper)
}

@Serializable
data class DeviceInfo(
    val manufacturer: String,
    val model: String,
    val device: String,
    val androidRelease: String,
    val sdkInt: Int,
    val fingerprint: String,
    val securityPatch: String? = null,
    val appVersion: String? = null,
)

/** 端末の診断結果（CAM-004）。 */
@Serializable
data class CameraCapabilityReport(
    val schema: String = SchemaIds.DIAGNOSTICS,
    val schemaVersion: Int = SchemaIds.CURRENT_VERSION,
    val device: DeviceInfo,
    val probedAtEpochMs: Long,
    val lenses: List<LensCapability>,
    val notes: List<String> = emptyList(),
) {
    fun lens(key: String): LensCapability? = lenses.firstOrNull { it.lens.key == key }
    val backLenses: List<LensCapability> get() = lenses.filter { it.lens.facing == LensFacing.BACK }
}
