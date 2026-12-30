package com.harugon.ocapture.feature.calibration

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.view.Surface
import android.view.SurfaceView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.harugon.ocapture.AppContainer
import com.harugon.ocapture.R
import com.harugon.ocapture.core.calibration.CalibrationEngine
import com.harugon.ocapture.core.calibration.CalibrationResult
import com.harugon.ocapture.core.camera.EngineState
import com.harugon.ocapture.core.camera.FrameAnalyzer
import com.harugon.ocapture.core.camera.LumaFrame
import com.harugon.ocapture.core.camera.SessionSpec
import com.harugon.ocapture.core.camera.SizeSelector
import com.harugon.ocapture.core.designsystem.ChoiceSelector
import com.harugon.ocapture.core.designsystem.DarkPalette
import com.harugon.ocapture.core.designsystem.ExpandableCard
import com.harugon.ocapture.core.designsystem.LabeledValue
import com.harugon.ocapture.core.designsystem.MonoValue
import com.harugon.ocapture.core.designsystem.OColors
import com.harugon.ocapture.core.designsystem.ScreenNote
import com.harugon.ocapture.core.designsystem.SectionCard
import com.harugon.ocapture.core.designsystem.Spacing
import com.harugon.ocapture.core.designsystem.WavyProgress
import com.harugon.ocapture.core.model.CalibrationProfile
import com.harugon.ocapture.core.model.CalibrationSource
import com.harugon.ocapture.core.model.CalibrationTarget
import com.harugon.ocapture.core.model.CameraCapabilityReport
import com.harugon.ocapture.core.model.CaptureConfig
import com.harugon.ocapture.core.model.CoordinateMapper
import com.harugon.ocapture.core.model.MarkerDictionary
import com.harugon.ocapture.core.model.SensorPixelMode
import com.harugon.ocapture.core.model.Size2
import com.harugon.ocapture.core.vision.OpenCv
import com.harugon.ocapture.data.ErrorReporter
import com.harugon.ocapture.feature.capture.PreviewSurfaceController
import com.harugon.ocapture.ui.DeleteConfirmDialog
import com.harugon.ocapture.ui.NumberField
import com.harugon.ocapture.ui.PickerField
import com.harugon.ocapture.ui.ProblemCard
import com.harugon.ocapture.ui.ScreenScaffold
import com.harugon.ocapture.ui.TextInput
import com.harugon.ocapture.ui.formatDateTime
import com.harugon.ocapture.ui.lensName
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class CalibrationUiState(
    val report: CameraCapabilityReport? = null,
    val lensKey: String? = null,
    val target: CalibrationTarget = CalibrationTarget(),
    val spec: SessionSpec? = null,
    val bufferRotation: Int = 0,
    val collecting: Boolean = false,
    val sampleCount: Int = 0,
    val coverage: Double = 0.0,
    /** 直近フレームで検出したコーナー（解析バッファ座標を0..1に正規化）。 */
    val detected: List<Pair<Float, Float>> = emptyList(),
    val calibrating: Boolean = false,
    val result: CalibrationResult? = null,
    /** 画面に出す失敗の説明（文字列リソース）。 */
    val error: Int? = null,
)

/**
 * カメラ校正（仕様書7章）。解析ストリーム（センサー向き）でボードを検出し、標本を集めて内部パラメータを推定する。
 * 結果は端末・レンズ・センサーモードごとのプロファイルとして保存し、別レンズへ流用しない。
 */
class CalibrationViewModel(private val c: AppContainer) : ViewModel() {
    private val _state = MutableStateFlow(CalibrationUiState())
    val state = _state.asStateFlow()
    val profiles = c.repository.calibrations.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val lock = Any()
    private var engine = CalibrationEngine(_state.value.target)
    private var lastDetectNs = 0L
    private var lastAddNs = 0L
    private var provider: (suspend (Size2) -> Surface)? = null
    private var active = false
    private var openJob: Job? = null
    private var displayRotationDeg = 0

    private val analyzer = FrameAnalyzer { frame -> analyze(frame) }

    init {
        viewModelScope.launch {
            val report = runCatching { c.capabilities.load() }.getOrNull()
            val last = c.preferences.settings.first().lastLensKey
            val key = last?.takeIf { report?.lens(it) != null } ?: report?.backLenses?.firstOrNull { it.lens.physicalId == null }?.lens?.key
                ?: report?.lenses?.firstOrNull()?.lens?.key
            _state.update { it.copy(report = report, lensKey = key) }
            reopen()
        }
        // 共有カメラエンジンは前の画面の終了処理と前後することがあるため、閉じられたら開き直す
        viewModelScope.launch {
            c.engine.state.collectLatest { s ->
                if (s is EngineState.Closed && active && provider != null && openJob?.isActive != true) {
                    delay(300)
                    if (active && provider != null && c.engine.state.value is EngineState.Closed) reopen()
                }
            }
        }
    }

    private fun analyze(frame: LumaFrame) {
        // 検出は重いので間引く（約4回/秒）。標本追加は0.7秒以上あける。
        if (frame.timestampNs - lastDetectNs < 250_000_000L) return
        lastDetectNs = frame.timestampNs
        if (!OpenCv.ensureInitialized()) return
        val gray = OpenCv.grayOf(frame)
        try {
            val collecting = _state.value.collecting
            synchronized(lock) {
                val canAdd = collecting && frame.timestampNs - lastAddNs > 700_000_000L
                val before = engine.sampleCount
                val s = if (canAdd) engine.addIfDetected(gray) else engine.detect(gray)
                if (canAdd && engine.sampleCount > before) lastAddNs = frame.timestampNs
                val pts = s?.imagePoints.orEmpty().map { (it.x / frame.width).toFloat() to (it.y / frame.height).toFloat() }
                _state.update { it.copy(detected = pts, sampleCount = engine.sampleCount, coverage = engine.coverage) }
            }
        } catch (_: Exception) {
            // 検出失敗はフレーム単位で無視する
        } finally {
            gray.release()
        }
    }

    fun onPreviewAvailable(p: suspend (Size2) -> Surface) {
        provider = p
        if (active) reopen()
    }

    fun onPreviewDestroyed() {
        provider = null
        close()
    }

    fun onResume() {
        active = true
        if (provider != null) reopen()
    }

    fun onPause() {
        active = false
        _state.update { it.copy(collecting = false) }
        close()
    }

    private fun close() {
        openJob?.cancel()
        c.engine.setAnalyzer(null)
        viewModelScope.launch { c.engine.close() }
    }

    fun setDisplayRotation(deg: Int) {
        displayRotationDeg = deg
        c.engine.setDeviceOrientation((360 - deg) % 360)
        updateRotation()
    }

    private fun updateRotation() {
        val lens = _state.value.lensKey?.let { _state.value.report?.lens(it) } ?: return
        _state.update { it.copy(bufferRotation = CoordinateMapper.displayRotation(lens.sensorOrientation, displayRotationDeg)) }
    }

    private fun reopen() {
        val p = provider ?: return
        if (!active) return
        val st = _state.value
        val lens = st.lensKey?.let { st.report?.lens(it) } ?: return
        openJob?.cancel()
        openJob = viewModelScope.launch {
            try {
                val spec = SizeSelector.specFor(lens, CaptureConfig(lensKey = lens.lens.key), analysis = true)
                _state.update { it.copy(spec = spec, error = null) }
                updateRotation()
                c.engine.setAnalyzer(analyzer)
                c.engine.open(spec, CaptureConfig().settings, p)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ErrorReporter.report(e, "calibration.open")
                _state.update { it.copy(error = R.string.calib_error_camera) }
            }
        }
    }

    fun selectLens(key: String) {
        if (key == _state.value.lensKey) return
        resetSamples()
        _state.update { it.copy(lensKey = key) }
        reopen()
    }

    fun setTarget(t: CalibrationTarget) {
        synchronized(lock) { engine = CalibrationEngine(t) }
        _state.update { it.copy(target = t, sampleCount = 0, coverage = 0.0, result = null, collecting = false) }
    }

    fun toggleCollecting() = _state.update { it.copy(collecting = !it.collecting) }

    fun resetSamples() {
        synchronized(lock) { engine.clear() }
        _state.update { it.copy(sampleCount = 0, coverage = 0.0, result = null, collecting = false) }
    }

    fun calibrate() {
        if (_state.value.calibrating) return
        _state.update { it.copy(collecting = false, calibrating = true, result = null, error = null) }
        viewModelScope.launch {
            val r = withContext(Dispatchers.Default) { synchronized(lock) { engine.calibrate() } }
            _state.update { it.copy(calibrating = false, result = r, error = if (r == null) R.string.calib_error_failed else null) }
        }
    }

    fun save(name: String, onDone: () -> Unit) {
        val st = _state.value
        val r = st.result ?: return
        val key = st.lensKey ?: return
        viewModelScope.launch {
            val profile = synchronized(lock) {
                engine.toProfile(r, name, Build.MODEL, key, SensorPixelMode.DEFAULT, c.engine.live.value?.focusDistanceDiopter, System.currentTimeMillis())
            }
            c.repository.saveCalibration(profile)
            _state.update { it.copy(result = null) }
            onDone()
        }
    }

    fun delete(p: CalibrationProfile) = viewModelScope.launch { c.repository.deleteCalibration(p.id) }

    /** 印刷用のボードPNG（300dpi相当）を書き出す。 */
    fun exportBoard(context: Context, uri: Uri, onDone: (Boolean) -> Unit) {
        val target = _state.value.target
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    check(OpenCv.ensureInitialized())
                    val mat = CalibrationEngine.boardImage(target, 300.0 / 25.4)
                    val bmp: Bitmap = OpenCv.toBitmap(mat)
                    mat.release()
                    context.contentResolver.openOutputStream(uri, "w")?.use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    bmp.recycle()
                    true
                }.getOrDefault(false)
            }
            onDone(ok)
        }
    }

}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CalibrationScreen(vm: CalibrationViewModel, onBack: () -> Unit) {
    val st by vm.state.collectAsState()
    val profiles by vm.profiles.collectAsState()
    val ctx = LocalContext.current
    val strings = LocalResources.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val hasPermission = ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, hasPermission) {
        val obs = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_RESUME -> if (hasPermission) vm.onResume()
                Lifecycle.Event.ON_PAUSE -> vm.onPause()
                else -> Unit
            }
        }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs); vm.onPause() }
    }
    val view = LocalView.current
    val configuration = LocalConfiguration.current
    val rotation = remember(configuration) {
        when (view.display?.rotation ?: Surface.ROTATION_0) {
            Surface.ROTATION_90 -> 90
            Surface.ROTATION_180 -> 180
            Surface.ROTATION_270 -> 270
            else -> 0
        }
    }
    LaunchedEffect(rotation) { vm.setDisplayRotation(rotation) }

    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { uri ->
        if (uri != null) vm.exportBoard(ctx, uri) { ok ->
            scope.launch { snackbar.showSnackbar(strings.getString(if (ok) R.string.msg_board_exported else R.string.msg_board_export_failed)) }
        }
    }
    var name by remember { mutableStateOf("") }

    var deleting by remember { mutableStateOf<CalibrationProfile?>(null) }
    val lenses = st.report?.lenses.orEmpty()
    ScreenScaffold(title = stringResource(R.string.nav_calibration), onBack = onBack, snackbar = snackbar) { mod ->
        Column(mod.fillMaxSize().verticalScroll(rememberScrollState()).padding(Spacing.m), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
            ScreenNote(stringResource(R.string.calib_intro))
            SectionCard(stringResource(R.string.calib_step_print)) {
                Text(stringResource(R.string.calib_print_note, "%.0f".format(st.target.squareSizeMm)), style = MaterialTheme.typography.bodyMedium, color = OColors.OnSurfaceVariant)
                FilledTonalButton(onClick = { exporter.launch("calibration_${st.target.type.name.lowercase()}_${st.target.columns}x${st.target.rows}.png") }, shapes = ButtonDefaults.shapes()) {
                    Text(stringResource(R.string.calib_export_board))
                }
            }
            SectionCard(stringResource(R.string.calib_step_shoot)) {
                Text(stringResource(R.string.calib_hint), style = MaterialTheme.typography.bodyMedium, color = OColors.OnSurfaceVariant)
                if (lenses.size > 1) {
                    PickerField(stringResource(R.string.lens), lenses.map { it.lens.key }, st.lensKey, { k -> lenses.firstOrNull { it.lens.key == k }?.let { lensName(it) }.orEmpty() }) { k -> k?.let(vm::selectLens) }
                }
                if (!hasPermission) ProblemCard(stringResource(R.string.permission_camera_title), stringResource(R.string.permission_camera_body))
                else CalibrationPreview(vm, st)
                Text(
                    stringResource(if (st.detected.isNotEmpty()) R.string.calib_board_detected else R.string.calib_board_not_detected),
                    color = if (st.detected.isNotEmpty()) OColors.Matched else OColors.OnSurfaceVariant, style = MaterialTheme.typography.titleSmall,
                )
                WavyProgress(progress = { (st.sampleCount.toFloat() / CalibrationEngine.MIN_SAMPLES).coerceAtMost(1f) }, modifier = Modifier.fillMaxWidth(), moving = st.collecting)
                Text(
                    stringResource(R.string.calib_samples, st.sampleCount, CalibrationEngine.MIN_SAMPLES, (st.coverage * 100).toInt()),
                    style = MaterialTheme.typography.bodyMedium, color = OColors.OnSurfaceVariant,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    Button(onClick = vm::toggleCollecting, enabled = hasPermission && st.spec != null, shapes = ButtonDefaults.shapes()) {
                        Text(stringResource(if (st.collecting) R.string.calib_stop else R.string.calib_collect))
                    }
                    OutlinedButton(onClick = vm::resetSamples, enabled = st.sampleCount > 0, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.calib_reset)) }
                }
            }
            SectionCard(stringResource(R.string.calib_step_run)) {
                Button(onClick = vm::calibrate, enabled = st.sampleCount >= CalibrationEngine.MIN_SAMPLES && !st.calibrating, shapes = ButtonDefaults.shapes()) {
                    Text(stringResource(R.string.calib_run))
                }
                if (st.calibrating) WavyProgress(Modifier.fillMaxWidth())
                st.error?.let { ProblemCard(stringResource(it)) }
                st.result?.let { r ->
                    val good = r.rmsErrorPx <= 1.0
                    Text(stringResource(if (good) R.string.calib_result_good else R.string.calib_rms_high), color = if (good) OColors.Matched else OColors.Adjust, style = MaterialTheme.typography.titleSmall)
                    LabeledValue(stringResource(R.string.calib_result), stringResource(R.string.calib_rms, r.rmsErrorPx, r.sampleCount))
                    TextInput(stringResource(R.string.name), name) { name = it }
                    Button(enabled = name.isNotBlank(), shapes = ButtonDefaults.shapes(), onClick = {
                        vm.save(name.trim()) { scope.launch { snackbar.showSnackbar(strings.getString(R.string.msg_calibration_saved)) } }
                        name = ""
                    }) { Text(stringResource(R.string.action_save)) }
                    val k = r.intrinsics
                    ExpandableCard(stringResource(R.string.calib_values)) {
                        Text("fx %.1f  fy %.1f\ncx %.1f  cy %.1f".format(k.fx, k.fy, k.cx, k.cy), style = MonoValue)
                        Text("dist " + k.distortion.joinToString(" ") { "%.4f".format(it) }, style = MonoValue)
                    }
                }
            }
            TargetEditor(st.target, vm::setTarget)
            SectionCard(stringResource(R.string.calib_profiles)) {
                if (profiles.isEmpty()) Text(stringResource(R.string.calib_profiles_empty), color = OColors.OnSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                profiles.sortedByDescending { it.createdAtEpochMs }.forEach { p ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(p.name, style = MaterialTheme.typography.titleSmall)
                            Text(
                                listOfNotNull(lenses.firstOrNull { it.lens.key == p.lensKey }?.let { lensName(it) }, formatDateTime(p.createdAtEpochMs)).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall, color = OColors.OnSurfaceVariant,
                            )
                        }
                        IconButton(onClick = { deleting = p }) { Icon(Icons.Default.Delete, stringResource(R.string.remove_named, p.name)) }
                    }
                }
            }
        }
    }
    deleting?.let { p ->
        DeleteConfirmDialog(stringResource(R.string.delete_calibration), stringResource(R.string.delete_calibration_body, p.name), onConfirm = { vm.delete(p); deleting = null }, onDismiss = { deleting = null })
    }
}

@Composable
private fun CalibrationPreview(vm: CalibrationViewModel, st: CalibrationUiState) {
    val controller = remember {
        PreviewSurfaceController(onAvailable = { ctl -> vm.onPreviewAvailable { size -> ctl.provide(size) } }, onDestroyed = { vm.onPreviewDestroyed() })
    }
    val oriented = st.spec?.previewSize?.let { if (st.bufferRotation % 180 == 90) it.height.toFloat() / it.width else it.width.toFloat() / it.height } ?: (3f / 4f)
    BoxWithConstraints(Modifier.fillMaxWidth().height(360.dp).background(Color.Black), contentAlignment = Alignment.Center) {
        Box(Modifier.aspectRatio(oriented, matchHeightConstraintsFirst = maxWidth / maxHeight > oriented)) {
            AndroidView(factory = { ctx -> SurfaceView(ctx).apply { holder.addCallback(controller) } }, modifier = Modifier.fillMaxSize())
            Canvas(Modifier.fillMaxSize()) {
                // 3×3 の被覆グリッド
                for (i in 1..2) {
                    drawLine(Color.White.copy(alpha = 0.3f), Offset(size.width * i / 3, 0f), Offset(size.width * i / 3, size.height), 1f)
                    drawLine(Color.White.copy(alpha = 0.3f), Offset(0f, size.height * i / 3), Offset(size.width, size.height * i / 3), 1f)
                }
                st.detected.forEach { (x, y) ->
                    val (dx, dy) = rotateNormalized(x, y, st.bufferRotation)
                    drawCircle(DarkPalette.matched, 4f, Offset(dx * size.width, dy * size.height), style = Stroke(2f))
                }
            }
        }
    }
}

/** センサー向きの正規化座標を表示の向きへ（時計回りに [rotation] 度）回転する。 */
private fun rotateNormalized(x: Float, y: Float, rotation: Int): Pair<Float, Float> = when (((rotation % 360) + 360) % 360) {
    90 -> (1f - y) to x
    180 -> (1f - x) to (1f - y)
    270 -> y to (1f - x)
    else -> x to y
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TargetEditor(t: CalibrationTarget, onChange: (CalibrationTarget) -> Unit) {
    ExpandableCard(stringResource(R.string.calib_target), summary = stringResource(if (t.type == CalibrationSource.CHARUCO) R.string.calib_charuco else R.string.calib_checkerboard) + " ${t.columns} × ${t.rows}") {
        ChoiceSelector(
            listOf(CalibrationSource.CHECKERBOARD, CalibrationSource.CHARUCO), t.type,
            label = { stringResource(if (it == CalibrationSource.CHARUCO) R.string.calib_charuco else R.string.calib_checkerboard) },
            onSelect = { s -> onChange(t.copy(type = s)) },
        )
        Text(stringResource(if (t.type == CalibrationSource.CHARUCO) R.string.calib_grid_squares else R.string.calib_grid_inner), color = OColors.Unknown)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumberField(stringResource(R.string.columns), t.columns.toDouble(), Modifier.weight(1f)) { v -> v?.let { onChange(t.copy(columns = it.toInt().coerceIn(3, 30))) } }
            NumberField(stringResource(R.string.rows), t.rows.toDouble(), Modifier.weight(1f)) { v -> v?.let { onChange(t.copy(rows = it.toInt().coerceIn(3, 30))) } }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumberField(stringResource(R.string.calib_square_mm), t.squareSizeMm, Modifier.weight(1f)) { v -> v?.let { onChange(t.copy(squareSizeMm = it.coerceAtLeast(1.0))) } }
            if (t.type == CalibrationSource.CHARUCO) {
                NumberField(stringResource(R.string.marker_size_mm), t.markerSizeMm, Modifier.weight(1f)) { v ->
                    v?.let { onChange(t.copy(markerSizeMm = it.coerceIn(0.5, t.squareSizeMm * 0.95))) }
                }
            }
        }
        if (t.type == CalibrationSource.CHARUCO) {
            PickerField(stringResource(R.string.dictionary), MarkerDictionary.entries.toList(), t.dictionary, { it.openCvName.removePrefix("DICT_") }) { onChange(t.copy(dictionary = it)) }
        }
    }
}
