package com.harugon.ocapture.feature.gallery

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.harugon.ocapture.R
import com.harugon.ocapture.core.designsystem.ChoiceSelector
import com.harugon.ocapture.core.designsystem.MonoValue
import com.harugon.ocapture.core.designsystem.OColors
import com.harugon.ocapture.core.designsystem.SectionCard
import com.harugon.ocapture.core.designsystem.Spacing
import com.harugon.ocapture.core.model.CaptureMetadata
import com.harugon.ocapture.core.model.CaptureRecord
import com.harugon.ocapture.core.model.ExposureMath
import com.harugon.ocapture.core.vision.ImageAnalysis
import com.harugon.ocapture.core.vision.OpenCv
import com.harugon.ocapture.ui.ScreenScaffold
import com.harugon.ocapture.ui.ZoomState
import com.harugon.ocapture.ui.formatDateTimeSeconds
import com.harugon.ocapture.ui.label
import com.harugon.ocapture.ui.presetName
import com.harugon.ocapture.ui.rememberCaptureBitmap
import com.harugon.ocapture.ui.rememberZoomState
import com.harugon.ocapture.ui.zoomable
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class CompareMode(val res: Int) {
    SIDE_BY_SIDE(R.string.compare_side), VERTICAL(R.string.compare_vertical), OVERLAY(R.string.compare_overlay),
    SLIDER(R.string.compare_slider), DIFFERENCE(R.string.compare_difference),
}

/** 比較表示（仕様書12章）。ズームは2画像で同期する。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CompareScreen(vm: GalleryViewModel, idA: String, idB: String, onBack: () -> Unit) {
    var a by remember { mutableStateOf<CaptureRecord?>(null) }
    var b by remember { mutableStateOf<CaptureRecord?>(null) }
    LaunchedEffect(idA, idB) { a = vm.capture(idA); b = vm.capture(idB) }
    val bmpA = rememberCaptureBitmap(vm.storage, a, 2048)
    val bmpB = rememberCaptureBitmap(vm.storage, b, 2048)
    // 最初は境目をドラッグして見比べるスライダー表示（UI-005）。ずれが一目で分かる
    var mode by remember { mutableStateOf(CompareMode.SLIDER) }
    var opacity by remember { mutableFloatStateOf(0.5f) }
    var split by remember { mutableFloatStateOf(0.5f) }
    val zoom = rememberZoomState()
    val diff by produceState<Bitmap?>(null, bmpA, bmpB, mode) {
        value = if (mode == CompareMode.DIFFERENCE && bmpA != null && bmpB != null) withContext(Dispatchers.Default) { difference(bmpA, bmpB) } else null
    }
    ScreenScaffold(compact = true, title = stringResource(R.string.compare_title), onBack = onBack) { mod ->
        BoxWithConstraints(mod.fillMaxSize()) {
        // 横向きでは写真が画面からはみ出さない高さにする
        val viewHeight = minOf(440.dp, maxHeight * 0.75f)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            ChoiceSelector(CompareMode.entries, mode, label = { stringResource(it.res) }, onSelect = { m -> mode = m; zoom.reset() }, modifier = Modifier.padding(Spacing.s))
            Box(Modifier.fillMaxWidth().height(viewHeight).background(Color.Black).clipToBounds()) {
                when (mode) {
                    CompareMode.SIDE_BY_SIDE -> Row(Modifier.fillMaxSize()) {
                        Pane(bmpA, zoom, Modifier.weight(1f))
                        Pane(bmpB, zoom, Modifier.weight(1f))
                    }
                    CompareMode.VERTICAL -> Column(Modifier.fillMaxSize()) {
                        Pane(bmpA, zoom, Modifier.weight(1f))
                        Pane(bmpB, zoom, Modifier.weight(1f))
                    }
                    CompareMode.OVERLAY -> Box(Modifier.fillMaxSize()) {
                        Pane(bmpA, zoom, Modifier.fillMaxSize())
                        Pane(bmpB, zoom, Modifier.fillMaxSize().alpha(opacity))
                    }
                    CompareMode.SLIDER -> SliderCompare(bmpA, bmpB, zoom, split) { split = it }
                    CompareMode.DIFFERENCE -> Pane(diff, zoom, Modifier.fillMaxSize())
                }
            }
            when (mode) {
                CompareMode.OVERLAY -> Slider(opacity, { opacity = it }, Modifier.padding(horizontal = 16.dp))
                CompareMode.SLIDER -> Slider(split, { split = it }, Modifier.padding(horizontal = 16.dp))
                else -> Unit
            }
            val time = { r: CaptureRecord? -> r?.let { formatDateTimeSeconds(it.capturedAtEpochMs) }.orEmpty() }
            Text(
                stringResource(R.string.compare_labels, time(a), time(b)), Modifier.padding(horizontal = Spacing.l, vertical = Spacing.s),
                style = MaterialTheme.typography.bodyMedium, color = OColors.OnSurfaceVariant,
            )
            Text(stringResource(R.string.compare_hint), Modifier.padding(horizontal = Spacing.l), style = MaterialTheme.typography.bodySmall, color = OColors.OnSurfaceVariant)
            if (a != null && b != null) MetadataCompare(a!!.metadata, b!!.metadata)
        }
        }
    }
}

/**
 * 境目をドラッグして2枚を見比べる表示（UI-005）。左がA、右がB。
 * 境目のつまみだけがドラッグを受け、それ以外の場所ではピンチズームが効く。
 */
@Composable
private fun SliderCompare(bmpA: Bitmap?, bmpB: Bitmap?, zoom: ZoomState, split: Float, onSplit: (Float) -> Unit) {
    val handleLabel = stringResource(R.string.compare_drag_handle)
    // ドラッグ中も最新の位置から動かす（pointerInput の中は最初の値を覚えたままになるため）
    val currentSplit by rememberUpdatedState(split)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val widthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        Pane(bmpA, zoom, Modifier.fillMaxSize())
        Pane(bmpB, zoom, Modifier.fillMaxSize().drawWithContent {
            clipRect(left = size.width * split) { this@drawWithContent.drawContent() }
        })
        Canvas(Modifier.fillMaxSize()) {
            drawLine(Color.White, Offset(size.width * split, 0f), Offset(size.width * split, size.height), 2f * density)
        }
        CompareChip("A", Modifier.align(Alignment.BottomStart).padding(Spacing.m))
        CompareChip("B", Modifier.align(Alignment.BottomEnd).padding(Spacing.m))
        // つまみ：幅48dpの縦長の当たり判定。中央に丸い ‹ › を出す
        val handleWidth = 48.dp
        Box(
            Modifier.fillMaxHeight().width(handleWidth)
                .offset { IntOffset((widthPx * split - handleWidth.toPx() / 2).roundToInt(), 0) }
                .pointerInput(widthPx) {
                    detectHorizontalDragGestures { change, dx ->
                        change.consume()
                        onSplit((currentSplit + dx / widthPx).coerceIn(0f, 1f))
                    }
                }
                .semantics { contentDescription = handleLabel },
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.size(36.dp).clip(CircleShape).background(Color.White), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.UnfoldMore, null, tint = Color.Black, modifier = Modifier.size(22.dp).rotate(90f))
            }
        }
    }
}

@Composable
private fun CompareChip(text: String, modifier: Modifier) {
    Text(
        text, color = Color.White, style = MaterialTheme.typography.labelLarge,
        modifier = modifier.clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.55f)).padding(horizontal = 12.dp, vertical = 4.dp),
    )
}

@Composable
private fun Pane(bmp: Bitmap?, zoom: ZoomState, modifier: Modifier) {
    Box(modifier.clipToBounds()) {
        if (bmp != null) Image(bmp.asImageBitmap(), null, Modifier.fillMaxSize().zoomable(zoom), contentScale = ContentScale.Fit)
    }
}

/** 2画像の差分（大きさを揃えて絶対差を強調）。 */
private fun difference(a: Bitmap, b: Bitmap): Bitmap? = runCatching {
    if (!OpenCv.ensureInitialized()) return null
    val ga = OpenCv.grayOf(a)
    val gb0 = OpenCv.grayOf(b)
    val gb = OpenCv.resizeTo(gb0, com.harugon.ocapture.core.model.Size2(ga.cols(), ga.rows()))
    gb0.release()
    ImageAnalysis.difference(ga, gb).also { ga.release(); gb.release() }
}.getOrNull()

@Composable
private fun MetadataCompare(a: CaptureMetadata, b: CaptureMetadata) {
    val rows = listOf(
        stringResource(R.string.presets) to (a.presetSnapshot?.let { presetName(it) } to b.presetSnapshot?.let { presetName(it) }),
        stringResource(R.string.meta_camera) to (listOfNotNull(a.cameraId, a.physicalCameraId.actual).joinToString("/") to listOfNotNull(b.cameraId, b.physicalCameraId.actual).joinToString("/")),
        stringResource(R.string.resolution) to (a.resolution?.toString() to b.resolution?.toString()),
        "ISO" to (a.iso.actual?.toString() to b.iso.actual?.toString()),
        stringResource(R.string.meta_shutter) to (a.exposureTimeNs.actual?.let { ExposureMath.formatShutter(it) } to b.exposureTimeNs.actual?.let { ExposureMath.formatShutter(it) }),
        stringResource(R.string.meta_focus_distance) to (a.focusDistanceDiopter.actual?.let { "%.2f D".format(it) } to b.focusDistanceDiopter.actual?.let { "%.2f D".format(it) }),
        stringResource(R.string.meta_wb_mode) to (a.whiteBalanceMode.actual?.let { label(it) } to b.whiteBalanceMode.actual?.let { label(it) }),
        stringResource(R.string.wb_gains) to (a.wbGains.actual?.let { "%.2f/%.2f".format(it.r, it.b) } to b.wbGains.actual?.let { "%.2f/%.2f".format(it.r, it.b) }),
        stringResource(R.string.meta_zoom) to (a.zoomRatio.actual?.toString() to b.zoomRatio.actual?.toString()),
        stringResource(R.string.meta_pose) to (a.pose?.let { "%.0f mm".format(it.distanceMm) } to b.pose?.let { "%.0f mm".format(it.distanceMm) }),
        stringResource(R.string.quality) to (a.quality?.worst?.let { label(it) } to b.quality?.worst?.let { label(it) }),
    )
    SectionCard(stringResource(R.string.compare_metadata), Modifier.padding(Spacing.m), subtitle = stringResource(R.string.compare_metadata_note)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
            Box(Modifier.weight(1f))
            listOf("A", "B").forEach { Text(it, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge) }
        }
        rows.forEach { (k, v) ->
            val same = v.first == v.second
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(k, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = OColors.OnSurfaceVariant)
                Text(v.first ?: "—", Modifier.weight(1f), style = MonoValue, color = if (same) Color.Unspecified else OColors.Adjust)
                Text(v.second ?: "—", Modifier.weight(1f), style = MonoValue, color = if (same) Color.Unspecified else OColors.Adjust,
                    fontWeight = if (same) FontWeight.Normal else FontWeight.SemiBold)
            }
        }
        if (a.pose != null && b.pose != null) {
            val d = com.harugon.ocapture.core.model.PoseMath.delta(a.pose!!, b.pose!!)
            Text(stringResource(R.string.compare_pose_delta, d.rightMm, d.downMm, d.forwardMm, d.tiltUpDeg, d.panRightDeg, d.rollClockwiseDeg), style = MonoValue)
        }
    }
}
