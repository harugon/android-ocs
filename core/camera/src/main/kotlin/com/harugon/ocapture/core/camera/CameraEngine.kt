package com.harugon.ocapture.core.camera

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.ImageFormat
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureFailure
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.DngCreator
import android.hardware.camera2.TotalCaptureResult
import android.hardware.camera2.params.OutputConfiguration
import android.hardware.camera2.params.SessionConfiguration
import android.media.ExifInterface
import android.media.Image
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.view.Surface
import com.harugon.ocapture.core.model.BracketMath
import com.harugon.ocapture.core.model.BracketPlan
import com.harugon.ocapture.core.model.CameraSettings
import com.harugon.ocapture.core.model.FocusMode
import com.harugon.ocapture.core.model.SensorPixelMode
import com.harugon.ocapture.core.model.Size2
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Camera2 による撮影エンジン（仕様書4章）。
 *
 * - Preview / Analysis / Capture の3系統を分離する（5.1節）。
 * - 解析は最新フレーム優先で、処理中のフレームは破棄する（5.3節）。
 * - 物理カメラを指定した場合は全出力をその物理カメラに固定する（CAM-011）。
 * - 設定値を満たせない構成では例外を投げ、無断で緩和しない（16.3節）。
 */
class CameraEngine(context: Context) {
    private val manager = context.getSystemService(CameraManager::class.java)

    private val cameraThread = HandlerThread("ocapture-camera").apply { start() }
    private val cameraHandler = Handler(cameraThread.looper)
    private val cameraExecutor = Executor { cameraHandler.post(it) }
    private val imageThread = HandlerThread("ocapture-image").apply { start() }
    private val imageHandler = Handler(imageThread.looper)
    private val analysisThread = HandlerThread("ocapture-analysis").apply { start() }
    private val analysisHandler = Handler(analysisThread.looper)

    private val lock = Mutex()

    private val _state = MutableStateFlow<EngineState>(EngineState.Closed)
    val state: StateFlow<EngineState> = _state.asStateFlow()

    private val _live = MutableStateFlow<LiveCaptureInfo?>(null)
    val live: StateFlow<LiveCaptureInfo?> = _live.asStateFlow()

    private val _unsupportedSettings = MutableStateFlow<Set<String>>(emptySet())
    /** 端末が対応せず適用できなかった設定（UIで警告表示する）。 */
    val unsupportedSettings: StateFlow<Set<String>> = _unsupportedSettings.asStateFlow()

    private var device: CameraDevice? = null
    private var session: CameraCaptureSession? = null
    private var spec: SessionSpec? = null
    private var characteristics: CameraCharacteristics? = null
    private var previewSurface: Surface? = null
    private var analysisReader: ImageReader? = null
    private var jpegReader: ImageReader? = null
    private var rawReader: ImageReader? = null
    private var requestSettings: RequestSettings? = null
    private var analysisPaused = false

    @Volatile private var settings = CameraSettings()
    @Volatile private var regions = MeteringRegions()
    @Volatile private var deviceOrientationDeg = 0
    @Volatile private var latestResult: TotalCaptureResult? = null
    @Volatile private var lastLiveEmitNs = 0L

    @Volatile private var analyzer: FrameAnalyzer? = null
    @Volatile private var analyzerBusy = false
    private val analysisSeq = AtomicLong()
    private var analysisBuffers: Triple<ByteArray, ByteArray, ByteArray>? = null

    private val pendingStills = ConcurrentHashMap<Long, StillJob>()
    private val orphanImages = ConcurrentHashMap<Long, MutableList<Image>>()
    private val resultWaiters = mutableListOf<Pair<(TotalCaptureResult) -> Boolean, CompletableDeferred<TotalCaptureResult>>>()

    val currentSpec: SessionSpec? get() = spec
    val currentSettings: CameraSettings get() = settings
    val isAnalysisPaused: Boolean get() = analysisPaused

    fun setAnalyzer(analyzer: FrameAnalyzer?) {
        this.analyzer = analyzer
    }

    fun setDeviceOrientation(degrees: Int) {
        deviceOrientationDeg = degrees
    }

    /**
     * カメラを開いてセッションを構成する。既に開いている場合は閉じてから構成し直す。
     * @param surfaceProvider プレビューサイズを受け取り、そのサイズに設定したSurfaceを返す
     */
    suspend fun open(spec: SessionSpec, initialSettings: CameraSettings, surfaceProvider: suspend (Size2) -> Surface) = lock.withLock {
        closeInternal()
        _state.value = EngineState.Opening
        settings = initialSettings.validated()
        try {
            val cameraId = spec.lens.lens.cameraId
            val dev = openDevice(cameraId)
            device = dev
            characteristics = manager.getCameraCharacteristics(spec.lens.lens.physicalId ?: cameraId)
            val surface = surfaceProvider(spec.previewSize)
            previewSurface = surface
            createSession(dev, spec, surface)
            this.spec = spec
            requestSettings = RequestSettings(spec.lens, spec.lens.lens.physicalId)
            startRepeating()
            _state.value = EngineState.Ready(spec, analysisPaused)
        } catch (e: SessionUnsupportedException) {
            closeInternal()
            _state.value = EngineState.Error(ErrorCode.SESSION_UNSUPPORTED, e.message ?: "unsupported", recoverable = true)
            throw e
        } catch (e: CameraAccessException) {
            closeInternal()
            _state.value = EngineState.Error(accessCode(e.reason), e.message ?: "camera access", recoverable = true)
            throw e
        } catch (e: SecurityException) {
            closeInternal()
            _state.value = EngineState.Error(ErrorCode.PERMISSION, e.message ?: "permission", recoverable = false)
            throw e
        }
    }

    suspend fun close() = lock.withLock {
        closeInternal()
        _state.value = EngineState.Closed
    }

    fun release() {
        runCatching { closeInternal() }
        cameraThread.quitSafely()
        imageThread.quitSafely()
        analysisThread.quitSafely()
    }

    /** 撮影設定を更新し、プレビューの繰り返しリクエストへ反映する。 */
    fun updateSettings(newSettings: CameraSettings) {
        settings = newSettings.validated()
        cameraHandler.post { runCatching { startRepeating() }.onFailure { Log.w(TAG, "updateSettings", it) } }
    }

    fun setRegions(newRegions: MeteringRegions) {
        regions = newRegions
        cameraHandler.post { runCatching { startRepeating() } }
    }

    /** タッチAF：AF_LOCK / 連続AF でAFトリガーを送る。 */
    fun triggerFocus() {
        val s = session ?: return
        val dev = device ?: return
        val sp = spec ?: return
        if (settings.focusMode == FocusMode.MANUAL) return
        cameraHandler.post {
            runCatching {
                val b = newRequest(dev, CameraDevice.TEMPLATE_PREVIEW, sp)
                b.addTarget(previewSurface!!)
                requestSettings!!.apply(b, settings, regions, _live.value, false)
                b.set(CaptureRequest.CONTROL_AF_TRIGGER, CameraMetadata.CONTROL_AF_TRIGGER_CANCEL)
                s.capture(b.build(), null, cameraHandler)
                b.set(CaptureRequest.CONTROL_AF_TRIGGER, CameraMetadata.CONTROL_AF_TRIGGER_START)
                s.capture(b.build(), repeatingCallback, cameraHandler)
            }.onFailure { Log.w(TAG, "triggerFocus", it) }
        }
    }

    /** 現在のWBゲインと色変換行列（WB固定・グレーカード基準に使用）。 */
    fun currentWhiteBalance() = _live.value?.let { l ->
        if (l.wbGains != null && l.colorTransform != null) l.wbGains to l.colorTransform else null
    }

    // ------------------------------------------------------------------
    // 静止画撮影
    // ------------------------------------------------------------------

    /**
     * 静止画を1枚撮影する。JPEG・RAW・CaptureResult は同一フレームのものだけを返す。
     */
    suspend fun capture(override: CameraSettings? = null): StillCaptureResult = lock.withLock {
        val sp = spec ?: throw IllegalStateException("camera is not open")
        val s = session ?: throw IllegalStateException("no session")
        _state.value = EngineState.Capturing(sp)
        try {
            val useSettings = (override ?: settings).validated()
            if (useSettings.focusMode == FocusMode.CONTINUOUS_AF && sp.sensorPixelMode == SensorPixelMode.DEFAULT) {
                lockFocusForCapture(s, sp, useSettings)
            }
            val result = captureSingle(s, sp, useSettings)
            if (useSettings.focusMode == FocusMode.CONTINUOUS_AF) cancelFocusTrigger(s, sp)
            result
        } finally {
            _state.value = EngineState.Ready(sp, analysisPaused)
        }
    }

    /**
     * ブラケット撮影（Phase 4）。各フレームを順に撮影し、[onFrame] で保存させる（メモリ保持を避ける）。
     * 露光時間が範囲外になる場合はクランプして [onFrame] の第3引数で通知する。
     */
    suspend fun captureBracket(plan: BracketPlan, onFrame: suspend (index: Int, result: StillCaptureResult, clamped: Boolean) -> Unit) = lock.withLock {
        val sp = spec ?: throw IllegalStateException("camera is not open")
        val s = session ?: throw IllegalStateException("no session")
        _state.value = EngineState.Capturing(sp)
        try {
            val base = settings
            val live = _live.value
            val baseIso = base.iso ?: live?.iso ?: 100
            val baseExp = base.exposureTimeNs ?: live?.exposureTimeNs ?: 10_000_000L
            val frames: List<Pair<CameraSettings, Boolean>> = when (plan) {
                is BracketPlan.Focus -> plan.distancesDiopter.map {
                    base.copy(focusMode = FocusMode.MANUAL, focusDistanceDiopter = it, iso = baseIso, exposureTimeNs = baseExp) to false
                }
                is BracketPlan.Exposure -> plan.evSteps.map { ev ->
                    val (t, clamped) = BracketMath.exposureFor(baseExp, ev, sp.lens.exposureTimeRangeNs)
                    base.copy(iso = baseIso, exposureTimeNs = t) to clamped
                }
                is BracketPlan.Burst -> List(plan.count) { base.copy(iso = baseIso, exposureTimeNs = baseExp, aeLock = true) to false }
            }
            frames.forEachIndexed { index, (st, clamped) ->
                // 設定を反映してからレンズ移動・露出の安定を待つ
                applyRepeating(st)
                waitForSettled(st)
                val r = captureSingle(s, sp, st)
                try {
                    onFrame(index, r, clamped)
                } finally {
                    r.close()
                }
            }
        } finally {
            applyRepeating(settings)
            _state.value = EngineState.Ready(sp, analysisPaused)
        }
    }

    // ------------------------------------------------------------------
    // 内部処理
    // ------------------------------------------------------------------

    @SuppressLint("MissingPermission")
    private suspend fun openDevice(cameraId: String): CameraDevice = suspendCancellableCoroutine { cont ->
        manager.openCamera(cameraId, cameraExecutor, object : CameraDevice.StateCallback() {
            override fun onOpened(camera: CameraDevice) {
                if (cont.isActive) cont.resume(camera) else camera.close()
            }

            override fun onDisconnected(camera: CameraDevice) {
                camera.close()
                if (cont.isActive) cont.resumeWithException(CameraAccessException(CameraAccessException.CAMERA_DISCONNECTED, "disconnected"))
                else onDeviceLost(ErrorCode.DISCONNECTED, "camera disconnected (another app may be using it)")
            }

            override fun onError(camera: CameraDevice, error: Int) {
                camera.close()
                val code = when (error) {
                    ERROR_CAMERA_IN_USE -> ErrorCode.IN_USE
                    ERROR_MAX_CAMERAS_IN_USE -> ErrorCode.MAX_CAMERAS_IN_USE
                    ERROR_CAMERA_DISABLED -> ErrorCode.DISABLED
                    ERROR_CAMERA_DEVICE -> ErrorCode.DEVICE
                    ERROR_CAMERA_SERVICE -> ErrorCode.SERVICE
                    else -> ErrorCode.UNKNOWN
                }
                if (cont.isActive) cont.resumeWithException(CameraAccessException(CameraAccessException.CAMERA_ERROR, "camera error $error"))
                else onDeviceLost(code, "camera error $error")
            }
        })
    }

    private fun onDeviceLost(code: ErrorCode, message: String) {
        device = null
        session = null
        failPendingStills(IllegalStateException(message))
        _state.value = EngineState.Error(code, message, recoverable = true)
    }

    private suspend fun createSession(dev: CameraDevice, spec: SessionSpec, preview: Surface) {
        val maxRes = spec.sensorPixelMode == SensorPixelMode.MAXIMUM_RESOLUTION
        val pid = spec.lens.lens.physicalId

        jpegReader = spec.jpegSize?.let { size ->
            ImageReader.newInstance(size.width, size.height, ImageFormat.JPEG, 3).apply {
                setOnImageAvailableListener({ r -> r.acquireNextImage()?.let(::onStillImage) }, imageHandler)
            }
        }
        rawReader = spec.rawSize?.let { size ->
            ImageReader.newInstance(size.width, size.height, ImageFormat.RAW_SENSOR, 3).apply {
                setOnImageAvailableListener({ r -> r.acquireNextImage()?.let(::onStillImage) }, imageHandler)
            }
        }
        val analysisOutput = spec.analysisSize?.let { size ->
            ImageReader.newInstance(size.width, size.height, ImageFormat.YUV_420_888, 2).apply {
                setOnImageAvailableListener({ r -> onAnalysisImage(r) }, analysisHandler)
            }
        }

        fun outputs(includeAnalysis: Boolean): List<OutputConfiguration> = buildList {
            add(OutputConfiguration(preview))
            if (includeAnalysis && analysisOutput != null) add(OutputConfiguration(analysisOutput.surface))
            jpegReader?.let {
                add(OutputConfiguration(it.surface).apply {
                    if (maxRes) addSensorPixelModeUsed(CameraMetadata.SENSOR_PIXEL_MODE_MAXIMUM_RESOLUTION)
                })
            }
            rawReader?.let {
                add(OutputConfiguration(it.surface).apply {
                    if (maxRes) addSensorPixelModeUsed(CameraMetadata.SENSOR_PIXEL_MODE_MAXIMUM_RESOLUTION)
                })
            }
            if (pid != null) forEach { it.setPhysicalCameraId(pid) }
        }

        var includeAnalysis = analysisOutput != null
        var config = SessionConfiguration(SessionConfiguration.SESSION_REGULAR, outputs(includeAnalysis), cameraExecutor, NoopSessionCallback)
        val supported = runCatching { dev.isSessionConfigurationSupported(config) }.getOrDefault(true)
        if (!supported && includeAnalysis) {
            // 撮影条件を維持するため、解析を一時停止して再試行する（16.3節の優先順位2）
            includeAnalysis = false
            config = SessionConfiguration(SessionConfiguration.SESSION_REGULAR, outputs(false), cameraExecutor, NoopSessionCallback)
            val retry = runCatching { dev.isSessionConfigurationSupported(config) }.getOrDefault(true)
            if (!retry) throw SessionUnsupportedException("stream combination is not supported", spec, suggestionsFor(spec))
        } else if (!supported) {
            throw SessionUnsupportedException("stream combination is not supported", spec, suggestionsFor(spec))
        }
        analysisPaused = analysisOutput != null && !includeAnalysis
        if (!includeAnalysis) analysisOutput?.close() else analysisReader = analysisOutput

        session = suspendCancellableCoroutine { cont: CancellableContinuation<CameraCaptureSession> ->
            val cfg = SessionConfiguration(SessionConfiguration.SESSION_REGULAR, outputs(includeAnalysis), cameraExecutor,
                object : CameraCaptureSession.StateCallback() {
                    override fun onConfigured(session: CameraCaptureSession) {
                        if (cont.isActive) cont.resume(session) else session.close()
                    }

                    override fun onConfigureFailed(session: CameraCaptureSession) {
                        if (cont.isActive) cont.resumeWithException(SessionUnsupportedException("session configuration failed", spec, suggestionsFor(spec)))
                    }
                })
            runCatching {
                val params = newRequest(dev, CameraDevice.TEMPLATE_PREVIEW, spec)
                cfg.sessionParameters = params.build()
            }
            dev.createCaptureSession(cfg)
        }
    }

    private fun suggestionsFor(spec: SessionSpec): List<String> = buildList {
        if (spec.format == com.harugon.ocapture.core.model.CaptureFormat.RAW_JPEG) {
            add("format:JPEG")
            add("format:RAW")
        }
        if (spec.sensorPixelMode == SensorPixelMode.MAXIMUM_RESOLUTION) add("mode:STANDARD")
        spec.lens.jpegSizes.drop(1).take(2).forEach { add("resolution:$it") }
    }

    private fun newRequest(dev: CameraDevice, template: Int, sp: SessionSpec): CaptureRequest.Builder {
        val pid = sp.lens.lens.physicalId
        return if (pid != null) dev.createCaptureRequest(template, setOf(pid)) else dev.createCaptureRequest(template)
    }

    private fun startRepeating() = applyRepeating(settings)

    private fun applyRepeating(st: CameraSettings) {
        val s = session ?: return
        val dev = device ?: return
        val sp = spec ?: return
        val rs = requestSettings ?: return
        val b = newRequest(dev, CameraDevice.TEMPLATE_PREVIEW, sp)
        b.addTarget(previewSurface ?: return)
        analysisReader?.let { b.addTarget(it.surface) }
        rs.apply(b, st, regions, _live.value, false)
        _unsupportedSettings.value = rs.unsupported.toSet()
        s.setRepeatingRequest(b.build(), repeatingCallback, cameraHandler)
    }

    private val repeatingCallback = object : CameraCaptureSession.CaptureCallback() {
        override fun onCaptureCompleted(session: CameraCaptureSession, request: CaptureRequest, result: TotalCaptureResult) {
            latestResult = result
            val now = System.nanoTime()
            if (now - lastLiveEmitNs > 66_000_000L) { // 約15Hz
                lastLiveEmitNs = now
                _live.value = RequestSettings.live(result, spec?.lens?.lens?.physicalId)
            }
            synchronized(resultWaiters) {
                val it = resultWaiters.iterator()
                while (it.hasNext()) {
                    val (pred, def) = it.next()
                    if (pred(result)) {
                        def.complete(result)
                        it.remove()
                    }
                }
            }
        }
    }

    private suspend fun awaitResult(timeoutMs: Long, predicate: (TotalCaptureResult) -> Boolean): TotalCaptureResult? {
        val d = CompletableDeferred<TotalCaptureResult>()
        val entry = predicate to d
        synchronized(resultWaiters) { resultWaiters += entry }
        return try {
            withTimeout(timeoutMs) { d.await() }
        } catch (_: kotlinx.coroutines.TimeoutCancellationException) {
            null
        } finally {
            synchronized(resultWaiters) { resultWaiters.remove(entry) }
        }
    }

    private suspend fun lockFocusForCapture(s: CameraCaptureSession, sp: SessionSpec, st: CameraSettings) {
        if (sp.lens.lens.minFocusDistanceDiopter == 0f) return // 固定焦点
        val dev = device ?: return
        val b = newRequest(dev, CameraDevice.TEMPLATE_PREVIEW, sp)
        b.addTarget(previewSurface!!)
        requestSettings!!.apply(b, st, regions, _live.value, false)
        b.set(CaptureRequest.CONTROL_AF_TRIGGER, CameraMetadata.CONTROL_AF_TRIGGER_START)
        s.capture(b.build(), repeatingCallback, cameraHandler)
        awaitResult(1500) {
            val af = it.get(CaptureResult.CONTROL_AF_STATE)
            af == CaptureResult.CONTROL_AF_STATE_FOCUSED_LOCKED || af == CaptureResult.CONTROL_AF_STATE_NOT_FOCUSED_LOCKED
        }
    }

    private fun cancelFocusTrigger(s: CameraCaptureSession, sp: SessionSpec) {
        val dev = device ?: return
        runCatching {
            val b = newRequest(dev, CameraDevice.TEMPLATE_PREVIEW, sp)
            b.addTarget(previewSurface!!)
            requestSettings!!.apply(b, settings, regions, _live.value, false)
            b.set(CaptureRequest.CONTROL_AF_TRIGGER, CameraMetadata.CONTROL_AF_TRIGGER_CANCEL)
            s.capture(b.build(), null, cameraHandler)
        }
    }

    private suspend fun waitForSettled(st: CameraSettings) {
        // 新しい設定がフレームに反映され、レンズが停止するまで待つ（最大1.5秒）
        delay(120)
        awaitResult(1500) { r ->
            val lensOk = r.get(CaptureResult.LENS_STATE) != CaptureResult.LENS_STATE_MOVING
            val expOk = st.exposureTimeNs == null || r.get(CaptureResult.SENSOR_EXPOSURE_TIME) == st.exposureTimeNs
            lensOk && expOk
        }
    }

    private suspend fun captureSingle(s: CameraCaptureSession, sp: SessionSpec, st: CameraSettings): StillCaptureResult {
        val dev = device ?: throw IllegalStateException("device closed")
        val maxRes = sp.sensorPixelMode == SensorPixelMode.MAXIMUM_RESOLUTION
        val b = newRequest(dev, CameraDevice.TEMPLATE_STILL_CAPTURE, sp)
        jpegReader?.let { b.addTarget(it.surface) }
        rawReader?.let { b.addTarget(it.surface) }
        requestSettings!!.apply(b, st, regions, _live.value, maxRes)
        if (maxRes) b.set(CaptureRequest.SENSOR_PIXEL_MODE, CameraMetadata.SENSOR_PIXEL_MODE_MAXIMUM_RESOLUTION)
        val orientation = com.harugon.ocapture.core.model.CoordinateMapper.jpegOrientation(sp.lens.sensorOrientation, deviceOrientationDeg)
        b.set(CaptureRequest.JPEG_ORIENTATION, orientation)
        b.set(CaptureRequest.JPEG_QUALITY, st.jpegQuality.toByte())
        if (sp.rawSize != null) b.set(CaptureRequest.STATISTICS_LENS_SHADING_MAP_MODE, CameraMetadata.STATISTICS_LENS_SHADING_MAP_MODE_ON)

        val job = StillJob(expectJpeg = jpegReader != null, expectRaw = rawReader != null, orientation = orientation)
        val requestId = job.id
        b.setTag(requestId)
        s.capture(b.build(), object : CameraCaptureSession.CaptureCallback() {
            override fun onCaptureStarted(session: CameraCaptureSession, request: CaptureRequest, timestamp: Long, frameNumber: Long) {
                job.timestampNs = timestamp
                pendingStills[timestamp] = job
                orphanImages.remove(timestamp)?.forEach { job.offer(it) }
            }

            override fun onCaptureCompleted(session: CameraCaptureSession, request: CaptureRequest, result: TotalCaptureResult) {
                job.offerResult(result)
            }

            override fun onCaptureFailed(session: CameraCaptureSession, request: CaptureRequest, failure: CaptureFailure) {
                job.fail(IllegalStateException("capture failed (reason=${failure.reason})"))
            }
        }, cameraHandler)

        try {
            val timeout = if (maxRes) 20_000L else 10_000L
            val (result, jpegImage, rawImage) = withTimeout(timeout) { job.done.await() }
            val summary = RequestSettings.summarize(result, sp.lens.lens.physicalId)
            val jpegBytes = jpegImage?.let { img ->
                try {
                    val buf = img.planes[0].buffer
                    ByteArray(buf.remaining()).also { buf.get(it) }
                } finally {
                    img.close()
                }
            }
            val raw = rawImage?.let { img ->
                val ch = characteristics!!
                val captureResult: CaptureResult = sp.lens.lens.physicalId?.let { result.physicalCameraTotalResults[it] } ?: result
                val creator = DngCreator(ch, captureResult).setOrientation(exifOrientation(orientation))
                RawPayload(img, creator, Size2(img.width, img.height))
            }
            return StillCaptureResult(jpegBytes, sp.jpegSize, raw, summary)
        } catch (e: Exception) {
            job.releaseImages()
            throw e
        } finally {
            job.timestampNs?.let { pendingStills.remove(it) }
        }
    }

    private fun onStillImage(image: Image) {
        val job = pendingStills[image.timestamp]
        if (job != null) {
            job.offer(image)
        } else {
            orphanImages.getOrPut(image.timestamp) { mutableListOf() } += image
            // 古い孤立画像を破棄してバッファ枯渇を防ぐ
            if (orphanImages.size > 4) {
                orphanImages.keys.sorted().dropLast(4).forEach { k -> orphanImages.remove(k)?.forEach { runCatching { it.close() } } }
            }
        }
    }

    private fun onAnalysisImage(reader: ImageReader) {
        val image = runCatching { reader.acquireLatestImage() }.getOrNull() ?: return
        try {
            val a = analyzer ?: return
            if (analyzerBusy) return // 最新フレーム優先：処理中は破棄
            analyzerBusy = true
            val w = image.width
            val h = image.height
            val bufs = analysisBuffers?.takeIf { it.first.size == w * h }
                ?: Triple(ByteArray(w * h), ByteArray((w / 2) * (h / 2)), ByteArray((w / 2) * (h / 2))).also { analysisBuffers = it }
            copyPlane(image.planes[0], w, h, bufs.first)
            copyPlane(image.planes[1], w / 2, h / 2, bufs.second)
            copyPlane(image.planes[2], w / 2, h / 2, bufs.third)
            val frame = LumaFrame(w, h, bufs.first, bufs.second, bufs.third, image.timestamp, analysisSeq.incrementAndGet())
            image.close()
            try {
                a.analyze(frame)
            } catch (t: Throwable) {
                Log.w(TAG, "analyzer failed", t)
            } finally {
                analyzerBusy = false
            }
        } finally {
            runCatching { image.close() }
        }
    }

    private fun copyPlane(plane: Image.Plane, w: Int, h: Int, out: ByteArray) {
        val buf = plane.buffer
        val rowStride = plane.rowStride
        val pixelStride = plane.pixelStride
        if (pixelStride == 1 && rowStride == w) {
            buf.position(0)
            buf.get(out, 0, minOf(out.size, buf.remaining()))
            return
        }
        var o = 0
        for (row in 0 until h) {
            val base = row * rowStride
            if (pixelStride == 1) {
                buf.position(base)
                buf.get(out, o, minOf(w, buf.remaining()))
                o += w
            } else {
                for (col in 0 until w) {
                    val idx = base + col * pixelStride
                    out[o++] = if (idx < buf.limit()) buf.get(idx) else 0
                }
            }
        }
    }

    private fun failPendingStills(t: Throwable) {
        pendingStills.values.forEach { it.fail(t) }
        pendingStills.clear()
    }

    private fun closeInternal() {
        failPendingStills(IllegalStateException("camera closed"))
        orphanImages.values.flatten().forEach { runCatching { it.close() } }
        orphanImages.clear()
        runCatching { session?.close() }
        session = null
        runCatching { device?.close() }
        device = null
        runCatching { analysisReader?.close() }
        analysisReader = null
        runCatching { jpegReader?.close() }
        jpegReader = null
        runCatching { rawReader?.close() }
        rawReader = null
        spec = null
        requestSettings = null
        _live.value = null
        analysisPaused = false
    }

    private fun accessCode(reason: Int) = when (reason) {
        CameraAccessException.CAMERA_IN_USE -> ErrorCode.IN_USE
        CameraAccessException.MAX_CAMERAS_IN_USE -> ErrorCode.MAX_CAMERAS_IN_USE
        CameraAccessException.CAMERA_DISABLED -> ErrorCode.DISABLED
        CameraAccessException.CAMERA_DISCONNECTED -> ErrorCode.DISCONNECTED
        CameraAccessException.CAMERA_ERROR -> ErrorCode.DEVICE
        else -> ErrorCode.UNKNOWN
    }

    private fun exifOrientation(deg: Int) = when (deg) {
        90 -> ExifInterface.ORIENTATION_ROTATE_90
        180 -> ExifInterface.ORIENTATION_ROTATE_180
        270 -> ExifInterface.ORIENTATION_ROTATE_270
        else -> ExifInterface.ORIENTATION_NORMAL
    }

    /** 1回の静止画撮影で待ち合わせる画像と結果。 */
    private class StillJob(val expectJpeg: Boolean, val expectRaw: Boolean, val orientation: Int) {
        val id: Long = NEXT_ID.incrementAndGet()
        @Volatile var timestampNs: Long? = null
        private var result: TotalCaptureResult? = null
        private var jpeg: Image? = null
        private var raw: Image? = null
        val done = CompletableDeferred<Triple<TotalCaptureResult, Image?, Image?>>()

        @Synchronized
        fun offer(image: Image) {
            if (done.isCompleted) {
                image.close()
                return
            }
            when (image.format) {
                ImageFormat.JPEG -> jpeg = image
                ImageFormat.RAW_SENSOR -> raw = image
                else -> image.close()
            }
            check()
        }

        @Synchronized
        fun offerResult(r: TotalCaptureResult) {
            result = r
            check()
        }

        @Synchronized
        fun fail(t: Throwable) {
            if (done.completeExceptionally(t)) releaseImagesLocked()
        }

        @Synchronized
        fun releaseImages() = releaseImagesLocked()

        private fun releaseImagesLocked() {
            jpeg?.close(); jpeg = null
            raw?.close(); raw = null
        }

        private fun check() {
            val r = result ?: return
            if (expectJpeg && jpeg == null) return
            if (expectRaw && raw == null) return
            done.complete(Triple(r, jpeg, raw))
        }

        companion object {
            val NEXT_ID = AtomicLong()
        }
    }

    private object NoopSessionCallback : CameraCaptureSession.StateCallback() {
        override fun onConfigured(session: CameraCaptureSession) = Unit
        override fun onConfigureFailed(session: CameraCaptureSession) = Unit
    }

    companion object {
        private const val TAG = "CameraEngine"
    }
}
