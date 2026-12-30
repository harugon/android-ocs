package com.harugon.ocapture.feature.gallery

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.harugon.ocapture.R
import com.harugon.ocapture.core.designsystem.BusyIndicator
import com.harugon.ocapture.core.designsystem.ConnectedChoiceGroup
import com.harugon.ocapture.core.designsystem.EmptyState
import com.harugon.ocapture.core.designsystem.ExpandableCard
import com.harugon.ocapture.core.designsystem.LabeledValue
import com.harugon.ocapture.core.designsystem.MonoValue
import com.harugon.ocapture.core.designsystem.OColors
import com.harugon.ocapture.core.designsystem.SectionCard
import com.harugon.ocapture.core.designsystem.Spacing
import com.harugon.ocapture.core.designsystem.StatusDot
import com.harugon.ocapture.core.model.CaptureMetadata
import com.harugon.ocapture.core.model.CaptureRecord
import com.harugon.ocapture.core.model.CaptureReview
import com.harugon.ocapture.core.model.ExposureMath
import com.harugon.ocapture.core.model.Observed
import com.harugon.ocapture.core.model.QualityCheck
import com.harugon.ocapture.core.model.QualityCheckKind
import com.harugon.ocapture.core.model.QualityState
import com.harugon.ocapture.ui.DeleteConfirmDialog
import com.harugon.ocapture.ui.ScreenScaffold
import com.harugon.ocapture.ui.color
import com.harugon.ocapture.ui.formatDateTime
import com.harugon.ocapture.ui.formatDateTimeSeconds
import com.harugon.ocapture.ui.label
import com.harugon.ocapture.ui.matchValue
import com.harugon.ocapture.ui.presetName
import com.harugon.ocapture.ui.rememberCaptureImage
import com.harugon.ocapture.ui.rememberZoomState
import com.harugon.ocapture.ui.shareCaptures
import com.harugon.ocapture.ui.zoomable
import kotlinx.coroutines.launch

/** 写真に出す名前。撮影リストで撮ったものは商品名、そうでなければ撮った日時。 */
@Composable
internal fun photoTitle(r: CaptureRecord, subject: String?): String = subject?.takeIf { it.isNotBlank() } ?: formatDateTime(r.capturedAtEpochMs)

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun CaptureDetailScreen(
    vm: GalleryViewModel,
    captureId: String,
    onBack: () -> Unit,
    openCompare: (String, String) -> Unit,
    openExport: (List<String>) -> Unit,
) {
    var record by remember { mutableStateOf<CaptureRecord?>(null) }
    var subject by remember { mutableStateOf<String?>(null) }
    var loaded by remember { mutableStateOf(false) }
    LaunchedEffect(captureId) {
        val r = vm.capture(captureId)
        subject = r?.let { vm.subjectOf(it) }
        record = r
        loaded = true
    }
    val ctx = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val strings = LocalResources.current
    val shareTitle = stringResource(R.string.action_share)
    var confirmDelete by remember { mutableStateOf(false) }
    var pickCompare by remember { mutableStateOf(false) }
    val r = record
    ScreenScaffold(
        compact = true,
        title = r?.let { photoTitle(it, subject) }.orEmpty(),
        subtitle = r?.takeIf { !subject.isNullOrBlank() }?.let { formatDateTime(it.capturedAtEpochMs) },
        onBack = onBack,
        snackbar = snackbar,
        wide = true,
        actions = {
            if (r != null) {
                IconButton(onClick = { if (!shareCaptures(ctx, listOf(r), shareTitle)) scope.launch { snackbar.showSnackbar(strings.getString(R.string.msg_share_failed)) } }) {
                    Icon(Icons.Default.Share, stringResource(R.string.action_share))
                }
                IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Default.Delete, stringResource(R.string.action_delete)) }
            }
        },
    ) { mod ->
        if (r == null) {
            if (loaded) EmptyState(stringResource(R.string.capture_not_found), mod, icon = Icons.Default.BrokenImage)
            return@ScreenScaffold
        }
        val photo: @Composable (Modifier) -> Unit = { m -> Photo(vm, r, m) }
        val info: @Composable () -> Unit = {
            val name = stringResource(R.string.reference_from_photo, photoTitle(r, subject))
            val reviewLabels = CaptureReview.entries.associateWith { label(it) }
            Column(Modifier.widthIn(max = 720.dp).padding(Spacing.m), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
                ConnectedChoiceGroup(
                    CaptureReview.entries, r.review, label = { reviewLabels.getValue(it) },
                    onSelect = { rv -> vm.review(r, rv) { record = it } },
                    icon = { reviewIcon(it) },
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    OutlinedButton(enabled = r.hasJpeg, shapes = ButtonDefaults.shapes(), onClick = {
                        vm.useAsReference(r, name) { ok ->
                            scope.launch { snackbar.showSnackbar(strings.getString(if (ok) R.string.msg_reference_created else R.string.msg_reference_failed)) }
                        }
                    }) { Text(stringResource(R.string.use_as_reference)) }
                    OutlinedButton(onClick = { pickCompare = true }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.action_compare)) }
                    OutlinedButton(onClick = { openExport(listOf(captureId)) }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.action_export)) }
                }
                NoteEditor(r) { note -> vm.saveNote(r, note) { record = it; scope.launch { snackbar.showSnackbar(strings.getString(R.string.msg_note_saved)) } } }
                MetadataView(r.metadata, r.derived)
                Spacer(Modifier.height(Spacing.l))
            }
        }
        // 横向き・タブレットでは写真と情報を左右に並べ、写真を見ながら採否を決められるようにする
        BoxWithConstraints(mod.fillMaxSize()) {
            if (maxWidth > maxHeight && maxWidth >= 600.dp) {
                Row(Modifier.fillMaxSize()) {
                    photo(Modifier.weight(1f).fillMaxHeight())
                    Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState())) { info() }
                }
            } else {
                val photoHeight = minOf(maxWidth * 4f / 3f, maxHeight * 0.62f)
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
                    photo(Modifier.fillMaxWidth().height(photoHeight))
                    info()
                }
            }
        }
    }
    if (confirmDelete) {
        DeleteConfirmDialog(stringResource(R.string.delete_confirm_title), pluralStringResource(R.plurals.delete_photos_body, 1, 1),
            onConfirm = { vm.delete(listOf(captureId)); confirmDelete = false; onBack() }, onDismiss = { confirmDelete = false })
    }
    if (pickCompare) {
        ComparePicker(vm, captureId, onPick = { pickCompare = false; openCompare(captureId, it) }, onDismiss = { pickCompare = false })
    }
}

@Composable
private fun Photo(vm: GalleryViewModel, r: CaptureRecord, modifier: Modifier) {
    val image = rememberCaptureImage(vm.storage, r, 2048)
    val bmp = image.bitmap
    val zoom = rememberZoomState()
    Box(modifier.background(Color.Black).clipToBounds(), contentAlignment = Alignment.Center) {
        when {
            bmp != null -> Image(bmp.asImageBitmap(), stringResource(R.string.photo_taken_at, formatDateTime(r.capturedAtEpochMs)), Modifier.fillMaxSize().zoomable(zoom), contentScale = ContentScale.Fit)
            image.done -> Text(
                stringResource(if (r.hasRaw && !r.hasJpeg) R.string.raw_only_preview else R.string.image_load_failed),
                Modifier.padding(Spacing.xl), color = Color.White, textAlign = TextAlign.Center,
            )
            else -> BusyIndicator(Modifier.size(48.dp), color = Color.White)
        }
    }
}

/** 比べる相手の写真を、縮小画像の一覧から選ぶ。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ComparePicker(vm: GalleryViewModel, captureId: String, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val all by vm.captures.collectAsState()
    val others = all.filter { it.captureId != captureId }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Text(
            stringResource(R.string.compare_pick), Modifier.padding(start = Spacing.l, end = Spacing.l, bottom = Spacing.m).semantics { heading() },
            style = MaterialTheme.typography.titleLargeEmphasized,
        )
        if (others.isEmpty()) {
            Text(stringResource(R.string.compare_pick_empty), Modifier.padding(start = Spacing.l, end = Spacing.l, bottom = Spacing.xxl), color = OColors.OnSurfaceVariant)
            return@ModalBottomSheet
        }
        LazyVerticalGrid(
            GridCells.Adaptive(104.dp),
            contentPadding = PaddingValues(start = Spacing.l, end = Spacing.l, bottom = Spacing.xl),
            horizontalArrangement = Arrangement.spacedBy(Spacing.s),
            verticalArrangement = Arrangement.spacedBy(Spacing.s),
        ) {
            items(others, key = { it.captureId }) { o ->
                val time = formatDateTime(o.capturedAtEpochMs)
                Column(Modifier.clip(MaterialTheme.shapes.medium).clickable(role = Role.Button) { onPick(o.captureId) }, verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(MaterialTheme.shapes.medium).background(OColors.SurfaceHigh), contentAlignment = Alignment.Center) {
                        val image = rememberCaptureImage(vm.storage, o, 320)
                        val bmp = image.bitmap
                        if (bmp != null) Image(bmp.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        else if (image.done) Icon(Icons.Default.BrokenImage, null, tint = OColors.OnSurfaceVariant)
                    }
                    Text(time, Modifier.fillMaxWidth().padding(bottom = Spacing.xs), style = MaterialTheme.typography.labelSmall, color = OColors.OnSurfaceVariant, textAlign = TextAlign.Center)
                }
            }
        }
    }
}

@Composable
private fun NoteEditor(r: CaptureRecord, onSave: (String) -> Unit) {
    var text by rememberSaveable(r.captureId) { mutableStateOf(r.metadata.note) }
    val focus = LocalFocusManager.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
        OutlinedTextField(text, { text = it }, label = { Text(stringResource(R.string.note)) }, modifier = Modifier.weight(1f))
        if (text != r.metadata.note) FilledTonalButton(onClick = { focus.clearFocus(); onSave(text) }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.action_save)) }
    }
}

private fun <T> Observed<T>.text(fmt: (T) -> String = { it.toString() }): String {
    val req = requested?.let(fmt) ?: "—"
    val act = actual?.let(fmt) ?: "—"
    return if (requested == null) act else "$req → $act"
}

/**
 * 撮影の記録（13.2節）。ふだん見る項目だけを出し、要求値と実測値の一覧は「くわしい記録」にしまう。
 * 要求値と実測値は「要求 → 実測」で並べる。
 */
@Composable
fun MetadataView(m: CaptureMetadata, derived: Boolean) {
    SectionCard(stringResource(R.string.meta_summary)) {
        LabeledValue(stringResource(R.string.meta_time), formatDateTimeSeconds(m.capturedAtEpochMs))
        m.presetSnapshot?.let { LabeledValue(stringResource(R.string.presets), presetName(it)) }
        m.cut?.let { LabeledValue(stringResource(R.string.cut), it) }
        LabeledValue(stringResource(R.string.resolution), m.resolution?.let { "${it.width}×${it.height}" } ?: "—")
        LabeledValue(stringResource(R.string.meta_file_size), m.files.mapNotNull { it.sizeBytes }.sum().takeIf { it > 0 }?.let { "%.1f MB".format(it / 1e6) } ?: "—")
        if (derived) LabeledValue(stringResource(R.string.meta_kind), stringResource(R.string.derived))
        // 参考画像もマーカーも使っていない写真では、合っているかどうかを言わない
        m.match?.takeIf { it.required.isNotEmpty() && (m.referenceImageId != null || m.pose != null) }?.let { LabeledValue(stringResource(R.string.precision_panel_title), stringResource(if (it.allRequiredMatched) R.string.meta_match_ok else R.string.meta_match_ng)) }
        val troubles = m.troubles()
        if (troubles.isNotEmpty()) LabeledValue(stringResource(R.string.meta_troubles), troubles.map { label(it.kind) }.joinToString("・"))
    }
    ExpandableCard(stringResource(R.string.meta_exposure), summary = stringResource(R.string.meta_exposure_note)) {
        LabeledValue("ISO", m.iso.text())
        LabeledValue(stringResource(R.string.meta_shutter), m.exposureTimeNs.text { ExposureMath.formatShutter(it) })
        LabeledValue(stringResource(R.string.meta_aperture), m.aperture.text { "f/%.2f".format(it) })
        LabeledValue(stringResource(R.string.meta_focal_length), m.focalLengthMm.text { "%.2f mm".format(it) })
        LabeledValue(stringResource(R.string.meta_ev), m.evCompensation?.toString() ?: "—")
        LabeledValue(stringResource(R.string.meta_wb_mode), m.whiteBalanceMode.requested?.let { label(it) } ?: m.whiteBalanceMode.actual?.let { label(it) } ?: "—")
        LabeledValue(stringResource(R.string.wb_gains), m.wbGains.text { "R%.2f G%.2f B%.2f".format(it.r, it.gEven, it.b) })
        LabeledValue(stringResource(R.string.meta_focus_mode), m.focusMode.requested?.let { label(it) } ?: m.focusMode.actual?.let { label(it) } ?: "—")
        LabeledValue(stringResource(R.string.meta_focus_distance), m.focusDistanceDiopter.text { "%.2f D".format(it) })
        LabeledValue(stringResource(R.string.meta_zoom), m.zoomRatio.text { "%.2fx".format(it) })
    }
    m.match?.let { match ->
        ExpandableCard(stringResource(R.string.precision_panel_title), summary = stringResource(R.string.meta_match_note)) {
            match.items.filter { it.kind in match.required }.forEach { i ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    StatusDot(color(i.state))
                    Text(label(i.kind), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Text(matchValue(i), style = MonoValue)
                }
            }
            m.pose?.let { p -> LabeledValue(stringResource(R.string.meta_pose), "%.0f mm · %.0f%% · %d".format(p.distanceMm, p.confidence * 100, p.markerCount)) }
            m.feature?.let { f -> LabeledValue(stringResource(R.string.meta_feature), "%d/%d · %.0f%%".format(f.inliers, f.matches, f.confidence * 100)) }
        }
    }
    ExpandableCard(stringResource(R.string.meta_details), summary = stringResource(R.string.meta_details_note)) {
        LabeledValue(stringResource(R.string.meta_id), m.captureId)
        LabeledValue(stringResource(R.string.meta_kind), stringResource(if (derived) R.string.derived else R.string.original))
        LabeledValue(stringResource(R.string.meta_device), "${m.device.manufacturer} ${m.device.model}")
        LabeledValue(stringResource(R.string.meta_app), m.appVersion)
        LabeledValue(stringResource(R.string.meta_timezone), m.timeZone)
        LabeledValue(stringResource(R.string.meta_camera), "${m.cameraId} / ${m.physicalCameraId.text()}")
        LabeledValue(stringResource(R.string.capture_mode), label(m.mode))
        LabeledValue(stringResource(R.string.format), label(m.format))
        LabeledValue(stringResource(R.string.meta_sensor_pixel_mode), m.sensorPixelMode.text())
        LabeledValue(stringResource(R.string.meta_states), "AF ${m.afState ?: "—"} / AE ${m.aeState ?: "—"}")
        LabeledValue(stringResource(R.string.noise_reduction), m.noiseReductionMode.text())
        LabeledValue(stringResource(R.string.edge_mode), m.edgeMode.text())
        LabeledValue(stringResource(R.string.distortion_correction), m.distortionCorrectionMode.text())
        LabeledValue(stringResource(R.string.ois), m.oisMode.text())
        LabeledValue(stringResource(R.string.meta_jpeg_orientation), m.jpegOrientation?.toString() ?: "—")
        m.quality?.let { q -> q.checks.forEach { c -> LabeledValue(label(c.kind), label(c.state) + (c.value?.let { " (%.2f)".format(it) } ?: "")) } }
        m.files.forEach { f ->
            Text(f.fileName, style = MonoValue)
            Text("${f.mimeType} · ${f.sizeBytes?.let { "%.2f MB".format(it / 1e6) } ?: "—"} · ${f.width ?: "?"}×${f.height ?: "?"}", style = MonoValue, color = OColors.OnSurfaceVariant)
            f.sha256?.let { Text("SHA-256 ${it.take(16)}…", style = MonoValue, color = OColors.OnSurfaceVariant) }
        }
        m.processing.forEach { p ->
            Text("${p.operation} · ${formatDateTimeSeconds(p.atEpochMs)}", style = MonoValue)
            Text(p.sourceCaptureIds.joinToString(), style = MonoValue, color = OColors.OnSurfaceVariant)
            p.parameters.forEach { (k, v) -> Text("$k=$v", style = MonoValue, color = OColors.OnSurfaceVariant) }
        }
        m.warnings.forEach { Text(it, style = MonoValue, color = OColors.Adjust) }
    }
}

/**
 * 品質チェックで見つかった気になる点。
 * 以前の版は、レンズを決めていない撮り方でも「レンズ不一致」と記録していたので、それは除く。
 */
internal fun CaptureMetadata.troubles(): List<QualityCheck> = quality?.checks.orEmpty().filter {
    (it.state == QualityState.WARNING || it.state == QualityState.FAIL) &&
        !(it.kind == QualityCheckKind.LENS_MISMATCH && presetSnapshot?.capture?.lensKey == null)
}

/** 採否の選択肢のアイコン。 */
private fun reviewIcon(r: CaptureReview): ImageVector = when (r) {
    CaptureReview.NONE -> Icons.Default.RadioButtonUnchecked
    CaptureReview.ACCEPTED -> Icons.Default.Star
    CaptureReview.NEEDS_RETAKE -> Icons.Default.Replay
}
