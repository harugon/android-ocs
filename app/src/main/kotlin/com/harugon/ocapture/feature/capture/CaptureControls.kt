package com.harugon.ocapture.feature.capture

import android.hardware.camera2.CameraMetadata
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BrightnessMedium
import androidx.compose.material.icons.filled.BurstMode
import androidx.compose.material.icons.filled.Camera
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.harugon.ocapture.R
import com.harugon.ocapture.core.camera.LiveCaptureInfo
import com.harugon.ocapture.core.designsystem.ChoiceSelector
import com.harugon.ocapture.core.designsystem.LabeledSwitch
import com.harugon.ocapture.core.designsystem.LabeledValue
import com.harugon.ocapture.core.designsystem.MonoValue
import com.harugon.ocapture.core.designsystem.OColors
import com.harugon.ocapture.core.designsystem.Spacing
import com.harugon.ocapture.core.model.AlignmentMode
import com.harugon.ocapture.core.model.AspectRatioOption
import com.harugon.ocapture.core.model.AutoShutter
import com.harugon.ocapture.core.model.BracketPlan
import com.harugon.ocapture.core.model.CaptureFormat
import com.harugon.ocapture.core.model.CaptureMode
import com.harugon.ocapture.core.model.ExposureMath
import com.harugon.ocapture.core.model.FocusMode
import com.harugon.ocapture.core.model.LensChoices
import com.harugon.ocapture.core.model.OverlayStyle
import com.harugon.ocapture.core.model.ProcessingModes
import com.harugon.ocapture.core.model.WhiteBalanceMode
import com.harugon.ocapture.ui.label
import com.harugon.ocapture.ui.presetName
import com.harugon.ocapture.ui.lensLabel
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

/** くわしい設定の項目。どれを開けばよいか分かるよう、ふだんの言葉の名前と説明を付ける。 */
private enum class SheetPage(val title: Int, val icon: ImageVector) {
    EXPOSURE(R.string.page_exposure, Icons.Default.BrightnessMedium),
    WB(R.string.page_wb, Icons.Default.Palette),
    FOCUS(R.string.page_focus, Icons.Default.CenterFocusStrong),
    OUTPUT(R.string.page_output, Icons.Default.Camera),
    ALIGN(R.string.page_align, Icons.Default.Layers),
    ASSIST(R.string.page_assist, Icons.Default.GridOn),
    BRACKET(R.string.page_bracket, Icons.Default.BurstMode),
    PRESET(R.string.page_preset, Icons.Default.Bookmark),
}

private const val PAGE_BASIC = -2
private const val PAGE_LIST = -1

/**
 * 撮影の設定（UI-009）。最初はよく使うものだけを出し、残りは「くわしい設定」の一覧から1つずつ開く。
 * 撮影画面にくわしい情報を出しているときは、すぐに一覧から始める。
 */
@Composable
fun CaptureControlsSheet(vm: CaptureViewModel, state: CaptureUiState, live: LiveCaptureInfo?, navigate: (Destination) -> Unit, openTasks: () -> Unit) {
    val settings by vm.appSettings.collectAsState()
    val start = if (settings.detailedCapture) PAGE_LIST else PAGE_BASIC
    var page by rememberSaveable { mutableIntStateOf(start) }
    val back = { page = if (page >= 0) PAGE_LIST else PAGE_BASIC }
    BackHandler(enabled = page != start) { back() }
    Column(Modifier.fillMaxWidth()) {
        if (page != PAGE_BASIC) {
            Row(Modifier.padding(horizontal = Spacing.xs), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = back, shapes = IconButtonDefaults.shapes()) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.action_back)) }
                Text(stringResource(if (page == PAGE_LIST) R.string.settings_more else SheetPage.entries[page].title), style = MaterialTheme.typography.titleMediumEmphasized)
            }
        }
        // 項目を移ったら先頭から見せる
        val scroll = key(page) { rememberScrollState() }
        Column(Modifier.verticalScroll(scroll).padding(horizontal = Spacing.l), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            when (page) {
                PAGE_BASIC -> BasicPage(vm, state, settings.detailedCapture, openMore = { page = PAGE_LIST })
                PAGE_LIST -> PageList(vm, state, settings.detailedCapture, open = { page = it.ordinal }, openTasks = openTasks)
                else -> when (SheetPage.entries[page]) {
                    SheetPage.EXPOSURE -> ExposureTab(vm, state, live)
                    SheetPage.WB -> WhiteBalanceTab(vm, state, live)
                    SheetPage.FOCUS -> FocusTab(vm, state, live)
                    SheetPage.OUTPUT -> OutputTab(vm, state, settings.detailedCapture)
                    SheetPage.ALIGN -> AlignTab(vm, state, navigate)
                    SheetPage.ASSIST -> AssistTab(vm, state, settings.detailedCapture)
                    SheetPage.BRACKET -> BracketTab(vm, state)
                    SheetPage.PRESET -> PresetTab(vm, state, navigate)
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

/** よく使う設定だけのページ。数値や略語は出さない。 */
@Composable
private fun BasicPage(vm: CaptureViewModel, state: CaptureUiState, detailed: Boolean, openMore: () -> Unit) {
    val s = state.config.settings
    val lens = state.lens
    if (state.settingsLocked) Text(stringResource(R.string.basic_locked), style = MaterialTheme.typography.bodyMedium, color = OColors.Adjust)

    // 明るさ
    val range = lens?.evCompensationRange
    if (s.manualExposure) {
        BasicTitle(R.string.basic_brightness) {
            TextButton(onClick = { vm.updateSettings { it.copy(iso = null, exposureTimeNs = null) } }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.basic_back_to_auto)) }
        }
        Text(stringResource(R.string.basic_brightness_fixed), style = MaterialTheme.typography.bodySmall, color = OColors.OnSurfaceVariant)
    } else if (range != null && range.upper > range.lower) {
        BasicTitle(R.string.basic_brightness) {
            if (s.evCompensation != 0) {
                TextButton(onClick = { vm.updateSettings { it.copy(evCompensation = 0) } }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.basic_reset)) }
            }
        }
        val name = stringResource(R.string.basic_brightness)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
            Text(stringResource(R.string.basic_darker), style = MaterialTheme.typography.bodySmall, color = OColors.OnSurfaceVariant)
            Slider(
                value = s.evCompensation.toFloat(), onValueChange = { v -> vm.updateSettings { it.copy(evCompensation = v.roundToInt()) } },
                valueRange = range.lower.toFloat()..range.upper.toFloat(), modifier = Modifier.weight(1f).semantics { contentDescription = name },
            )
            Text(stringResource(R.string.basic_brighter), style = MaterialTheme.typography.bodySmall, color = OColors.OnSurfaceVariant)
        }
    }

    // 色
    BasicTitle(R.string.basic_color)
    ChoiceSelector(
        listOf(true, false), s.whiteBalanceMode == WhiteBalanceMode.AUTO,
        label = { stringResource(if (it) R.string.basic_color_auto else R.string.basic_color_fixed) },
        onSelect = { auto -> if (auto) vm.updateSettings { it.copy(whiteBalanceMode = WhiteBalanceMode.AUTO) } else if (s.whiteBalanceMode == WhiteBalanceMode.AUTO) vm.lockWhiteBalance() },
    )
    Text(stringResource(R.string.basic_color_note), style = MaterialTheme.typography.bodySmall, color = OColors.OnSurfaceVariant)

    // 参考画像の濃さ
    if (state.reference != null) {
        BasicTitle(R.string.basic_reference_opacity)
        val name = stringResource(R.string.basic_reference_opacity)
        Slider(value = state.overlay.opacity, onValueChange = { vm.setOverlay(state.overlay.copy(opacity = it, visible = true)) }, modifier = Modifier.semantics { contentDescription = name })
    }

    // 写真の形
    val assist = state.shownAssist(detailed)
    BasicTitle(R.string.basic_frame)
    ChoiceSelector(
        listOf<AspectRatioOption?>(null) + AspectRatioOption.PRESETS, assist.cropAspect,
        label = { it?.label ?: stringResource(R.string.none) }, onSelect = { vm.setAssist(assist.copy(cropAspect = it)) },
    )
    Text(stringResource(R.string.basic_frame_note), style = MaterialTheme.typography.bodySmall, color = OColors.OnSurfaceVariant)

    HorizontalDivider()
    LabeledSwitch(stringResource(R.string.basic_grid), assist.grid, onChange = { vm.setAssist(assist.copy(grid = it)) }, supporting = stringResource(R.string.basic_grid_note))
    LabeledSwitch(stringResource(R.string.basic_auto_shutter), state.autoShutter != AutoShutter.State.DISABLED, onChange = { vm.toggleAutoShutter() }, supporting = stringResource(R.string.basic_auto_shutter_note))
    HorizontalDivider()
    PageRow(Icons.Default.Tune, stringResource(R.string.settings_more), stringResource(R.string.settings_more_note), openMore)
}

@Composable
private fun BasicTitle(title: Int, action: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(top = Spacing.xs), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(title), style = MaterialTheme.typography.titleSmallEmphasized, modifier = Modifier.weight(1f))
        action()
    }
}

/** くわしい設定の一覧。いまの値を名前の下に出す。 */
@Composable
private fun PageList(vm: CaptureViewModel, state: CaptureUiState, detailed: Boolean, open: (SheetPage) -> Unit, openTasks: () -> Unit) {
    LabeledSwitch(stringResource(R.string.settings_detailed), detailed, onChange = vm::setDetailedCapture, supporting = stringResource(R.string.settings_detailed_note))
    HorizontalDivider()
    Column {
        SheetPage.entries.forEach { p -> PageRow(p.icon, stringResource(p.title), pageSummary(p, state)) { open(p) } }
        PageRow(Icons.AutoMirrored.Filled.FormatListBulleted, stringResource(R.string.nav_sessions), state.session?.name ?: stringResource(R.string.page_tasks_note), openTasks)
    }
}

@Composable
private fun pageSummary(p: SheetPage, state: CaptureUiState): String {
    val s = state.config.settings
    return when (p) {
        SheetPage.EXPOSURE -> if (s.manualExposure) {
            stringResource(R.string.page_exposure_fixed, s.iso ?: 0, ExposureMath.formatShutter(s.exposureTimeNs ?: 0))
        } else if (s.evCompensation != 0) {
            stringResource(R.string.ev_value, s.evCompensation * (state.lens?.evCompensationStep ?: 1.0))
        } else {
            stringResource(R.string.wb_auto)
        }
        SheetPage.WB -> label(s.whiteBalanceMode)
        SheetPage.FOCUS -> label(s.focusMode)
        SheetPage.OUTPUT -> listOf(label(state.config.format), label(state.config.mode)).joinToString("・")
        SheetPage.ALIGN -> state.reference?.name ?: stringResource(R.string.page_align_note)
        SheetPage.ASSIST -> stringResource(R.string.page_assist_note)
        SheetPage.BRACKET -> stringResource(R.string.page_bracket_note)
        SheetPage.PRESET -> listOfNotNull(
            state.preset?.let { presetName(it) },
            if (state.compatibility.isNotEmpty()) stringResource(R.string.compat_warning, state.compatibility.size) else null,
        ).joinToString("・")
    }
}

@Composable
private fun PageRow(icon: ImageVector, title: String, supporting: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(MaterialTheme.shapes.medium).clickable(role = Role.Button, onClick = onClick).padding(vertical = Spacing.s),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.l),
    ) {
        Icon(icon, null, tint = OColors.OnSurfaceVariant)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (supporting.isNotBlank()) Text(supporting, style = MaterialTheme.typography.bodySmall, color = OColors.OnSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = OColors.OnSurfaceVariant)
    }
}

@Composable
private fun SectionTitle(text: String) = Text(text, style = MaterialTheme.typography.titleSmallEmphasized, modifier = Modifier.padding(top = Spacing.xs))

/** 一つだけ選ぶ選択肢。少なく短いものはつながったボタン、多いものはチップで示す。 */
@Composable
private fun <T> ChoiceRow(options: List<T>, selected: T?, label: @Composable (T) -> String, enabled: (T) -> Boolean = { true }, onSelect: (T) -> Unit) =
    ChoiceSelector(options, selected, label, onSelect, enabled = enabled)

@Composable
private fun ExposureTab(vm: CaptureViewModel, state: CaptureUiState, live: LiveCaptureInfo?) {
    val lens = state.lens ?: return
    val s = state.config.settings
    val manual = s.iso != null && s.exposureTimeNs != null
    if (!lens.manualSensor) Text(stringResource(R.string.manual_sensor_unsupported), color = OColors.Adjust)
    LabeledSwitch(stringResource(R.string.manual_exposure), manual, enabled = lens.manualSensor, onChange = { on ->
        vm.updateSettings {
            if (on) it.copy(iso = live?.iso ?: 100, exposureTimeNs = live?.exposureTimeNs ?: 10_000_000L) else it.copy(iso = null, exposureTimeNs = null)
        }
    })
    if (manual) {
        val isoStops = ExposureMath.isoStops(lens.isoRange)
        val shutterStops = ExposureMath.shutterStops(lens.exposureTimeRangeNs)
        SectionTitle(stringResource(R.string.iso_value, s.iso ?: 0))
        if (isoStops.isNotEmpty()) {
            val idx = isoStops.indexOfFirst { it >= (s.iso ?: 0) }.coerceAtLeast(0)
            Slider(value = idx.toFloat(), onValueChange = { v -> vm.updateSettings { it.copy(iso = isoStops[v.roundToInt()]) } },
                valueRange = 0f..(isoStops.size - 1).toFloat(), steps = (isoStops.size - 2).coerceAtLeast(0))
        }
        SectionTitle(stringResource(R.string.shutter_value, ExposureMath.formatShutter(s.exposureTimeNs ?: 0)))
        if (shutterStops.isNotEmpty()) {
            val idx = shutterStops.indexOfFirst { it >= (s.exposureTimeNs ?: 0) }.let { if (it < 0) shutterStops.size - 1 else it }
            Slider(value = idx.toFloat(), onValueChange = { v -> vm.updateSettings { it.copy(exposureTimeNs = shutterStops[v.roundToInt()]) } },
                valueRange = 0f..(shutterStops.size - 1).toFloat(), steps = (shutterStops.size - 2).coerceAtLeast(0))
        }
    } else {
        val range = lens.evCompensationRange
        if (range != null && range.upper > range.lower) {
            val step = lens.evCompensationStep ?: 1.0
            SectionTitle(stringResource(R.string.ev_value, s.evCompensation * step))
            Slider(value = s.evCompensation.toFloat(), onValueChange = { v -> vm.updateSettings { it.copy(evCompensation = v.roundToInt()) } },
                valueRange = range.lower.toFloat()..range.upper.toFloat(), steps = (range.upper - range.lower - 1).coerceAtLeast(0))
        }
        LabeledSwitch(stringResource(R.string.ae_lock), s.aeLock, onChange = { on -> vm.updateSettings { it.copy(aeLock = on) } })
    }
    HorizontalDivider()
    LabeledValue(stringResource(R.string.live_iso), live?.iso?.toString() ?: "—")
    LabeledValue(stringResource(R.string.live_shutter), live?.exposureTimeNs?.let { ExposureMath.formatShutter(it) } ?: "—")
    LabeledValue(stringResource(R.string.live_frame_duration), live?.frameDurationNs?.let { "%.1f ms".format(it / 1e6) } ?: "—")
}

@Composable
private fun WhiteBalanceTab(vm: CaptureViewModel, state: CaptureUiState, live: LiveCaptureInfo?) {
    val s = state.config.settings
    val lens = state.lens ?: return
    ChoiceRow(WhiteBalanceMode.entries, s.whiteBalanceMode, { label(it) },
        enabled = { it == WhiteBalanceMode.AUTO || it == WhiteBalanceMode.LOCKED || lens.manualPostProcessing || it == WhiteBalanceMode.COLOR_TEMPERATURE }) { m ->
        when (m) {
            WhiteBalanceMode.MANUAL_GAINS -> vm.lockWhiteBalance()
            WhiteBalanceMode.COLOR_TEMPERATURE -> vm.updateSettings { it.copy(whiteBalanceMode = m, colorTemperatureK = it.colorTemperatureK ?: 5500) }
            else -> vm.updateSettings { it.copy(whiteBalanceMode = m) }
        }
    }
    if (s.whiteBalanceMode == WhiteBalanceMode.COLOR_TEMPERATURE) {
        val k = s.colorTemperatureK ?: 5500
        SectionTitle(stringResource(R.string.color_temperature_value, k))
        Slider(value = k.toFloat(), onValueChange = { v -> vm.updateSettings { it.copy(colorTemperatureK = (v / 50).roundToInt() * 50) } }, valueRange = 2300f..10000f)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(shapes = ButtonDefaults.shapes(), onClick = vm::lockWhiteBalance) { Text(stringResource(R.string.wb_lock_current)) }
        OutlinedButton(shapes = ButtonDefaults.shapes(), onClick = vm::grayCard, enabled = !state.grayCardPending) { Text(stringResource(R.string.wb_gray_card)) }
    }
    Text(stringResource(R.string.wb_gray_card_hint), style = MaterialTheme.typography.bodySmall)
    HorizontalDivider()
    val g = s.wbGains ?: live?.wbGains
    LabeledValue(stringResource(R.string.wb_gains), g?.let { "R%.2f G%.2f/%.2f B%.2f".format(it.r, it.gEven, it.gOdd, it.b) } ?: "—")
}

@Composable
private fun FocusTab(vm: CaptureViewModel, state: CaptureUiState, live: LiveCaptureInfo?) {
    val s = state.config.settings
    val lens = state.lens ?: return
    val minD = lens.lens.minFocusDistanceDiopter ?: 0f
    val mfAvailable = minD > 0f
    ChoiceRow(FocusMode.entries, s.focusMode, { label(it) }, enabled = { it != FocusMode.MANUAL || mfAvailable }) { m ->
        vm.updateSettings { it.copy(focusMode = m, focusDistanceDiopter = if (m == FocusMode.MANUAL) it.focusDistanceDiopter ?: live?.focusDistanceDiopter ?: 0f else it.focusDistanceDiopter) }
    }
    if (!mfAvailable) Text(stringResource(R.string.mf_unsupported), color = OColors.Adjust)
    if (s.focusMode == FocusMode.MANUAL && mfAvailable) {
        val d = s.focusDistanceDiopter ?: 0f
        SectionTitle(stringResource(R.string.focus_distance_value, ExposureMath.diopterToMm(d)?.let { "%.0f mm".format(it) } ?: "∞", d))
        // ジオプターを対数的に操作しやすくする
        val t = if (minD > 0) (ln(1 + d.toDouble()) / ln(1 + minD.toDouble())).toFloat() else 0f
        Slider(value = t, onValueChange = { v ->
            val nd = ((1 + minD.toDouble()).pow(v.toDouble()) - 1).toFloat().coerceIn(0f, minD)
            vm.updateSettings { it.copy(focusDistanceDiopter = nd) }
        })
        Text(stringResource(R.string.focus_calibration_note, lens.lens.focusDistanceCalibration ?: "—"), style = MaterialTheme.typography.bodySmall)
    }
    Text(stringResource(R.string.tap_to_focus_hint), style = MaterialTheme.typography.bodySmall)
    HorizontalDivider()
    LabeledValue(stringResource(R.string.live_focus), live?.focusDistanceDiopter?.let { "%.2f D".format(it) } ?: "—")
    LabeledValue(stringResource(R.string.live_af_state), live?.afState?.toString() ?: "—")
}

@Composable
private fun OutputTab(vm: CaptureViewModel, state: CaptureUiState, detailed: Boolean) {
    val lens = state.lens
    SectionTitle(stringResource(R.string.lens))
    val choices = remember(state.report) { LensChoices.of(state.backLenses) }
    if (detailed) {
        // 論理カメラと物理カメラを区別して選ぶ
        ChoiceRow(state.backLenses, lens, { lensLabel(it) }) { vm.selectLens(it.lens.key) }
    } else {
        ChoiceRow(choices, choices.firstOrNull { it.contains(state.lensKey) }, { c -> c.zoomText?.let { stringResource(R.string.simple_lens_zoom, it) } ?: lensLabel(c.lens) }) {
            if (!it.contains(state.lensKey)) vm.selectLens(it.lens.lens.key)
        }
        if (choices.size < state.backLenses.size) Text(stringResource(R.string.lens_merged_note), style = MaterialTheme.typography.bodySmall)
    }
    lens ?: return
    SectionTitle(stringResource(R.string.format))
    ChoiceRow(CaptureFormat.entries, state.config.format, { label(it) }, enabled = { !it.needsRaw || lens.rawSupported }) { vm.setFormat(it) }
    SectionTitle(stringResource(R.string.capture_mode))
    ChoiceRow(CaptureMode.entries, state.config.mode, { label(it) },
        enabled = { it != CaptureMode.MAXIMUM_RESOLUTION || lens.ultraHighResolutionSensor }) { vm.setMode(it) }
    SectionTitle(stringResource(R.string.resolution))
    val maxRes = state.config.mode == CaptureMode.MAXIMUM_RESOLUTION
    val sizes = when {
        state.config.format == CaptureFormat.RAW -> if (maxRes) lens.maxResolutionRawSizes else lens.rawSizes
        else -> if (maxRes) lens.maxResolutionJpegSizes else lens.jpegSizes
    }.sortedByDescending { it.pixels }.take(12)
    ChoiceRow(listOf(null) + sizes, state.config.resolution, { it?.let { s -> "${s.width}×${s.height} (%.1fMP)".format(s.megapixels) } ?: stringResource(R.string.resolution_max) }) {
        vm.setResolution(it)
    }
    if (state.config.format.needsJpeg) {
        val q = state.config.settings.jpegQuality
        SectionTitle(stringResource(R.string.jpeg_quality_value, q))
        Slider(value = q.toFloat(), onValueChange = { v -> vm.updateSettings { it.copy(jpegQuality = v.roundToInt()) } }, valueRange = 50f..100f)
    }
    SectionTitle(stringResource(R.string.processing))
    ProcessingRow(stringResource(R.string.noise_reduction), lens.noiseReductionModes, state.config.settings.noiseReductionMode) { m -> vm.updateSettings { it.copy(noiseReductionMode = m) } }
    ProcessingRow(stringResource(R.string.edge_mode), lens.edgeModes, state.config.settings.edgeMode) { m -> vm.updateSettings { it.copy(edgeMode = m) } }
    ProcessingRow(stringResource(R.string.distortion_correction), lens.distortionCorrectionModes, state.config.settings.distortionCorrectionMode) { m -> vm.updateSettings { it.copy(distortionCorrectionMode = m) } }
    if (lens.oisModes.contains(CameraMetadata.LENS_OPTICAL_STABILIZATION_MODE_ON)) {
        LabeledSwitch(stringResource(R.string.ois), state.config.settings.oisEnabled ?: true, onChange = { on -> vm.updateSettings { it.copy(oisEnabled = on) } })
    }
    LabeledSwitch(stringResource(R.string.digital_zoom), state.config.settings.digitalZoomEnabled,
        supporting = stringResource(R.string.digital_zoom_note), onChange = { on -> vm.updateSettings { it.copy(digitalZoomEnabled = on) } })
    if (state.config.settings.digitalZoomEnabled) {
        val r = lens.zoomRatioRange
        val z = state.config.settings.zoomRatio
        SectionTitle(stringResource(R.string.zoom_value, z))
        Slider(value = z, onValueChange = { v -> vm.updateSettings { it.copy(zoomRatio = v) } }, valueRange = 1f..(r?.upper ?: lens.maxDigitalZoom ?: 2f).coerceAtLeast(1.01f))
    }
}

@Composable
private fun ProcessingRow(title: String, modes: List<Int>, selected: Int?, onSelect: (Int?) -> Unit) {
    if (modes.isEmpty()) return
    Text(title, style = MaterialTheme.typography.bodyMedium)
    ChoiceRow(listOf<Int?>(null) + modes, selected, { m ->
        when (m) {
            null -> stringResource(R.string.processing_default)
            ProcessingModes.OFF -> stringResource(R.string.processing_off)
            ProcessingModes.FAST -> stringResource(R.string.processing_fast)
            ProcessingModes.HIGH_QUALITY -> stringResource(R.string.processing_hq)
            else -> m.toString()
        }
    }) { onSelect(it) }
}

@Composable
private fun AlignTab(vm: CaptureViewModel, state: CaptureUiState, navigate: (Destination) -> Unit) {
    val references by vm.references.collectAsState()
    val boards by vm.markerBoards.collectAsState()
    SectionTitle(stringResource(R.string.alignment_modes))
    @OptIn(ExperimentalLayoutApi::class)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        AlignmentMode.entries.forEach { m -> FilterChip(selected = m in state.modes, onClick = { vm.toggleMode(m) }, label = { Text(label(m)) }) }
    }
    if (state.modes.isHybrid) Text(stringResource(R.string.hybrid_active), color = OColors.Primary)
    SectionTitle(stringResource(R.string.reference_image))
    ChoiceRow(listOf(null) + references, state.reference, { it?.name ?: stringResource(R.string.none) }) { vm.selectReference(it) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(shapes = ButtonDefaults.shapes(), onClick = vm::useLastCaptureAsReference, enabled = state.lastCapture != null) { Text(stringResource(R.string.use_last_as_reference)) }
        TextButton(onClick = { navigate(Destination.REFERENCES) }) { Text(stringResource(R.string.manage)) }
    }
    SectionTitle(stringResource(R.string.overlay))
    LabeledSwitch(stringResource(R.string.overlay_visible), state.overlay.visible, onChange = { vm.setOverlay(state.overlay.copy(visible = it)) })
    Text(stringResource(R.string.opacity_value, (state.overlay.opacity * 100).roundToInt()))
    Slider(value = state.overlay.opacity, onValueChange = { vm.setOverlay(state.overlay.copy(opacity = it)) })
    ChoiceRow(OverlayStyle.entries, state.overlay.style, { label(it) }) { vm.setOverlay(state.overlay.copy(style = it)) }
    LabeledSwitch(stringResource(R.string.overlay_blink), state.overlay.blink, onChange = { vm.setOverlay(state.overlay.copy(blink = it)) })
    LabeledSwitch(stringResource(R.string.overlay_reference_only), state.overlay.showReferenceOnly, onChange = { vm.setOverlay(state.overlay.copy(showReferenceOnly = it)) })
    SectionTitle(stringResource(R.string.marker_board))
    ChoiceRow(listOf(null) + boards, state.markerBoard, { it?.name ?: stringResource(R.string.none) }) { vm.selectMarkerBoard(it) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(shapes = ButtonDefaults.shapes(), onClick = vm::registerBasePose, enabled = state.analysis?.pose != null) { Text(stringResource(R.string.register_base_pose)) }
        TextButton(onClick = { navigate(Destination.MARKER_BOARDS) }) { Text(stringResource(R.string.manage)) }
    }
    LabeledValue(stringResource(R.string.base_pose), state.targetPose?.let { "%.0f mm".format(it.distanceMm) } ?: stringResource(R.string.not_set))
    LabeledValue(stringResource(R.string.calibration), state.calibration?.name ?: stringResource(R.string.calibration_characteristics))
}

@Composable
private fun AssistTab(vm: CaptureViewModel, state: CaptureUiState, detailed: Boolean) {
    val a = state.shownAssist(detailed)
    val settings by vm.appSettings.collectAsState()
    LabeledSwitch(stringResource(R.string.analysis_enabled), settings.analysisEnabled, onChange = vm::setAnalysisEnabled)
    LabeledSwitch(stringResource(R.string.grid), a.grid, onChange = { vm.setAssist(a.copy(grid = it)) })
    LabeledSwitch(stringResource(R.string.composition_guide), a.compositionGuide, onChange = { vm.setAssist(a.copy(compositionGuide = it)) })
    LabeledSwitch(stringResource(R.string.center_lines), a.centerLines, onChange = { vm.setAssist(a.copy(centerLines = it)) })
    LabeledSwitch(stringResource(R.string.safe_area), a.safeArea, onChange = { vm.setAssist(a.copy(safeArea = it)) })
    LabeledSwitch(stringResource(R.string.level), a.level, onChange = { vm.setAssist(a.copy(level = it)) })
    LabeledSwitch(stringResource(R.string.histogram), a.histogram, onChange = { vm.setAssist(a.copy(histogram = it)) })
    LabeledSwitch(stringResource(R.string.rgb_histogram), a.rgbHistogram, onChange = { vm.setAssist(a.copy(rgbHistogram = it)) })
    LabeledSwitch(stringResource(R.string.zebra), a.zebra, onChange = { vm.setAssist(a.copy(zebra = it)) })
    if (a.zebra) {
        Text(stringResource(R.string.zebra_threshold_value, (a.zebraThreshold * 100).roundToInt()))
        Slider(value = a.zebraThreshold, onValueChange = { vm.setAssist(a.copy(zebraThreshold = it)) }, valueRange = 0.7f..1f)
    }
    LabeledSwitch(stringResource(R.string.focus_peaking), a.focusPeaking, onChange = { vm.setAssist(a.copy(focusPeaking = it)) })
    SectionTitle(stringResource(R.string.crop_frame))
    ChoiceRow(listOf<AspectRatioOption?>(null) + AspectRatioOption.PRESETS, a.cropAspect, { it?.label ?: stringResource(R.string.none) }) { vm.setAssist(a.copy(cropAspect = it)) }
    state.analysis?.let { r ->
        if (a.histogram) r.lumaHistogram?.let { Histogram(listOf(it to OColors.Primary)) }
        if (a.rgbHistogram) r.rgbHistogram?.let { (rr, gg, bb) ->
            Histogram(listOf(rr to androidx.compose.ui.graphics.Color.Red, gg to androidx.compose.ui.graphics.Color.Green, bb to androidx.compose.ui.graphics.Color.Blue))
        }
        Text(stringResource(R.string.analysis_time, r.processingMs), style = MonoValue)
    }
    state.quality?.let { q ->
        SectionTitle(stringResource(R.string.quality))
        q.checks.forEach { c -> LabeledValue(label(c.kind), label(c.state) + (c.value?.let { " (%.2f)".format(it) } ?: "")) }
    }
}

@Composable
fun Histogram(series: List<Pair<IntArray, androidx.compose.ui.graphics.Color>>) {
    androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(72.dp)) {
        series.forEach { (h, c) ->
            val max = (h.maxOrNull() ?: 1).coerceAtLeast(1)
            val w = size.width / h.size
            h.forEachIndexed { i, v ->
                val bh = size.height * v / max
                drawRect(c.copy(alpha = 0.55f), androidx.compose.ui.geometry.Offset(i * w, size.height - bh), androidx.compose.ui.geometry.Size(w, bh))
            }
        }
    }
}

@Composable
private fun BracketTab(vm: CaptureViewModel, state: CaptureUiState) {
    val lens = state.lens ?: return
    var focusSteps by remember { mutableIntStateOf(7) }
    var evStops by remember { mutableStateOf(1.0f) }
    var evFrames by remember { mutableIntStateOf(3) }
    var burst by remember { mutableIntStateOf(5) }
    Text(stringResource(R.string.bracket_note), style = MaterialTheme.typography.bodySmall)
    SectionTitle(stringResource(R.string.focus_bracket))
    val minD = lens.lens.minFocusDistanceDiopter ?: 0f
    if (minD <= 0f) Text(stringResource(R.string.mf_unsupported), color = OColors.Adjust) else {
        val live = vm.live.collectAsState().value
        val center = state.config.settings.focusDistanceDiopter ?: live?.focusDistanceDiopter ?: (minD / 2)
        var span by remember { mutableStateOf((minD / 4).coerceAtLeast(0.2f)) }
        Text(stringResource(R.string.focus_bracket_range, (center + span / 2).coerceAtMost(minD), (center - span / 2).coerceAtLeast(0f), focusSteps))
        Slider(value = span, onValueChange = { span = it }, valueRange = 0.05f..minD.coerceAtLeast(0.1f))
        Slider(value = focusSteps.toFloat(), onValueChange = { focusSteps = it.roundToInt() }, valueRange = 3f..15f, steps = 11)
        Button(shapes = ButtonDefaults.shapes(), enabled = !state.capturing, onClick = {
            vm.bracket(BracketPlan.focusRange((center + span / 2).coerceAtMost(minD), (center - span / 2).coerceAtLeast(0f), focusSteps))
        }) { Text(stringResource(R.string.start_focus_bracket)) }
    }
    SectionTitle(stringResource(R.string.exposure_bracket))
    Text(stringResource(R.string.exposure_bracket_value, evFrames, evStops))
    Slider(value = evStops, onValueChange = { evStops = (it * 3).roundToInt() / 3f }, valueRange = 0.33f..3f)
    ChoiceRow(listOf(3, 5, 7, 9), evFrames, { it.toString() }) { evFrames = it }
    Button(shapes = ButtonDefaults.shapes(), enabled = !state.capturing && lens.manualSensor, onClick = { vm.bracket(BracketPlan.exposure(evStops.toDouble(), evFrames)) }) {
        Text(stringResource(R.string.start_exposure_bracket))
    }
    SectionTitle(stringResource(R.string.burst))
    ChoiceRow(listOf(3, 5, 8, 12), burst, { it.toString() }) { burst = it }
    Button(shapes = ButtonDefaults.shapes(), enabled = !state.capturing, onClick = { vm.bracket(BracketPlan.Burst(burst)) }) { Text(stringResource(R.string.start_burst)) }
}

@Composable
private fun PresetTab(vm: CaptureViewModel, state: CaptureUiState, navigate: (Destination) -> Unit) {
    val presets by vm.presets.collectAsState()
    var name by remember { mutableStateOf("") }
    SectionTitle(stringResource(R.string.presets))
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        presets.forEach { p -> FilterChip(selected = p.id == state.preset?.id, onClick = { vm.applyPreset(p) }, label = { Text(presetName(p)) }) }
    }
    state.preset?.let { p ->
        if (p.instructions.isNotBlank()) Text(p.instructions, style = MaterialTheme.typography.bodySmall)
        if (p.lightingNote.isNotBlank()) Text(stringResource(R.string.lighting_note, p.lightingNote), style = MaterialTheme.typography.bodySmall)
    }
    if (state.compatibility.isNotEmpty()) {
        SectionTitle(stringResource(R.string.compatibility_issues))
        state.compatibility.forEach { i -> LabeledValue(label(i.kind), "${i.expected ?: "—"} → ${i.actual ?: "—"}") }
        Text(stringResource(R.string.compatibility_no_auto_change), style = MaterialTheme.typography.bodySmall, color = OColors.Adjust)
    }
    HorizontalDivider()
    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text(stringResource(R.string.preset_name)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(shapes = ButtonDefaults.shapes(), enabled = name.isNotBlank(), onClick = { vm.saveAsPreset(name.trim()); name = "" }) { Text(stringResource(R.string.save_current_as_preset)) }
        TextButton(onClick = { navigate(Destination.PRESETS) }) { Text(stringResource(R.string.manage)) }
    }
}
