package com.harugon.ocapture.feature.sessions

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.harugon.ocapture.R
import com.harugon.ocapture.core.designsystem.LabeledValue
import com.harugon.ocapture.core.designsystem.ListHeader
import com.harugon.ocapture.core.designsystem.OColors
import com.harugon.ocapture.core.designsystem.ProgressSummary
import com.harugon.ocapture.core.designsystem.SectionCard
import com.harugon.ocapture.core.designsystem.Spacing
import com.harugon.ocapture.core.designsystem.StatusBadge
import com.harugon.ocapture.core.designsystem.StatusDot
import com.harugon.ocapture.core.model.CaptureRecord
import com.harugon.ocapture.core.model.CaptureSession
import com.harugon.ocapture.core.model.CaptureTask
import com.harugon.ocapture.core.model.TaskProgress
import com.harugon.ocapture.core.model.TaskStatus
import com.harugon.ocapture.ui.CollectMessages
import com.harugon.ocapture.ui.DeleteConfirmDialog
import com.harugon.ocapture.ui.PickerField
import com.harugon.ocapture.ui.ScreenScaffold
import com.harugon.ocapture.ui.TextInput
import com.harugon.ocapture.ui.color
import com.harugon.ocapture.ui.formatDateTime
import com.harugon.ocapture.ui.label
import com.harugon.ocapture.ui.presetName
import com.harugon.ocapture.ui.rememberCaptureImage

/** 撮るものの絞り込み。 */
private enum class TaskFilter(val res: Int) { ALL(R.string.all), PENDING(R.string.task_pending), RETAKE(R.string.task_needs_retake), CAPTURED(R.string.task_captured), DONE(R.string.task_done) }

private fun TaskFilter.matches(s: TaskStatus) = when (this) {
    TaskFilter.ALL -> true
    TaskFilter.PENDING -> s == TaskStatus.PENDING
    TaskFilter.RETAKE -> s == TaskStatus.NEEDS_RETAKE
    TaskFilter.CAPTURED -> s == TaskStatus.CAPTURED
    TaskFilter.DONE -> s == TaskStatus.ACCEPTED || s == TaskStatus.SKIPPED
}

/** これより多いときだけ、名前で探す欄を出す。 */
private const val TASK_SEARCH_THRESHOLD = 8

/** 撮影リストの中身：撮るものの状態管理（11.4節）。件数が多くても軽く動くよう、行ごとに描く。 */
@Composable
fun SessionDetailScreen(vm: SessionsViewModel, sessionId: String, onBack: () -> Unit, openCapture: (String) -> Unit, startCapture: () -> Unit, openExport: (List<String>) -> Unit) {
    var session by remember { mutableStateOf<CaptureSession?>(null) }
    LaunchedEffect(sessionId) { session = vm.session(sessionId) }
    val tasks by remember(sessionId) { vm.tasksOf(sessionId) }.collectAsState(emptyList())
    val captures by remember(sessionId) { vm.capturesOf(sessionId) }.collectAsState(emptyList())
    val presets by vm.presets.collectAsState()
    val references by vm.references.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    var addTask by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var deletingTask by remember { mutableStateOf<CaptureTask?>(null) }
    var filter by rememberSaveable { mutableStateOf(TaskFilter.ALL) }
    var query by rememberSaveable { mutableStateOf("") }
    CollectMessages(vm.messages, snackbar)
    val s = session
    val byTask = remember(captures) { captures.groupBy { it.taskId } }
    val referenceNames = remember(references) { references.associate { it.id to it.name } }
    val shown = remember(tasks, filter, query) { tasks.filter { filter.matches(it.status) && (query.isBlank() || it.subjectName.contains(query.trim(), ignoreCase = true)) } }
    ScreenScaffold(
        title = s?.name ?: "",
        onBack = onBack,
        snackbar = snackbar,
        actions = {
            IconButton(enabled = s != null, onClick = { addTask = true }) { Icon(Icons.Default.Add, stringResource(R.string.add_task)) }
            IconButton(enabled = s != null, onClick = { confirmDelete = true }) { Icon(Icons.Default.Delete, stringResource(R.string.delete_session)) }
        },
    ) { mod ->
        if (s == null) return@ScreenScaffold
        LazyColumn(mod.fillMaxSize(), contentPadding = PaddingValues(Spacing.m), verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
            item(key = "summary") {
                val preset = presets.firstOrNull { it.id == s.presetId }
                SummaryCard(
                    s, presetLabel = preset?.let { presetName(it) }, progress = TaskProgress.of(tasks), captures = captures.size,
                    onStart = { vm.activate(s); startCapture() }, onExport = { openExport(captures.map { it.captureId }) },
                )
            }
            item(key = "tasks-header") {
                Column(Modifier.padding(top = Spacing.l, bottom = Spacing.s), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    ListHeader(stringResource(R.string.tasks), trailing = pluralStringResource(R.plurals.item_count, shown.size, shown.size), modifier = Modifier.padding(horizontal = Spacing.xs))
                    if (tasks.size > TASK_SEARCH_THRESHOLD) {
                        OutlinedTextField(
                            query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                            placeholder = { Text(stringResource(R.string.picker_search)) }, leadingIcon = { Icon(Icons.Default.Search, null) },
                        )
                    }
                    if (tasks.size > 1) TaskFilters(tasks, filter) { filter = it }
                    if (tasks.isEmpty()) {
                        Text(stringResource(R.string.tasks_empty_body), color = OColors.OnSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                        FilledTonalButton(onClick = { addTask = true }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.add_task)) }
                    } else if (shown.isEmpty()) {
                        Text(stringResource(R.string.picker_no_match), color = OColors.OnSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            itemsIndexed(shown, key = { _, t -> t.id }) { i, t ->
                Box(Modifier.fillMaxWidth().clip(ListItemDefaults.segmentedShapes(index = i, count = shown.size).shape).background(OColors.Surface).padding(start = Spacing.l, end = Spacing.xs)) {
                    TaskRow(vm, t, byTask[t.id].orEmpty(), referenceNames[t.referenceImageId], onStart = { vm.activate(s, t); startCapture() },
                        onStatus = { vm.setStatus(t, it) }, onDelete = { deletingTask = t }, openCapture = openCapture)
                }
            }
            item(key = "end") { Spacer(Modifier.height(Spacing.xl)) }
        }
    }
    if (addTask && s != null) {
        AddTaskDialog(vm, onCreate = { subject, cuts, instructions, presetId -> vm.addTask(s.id, subject, cuts, instructions, presetId, tasks.size); addTask = false }, onDismiss = { addTask = false })
    }
    if (confirmDelete && s != null) {
        DeleteConfirmDialog(stringResource(R.string.delete_session), stringResource(R.string.delete_session_body, s.name), onConfirm = { vm.deleteSession(s); confirmDelete = false; onBack() }, onDismiss = { confirmDelete = false })
    }
    deletingTask?.let { t ->
        DeleteConfirmDialog(stringResource(R.string.delete_task), stringResource(R.string.delete_task_body, t.subjectName), onConfirm = { vm.deleteTask(t); deletingTask = null }, onDismiss = { deletingTask = null })
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SummaryCard(s: CaptureSession, presetLabel: String?, progress: TaskProgress, captures: Int, onStart: () -> Unit, onExport: () -> Unit) {
    SectionCard {
        if (progress.total > 0) ProgressSummary(progress.done + progress.captured, progress.total, Modifier.fillMaxWidth(), label = stringResource(R.string.tasks_progress))
        LabeledValue(stringResource(R.string.captures), pluralStringResource(R.plurals.photo_count, captures, captures))
        if (presetLabel != null) LabeledValue(stringResource(R.string.session_preset), presetLabel)
        LabeledValue(stringResource(R.string.session_created), formatDateTime(s.createdAtEpochMs))
        if (s.environmentNote.isNotBlank()) {
            // メモは長くなるので、見出しの下に折り返して出す
            Column(Modifier.semantics(mergeDescendants = true) {}) {
                Text(stringResource(R.string.environment_note), style = MaterialTheme.typography.bodyMedium, color = OColors.OnSurfaceVariant)
                Text(s.environmentNote, style = MaterialTheme.typography.bodyMedium, color = OColors.OnSurface)
            }
        }
        FlowRow(Modifier.padding(top = Spacing.xs), horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
            Button(onClick = onStart, shapes = ButtonDefaults.shapes()) {
                Icon(Icons.Default.PhotoCamera, null, Modifier.size(18.dp))
                Spacer(Modifier.width(Spacing.s))
                Text(stringResource(R.string.start_session))
            }
            OutlinedButton(enabled = captures > 0, onClick = onExport, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.action_export)) }
        }
    }
}

@Composable
private fun TaskFilters(tasks: List<CaptureTask>, selected: TaskFilter, onSelect: (TaskFilter) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
        TaskFilter.entries.forEach { f ->
            val n = tasks.count { f.matches(it.status) }
            if (f == TaskFilter.ALL || n > 0 || f == selected) FilterChip(selected == f, { onSelect(f) }, { Text("${stringResource(f.res)}  $n") })
        }
    }
}

/** 撮るものを足す。必要なのは名前だけ。 */
@Composable
private fun AddTaskDialog(vm: SessionsViewModel, onCreate: (String, List<String>, String, String?) -> Unit, onDismiss: () -> Unit) {
    val presets by vm.presets.collectAsState()
    var subject by rememberSaveable { mutableStateOf("") }
    var cuts by rememberSaveable { mutableStateOf("") }
    var instructions by rememberSaveable { mutableStateOf("") }
    var presetId by rememberSaveable { mutableStateOf<String?>(null) }
    val same = stringResource(R.string.task_preset_same)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.add_task)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
                TextInput(stringResource(R.string.subject), subject) { subject = it }
                TextInput(stringResource(R.string.cuts_comma), cuts) { cuts = it }
                TextInput(stringResource(R.string.instructions_optional), instructions, singleLine = false) { instructions = it }
                PickerField(stringResource(R.string.presets), listOf<String?>(null) + presets.map { it.id }, presetId,
                    { id -> presets.firstOrNull { it.id == id }?.let { presetName(it) } ?: same }, { presetId = it })
            }
        },
        confirmButton = {
            TextButton(enabled = subject.isNotBlank(), onClick = {
                onCreate(subject.trim(), cuts.split(",", "、", "，").map { it.trim() }.filter { it.isNotEmpty() }, instructions.trim(), presetId)
            }) { Text(stringResource(R.string.action_add)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

@Composable
private fun TaskRow(
    vm: SessionsViewModel,
    t: CaptureTask,
    captures: List<CaptureRecord>,
    referenceName: String?,
    onStart: () -> Unit,
    onStatus: (TaskStatus) -> Unit,
    onDelete: () -> Unit,
    openCapture: (String) -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(vertical = Spacing.s), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(
                Modifier.weight(1f).heightIn(min = 48.dp).clickable(onClickLabel = stringResource(R.string.start_task), onClick = onStart),
                verticalArrangement = Arrangement.spacedBy(Spacing.xxs, Alignment.CenterVertically),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    Text(t.subjectName, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f, fill = false))
                    StatusBadge(label(t.status), color(t.status))
                }
                if (t.requiredCuts.isNotEmpty()) Text(t.requiredCuts.joinToString(" · "), color = OColors.OnSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                if (referenceName != null) Text(stringResource(R.string.task_reference, referenceName), color = OColors.Primary, style = MaterialTheme.typography.bodySmall)
                if (t.instructions.isNotBlank()) Text(t.instructions, color = OColors.OnSurfaceVariant, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, stringResource(R.string.more_actions)) }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem({ Text(stringResource(R.string.start_task)) }, onClick = { menu = false; onStart() }, leadingIcon = { Icon(Icons.Default.PhotoCamera, null) })
                    HorizontalDivider()
                    TaskStatus.entries.forEach { st ->
                        DropdownMenuItem({ Text(label(st)) }, onClick = { menu = false; onStatus(st) }, leadingIcon = { StatusDot(color(st)) })
                    }
                    HorizontalDivider()
                    DropdownMenuItem({ Text(stringResource(R.string.action_delete), color = OColors.Error) }, onClick = { menu = false; onDelete() })
                }
            }
        }
        if (captures.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs), verticalAlignment = Alignment.CenterVertically) {
                captures.take(MAX_TASK_THUMBS).forEach { r -> TaskThumb(vm, r, accepted = r.captureId == t.acceptedCaptureId) { openCapture(r.captureId) } }
                if (captures.size > MAX_TASK_THUMBS) Text("+${captures.size - MAX_TASK_THUMBS}", color = OColors.OnSurfaceVariant, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

private const val MAX_TASK_THUMBS = 5

@Composable
private fun TaskThumb(vm: SessionsViewModel, r: CaptureRecord, accepted: Boolean, onClick: () -> Unit) {
    val bmp = rememberCaptureImage(vm.storage, r, 160).bitmap
    val shape = MaterialTheme.shapes.small
    Box(
        Modifier.size(52.dp).clip(shape).background(OColors.SurfaceHigh)
            .then(if (accepted) Modifier.border(2.dp, OColors.Matched, shape) else Modifier)
            .clickable(onClick = onClick),
    ) {
        if (bmp != null) Image(bmp.asImageBitmap(), stringResource(R.string.photo_taken_at, formatDateTime(r.capturedAtEpochMs)), Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Icon(Icons.Default.PhotoCamera, null, Modifier.align(Alignment.Center).size(20.dp), tint = OColors.OnSurfaceVariant)
    }
}
