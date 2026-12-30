package com.harugon.ocapture.feature.capture

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.harugon.ocapture.R
import com.harugon.ocapture.core.designsystem.DarkPalette
import com.harugon.ocapture.core.designsystem.Spacing
import com.harugon.ocapture.core.model.CapturePreset
import com.harugon.ocapture.core.model.CompositionGuides
import com.harugon.ocapture.core.model.ReferenceImage
import com.harugon.ocapture.ui.presetName

/** 構図カードの大きさ。プレビューに近い縦長（3:4前後）にして、ガイドの見え方を撮影画面と揃える。 */
private val CardWidth = 60.dp
private val CardHeight = 76.dp
private val CardShape = RoundedCornerShape(14.dp)

/**
 * 構図カードの列（UI-004）。シャッターの上に、プリセットと基準画像をサムネイル付きのカードで並べる。
 *
 * - プリセットのカード：構図ガイド（UI-003）を縮小して描く。基準画像付きのプリセットはその写真を背景にする。
 * - 基準画像のカード：写真そのもの。押すと位置合わせの基準になり、もう一度押すと解除する。
 * - 末尾の「＋」：直前の撮影を基準画像にする（ALN-002）。
 *
 * 左端のボタンで列を畳める。畳んでいる間は、選んでいる構図の名前だけを出す。
 */
@Composable
internal fun CompositionStrip(vm: CaptureViewModel, state: CaptureUiState, modifier: Modifier = Modifier) {
    val presets by vm.stripPresets.collectAsState()
    val references by vm.references.collectAsState()
    CompositionStripContent(
        presets = presets,
        references = references,
        selectedPresetId = state.preset?.id,
        selectedReferenceId = state.reference?.id,
        canAddReference = state.lastCapture != null,
        thumbnail = vm::referenceThumbnail,
        onPreset = { vm.applyPreset(it) },
        onReference = vm::toggleReferenceFromStrip,
        onAddReference = vm::useLastCaptureAsReference,
        modifier = modifier,
    )
}

/** 構図カードの列の表示部分。ViewModel に依存しないので、プレビューやスクリーンショットでも使える。 */
@Composable
internal fun CompositionStripContent(
    presets: List<CapturePreset>,
    references: List<ReferenceImage>,
    selectedPresetId: String?,
    selectedReferenceId: String?,
    canAddReference: Boolean,
    thumbnail: suspend (ReferenceImage) -> Bitmap?,
    onPreset: (CapturePreset) -> Unit,
    onReference: (ReferenceImage) -> Unit,
    onAddReference: () -> Unit,
    modifier: Modifier = Modifier,
    initiallyExpanded: Boolean = true,
) {
    var expanded by rememberSaveable { mutableStateOf(initiallyExpanded) }

    // 選んでいるカードが見える位置まで送る。基準画像を選んでいればそのカード、なければプリセットのカード
    // （起動直後は最初からその位置で表示し、設定シートなどで切り替えたときは動かして見せる）
    val referenceIndex = references.indexOfFirst { it.id == selectedReferenceId }
    val selectedIndex = if (referenceIndex >= 0) presets.size + referenceIndex else presets.indexOfFirst { it.id == selectedPresetId }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (selectedIndex - 1).coerceAtLeast(0))
    LaunchedEffect(selectedIndex, expanded) {
        if (expanded && selectedIndex >= 0) listState.animateScrollToItem((selectedIndex - 1).coerceAtLeast(0))
    }

    Row(modifier.fillMaxWidth().padding(start = Spacing.s), verticalAlignment = Alignment.CenterVertically) {
        FilledTonalIconButton(
            onClick = { expanded = !expanded },
            modifier = Modifier.size(36.dp),
            colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = Color.White.copy(alpha = 0.14f), contentColor = Color.White),
        ) {
            Icon(
                if (expanded) Icons.Default.ExpandMore else Icons.Default.ExpandLess,
                stringResource(if (expanded) R.string.composition_strip_hide else R.string.composition_strip_show),
            )
        }
        AnimatedVisibility(expanded, enter = fadeIn() + expandHorizontally(), exit = fadeOut() + shrinkHorizontally()) {
            LazyRow(
                state = listState,
                contentPadding = PaddingValues(horizontal = Spacing.s),
                horizontalArrangement = Arrangement.spacedBy(Spacing.s),
            ) {
                items(presets, key = { "p:" + it.id }) { p ->
                    PresetCard(p, references, selected = p.id == selectedPresetId, thumbnail = thumbnail) { onPreset(p) }
                }
                items(references, key = { "r:" + it.id }) { r ->
                    ReferenceCard(r, selected = r.id == selectedReferenceId, thumbnail = thumbnail) { onReference(r) }
                }
                item(key = "add") {
                    AddReferenceCard(enabled = canAddReference, onClick = onAddReference)
                }
            }
        }
        if (!expanded) {
            val current = listOfNotNull(
                presets.firstOrNull { it.id == selectedPresetId }?.let { presetName(it) },
                references.firstOrNull { it.id == selectedReferenceId }?.name,
            ).joinToString(" · ")
            Text(current, color = Color.White, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = Spacing.m))
        }
    }
}

@Composable
private fun PresetCard(p: CapturePreset, references: List<ReferenceImage>, selected: Boolean, thumbnail: suspend (ReferenceImage) -> Bitmap?, onClick: () -> Unit) {
    // 下端の名前の帯に隠れないよう、ガイドは帯より上の範囲に描く
    CompositionCard(presetName(p), selected, onClick, role = Role.RadioButton) {
        PresetThumb(p, references, thumbnail, Modifier.fillMaxSize(), guideBottomPadding = 16.dp)
    }
}

/** 撮り方の縮小図（薄い三分割線と構図ガイド）。参考画像付きの撮り方はその写真を背景にする。 */
@Composable
internal fun PresetThumb(p: CapturePreset, references: List<ReferenceImage>, thumbnail: suspend (ReferenceImage) -> Bitmap?, modifier: Modifier = Modifier, guideBottomPadding: Dp = 0.dp) {
    val ref = p.referenceImageId?.let { id -> references.firstOrNull { it.id == id } }
    val guide = CompositionGuides.forPreset(p)
    Box(modifier) {
        ref?.let { ReferenceThumb(it, thumbnail, Modifier.fillMaxSize().alpha(0.7f)) }
        Canvas(Modifier.fillMaxSize().padding(bottom = guideBottomPadding)) {
            // どのカードにも薄い三分割の線を引き、「構図の型」だと分かるようにする
            val grid = Color.White.copy(alpha = 0.18f)
            for (i in 1..2) {
                drawLine(grid, Offset(size.width * i / 3f, 0f), Offset(size.width * i / 3f, size.height), 1f)
                drawLine(grid, Offset(0f, size.height * i / 3f), Offset(size.width, size.height * i / 3f), 1f)
            }
            drawCompositionGuide(guide, Color.White, strokeWidth = 1.4f * density, shadow = false)
        }
    }
}

@Composable
private fun ReferenceCard(r: ReferenceImage, selected: Boolean, thumbnail: suspend (ReferenceImage) -> Bitmap?, onClick: () -> Unit) {
    CompositionCard(r.name, selected, onClick, role = Role.Checkbox) {
        ReferenceThumb(r, thumbnail, Modifier.fillMaxSize())
        Text(
            stringResource(R.string.composition_reference_badge),
            color = Color.Black, fontSize = 9.sp, maxLines = 1,
            modifier = Modifier.align(Alignment.TopStart).padding(4.dp).clip(RoundedCornerShape(6.dp)).background(DarkPalette.accent).padding(horizontal = 4.dp),
        )
    }
}

@Composable
private fun AddReferenceCard(enabled: Boolean, onClick: () -> Unit) {
    CompositionCard(stringResource(R.string.composition_add_reference), selected = false, onClick = onClick, enabled = enabled, role = Role.Button) {
        Icon(Icons.Default.AddPhotoAlternate, null, tint = Color.White, modifier = Modifier.align(Alignment.Center).padding(bottom = 14.dp).size(24.dp))
    }
}

@Composable
internal fun ReferenceThumb(r: ReferenceImage, thumbnail: suspend (ReferenceImage) -> Bitmap?, modifier: Modifier) {
    val bmp by produceState<Bitmap?>(null, r.id) { value = thumbnail(r) }
    bmp?.let { Image(it.asImageBitmap(), null, modifier, contentScale = ContentScale.Crop) }
}

/** カードの共通の枠。選択中は枠を太くし、右上にチェックを付ける。名前は下端に重ねる。 */
@Composable
private fun CompositionCard(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    enabled: Boolean = true,
    role: Role,
    content: @Composable BoxScope.() -> Unit,
) {
    val selectedLabel = stringResource(R.string.composition_selected)
    Box(
        Modifier.size(CardWidth, CardHeight)
            .alpha(if (enabled) 1f else 0.4f)
            .clip(CardShape)
            .background(DarkPalette.surfaceHigh)
            .border(if (selected) 2.5.dp else 1.dp, if (selected) DarkPalette.primary else Color.White.copy(alpha = 0.18f), CardShape)
            .selectable(selected = selected, enabled = enabled, role = role, onClick = onClick),
    ) {
        content()
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.75f))))
                .padding(horizontal = 4.dp, vertical = 3.dp),
        ) {
            Text(label, color = Color.White, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.align(Alignment.Center))
        }
        if (selected) {
            Box(Modifier.align(Alignment.TopEnd).padding(4.dp).size(16.dp).clip(CircleShape).background(DarkPalette.primary), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.Check, selectedLabel, tint = DarkPalette.onPrimary, modifier = Modifier.size(12.dp))
            }
        }
    }
}
