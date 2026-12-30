package com.harugon.ocapture.feature.alignment

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.harugon.ocapture.R
import com.harugon.ocapture.core.designsystem.ChoiceSelector
import com.harugon.ocapture.core.designsystem.DarkPalette
import com.harugon.ocapture.core.designsystem.ExpandableCard
import com.harugon.ocapture.core.designsystem.LabeledValue
import com.harugon.ocapture.core.designsystem.OColors
import com.harugon.ocapture.core.designsystem.SectionCard
import com.harugon.ocapture.core.designsystem.Spacing
import com.harugon.ocapture.core.designsystem.WavyProgress
import com.harugon.ocapture.core.model.Anchor
import com.harugon.ocapture.core.model.AnchorRole
import com.harugon.ocapture.core.model.AnchorType
import com.harugon.ocapture.core.model.NormalizedPoint
import com.harugon.ocapture.core.model.NormalizedRect
import com.harugon.ocapture.core.model.ReferenceImage
import com.harugon.ocapture.ui.DeleteConfirmDialog
import com.harugon.ocapture.ui.DiscardChangesDialog
import com.harugon.ocapture.ui.NumberField
import com.harugon.ocapture.ui.PickerField
import com.harugon.ocapture.ui.ScreenScaffold
import com.harugon.ocapture.ui.TextInput
import com.harugon.ocapture.ui.label
import java.util.UUID
import kotlinx.coroutines.launch

private enum class Tool(val res: Int) { ROI(R.string.tool_roi), EXCLUSION(R.string.tool_exclusion), ANCHOR(R.string.tool_anchor) }

/** 基準画像の編集：ROI・除外領域・アンカー（ALN-010、ALN-030〜032）。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReferenceEditorScreen(vm: ReferencesViewModel, refId: String, onBack: () -> Unit) {
    var ref by remember { mutableStateOf<ReferenceImage?>(null) }
    var bmp by remember { mutableStateOf<Bitmap?>(null) }
    var name by remember { mutableStateOf("") }
    var roi by remember { mutableStateOf<NormalizedRect?>(null) }
    val exclusions = remember { mutableStateListOf<NormalizedRect>() }
    val anchors = remember { mutableStateListOf<Anchor>() }
    var boardId by remember { mutableStateOf<String?>(null) }
    var tool by remember { mutableStateOf(Tool.ROI) }
    var anchorType by remember { mutableStateOf(AnchorType.POINT) }
    var anchorRole by remember { mutableStateOf(AnchorRole.FIXED) }
    var pending by remember { mutableStateOf<List<NormalizedPoint>>(emptyList()) }
    var drag by remember { mutableStateOf<Pair<Offset, Offset>?>(null) }
    var saving by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }
    val boards by vm.boards.collectAsState()
    val scope = rememberCoroutineScope()
    val anchorName = stringResource(R.string.anchor_default_name)

    LaunchedEffect(refId) {
        val r = vm.reference(refId) ?: return@LaunchedEffect
        name = r.name; roi = r.roi; boardId = r.markerBoardId
        exclusions.clear(); exclusions.addAll(r.exclusions)
        anchors.clear(); anchors.addAll(r.anchors.anchors)
        ref = r
        bmp = vm.bitmap(r, 1600)
    }
    val r = ref
    val changed = r != null && (name != r.name || roi != r.roi || boardId != r.markerBoardId || exclusions.toList() != r.exclusions || anchors.toList() != r.anchors.anchors)
    val leave = { if (changed) confirmDiscard = true else onBack() }
    BackHandler(enabled = changed) { confirmDiscard = true }
    if (confirmDiscard) DiscardChangesDialog(onDiscard = { confirmDiscard = false; onBack() }, onDismiss = { confirmDiscard = false })
    ScreenScaffold(
        compact = true,
        title = r?.name.orEmpty(),
        onBack = leave,
        actions = {
            IconButton(onClick = { confirmDelete = true }, enabled = r != null) { Icon(Icons.Default.Delete, stringResource(R.string.action_delete)) }
            TextButton(enabled = changed && !saving && name.isNotBlank(), onClick = {
                scope.launch {
                    saving = true
                    vm.save(r!!, name.trim(), roi, exclusions.toList(), anchors.toList(), boardId)
                    saving = false
                    onBack()
                }
            }) { Text(stringResource(R.string.action_save)) }
        },
    ) { mod ->
        if (r == null) return@ScreenScaffold
        Column(mod.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (saving) WavyProgress(Modifier.fillMaxWidth())
            Column(Modifier.padding(horizontal = Spacing.m, vertical = Spacing.s), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                TextInput(stringResource(R.string.name), name) { name = it }
                if (name.isBlank()) Text(stringResource(R.string.name_required), color = OColors.Error, style = MaterialTheme.typography.bodySmall)
            }
            ChoiceSelector(Tool.entries, tool, label = { stringResource(it.res) }, onSelect = { t -> tool = t; pending = emptyList() }, modifier = Modifier.padding(horizontal = 8.dp))
            if (tool == Tool.ANCHOR) {
                FlowRow(Modifier.padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AnchorType.entries.forEach { t -> FilterChip(selected = anchorType == t, onClick = { anchorType = t; pending = emptyList() }, label = { Text(label(t)) }) }
                }
                ChoiceSelector(AnchorRole.entries, anchorRole, label = { label(it) }, onSelect = { anchorRole = it }, modifier = Modifier.padding(horizontal = 8.dp))
            }
            Text(stringResource(when (tool) { Tool.ROI -> R.string.hint_roi; Tool.EXCLUSION -> R.string.hint_exclusion; Tool.ANCHOR -> R.string.hint_anchor }),
                color = OColors.OnSurfaceVariant, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = Spacing.m))
            Box(Modifier.fillMaxWidth().background(Color.Black), contentAlignment = Alignment.Center) {
                val aspect = r.size.width.toFloat() / r.size.height
                Box(Modifier.fillMaxWidth().aspectRatio(aspect)) {
                    bmp?.let { Image(it.asImageBitmap(), r.name, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds) }
                    Canvas(
                        Modifier.fillMaxSize()
                            .pointerInput(tool) {
                                if (tool == Tool.ANCHOR) return@pointerInput
                                detectDragGestures(
                                    onDragStart = { o -> drag = o to o },
                                    onDrag = { change, _ -> drag = drag?.let { it.first to change.position } },
                                    onDragEnd = {
                                        drag?.let { (a, b) ->
                                            val rect = NormalizedRect(a.x / size.width, a.y / size.height, b.x / size.width, b.y / size.height).normalized()
                                            if (!rect.isEmpty && rect.width > 0.02f && rect.height > 0.02f) {
                                                if (tool == Tool.ROI) roi = rect else exclusions.add(rect)
                                            }
                                        }
                                        drag = null
                                    },
                                    onDragCancel = { drag = null },
                                )
                            }
                            .pointerInput(tool, anchorType, anchorRole) {
                                if (tool != Tool.ANCHOR) return@pointerInput
                                detectTapGestures { o ->
                                    val p = NormalizedPoint(o.x / size.width, o.y / size.height).clamped()
                                    val pts = pending + p
                                    val needed = Anchor(id = "", name = "", type = anchorType, points = emptyList()).requiredPointCount
                                    if (pts.size >= needed) {
                                        anchors.add(Anchor(UUID.randomUUID().toString().take(8), "$anchorName ${anchors.size + 1}", anchorType, anchorRole, pts, priority = anchors.size))
                                        pending = emptyList()
                                    } else pending = pts
                                }
                            },
                    ) {
                        fun rect(n: NormalizedRect, c: Color, fill: Boolean = false) {
                            val tl = Offset(n.left * size.width, n.top * size.height)
                            val sz = Size(n.width * size.width, n.height * size.height)
                            if (fill) drawRect(c.copy(alpha = 0.35f), tl, sz)
                            drawRect(c, tl, sz, style = Stroke(3f))
                        }
                        roi?.let { rect(it, DarkPalette.primary) }
                        exclusions.forEach { rect(it, DarkPalette.error, fill = true) }
                        anchors.forEach { a ->
                            val c = when (a.role) { AnchorRole.FIXED -> DarkPalette.matched; AnchorRole.MEASUREMENT -> DarkPalette.accent; AnchorRole.REFERENCE -> DarkPalette.primary; AnchorRole.IGNORE -> DarkPalette.unknown }
                            val pts = a.points.map { Offset(it.x * size.width, it.y * size.height) }
                            if (pts.size >= 2) drawLine(c, pts[0], pts[1], 3f)
                            pts.forEach { drawCircle(c, 9f, it, style = Stroke(3f)) }
                        }
                        pending.forEach { drawCircle(Color.White, 7f, Offset(it.x * size.width, it.y * size.height)) }
                        drag?.let { (a, b) ->
                            drawRect(Color.White, Offset(minOf(a.x, b.x), minOf(a.y, b.y)), Size(kotlin.math.abs(b.x - a.x), kotlin.math.abs(b.y - a.y)), style = Stroke(2f))
                        }
                    }
                }
            }
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SectionCard(stringResource(R.string.regions)) {
                    LabeledValue(stringResource(R.string.tool_roi), stringResource(if (roi != null) R.string.region_set else R.string.full_frame))
                    if (roi != null) TextButton(onClick = { roi = null }) { Text(stringResource(R.string.clear_roi)) }
                    exclusions.forEachIndexed { i, e ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val label = stringResource(R.string.exclusion_n, i + 1)
                            Text(label, Modifier.weight(1f))
                            IconButton(onClick = { exclusions.remove(e) }) { Icon(Icons.Default.Close, stringResource(R.string.remove_named, label)) }
                        }
                    }
                    Text(stringResource(R.string.features_recomputed_note), color = OColors.OnSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                }
                SectionCard(stringResource(R.string.anchors)) {
                    if (anchors.isEmpty()) Text(stringResource(R.string.anchors_empty), color = OColors.OnSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                    anchors.forEachIndexed { i, a ->
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("${a.name} · ${label(a.type)} · ${label(a.role)}", Modifier.weight(1f))
                                IconButton(onClick = { anchors.remove(a) }) { Icon(Icons.Default.Close, stringResource(R.string.remove_named, a.name)) }
                            }
                            if (a.type == AnchorType.REFERENCE_SCALE) {
                                NumberField(stringResource(R.string.real_length_mm), a.realLengthMm, allowEmpty = true) { v -> anchors[i] = a.copy(realLengthMm = v) }
                            }
                        }
                    }
                }
                ExpandableCard(stringResource(R.string.marker_board), summary = boards.firstOrNull { it.id == boardId }?.name ?: stringResource(R.string.none)) {
                    PickerField(stringResource(R.string.marker_board), listOf<String?>(null) + boards.map { it.id }, boardId,
                        { id -> boards.firstOrNull { it.id == id }?.name ?: stringResource(R.string.none) }, { boardId = it })
                    LabeledValue(stringResource(R.string.base_pose), r.referencePose?.let { "%.0f mm · %.0f%%".format(it.distanceMm, it.confidence * 100) } ?: stringResource(R.string.not_set))
                    Text(stringResource(R.string.base_pose_hint), color = OColors.OnSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                }
                ExpandableCard(stringResource(R.string.info)) {
                    LabeledValue(stringResource(R.string.resolution), "${r.size.width}×${r.size.height}")
                    LabeledValue(stringResource(R.string.feature_set), stringResource(if (r.featureSetId != null) R.string.ready else R.string.not_set))
                    LabeledValue(stringResource(R.string.mean_luminance), r.meanLuminance?.let { "%.3f".format(it) } ?: "—")
                    r.sourceCaptureId?.let { LabeledValue(stringResource(R.string.source_capture), it) }
                }
                Box(Modifier.height(24.dp))
            }
        }
    }
    if (confirmDelete && r != null) {
        DeleteConfirmDialog(stringResource(R.string.delete_reference), stringResource(R.string.delete_reference_body), onConfirm = { vm.delete(r); confirmDelete = false; onBack() }, onDismiss = { confirmDelete = false })
    }
}
