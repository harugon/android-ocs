package com.harugon.ocapture.feature.capture

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.harugon.ocapture.R
import com.harugon.ocapture.core.designsystem.ChoiceSelector
import com.harugon.ocapture.core.designsystem.DarkPalette
import com.harugon.ocapture.core.designsystem.OColors
import com.harugon.ocapture.core.designsystem.Spacing
import com.harugon.ocapture.core.model.BuiltInPresets
import com.harugon.ocapture.core.model.CapturePreset
import com.harugon.ocapture.core.model.ReferenceImage
import com.harugon.ocapture.ui.presetName

/** これより多いときだけ、名前で探す欄を出す。 */
private const val SEARCH_THRESHOLD = 12

private val SheetCardShape = RoundedCornerShape(16.dp)

/**
 * 撮り方と参考画像を選ぶ一覧（UI-004）。撮影画面のシャッター横のボタンから開く。
 * 選んだらすぐ閉じて撮影に戻る。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CompositionSheet(vm: CaptureViewModel, state: CaptureUiState, navigate: (Destination) -> Unit, onDismiss: () -> Unit) {
    val presets by vm.stripPresets.collectAsState()
    val references by vm.references.collectAsState()
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        CompositionPicker(
            presets = presets,
            references = references,
            selectedPresetId = state.preset?.id,
            selectedReferenceId = state.reference?.id,
            canUseLastCapture = state.lastCapture != null,
            thumbnail = vm::referenceThumbnail,
            onPreset = { vm.choosePreset(it); onDismiss() },
            onReference = { if (it.id != state.reference?.id) vm.toggleReferenceFromStrip(it); onDismiss() },
            onClearReference = { vm.selectReference(null) },
            onUseLastCapture = { vm.useLastCaptureAsReference(); onDismiss() },
            onManage = { d -> onDismiss(); navigate(d) },
        )
    }
}

@Composable
internal fun CompositionPicker(
    presets: List<CapturePreset>,
    references: List<ReferenceImage>,
    selectedPresetId: String?,
    selectedReferenceId: String?,
    canUseLastCapture: Boolean,
    thumbnail: suspend (ReferenceImage) -> Bitmap?,
    onPreset: (CapturePreset) -> Unit,
    onReference: (ReferenceImage) -> Unit,
    onClearReference: () -> Unit,
    onUseLastCapture: () -> Unit,
    onManage: (Destination) -> Unit,
) {
    var showReferences by rememberSaveable { mutableStateOf(selectedReferenceId != null) }
    var query by rememberSaveable { mutableStateOf("") }
    val count = if (showReferences) references.size else presets.size
    // 自分で作った・読み込んだ撮り方を、用意済みのものより先に並べる（「点線なし」はいつも先頭）
    val named = presets.sortedBy { if (it.id == BuiltInPresets.FREE) 0 else if (it.builtIn) 2 else 1 }.map { it to presetName(it) }
    val shownPresets = named.filter { (_, n) -> query.isBlank() || n.contains(query.trim(), ignoreCase = true) }
    val shownReferences = references.filter { query.isBlank() || it.name.contains(query.trim(), ignoreCase = true) }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(96.dp),
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(start = Spacing.l, end = Spacing.l, bottom = Spacing.xl),
        horizontalArrangement = Arrangement.spacedBy(Spacing.m),
        verticalArrangement = Arrangement.spacedBy(Spacing.m),
    ) {
        item(key = "header", span = { GridItemSpan(maxLineSpan) }) {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
                ChoiceSelector(
                    listOf(false, true), showReferences,
                    label = { stringResource(if (it) R.string.picker_references else R.string.picker_presets) },
                    onSelect = { showReferences = it; query = "" },
                )
                Text(
                    stringResource(if (showReferences) R.string.picker_references_note else R.string.picker_presets_note),
                    style = MaterialTheme.typography.bodyMedium, color = OColors.OnSurfaceVariant,
                )
                if (showReferences) {
                    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                        FilledTonalButton(onClick = onUseLastCapture, enabled = canUseLastCapture, shapes = ButtonDefaults.shapes()) {
                            Icon(Icons.Default.AddPhotoAlternate, null, Modifier.size(18.dp))
                            Text(stringResource(R.string.picker_use_last), Modifier.padding(start = Spacing.s))
                        }
                        if (selectedReferenceId != null) {
                            OutlinedButton(onClick = onClearReference, shapes = ButtonDefaults.shapes()) {
                                Icon(Icons.Default.Close, null, Modifier.size(18.dp))
                                Text(stringResource(R.string.picker_clear_reference), Modifier.padding(start = Spacing.xs))
                            }
                        }
                    }
                }
                if (count > SEARCH_THRESHOLD) {
                    OutlinedTextField(
                        query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                        placeholder = { Text(stringResource(R.string.picker_search)) },
                        leadingIcon = { Icon(Icons.Default.Search, null) },
                    )
                }
            }
        }
        if (showReferences) {
            if (references.isEmpty()) {
                item(key = "empty", span = { GridItemSpan(maxLineSpan) }) {
                    Text(stringResource(R.string.picker_references_empty), color = OColors.OnSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.padding(vertical = Spacing.xl))
                }
            }
            items(shownReferences, key = { it.id }) { r ->
                PickerCard(r.name, selected = r.id == selectedReferenceId, onClick = { onReference(r) }) { ReferenceThumb(r, thumbnail, Modifier.fillMaxSize()) }
            }
        } else {
            items(shownPresets, key = { (p, _) -> p.id }) { (p, name) ->
                PickerCard(name, selected = p.id == selectedPresetId && selectedReferenceId == null, onClick = { onPreset(p) }) {
                    PresetThumb(p, references, thumbnail, Modifier.fillMaxSize())
                }
            }
        }
        item(key = "manage", span = { GridItemSpan(maxLineSpan) }) {
            Box(contentAlignment = Alignment.Center) {
                TextButton(onClick = { onManage(if (showReferences) Destination.REFERENCES else Destination.PRESETS) }, shapes = ButtonDefaults.shapes()) {
                    Text(stringResource(if (showReferences) R.string.picker_manage_references else R.string.picker_manage_presets))
                }
            }
        }
    }
}

@Composable
private fun PickerCard(name: String, selected: Boolean, onClick: () -> Unit, content: @Composable BoxScope.() -> Unit) {
    Column(Modifier.clip(SheetCardShape).selectable(selected = selected, role = Role.RadioButton, onClick = onClick), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(0.8f).clip(SheetCardShape).background(DarkPalette.surfaceHigh)
                .border(if (selected) 3.dp else 0.dp, if (selected) OColors.Primary else DarkPalette.surfaceHigh, SheetCardShape),
        ) {
            content()
            if (selected) {
                Box(Modifier.align(Alignment.TopEnd).padding(Spacing.s).size(24.dp).clip(CircleShape).background(OColors.Primary), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.Check, stringResource(R.string.composition_selected), tint = OColors.OnPrimary, modifier = Modifier.size(16.dp))
                }
            }
        }
        Text(
            name, style = MaterialTheme.typography.bodySmall, color = OColors.OnSurface, maxLines = 2, overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.xs, vertical = Spacing.xxs),
        )
    }
}
