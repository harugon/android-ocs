package com.harugon.ocapture.core.camera

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.ImageFormat
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureFailure
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.TotalCaptureResult
import android.hardware.camera2.params.OutputConfiguration
import android.hardware.camera2.params.SessionConfiguration
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.view.Surface
import com.harugon.ocapture.core.model.LensCapability
import com.harugon.ocapture.core.model.SensorPixelMode
import com.harugon.ocapture.core.model.StreamCombination
import com.harugon.ocapture.core.model.StreamProbeResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume

/**
 * ストリーム構成の実測（CAM-003）。実際にセッションを生成し、1枚撮影して画像を受信できるかを確認する。
 * 撮影画像は破棄し、保存しない。
 */
class StreamMeasurement(context: Context) {
    private val manager = context.getSystemService(CameraManager::class.java)

    @SuppressLint("MissingPermission")
    suspend fun measure(
        cap: LensCapability,
        combinations: List<StreamCombination> = StreamCombination.entries,
        previous: List<StreamProbeResult> = cap.streams,
        onProgress: (StreamCombination) -> Unit = {},
    ): List<StreamProbeResult> {
        val thread = HandlerThread("ocapture-measure").apply { start() }
        val handler = Handler(thread.looper)
        val executor = Executor { handler.post(it) }
        val results = mutableListOf<StreamProbeResult>()
        var device: CameraDevice? = null
        try {
            device = suspendCancellableCoroutine { cont ->
                manager.openCamera(cap.lens.cameraId, executor, object : CameraDevice.StateCallback() {
                    override fun onOpened(camera: CameraDevice) = cont.resume(camera)
                    override fun onDisconnected(camera: CameraDevice) {
                        camera.close()
                        if (cont.isActive) cont.resume(null)
                    }
                    override fun onError(camera: CameraDevice, error: Int) {
                        camera.close()
                        if (cont.isActive) cont.resume(null)
                    }
                })
            } ?: return previous.ifEmpty { combinations.map { StreamProbeResult(it, cap.lens.key, detail = "camera open failed") } }

            for (combo in combinations) {
                onProgress(combo)
                val queried = previous.firstOrNull { it.combination == combo }?.queried
                val spec = SizeSelector.specFor(cap, combo)
                if (spec == null) {
                    results += StreamProbeResult(combo, cap.lens.key, queried, false, false, "stream sizes unavailable")
                    continue
                }
                results += measureOne(device, spec, combo, queried, handler, executor)
            }
        } finally {
            runCatching { device?.close() }
            thread.quitSafely()
        }
        return results
    }

    private suspend fun measureOne(
        dev: CameraDevice, spec: SessionSpec, combo: StreamCombination, queried: Boolean?, handler: Handler, executor: Executor,
    ): StreamProbeResult {
        val texture = SurfaceTexture(false).apply { setDefaultBufferSize(spec.previewSize.width, spec.previewSize.height) }
        val preview = Surface(texture)
        val readers = mutableListOf<ImageReader>()
        val received = AtomicInteger()
        val expected = listOfNotNull(spec.jpegSize, spec.rawSize).size
        val allReceived = CompletableDeferred<Unit>()
        fun reader(w: Int, h: Int, format: Int, still: Boolean) = ImageReader.newInstance(w, h, format, 2).also { r ->
            r.setOnImageAvailableListener({ ir ->
                ir.acquireNextImage()?.close()
                if (still && received.incrementAndGet() >= expected) allReceived.complete(Unit)
            }, handler)
            readers += r
        }
        val analysis = spec.analysisSize?.let { reader(it.width, it.height, ImageFormat.YUV_420_888, false) }
        val jpeg = spec.jpegSize?.let { reader(it.width, it.height, ImageFormat.JPEG, true) }
        val raw = spec.rawSize?.let { reader(it.width, it.height, ImageFormat.RAW_SENSOR, true) }
        val maxRes = spec.sensorPixelMode == SensorPixelMode.MAXIMUM_RESOLUTION
        val pid = spec.lens.lens.physicalId
        val outputs = buildList {
            add(OutputConfiguration(preview))
            analysis?.let { add(OutputConfiguration(it.surface)) }
            listOfNotNull(jpeg, raw).forEach {
                add(OutputConfiguration(it.surface).apply {
                    if (maxRes) addSensorPixelModeUsed(CameraMetadata.SENSOR_PIXEL_MODE_MAXIMUM_RESOLUTION)
                })
            }
            if (pid != null) forEach { it.setPhysicalCameraId(pid) }
        }
        var session: CameraCaptureSession? = null
        try {
            session = withTimeoutOrNull(5000) {
                suspendCancellableCoroutine { cont ->
                    dev.createCaptureSession(SessionConfiguration(SessionConfiguration.SESSION_REGULAR, outputs, executor,
                        object : CameraCaptureSession.StateCallback() {
                            override fun onConfigured(s: CameraCaptureSession) = cont.resume(s)
                            override fun onConfigureFailed(s: CameraCaptureSession) {
                                if (cont.isActive) cont.resume(null)
                            }
                        }))
                }
            }
            if (session == null) return StreamProbeResult(combo, spec.lens.lens.key, queried, false, false, "configure failed")

            val req = { template: Int -> if (pid != null) dev.createCaptureRequest(template, setOf(pid)) else dev.createCaptureRequest(template) }
            val rep = req(CameraDevice.TEMPLATE_PREVIEW).apply {
                addTarget(preview)
                analysis?.let { addTarget(it.surface) }
            }
            session.setRepeatingRequest(rep.build(), null, handler)
            val still = req(CameraDevice.TEMPLATE_STILL_CAPTURE).apply {
                jpeg?.let { addTarget(it.surface) }
                raw?.let { addTarget(it.surface) }
                if (maxRes) set(CaptureRequest.SENSOR_PIXEL_MODE, CameraMetadata.SENSOR_PIXEL_MODE_MAXIMUM_RESOLUTION)
            }
            var failure: String? = null
            session.capture(still.build(), object : CameraCaptureSession.CaptureCallback() {
                override fun onCaptureFailed(s: CameraCaptureSession, r: CaptureRequest, f: CaptureFailure) {
                    failure = "capture failed (${f.reason})"
                    allReceived.complete(Unit)
                }
                override fun onCaptureCompleted(s: CameraCaptureSession, r: CaptureRequest, result: TotalCaptureResult) = Unit
            }, handler)
            val ok = withTimeoutOrNull(if (maxRes) 20_000 else 8_000) { allReceived.await() } != null && failure == null &&
                received.get() >= expected
            return StreamProbeResult(combo, spec.lens.lens.key, queried, true, ok, failure ?: if (ok) null else "timeout")
        } catch (e: Exception) {
            return StreamProbeResult(combo, spec.lens.lens.key, queried, session != null, false, e.javaClass.simpleName + ": " + e.message)
        } finally {
            runCatching { session?.close() }
            readers.forEach { runCatching { it.close() } }
            preview.release()
            texture.release()
        }
    }
}
