package com.harugon.ocapture.core.camera

import android.graphics.Rect
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.TotalCaptureResult
import android.hardware.camera2.params.ColorSpaceTransform
import android.hardware.camera2.params.MeteringRectangle
import android.hardware.camera2.params.RggbChannelVector
import android.util.Rational
import com.harugon.ocapture.core.model.CameraSettings
import com.harugon.ocapture.core.model.ColorTransform
import com.harugon.ocapture.core.model.FlashMode
import com.harugon.ocapture.core.model.FocusMode
import com.harugon.ocapture.core.model.LensCapability
import com.harugon.ocapture.core.model.RectI
import com.harugon.ocapture.core.model.WbGains
import com.harugon.ocapture.core.model.WhiteBalanceMode

/** AF/AE の測距・測光領域（センサー座標）。 */
data class MeteringRegions(val focus: RectI? = null, val metering: RectI? = null)

/**
 * [CameraSettings] を CaptureRequest に反映する。
 * 端末が対応しない設定は適用せず、[unsupported] に記録する（無断で別の設定に置き換えない）。
 */
internal class RequestSettings(
    private val cap: LensCapability,
    private val physicalId: String?,
) {
    val unsupported = mutableSetOf<String>()

    private fun <T : Any> CaptureRequest.Builder.put(key: CaptureRequest.Key<T>, value: T) {
        set(key, value)
        if (physicalId != null) runCatching { setPhysicalCameraKey(key, value, physicalId) }
    }

    fun apply(
        b: CaptureRequest.Builder,
        s: CameraSettings,
        regions: MeteringRegions,
        live: LiveCaptureInfo?,
        maxResolution: Boolean,
    ) {
        unsupported.clear()
        b.put(CaptureRequest.CONTROL_MODE, CameraMetadata.CONTROL_MODE_AUTO)

        // --- 露出 ---
        val manualRequested = s.iso != null || s.exposureTimeNs != null
        if (manualRequested && cap.manualSensor) {
            // ISOのみ／シャッターのみ固定の場合、もう一方は現在の実測値で固定する
            val iso = s.iso ?: live?.iso ?: cap.isoRange?.lower ?: 100
            val exp = s.exposureTimeNs ?: live?.exposureTimeNs ?: 10_000_000L
            val isoC = cap.isoRange?.clamp(iso) ?: iso
            val expC = cap.exposureTimeRangeNs?.clamp(exp) ?: exp
            if (isoC != iso || expC != exp) unsupported += "exposure_out_of_range"
            b.put(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_OFF)
            b.put(CaptureRequest.SENSOR_SENSITIVITY, isoC)
            b.put(CaptureRequest.SENSOR_EXPOSURE_TIME, expC)
            b.put(CaptureRequest.SENSOR_FRAME_DURATION, maxOf(expC, 33_333_333L))
        } else {
            if (manualRequested) unsupported += "manual_sensor"
            val aeMode = when {
                s.flashMode == FlashMode.SINGLE && cap.flashAvailable -> CameraMetadata.CONTROL_AE_MODE_ON_ALWAYS_FLASH
                else -> CameraMetadata.CONTROL_AE_MODE_ON
            }
            b.put(CaptureRequest.CONTROL_AE_MODE, aeMode)
            val ev = cap.evCompensationRange?.clamp(s.evCompensation) ?: 0
            b.put(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, ev)
            b.put(CaptureRequest.CONTROL_AE_LOCK, s.aeLock)
            if (!maxResolution && cap.maxAeRegions > 0) {
                regions.metering?.let { b.put(CaptureRequest.CONTROL_AE_REGIONS, arrayOf(it.toMetering())) }
            }
        }

        // --- ホワイトバランス ---
        when (s.whiteBalanceMode) {
            WhiteBalanceMode.AUTO -> {
                b.put(CaptureRequest.CONTROL_AWB_MODE, CameraMetadata.CONTROL_AWB_MODE_AUTO)
                b.put(CaptureRequest.CONTROL_AWB_LOCK, false)
            }
            WhiteBalanceMode.LOCKED -> {
                b.put(CaptureRequest.CONTROL_AWB_MODE, CameraMetadata.CONTROL_AWB_MODE_AUTO)
                b.put(CaptureRequest.CONTROL_AWB_LOCK, true)
            }
            WhiteBalanceMode.MANUAL_GAINS -> {
                val gains = s.wbGains ?: live?.wbGains
                val ccm = s.colorTransform ?: live?.colorTransform
                if (cap.manualPostProcessing && gains != null && ccm != null) {
                    b.put(CaptureRequest.CONTROL_AWB_MODE, CameraMetadata.CONTROL_AWB_MODE_OFF)
                    b.put(CaptureRequest.COLOR_CORRECTION_MODE, CameraMetadata.COLOR_CORRECTION_MODE_TRANSFORM_MATRIX)
                    b.put(CaptureRequest.COLOR_CORRECTION_GAINS, RggbChannelVector(gains.r, gains.gEven, gains.gOdd, gains.b))
                    b.put(CaptureRequest.COLOR_CORRECTION_TRANSFORM, ccm.toCamera2())
                } else {
                    unsupported += "manual_white_balance"
                    b.put(CaptureRequest.CONTROL_AWB_MODE, CameraMetadata.CONTROL_AWB_MODE_AUTO)
                    b.put(CaptureRequest.CONTROL_AWB_LOCK, true)
                }
            }
            WhiteBalanceMode.COLOR_TEMPERATURE -> {
                val k = s.colorTemperatureK
                if (k != null && "COLOR_CORRECTION_CCT" in cap.capabilities) {
                    b.put(CaptureRequest.CONTROL_AWB_MODE, CameraMetadata.CONTROL_AWB_MODE_OFF)
                    b.put(CaptureRequest.COLOR_CORRECTION_MODE, CameraMetadata.COLOR_CORRECTION_MODE_CCT)
                    b.put(CaptureRequest.COLOR_CORRECTION_COLOR_TEMPERATURE, k)
                    b.put(CaptureRequest.COLOR_CORRECTION_COLOR_TINT, 0)
                } else {
                    unsupported += "color_temperature"
                    b.put(CaptureRequest.CONTROL_AWB_MODE, CameraMetadata.CONTROL_AWB_MODE_AUTO)
                    b.put(CaptureRequest.CONTROL_AWB_LOCK, true)
                }
            }
        }

        // --- フォーカス ---
        when (s.focusMode) {
            FocusMode.CONTINUOUS_AF -> {
                val mode = if (CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE in cap.afModes) CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE
                else cap.afModes.firstOrNull() ?: CameraMetadata.CONTROL_AF_MODE_OFF
                b.put(CaptureRequest.CONTROL_AF_MODE, mode)
            }
            FocusMode.AF_LOCK -> {
                val mode = if (CameraMetadata.CONTROL_AF_MODE_AUTO in cap.afModes) CameraMetadata.CONTROL_AF_MODE_AUTO else CameraMetadata.CONTROL_AF_MODE_OFF
                b.put(CaptureRequest.CONTROL_AF_MODE, mode)
            }
            FocusMode.MANUAL -> {
                val minFocus = cap.lens.minFocusDistanceDiopter ?: 0f
                if (minFocus > 0f) {
                    b.put(CaptureRequest.CONTROL_AF_MODE, CameraMetadata.CONTROL_AF_MODE_OFF)
                    b.put(CaptureRequest.LENS_FOCUS_DISTANCE, (s.focusDistanceDiopter ?: live?.focusDistanceDiopter ?: 0f).coerceIn(0f, minFocus))
                } else {
                    unsupported += "manual_focus"
                }
            }
        }
        if (!maxResolution && cap.maxAfRegions > 0) {
            regions.focus?.let { b.put(CaptureRequest.CONTROL_AF_REGIONS, arrayOf(it.toMetering())) }
        }

        // --- 処理モード ---
        s.noiseReductionMode?.let { if (it in cap.noiseReductionModes) b.put(CaptureRequest.NOISE_REDUCTION_MODE, it) else unsupported += "noise_reduction" }
        s.edgeMode?.let { if (it in cap.edgeModes) b.put(CaptureRequest.EDGE_MODE, it) else unsupported += "edge" }
        s.distortionCorrectionMode?.let {
            if (it in cap.distortionCorrectionModes) b.put(CaptureRequest.DISTORTION_CORRECTION_MODE, it) else unsupported += "distortion_correction"
        }
        s.oisEnabled?.let { on ->
            val mode = if (on) CameraMetadata.LENS_OPTICAL_STABILIZATION_MODE_ON else CameraMetadata.LENS_OPTICAL_STABILIZATION_MODE_OFF
            if (mode in cap.oisModes) b.put(CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE, mode) else unsupported += "ois"
        }

        // --- フラッシュ ---
        if (cap.flashAvailable) {
            b.put(CaptureRequest.FLASH_MODE, if (s.flashMode == FlashMode.TORCH) CameraMetadata.FLASH_MODE_TORCH else CameraMetadata.FLASH_MODE_OFF)
        } else if (s.flashMode != FlashMode.OFF) unsupported += "flash"

        // --- ズーム（デジタルズームは初期状態で無効：CAM-012） ---
        if (cap.zoomRatioRange != null) {
            b.put(CaptureRequest.CONTROL_ZOOM_RATIO, cap.zoomRatioRange!!.clamp(s.effectiveZoomRatio))
        }
    }

    companion object {
        fun RectI.toMetering() = MeteringRectangle(Rect(left, top, right, bottom), MeteringRectangle.METERING_WEIGHT_MAX - 1)

        fun summarize(r: CaptureResult, physicalId: String?): CaptureResultSummary {
            val src: CaptureResult = if (physicalId != null && r is TotalCaptureResult) {
                r.physicalCameraTotalResults[physicalId] ?: r
            } else r
            return CaptureResultSummary(
                sensorTimestampNs = src.get(CaptureResult.SENSOR_TIMESTAMP) ?: 0L,
                iso = src.get(CaptureResult.SENSOR_SENSITIVITY),
                exposureTimeNs = src.get(CaptureResult.SENSOR_EXPOSURE_TIME),
                frameDurationNs = src.get(CaptureResult.SENSOR_FRAME_DURATION),
                focalLengthMm = src.get(CaptureResult.LENS_FOCAL_LENGTH),
                aperture = src.get(CaptureResult.LENS_APERTURE),
                focusDistanceDiopter = src.get(CaptureResult.LENS_FOCUS_DISTANCE),
                afMode = r.get(CaptureResult.CONTROL_AF_MODE),
                afState = r.get(CaptureResult.CONTROL_AF_STATE),
                aeMode = r.get(CaptureResult.CONTROL_AE_MODE),
                aeState = r.get(CaptureResult.CONTROL_AE_STATE),
                awbMode = r.get(CaptureResult.CONTROL_AWB_MODE),
                awbState = r.get(CaptureResult.CONTROL_AWB_STATE),
                wbGains = src.get(CaptureResult.COLOR_CORRECTION_GAINS)?.toModel(),
                colorTransform = src.get(CaptureResult.COLOR_CORRECTION_TRANSFORM)?.toModel(),
                noiseReductionMode = src.get(CaptureResult.NOISE_REDUCTION_MODE),
                edgeMode = src.get(CaptureResult.EDGE_MODE),
                distortionCorrectionMode = src.get(CaptureResult.DISTORTION_CORRECTION_MODE),
                oisMode = src.get(CaptureResult.LENS_OPTICAL_STABILIZATION_MODE),
                zoomRatio = r.get(CaptureResult.CONTROL_ZOOM_RATIO),
                cropRegion = src.get(CaptureResult.SCALER_CROP_REGION)?.let { RectI(it.left, it.top, it.right, it.bottom) },
                sensorPixelMode = src.get(CaptureResult.SENSOR_PIXEL_MODE),
                activePhysicalId = r.get(CaptureResult.LOGICAL_MULTI_CAMERA_ACTIVE_PHYSICAL_ID),
                jpegOrientation = r.get(CaptureResult.JPEG_ORIENTATION),
                jpegQuality = r.get(CaptureResult.JPEG_QUALITY)?.toInt(),
                flashState = r.get(CaptureResult.FLASH_STATE),
            )
        }

        fun live(r: TotalCaptureResult, physicalId: String?): LiveCaptureInfo {
            val s = summarize(r, physicalId)
            val src: CaptureResult = physicalId?.let { r.physicalCameraTotalResults[it] } ?: r
            return LiveCaptureInfo(
                iso = s.iso, exposureTimeNs = s.exposureTimeNs, frameDurationNs = s.frameDurationNs,
                focusDistanceDiopter = s.focusDistanceDiopter, focalLengthMm = s.focalLengthMm, aperture = s.aperture,
                afState = s.afState, aeState = s.aeState, awbState = s.awbState, wbGains = s.wbGains,
                colorTransform = s.colorTransform, activePhysicalId = s.activePhysicalId, zoomRatio = s.zoomRatio,
                cropRegion = s.cropRegion, oisMode = s.oisMode, lensState = src.get(CaptureResult.LENS_STATE),
                timestampNs = s.sensorTimestampNs,
            )
        }

        fun RggbChannelVector.toModel() = WbGains(red, greenEven, greenOdd, blue)

        fun ColorSpaceTransform.toModel(): ColorTransform {
            val values = (0 until 9).map { i -> getElement(i % 3, i / 3).toDouble() }
            return ColorTransform(values)
        }

        fun ColorTransform.toCamera2(): ColorSpaceTransform =
            ColorSpaceTransform(values.map { Rational((it * 10_000).toInt(), 10_000) }.toTypedArray())
    }
}
