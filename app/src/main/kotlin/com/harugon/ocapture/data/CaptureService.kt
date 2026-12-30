package com.harugon.ocapture.data

import android.graphics.BitmapFactory
import android.hardware.camera2.CameraMetadata
import com.harugon.ocapture.core.camera.CapabilityProbe
import com.harugon.ocapture.core.camera.CaptureResultSummary
import com.harugon.ocapture.core.camera.SessionSpec
import com.harugon.ocapture.core.camera.StillCaptureResult
import com.harugon.ocapture.core.database.OCaptureRepository
import com.harugon.ocapture.core.model.AlignmentReport
import com.harugon.ocapture.core.model.CameraSettings
import com.harugon.ocapture.core.model.CaptureIds
import com.harugon.ocapture.core.model.CaptureMetadata
import com.harugon.ocapture.core.model.CaptureMode
import com.harugon.ocapture.core.model.CapturePreset
import com.harugon.ocapture.core.model.CaptureRecord
import com.harugon.ocapture.core.model.CompositeOperation
import com.harugon.ocapture.core.model.FileRecord
import com.harugon.ocapture.core.model.FileRole
import com.harugon.ocapture.core.model.FocusMode
import com.harugon.ocapture.core.model.Observed
import com.harugon.ocapture.core.model.ProcessingStep
import com.harugon.ocapture.core.model.QualityEvaluator
import com.harugon.ocapture.core.model.QualityReport
import com.harugon.ocapture.core.model.QualityThresholds
import com.harugon.ocapture.core.model.SensorPixelMode
import com.harugon.ocapture.core.model.TaskStatus
import com.harugon.ocapture.core.model.Vec3
import com.harugon.ocapture.core.model.WhiteBalanceMode
import com.harugon.ocapture.core.storage.CaptureStorage
import com.harugon.ocapture.core.vision.ImageAnalysis
import com.harugon.ocapture.core.vision.OpenCv
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.TimeZone

/** 撮影時の文脈（メタデータに記録する）。 */
data class CaptureContext(
    val spec: SessionSpec,
    val settings: CameraSettings,
    val preset: CapturePreset?,
    val alignment: AlignmentReport?,
    val preQuality: QualityReport?,
    val referenceImageId: String?,
    val calibrationProfileId: String?,
    val projectId: String?,
    val sessionId: String?,
    val taskId: String?,
    val cut: String?,
    val attitude: Vec3?,
    val angularSpeed: Double?,
    val warnings: List<String>,
    val referenceSharpness: Double?,
)

/**
 * 撮影結果の保存とメタデータ記録（仕様書13.2節）。
 * 要求値（requested）と CaptureResult の実測値（actual）を分けて記録する。
 */
class CaptureService(
    private val storage: CaptureStorage,
    private val repository: OCaptureRepository,
    private val probe: CapabilityProbe,
    private val appVersion: String,
) {
    private val sequencer = CaptureIds.Sequencer()

    fun newCaptureId(now: Long = System.currentTimeMillis()) = sequencer.next(now)

    /** 必要な空き容量の見積もり（JPEG約0.6byte/px、DNG約2byte/px）。 */
    fun estimateBytes(spec: SessionSpec): Long =
        (spec.jpegSize?.pixels ?: 0L) * 6 / 10 + (spec.rawSize?.pixels ?: 0L) * 2

    suspend fun save(result: StillCaptureResult, ctx: CaptureContext, now: Long = System.currentTimeMillis(), captureId: String = newCaptureId(now)): CaptureRecord =
        withContext(Dispatchers.IO) {
            val tx = storage.begin(captureId)
            try {
                result.jpeg?.let { bytes ->
                    tx.writeImage(FileRole.ORIGINAL_JPEG, "jpg", "image/jpeg", result.jpegSize?.width, result.jpegSize?.height) { it.write(bytes) }
                }
                result.raw?.let { raw ->
                    tx.writeImage(FileRole.ORIGINAL_RAW, "dng", CaptureStorage.MIME_DNG, raw.size.width, raw.size.height) { raw.writeDng(it) }
                }
                tx.commit()
            } catch (e: Exception) {
                tx.rollback()
                throw e
            } finally {
                result.close()
            }
            val postQuality = result.jpeg?.let { postCaptureQuality(it, ctx) }
            val meta = buildMetadata(captureId, now, result.result, ctx, tx.files.toList(), postQuality ?: ctx.preQuality)
            storage.saveMetadata(meta)
            val record = CaptureRecord(captureId, now, ctx.sessionId, ctx.taskId, ctx.preset?.id, metadata = meta)
            repository.saveCapture(record)
            ctx.taskId?.let { repository.setTaskStatus(it, TaskStatus.CAPTURED) }
            record
        }

    /** 撮影後の品質判定（9.1節）。原本を縮小デコードして統計を取る。 */
    private fun postCaptureQuality(jpeg: ByteArray, ctx: CaptureContext): QualityReport? = runCatching {
        if (!OpenCv.ensureInitialized()) return null
        val opts = BitmapFactory.Options().apply { inSampleSize = sampleFor(jpeg, 1280) }
        val bmp = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size, opts) ?: return null
        val gray = OpenCv.grayOf(bmp)
        bmp.recycle()
        val stats = ImageAnalysis.stats(gray)
        gray.release()
        QualityEvaluator.evaluate(
            stats, ctx.preset?.quality ?: QualityThresholds(), ctx.referenceSharpness,
            ctx.angularSpeed, ctx.settings.exposureTimeNs, null,
            // レンズを決めていない撮り方では「不明」。不一致にすると、どの写真にも警告が付いてしまう
            when (ctx.alignment?.match?.item(com.harugon.ocapture.core.model.MatchItemKind.LENS)?.state) {
                com.harugon.ocapture.core.model.MatchState.MATCHED -> true
                com.harugon.ocapture.core.model.MatchState.ADJUSTMENT_REQUIRED -> false
                else -> null
            },
            System.currentTimeMillis(),
        )
    }.getOrNull()

    private fun sampleFor(jpeg: ByteArray, target: Int): Int {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size, o)
        var s = 1
        while (maxOf(o.outWidth, o.outHeight) / (s * 2) >= target) s *= 2
        return s
    }

    private fun buildMetadata(
        id: String, now: Long, r: CaptureResultSummary, ctx: CaptureContext, files: List<FileRecord>, quality: QualityReport?,
    ): CaptureMetadata {
        val s = ctx.settings
        val lens = ctx.spec.lens.lens
        return CaptureMetadata(
            captureId = id,
            capturedAtEpochMs = now,
            timeZone = TimeZone.getDefault().id,
            appVersion = appVersion,
            device = probe.deviceInfo(appVersion),
            cameraId = lens.cameraId,
            physicalCameraId = Observed(lens.physicalId, r.activePhysicalId ?: lens.physicalId),
            mode = ctx.preset?.capture?.mode ?: CaptureMode.STANDARD,
            format = ctx.spec.format,
            resolution = ctx.spec.jpegSize ?: ctx.spec.rawSize,
            sensorPixelMode = Observed(ctx.spec.sensorPixelMode, when (r.sensorPixelMode) {
                CameraMetadata.SENSOR_PIXEL_MODE_MAXIMUM_RESOLUTION -> SensorPixelMode.MAXIMUM_RESOLUTION
                CameraMetadata.SENSOR_PIXEL_MODE_DEFAULT -> SensorPixelMode.DEFAULT
                else -> null
            }),
            focalLengthMm = Observed(lens.focalLengthsMm.firstOrNull(), r.focalLengthMm),
            aperture = Observed(lens.apertures.firstOrNull(), r.aperture),
            iso = Observed(s.iso, r.iso),
            exposureTimeNs = Observed(s.exposureTimeNs, r.exposureTimeNs),
            frameDurationNs = r.frameDurationNs,
            evCompensation = s.evCompensation,
            whiteBalanceMode = Observed(s.whiteBalanceMode, when (r.awbMode) {
                CameraMetadata.CONTROL_AWB_MODE_OFF -> if (s.whiteBalanceMode == WhiteBalanceMode.COLOR_TEMPERATURE) WhiteBalanceMode.COLOR_TEMPERATURE else WhiteBalanceMode.MANUAL_GAINS
                null -> null
                else -> if (r.awbState == CameraMetadata.CONTROL_AWB_STATE_LOCKED) WhiteBalanceMode.LOCKED else WhiteBalanceMode.AUTO
            }),
            wbGains = Observed(s.wbGains, r.wbGains),
            colorTransform = r.colorTransform,
            colorTemperatureK = s.colorTemperatureK,
            focusMode = Observed(s.focusMode, when (r.afMode) {
                CameraMetadata.CONTROL_AF_MODE_OFF -> FocusMode.MANUAL
                CameraMetadata.CONTROL_AF_MODE_AUTO -> FocusMode.AF_LOCK
                null -> null
                else -> FocusMode.CONTINUOUS_AF
            }),
            focusDistanceDiopter = Observed(s.focusDistanceDiopter, r.focusDistanceDiopter),
            afState = r.afState?.let { afStateName(it) },
            aeState = r.aeState?.let { aeStateName(it) },
            awbState = r.awbState?.toString(),
            noiseReductionMode = Observed(s.noiseReductionMode, r.noiseReductionMode),
            edgeMode = Observed(s.edgeMode, r.edgeMode),
            distortionCorrectionMode = Observed(s.distortionCorrectionMode, r.distortionCorrectionMode),
            oisMode = Observed(s.oisEnabled?.let { if (it) 1 else 0 }, r.oisMode),
            flashMode = s.flashMode,
            jpegQuality = r.jpegQuality ?: s.jpegQuality,
            zoomRatio = Observed(s.effectiveZoomRatio, r.zoomRatio),
            cropRegion = Observed(null, r.cropRegion),
            jpegOrientation = r.jpegOrientation,
            sensorTimestampNs = r.sensorTimestampNs,
            pose = ctx.alignment?.pose,
            poseDelta = ctx.alignment?.poseDelta,
            feature = ctx.alignment?.feature,
            anchors = ctx.alignment?.anchors.orEmpty(),
            match = ctx.alignment?.match,
            quality = quality,
            deviceAttitudeDeg = ctx.attitude,
            referenceImageId = ctx.referenceImageId,
            presetId = ctx.preset?.id,
            presetSnapshot = ctx.preset,
            calibrationProfileId = ctx.calibrationProfileId,
            projectId = ctx.projectId,
            sessionId = ctx.sessionId,
            taskId = ctx.taskId,
            cut = ctx.cut,
            files = files,
            warnings = ctx.warnings,
        )
    }

    /** 合成画像（派生）を保存する。原本と区別し、処理履歴を記録する（Phase 4）。 */
    suspend fun saveComposite(
        sources: List<CaptureRecord>, file: File, operation: CompositeOperation, parameters: Map<String, String>, width: Int, height: Int,
        now: Long = System.currentTimeMillis(),
    ): CaptureRecord = withContext(Dispatchers.IO) {
        val id = newCaptureId(now)
        val tx = storage.begin(id)
        try {
            tx.writeImage(FileRole.DERIVED_COMPOSITE, "jpg", "image/jpeg", width, height, suffix = operation.name.lowercase()) { out ->
                file.inputStream().use { it.copyTo(out) }
            }
            tx.commit()
        } catch (e: Exception) {
            tx.rollback()
            throw e
        }
        val base = sources.first().metadata
        val meta = base.copy(
            captureId = id,
            capturedAtEpochMs = now,
            files = tx.files.toList(),
            processing = base.processing + ProcessingStep(operation.name, parameters, sources.map { it.captureId }, now),
            quality = null,
            match = null,
            warnings = listOf("derived:${operation.name}"),
        )
        storage.saveMetadata(meta)
        val record = CaptureRecord(id, now, base.sessionId, base.taskId, base.presetId, derived = true, metadata = meta)
        repository.saveCapture(record)
        record
    }

    private fun afStateName(v: Int) = when (v) {
        CameraMetadata.CONTROL_AF_STATE_INACTIVE -> "INACTIVE"
        CameraMetadata.CONTROL_AF_STATE_PASSIVE_SCAN -> "PASSIVE_SCAN"
        CameraMetadata.CONTROL_AF_STATE_PASSIVE_FOCUSED -> "PASSIVE_FOCUSED"
        CameraMetadata.CONTROL_AF_STATE_ACTIVE_SCAN -> "ACTIVE_SCAN"
        CameraMetadata.CONTROL_AF_STATE_FOCUSED_LOCKED -> "FOCUSED_LOCKED"
        CameraMetadata.CONTROL_AF_STATE_NOT_FOCUSED_LOCKED -> "NOT_FOCUSED_LOCKED"
        CameraMetadata.CONTROL_AF_STATE_PASSIVE_UNFOCUSED -> "PASSIVE_UNFOCUSED"
        else -> v.toString()
    }

    private fun aeStateName(v: Int) = when (v) {
        CameraMetadata.CONTROL_AE_STATE_INACTIVE -> "INACTIVE"
        CameraMetadata.CONTROL_AE_STATE_SEARCHING -> "SEARCHING"
        CameraMetadata.CONTROL_AE_STATE_CONVERGED -> "CONVERGED"
        CameraMetadata.CONTROL_AE_STATE_LOCKED -> "LOCKED"
        CameraMetadata.CONTROL_AE_STATE_FLASH_REQUIRED -> "FLASH_REQUIRED"
        CameraMetadata.CONTROL_AE_STATE_PRECAPTURE -> "PRECAPTURE"
        else -> v.toString()
    }
}
