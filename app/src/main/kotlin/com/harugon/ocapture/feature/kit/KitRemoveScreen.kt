package com.harugon.ocapture.feature.kit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.MoveToInbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.harugon.ocapture.R
import com.harugon.ocapture.core.designsystem.BadgeShape
import com.harugon.ocapture.core.designsystem.ConfirmDialog
import com.harugon.ocapture.core.designsystem.EmptyState
import com.harugon.ocapture.core.designsystem.LabeledValue
import com.harugon.ocapture.core.designsystem.OColors
import com.harugon.ocapture.core.designsystem.SectionCard
import com.harugon.ocapture.core.designsystem.Spacing
import com.harugon.ocapture.core.model.KitRemovalPlan
import com.harugon.ocapture.ui.CollectMessages
import com.harugon.ocapture.ui.ScreenScaffold
import com.harugon.ocapture.ui.formatDateTime

/** まとめ読み込みの一覧と、読み込みごとのまとめ削除（11.7節）。 */
@Composable
fun KitRemoveScreen(vm: KitRemoveViewModel, onBack: () -> Unit) {
    val plans by vm.plans.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    var confirming by remember { mutableStateOf<KitRemovalPlan?>(null) }
    CollectMessages(vm.messages, snackbar)
    ScreenScaffold(title = stringResource(R.string.kit_remove), onBack = onBack, snackbar = snackbar) { mod ->
        val list = plans ?: return@ScreenScaffold
        if (list.isEmpty()) {
            EmptyState(stringResource(R.string.kit_remove_empty), mod, icon = Icons.Default.DeleteSweep, body = stringResource(R.string.kit_remove_empty_body))
            return@ScreenScaffold
        }
        LazyColumn(mod.fillMaxSize(), contentPadding = PaddingValues(Spacing.m), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
            item { Text(stringResource(R.string.kit_remove_note), color = OColors.OnSurfaceVariant, style = MaterialTheme.typography.bodySmall) }
            items(list, key = { it.record.id }) { p -> KitCard(p) { confirming = p } }
        }
    }
    confirming?.let { p ->
        ConfirmDialog(
            title = stringResource(R.string.kit_remove_confirm_title),
            body = confirmText(p),
            confirmLabel = stringResource(R.string.action_delete),
            dismissLabel = stringResource(R.string.action_cancel),
            onConfirm = { vm.remove(p); confirming = null },
            onDismiss = { confirming = null },
            destructive = true,
            icon = Icons.Default.DeleteSweep,
        )
    }
}

@Composable
private fun KitCard(p: KitRemovalPlan, onRemove: () -> Unit) {
    SectionCard(
        p.record.name,
        icon = Icons.Default.MoveToInbox,
        iconShape = BadgeShape.Cookie4,
        subtitle = formatDateTime(p.record.importedAtEpochMs),
        action = if (p.hasWork) { { TextButton(onClick = onRemove) { Text(stringResource(R.string.action_delete), color = OColors.Error) } } } else null,
    ) {
        if (p.hasWork) {
            LabeledValue(stringResource(R.string.kit_references), p.references.size.toString())
            LabeledValue(stringResource(R.string.nav_presets), p.presets.size.toString())
            LabeledValue(stringResource(R.string.tasks), p.tasks.size.toString())
            keptLines(p).forEach { Text(it, color = OColors.OnSurfaceVariant, style = MaterialTheme.typography.bodySmall) }
        } else {
            Text(stringResource(R.string.kit_remove_nothing), color = OColors.OnSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun keptLines(p: KitRemovalPlan): List<String> = listOfNotNull(
    if (p.editedReferences + p.editedPresets > 0) stringResource(R.string.kit_remove_kept_edited, p.editedReferences, p.editedPresets) else null,
    if (p.usedReferences + p.usedPresets > 0) stringResource(R.string.kit_remove_kept_used, p.usedReferences, p.usedPresets) else null,
)

@Composable
private fun confirmText(p: KitRemovalPlan): String = (
    listOfNotNull(
        stringResource(R.string.kit_remove_confirm_counts, p.references.size, p.presets.size, p.tasks.size),
        if (p.progressedTasks > 0) stringResource(R.string.kit_remove_confirm_progress, p.progressedTasks) else null,
    ) + keptLines(p) + stringResource(R.string.kit_remove_note)
    ).joinToString("\n\n")
