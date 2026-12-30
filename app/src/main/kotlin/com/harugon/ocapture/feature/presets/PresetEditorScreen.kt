package com.harugon.ocapture.feature.presets

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.harugon.ocapture.R
import com.harugon.ocapture.core.designsystem.BadgeShape
import com.harugon.ocapture.core.designsystem.ChoiceSelector
import com.harugon.ocapture.core.designsystem.ExpandableCard
import com.harugon.ocapture.core.designsystem.LabeledSwitch
import com.harugon.ocapture.core.designsystem.LabeledValue
import com.harugon.ocapture.core.designsystem.OColors
import com.harugon.ocapture.core.designsystem.ScreenNote
import com.harugon.ocapture.core.designsystem.SectionCard
import com.harugon.ocapture.core.designsystem.Spacing
import com.harugon.ocapture.core.model.AlignmentMode
import com.harugon.ocapture.core.model.AspectRatioOption
import com.harugon.ocapture.core.model.CaptureFormat
import com.harugon.ocapture.core.model.CaptureMode
import com.harugon.ocapture.core.model.CapturePreset
import com.harugon.ocapture.core.model.FeatureAlgorithm
import com.harugon.ocapture.core.model.FocusMode
import com.harugon.ocapture.core.model.MatchEvaluator
import com.harugon.ocapture.core.model.MatchItemKind
import com.harugon.ocapture.core.model.OverlayStyle
import com.harugon.ocapture.core.model.SensorPixelMode
import com.harugon.ocapture.core.model.Size2
import com.harugon.ocapture.core.model.TransformModel
import com.harugon.ocapture.core.model.WhiteBalanceMode
import com.harugon.ocapture.ui.DiscardChangesDialog
import com.harugon.ocapture.ui.NumberField
import com.harugon.ocapture.ui.PickerField
import com.harugon.ocapture.ui.ProblemCard
import com.harugon.ocapture.ui.ScreenScaffold
import com.harugon.ocapture.ui.TextInput
import com.harugon.ocapture.ui.label
import com.harugon.ocapture.ui.lensName
import com.harugon.ocapture.ui.presetInstructions
import com.harugon.ocapture.ui.presetName
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** 一つだけ選ぶ選択肢。少なく短いものはつながったボタン、多いものはチップで示す。 */
@Composable
private fun <T> Choice(options: List<T>, selected: T?, text: @Composable (T) -> String, onSelect: (T) -> Unit) =
    ChoiceSelector(options, selected, text, onSelect)

/** プリセット編集（10.2節の全項目）。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PresetEditorScreen(vm: PresetsViewModel, presetId: String, onBack: () -> Unit, onUse: () -> Unit, openCopy: (String) -> Unit) {
    val newName = stringResource(R.string.new_preset_name)
    var draft by remember { mutableStateOf<CapturePreset?>(null) }
    var saved by remember { mutableStateOf<CapturePreset?>(null) }
    var errors by remember { mutableStateOf<List<String>>(emptyList()) }
    var confirmDiscard by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(presetId) {
        if (draft == null) {
            draft = if (presetId == "new") vm.newPreset(newName) else vm.preset(presetId)
            saved = draft
        }
    }
    val references by vm.references.collectAsState()
    val boards by vm.boards.collectAsState()
    val calibrations by vm.calibrations.collectAsState()
    val report by vm.report.collectAsState()
    val p = draft
    val changed = p != saved || presetId == "new"
    val leave = { if (p != null && p != saved) confirmDiscard = true else onBack() }
    BackHandler(enabled = p != null && p != saved) { confirmDiscard = true }
    if (confirmDiscard) DiscardChangesDialog(onDiscard = { confirmDiscard = false; onBack() }, onDismiss = { confirmDiscard = false })
    ScreenScaffold(
        compact = true,
        title = p?.let { presetName(it) }.orEmpty(),
        onBack = leave,
        actions = {
            if (p != null && !p.builtIn) {
                TextButton(enabled = changed && p.name.isNotBlank(), onClick = {
                    scope.launch {
                        errors = vm.save(p)
                        if (errors.isEmpty()) onBack()
                    }
                }) { Text(stringResource(R.string.action_save)) }
            }
        },
    ) { mod ->
        if (p == null) return@ScreenScaffold
        if (p.builtIn) {
            BuiltInPresetView(p, mod, onUse = { vm.use(p); onUse() }, onCopy = { name, about -> vm.duplicate(p, name, about, openCopy) })
            return@ScreenScaffold
        }
        fun set(transform: (CapturePreset) -> CapturePreset) { draft = transform(p) }
        val cap = p.capture
        val s = cap.settings
        Column(mod.fillMaxSize().verticalScroll(rememberScrollState()).padding(Spacing.m), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
            if (errors.isNotEmpty()) ProblemCard(stringResource(R.string.preset_invalid), errors.map { stringResource(presetProblem(it)) }.distinct().joinToString("\n"))
            SectionCard {
                TextInput(stringResource(R.string.preset_name), p.name) { v -> set { it.copy(name = v) } }
                if (p.name.isBlank()) Text(stringResource(R.string.name_required), color = OColors.Error, style = MaterialTheme.typography.bodySmall)
                TextInput(stringResource(R.string.instructions_optional), p.instructions, singleLine = false) { v -> set { it.copy(instructions = v) } }
                PickerField(stringResource(R.string.reference_image), listOf<String?>(null) + references.map { it.id }, p.referenceImageId,
                    { id -> id?.let { i -> references.firstOrNull { it.id == i }?.name ?: i } ?: stringResource(R.string.none) }) { id ->
                    set { it.copy(referenceImageId = id, featureSetId = references.firstOrNull { r -> r.id == id }?.featureSetId, anchors = references.firstOrNull { r -> r.id == id }?.anchors ?: it.anchors) }
                }
                PickerField(stringResource(R.string.lens), listOf<String?>(null) + report?.backLenses.orEmpty().map { it.lens.key }, cap.lensKey, { k ->
                    k?.let { key -> report?.lens(key)?.let { lensName(it) } ?: key } ?: stringResource(R.string.lens_any)
                }) { k -> set { it.copy(capture = it.capture.copy(lensKey = k)) } }
            }
            ScreenNote(stringResource(R.string.preset_more_note))
            ExpandableCard(stringResource(R.string.page_output), summary = listOf(label(cap.mode), label(cap.format)).joinToString(" · ")) {
                Text(stringResource(R.string.capture_mode), style = MaterialTheme.typography.labelLarge)
                Choice(CaptureMode.entries, cap.mode, { label(it) }) { m ->
                    set { it.copy(capture = it.capture.copy(mode = m, sensorPixelMode = if (m == CaptureMode.MAXIMUM_RESOLUTION) SensorPixelMode.MAXIMUM_RESOLUTION else SensorPixelMode.DEFAULT)) }
                }
                Text(stringResource(R.string.format), style = MaterialTheme.typography.labelLarge)
                Choice(CaptureFormat.entries, cap.format, { label(it) }) { f -> set { it.copy(capture = it.capture.copy(format = f)) } }
                TextInput(stringResource(R.string.resolution_wxh), cap.resolution?.let { "${it.width}x${it.height}" } ?: "") { v ->
                    set { it.copy(capture = it.capture.copy(resolution = Size2.parse(v))) }
                }
                Text(stringResource(R.string.jpeg_quality_value, s.jpegQuality))
                Slider(s.jpegQuality.toFloat(), { v -> set { it.copy(capture = it.capture.copy(settings = it.capture.settings.copy(jpegQuality = v.roundToInt()))) } }, valueRange = 50f..100f)
            }
            ExpandableCard(stringResource(R.string.preset_exposure), summary = listOf(label(s.whiteBalanceMode), label(s.focusMode)).joinToString(" · ")) {
                NumberField(stringResource(R.string.iso_manual), s.iso?.toDouble(), allowEmpty = true) { v -> set { it.copy(capture = it.capture.copy(settings = it.capture.settings.copy(iso = v?.toInt()))) } }
                NumberField(stringResource(R.string.shutter_manual_ms), s.exposureTimeNs?.let { it / 1e6 }, allowEmpty = true) { v ->
                    set { it.copy(capture = it.capture.copy(settings = it.capture.settings.copy(exposureTimeNs = v?.let { ms -> (ms * 1e6).toLong() }))) }
                }
                NumberField(stringResource(R.string.ev_steps), s.evCompensation.toDouble()) { v -> set { it.copy(capture = it.capture.copy(settings = it.capture.settings.copy(evCompensation = v?.toInt() ?: 0))) } }
                Text(stringResource(R.string.tab_wb), style = MaterialTheme.typography.labelLarge)
                Choice(WhiteBalanceMode.entries, s.whiteBalanceMode, { label(it) }) { m -> set { it.copy(capture = it.capture.copy(settings = it.capture.settings.copy(whiteBalanceMode = m))) } }
                if (s.whiteBalanceMode == WhiteBalanceMode.COLOR_TEMPERATURE) {
                    NumberField(stringResource(R.string.color_temperature_k), s.colorTemperatureK?.toDouble(), allowEmpty = true) { v ->
                        set { it.copy(capture = it.capture.copy(settings = it.capture.settings.copy(colorTemperatureK = v?.toInt()))) }
                    }
                }
                Text(stringResource(R.string.tab_focus), style = MaterialTheme.typography.labelLarge)
                Choice(FocusMode.entries, s.focusMode, { label(it) }) { m -> set { it.copy(capture = it.capture.copy(settings = it.capture.settings.copy(focusMode = m))) } }
                if (s.focusMode == FocusMode.MANUAL) {
                    NumberField(stringResource(R.string.focus_diopter), s.focusDistanceDiopter?.toDouble(), allowEmpty = true) { v ->
                        set { it.copy(capture = it.capture.copy(settings = it.capture.settings.copy(focusDistanceDiopter = v?.toFloat()))) }
                    }
                }
            }
            ExpandableCard(stringResource(R.string.tab_align), summary = p.alignment.enabled.map { label(it) }.joinToString("・")) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AlignmentMode.entries.forEach { m -> FilterChip(selected = m in p.alignment, onClick = { set { it.copy(alignment = it.alignment.toggle(m)) } }, label = { Text(label(m)) }) }
                }
                PickerField(stringResource(R.string.marker_board), listOf(null) + boards, p.markerBoard, { it?.name ?: stringResource(R.string.none) }) { b -> set { it.copy(markerBoard = b) } }
                PickerField(stringResource(R.string.calibration), listOf<String?>(null) + calibrations.map { it.id }, p.calibrationProfileId,
                    { id -> id?.let { i -> calibrations.firstOrNull { it.id == i }?.name ?: i } ?: stringResource(R.string.calibration_auto) }) { id ->
                    set { it.copy(calibrationProfileId = id) }
                }
                LabeledValue(stringResource(R.string.base_pose), p.referencePose?.let { "%.0f mm".format(it.distanceMm) } ?: stringResource(R.string.not_set))
                if (p.referencePose != null) TextButton(onClick = { set { it.copy(referencePose = null) } }) { Text(stringResource(R.string.clear_base_pose)) }
                NumberField(stringResource(R.string.shooting_distance_mm), p.shootingDistanceMm, allowEmpty = true) { v -> set { it.copy(shootingDistanceMm = v) } }
                LabeledSwitch(stringResource(R.string.auto_shutter_allowed), p.autoShutter, onChange = { v -> set { it.copy(autoShutter = v) } })
            }
            ExpandableCard(stringResource(R.string.preset_overlay), summary = stringResource(R.string.opacity_value, (p.overlay.opacity * 100).roundToInt())) {
                LabeledSwitch(stringResource(R.string.overlay_visible), p.overlay.visible, onChange = { v -> set { it.copy(overlay = it.overlay.copy(visible = v)) } })
                Text(stringResource(R.string.opacity_value, (p.overlay.opacity * 100).roundToInt()))
                Slider(p.overlay.opacity, { v -> set { it.copy(overlay = it.overlay.copy(opacity = v)) } })
                Choice(OverlayStyle.entries, p.overlay.style, { label(it) }) { v -> set { it.copy(overlay = it.overlay.copy(style = v)) } }
                LabeledSwitch(stringResource(R.string.overlay_blink), p.overlay.blink, onChange = { v -> set { it.copy(overlay = it.overlay.copy(blink = v)) } })
            }
            ExpandableCard(stringResource(R.string.feature_params)) {
                Choice(FeatureAlgorithm.entries, p.featureParams.algorithm, { it.name }) { v -> set { it.copy(featureParams = it.featureParams.copy(algorithm = v)) } }
                Choice(TransformModel.entries, p.featureParams.transformModel, { it.name }) { v -> set { it.copy(featureParams = it.featureParams.copy(transformModel = v)) } }
                NumberField(stringResource(R.string.max_features), p.featureParams.maxFeatures.toDouble()) { v -> v?.let { n -> set { it.copy(featureParams = it.featureParams.copy(maxFeatures = n.toInt())) } } }
                NumberField(stringResource(R.string.ratio_test), p.featureParams.ratioTest.toDouble()) { v -> v?.let { n -> set { it.copy(featureParams = it.featureParams.copy(ratioTest = n.toFloat())) } } }
                NumberField(stringResource(R.string.ransac_px), p.featureParams.ransacThresholdPx) { v -> v?.let { n -> set { it.copy(featureParams = it.featureParams.copy(ransacThresholdPx = n)) } } }
            }
            ToleranceEditor(p) { draft = it }
            ExpandableCard(stringResource(R.string.required_items)) {
                val effective = p.effectiveRequired()
                LabeledSwitch(stringResource(R.string.required_default), p.requiredItems == null, onChange = { d ->
                    set { it.copy(requiredItems = if (d) null else MatchEvaluator.defaultRequired(it.alignment, it.capture.mode == CaptureMode.PRECISION)) }
                })
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MatchItemKind.entries.forEach { k ->
                        FilterChip(selected = k in effective, enabled = p.requiredItems != null, onClick = {
                            set { it.copy(requiredItems = (it.requiredItems ?: effective).let { r -> if (k in r) r - k else r + k }) }
                        }, label = { Text(label(k)) })
                    }
                }
            }
            ExpandableCard(stringResource(R.string.quality)) {
                val q = p.quality
                NumberField(stringResource(R.string.q_min_sharpness), q.minSharpness) { v -> v?.let { n -> set { it.copy(quality = it.quality.copy(minSharpness = n)) } } }
                NumberField(stringResource(R.string.q_min_relative_sharpness), q.minRelativeSharpness) { v -> v?.let { n -> set { it.copy(quality = it.quality.copy(minRelativeSharpness = n)) } } }
                NumberField(stringResource(R.string.q_highlight), q.maxHighlightClipPercent) { v -> v?.let { n -> set { it.copy(quality = it.quality.copy(maxHighlightClipPercent = n)) } } }
                NumberField(stringResource(R.string.q_shadow), q.maxShadowClipPercent) { v -> v?.let { n -> set { it.copy(quality = it.quality.copy(maxShadowClipPercent = n)) } } }
                NumberField(stringResource(R.string.q_min_luma), q.minMeanLuminance) { v -> v?.let { n -> set { it.copy(quality = it.quality.copy(minMeanLuminance = n)) } } }
                NumberField(stringResource(R.string.q_max_luma), q.maxMeanLuminance) { v -> v?.let { n -> set { it.copy(quality = it.quality.copy(maxMeanLuminance = n)) } } }
                NumberField(stringResource(R.string.q_specular), q.maxSpecularPercent) { v -> v?.let { n -> set { it.copy(quality = it.quality.copy(maxSpecularPercent = n)) } } }
                NumberField(stringResource(R.string.q_motion), q.maxMotionBlurRad) { v -> v?.let { n -> set { it.copy(quality = it.quality.copy(maxMotionBlurRad = n)) } } }
            }
            ExpandableCard(stringResource(R.string.page_assist)) {
                val a = p.assist
                LabeledSwitch(stringResource(R.string.grid), a.grid, onChange = { v -> set { it.copy(assist = it.assist.copy(grid = v)) } })
                LabeledSwitch(stringResource(R.string.center_lines), a.centerLines, onChange = { v -> set { it.copy(assist = it.assist.copy(centerLines = v)) } })
                LabeledSwitch(stringResource(R.string.safe_area), a.safeArea, onChange = { v -> set { it.copy(assist = it.assist.copy(safeArea = v)) } })
                LabeledSwitch(stringResource(R.string.level), a.level, onChange = { v -> set { it.copy(assist = it.assist.copy(level = v)) } })
                LabeledSwitch(stringResource(R.string.histogram), a.histogram, onChange = { v -> set { it.copy(assist = it.assist.copy(histogram = v)) } })
                LabeledSwitch(stringResource(R.string.zebra), a.zebra, onChange = { v -> set { it.copy(assist = it.assist.copy(zebra = v)) } })
                LabeledSwitch(stringResource(R.string.focus_peaking), a.focusPeaking, onChange = { v -> set { it.copy(assist = it.assist.copy(focusPeaking = v)) } })
                Choice(listOf<AspectRatioOption?>(null) + AspectRatioOption.PRESETS, a.cropAspect, { it?.label ?: stringResource(R.string.none) }) { v -> set { it.copy(assist = it.assist.copy(cropAspect = v)) } }
            }
            val issues = vm.compatibility(p)
            if (issues.isNotEmpty()) SectionCard(stringResource(R.string.compatibility_issues)) {
                issues.forEach { i -> LabeledValue(label(i.kind), "${i.expected ?: "—"} → ${i.actual ?: "—"}") }
            }
            ExpandableCard(stringResource(R.string.preset_notes)) {
                TextInput(stringResource(R.string.description), p.description, singleLine = false) { v -> set { it.copy(description = v) } }
                TextInput(stringResource(R.string.lighting), p.lightingNote, singleLine = false) { v -> set { it.copy(lightingNote = v) } }
                TextInput(stringResource(R.string.tags), p.tags.joinToString(", ")) { v -> set { it.copy(tags = v.split(",").map { t -> t.trim() }.filter { t -> t.isNotEmpty() }) } }
                LabeledValue("ID", p.id)
            }
            Spacer(Modifier.height(Spacing.l))
        }
    }
}

@Composable
private fun ToleranceEditor(p: CapturePreset, onChange: (CapturePreset) -> Unit) {
    val t = p.tolerance
    fun upd(f: (com.harugon.ocapture.core.model.Tolerance) -> com.harugon.ocapture.core.model.Tolerance) = onChange(p.copy(tolerance = f(t)))
    ExpandableCard(stringResource(R.string.tolerance)) {
        NumberField(stringResource(R.string.tol_xy_mm), t.positionXYMm) { v -> v?.let { n -> upd { it.copy(positionXYMm = n) } } }
        NumberField(stringResource(R.string.tol_z_mm), t.positionZMm) { v -> v?.let { n -> upd { it.copy(positionZMm = n) } } }
        NumberField(stringResource(R.string.tol_pitch), t.pitchDeg) { v -> v?.let { n -> upd { it.copy(pitchDeg = n) } } }
        NumberField(stringResource(R.string.tol_yaw), t.yawDeg) { v -> v?.let { n -> upd { it.copy(yawDeg = n) } } }
        NumberField(stringResource(R.string.tol_roll), t.rollDeg) { v -> v?.let { n -> upd { it.copy(rollDeg = n) } } }
        NumberField(stringResource(R.string.tol_scale), t.scalePercent) { v -> v?.let { n -> upd { it.copy(scalePercent = n) } } }
        NumberField(stringResource(R.string.tol_composition), t.compositionShiftPercent) { v -> v?.let { n -> upd { it.copy(compositionShiftPercent = n) } } }
        NumberField(stringResource(R.string.tol_image_rotation), t.imageRotationDeg) { v -> v?.let { n -> upd { it.copy(imageRotationDeg = n) } } }
        NumberField(stringResource(R.string.tol_min_inliers), t.minInliers.toDouble()) { v -> v?.let { n -> upd { it.copy(minInliers = n.toInt()) } } }
        NumberField(stringResource(R.string.tol_min_inlier_ratio), t.minInlierRatio) { v -> v?.let { n -> upd { it.copy(minInlierRatio = n) } } }
        NumberField(stringResource(R.string.tol_reprojection), t.maxReprojectionErrorPx) { v -> v?.let { n -> upd { it.copy(maxReprojectionErrorPx = n) } } }
        NumberField(stringResource(R.string.tol_anchor), t.anchorErrorPercent) { v -> v?.let { n -> upd { it.copy(anchorErrorPercent = n) } } }
        NumberField(stringResource(R.string.tol_exposure), t.exposureEv) { v -> v?.let { n -> upd { it.copy(exposureEv = n) } } }
        NumberField(stringResource(R.string.tol_still_ms), t.stillDurationMs.toDouble()) { v -> v?.let { n -> upd { it.copy(stillDurationMs = n.toLong()) } } }
        NumberField(stringResource(R.string.tol_min_confidence), t.minConfidence) { v -> v?.let { n -> upd { it.copy(minConfidence = n) } } }
    }
}

/** 標準の撮り方の中身。直接は変えられないので、使うか、複製して自分用に変えるかを選んでもらう。 */
@Composable
private fun BuiltInPresetView(p: CapturePreset, modifier: Modifier, onUse: () -> Unit, onCopy: (String, String) -> Unit) {
    val copyName = stringResource(R.string.copy_name, presetName(p))
    val about = presetInstructions(p)
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(Spacing.m), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
        SectionCard(presetName(p), icon = Icons.Default.Star, iconShape = BadgeShape.Sunny, subtitle = stringResource(R.string.presets_builtin)) {
            Text(about, style = MaterialTheme.typography.bodyLarge)
            LabeledValue(stringResource(R.string.capture_mode), label(p.capture.mode))
            LabeledValue(stringResource(R.string.format), label(p.capture.format))
            LabeledValue(stringResource(R.string.tab_align), p.alignment.enabled.map { label(it) }.joinToString("・"))
        }
        Button(onClick = onUse, shapes = ButtonDefaults.shapes(), modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.preset_use)) }
        OutlinedButton(onClick = { onCopy(copyName, about) }, shapes = ButtonDefaults.shapes(), modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.preset_copy_edit)) }
        ScreenNote(stringResource(R.string.builtin_edit_note))
    }
}

/** 確認で見つかった問題（内部の英語）を、どの欄を直せばよいかの案内にする。 */
private fun presetProblem(error: String): Int = when {
    error.startsWith("name") -> R.string.name_required
    error.startsWith("iso") || error.startsWith("exposureTimeNs") || error.startsWith("focusDistance") -> R.string.preset_problem_exposure
    error.startsWith("tolerance") -> R.string.preset_problem_tolerance
    error.startsWith("marker") -> R.string.preset_problem_board
    else -> R.string.preset_problem_other
}
