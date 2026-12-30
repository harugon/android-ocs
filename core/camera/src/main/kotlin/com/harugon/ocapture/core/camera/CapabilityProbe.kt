package com.harugon.ocapture.core.camera

import android.content.Context
import android.graphics.ImageFormat
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.params.OutputConfiguration
import android.hardware.camera2.params.SessionConfiguration
import android.hardware.camera2.params.StreamConfigurationMap
import android.os.Build
import android.util.Log
import android.view.SurfaceHolder
import com.harugon.ocapture.core.model.CameraCapabilityReport
import com.harugon.ocapture.core.model.CameraIntrinsics
import com.harugon.ocapture.core.model.CameraLens
import com.harugon.ocapture.core.model.DeviceInfo
import com.harugon.ocapture.core.model.FloatRange2
import com.harugon.ocapture.core.model.IntRange2
import com.harugon.ocapture.core.model.LensCapability
import com.harugon.ocapture.core.model.LensFacing
import com.harugon.ocapture.core.model.LongRange2
import com.harugon.ocapture.core.model.RectI
import com.harugon.ocapture.core.model.Size2
import com.harugon.ocapture.core.model.SizeF2
import com.harugon.ocapture.core.model.StreamCombination
import com.harugon.ocapture.core.model.StreamProbeResult
import java.util.concurrent.Executor

/**
 * カメラ性能診断（CAM-001〜CAM-004）。
 * カメラIDはハードコードせず、CameraManager が公開する全カメラと論理カメラ配下の物理カメラを列挙する。
 */
class CapabilityProbe(private val context: Context) {
    private val manager = context.getSystemService(CameraManager::class.java)

    fun deviceInfo(appVersion: String?): DeviceInfo = DeviceInfo(
        manufacturer = Build.MANUFACTURER,
        model = Build.MODEL,
        device = Build.DEVICE,
        androidRelease = Build.VERSION.RELEASE,
        sdkInt = Build.VERSION.SDK_INT,
        fingerprint = Build.FINGERPRINT,
        securityPatch = Build.VERSION.SECURITY_PATCH,
        appVersion = appVersion,
    )

    /** カメラ能力を取得し、ストリーム構成の申告値を確認する（カメラは開かない）。 */
    fun probe(appVersion: String?, nowMs: Long = System.currentTimeMillis()): CameraCapabilityReport {
        val notes = mutableListOf<String>()
        val lenses = mutableListOf<LensCapability>()
        val ids = runCatching { manager.cameraIdList.toList() }.getOrElse {
            notes += "cameraIdList failed: ${it.message}"
            emptyList()
        }
        for (id in ids) {
            val ch = runCatching { manager.getCameraCharacteristics(id) }.getOrNull() ?: continue
            val logical = buildCapability(id, null, ch)
            lenses += logical.copy(streams = queryStreams(logical, notes))
            val caps = ch.getOrNull(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)?.toList().orEmpty()
            if (CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_LOGICAL_MULTI_CAMERA in caps) {
                for (pid in ch.physicalCameraIds) {
                    val pch = runCatching { manager.getCameraCharacteristics(pid) }.getOrNull() ?: continue
                    val physical = buildCapability(id, pid, pch)
                    lenses += physical.copy(streams = queryStreams(physical, notes))
                }
            }
        }
        if (lenses.none { it.lens.facing == LensFacing.BACK }) notes += "no back-facing camera found"
        return CameraCapabilityReport(device = deviceInfo(appVersion), probedAtEpochMs = nowMs, lenses = lenses, notes = notes)
    }

    fun characteristics(lens: CameraLens): CameraCharacteristics =
        manager.getCameraCharacteristics(lens.physicalId ?: lens.cameraId)

    private fun buildCapability(cameraId: String, physicalId: String?, ch: CameraCharacteristics): LensCapability {
        val caps = ch.getOrNull(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)?.toList().orEmpty()
        val map: StreamConfigurationMap? = ch.getOrNull(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val maxMap: StreamConfigurationMap? = ch.getOrNull(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP_MAXIMUM_RESOLUTION)
        val facing = when (ch.getOrNull(CameraCharacteristics.LENS_FACING)) {
            CameraMetadata.LENS_FACING_BACK -> LensFacing.BACK
            CameraMetadata.LENS_FACING_FRONT -> LensFacing.FRONT
            CameraMetadata.LENS_FACING_EXTERNAL -> LensFacing.EXTERNAL
            else -> LensFacing.UNKNOWN
        }
        val active = ch.getOrNull(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE)
        val activeMax = ch.getOrNull(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE_MAXIMUM_RESOLUTION)
        val pixelArray = ch.getOrNull(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE)
        val physSize = ch.getOrNull(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)
        val focusCal = when (ch.getOrNull(CameraCharacteristics.LENS_INFO_FOCUS_DISTANCE_CALIBRATION)) {
            CameraMetadata.LENS_INFO_FOCUS_DISTANCE_CALIBRATION_CALIBRATED -> "CALIBRATED"
            CameraMetadata.LENS_INFO_FOCUS_DISTANCE_CALIBRATION_APPROXIMATE -> "APPROXIMATE"
            CameraMetadata.LENS_INFO_FOCUS_DISTANCE_CALIBRATION_UNCALIBRATED -> "UNCALIBRATED"
            else -> null
        }
        val lens = CameraLens(
            cameraId = cameraId,
            physicalId = physicalId,
            facing = facing,
            focalLengthsMm = ch.getOrNull(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.toList().orEmpty(),
            apertures = ch.getOrNull(CameraCharacteristics.LENS_INFO_AVAILABLE_APERTURES)?.toList().orEmpty(),
            sensorSizeMm = physSize?.let { SizeF2(it.width, it.height) },
            pixelArraySize = pixelArray?.let { Size2(it.width, it.height) },
            activeArray = active?.let { RectI(it.left, it.top, it.right, it.bottom) },
            maxResolutionActiveArray = activeMax?.let { RectI(it.left, it.top, it.right, it.bottom) },
            minFocusDistanceDiopter = ch.getOrNull(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE),
            hyperfocalDistanceDiopter = ch.getOrNull(CameraCharacteristics.LENS_INFO_HYPERFOCAL_DISTANCE),
            focusDistanceCalibration = focusCal,
        )
        fun sizes(m: StreamConfigurationMap?, format: Int): List<Size2> =
            runCatching { m?.getOutputSizes(format)?.map { Size2(it.width, it.height) } }.getOrNull().orEmpty()
                .sortedByDescending { it.pixels }

        val jpegSizes = sizes(map, ImageFormat.JPEG)
        val rawSizes = sizes(map, ImageFormat.RAW_SENSOR)
        val iso = ch.getOrNull(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)
        val exp = ch.getOrNull(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)
        val ev = ch.getOrNull(CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE)
        val evStep = ch.getOrNull(CameraCharacteristics.CONTROL_AE_COMPENSATION_STEP)
        val zoom = ch.getOrNull(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)
        val intrinsicsArr = ch.getOrNull(CameraCharacteristics.LENS_INTRINSIC_CALIBRATION)
        val distortion = ch.getOrNull(CameraCharacteristics.LENS_DISTORTION)?.toList()
        // LENS_INTRINSIC_CALIBRATION はプレ補正アクティブ配列座標系の値（7.1節）
        val preCorrection = ch.getOrNull(CameraCharacteristics.SENSOR_INFO_PRE_CORRECTION_ACTIVE_ARRAY_SIZE)
        val intrinsics = if (intrinsicsArr != null && intrinsicsArr.size >= 5 && intrinsicsArr[0] > 0f && preCorrection != null) {
            CameraIntrinsics(
                fx = intrinsicsArr[0].toDouble(), fy = intrinsicsArr[1].toDouble(),
                cx = intrinsicsArr[2].toDouble() - preCorrection.left, cy = intrinsicsArr[3].toDouble() - preCorrection.top,
                skew = intrinsicsArr[4].toDouble(),
                distortion = distortion?.let { d ->
                    // Camera2 [k1,k2,k3,p1,p2] → OpenCV [k1,k2,p1,p2,k3]
                    if (d.size >= 5) listOf(d[0], d[1], d[3], d[4], d[2]).map { it.toDouble() } else null
                } ?: listOf(0.0, 0.0, 0.0, 0.0, 0.0),
                imageSize = Size2(preCorrection.width(), preCorrection.height()),
            )
        } else null
        val extensions = runCatching {
            manager.getCameraExtensionCharacteristics(cameraId).supportedExtensions.map { extensionName(it) }
        }.getOrDefault(emptyList())
        val colorModes = ch.getOrNull(CameraCharacteristics.COLOR_CORRECTION_AVAILABLE_MODES)?.toList().orEmpty()
        return LensCapability(
            lens = lens,
            hardwareLevel = hardwareLevelOf(ch.getOrNull(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL)),
            capabilities = caps.map(::capabilityName) + if (CameraMetadata.COLOR_CORRECTION_MODE_CCT in colorModes) listOf("COLOR_CORRECTION_CCT") else emptyList(),
            jpegSizes = jpegSizes,
            rawSizes = rawSizes,
            yuvSizes = sizes(map, ImageFormat.YUV_420_888),
            previewSizes = runCatching { map?.getOutputSizes(SurfaceHolder::class.java)?.map { Size2(it.width, it.height) } }.getOrNull().orEmpty()
                .sortedByDescending { it.pixels },
            maxResolutionJpegSizes = sizes(maxMap, ImageFormat.JPEG),
            maxResolutionRawSizes = sizes(maxMap, ImageFormat.RAW_SENSOR),
            jpegRSupported = sizes(map, ImageFormat.JPEG_R).isNotEmpty(),
            ultraHighResolutionSensor = CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_ULTRA_HIGH_RESOLUTION_SENSOR in caps,
            isoRange = iso?.let { IntRange2(it.lower, it.upper) },
            exposureTimeRangeNs = exp?.let { LongRange2(it.lower, it.upper) },
            maxFrameDurationNs = ch.getOrNull(CameraCharacteristics.SENSOR_INFO_MAX_FRAME_DURATION),
            evCompensationRange = ev?.let { IntRange2(it.lower, it.upper) },
            evCompensationStep = evStep?.toDouble(),
            manualSensor = CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR in caps,
            manualPostProcessing = CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_POST_PROCESSING in caps,
            rawSupported = CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_RAW in caps && rawSizes.isNotEmpty(),
            logicalMultiCamera = CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_LOGICAL_MULTI_CAMERA in caps,
            afModes = ch.getOrNull(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES)?.toList().orEmpty(),
            aeModes = ch.getOrNull(CameraCharacteristics.CONTROL_AE_AVAILABLE_MODES)?.toList().orEmpty(),
            awbModes = ch.getOrNull(CameraCharacteristics.CONTROL_AWB_AVAILABLE_MODES)?.toList().orEmpty(),
            noiseReductionModes = ch.getOrNull(CameraCharacteristics.NOISE_REDUCTION_AVAILABLE_NOISE_REDUCTION_MODES)?.toList().orEmpty(),
            edgeModes = ch.getOrNull(CameraCharacteristics.EDGE_AVAILABLE_EDGE_MODES)?.toList().orEmpty(),
            distortionCorrectionModes = ch.getOrNull(CameraCharacteristics.DISTORTION_CORRECTION_AVAILABLE_MODES)?.toList().orEmpty(),
            oisModes = ch.getOrNull(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION)?.toList().orEmpty(),
            flashAvailable = ch.getOrNull(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true,
            maxAfRegions = ch.getOrNull(CameraCharacteristics.CONTROL_MAX_REGIONS_AF) ?: 0,
            maxAeRegions = ch.getOrNull(CameraCharacteristics.CONTROL_MAX_REGIONS_AE) ?: 0,
            maxAwbRegions = ch.getOrNull(CameraCharacteristics.CONTROL_MAX_REGIONS_AWB) ?: 0,
            maxDigitalZoom = ch.getOrNull(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM),
            zoomRatioRange = zoom?.let { FloatRange2(it.lower, it.upper) },
            intrinsics = intrinsics,
            lensDistortion = distortion,
            extensions = extensions,
            sensorOrientation = ch.getOrNull(CameraCharacteristics.SENSOR_ORIENTATION) ?: 0,
            timestampSourceRealtime = ch.getOrNull(CameraCharacteristics.SENSOR_INFO_TIMESTAMP_SOURCE) ==
                CameraMetadata.SENSOR_INFO_TIMESTAMP_SOURCE_REALTIME,
        )
    }

    /**
     * ストリーム構成の申告値（CameraDeviceSetup.isSessionConfigurationSupported）。
     * カメラを開かずに問い合わせられない端末では null（未確認）とする。
     */
    private fun queryStreams(cap: LensCapability, notes: MutableList<String>): List<StreamProbeResult> {
        if (cap.lens.facing != LensFacing.BACK) return emptyList()
        val cameraId = cap.lens.cameraId
        val setup = runCatching {
            if (manager.isCameraDeviceSetupSupported(cameraId)) manager.getCameraDeviceSetup(cameraId) else null
        }.getOrNull()
        return StreamCombination.entries.mapNotNull { combo ->
            val spec = SizeSelector.specFor(cap, combo) ?: return@mapNotNull StreamProbeResult(
                combo, cap.lens.key, queried = false, detail = "required stream sizes are not available",
            )
            if (setup == null) return@mapNotNull StreamProbeResult(combo, cap.lens.key, queried = null, detail = "CameraDeviceSetup unsupported")
            val outputs = deferredOutputs(spec)
            val config = SessionConfiguration(SessionConfiguration.SESSION_REGULAR, outputs, DirectExecutor, NoopStateCallback)
            runCatching {
                val builder = setup.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW)
                if (combo.maxResolution) {
                    builder.set(CaptureRequest.SENSOR_PIXEL_MODE, CameraMetadata.SENSOR_PIXEL_MODE_MAXIMUM_RESOLUTION)
                }
                config.sessionParameters = builder.build()
                StreamProbeResult(combo, cap.lens.key, queried = setup.isSessionConfigurationSupported(config))
            }.getOrElse {
                Log.w(TAG, "query failed ${cap.lens.key} $combo", it)
                notes += "query ${cap.lens.key} $combo failed: ${it.javaClass.simpleName}"
                StreamProbeResult(combo, cap.lens.key, queried = null, detail = it.message)
            }
        }
    }

    private fun extensionName(id: Int): String = when (id) {
        android.hardware.camera2.CameraExtensionCharacteristics.EXTENSION_AUTOMATIC -> "AUTOMATIC"
        android.hardware.camera2.CameraExtensionCharacteristics.EXTENSION_BOKEH -> "BOKEH"
        android.hardware.camera2.CameraExtensionCharacteristics.EXTENSION_FACE_RETOUCH -> "FACE_RETOUCH"
        android.hardware.camera2.CameraExtensionCharacteristics.EXTENSION_HDR -> "HDR"
        android.hardware.camera2.CameraExtensionCharacteristics.EXTENSION_NIGHT -> "NIGHT"
        else -> "EXTENSION_$id"
    }

    companion object {
        private const val TAG = "CapabilityProbe"

        /** サーフェスなしで構成を問い合わせるための OutputConfiguration。 */
        fun deferredOutputs(spec: SessionSpec): List<OutputConfiguration> = buildList {
            val pid = spec.lens.lens.physicalId
            val maxRes = spec.sensorPixelMode == com.harugon.ocapture.core.model.SensorPixelMode.MAXIMUM_RESOLUTION
            add(OutputConfiguration(android.util.Size(spec.previewSize.width, spec.previewSize.height), SurfaceHolder::class.java))
            spec.analysisSize?.let { add(OutputConfiguration(ImageFormat.YUV_420_888, android.util.Size(it.width, it.height))) }
            spec.jpegSize?.let {
                add(OutputConfiguration(ImageFormat.JPEG, android.util.Size(it.width, it.height)).apply {
                    if (maxRes) addSensorPixelModeUsed(CameraMetadata.SENSOR_PIXEL_MODE_MAXIMUM_RESOLUTION)
                })
            }
            spec.rawSize?.let {
                add(OutputConfiguration(ImageFormat.RAW_SENSOR, android.util.Size(it.width, it.height)).apply {
                    if (maxRes) addSensorPixelModeUsed(CameraMetadata.SENSOR_PIXEL_MODE_MAXIMUM_RESOLUTION)
                })
            }
            if (pid != null) forEach { it.setPhysicalCameraId(pid) }
        }
    }
}

internal object NoopStateCallback : android.hardware.camera2.CameraCaptureSession.StateCallback() {
    override fun onConfigured(session: android.hardware.camera2.CameraCaptureSession) = Unit
    override fun onConfigureFailed(session: android.hardware.camera2.CameraCaptureSession) = Unit
}

internal object DirectExecutor : Executor {
    override fun execute(command: Runnable) = command.run()
}
