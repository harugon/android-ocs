package com.harugon.ocapture.feature.alignment

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumExtendedFloatingActionButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.harugon.ocapture.AppContainer
import com.harugon.ocapture.R
import com.harugon.ocapture.core.designsystem.EmptyState
import com.harugon.ocapture.core.designsystem.ExpandableCard
import com.harugon.ocapture.core.designsystem.OColors
import com.harugon.ocapture.core.designsystem.ScreenNote
import com.harugon.ocapture.core.designsystem.SectionCard
import com.harugon.ocapture.core.designsystem.Spacing
import com.harugon.ocapture.core.model.MarkerBoard
import com.harugon.ocapture.core.model.MarkerDictionary
import com.harugon.ocapture.core.vision.MarkerEngine
import com.harugon.ocapture.core.vision.OpenCv
import com.harugon.ocapture.ui.DeleteConfirmDialog
import com.harugon.ocapture.ui.NumberField
import com.harugon.ocapture.ui.PickerField
import com.harugon.ocapture.ui.ScreenScaffold
import com.harugon.ocapture.ui.TextInput
import java.util.UUID
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MarkerBoardsViewModel(private val c: AppContainer) : ViewModel() {
    val boards = c.repository.markerBoards.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun save(b: MarkerBoard) = viewModelScope.launch { c.repository.saveMarkerBoard(b) }
    fun delete(b: MarkerBoard) = viewModelScope.launch { c.repository.deleteMarkerBoard(b.id) }

    /** 印刷用PNG。100%等倍で印刷した場合に実寸となるよう、300dpi相当で描画する。 */
    suspend fun render(b: MarkerBoard, pxPerMm: Double = 300.0 / 25.4): Bitmap? = withContext(Dispatchers.Default) {
        if (!OpenCv.ensureInitialized() || b.markers.isEmpty()) return@withContext null
        val engine = MarkerEngine(b.dictionary)
        val margin = 15.0
        val maxX = b.markers.maxOf { it.xMm + it.sizeMm }
        val maxY = b.markers.maxOf { it.yMm + it.sizeMm }
        val w = ((maxX + 2 * margin) * pxPerMm).roundToInt()
        val h = ((maxY + 2 * margin + 20) * pxPerMm).roundToInt()
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(android.graphics.Color.WHITE)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { isFilterBitmap = false }
        b.markers.forEach { m ->
            val side = (m.sizeMm * pxPerMm).roundToInt()
            val img = engine.markerImage(m.id, side) // 白枠（side/8）付き
            val border = side / 8
            val x = ((m.xMm + margin) * pxPerMm).roundToInt() - border
            val y = ((m.yMm + margin) * pxPerMm).roundToInt() - border
            canvas.save()
            canvas.rotate(m.rotationDeg.toFloat(), (x + border).toFloat(), (y + border).toFloat())
            canvas.drawBitmap(img, x.toFloat(), y.toFloat(), paint)
            canvas.restore()
            img.recycle()
        }
        // 50mm のスケールバーと説明（印刷倍率の確認用）
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.BLACK; textSize = (3.5 * pxPerMm).toFloat() }
        val by = ((maxY + 2 * margin + 8) * pxPerMm).toFloat()
        val bx = (margin * pxPerMm).toFloat()
        canvas.drawRect(bx, by, bx + (50 * pxPerMm).toFloat(), by + (1.5 * pxPerMm).toFloat(), text)
        canvas.drawText("50 mm · ${b.name} · ${b.dictionary.openCvName} · ids ${b.markers.joinToString(",") { it.id.toString() }}",
            bx, by + (7 * pxPerMm).toFloat(), text)
        out
    }

    fun exportPng(context: Context, b: MarkerBoard, uri: Uri, onDone: (Boolean) -> Unit) {
        viewModelScope.launch {
            val bmp = render(b)
            val ok = bmp != null && withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openOutputStream(uri, "w")?.use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) } == true }.getOrDefault(false)
            }
            bmp?.recycle()
            onDone(ok)
        }
    }
}

/** マーカーボードの作成・印刷用出力（ALN-020）。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MarkerBoardsScreen(vm: MarkerBoardsViewModel, onBack: () -> Unit) {
    val boards by vm.boards.collectAsState()
    val ctx = LocalContext.current
    val strings = LocalResources.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var exporting by remember { mutableStateOf<MarkerBoard?>(null) }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { uri ->
        val b = exporting
        if (uri != null && b != null) vm.exportPng(ctx, b, uri) { ok ->
            scope.launch { snackbar.showSnackbar(strings.getString(if (ok) R.string.msg_board_exported else R.string.msg_board_export_failed)) }
        }
        exporting = null
    }
    var creating by rememberSaveable { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<MarkerBoard?>(null) }
    ScreenScaffold(
        title = stringResource(R.string.nav_marker_boards), onBack = onBack, snackbar = snackbar,
        floating = {
            if (boards.isNotEmpty()) MediumExtendedFloatingActionButton(onClick = { creating = true }, icon = { Icon(Icons.Default.Add, null) }, text = { Text(stringResource(R.string.board_create)) })
        },
    ) { mod ->
        if (boards.isEmpty()) {
            EmptyState(
                stringResource(R.string.boards_empty), mod, icon = Icons.Default.QrCode2, body = stringResource(R.string.boards_empty_body),
                actionLabel = stringResource(R.string.board_create), onAction = { creating = true },
            )
            return@ScreenScaffold
        }
        LazyColumn(mod.fillMaxSize(), contentPadding = PaddingValues(start = Spacing.m, end = Spacing.m, top = Spacing.s, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
            item(key = "note") { ScreenNote(stringResource(R.string.board_print_note)) }
            items(boards, key = { it.id }) { b ->
                BoardCard(vm, b, onExport = { exporting = b; exporter.launch("${b.name}.png") }, onDelete = { deleting = b })
            }
        }
    }
    if (creating) {
        NewBoardDialog(strings.getString(R.string.board_default_name, boards.size + 1), onCreate = { vm.save(it); creating = false }, onDismiss = { creating = false })
    }
    deleting?.let { b ->
        DeleteConfirmDialog(stringResource(R.string.delete_board), stringResource(R.string.delete_board_body, b.name), onConfirm = { vm.delete(b); deleting = null }, onDismiss = { deleting = null })
    }
}

@Composable
private fun BoardCard(vm: MarkerBoardsViewModel, b: MarkerBoard, onExport: () -> Unit, onDelete: () -> Unit) {
    SectionCard(b.name) {
        val preview by produceState<Bitmap?>(null, b) { value = vm.render(b, 4.0) }
        preview?.let { Image(it.asImageBitmap(), stringResource(R.string.board_preview, b.name), Modifier.fillMaxWidth().height(180.dp).background(Color.White), contentScale = ContentScale.Fit) }
        Text(
            pluralStringResource(R.plurals.board_summary, b.markers.size, b.markers.size, b.markers.firstOrNull()?.sizeMm?.roundToInt() ?: 0),
            color = OColors.OnSurfaceVariant, style = MaterialTheme.typography.bodyMedium,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            FilledTonalButton(onClick = onExport, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.board_export_png)) }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onDelete) { Icon(Icons.Default.Delete, stringResource(R.string.delete_board)) }
        }
    }
}

/** 新しいマーカーボード。名前が決まれば作れる。並びや大きさは標準のままでよいので、たたんでおく。 */
@Composable
private fun NewBoardDialog(defaultName: String, onCreate: (MarkerBoard) -> Unit, onDismiss: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(defaultName) }
    var dict by rememberSaveable { mutableStateOf(MarkerDictionary.ARUCO_4X4_50) }
    var cols by rememberSaveable { mutableIntStateOf(2) }
    var rows by rememberSaveable { mutableIntStateOf(2) }
    var size by rememberSaveable { mutableDoubleStateOf(40.0) }
    var sep by rememberSaveable { mutableDoubleStateOf(10.0) }
    var firstId by rememberSaveable { mutableIntStateOf(0) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.board_new)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
                TextInput(stringResource(R.string.name), name) { name = it }
                NumberField(stringResource(R.string.marker_size_mm), size) { v -> v?.let { size = it.coerceAtLeast(5.0) } }
                ExpandableCard(stringResource(R.string.board_layout), summary = "$cols × $rows") {
                    NumberField(stringResource(R.string.columns), cols.toDouble()) { v -> v?.let { cols = it.toInt().coerceIn(1, 10) } }
                    NumberField(stringResource(R.string.rows), rows.toDouble()) { v -> v?.let { rows = it.toInt().coerceIn(1, 10) } }
                    NumberField(stringResource(R.string.separation_mm), sep) { v -> v?.let { sep = it.coerceAtLeast(0.0) } }
                    PickerField(stringResource(R.string.dictionary), MarkerDictionary.entries.toList(), dict, { it.openCvName.removePrefix("DICT_") }) { dict = it }
                    NumberField(stringResource(R.string.first_id), firstId.toDouble()) { v -> v?.let { firstId = it.toInt().coerceAtLeast(0) } }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = {
                val id = "board_" + UUID.randomUUID().toString().take(8)
                onCreate(
                    if (cols * rows == 1) MarkerBoard.single(id, name.trim(), dict, firstId, size)
                    else MarkerBoard.grid(id, name.trim(), dict, cols, rows, size, sep, firstId),
                )
            }) { Text(stringResource(R.string.action_create)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}
