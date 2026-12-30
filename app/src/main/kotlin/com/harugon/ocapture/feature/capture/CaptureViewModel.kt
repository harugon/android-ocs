package com.harugon.ocapture.feature.capture

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaActionSound
import android.os.Build
import android.os.SystemClock
import android.view.Surface
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.harugon.ocapture.AppContainer
import com.harugon.ocapture.R
import com.harugon.ocapture.core.camera.EngineState
import com.harugon.ocapture.core.camera.LiveCaptureInfo
import com.harugon.ocapture.core.camera.MeteringRegions
import com.harugon.ocapture.core.camera.SessionSpec
import com.harugon.ocapture.core.camera.SessionUnsupportedException
import com.harugon.ocapture.core.camera.SizeSelector
import com.harugon.ocapture.core.model.AlignmentMode
import com.harugon.ocapture.core.model.AlignmentModes
import com.harugon.ocapture.core.model.AlignmentReport
import com.harugon.ocapture.core.model.AspectRatioOption
import com.harugon.ocapture.core.model.AssistSettings
import com.harugon.ocapture.core.model.AutoShutter
import com.harugon.ocapture.core.model.BracketPlan
import com.harugon.ocapture.core.model.BuiltInPresets
import com.harugon.ocapture.core.model.CalibrationProfile
import com.harugon.ocapture.core.model.CameraCapabilityReport
import com.harugon.ocapture.core.model.CameraIntrinsics
import com.harugon.ocapture.core.model.CameraPose
import com.harugon.ocapture.core.model.CameraSettings
import com.harugon.ocapture.core.model.CaptureConfig
import com.harugon.ocapture.core.model.CaptureFormat
import com.harugon.ocapture.core.model.CaptureHint
import com.harugon.ocapture.core.model.CaptureHintInput
import com.harugon.ocapture.core.model.CaptureHints
import com.harugon.ocapture.core.model.CaptureMode
import com.harugon.ocapture.core.model.CapturePreset
import com.harugon.ocapture.core.model.CaptureRecord
import com.harugon.ocapture.core.model.CaptureSession
import com.harugon.ocapture.core.model.CaptureTask
import com.harugon.ocapture.core.model.CompatibilityIssue
import com.harugon.ocapture.core.model.CompositionGuide
import com.harugon.ocapture.core.model.CompositionGuides
import com.harugon.ocapture.core.model.CoordinateMapper
import com.harugon.ocapture.core.model.CropMath
import com.harugon.ocapture.core.model.ExposureMath
import com.harugon.ocapture.core.model.FocusMode
import com.harugon.ocapture.core.model.Guidance
import com.harugon.ocapture.core.model.GuidanceInstruction
import com.harugon.ocapture.core.model.LensCapability
import com.harugon.ocapture.core.model.MarkerBoard
import com.harugon.ocapture.core.model.MatchEvaluator
import com.harugon.ocapture.core.model.MatchInput
import com.harugon.ocapture.core.model.MatchReport
import com.harugon.ocapture.core.model.NormalizedRect
import com.harugon.ocapture.core.model.OverlaySettings
import com.harugon.ocapture.core.model.PointD
import com.harugon.ocapture.core.model.PoseMath
import com.harugon.ocapture.core.model.PresetCompatibility
import com.harugon.ocapture.core.model.QualityEvaluator
import com.harugon.ocapture.core.model.QualityReport
import com.harugon.ocapture.core.model.QualityState
import com.harugon.ocapture.core.model.RectI
import com.harugon.ocapture.core.model.ReferenceImage
import com.harugon.ocapture.core.model.SensorPixelMode
import com.harugon.ocapture.core.model.Size2
import com.harugon.ocapture.core.model.TaskStatus
import com.harugon.ocapture.core.model.Tolerance
import com.harugon.ocapture.core.model.WhiteBalanceMode
import com.harugon.ocapture.core.sensor.MotionState
import com.harugon.ocapture.core.storage.AppSettings
import com.harugon.ocapture.core.vision.ImageAnalysis
import com.harugon.ocapture.core.vision.OpenCv
import com.harugon.ocapture.data.CaptureContext
import com.harugon.ocapture.data.ErrorReporter
import com.harugon.ocapture.ui.MessageChannel
import com.harugon.ocapture.ui.UiAction
import com.harugon.ocapture.ui.UiMessage
import com.harugon.ocapture.ui.formatDateTime
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext


/** 最初に1度だけ出す案内（UI-007）。 */
enum class CaptureIntro {
    /** 初めて使う人向け：撮るまでの3ステップ。 */
    FIRST,

    /** 前から使っている人向け：画面のどこが変わったか。 */
    UPDATED,
}

data class SessionProblem(val message: String, val suggestions: List<String>)

data class CaptureUiState(
    val report: CameraCapabilityReport? = null,
    val lensKey: String? = null,
    val config: CaptureConfig = CaptureConfig(),
    val preset: CapturePreset? = null,
    val compatibility: List<CompatibilityIssue> = emptyList(),
    val modes: AlignmentModes = AlignmentModes(),
    val overlay: OverlaySettings = OverlaySettings(),
    val assist: AssistSettings = AssistSettings(),
    val tolerance: Tolerance = Tolerance(),
    val spec: SessionSpec? = null,
    val sessionProblem: SessionProblem? = null,
    val bufferRotation: Int = 0,
    val reference: ReferenceImage? = null,
    val referenceBitmap: Bitmap? = null,
    val referenceEdges: Bitmap? = null,
    val markerBoard: MarkerBoard? = null,
    val targetPose: CameraPose? = null,
    val calibration: CalibrationProfile? = null,
    val intrinsicsSource: String? = null,
    val analysis: AnalysisResult? = null,
    val alignment: AlignmentReport? = null,
    val guidance: List<GuidanceInstruction> = emptyList(),
    val quality: QualityReport? = null,
    val autoShutter: AutoShutter.State = AutoShutter.State.DISABLED,
    val autoShutterProgress: Float = 0f,
    val capturing: Boolean = false,
    val bracketProgress: Pair<Int, Int>? = null,
    val lastCapture: CaptureRecord? = null,
    val lastThumbnail: Bitmap? = null,
    val session: CaptureSession? = null,
    val task: CaptureTask? = null,
    val cut: String? = null,
    val settingsLocked: Boolean = false,
    val analysisEnabled: Boolean = true,
    val grayCardPending: Boolean = false,
    /** 補助表示を自分で変えた（撮り方を選び直すと false に戻る）。 */
    val assistEdited: Boolean = false,
    /** 保存した設定を読み終えた。 */
    val prefsLoaded: Boolean = false,
    val intro: CaptureIntro? = null,
) {
    val lens: LensCapability? get() = lensKey?.let { report?.lens(it) }
    val backLenses: List<LensCapability> get() = report?.backLenses.orEmpty()
    val precision: Boolean get() = config.mode == CaptureMode.PRECISION
    /** 撮影画面に表示するアンカー（基準画像優先、なければプリセット）。 */
    val displayAnchors: com.harugon.ocapture.core.model.AnchorSet
        get() = com.harugon.ocapture.core.model.AnchorSet.forDisplay(reference?.anchors, preset?.anchors)
    /**
     * 撮影画面に表示する構図ガイド（UI-003）。基準画像を選んでいる間は、お手本の重ね表示と
     * アンカーが同じ役目を果たすため表示しない。
     */
    val compositionGuide: CompositionGuide
        get() = if (reference != null || !assist.compositionGuide) CompositionGuide() else CompositionGuides.forPreset(preset)

    /**
     * 画面に描く補助表示。くわしい表示でないときは、合わせる目印（構図ガイド・参考画像）が埋もれないよう、
     * 撮り方に含まれるグリッド・中心線・セーフエリア・ゼブラ・ピーキングを省く。自分で変えたあとはその通りに描く。
     */
    fun shownAssist(detailed: Boolean): AssistSettings {
        if (detailed || assistEdited) return assist
        val hasTarget = reference != null || !compositionGuide.isEmpty
        return assist.copy(grid = assist.grid && !hasTarget, centerLines = false, safeArea = false, zebra = false, focusPeaking = false)
    }

    /** いま出す案内（UI-006）。 */
    fun hint(cameraError: Boolean, analysisPaused: Boolean): CaptureHint? = CaptureHints.pick(
        CaptureHintInput(
            cameraError = cameraError,
            modes = modes,
            match = alignment?.match,
            guidance = guidance,
            quality = quality,
            aspectMismatch = analysis?.featureAspectMismatch == true,
            analysisStopped = analysisPaused || !analysisEnabled,
            markerBoardSelected = markerBoard != null,
            poseFound = analysis?.pose != null,
            referenceSelected = reference != null,
        ),
    )
}

class CaptureViewModel(private val c: AppContainer) : ViewModel() {
    private val _state = MutableStateFlow(CaptureUiState())
    val state: StateFlow<CaptureUiState> = _state.asStateFlow()

    private val msg = MessageChannel()
    val messages = msg.messages

    val engineState: StateFlow<EngineState> = c.engine.state
    val live: StateFlow<LiveCaptureInfo?> = c.engine.live
    val unsupportedSettings: StateFlow<Set<String>> = c.engine.unsupportedSettings
    val motion: StateFlow<MotionState?> = c.motion.state
    val thermal: StateFlow<Int> = c.thermal.status
    val presets = c.repository.presets.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val references = c.repository.referenceImages.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** 構図カードの列（UI-004）に並べるプリセット。標準プリセットは仕様書10.3節の順、その後にユーザーのプリセット。 */
    val stripPresets: StateFlow<List<CapturePreset>> = presets.map { list ->
        val order = BuiltInPresets.all().map { it.id }
        list.filter { it.builtIn }.sortedBy { order.indexOf(it.id).let { i -> if (i < 0) Int.MAX_VALUE else i } } + list.filterNot { it.builtIn }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** 構図カード用の基準画像の縮小画像（基準画像IDごと）。 */
    private val referenceThumbs = java.util.concurrent.ConcurrentHashMap<String, Bitmap>()
    val markerBoards = c.repository.markerBoards.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val sessions = c.repository.sessions.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val tasks: StateFlow<List<CaptureTask>> = _state.map { it.session?.id }.flatMapLatest { id ->
        if (id == null) flowOf(emptyList()) else c.repository.tasksOf(id)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val appSettings: StateFlow<AppSettings> = c.preferences.settings.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    private val pipeline = AnalysisPipeline(::onAnalysis)
    private val autoShutter = AutoShutter()
    private var previewProvider: (suspend (Size2) -> Surface)? = null
    private var openJob: Job? = null
    private var active = false
    private var displayRotationDeg = 0
    private var referenceSharpness: Double? = null
    /** 選んだ基準画像。画像の読み込みが終わる前から値が入る。 */
    private var selectedReferenceId: String? = null
    private var referenceJob: Job? = null
    private var initialized = false
    private val sound by lazy { MediaActionSound().apply { load(MediaActionSound.SHUTTER_CLICK) } }

    init {
        pipeline.onGrayCard = { gains -> onGrayCardResult(gains) }
        viewModelScope.launch {
            val prefs = c.preferences.settings.first()
            val intro = when {
                prefs.introSeen -> null
                prefs.lastPresetId == null || prefs.firstRun -> CaptureIntro.FIRST
                else -> CaptureIntro.UPDATED
            }
            _state.update { it.copy(settingsLocked = prefs.settingsLocked, analysisEnabled = prefs.analysisEnabled, prefsLoaded = true, intro = intro) }
            if (intro == CaptureIntro.FIRST) c.preferences.update { it.copy(firstRun = true) }
            val report = runCatching { c.capabilities.load() }.getOrNull()
            val lensKey = prefs.lastLensKey?.takeIf { report?.lens(it) != null } ?: defaultLens(report)?.lens?.key
            _state.update { it.copy(report = report, lensKey = lensKey) }
            prefs.activeSessionId?.let { id -> c.repository.session(id)?.let { s -> _state.update { it.copy(session = s) } } }
            prefs.activeTaskId?.let { id -> c.repository.task(id)?.let { t -> _state.update { it.copy(task = t, cut = t.requiredCuts.firstOrNull()) } } }
            val preset = (prefs.lastPresetId ?: _state.value.task?.presetId ?: _state.value.session?.presetId)?.let { c.repository.preset(it) }
                ?: c.repository.preset(BuiltInPresets.FREE)
            if (preset != null) applyPreset(preset, reopen = false, referenceId = null) else refreshCalibration()
            linkedReference(_state.value.task?.referenceImageId, preset?.referenceImageId, _state.value.session?.referenceImageId)?.let { selectReference(it) }
            initialized = true
            reopen()
        }
        viewModelScope.launch {
            c.preferences.settings.collect { s ->
                _state.update { it.copy(settingsLocked = s.settingsLocked, analysisEnabled = s.analysisEnabled) }
                updatePipelineConfig()
                if (initialized) syncFromPreferences(s)
            }
        }
        viewModelScope.launch { c.thermal.status.collect { updatePipelineConfig() } }
        // ほかの画面で消された基準画像を、選んだままにしない
        viewModelScope.launch {
            references.collect { list ->
                val id = selectedReferenceId
                if (id != null && list.none { it.id == id } && c.repository.referenceImage(id) == null && id == selectedReferenceId) selectReference(null)
            }
        }
        // 共有カメラエンジンは他画面の終了処理と前後することがあるため、表示中に閉じられたら開き直す
        viewModelScope.launch {
            c.engine.state.collectLatest { s ->
                if (s is EngineState.Error) ErrorReporter.message("Camera ${s.code}: ${s.message}", "camera.engine")
                if (s is EngineState.Closed && active && previewProvider != null && openJob?.isActive != true && _state.value.sessionProblem == null) {
                    delay(300)
                    if (active && previewProvider != null && c.engine.state.value is EngineState.Closed && _state.value.sessionProblem == null) reopen()
                }
            }
        }
    }

    /**
     * 他画面（プリセット一覧の「使用」、セッションの開始）で変更された設定を撮影画面へ反映する。
     * 自分で書き込んだ値は状態と一致するため何もしない。
     */
    private suspend fun syncFromPreferences(s: AppSettings) {
        val st = _state.value
        val taskChanged = s.activeTaskId != st.task?.id
        if (s.activeSessionId != st.session?.id) {
            val session = s.activeSessionId?.let { c.repository.session(it) }
            _state.update { it.copy(session = session, task = null, cut = null) }
            session?.referenceImageId?.let { c.repository.referenceImage(it) }?.let { selectReference(it) }
        }
        if (s.activeTaskId != _state.value.task?.id) {
            val task = s.activeTaskId?.let { c.repository.task(it) }
            _state.update { it.copy(task = task, cut = task?.requiredCuts?.firstOrNull()) }
        }
        if (s.lastPresetId != null && s.lastPresetId != _state.value.preset?.id) {
            c.repository.preset(s.lastPresetId!!)?.let { p ->
                applyPreset(p, referenceId = p.referenceImageId.takeIf { !taskChanged })
            }
        }
        if (taskChanged) followTaskReference(st.task)
    }

    private fun defaultLens(report: CameraCapabilityReport?): LensCapability? {
        val back = report?.backLenses.orEmpty()
        // 論理カメラ（物理ID無し）の広角を既定にする
        return back.firstOrNull { it.lens.physicalId == null } ?: back.firstOrNull()
    }

    // ------------------------------------------------------------------
    // ライフサイクル
    // ------------------------------------------------------------------

    fun onPreviewAvailable(provider: suspend (Size2) -> Surface) {
        previewProvider = provider
        if (active) reopen()
    }

    fun onPreviewDestroyed() {
        previewProvider = null
        closeCamera()
    }

    fun onResume() {
        active = true
        c.motion.start()
        c.thermal.start()
        if (previewProvider != null) reopen()
    }

    fun onPause() {
        active = false
        c.motion.stop()
        runCatching { c.thermal.stop() }
        autoShutter.disable()
        _state.update { it.copy(autoShutter = autoShutter.state) }
        closeCamera()
    }

    private fun closeCamera() {
        openJob?.cancel()
        c.engine.setAnalyzer(null)
        viewModelScope.launch { c.engine.close() }
    }

    fun setDisplayRotation(degrees: Int) {
        if (displayRotationDeg == degrees) return
        displayRotationDeg = degrees
        // JPEG_ORIENTATION は画面の向きに合わせる（表示と保存画像の向きを一致させる）
        c.engine.setDeviceOrientation((360 - degrees) % 360)
        updateRotation()
    }

    private fun updateRotation() {
        val lens = _state.value.lens ?: return
        val rot = CoordinateMapper.displayRotation(lens.sensorOrientation, displayRotationDeg)
        _state.update { it.copy(bufferRotation = rot) }
        updatePipelineConfig()
    }

    /** 現在の設定でカメラセッションを構成し直す。構成できない場合は勝手に緩和せず理由を表示する（16.3節）。 */
    fun reopen() {
        val provider = previewProvider ?: return
        if (!active) return
        val st = _state.value
        val lens = st.lens ?: return
        openJob?.cancel()
        openJob = viewModelScope.launch {
            val spec = try {
                SizeSelector.specFor(lens, st.config, analysis = true)
            } catch (e: SessionUnsupportedException) {
                _state.update { it.copy(spec = null, sessionProblem = SessionProblem(e.message ?: "unsupported", e.suggestions)) }
                c.engine.close()
                return@launch
            }
            _state.update { it.copy(spec = spec, sessionProblem = null) }
            updateRotation()
            refreshIntrinsics()
            c.engine.setAnalyzer(pipeline)
            try {
                c.engine.open(spec, st.config.settings, provider)
            } catch (e: CancellationException) {
                throw e
            } catch (e: SessionUnsupportedException) {
                _state.update { it.copy(sessionProblem = SessionProblem(e.message ?: "unsupported", e.suggestions)) }
            } catch (e: Exception) {
                ErrorReporter.report(e, "capture.open")
                msg.send(UiMessage(R.string.msg_camera_error, listOf(e.message ?: e.javaClass.simpleName)))
            }
        }
    }

    // ------------------------------------------------------------------
    // レンズ・形式・解像度・モード
    // ------------------------------------------------------------------

    fun selectLens(key: String) {
        if (guardLocked()) return
        _state.update { it.copy(lensKey = key, config = it.config.copy(lensKey = key, resolution = null)) }
        refreshCompatibility()
        viewModelScope.launch {
            c.preferences.update { it.copy(lastLensKey = key) }
            refreshCalibration()
        }
        reopen()
    }

    fun setFormat(format: CaptureFormat) = updateConfig { it.copy(format = format, resolution = null) }
    fun setResolution(size: Size2?) = updateConfig { it.copy(resolution = size) }
    fun setMode(mode: CaptureMode) = updateConfig {
        it.copy(mode = mode, sensorPixelMode = if (mode == CaptureMode.MAXIMUM_RESOLUTION) SensorPixelMode.MAXIMUM_RESOLUTION else SensorPixelMode.DEFAULT, resolution = null)
    }

    private fun updateConfig(transform: (CaptureConfig) -> CaptureConfig) {
        if (guardLocked()) return
        _state.update { it.copy(config = transform(it.config)) }
        refreshCompatibility()
        viewModelScope.launch { refreshCalibration() }
        reopen()
    }

    /** 構成できない場合の変更候補を適用する（ユーザー操作）。 */
    fun applySuggestion(s: String) {
        val (k, v) = s.split(":", limit = 2).let { it[0] to it.getOrElse(1) { "" } }
        when (k) {
            "format" -> runCatching { CaptureFormat.valueOf(v) }.getOrNull()?.let(::setFormat)
            "mode" -> runCatching { CaptureMode.valueOf(v) }.getOrNull()?.let(::setMode)
            "resolution" -> Size2.parse(v)?.let { setResolution(it) }
        }
    }

    private fun guardLocked(): Boolean {
        if (_state.value.settingsLocked) {
            msg.send(UiMessage(R.string.msg_settings_locked))
            return true
        }
        return false
    }

    // ------------------------------------------------------------------
    // 手動設定
    // ------------------------------------------------------------------

    fun updateSettings(transform: (CameraSettings) -> CameraSettings) {
        if (guardLocked()) return
        val next = transform(_state.value.config.settings).validated()
        _state.update { it.copy(config = it.config.copy(settings = next)) }
        c.engine.updateSettings(next)
    }

    /** 現在のAWB結果でWBを固定する（WB固定）。 */
    fun lockWhiteBalance() {
        val wb = c.engine.currentWhiteBalance()
        updateSettings {
            if (wb != null) it.copy(whiteBalanceMode = WhiteBalanceMode.MANUAL_GAINS, wbGains = wb.first, colorTransform = wb.second)
            else it.copy(whiteBalanceMode = WhiteBalanceMode.LOCKED)
        }
    }

    /** 画面中央のグレーカードからWBゲインを求める（11.3節）。 */
    fun grayCard() {
        val wb = c.engine.currentWhiteBalance()
        if (wb == null) {
            msg.send(UiMessage(R.string.msg_graycard_unavailable))
            return
        }
        _state.update { it.copy(grayCardPending = true) }
        pipeline.requestGrayCard(NormalizedRect(0.4f, 0.4f, 0.6f, 0.6f), wb.first)
    }

    private fun onGrayCardResult(gains: com.harugon.ocapture.core.model.WbGains?) {
        _state.update { it.copy(grayCardPending = false) }
        val ct = c.engine.currentWhiteBalance()?.second
        if (gains == null || ct == null) {
            msg.send(UiMessage(R.string.msg_graycard_failed))
            return
        }
        viewModelScope.launch {
            updateSettings { it.copy(whiteBalanceMode = WhiteBalanceMode.MANUAL_GAINS, wbGains = gains, colorTransform = ct) }
            msg.send(UiMessage(R.string.msg_graycard_applied))
        }
    }

    /** タッチAF/AE。表示座標 → センサー座標へ変換する（CAM-020）。 */
    fun onTap(x: Float, y: Float, viewW: Float, viewH: Float) {
        val st = _state.value
        val spec = st.spec ?: return
        val lens = st.lens ?: return
        val array = if (spec.sensorPixelMode == SensorPixelMode.MAXIMUM_RESOLUTION) lens.lens.maxResolutionActiveArray ?: lens.lens.activeArray else lens.lens.activeArray
        array ?: return
        val crop = CropMath.centerCrop(Size2(array.width, array.height), AspectRatioOption(spec.previewSize.width, spec.previewSize.height))
        val sensorCrop = RectI(array.left + crop.left, array.top + crop.top, array.left + crop.right, array.top + crop.bottom)
        val mapper = CoordinateMapper(spec.previewSize, st.bufferRotation, viewW.toDouble(), viewH.toDouble(), sensorCrop = sensorCrop, activeArray = array)
        val region = mapper.viewToSensorRegion(PointD(x.toDouble(), y.toDouble())) ?: return
        val np = mapper.viewToNormalized(PointD(x.toDouble(), y.toDouble())).clamped()
        c.engine.setRegions(MeteringRegions(focus = region, metering = region))
        _state.update { it.copy(config = it.config.copy(settings = it.config.settings.copy(focusPoint = np, meteringPoint = np))) }
        c.engine.triggerFocus()
    }

    fun clearFocusPoint() {
        c.engine.setRegions(MeteringRegions())
        _state.update { it.copy(config = it.config.copy(settings = it.config.settings.copy(focusPoint = null, meteringPoint = null))) }
    }

    // ------------------------------------------------------------------
    // 位置合わせ
    // ------------------------------------------------------------------

    fun toggleMode(mode: AlignmentMode) {
        _state.update { it.copy(modes = it.modes.toggle(mode)) }
        updatePipelineConfig()
    }

    fun setOverlay(o: OverlaySettings) {
        _state.update { it.copy(overlay = o) }
        updatePipelineConfig()
    }

    fun setAssist(a: AssistSettings) {
        _state.update { it.copy(assist = a, assistEdited = true) }
        updatePipelineConfig()
    }

    /** 結び付いている基準画像のうち、先にあるもの。消された画像は飛ばす。 */
    private suspend fun linkedReference(vararg ids: String?): ReferenceImage? =
        ids.firstNotNullOfOrNull { id -> id?.let { c.repository.referenceImage(it) } }

    /**
     * タスクが [previous] から切り替わったとき、基準画像を今のタスク（無ければプリセット）のお手本に合わせる（11.6節）。
     * 結び付いた画像が無いときは、前のタスクのお手本だけを外す。自分で選んだ基準画像はそのまま残す。
     */
    private suspend fun followTaskReference(previous: CaptureTask?) {
        val st = _state.value
        val linked = linkedReference(st.task?.referenceImageId, st.preset?.referenceImageId)
        val current = selectedReferenceId
        when {
            linked == null -> if (current != null && current == previous?.referenceImageId) selectReference(linkedReference(st.session?.referenceImageId))
            // 同じお手本が続く間に自分で外したときは、次のタスクでも外したままにする
            current == null && linked.id == previous?.referenceImageId -> Unit
            linked.id != current -> selectReference(linked)
        }
    }

    fun selectReference(ref: ReferenceImage?) {
        selectedReferenceId = ref?.id
        // 続けて切り替えたときに、先に選んだ画像の読み込みが後から上書きしないようにする
        referenceJob?.cancel()
        referenceJob = viewModelScope.launch {
            if (ref == null) {
                pipeline.setReference(null, null)
                referenceSharpness = null
                _state.update { it.copy(reference = null, referenceBitmap = null, referenceEdges = null) }
                refreshTargetPose()
                updatePipelineConfig()
                return@launch
            }
            val loaded = withContext(Dispatchers.Default) {
                OpenCv.ensureInitialized()
                val features = c.referenceService.loadFeatures(ref)
                val gray = c.referenceService.analysisGray(ref)
                val bitmap = c.referenceService.loadBitmap(ref, 1920)
                val edges = gray?.let { ImageAnalysis.edgesBitmap(it) }
                val sharp = gray?.let { ImageAnalysis.sharpness(it, ref.roi) }
                Triple(features to gray, bitmap to edges, sharp)
            }
            pipeline.setReference(loaded.first.first, loaded.first.second)
            referenceSharpness = loaded.third
            val board = ref.markerBoardId?.let { id -> markerBoards.value.firstOrNull { it.id == id } }
            _state.update {
                it.copy(
                    reference = ref, referenceBitmap = loaded.second.first, referenceEdges = loaded.second.second,
                    markerBoard = it.preset?.markerBoard ?: board ?: it.markerBoard,
                )
            }
            refreshTargetPose()
            updatePipelineConfig()
            if (loaded.first.first == null) msg.send(UiMessage(R.string.msg_reference_no_features))
        }
    }

    fun selectMarkerBoard(board: MarkerBoard?) {
        _state.update { it.copy(markerBoard = board) }
        updatePipelineConfig()
    }

    /** 現在のマーカー姿勢を基準姿勢として登録する（ALN-021）。 */
    fun registerBasePose() {
        val pose = _state.value.analysis?.pose
        if (pose == null || pose.confidence < _state.value.tolerance.minConfidence) {
            msg.send(UiMessage(R.string.msg_pose_unavailable))
            return
        }
        viewModelScope.launch {
            _state.value.reference?.let { r ->
                val updated = r.copy(referencePose = pose, markerBoardId = _state.value.markerBoard?.id ?: r.markerBoardId)
                c.referenceService.save(updated)
                _state.update { it.copy(reference = updated) }
            }
            _state.value.preset?.takeIf { !it.builtIn }?.let { p ->
                val updated = p.copy(referencePose = pose, markerBoard = _state.value.markerBoard ?: p.markerBoard, updatedAtEpochMs = System.currentTimeMillis())
                c.repository.savePreset(updated)
                _state.update { it.copy(preset = updated) }
            }
            _state.update { it.copy(targetPose = pose) }
            msg.send(UiMessage(R.string.msg_base_pose_registered))
        }
    }

    /** 構図カード用の基準画像の縮小画像。一度読んだものは使い回す。 */
    suspend fun referenceThumbnail(ref: ReferenceImage): Bitmap? {
        referenceThumbs[ref.id]?.let { return it }
        return withContext(Dispatchers.IO) { runCatching { c.referenceService.loadBitmap(ref, REFERENCE_THUMB_EDGE) }.getOrNull() }
            ?.also { referenceThumbs[ref.id] = it }
    }

    /**
     * 構図カードから基準画像を選ぶ（UI-004）。選択中のカードをもう一度押すと解除する。
     * 位置合わせが「フリー」のままだとお手本に合わせる案内が出ないため、そのときだけ
     * 重ね合わせと特徴点を有効にする。すでに選んでいるモードは変えない。
     */
    fun toggleReferenceFromStrip(ref: ReferenceImage) {
        if (_state.value.reference?.id == ref.id) {
            selectReference(null)
            return
        }
        matchToReference()
        selectReference(ref)
    }

    /** 参考画像を重ねて見せ、位置を測るモードが1つもなければ、重ね合わせと特徴点を有効にして「右へ」などの案内が出るようにする。 */
    private fun matchToReference() = _state.update {
        val modes = if (!it.modes.measuresPosition) AlignmentModes(setOf(AlignmentMode.OVERLAY, AlignmentMode.FEATURE)) else it.modes
        it.copy(modes = modes, overlay = it.overlay.copy(visible = true))
    }

    /**
     * 「撮り方」の一覧（UI-004）から選ぶ。選んだ撮り方の点線が見えるよう、
     * 参考画像の付いていない撮り方なら、いま重ねている参考画像を外す。
     */
    fun choosePreset(p: CapturePreset) {
        applyPreset(p)
        if (p.referenceImageId == null && selectedReferenceId != null) selectReference(null)
    }

    /** 直前の撮影画像を基準画像にする（ALN-002）。 */
    fun useLastCaptureAsReference() {
        val record = _state.value.lastCapture ?: return
        viewModelScope.launch {
            val name = _state.value.task?.subjectName ?: formatDateTime(record.capturedAtEpochMs)
            val ref = c.referenceService.createFromCapture(record, name)
            if (ref == null) {
                msg.send(UiMessage(R.string.msg_reference_failed))
                return@launch
            }
            matchToReference()
            selectReference(ref)
            msg.send(UiMessage(R.string.msg_reference_created))
        }
    }

    private fun refreshTargetPose() {
        val st = _state.value
        _state.update { it.copy(targetPose = st.preset?.referencePose ?: st.reference?.referencePose) }
    }

    // ------------------------------------------------------------------
    // プリセット
    // ------------------------------------------------------------------

    /** [referenceId] は一緒に選ぶ基準画像。タスクの結び付けで別に決めるときは null を渡す。 */
    fun applyPreset(p: CapturePreset, reopen: Boolean = true, referenceId: String? = p.referenceImageId) {
        val st = _state.value
        val lensKey = p.capture.lensKey?.takeIf { st.report?.lens(it) != null } ?: st.lensKey
        _state.update {
            it.copy(
                preset = p,
                config = p.capture.copy(lensKey = lensKey),
                lensKey = lensKey,
                modes = p.alignment,
                overlay = p.overlay,
                assist = p.assist,
                assistEdited = false,
                tolerance = p.tolerance,
                markerBoard = p.markerBoard ?: it.markerBoard,
            )
        }
        autoShutter.disable()
        _state.update { it.copy(autoShutter = autoShutter.state) }
        refreshCompatibility()
        refreshTargetPose()
        viewModelScope.launch {
            c.preferences.update { it.copy(lastPresetId = p.id, lastLensKey = lensKey) }
            refreshCalibration()
            if (referenceId != null && referenceId != _state.value.reference?.id) {
                c.repository.referenceImage(referenceId)?.let { selectReference(it) }
            }
        }
        updatePipelineConfig()
        if (reopen) reopen()
    }

    /** 現在の設定をプリセットとして保存する（PRE-001）。 */
    fun saveAsPreset(name: String) {
        val st = _state.value
        val now = System.currentTimeMillis()
        val p = CapturePreset(
            id = "user_" + UUID.randomUUID().toString().take(12),
            name = name,
            deviceModel = Build.MODEL,
            lens = st.lens?.lens,
            capture = st.config.copy(lensKey = st.lensKey),
            alignment = st.modes,
            overlay = st.overlay,
            featureParams = st.preset?.featureParams ?: com.harugon.ocapture.core.model.FeatureParams(),
            referenceImageId = st.reference?.id,
            featureSetId = st.reference?.featureSetId,
            anchors = st.displayAnchors,
            markerBoard = st.markerBoard,
            referencePose = st.targetPose,
            shootingDistanceMm = st.targetPose?.distanceMm,
            calibrationProfileId = st.calibration?.id,
            tolerance = st.tolerance,
            requiredItems = st.preset?.requiredItems,
            quality = st.preset?.quality ?: com.harugon.ocapture.core.model.QualityThresholds(),
            assist = st.assist,
            autoShutter = st.preset?.autoShutter ?: false,
            createdAtEpochMs = now,
            updatedAtEpochMs = now,
        )
        viewModelScope.launch {
            c.repository.savePreset(p)
            _state.update { it.copy(preset = p) }
            c.preferences.update { it.copy(lastPresetId = p.id) }
            msg.send(UiMessage(R.string.msg_preset_saved, listOf(name)))
        }
    }

    private fun refreshCompatibility() {
        val st = _state.value
        val p = st.preset ?: return _state.update { it.copy(compatibility = emptyList()) }
        val issues = PresetCompatibility.check(p, Build.MODEL, st.lens, st.calibration != null)
        _state.update { it.copy(compatibility = issues) }
    }

    private suspend fun refreshCalibration() {
        val st = _state.value
        val lensKey = st.lensKey ?: return
        val mode = st.config.sensorPixelMode
        val preferred = st.preset?.calibrationProfileId?.let { c.repository.calibration(it) }
        val profile = preferred?.takeIf { it.matches(Build.MODEL, lensKey, mode) }
            ?: c.repository.calibrationsFor(Build.MODEL, lensKey).filter { it.matches(Build.MODEL, lensKey, mode) }.maxByOrNull { it.createdAtEpochMs }
        _state.update { it.copy(calibration = profile) }
        refreshCompatibility()
        refreshIntrinsics()
    }

    private var analysisIntrinsics: CameraIntrinsics? = null

    /** 解析バッファ（センサー向き）に合わせた内部パラメータ。校正値を優先し、無ければ端末提供値を使う。 */
    private fun refreshIntrinsics() {
        val st = _state.value
        val analysis = st.spec?.analysisSize
        val lens = st.lens
        if (analysis == null || lens == null) {
            analysisIntrinsics = null
            return
        }
        val cal = st.calibration?.intrinsics
        val k = when {
            cal != null && kotlin.math.abs(cal.imageSize.aspect - analysis.aspect) < 0.01 -> cal.scaledTo(analysis) to "calibration"
            lens.intrinsics != null -> {
                val base = lens.intrinsics!!
                val crop = CropMath.centerCrop(base.imageSize, AspectRatioOption(analysis.width, analysis.height))
                base.scaledTo(analysis, crop) to "characteristics"
            }
            else -> null
        }
        analysisIntrinsics = k?.first
        _state.update { it.copy(intrinsicsSource = k?.second) }
        updatePipelineConfig()
    }

    private fun updatePipelineConfig() {
        val st = _state.value
        val settings = appSettings.value
        val modes = st.modes
        pipeline.config = AnalysisConfig(
            enabled = st.analysisEnabled,
            maxFps = c.thermal.analysisFps(settings.analysisMaxFps),
            rotationDeg = st.bufferRotation,
            featureEnabled = AlignmentMode.FEATURE in modes && st.reference != null,
            featureParams = st.preset?.featureParams ?: com.harugon.ocapture.core.model.FeatureParams(),
            markerEnabled = AlignmentMode.MARKER in modes && st.markerBoard != null,
            markerBoard = st.markerBoard,
            intrinsics = analysisIntrinsics,
            anchorsEnabled = AlignmentMode.ANCHOR in modes,
            anchors = (st.reference?.anchors?.fixed.orEmpty() + st.reference?.anchors?.measurement.orEmpty()),
            histogram = st.assist.histogram,
            rgbHistogram = st.assist.rgbHistogram,
            zebra = st.assist.zebra,
            zebraThreshold = st.assist.zebraThreshold,
            peaking = st.assist.focusPeaking,
            difference = st.overlay.visible && st.overlay.style == com.harugon.ocapture.core.model.OverlayStyle.DIFFERENCE && st.reference != null,
            showFeatures = st.assist.showFeatures,
            roi = st.reference?.roi,
        )
    }

    // ------------------------------------------------------------------
    // 解析結果 → 一致判定・誘導・自動シャッター
    // ------------------------------------------------------------------

    private fun onAnalysis(r: AnalysisResult) {
        val st = _state.value
        val liveInfo = c.engine.live.value
        val motionState = c.motion.state.value
        val now = SystemClock.elapsedRealtime()
        val target = st.targetPose
        val delta = if (r.pose != null && target != null) PoseMath.delta(target, r.pose) else null
        val lensMatches = st.preset?.capture?.lensKey?.let { it == st.lensKey }
        val wbRequired = st.preset?.capture?.settings?.whiteBalanceMode?.takeIf { it != WhiteBalanceMode.AUTO }
        val wbMatches = wbRequired?.let { st.config.settings.whiteBalanceMode == it }
        val focusReady = liveInfo?.let {
            if (st.config.settings.focusMode == FocusMode.MANUAL) !it.lensMoving else it.afSettled && !it.lensMoving
        }
        val quality = QualityEvaluator.evaluate(
            r.stats, st.preset?.quality ?: com.harugon.ocapture.core.model.QualityThresholds(), referenceSharpness,
            motionState?.angularSpeedRadPerSec, liveInfo?.exposureTimeNs, null, lensMatches, System.currentTimeMillis(),
        )
        val required = st.preset?.let { p -> p.requiredItems ?: MatchEvaluator.defaultRequired(st.modes, st.precision) }
            ?: MatchEvaluator.defaultRequired(st.modes, st.precision)
        val input = MatchInput(
            feature = r.feature,
            pose = r.pose,
            poseDelta = delta,
            anchors = if (AlignmentMode.ANCHOR in st.modes) r.anchors else null,
            lensMatches = lensMatches,
            exposureDiffEv = st.reference?.meanLuminance?.let { ExposureMath.luminanceDifferenceEv(it, r.stats.meanLuminance) },
            whiteBalanceMatches = wbMatches,
            focusReady = focusReady,
            stillForMs = motionState?.stillForMs(now),
            qualityAcceptable = quality.acceptable,
        )
        val report: MatchReport = MatchEvaluator.evaluate(input, st.tolerance, required)
        val guidance = when {
            delta != null && r.pose!!.confidence >= st.tolerance.minConfidence -> Guidance.fromPose(delta, st.tolerance)
            r.feature != null && r.feature.confidence >= st.tolerance.minConfidence -> Guidance.fromFeature(r.feature, st.tolerance)
            else -> emptyList()
        }
        val alignment = AlignmentReport(st.modes.enabled, r.feature, r.pose, delta, r.anchors, report)

        // 自動シャッター（8.4節）：必須項目一致・信頼度・AF・露出安定・静止をすべて満たすときのみ
        val conditions = report.allRequiredMatched && !report.hasLowConfidence &&
            focusReady == true && liveInfo?.aeSettled == true &&
            (motionState?.stillForMs(now) ?: 0L) >= st.tolerance.stillDurationMs &&
            quality.worst != QualityState.FAIL
        val canCapture = !st.capturing && c.engine.state.value is EngineState.Ready
        val fire = autoShutter.update(now, conditions, canCapture)
        _state.update {
            it.copy(
                analysis = r, alignment = alignment, guidance = guidance, quality = quality,
                autoShutter = autoShutter.state, autoShutterProgress = autoShutter.progress(now),
            )
        }
        if (fire) viewModelScope.launch { capture(auto = true) }
    }

    fun toggleAutoShutter() {
        if (autoShutter.state == AutoShutter.State.DISABLED) autoShutter.enable() else autoShutter.disable()
        _state.update { it.copy(autoShutter = autoShutter.state, autoShutterProgress = 0f) }
    }

    fun rearmAutoShutter() {
        autoShutter.rearm()
        _state.update { it.copy(autoShutter = autoShutter.state) }
    }

    // ------------------------------------------------------------------
    // 撮影
    // ------------------------------------------------------------------

    fun shutter() {
        viewModelScope.launch { capture(auto = false) }
    }

    private fun buildContext(extraWarnings: List<String> = emptyList()): CaptureContext? {
        val st = _state.value
        val spec = st.spec ?: return null
        val warnings = buildList {
            if (c.engine.isAnalysisPaused) add("analysis-paused")
            if (st.alignment?.match?.hasLowConfidence == true) add("low-confidence")
            if (st.analysis?.featureAspectMismatch == true) add("reference-aspect-mismatch")
            unsupportedSettings.value.forEach { add("unsupported:$it") }
            if (c.thermal.isSevere) add("thermal-severe")
            st.quality?.checks?.filter { it.state == QualityState.FAIL || it.state == QualityState.WARNING }?.forEach { add("quality:${it.kind}:${it.state}") }
            st.compatibility.forEach { add("compat:${it.kind}") }
            addAll(extraWarnings)
        }
        return CaptureContext(
            spec = spec,
            settings = c.engine.currentSettings,
            preset = st.preset,
            alignment = st.alignment,
            preQuality = st.quality,
            referenceImageId = st.reference?.id,
            calibrationProfileId = st.calibration?.id,
            projectId = st.session?.projectId,
            sessionId = st.session?.id,
            taskId = st.task?.id,
            cut = st.cut,
            attitude = motion.value?.attitudeDeg,
            angularSpeed = motion.value?.angularSpeedRadPerSec,
            warnings = warnings,
            referenceSharpness = referenceSharpness,
        )
    }

    private suspend fun capture(auto: Boolean) {
        val st = _state.value
        if (st.capturing || c.engine.state.value !is EngineState.Ready) return
        val spec = st.spec ?: return
        if (!c.storage.hasSpaceFor(c.captureService.estimateBytes(spec))) {
            msg.send(UiMessage(R.string.msg_storage_full))
            return
        }
        val ctx = buildContext(if (auto) listOf("auto-shutter") else emptyList()) ?: return
        _state.update { it.copy(capturing = true) }
        try {
            if (appSettings.value.shutterSound) runCatching { sound.play(MediaActionSound.SHUTTER_CLICK) }
            val result = c.engine.capture()
            val record = c.captureService.save(result, ctx)
            onSaved(record)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ErrorReporter.report(e, "capture.shutter")
            msg.send(UiMessage(R.string.msg_capture_failed, listOf(e.message ?: e.javaClass.simpleName)))
        } finally {
            _state.update { it.copy(capturing = false) }
        }
    }

    private suspend fun onSaved(record: CaptureRecord) {
        val thumb = withContext(Dispatchers.IO) { thumbnail(record) }
        _state.update { it.copy(lastCapture = record, lastThumbnail = thumb) }
        msg.send(UiMessage(R.string.msg_saved, emptyList(), UiAction.OpenCapture(record.captureId)))
        // タスクの状態を反映
        _state.value.task?.let { t -> c.repository.task(t.id)?.let { nt -> _state.update { it.copy(task = nt) } } }
    }

    private fun thumbnail(record: CaptureRecord): Bitmap? {
        val f = record.metadata.files.firstOrNull { it.mimeType == "image/jpeg" } ?: return null
        return com.harugon.ocapture.core.storage.ImageOps.decodeUpright({ c.storage.openInput(f.uri) }, 256)
    }

    /** ブラケット撮影（Phase 4）。各フレームを保存し、完了後に合成画面へ誘導する。 */
    fun bracket(plan: BracketPlan) {
        viewModelScope.launch {
            val st = _state.value
            if (st.capturing || c.engine.state.value !is EngineState.Ready) return@launch
            val spec = st.spec ?: return@launch
            if (!c.storage.hasSpaceFor(c.captureService.estimateBytes(spec) * plan.frameCount)) {
                msg.send(UiMessage(R.string.msg_storage_full))
                return@launch
            }
            val groupId = "bracket_" + UUID.randomUUID().toString().take(8)
            val ids = mutableListOf<String>()
            var clampedAny = false
            _state.update { it.copy(capturing = true, bracketProgress = 0 to plan.frameCount) }
            try {
                c.engine.captureBracket(plan) { index, result, clamped ->
                    clampedAny = clampedAny || clamped
                    val ctx = buildContext(listOfNotNull("bracket:$groupId:${index + 1}/${plan.frameCount}", "bracket-plan:${plan::class.simpleName}",
                        if (clamped) "bracket-clamped" else null))!!
                    val record = c.captureService.save(result, ctx)
                    ids += record.captureId
                    _state.update { it.copy(bracketProgress = (index + 1) to plan.frameCount, lastCapture = record) }
                }
                _state.value.lastCapture?.let { rec -> val t = withContext(Dispatchers.IO) { thumbnail(rec) }; _state.update { it.copy(lastThumbnail = t) } }
                if (clampedAny) msg.send(UiMessage(R.string.msg_bracket_clamped))
                msg.send(UiMessage(R.string.msg_bracket_done, listOf(ids.size), UiAction.OpenComposite(ids.toList())))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ErrorReporter.report(e, "capture.bracket")
                msg.send(UiMessage(R.string.msg_capture_failed, listOf(e.message ?: e.javaClass.simpleName)))
            } finally {
                _state.update { it.copy(capturing = false, bracketProgress = null) }
                // ブラケット後は通常の設定に戻す
                c.engine.updateSettings(_state.value.config.settings)
            }
        }
    }

    // ------------------------------------------------------------------
    // セッション・タスク
    // ------------------------------------------------------------------

    fun selectSession(session: CaptureSession?) {
        viewModelScope.launch {
            val previous = _state.value.task
            _state.update { it.copy(session = session, task = null, cut = null) }
            c.preferences.update { it.copy(activeSessionId = session?.id, activeTaskId = null) }
            session?.presetId?.let { c.repository.preset(it) }?.let { applyPreset(it) }
            val reference = session?.referenceImageId?.let { c.repository.referenceImage(it) }
            if (reference != null) selectReference(reference) else followTaskReference(previous)
        }
    }

    fun selectTask(task: CaptureTask?) {
        viewModelScope.launch {
            val previous = _state.value.task
            _state.update { it.copy(task = task, cut = task?.requiredCuts?.firstOrNull()) }
            c.preferences.update { it.copy(activeTaskId = task?.id) }
            task?.presetId?.let { c.repository.preset(it) }?.let { applyPreset(it, referenceId = null) }
            followTaskReference(previous)
        }
    }

    fun selectCut(cut: String?) = _state.update { it.copy(cut = cut) }

    fun nextTask() {
        val list = tasks.value
        val current = _state.value.task
        val next = list.dropWhile { it.id != current?.id }.drop(1).firstOrNull { it.status == TaskStatus.PENDING || it.status == TaskStatus.NEEDS_RETAKE }
            ?: list.firstOrNull { it.status == TaskStatus.PENDING || it.status == TaskStatus.NEEDS_RETAKE }
        if (next != null) selectTask(next) else msg.send(UiMessage(R.string.msg_no_pending_tasks))
    }

    fun skipTask() {
        val t = _state.value.task ?: return
        viewModelScope.launch {
            c.repository.setTaskStatus(t.id, TaskStatus.SKIPPED)
            nextTask()
        }
    }

    fun setAnalysisEnabled(enabled: Boolean) {
        viewModelScope.launch { c.preferences.update { it.copy(analysisEnabled = enabled) } }
    }

    fun setDetailedCapture(on: Boolean) {
        viewModelScope.launch { c.preferences.update { it.copy(detailedCapture = on) } }
    }

    fun finishIntro() {
        _state.update { it.copy(intro = null) }
        viewModelScope.launch { c.preferences.update { it.copy(introSeen = true, firstRun = false) } }
    }

    override fun onCleared() {
        c.engine.setAnalyzer(null)
        pipeline.release()
        runCatching { sound.release() }
    }

    companion object {
        /** 構図カードに使う基準画像の長辺（px）。 */
        private const val REFERENCE_THUMB_EDGE = 256

        fun decodeThumb(bytes: ByteArray): Bitmap? = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    }
}
