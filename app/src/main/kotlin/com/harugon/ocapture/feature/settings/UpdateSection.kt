package com.harugon.ocapture.feature.settings

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.InstallMobile
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.NetworkWifi
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Update
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.harugon.ocapture.R
import com.harugon.ocapture.core.designsystem.OColors
import com.harugon.ocapture.core.designsystem.SegmentedItem
import com.harugon.ocapture.core.designsystem.SegmentedPanel
import com.harugon.ocapture.core.designsystem.SegmentedSection
import com.harugon.ocapture.core.designsystem.SegmentedSwitchItem
import com.harugon.updater.UpdateError
import com.harugon.updater.UpdateManager
import com.harugon.updater.UpdateState
import com.harugon.updater.UpdateStatus
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.launch

/**
 * 設定画面の「アップデート」欄（仕様書 16章）。
 * 配信コントローラーの URL を渡してビルドしたときだけ表示する。Debug ビルドでは自動更新が無効であることだけを示す。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun UpdateSection(m: UpdateManager) {
    val title = stringResource(R.string.settings_update)
    if (!m.isEnabled) {
        SegmentedSection(
            title,
            items = listOf({ shapes ->
                SegmentedItem(shapes, stringResource(R.string.update_disabled_debug), supporting = stringResource(R.string.update_disabled_debug_desc),
                    icon = Icons.Default.SystemUpdate)
            }),
        )
        return
    }
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by m.state.collectAsState()
    val settings by m.settings.collectAsState(initial = null)
    val lastChecked by m.lastCheckedAt.collectAsState(initial = null)
    val hasToken by m.hasAccessToken.collectAsState(initial = false)
    val history by m.history.collectAsState(initial = emptyList())
    var canInstall by remember { mutableStateOf(m.canRequestPackageInstalls()) }
    var notificationsOk by remember { mutableStateOf(notificationsGranted(ctx)) }
    var tokenDialog by remember { mutableStateOf(false) }
    // 設定アプリから戻ったときに許可の状態を読み直す
    LifecycleResumeEffect(m) {
        canInstall = m.canRequestPackageInstalls()
        notificationsOk = notificationsGranted(ctx)
        onPauseOrDispose { }
    }
    val notificationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { notificationsOk = it }
    var more by rememberSaveable { mutableStateOf(false) }
    val installedName = remember(ctx) { versionOf(ctx) }
    val s = settings ?: return
    val busy = state.status.isBusy

    val items = buildList<@Composable (ListItemShapes) -> Unit> {
        add { shapes ->
            SegmentedPanel(shapes) {
                Text(statusText(state, installed = installedName), style = MaterialTheme.typography.titleSmall)
                state.target?.let { t ->
                    Text(stringResource(R.string.update_target_version, t.versionName), style = MaterialTheme.typography.bodyMedium, color = OColors.OnSurfaceVariant)
                    if (t.releaseNotes.isNotBlank()) {
                        Text(t.releaseNotes.take(600), style = MaterialTheme.typography.bodySmall, color = OColors.OnSurfaceVariant)
                    }
                }
                if (state.status == UpdateStatus.DOWNLOADING) {
                    val p = state.progress
                    if (p != null) LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth())
                    else LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                Text(
                    stringResource(R.string.update_last_checked, lastChecked?.let { formatTime(it) } ?: stringResource(R.string.update_never_checked)),
                    style = MaterialTheme.typography.bodySmall, color = OColors.OnSurfaceVariant,
                )
                when (state.status) {
                    UpdateStatus.UPDATE_AVAILABLE, UpdateStatus.READY_TO_INSTALL ->
                        Button(onClick = { scope.launch { m.downloadAndInstall() } }, enabled = !busy) { Text(stringResource(R.string.update_install_now)) }
                    UpdateStatus.FAILED, UpdateStatus.PENDING_USER_ACTION ->
                        Button(onClick = { scope.launch { m.retryInstall() } }, enabled = !busy) { Text(stringResource(R.string.update_retry)) }
                    else ->
                        OutlinedButton(onClick = { scope.launch { m.checkNow() } }, enabled = !busy) { Text(stringResource(R.string.update_check_now)) }
                }
            }
        }
        add { shapes ->
            SegmentedSwitchItem(shapes, stringResource(R.string.update_auto), s.autoUpdate, { v -> scope.launch { m.updateSettings { it.copy(autoUpdate = v) } } },
                supporting = stringResource(R.string.update_auto_desc), icon = Icons.Default.Update)
        }
        add { shapes ->
            SegmentedSwitchItem(shapes, stringResource(R.string.update_unmetered_only), s.unmeteredOnly, { v -> scope.launch { m.updateSettings { it.copy(unmeteredOnly = v) } } },
                supporting = stringResource(R.string.update_unmetered_only_desc), icon = Icons.Default.NetworkWifi)
        }
        if (!canInstall) {
            add { shapes ->
                SegmentedItem(shapes, stringResource(R.string.update_allow_install), supporting = stringResource(R.string.update_allow_install_desc),
                    icon = Icons.Default.InstallMobile, onClick = { ctx.startActivity(m.unknownSourcesSettingsIntent()) })
            }
        }
        if (!notificationsOk) {
            add { shapes ->
                SegmentedItem(shapes, stringResource(R.string.update_allow_notifications), supporting = stringResource(R.string.update_allow_notifications_desc),
                    icon = Icons.Default.Notifications, onClick = { notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) })
            }
        }
        add { shapes -> ExpandItem(shapes, stringResource(R.string.update_more), null, Icons.Default.Settings, more) { more = !more } }
        if (more) {
            add { shapes ->
                SegmentedSwitchItem(shapes, stringResource(R.string.update_on_launch), s.checkOnLaunch, { v -> scope.launch { m.updateSettings { it.copy(checkOnLaunch = v) } } },
                    icon = Icons.Default.PlayCircle)
            }
            add { shapes ->
                SegmentedSwitchItem(shapes, stringResource(R.string.update_silent), s.silentUpdate, { v -> scope.launch { m.updateSettings { it.copy(silentUpdate = v) } } },
                    supporting = stringResource(R.string.update_silent_desc), icon = Icons.Default.CloudDownload)
            }
            add { shapes ->
                SegmentedItem(
                    shapes, stringResource(R.string.update_access_token),
                    supporting = stringResource(if (hasToken) R.string.update_access_token_set else R.string.update_access_token_unset),
                    icon = Icons.Default.Key,
                    onClick = { tokenDialog = true },
                )
            }
            if (history.isNotEmpty()) {
                add { shapes ->
                    SegmentedPanel(shapes) {
                        Text(stringResource(R.string.update_history), style = MaterialTheme.typography.titleSmall)
                        history.take(5).forEach { h ->
                            Text(
                                "${formatTime(h.atEpochMillis)}  ${h.versionName}  " +
                                    stringResource(if (h.result == UpdateStatus.SUCCESS.name) R.string.update_status_success else R.string.update_result_not_done),
                                style = MaterialTheme.typography.bodySmall, color = OColors.OnSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
    SegmentedSection(title, items = items)

    if (tokenDialog) {
        AccessTokenDialog(
            hasToken = hasToken,
            onDismiss = { tokenDialog = false },
            onSave = { token -> scope.launch { m.setAccessToken(token) }; tokenDialog = false },
        )
    }
}

@Composable
private fun AccessTokenDialog(hasToken: Boolean, onDismiss: () -> Unit, onSave: (String?) -> Unit) {
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.update_access_token)) },
        text = {
            OutlinedTextField(
                text, { text = it.trim() },
                label = { Text(stringResource(R.string.update_access_token_hint)) },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(onClick = { onSave(text) }, enabled = text.length >= 16) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = {
            if (hasToken) TextButton(onClick = { onSave(null) }) { Text(stringResource(R.string.update_access_token_remove)) }
            else TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

@Composable
private fun statusText(st: UpdateState, installed: String): String = when (st.status) {
    UpdateStatus.IDLE, UpdateStatus.UP_TO_DATE -> stringResource(R.string.update_status_up_to_date, installed)
    UpdateStatus.CHECKING -> stringResource(R.string.update_status_checking)
    UpdateStatus.DISABLED -> stringResource(R.string.update_status_disabled)
    UpdateStatus.UPDATE_AVAILABLE -> stringResource(R.string.update_status_available)
    UpdateStatus.DOWNLOADING -> stringResource(R.string.update_status_downloading)
    UpdateStatus.VERIFYING -> stringResource(R.string.update_status_verifying)
    UpdateStatus.READY_TO_INSTALL -> stringResource(R.string.update_status_ready)
    UpdateStatus.INSTALLING -> stringResource(R.string.update_status_installing)
    UpdateStatus.PENDING_USER_ACTION -> stringResource(R.string.update_status_pending_user)
    UpdateStatus.SUCCESS -> stringResource(R.string.update_status_success)
    UpdateStatus.ERROR, UpdateStatus.FAILED -> stringResource(errorText(st.error))
}

private fun errorText(e: UpdateError?): Int = when (e) {
    UpdateError.NETWORK -> R.string.update_error_network
    UpdateError.SERVER -> R.string.update_error_server
    UpdateError.UNAUTHORIZED -> R.string.update_error_unauthorized
    UpdateError.DISABLED -> R.string.update_error_disabled
    UpdateError.STORAGE -> R.string.update_error_storage
    UpdateError.VERIFICATION -> R.string.update_error_verification
    UpdateError.INSTALL -> R.string.update_error_install
    UpdateError.PERMISSION -> R.string.update_error_permission
    UpdateError.UNKNOWN, null -> R.string.update_error_unknown
}

private fun notificationsGranted(ctx: Context): Boolean =
    ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

private fun formatTime(ms: Long): String = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(ms))
