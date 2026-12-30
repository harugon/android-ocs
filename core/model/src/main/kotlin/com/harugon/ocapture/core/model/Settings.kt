package com.harugon.ocapture.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class WhiteBalanceMode { AUTO, LOCKED, MANUAL_GAINS, COLOR_TEMPERATURE }

@Serializable
enum class FocusMode {
    /** 連続AF。 */
    CONTINUOUS_AF,
    /** タッチ/トリガー後にAFを固定。 */
    AF_LOCK,
    /** マニュアルフォーカス（ジオプター指定）。 */
    MANUAL,
}

@Serializable
enum class FlashMode { OFF, SINGLE, TORCH }

/** Camera2の処理モード値（NOISE_REDUCTION_MODE_* 等の公開定数値）をそのまま保持する。 */
object ProcessingModes {
    const val OFF = 0
    const val FAST = 1
    const val HIGH_QUALITY = 2
    const val MINIMAL = 3
    const val ZERO_SHUTTER_LAG = 4

    fun label(mode: Int): String = when (mode) {
        OFF -> "OFF"
        FAST -> "FAST"
        HIGH_QUALITY -> "HIGH_QUALITY"
        MINIMAL -> "MINIMAL"
        ZERO_SHUTTER_LAG -> "ZSL"
        else -> "MODE_$mode"
    }
}

/** RGGBチャンネルのWBゲイン。 */
@Serializable
data class WbGains(val r: Float, val gEven: Float, val gOdd: Float, val b: Float)

/** 3x3色変換行列（行優先）。 */
@Serializable
data class ColorTransform(val values: List<Double>) {
    init {
        require(values.size == 9) { "ColorTransform requires 9 values" }
    }
}

@Serializable
data class NormalizedPoint(val x: Float, val y: Float) {
    fun clamped() = NormalizedPoint(x.coerceIn(0f, 1f), y.coerceIn(0f, 1f))
}

@Serializable
data class NormalizedRect(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
    val centerX: Float get() = (left + right) / 2f
    val centerY: Float get() = (top + bottom) / 2f
    val isEmpty: Boolean get() = width <= 0f || height <= 0f
    fun contains(p: NormalizedPoint) = p.x in left..right && p.y in top..bottom

    fun normalized(): NormalizedRect = NormalizedRect(
        minOf(left, right).coerceIn(0f, 1f),
        minOf(top, bottom).coerceIn(0f, 1f),
        maxOf(left, right).coerceIn(0f, 1f),
        maxOf(top, bottom).coerceIn(0f, 1f),
    )

    companion object {
        val FULL = NormalizedRect(0f, 0f, 1f, 1f)
        fun around(center: NormalizedPoint, size: Float) = NormalizedRect(
            center.x - size / 2f, center.y - size / 2f, center.x + size / 2f, center.y + size / 2f,
        ).normalized()
    }
}

/**
 * 撮影設定（仕様書4.4節）。nullは「自動」を意味する。
 * 実際の撮影値は [CaptureMetadata] に CaptureResult から記録する。
 */
@Serializable
data class CameraSettings(
    val iso: Int? = null,
    val exposureTimeNs: Long? = null,
    val evCompensation: Int = 0,
    val aeLock: Boolean = false,
    val whiteBalanceMode: WhiteBalanceMode = WhiteBalanceMode.AUTO,
    val wbGains: WbGains? = null,
    val colorTransform: ColorTransform? = null,
    val colorTemperatureK: Int? = null,
    val focusMode: FocusMode = FocusMode.CONTINUOUS_AF,
    val focusDistanceDiopter: Float? = null,
    val meteringPoint: NormalizedPoint? = null,
    val focusPoint: NormalizedPoint? = null,
    val noiseReductionMode: Int? = null,
    val edgeMode: Int? = null,
    val distortionCorrectionMode: Int? = null,
    val oisEnabled: Boolean? = null,
    val flashMode: FlashMode = FlashMode.OFF,
    val jpegQuality: Int = 95,
    val zoomRatio: Float = 1.0f,
    val digitalZoomEnabled: Boolean = false,
) {
    val manualExposure: Boolean get() = iso != null && exposureTimeNs != null
    val effectiveZoomRatio: Float get() = if (digitalZoomEnabled) zoomRatio else 1.0f

    fun validated(): CameraSettings = copy(
        jpegQuality = jpegQuality.coerceIn(1, 100),
        zoomRatio = if (digitalZoomEnabled) zoomRatio.coerceAtLeast(1f) else 1f,
    )
}

/** 撮影条件（レンズ・形式・解像度・モード・設定値）を1つにまとめたもの。 */
@Serializable
data class CaptureConfig(
    val lensKey: String? = null,
    val mode: CaptureMode = CaptureMode.STANDARD,
    val format: CaptureFormat = CaptureFormat.JPEG,
    val resolution: Size2? = null,
    val sensorPixelMode: SensorPixelMode = SensorPixelMode.DEFAULT,
    val settings: CameraSettings = CameraSettings(),
) {
    /** Precisionモードでは露出・WB・レンズを固定する（仕様書4.5節）。 */
    val requiresLockedConditions: Boolean get() = mode == CaptureMode.PRECISION
}
