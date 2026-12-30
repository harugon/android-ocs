package com.harugon.ocapture.feature.gallery

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FilterAltOff
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.FabPosition
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.harugon.ocapture.R
import com.harugon.ocapture.core.designsystem.BusyIndicator
import com.harugon.ocapture.core.designsystem.EmptyState
import com.harugon.ocapture.core.designsystem.ListHeader
import com.harugon.ocapture.core.designsystem.OColors
import com.harugon.ocapture.core.designsystem.Pill
import com.harugon.ocapture.core.designsystem.Spacing
import com.harugon.ocapture.core.designsystem.StatusDot
import com.harugon.ocapture.core.model.CaptureRecord
import com.harugon.ocapture.core.model.CaptureReview
import com.harugon.ocapture.core.model.GalleryFilter
import com.harugon.ocapture.core.model.GalleryQueries
import com.harugon.ocapture.core.model.GallerySort
import com.harugon.ocapture.core.model.QualityState
import com.harugon.ocapture.ui.CollectMessages
import com.harugon.ocapture.ui.DeleteConfirmDialog
import com.harugon.ocapture.ui.MAX_SHARE_PHOTOS
import com.harugon.ocapture.ui.ScreenScaffold
import com.harugon.ocapture.ui.color
import com.harugon.ocapture.ui.formatDateTime
import com.harugon.ocapture.ui.formatDayHeader
import com.harugon.ocapture.ui.label
import com.harugon.ocapture.ui.rememberCaptureImage
import com.harugon.ocapture.ui.shareCaptures
import java.time.ZoneId
import kotlinx.coroutines.launch

@Composable
fun GalleryScreen(
    vm: GalleryViewModel,
    onBack: () -> Unit,
    openDetail: (String) -> Unit,
    openCompare: (String, String) -> Unit,
    openExport: (List<String>) -> Unit,
    openComposite: (List<String>) -> Unit,
) {
    val captures by vm.captures.collectAsState()
    val selection by vm.selection.collectAsState()
    val sessions by vm.sessions.collectAsState()
    val query by vm.query.collectAsState()
    val counts by vm.filterCounts.collectAsState()
    val total by vm.totalCount.collectAsState()
    var confirmDelete by remember { mutableStateOf(false) }
    val selecting = selection.isNotEmpty()
    val res = LocalResources.current
    val groups = remember(captures) { GalleryQueries.groupByDay(captures, ZoneId.systemDefault()) }
    val selected = captures.filter { it.captureId in selection }
    val selectedIds = selected.map { it.captureId }
    val ctx = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val shareTitle = stringResource(R.string.action_share)
    CollectMessages(vm.messages, snackbar)
    // 選択中に戻るを押したら、画面を出ずに選択だけを解除する
    BackHandler(enabled = selecting) { vm.clearSelection() }
    ScreenScaffold(
        title = if (selecting) stringResource(R.string.selected_count, selection.size) else stringResource(R.string.nav_gallery),
        subtitle = if (!selecting && total > 0) pluralStringResource(R.plurals.photo_count, captures.size, captures.size) else null,
        onBack = if (selecting) vm::clearSelection else onBack,
        backIcon = if (selecting) Icons.Default.Close else Icons.AutoMirrored.Filled.ArrowBack,
        backLabel = stringResource(if (selecting) R.string.action_clear_selection else R.string.action_back),
        snackbar = snackbar,
        wide = true,
        floatingPosition = FabPosition.Center,
        floating = {
            // 選択中の操作は画面下に浮かぶツールバーにまとめ、親指で届く位置に置く
            AnimatedVisibility(
                selecting,
                enter = slideInVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) { it } + fadeIn(),
                exit = slideOutVertically(MaterialTheme.motionScheme.fastSpatialSpec()) { it } + fadeOut(),
            ) {
                SelectionToolbar(
                    count = selectedIds.size,
                    onShare = {
                        val problem = when {
                            selected.size > MAX_SHARE_PHOTOS -> res.getString(R.string.msg_share_too_many, MAX_SHARE_PHOTOS)
                            !shareCaptures(ctx, selected, shareTitle) -> res.getString(R.string.msg_share_failed)
                            else -> null
                        }
                        if (problem != null) scope.launch { snackbar.showSnackbar(problem) }
                    },
                    onCompare = { if (selectedIds.size == 2) openCompare(selectedIds[0], selectedIds[1]) },
                    onComposite = { openComposite(selectedIds) },
                    onExport = { openExport(selectedIds) },
                    onDelete = { confirmDelete = true },
                )
            }
        },
        actions = {
            if (selecting) {
                IconButton(onClick = vm::selectAll, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Default.SelectAll, stringResource(R.string.action_select_all)) }
            } else {
                IconButton(onClick = vm::toggleSort, enabled = total > 0) {
                    Icon(
                        Icons.AutoMirrored.Filled.Sort,
                        stringResource(if (query.sort == GallerySort.NEWEST) R.string.sort_newest else R.string.sort_oldest),
                        modifier = Modifier.graphicsLayer { scaleY = if (query.sort == GallerySort.NEWEST) 1f else -1f },
                    )
                }
                IconButton(onClick = vm::selectAll, enabled = captures.isNotEmpty()) { Icon(Icons.Default.SelectAll, stringResource(R.string.action_select_all)) }
            }
        },
    ) { mod ->
        Column(mod.fillMaxSize()) {
            if (total > 0) {
                if (sessions.isNotEmpty()) {
                    ChipRow {
                        FilterChip(selected = query.sessionId == null, onClick = { vm.setSession(null) }, label = { Text(stringResource(R.string.all_sessions)) })
                        sessions.forEach { s -> FilterChip(selected = query.sessionId == s.id, onClick = { vm.setSession(s.id) }, label = { Text(s.name) }) }
                    }
                }
                ChipRow {
                    GalleryFilter.entries.forEach { f ->
                        val n = counts[f] ?: 0
                        if (f == GalleryFilter.ALL || n > 0 || query.filter == f) {
                            FilterChip(
                                selected = query.filter == f,
                                onClick = { vm.setFilter(f) },
                                label = { Text("${filterLabel(f)}  $n") },
                                leadingIcon = if (f != GalleryFilter.ALL) ({ StatusDot(filterColor(f), size = 8.dp) }) else null,
                            )
                        }
                    }
                }
            }
            when {
                total == 0 -> EmptyState(
                    title = stringResource(R.string.gallery_empty),
                    icon = Icons.Default.PhotoLibrary,
                    body = stringResource(R.string.gallery_empty_body),
                    actionLabel = stringResource(R.string.action_go_capture),
                    onAction = onBack,
                )
                captures.isEmpty() -> EmptyState(
                    title = stringResource(R.string.gallery_filtered_empty),
                    icon = Icons.Default.FilterAltOff,
                    body = stringResource(R.string.gallery_filtered_empty_body),
                    actionLabel = stringResource(R.string.action_clear_filter),
                    onAction = vm::clearFilters,
                )
                else -> LazyVerticalGrid(
                    GridCells.Adaptive(112.dp),
                    Modifier.fillMaxSize(),
                    // 選択中は下のツールバーに最後の行が隠れないよう余白を広げる
                    contentPadding = PaddingValues(start = Spacing.s, end = Spacing.s, bottom = if (selecting) 112.dp else Spacing.xl),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                    verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                ) {
                    groups.forEach { g ->
                        item(key = "day-${g.date}", span = { GridItemSpan(maxLineSpan) }, contentType = "header") {
                            val ids = g.captures.map { it.captureId }
                            ListHeader(
                                text = formatDayHeader(res, g.date),
                                trailing = if (selecting) stringResource(if (selection.containsAll(ids)) R.string.deselect_day else R.string.select_day) else g.captures.size.toString(),
                                modifier = Modifier.clickable(enabled = selecting) { vm.toggleAll(ids) }.padding(top = Spacing.xs),
                            )
                        }
                        items(g.captures, key = { it.captureId }, contentType = { "thumb" }) { r ->
                            Thumb(vm, r, selecting, r.captureId in selection,
                                onClick = { if (selecting) vm.toggle(r.captureId) else openDetail(r.captureId) },
                                onLongClick = { vm.toggle(r.captureId) })
                        }
                    }
                }
            }
        }
    }
    if (confirmDelete) {
        DeleteConfirmDialog(stringResource(R.string.delete_confirm_title), pluralStringResource(R.plurals.delete_photos_body, selection.size, selection.size), onConfirm = { vm.delete(selection); confirmDelete = false }, onDismiss = { confirmDelete = false })
    }
}

/** 写真1枚の読み上げ用の説明（撮った日時・採否・派生かどうか）。 */
@Composable
private fun photoDescription(r: CaptureRecord): String = listOfNotNull(
    stringResource(R.string.photo_taken_at, formatDateTime(r.capturedAtEpochMs)),
    if (r.review != CaptureReview.NONE) label(r.review) else null,
    if (r.derived) stringResource(R.string.derived_short) else null,
).joinToString("、")

/** 選択中に画面下に出す操作のツールバー（Expressive の Floating Toolbar）。比較は 2 枚、合成は 2 枚以上で使える。 */
@Composable
internal fun SelectionToolbar(count: Int, onShare: () -> Unit, onCompare: () -> Unit, onComposite: () -> Unit, onExport: () -> Unit, onDelete: () -> Unit) {
    val colors = FloatingToolbarDefaults.vibrantFloatingToolbarColors()
    HorizontalFloatingToolbar(expanded = true, colors = colors) {
        val iconColors = IconButtonDefaults.iconButtonColors(contentColor = colors.toolbarContentColor)
        IconButton(onClick = onShare, shapes = IconButtonDefaults.shapes(), colors = iconColors) {
            Icon(Icons.Default.Share, stringResource(R.string.action_share))
        }
        IconButton(onClick = onCompare, enabled = count == 2, shapes = IconButtonDefaults.shapes(), colors = iconColors) {
            Icon(Icons.Default.Compare, stringResource(R.string.action_compare))
        }
        IconButton(onClick = onComposite, enabled = count >= 2, shapes = IconButtonDefaults.shapes(), colors = iconColors) {
            Icon(Icons.Default.Layers, stringResource(R.string.action_composite))
        }
        IconButton(onClick = onExport, shapes = IconButtonDefaults.shapes(), colors = iconColors) {
            Icon(Icons.Default.Upload, stringResource(R.string.action_export))
        }
        // 削除は取り消せない操作なので、ツールバーの中で目立たせつつエラー色で示す
        FilledIconButton(
            onClick = onDelete,
            shapes = IconButtonDefaults.shapes(),
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
            ),
        ) {
            Icon(Icons.Default.Delete, stringResource(R.string.action_delete))
        }
    }
}

@Composable
private fun ChipRow(content: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = Spacing.m),
        horizontalArrangement = Arrangement.spacedBy(Spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) { content() }
}

@Composable
private fun filterLabel(f: GalleryFilter): String = stringResource(
    when (f) {
        GalleryFilter.ALL -> R.string.all
        GalleryFilter.ACCEPTED -> R.string.review_accepted
        GalleryFilter.NEEDS_RETAKE -> R.string.review_retake
        GalleryFilter.UNREVIEWED -> R.string.review_none
        GalleryFilter.MATCHED -> R.string.filter_matched
        GalleryFilter.DERIVED -> R.string.derived_short
    },
)

@Composable
private fun filterColor(f: GalleryFilter): Color = when (f) {
    GalleryFilter.ALL -> OColors.Primary
    GalleryFilter.ACCEPTED, GalleryFilter.MATCHED -> OColors.Matched
    GalleryFilter.NEEDS_RETAKE -> OColors.Adjust
    GalleryFilter.UNREVIEWED -> OColors.Unknown
    GalleryFilter.DERIVED -> OColors.LowConfidence
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Thumb(vm: GalleryViewModel, r: CaptureRecord, selecting: Boolean, selected: Boolean, onClick: () -> Unit, onLongClick: () -> Unit) {
    val image = rememberCaptureImage(vm.storage, r, 320)
    val bmp = image.bitmap
    // 選ぶと少し縮み、角が大きく丸く変形する（Expressive の形の変化で選択状態を示す）
    val motion = MaterialTheme.motionScheme
    val inset by animateFloatAsState(if (selected) 0.86f else 1f, motion.fastSpatialSpec(), label = "thumbSelect")
    val corner by animateDpAsState(if (selected) 28.dp else 12.dp, motion.defaultSpatialSpec(), label = "thumbCorner")
    val shape = RoundedCornerShape(corner)
    val description = photoDescription(r)
    Box(
        Modifier.aspectRatio(1f).clip(shape).background(if (selected) OColors.PrimaryContainer else OColors.SurfaceHigh)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick, onLongClickLabel = stringResource(R.string.action_select))
            .semantics {
                contentDescription = description
                if (selecting) this.selected = selected
            },
    ) {
        // 印（★ など）は上の説明にまとめたので、中の文字は読み上げない
        Box(
            Modifier.clearAndSetSemantics {}.fillMaxSize().graphicsLayer { scaleX = inset; scaleY = inset }.clip(shape)
                .then(if (selected) Modifier.border(2.dp, OColors.Primary, shape) else Modifier),
        ) {
            when {
                bmp != null -> Image(bmp.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                r.hasRaw && !r.hasJpeg -> Text("RAW", Modifier.align(Alignment.Center), color = OColors.OnSurfaceVariant)
                image.done -> Icon(Icons.Default.BrokenImage, null, Modifier.align(Alignment.Center), tint = OColors.OnSurfaceVariant)
                else -> BusyIndicator(Modifier.align(Alignment.Center).size(40.dp))
            }
            val trouble = r.metadata.troubles().maxByOrNull { if (it.state == QualityState.FAIL) 1 else 0 }
            val badges = r.hasRaw || r.derived || r.review != CaptureReview.NONE || r.metadata.match?.allRequiredMatched == true || trouble != null
            if (badges) Row(
                Modifier.align(Alignment.BottomStart).fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.7f))))
                    .padding(horizontal = Spacing.xs, vertical = Spacing.xxs),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (r.hasRaw) Pill("RAW", color = Color.Black.copy(alpha = 0.55f), textColor = Color.White)
                if (r.derived) Pill(stringResource(R.string.derived_short), color = OColors.LowConfidence)
                r.metadata.match?.let { m -> if (m.allRequiredMatched) Pill("✓", color = OColors.Matched) }
                when (r.review) {
                    CaptureReview.ACCEPTED -> Pill("★", color = OColors.Matched)
                    CaptureReview.NEEDS_RETAKE -> Pill("↺", color = OColors.Adjust)
                    CaptureReview.NONE -> Unit
                }
                // 問題がないことは印で知らせず、気を付けたい写真だけに点を付ける
                trouble?.let { StatusDot(color(it.state), size = 8.dp) }
            }
        }
        if (selecting) {
            Icon(
                if (selected) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                contentDescription = null,
                tint = if (selected) OColors.Primary else Color.White,
                modifier = Modifier.align(Alignment.TopStart).padding(Spacing.xs).size(22.dp)
                    .background(if (selected) Color.White else Color.Black.copy(alpha = 0.3f), CircleShape),
            )
        }
    }
}
