package com.harugon.ocapture.feature.capture

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.harugon.ocapture.R
import com.harugon.ocapture.core.designsystem.ChoiceSelector
import com.harugon.ocapture.core.designsystem.OColors
import com.harugon.ocapture.core.designsystem.ProgressSummary
import com.harugon.ocapture.core.designsystem.Spacing
import com.harugon.ocapture.core.designsystem.StatusBadge
import com.harugon.ocapture.core.model.CaptureSession
import com.harugon.ocapture.core.model.CaptureTask
import com.harugon.ocapture.core.model.ReferenceImage
import com.harugon.ocapture.core.model.TaskProgress
import com.harugon.ocapture.core.model.TaskStatus
import com.harugon.ocapture.ui.color
import com.harugon.ocapture.ui.label

/** これより多いときだけ、名前で探す欄を出す。 */
private const val TASK_SEARCH_THRESHOLD = 8

/** 一覧の先頭にある見出し部分の行数（いま撮るものの行まで送るときに足す）。 */
private const val HEADER_ITEMS = 1

/**
 * 撮るものの一覧（UI-008）。撮影画面の上の名前から開く。
 * タスクを選ぶと、撮り方と参考画像も切り替わる（11.6節）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TaskSheet(vm: CaptureViewModel, state: CaptureUiState, navigate: (Destination) -> Unit, onDismiss: () -> Unit) {
    val tasks by vm.tasks.collectAsState()
    val sessions by vm.sessions.collectAsState()
    val references by vm.references.collectAsState()
    var pickSession by rememberSaveable { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        if (state.session == null || pickSession) {
            SessionPicker(
                sessions, state.session,
                onSelect = { vm.selectSession(it); pickSession = false; if (it == null) onDismiss() },
                navigate = { d -> onDismiss(); navigate(d) },
            )
        } else {
            TaskList(
                session = state.session,
                tasks = tasks,
                current = state.task,
                cut = state.cut,
                references = references,
                thumbnail = vm::referenceThumbnail,
                onTask = { vm.selectTask(it); onDismiss() },
                onCut = vm::selectCut,
                onNext = { vm.nextTask(); onDismiss() },
                onSkip = { vm.skipTask(); onDismiss() },
                onChangeSession = { pickSession = true },
            )
        }
    }
}

@Composable
private fun SessionPicker(sessions: List<CaptureSession>, selected: CaptureSession?, onSelect: (CaptureSession?) -> Unit, navigate: (Destination) -> Unit) {
    LazyColumn(contentPadding = PaddingValues(start = Spacing.l, end = Spacing.l, bottom = Spacing.xl), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs), modifier = Modifier.padding(bottom = Spacing.s)) {
                Text(stringResource(R.string.tasks_choose_list), style = MaterialTheme.typography.titleLargeEmphasized)
                Text(stringResource(if (sessions.isEmpty()) R.string.tasks_no_list else R.string.tasks_choose_list_note), style = MaterialTheme.typography.bodyMedium, color = OColors.OnSurfaceVariant)
            }
        }
        items(sessions, key = { it.id }) { s ->
            PickRow(selected = s.id == selected?.id, onClick = { onSelect(s) }) { Text(s.name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f)) }
        }
        item {
            Column(Modifier.padding(top = Spacing.s), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                if (selected != null) OutlinedButton(onClick = { onSelect(null) }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.tasks_stop_list)) }
                if (sessions.isEmpty()) FilledTonalButton(onClick = { navigate(Destination.KIT_IMPORT) }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.kit_import)) }
                TextButton(onClick = { navigate(Destination.SESSIONS) }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.tasks_manage_lists)) }
            }
        }
    }
}

@Composable
private fun TaskList(
    session: CaptureSession,
    tasks: List<CaptureTask>,
    current: CaptureTask?,
    cut: String?,
    references: List<ReferenceImage>,
    thumbnail: suspend (ReferenceImage) -> Bitmap?,
    onTask: (CaptureTask) -> Unit,
    onCut: (String) -> Unit,
    onNext: () -> Unit,
    onSkip: () -> Unit,
    onChangeSession: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var pendingOnly by rememberSaveable { mutableStateOf(false) }
    val byId = remember(references) { references.associateBy { it.id } }
    val shown = remember(tasks, query, pendingOnly) {
        tasks.filter { t ->
            (query.isBlank() || t.subjectName.contains(query.trim(), ignoreCase = true)) &&
                (!pendingOnly || t.status == TaskStatus.PENDING || t.status == TaskStatus.NEEDS_RETAKE)
        }
    }
    val listState = rememberLazyListState()
    // 開いたときに、いま撮るものの少し手前から見せる（先頭のほうならそのまま）
    LaunchedEffect(tasks.isNotEmpty()) {
        val i = tasks.indexOfFirst { it.id == current?.id }
        if (i > 3 && current?.instructions.isNullOrBlank()) listState.scrollToItem(i - 1 + HEADER_ITEMS)
    }
    LazyColumn(state = listState, contentPadding = PaddingValues(start = Spacing.l, end = Spacing.l, bottom = Spacing.xl), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        item(key = "header") {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.m), modifier = Modifier.padding(bottom = Spacing.s)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(session.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    TextButton(onClick = onChangeSession, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.tasks_change_list)) }
                }
                val p = TaskProgress.of(tasks)
                ProgressSummary(p.done + p.captured, p.total, Modifier.fillMaxWidth(), label = stringResource(R.string.tasks_progress))
                if (current != null) CurrentTaskCard(current, cut, onCut, onNext, onSkip)
                if (tasks.size > TASK_SEARCH_THRESHOLD) {
                    OutlinedTextField(
                        query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                        placeholder = { Text(stringResource(R.string.picker_search)) },
                        leadingIcon = { Icon(Icons.Default.Search, null) },
                    )
                    FilterChip(pendingOnly, { pendingOnly = !pendingOnly }, { Text(stringResource(R.string.tasks_pending_only)) },
                        leadingIcon = if (pendingOnly) { { Icon(Icons.Default.Check, null, Modifier.size(18.dp)) } } else null)
                }
                if (tasks.isEmpty()) Text(stringResource(R.string.tasks_empty), color = OColors.OnSurfaceVariant)
            }
        }
        items(shown, key = { it.id }) { t -> TaskPickRow(t, byId[t.referenceImageId], thumbnail, selected = t.id == current?.id) { onTask(t) } }
    }
}

/** いま撮るもの：指示の全文と、次へ・とばすの操作。 */
@Composable
private fun CurrentTaskCard(t: CaptureTask, cut: String?, onCut: (String) -> Unit, onNext: () -> Unit, onSkip: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(OColors.SecondaryContainer).padding(Spacing.l),
        verticalArrangement = Arrangement.spacedBy(Spacing.s),
    ) {
        Text(stringResource(R.string.tasks_now), style = MaterialTheme.typography.labelMedium, color = OColors.OnSecondaryContainer)
        Text(t.subjectName, style = MaterialTheme.typography.titleMediumEmphasized, color = OColors.OnSecondaryContainer)
        if (t.instructions.isNotBlank()) Text(t.instructions, style = MaterialTheme.typography.bodyMedium, color = OColors.OnSecondaryContainer)
        if (t.requiredCuts.size > 1) ChoiceSelector(t.requiredCuts, cut, { it }, onCut)
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
            Button(onClick = onNext, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.next_task)) }
            TextButton(onClick = onSkip, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.skip_task)) }
        }
    }
}

@Composable
private fun TaskPickRow(t: CaptureTask, reference: ReferenceImage?, thumbnail: suspend (ReferenceImage) -> Bitmap?, selected: Boolean, onClick: () -> Unit) {
    PickRow(selected, onClick) {
        Box(Modifier.size(48.dp).clip(MaterialTheme.shapes.small).background(OColors.SurfaceHigh), contentAlignment = Alignment.Center) {
            if (reference != null) ReferenceThumb(reference, thumbnail, Modifier.fillMaxSize())
            else Icon(Icons.Default.PhotoCamera, null, tint = OColors.OnSurfaceVariant, modifier = Modifier.size(20.dp))
        }
        Text(t.subjectName, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (t.status != TaskStatus.PENDING) StatusBadge(label(t.status), color(t.status))
    }
}

@Composable
private fun PickRow(selected: Boolean, onClick: () -> Unit, content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).clip(MaterialTheme.shapes.medium)
            .background(if (selected) OColors.PrimaryContainer else Color.Transparent)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = Spacing.s, vertical = Spacing.s),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.m),
    ) {
        content()
        if (selected) Icon(Icons.Default.Check, stringResource(R.string.composition_selected), tint = OColors.OnPrimaryContainer)
    }
}
