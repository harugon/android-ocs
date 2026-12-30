package com.harugon.ocapture.feature.settings

import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.BrightnessAuto
import androidx.compose.material.icons.filled.BrightnessHigh
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.StayCurrentLandscape
import androidx.compose.material.icons.filled.StayCurrentPortrait
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.harugon.ocapture.AppContainer
import com.harugon.ocapture.R
import com.harugon.ocapture.core.designsystem.ChoiceSelector
import com.harugon.ocapture.core.designsystem.MonoValue
import com.harugon.ocapture.core.designsystem.OColors
import com.harugon.ocapture.core.designsystem.SegmentedItem
import com.harugon.ocapture.core.designsystem.SegmentedPanel
import com.harugon.ocapture.core.designsystem.SegmentedSection
import com.harugon.ocapture.core.designsystem.SegmentedSwitchItem
import com.harugon.ocapture.core.designsystem.Spacing
import com.harugon.ocapture.core.model.CaptureIds
import com.harugon.ocapture.core.model.FileNameTemplate
import com.harugon.ocapture.core.storage.AppSettings
import com.harugon.ocapture.core.storage.OrientationMode
import com.harugon.ocapture.core.storage.ThemeMode
import com.harugon.ocapture.ui.ScreenScaffold
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(private val c: AppContainer) : ViewModel() {
    val settings = c.preferences.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    fun update(transform: (AppSettings) -> AppSettings) = viewModelScope.launch { c.preferences.update(transform) }

    /** 自動アップデート。配信先を指定せずにビルドしたときは null。 */
    val updater = c.updater
}

/**
 * アプリ設定。設定は端末内（DataStore）にのみ保存する。
 * 通信するのは「アップデート」欄（配信先を指定してビルドしたときだけ表示）の更新確認とダウンロードだけ。
 * 項目は Material 3 Expressive の区切られた一覧（角丸のタイルを小さな隙間で並べたもの）で示す。
 */
@Composable
fun SettingsScreen(vm: SettingsViewModel, onBack: () -> Unit, openLicenses: () -> Unit) {
    val s by vm.settings.collectAsState()
    val ctx = LocalContext.current
    ScreenScaffold(title = stringResource(R.string.nav_settings), onBack = onBack) { mod ->
        val st = s ?: return@ScreenScaffold
        val updater = vm.updater
        SettingsContent(
            st, version = remember(ctx) { versionOf(ctx) }, update = { vm.update(it) }, modifier = mod,
            openLicenses = openLicenses,
            updates = updater?.let { u -> @Composable { UpdateSection(u) } },
        )
    }
}

/** 設定の中身。状態と変更の受け口だけを受け取る（プレビューやテストから ViewModel なしで描けるように）。 */
@Composable
internal fun SettingsContent(
    st: AppSettings,
    version: String,
    update: ((AppSettings) -> AppSettings) -> Unit,
    modifier: Modifier = Modifier,
    openLicenses: () -> Unit = {},
    updates: (@Composable () -> Unit)? = null,
) {
    var advanced by rememberSaveable { mutableStateOf(false) }
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Spacing.m, vertical = Spacing.s),
        verticalArrangement = Arrangement.spacedBy(Spacing.xl),
    ) {
        SegmentedSection(
            stringResource(R.string.settings_display),
            items = listOf(
                { shapes ->
                    SegmentedPanel(shapes) {
                        Text(stringResource(R.string.settings_theme), style = MaterialTheme.typography.titleSmall)
                        ChoiceSelector(
                            ThemeMode.entries, st.themeMode, label = { themeLabel(it) },
                            onSelect = { m -> update { it.copy(themeMode = m) } },
                            icon = { themeIcon(it) },
                        )
                        Text(stringResource(R.string.settings_theme_desc), style = MaterialTheme.typography.bodySmall, color = OColors.OnSurfaceVariant)
                    }
                },
                { shapes ->
                    SegmentedPanel(shapes) {
                        Text(stringResource(R.string.settings_orientation), style = MaterialTheme.typography.titleSmall)
                        ChoiceSelector(
                            OrientationMode.entries, st.orientationMode, label = { orientationLabel(it) },
                            onSelect = { m -> update { it.copy(orientationMode = m) } },
                            icon = { orientationIcon(it) },
                        )
                        Text(stringResource(R.string.settings_orientation_desc), style = MaterialTheme.typography.bodySmall, color = OColors.OnSurfaceVariant)
                    }
                },
            ),
        )
        SegmentedSection(
            stringResource(R.string.settings_capture),
            items = listOf(
                { shapes ->
                    SegmentedSwitchItem(shapes, stringResource(R.string.settings_detailed), st.detailedCapture, { v -> update { it.copy(detailedCapture = v) } },
                        supporting = stringResource(R.string.settings_detailed_note), icon = Icons.Default.Tune)
                },
                { shapes ->
                    SegmentedSwitchItem(shapes, stringResource(R.string.settings_shutter_sound), st.shutterSound, { v -> update { it.copy(shutterSound = v) } },
                        icon = Icons.AutoMirrored.Filled.VolumeUp)
                },
                { shapes ->
                    SegmentedSwitchItem(shapes, stringResource(R.string.settings_haptics), st.haptics, { v -> update { it.copy(haptics = v) } },
                        icon = Icons.Default.Vibration)
                },
                { shapes ->
                    SegmentedSwitchItem(shapes, stringResource(R.string.settings_volume_key), st.volumeKeyShutter, { v -> update { it.copy(volumeKeyShutter = v) } },
                        supporting = stringResource(R.string.settings_volume_key_desc), icon = Icons.AutoMirrored.Filled.VolumeDown)
                },
                { shapes ->
                    SegmentedSwitchItem(shapes, stringResource(R.string.settings_keep_screen_on), st.keepScreenOn, { v -> update { it.copy(keepScreenOn = v) } },
                        icon = Icons.Default.BrightnessHigh)
                },
                { shapes ->
                    SegmentedSwitchItem(shapes, stringResource(R.string.settings_locked), st.settingsLocked, { v -> update { it.copy(settingsLocked = v) } },
                        supporting = stringResource(R.string.settings_locked_desc), icon = Icons.Default.Lock)
                },
            ),
        )
        updates?.invoke()
        SegmentedSection(
            null,
            items = listOf({ shapes -> ExpandItem(shapes, stringResource(R.string.settings_advanced), stringResource(R.string.settings_advanced_note), Icons.Default.Settings, advanced) { advanced = !advanced } }),
        )
        if (advanced) {
            SegmentedSection(
                stringResource(R.string.settings_analysis),
                items = listOf(
                    { shapes ->
                        SegmentedSwitchItem(shapes, stringResource(R.string.settings_analysis_enabled), st.analysisEnabled, { v -> update { it.copy(analysisEnabled = v) } },
                            supporting = stringResource(R.string.settings_analysis_desc), icon = Icons.Default.Insights)
                    },
                    { shapes ->
                        SegmentedPanel(shapes) {
                            Text(stringResource(R.string.settings_analysis_fps, st.analysisMaxFps), style = MaterialTheme.typography.bodyMedium)
                            Slider(st.analysisMaxFps.toFloat(), { v -> update { it.copy(analysisMaxFps = v.roundToInt()) } }, valueRange = 2f..30f, steps = 13,
                                enabled = st.analysisEnabled)
                            Text(stringResource(R.string.settings_thermal_note), style = MaterialTheme.typography.bodySmall, color = OColors.OnSurfaceVariant)
                        }
                    },
                ),
            )
            SegmentedSection(
                stringResource(R.string.settings_naming),
                items = listOf(
                    { shapes ->
                        SegmentedPanel(shapes) {
                            TemplateField(st.fileNameTemplate) { t -> update { it.copy(fileNameTemplate = t) } }
                            Text(stringResource(R.string.template_variables, FileNameTemplate.VARIABLES.joinToString(" ") { "{$it}" }), style = MonoValue,
                                color = OColors.OnSurfaceVariant)
                        }
                    },
                ),
            )
        }
        SegmentedSection(
            stringResource(R.string.settings_privacy),
            items = listOf(
                { shapes ->
                    SegmentedItem(shapes, stringResource(R.string.privacy_photos), supporting = stringResource(R.string.privacy_photos_body), icon = Icons.Default.Shield)
                },
                { shapes ->
                    SegmentedItem(shapes, stringResource(R.string.privacy_sent), supporting = stringResource(R.string.privacy_sent_body), icon = Icons.Default.CloudUpload)
                },
            ),
        )
        SegmentedSection(
            stringResource(R.string.settings_about),
            items = listOf(
                { shapes ->
                    SegmentedItem(
                        shapes, stringResource(R.string.app_name),
                        supporting = stringResource(R.string.settings_about_body),
                        trailing = { Text(version, style = MonoValue, color = OColors.OnSurfaceVariant) },
                        icon = Icons.Default.Info,
                    )
                },
                { shapes ->
                    SegmentedItem(shapes, stringResource(R.string.licenses_title), icon = Icons.Default.Description, onClick = openLicenses)
                },
            ),
        )
        Spacer(Modifier.height(Spacing.l))
    }
}

/** たたんである項目の見出し。押すと下に中身が出る。 */
@Composable
internal fun ExpandItem(shapes: ListItemShapes, title: String, note: String?, icon: ImageVector, expanded: Boolean, onToggle: () -> Unit) {
    val state = stringResource(if (expanded) R.string.state_expanded else R.string.state_collapsed)
    SegmentedItem(
        shapes, title, modifier = Modifier.semantics { stateDescription = state }, supporting = note, icon = icon,
        trailing = { Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null) }, onClick = onToggle,
    )
}

@Composable
private fun themeLabel(m: ThemeMode) = stringResource(
    when (m) {
        ThemeMode.SYSTEM -> R.string.theme_system
        ThemeMode.LIGHT -> R.string.theme_light
        ThemeMode.DARK -> R.string.theme_dark
    },
)

private fun themeIcon(m: ThemeMode): ImageVector = when (m) {
    ThemeMode.SYSTEM -> Icons.Default.BrightnessAuto
    ThemeMode.LIGHT -> Icons.Default.LightMode
    ThemeMode.DARK -> Icons.Default.DarkMode
}

private fun orientationIcon(m: OrientationMode): ImageVector = when (m) {
    OrientationMode.AUTO -> Icons.Default.ScreenRotation
    OrientationMode.SYSTEM -> Icons.Default.Smartphone
    OrientationMode.PORTRAIT -> Icons.Default.StayCurrentPortrait
    OrientationMode.LANDSCAPE -> Icons.Default.StayCurrentLandscape
}

@Composable
private fun orientationLabel(m: OrientationMode) = stringResource(
    when (m) {
        OrientationMode.AUTO -> R.string.orientation_auto
        OrientationMode.SYSTEM -> R.string.orientation_system
        OrientationMode.PORTRAIT -> R.string.orientation_portrait
        OrientationMode.LANDSCAPE -> R.string.orientation_landscape
    },
)

@Composable
private fun TemplateField(value: String, onCommit: (String) -> Unit) {
    var text by remember { mutableStateOf(value) }
    LaunchedEffect(value) { if (FileNameTemplate.validate(text).isEmpty()) text = value }
    val errors = FileNameTemplate.validate(text)
    OutlinedTextField(text, { t ->
        text = t
        if (FileNameTemplate.validate(t).isEmpty()) onCommit(t)
    }, label = { Text(stringResource(R.string.file_name_template)) }, modifier = Modifier.fillMaxWidth(), singleLine = true, isError = errors.isNotEmpty())
    if (errors.isNotEmpty()) Text(stringResource(R.string.template_invalid), color = OColors.Error, style = MaterialTheme.typography.bodySmall)
    else Text(stringResource(R.string.template_preview, templatePreview(text)), color = OColors.OnSurfaceVariant, style = MaterialTheme.typography.bodySmall)
}

internal fun versionOf(ctx: Context): String = runCatching {
    ctx.packageManager.getPackageInfo(ctx.packageName, PackageManager.PackageInfoFlags.of(0)).versionName ?: "—"
}.getOrDefault("—")

/** ファイル名の書式を、仮の値で組み立てた見本。 */
@Composable
private fun templatePreview(template: String): String {
    val values = FileNameTemplate.Values(
        project = stringResource(R.string.sample_project), session = stringResource(R.string.sample_session), task = stringResource(R.string.sample_task),
        preset = stringResource(R.string.preset_builtin_front), epochMs = SAMPLE_EPOCH_MS, sequence = 1, lens = "1x", captureId = CaptureIds.create(SAMPLE_EPOCH_MS, 1),
    )
    return FileNameTemplate.render(template, values)
}

private const val SAMPLE_EPOCH_MS = 1_798_761_600_000L
