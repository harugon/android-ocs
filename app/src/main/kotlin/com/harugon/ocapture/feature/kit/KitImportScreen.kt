package com.harugon.ocapture.feature.kit

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MoveToInbox
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.harugon.ocapture.R
import com.harugon.ocapture.core.designsystem.BadgeShape
import com.harugon.ocapture.core.designsystem.BusyIndicator
import com.harugon.ocapture.core.designsystem.EmptyState
import com.harugon.ocapture.core.designsystem.LabeledValue
import com.harugon.ocapture.core.designsystem.OColors
import com.harugon.ocapture.core.designsystem.SectionCard
import com.harugon.ocapture.core.designsystem.Spacing
import com.harugon.ocapture.core.model.KitPlan
import com.harugon.ocapture.core.model.KitPresetPolicy
import com.harugon.ocapture.core.model.KitProblem
import com.harugon.ocapture.core.model.KitProblemKind
import com.harugon.ocapture.core.model.KitTaskTarget
import com.harugon.ocapture.ui.ScreenScaffold

/** 参考画像・プリセット・タスクをまとめて読み込む画面（11.6節）。開くとすぐにファイル選択を出す。 */
@Composable
fun KitImportScreen(vm: KitImportViewModel, onBack: () -> Unit, openSession: (String) -> Unit) {
    val state by vm.state.collectAsState()
    val ctx = LocalContext.current
    val fallbackName = stringResource(R.string.imported_session_name)
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { vm.open(ctx, it, fallbackName) } }
    val pick = { picker.launch(KIT_MIME_TYPES) }
    var asked by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!asked) {
            asked = true
            pick()
        }
    }
    val busy = state is KitImportState.Importing
    BackHandler(enabled = busy) { }
    ScreenScaffold(
        title = stringResource(R.string.kit_import),
        onBack = { if (!busy) onBack() },
        subtitle = (state as? KitImportState.Ready)?.kit?.name?.ifBlank { null },
    ) { mod ->
        when (val s = state) {
            KitImportState.Idle -> EmptyState(
                title = stringResource(R.string.kit_pick_title),
                modifier = mod,
                icon = Icons.Default.MoveToInbox,
                body = stringResource(R.string.kit_pick_body),
                actionLabel = stringResource(R.string.kit_pick_file),
                onAction = pick,
            )
            KitImportState.Reading, is KitImportState.Importing -> Box(mod.fillMaxSize(), contentAlignment = Alignment.Center) { BusyIndicator(Modifier.size(72.dp)) }
            is KitImportState.Ready -> KitPreview(s, vm, mod)
            is KitImportState.Done -> EmptyState(
                title = stringResource(R.string.kit_done_title),
                modifier = mod,
                icon = Icons.Default.Check,
                body = stringResource(R.string.kit_done_body, s.plan.newReferences.size, s.plan.newPresets.size, s.plan.newTasks.size),
                actionLabel = stringResource(if (s.plan.sessionId != null) R.string.kit_open_session else R.string.action_back),
                onAction = { s.plan.sessionId?.let(openSession) ?: onBack() },
            )
            is KitImportState.Failed -> EmptyState(
                title = stringResource(R.string.kit_failed_title),
                modifier = mod,
                icon = Icons.Default.ErrorOutline,
                body = problemText(s.problem) + "\n\n" + stringResource(R.string.kit_failed_note),
                actionLabel = stringResource(R.string.kit_pick_other),
                onAction = pick,
            )
        }
    }
}

private val KIT_MIME_TYPES = arrayOf("application/zip", "application/x-zip-compressed", "application/json", "text/plain", "application/octet-stream")

/** 読み込む前の確認。種類ごとに、足すもの・すでにあるもの・中身の違うものの数を出す。 */
@Composable
private fun KitPreview(s: KitImportState.Ready, vm: KitImportViewModel, modifier: Modifier) {
    val plan = s.plan
    Column(modifier.fillMaxSize()) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(Spacing.m),
            verticalArrangement = Arrangement.spacedBy(Spacing.m),
        ) {
            if (s.kit.references.isNotEmpty()) ReferencesCard(s)
            if (s.kit.presets.isNotEmpty()) PresetsCard(s, vm)
            if (s.kit.tasks != null) TasksCard(plan, vm)
        }
        Column(Modifier.fillMaxWidth().background(OColors.Surface).padding(Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
            Text(
                stringResource(if (plan.isEmpty) R.string.kit_nothing_new else R.string.kit_keep_note),
                style = MaterialTheme.typography.bodySmall,
                color = OColors.OnSurfaceVariant,
            )
            Button(onClick = vm::import, enabled = !plan.isEmpty, shapes = ButtonDefaults.shapes(), modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.FileOpen, null, Modifier.size(18.dp))
                Spacer(Modifier.width(Spacing.s))
                Text(stringResource(R.string.kit_import_now))
            }
        }
    }
}

@Composable
private fun ReferencesCard(s: KitImportState.Ready) {
    SectionCard(stringResource(R.string.kit_references), icon = Icons.Default.Image, iconShape = BadgeShape.Flower) {
        Counts(s.plan.newReferences.size, s.plan.reusedReferences)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
            s.thumbnails.forEach { t ->
                Column(Modifier.width(112.dp), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    Image(
                        t.bitmap.asImageBitmap(), null,
                        Modifier.size(112.dp, 84.dp).clip(MaterialTheme.shapes.small).background(OColors.SurfaceHigh),
                        contentScale = ContentScale.Fit,
                    )
                    Text(t.name, style = MaterialTheme.typography.labelSmall, color = OColors.OnSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun PresetsCard(s: KitImportState.Ready, vm: KitImportViewModel) {
    val plan = s.plan
    val conflicts = plan.conflictingPresets
    SectionCard(stringResource(R.string.nav_presets), icon = Icons.Default.Tune, iconShape = BadgeShape.Cookie6) {
        Counts(plan.newPresets.size, plan.reusedPresets)
        if (conflicts.isNotEmpty()) {
            Text(stringResource(R.string.kit_preset_conflict, conflicts.size), style = MaterialTheme.typography.bodyMedium, color = OColors.Adjust)
            Text(
                conflicts.take(MAX_NAMES).joinToString("\n") { "・$it" } +
                    if (conflicts.size > MAX_NAMES) "\n" + stringResource(R.string.kit_and_more, conflicts.size - MAX_NAMES) else "",
                style = MaterialTheme.typography.bodySmall,
                color = OColors.OnSurfaceVariant,
            )
            Column(Modifier.selectableGroup()) {
                Choice(stringResource(R.string.kit_preset_add_copy), stringResource(R.string.kit_preset_add_copy_note), s.presetPolicy == KitPresetPolicy.ADD_COPY) {
                    vm.setPresetPolicy(KitPresetPolicy.ADD_COPY)
                }
                Choice(stringResource(R.string.kit_preset_use_existing), stringResource(R.string.kit_preset_use_existing_note), s.presetPolicy == KitPresetPolicy.USE_EXISTING) {
                    vm.setPresetPolicy(KitPresetPolicy.USE_EXISTING)
                }
            }
        }
    }
}

private const val MAX_NAMES = 5

@Composable
private fun TasksCard(plan: KitPlan, vm: KitImportViewModel) {
    val match = plan.sessionMatch
    SectionCard(stringResource(R.string.tasks), icon = Icons.Default.Checklist, iconShape = BadgeShape.Clover4, subtitle = plan.sessionName) {
        Counts(plan.newTasks.size, if (plan.taskTarget == KitTaskTarget.ADD_MISSING) plan.totalTasks - plan.newTasks.size else 0)
        if (plan.linkedTasks > 0) LabeledValue(stringResource(R.string.kit_linked_tasks), plan.linkedTasks.toString())
        if (plan.tasksWithoutPreset > 0) {
            Text(stringResource(R.string.kit_tasks_without_preset, plan.tasksWithoutPreset), style = MaterialTheme.typography.bodySmall, color = OColors.Adjust)
        }
        // 全部そろっているときは選ぶことが無いので、選択肢を出さない
        if (match != null && (match.missing > 0 || match.changed > 0)) {
            Text(stringResource(R.string.kit_session_exists, match.session.name), style = MaterialTheme.typography.bodyMedium, color = OColors.Adjust)
            Text(
                stringResource(R.string.kit_session_compare, match.same, match.changed, match.missing, match.progressed),
                style = MaterialTheme.typography.bodySmall,
                color = OColors.OnSurfaceVariant,
            )
            Column(Modifier.selectableGroup()) {
                Choice(stringResource(R.string.kit_tasks_new_session), stringResource(R.string.kit_tasks_new_session_note), plan.taskTarget == KitTaskTarget.NEW_SESSION) {
                    vm.setTaskTarget(KitTaskTarget.NEW_SESSION)
                }
                Choice(stringResource(R.string.kit_tasks_add_missing), stringResource(R.string.kit_tasks_add_missing_note, match.missing), plan.taskTarget == KitTaskTarget.ADD_MISSING) {
                    vm.setTaskTarget(KitTaskTarget.ADD_MISSING)
                }
            }
        }
    }
}

@Composable
private fun Counts(added: Int, reused: Int) {
    LabeledValue(stringResource(R.string.kit_count_new), added.toString())
    if (reused > 0) LabeledValue(stringResource(R.string.kit_count_reused), reused.toString())
}

@Composable
private fun Choice(label: String, note: String, selected: Boolean, onSelect: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton, onClick = onSelect).padding(vertical = Spacing.s),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.m),
    ) {
        RadioButton(selected, onClick = null)
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            Text(note, style = MaterialTheme.typography.bodySmall, color = OColors.OnSurfaceVariant)
        }
    }
}

@Composable
private fun problemText(p: KitProblem): String {
    val text = when (p.kind) {
        KitProblemKind.READ_ERROR -> stringResource(R.string.kit_problem_read, p.target)
        KitProblemKind.WRITE_ERROR -> stringResource(R.string.kit_problem_write)
        KitProblemKind.TOO_LARGE -> stringResource(R.string.kit_problem_too_large)
        KitProblemKind.BROKEN_ZIP -> stringResource(R.string.kit_problem_broken_zip)
        KitProblemKind.EMPTY -> stringResource(R.string.kit_problem_empty)
        KitProblemKind.UNSUPPORTED_VERSION -> stringResource(R.string.kit_problem_version)
        KitProblemKind.INVALID_INDEX -> stringResource(R.string.kit_problem_index)
        KitProblemKind.MISSING_FILE -> stringResource(R.string.kit_problem_missing_file, p.target)
        KitProblemKind.INVALID_PRESET -> stringResource(R.string.kit_problem_preset, p.target)
        KitProblemKind.INVALID_TASKS -> stringResource(R.string.kit_problem_tasks, p.target)
        KitProblemKind.INVALID_IMAGE -> stringResource(R.string.kit_problem_image, p.target)
        KitProblemKind.MULTIPLE_TASK_FILES -> stringResource(R.string.kit_problem_multiple_tasks)
        KitProblemKind.DUPLICATE_PRESET_ID -> stringResource(R.string.kit_problem_duplicate_preset, p.target)
        KitProblemKind.UNKNOWN_LINK -> return stringResource(R.string.kit_problem_link, p.target, p.detail)
    }
    return if (p.detail.isBlank()) text else "$text\n${p.detail.take(MAX_DETAIL)}"
}

private const val MAX_DETAIL = 200
