package com.harugon.ocapture.feature.sessions

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MoveToInbox
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumExtendedFloatingActionButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.harugon.ocapture.R
import com.harugon.ocapture.core.designsystem.BadgeShape
import com.harugon.ocapture.core.designsystem.EmptyState
import com.harugon.ocapture.core.designsystem.IconBadge
import com.harugon.ocapture.core.designsystem.OColors
import com.harugon.ocapture.core.designsystem.ProgressSummary
import com.harugon.ocapture.core.designsystem.SectionCard
import com.harugon.ocapture.core.designsystem.Spacing
import com.harugon.ocapture.core.designsystem.StatusBadge
import com.harugon.ocapture.core.model.CaptureSession
import com.harugon.ocapture.core.model.Project
import com.harugon.ocapture.core.model.TaskProgress
import com.harugon.ocapture.ui.CollectMessages
import com.harugon.ocapture.ui.DeleteConfirmDialog
import com.harugon.ocapture.ui.PickerField
import com.harugon.ocapture.ui.ScreenScaffold
import com.harugon.ocapture.ui.TextInput
import com.harugon.ocapture.ui.formatDateTime
import com.harugon.ocapture.ui.presetName

/** 撮影リスト（セッション）の一覧。プロジェクトは、リストをまとめる入れ物として使う（11.4節）。 */
@Composable
fun SessionsScreen(vm: SessionsViewModel, onBack: () -> Unit, open: (String) -> Unit, importKit: () -> Unit) {
    val projects by vm.projects.collectAsState()
    val sessions by vm.sessions.collectAsState()
    val settings by vm.settings.collectAsState()
    val progress by vm.progress.collectAsState()
    val captureCounts by vm.captureCounts.collectAsState()
    val ctx = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    var newProject by rememberSaveable { mutableStateOf(false) }
    var newSessionFor by rememberSaveable { mutableStateOf<String?>(null) }
    var newSessionOpen by rememberSaveable { mutableStateOf(false) }
    var deletingProject by remember { mutableStateOf<Project?>(null) }
    var topMenu by remember { mutableStateOf(false) }
    val importName = stringResource(R.string.imported_session_name)
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { vm.importTasks(ctx, it, importName) } }
    CollectMessages(vm.messages, snackbar)
    // 一覧を下へ読み進めたら新規ボタンをアイコンだけに縮め、内容を隠さないようにする
    val listScroll = rememberScrollState()
    val fabExpanded by remember { derivedStateOf { listScroll.value < FAB_COLLAPSE_SCROLL_PX } }
    val empty = projects.isEmpty() && sessions.isEmpty()
    val addSession: (String?) -> Unit = { newSessionFor = it; newSessionOpen = true }
    val row: @Composable (CaptureSession) -> Unit = { s ->
        SessionRow(s, s.id == settings.activeSessionId, progress[s.id] ?: TaskProgress.EMPTY, captureCounts[s.id] ?: 0) { open(s.id) }
    }
    ScreenScaffold(
        title = stringResource(R.string.nav_sessions),
        onBack = onBack,
        snackbar = snackbar,
        actions = {
            Box {
                IconButton(onClick = { topMenu = true }) { Icon(Icons.Default.MoreVert, stringResource(R.string.more_actions)) }
                DropdownMenu(topMenu, { topMenu = false }) {
                    DropdownMenuItem({ Text(stringResource(R.string.kit_import)) }, onClick = { topMenu = false; importKit() }, leadingIcon = { Icon(Icons.Default.MoveToInbox, null) })
                    DropdownMenuItem({ Text(stringResource(R.string.import_tasks)) }, leadingIcon = { Icon(Icons.Default.FileOpen, null) },
                        onClick = { topMenu = false; importer.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) })
                    DropdownMenuItem({ Text(stringResource(R.string.new_project)) }, onClick = { topMenu = false; newProject = true }, leadingIcon = { Icon(Icons.Default.CreateNewFolder, null) })
                }
            }
        },
        floating = {
            if (!empty) MediumExtendedFloatingActionButton(
                onClick = { addSession(null) },
                icon = { Icon(Icons.AutoMirrored.Filled.PlaylistAdd, null) },
                text = { Text(stringResource(R.string.new_session)) },
                expanded = fabExpanded,
            )
        },
    ) { mod ->
        if (empty) {
            EmptyState(
                title = stringResource(R.string.sessions_empty),
                modifier = mod,
                icon = Icons.Default.Checklist,
                body = stringResource(R.string.sessions_empty_body),
                actionLabel = stringResource(R.string.new_session),
                onAction = { addSession(null) },
                secondaryLabel = stringResource(R.string.kit_import),
                onSecondary = importKit,
            )
            return@ScreenScaffold
        }
        Column(mod.fillMaxSize().verticalScroll(listScroll).padding(Spacing.m), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
            projects.forEach { p ->
                val projectSessions = sessions.filter { it.projectId == p.id }
                var menu by remember(p.id) { mutableStateOf(false) }
                SectionCard(
                    title = p.name,
                    icon = Icons.Default.Folder,
                    iconShape = BadgeShape.Cookie4,
                    subtitle = p.description.ifBlank { pluralStringResource(R.plurals.session_count, projectSessions.size, projectSessions.size) },
                    action = {
                        Box {
                            IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, stringResource(R.string.more_actions)) }
                            DropdownMenu(menu, { menu = false }) {
                                DropdownMenuItem({ Text(stringResource(R.string.new_session)) }, onClick = { menu = false; addSession(p.id) })
                                DropdownMenuItem({ Text(stringResource(R.string.delete_project), color = OColors.Error) }, onClick = { menu = false; deletingProject = p })
                            }
                        }
                    },
                ) {
                    if (projectSessions.isEmpty()) {
                        Text(stringResource(R.string.project_no_sessions), color = OColors.OnSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                        TextButton(onClick = { addSession(p.id) }) { Text(stringResource(R.string.new_session)) }
                    }
                    SessionRows(projectSessions, row)
                }
            }
            val loose = sessions.filter { s -> s.projectId == null || projects.none { it.id == s.projectId } }
            // プロジェクトを使っていない人には「プロジェクトなし」という見出しを見せない
            if (loose.isNotEmpty()) SectionCard(if (projects.isEmpty()) null else stringResource(R.string.no_project)) { SessionRows(loose, row) }
            // 拡張FABに隠れないよう下に余白を取る
            Spacer(Modifier.height(104.dp))
        }
    }
    deletingProject?.let { p ->
        DeleteConfirmDialog(
            title = stringResource(R.string.delete_project),
            body = stringResource(R.string.delete_project_body, p.name),
            onConfirm = { vm.deleteProject(p); deletingProject = null },
            onDismiss = { deletingProject = null },
        )
    }
    if (newProject) NewProjectDialog(onCreate = { n, d -> vm.createProject(n, d); newProject = false }, onDismiss = { newProject = false })
    if (newSessionOpen) {
        NewSessionDialog(vm, onCreate = { name, presetId, refId, note -> vm.createSession(newSessionFor, name, presetId, refId, note) { open(it) }; newSessionOpen = false }, onDismiss = { newSessionOpen = false })
    }
}

@Composable
private fun SessionRows(sessions: List<CaptureSession>, row: @Composable (CaptureSession) -> Unit) {
    sessions.forEachIndexed { i, s ->
        if (i > 0) HorizontalDivider(color = OColors.Outline)
        row(s)
    }
}

@Composable
private fun NewProjectDialog(onCreate: (String, String) -> Unit, onDismiss: () -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var desc by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.CreateNewFolder, null) },
        title = { Text(stringResource(R.string.new_project)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                Text(stringResource(R.string.new_project_note), style = MaterialTheme.typography.bodyMedium)
                TextInput(stringResource(R.string.name), name) { name = it }
                TextInput(stringResource(R.string.description_optional), desc) { desc = it }
            }
        },
        confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { onCreate(name.trim(), desc.trim()) }) { Text(stringResource(R.string.action_create)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

/** 新しい撮影リスト。必要なのは名前だけで、撮り方・参考画像・メモはあとから決めてもよい。 */
@Composable
private fun NewSessionDialog(vm: SessionsViewModel, onCreate: (String, String?, String?, String) -> Unit, onDismiss: () -> Unit) {
    val presets by vm.presets.collectAsState()
    val refs by vm.references.collectAsState()
    var name by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    var presetId by rememberSaveable { mutableStateOf<String?>(null) }
    var refId by rememberSaveable { mutableStateOf<String?>(null) }
    val none = stringResource(R.string.none)
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.AutoMirrored.Filled.PlaylistAdd, null) },
        title = { Text(stringResource(R.string.new_session)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
                TextInput(stringResource(R.string.session_name_hint), name) { name = it }
                PickerField(stringResource(R.string.session_preset), listOf<String?>(null) + presets.map { it.id }, presetId,
                    { id -> presets.firstOrNull { it.id == id }?.let { presetName(it) } ?: none }, { presetId = it })
                if (refs.isNotEmpty()) {
                    PickerField(stringResource(R.string.session_reference), listOf<String?>(null) + refs.map { it.id }, refId, { id -> refs.firstOrNull { it.id == id }?.name ?: none }, { refId = it })
                }
                TextInput(stringResource(R.string.environment_note_hint), note, singleLine = false) { note = it }
            }
        },
        confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { onCreate(name.trim(), presetId, refId, note.trim()) }) { Text(stringResource(R.string.action_create)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

/** 新規ボタンを縮めるスクロール量（px）。 */
private const val FAB_COLLAPSE_SCROLL_PX = 48

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SessionRow(s: CaptureSession, active: Boolean, progress: TaskProgress, captures: Int, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable(onClick = onClick).padding(vertical = Spacing.s),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.m),
    ) {
        // 完了＝緑の Cookie、撮影中＝主色の Sunny、それ以外＝円。形でも状態を見分けられるようにする
        when {
            progress.complete -> IconBadge(Icons.Default.Check, size = 44.dp, tint = OColors.Matched, container = OColors.Matched.copy(alpha = 0.18f), shape = BadgeShape.Cookie9)
            active -> IconBadge(Icons.Default.PhotoCamera, size = 44.dp, shape = BadgeShape.Sunny)
            else -> IconBadge(Icons.Default.PhotoCamera, size = 44.dp, tint = OColors.OnSurfaceVariant, container = OColors.SurfaceHigh, shape = BadgeShape.Circle)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
            Text(s.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (active || progress.needsRetake > 0) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    if (active) StatusBadge(stringResource(R.string.active), OColors.Primary)
                    if (progress.needsRetake > 0) StatusBadge(stringResource(R.string.retake_count, progress.needsRetake), OColors.Adjust)
                }
            }
            Text(
                formatDateTime(s.createdAtEpochMs) + " · " + pluralStringResource(R.plurals.photo_count, captures, captures),
                color = OColors.OnSurfaceVariant, style = MaterialTheme.typography.bodySmall,
            )
            if (progress.total > 0) ProgressSummary(progress.done + progress.captured, progress.total, Modifier.fillMaxWidth().padding(top = Spacing.xxs), label = stringResource(R.string.tasks_progress))
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = OColors.OnSurfaceVariant)
    }
}
