package com.harugon.ocapture.feature.presets

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumExtendedFloatingActionButton
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.harugon.ocapture.R
import com.harugon.ocapture.core.designsystem.BadgeShape
import com.harugon.ocapture.core.designsystem.IconBadge
import com.harugon.ocapture.core.designsystem.ListHeader
import com.harugon.ocapture.core.designsystem.OColors
import com.harugon.ocapture.core.designsystem.ScreenNote
import com.harugon.ocapture.core.designsystem.Spacing
import com.harugon.ocapture.core.model.CapturePreset
import com.harugon.ocapture.ui.CollectMessages
import com.harugon.ocapture.ui.DeleteConfirmDialog
import com.harugon.ocapture.ui.ScreenScaffold
import com.harugon.ocapture.ui.presetInstructions
import com.harugon.ocapture.ui.presetName

@Composable
fun PresetListScreen(vm: PresetsViewModel, onBack: () -> Unit, onUse: () -> Unit, edit: (String) -> Unit) {
    val presets by vm.presets.collectAsState()
    val ctx = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    var exporting by remember { mutableStateOf<Pair<CapturePreset, Boolean>?>(null) }
    var deleting by remember { mutableStateOf<CapturePreset?>(null) }
    // 複数のファイルをまとめて選べる（フォルダ内の JSON をすべて選べば一括で読み込める）
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris -> vm.import(ctx, uris) }
    val jsonExporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val e = exporting; if (uri != null && e != null) vm.export(ctx, e.first, uri, zip = false); exporting = null
    }
    val zipExporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        val e = exporting; if (uri != null && e != null) vm.export(ctx, e.first, uri, zip = true); exporting = null
    }
    CollectMessages(vm.messages, snackbar)
    ScreenScaffold(
        title = stringResource(R.string.nav_presets),
        onBack = onBack,
        snackbar = snackbar,
        actions = {
            IconButton(onClick = { importer.launch(arrayOf("application/json", "application/zip", "application/octet-stream")) }) {
                Icon(Icons.Default.FileOpen, stringResource(R.string.action_import))
            }
        },
        floating = {
            MediumExtendedFloatingActionButton(onClick = { edit("new") }, icon = { Icon(Icons.Default.Add, null) }, text = { Text(stringResource(R.string.presets_new)) })
        },
    ) { mod ->
        // 自分で作ったものを先に、標準のものを後に分けて並べる
        val (builtIn, own) = presets.partition { it.builtIn }
        val row: @Composable (CapturePreset, Int, Int) -> Unit = { p, index, count ->
            PresetItem(
                p, index, count, issues = vm.compatibility(p).size,
                onOpen = { edit(p.id) }, onUse = { vm.use(p); onUse() }, onDuplicate = { name, about -> vm.duplicate(p, name, about) { edit(it) } },
                onExport = { name, zip -> exporting = p to zip; if (zip) zipExporter.launch("$name.zip") else jsonExporter.launch("$name.json") },
                onDelete = { deleting = p },
            )
        }
        LazyColumn(
            mod.fillMaxSize(),
            contentPadding = PaddingValues(start = Spacing.m, end = Spacing.m, top = Spacing.s, bottom = 112.dp),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        ) {
            item(key = "note") { ScreenNote(stringResource(R.string.presets_note), Modifier.padding(bottom = Spacing.s)) }
            item(key = "own") { ListHeader(stringResource(R.string.presets_own), trailing = pluralStringResource(R.plurals.item_count, own.size, own.size)) }
            if (own.isEmpty()) item(key = "own-empty") { ScreenNote(stringResource(R.string.presets_own_empty), Modifier.padding(horizontal = Spacing.m, vertical = Spacing.s)) }
            itemsIndexed(own, key = { _, it -> it.id }) { i, p -> row(p, i, own.size) }
            item(key = "builtin") { ListHeader(stringResource(R.string.presets_builtin), Modifier.padding(top = Spacing.m)) }
            itemsIndexed(builtIn, key = { _, it -> it.id }) { i, p -> row(p, i, builtIn.size) }
        }
    }
    deleting?.let { p ->
        DeleteConfirmDialog(stringResource(R.string.delete_preset), stringResource(R.string.delete_preset_body, p.name), onConfirm = { vm.delete(p); deleting = null }, onDismiss = { deleting = null })
    }
}

/** 撮り方1件の行。押すと中身を開き、右のメニューから使う・複製・書き出し・削除ができる。 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PresetItem(
    p: CapturePreset, index: Int, count: Int, issues: Int,
    onOpen: () -> Unit, onUse: () -> Unit, onDuplicate: (String, String) -> Unit, onExport: (String, Boolean) -> Unit, onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val name = presetName(p)
    val instructions = presetInstructions(p)
    val about = instructions.ifBlank { p.description }
    val copyName = stringResource(R.string.copy_name, name)
    SegmentedListItem(
        onClick = onOpen,
        shapes = ListItemDefaults.segmentedShapes(index = index, count = count),
        colors = ListItemDefaults.segmentedColors(containerColor = OColors.Surface),
        leadingContent = {
            if (p.builtIn) IconBadge(Icons.Default.Star, size = 44.dp, tint = OColors.OnTertiaryContainer, container = OColors.TertiaryContainer, shape = BadgeShape.Sunny)
            else IconBadge(Icons.Default.Tune, size = 44.dp, shape = BadgeShape.Cookie6)
        },
        supportingContent = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
                if (about.isNotBlank()) Text(about, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (issues > 0) Text(stringResource(R.string.compat_warning, issues), color = OColors.Adjust)
            }
        },
        trailingContent = {
            Box {
                IconButton(onClick = { menu = true }, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Default.MoreVert, stringResource(R.string.more_actions)) }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem({ Text(stringResource(R.string.preset_use)) }, onClick = { menu = false; onUse() })
                    DropdownMenuItem({ Text(stringResource(R.string.preset_duplicate)) }, onClick = { menu = false; onDuplicate(copyName, instructions) })
                    DropdownMenuItem({ Text(stringResource(R.string.export_zip_package)) }, onClick = { menu = false; onExport(name, true) })
                    DropdownMenuItem({ Text(stringResource(R.string.export_json)) }, onClick = { menu = false; onExport(name, false) })
                    if (!p.builtIn) DropdownMenuItem({ Text(stringResource(R.string.action_delete), color = OColors.Error) }, onClick = { menu = false; onDelete() })
                }
            }
        },
    ) { Text(name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis) }
}
