package com.harugon.ocapture.core.camera

import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.DngCreator
import android.media.Image
import com.harugon.ocapture.core.model.CaptureFormat
import com.harugon.ocapture.core.model.ColorTransform
import com.harugon.ocapture.core.model.HardwareLevel
import com.harugon.ocapture.core.model.LensCapability
import com.harugon.ocapture.core.model.RectI
import com.harugon.ocapture.core.model.SensorPixelMode
import com.harugon.ocapture.core.model.Size2
import com.harugon.ocapture.core.model.WbGains
import java.io.Closeable
import java.io.OutputStream

/** 1回のセッション構成。 */
data class SessionSpec(
    val lens: LensCapability,
    val format: CaptureFormat,
    /** JPEG出力サイズ（JPEGを含む場合）。 */
    val jpegSize: Size2?,
    /** RAW出力サイズ（RAWを含む場合）。 */
    val rawSize: Size2?,
    val sensorPixelMode: SensorPixelMode,
    val previewSize: Size2,
    val analysisSize: Size2?,
) {
    val analysisRequested: Boolean get() = analysisSize != null
}

/** セッション構成ができない場合の理由。設定を勝手に緩和せず、UIで変更候補を提示する（16.3節）。 */
class SessionUnsupportedException(
    message: String,
    val spec: SessionSpec?,
    val suggestions: List<String> = emptyList(),
) : Exception(message)

sealed interface EngineState {
    data object Closed : EngineState
    data object Opening : EngineState
    data class Ready(
        val spec: SessionSpec,
        /** 端末の制約で解析を一時停止している（最大解像度モード等）。 */
        val analysisPaused: Boolean,
    ) : EngineState
    data class Capturing(val spec: SessionSpec) : EngineState
    data class Error(val code: ErrorCode, val message: String, val recoverable: Boolean) : EngineState
}

enum class ErrorCode { PERMISSION, IN_USE, MAX_CAMERAS_IN_USE, DISABLED, DEVICE, SERVICE, DISCONNECTED, SESSION_UNSUPPORTED, CONFIGURE_FAILED, UNKNOWN }

/** プレビューから得たライブの実測値。 */
data class LiveCaptureInfo(
    val iso: Int?,
    val exposureTimeNs: Long?,
    val frameDurationNs: Long?,
    val focusDistanceDiopter: Float?,
    val focalLengthMm: Float?,
    val aperture: Float?,
    val afState: Int?,
    val aeState: Int?,
    val awbState: Int?,
    val wbGains: WbGains?,
    val colorTransform: ColorTransform?,
    val activePhysicalId: String?,
    val zoomRatio: Float?,
    val cropRegion: RectI?,
    val oisMode: Int?,
    val lensState: Int?,
    val timestampNs: Long,
) {
    val afLocked: Boolean
        get() = afState == CaptureResult.CONTROL_AF_STATE_FOCUSED_LOCKED
    val afSettled: Boolean
        get() = afState == null || afState == CaptureResult.CONTROL_AF_STATE_INACTIVE ||
            afState == CaptureResult.CONTROL_AF_STATE_FOCUSED_LOCKED ||
            afState == CaptureResult.CONTROL_AF_STATE_PASSIVE_FOCUSED
    val aeSettled: Boolean
        get() = aeState == null || aeState == CaptureResult.CONTROL_AE_STATE_CONVERGED ||
            aeState == CaptureResult.CONTROL_AE_STATE_LOCKED || aeState == CaptureResult.CONTROL_AE_STATE_INACTIVE ||
            aeState == CaptureResult.CONTROL_AE_STATE_FLASH_REQUIRED
    val lensMoving: Boolean get() = lensState == CaptureResult.LENS_STATE_MOVING
}

/**
 * 解析用フレーム（Y・U・V平面のコピー）。解析画像を撮影原本として保存しない（5.2節）。
 * バッファはエンジンが再利用するため、[FrameAnalyzer.analyze] の外へ持ち出さない。
 */
class LumaFrame(
    val width: Int,
    val height: Int,
    /** 行間のないY平面（width*height）。 */
    val y: ByteArray,
    /** 1/2解像度のU・V（(width/2)*(height/2)）。 */
    val u: ByteArray,
    val v: ByteArray,
    val timestampNs: Long,
    val sequence: Long,
) {
    val size: Size2 get() = Size2(width, height)
}

fun interface FrameAnalyzer {
    fun analyze(frame: LumaFrame)
}

/** RAW画像。DNGへ書き出したら必ず close する。 */
class RawPayload internal constructor(
    private val image: Image,
    private val creator: DngCreator,
    val size: Size2,
) : Closeable {
    private var closed = false

    @Synchronized
    fun writeDng(out: OutputStream) {
        check(!closed) { "RawPayload already closed" }
        creator.writeImage(out, image)
    }

    @Synchronized
    override fun close() {
        if (closed) return
        closed = true
        runCatching { image.close() }
        runCatching { creator.close() }
    }
}

/** 静止画撮影の結果。RAW と CaptureResult は同一フレームに対応付ける（4.6節）。 */
class StillCaptureResult(
    val jpeg: ByteArray?,
    val jpegSize: Size2?,
    val raw: RawPayload?,
    val result: CaptureResultSummary,
) : Closeable {
    override fun close() {
        raw?.close()
    }
}

/** CaptureResultから取り出した実測値。 */
data class CaptureResultSummary(
    val sensorTimestampNs: Long,
    val iso: Int?,
    val exposureTimeNs: Long?,
    val frameDurationNs: Long?,
    val focalLengthMm: Float?,
    val aperture: Float?,
    val focusDistanceDiopter: Float?,
    val afMode: Int?,
    val afState: Int?,
    val aeMode: Int?,
    val aeState: Int?,
    val awbMode: Int?,
    val awbState: Int?,
    val wbGains: WbGains?,
    val colorTransform: ColorTransform?,
    val noiseReductionMode: Int?,
    val edgeMode: Int?,
    val distortionCorrectionMode: Int?,
    val oisMode: Int?,
    val zoomRatio: Float?,
    val cropRegion: RectI?,
    val sensorPixelMode: Int?,
    val activePhysicalId: String?,
    val jpegOrientation: Int?,
    val jpegQuality: Int?,
    val flashState: Int?,
)

internal fun hardwareLevelOf(value: Int?): HardwareLevel = when (value) {
    CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_LEGACY -> HardwareLevel.LEGACY
    CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED -> HardwareLevel.LIMITED
    CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_FULL -> HardwareLevel.FULL
    CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_3 -> HardwareLevel.LEVEL_3
    CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_EXTERNAL -> HardwareLevel.EXTERNAL
    else -> HardwareLevel.UNKNOWN
}

internal fun capabilityName(value: Int): String = when (value) {
    CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_BACKWARD_COMPATIBLE -> "BACKWARD_COMPATIBLE"
    CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR -> "MANUAL_SENSOR"
    CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_POST_PROCESSING -> "MANUAL_POST_PROCESSING"
    CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_RAW -> "RAW"
    CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_PRIVATE_REPROCESSING -> "PRIVATE_REPROCESSING"
    CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_READ_SENSOR_SETTINGS -> "READ_SENSOR_SETTINGS"
    CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_BURST_CAPTURE -> "BURST_CAPTURE"
    CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_YUV_REPROCESSING -> "YUV_REPROCESSING"
    CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_DEPTH_OUTPUT -> "DEPTH_OUTPUT"
    CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_CONSTRAINED_HIGH_SPEED_VIDEO -> "CONSTRAINED_HIGH_SPEED_VIDEO"
    CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_MOTION_TRACKING -> "MOTION_TRACKING"
    CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_LOGICAL_MULTI_CAMERA -> "LOGICAL_MULTI_CAMERA"
    CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_MONOCHROME -> "MONOCHROME"
    CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_SECURE_IMAGE_DATA -> "SECURE_IMAGE_DATA"
    CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_SYSTEM_CAMERA -> "SYSTEM_CAMERA"
    CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_OFFLINE_PROCESSING -> "OFFLINE_PROCESSING"
    CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_ULTRA_HIGH_RESOLUTION_SENSOR -> "ULTRA_HIGH_RESOLUTION_SENSOR"
    CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_REMOSAIC_REPROCESSING -> "REMOSAIC_REPROCESSING"
    CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_DYNAMIC_RANGE_TEN_BIT -> "DYNAMIC_RANGE_TEN_BIT"
    CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_STREAM_USE_CASE -> "STREAM_USE_CASE"
    CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_COLOR_SPACE_PROFILES -> "COLOR_SPACE_PROFILES"
    else -> "CAPABILITY_$value"
}

internal fun <T> CameraCharacteristics.getOrNull(key: CameraCharacteristics.Key<T>): T? = runCatching { get(key) }.getOrNull()
