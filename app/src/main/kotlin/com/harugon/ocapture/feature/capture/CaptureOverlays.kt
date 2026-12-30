package com.harugon.ocapture.feature.capture

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import com.harugon.ocapture.core.designsystem.DarkPalette
import com.harugon.ocapture.core.model.AnchorType
import com.harugon.ocapture.core.model.AspectRatioOption
import com.harugon.ocapture.core.model.CropMath
import com.harugon.ocapture.core.model.NormalizedPoint
import com.harugon.ocapture.core.model.OverlayStyle
import com.harugon.ocapture.core.model.Size2
import com.harugon.ocapture.core.sensor.MotionState
import kotlinx.coroutines.delay
import kotlin.math.abs

/** ふだんの表示で、水平とみなして水準器を隠す傾き（度）。 */
private const val LEVEL_HIDE_DEG = 1.0

/** 基準画像のオーバーレイ（ALN-001）。通常・グレー・エッジ・差分・点滅に対応する。 */
@Composable
fun ReferenceOverlay(state: CaptureUiState, modifier: Modifier = Modifier) {
    val o = state.overlay
    if (!o.visible || state.reference == null) return
    var shown by remember { mutableStateOf(true) }
    LaunchedEffect(o.blink, o.blinkIntervalMs) {
        shown = true
        while (o.blink) {
            delay(o.blinkIntervalMs.coerceAtLeast(100))
            shown = !shown
        }
    }
    if (!shown) return
    val bmp: Bitmap? = when (o.style) {
        OverlayStyle.NORMAL, OverlayStyle.GRAYSCALE -> state.referenceBitmap
        OverlayStyle.EDGES -> state.referenceEdges
        OverlayStyle.DIFFERENCE -> state.analysis?.difference
    } ?: return
    val filter = if (o.style == OverlayStyle.GRAYSCALE) ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) }) else null
    val alpha = when {
        o.showReferenceOnly -> 1f
        o.style == OverlayStyle.DIFFERENCE -> 1f
        else -> o.opacity
    }
    Image(
        bitmap = bmp!!.asImageBitmap(),
        contentDescription = null,
        modifier = modifier.fillMaxSize().alpha(alpha),
        contentScale = ContentScale.FillBounds,
        colorFilter = filter,
    )
}

/** 解析由来のビットマップ（ゼブラ・ピーキング）。 */
@Composable
fun AnalysisBitmaps(state: CaptureUiState, detailed: Boolean, modifier: Modifier = Modifier) {
    val a = state.analysis ?: return
    val assist = state.shownAssist(detailed)
    Box(modifier.fillMaxSize()) {
        if (assist.zebra) a.zebra?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds) }
        if (assist.focusPeaking) a.peaking?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds) }
    }
}

/** グリッド・中心線・セーフエリア・クロップ枠・構図ガイド・マーカー・アンカー・フォーカス点・水準器を描く。 */
@Composable
fun GuideCanvas(state: CaptureUiState, motion: MotionState?, displayRotationDeg: Int, detailed: Boolean, modifier: Modifier = Modifier) {
    Canvas(modifier.fillMaxSize()) {
        val a = state.shownAssist(detailed)
        val line = Color.White.copy(alpha = 0.45f)
        if (a.grid) {
            for (i in 1..2) {
                drawLine(line, Offset(size.width * i / 3f, 0f), Offset(size.width * i / 3f, size.height), 1.5f)
                drawLine(line, Offset(0f, size.height * i / 3f), Offset(size.width, size.height * i / 3f), 1.5f)
            }
        }
        if (a.centerLines) {
            val dash = PathEffect.dashPathEffect(floatArrayOf(12f, 10f))
            drawLine(DarkPalette.accent, Offset(size.width / 2, 0f), Offset(size.width / 2, size.height), 1.5f, pathEffect = dash)
            drawLine(DarkPalette.accent, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 1.5f, pathEffect = dash)
        }
        if (a.safeArea) {
            val m = 0.05f
            drawRect(Color.Yellow.copy(alpha = 0.6f), Offset(size.width * m, size.height * m), Size(size.width * (1 - 2 * m), size.height * (1 - 2 * m)), style = Stroke(2f))
        }
        a.cropAspect?.let { drawCropFrame(it) }
        state.reference?.roi?.let { r ->
            drawRect(DarkPalette.primary.copy(alpha = 0.7f), Offset(r.left * size.width, r.top * size.height), Size(r.width * size.width, r.height * size.height),
                style = Stroke(2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(16f, 8f))))
        }
        // 構図ガイド（UI-003）：点線で「ここに置く」を示し、必須項目がそろったら緑の実線に変える
        val matched = state.fullyMatched
        drawCompositionGuide(
            state.compositionGuide,
            color = if (matched) DarkPalette.matched else Color.White.copy(alpha = 0.9f),
            strokeWidth = 2.5f * density,
            dashed = !matched,
        )
        drawMarkers(state)
        drawAnchors(state)
        state.config.settings.focusPoint?.let { p ->
            val c = Offset(p.x * size.width, p.y * size.height)
            val s = size.minDimension * 0.06f
            drawRect(DarkPalette.accent, Offset(c.x - s, c.y - s), Size(2 * s, 2 * s), style = Stroke(3f))
        }
        if (a.level && motion != null) drawLevel(motion, displayRotationDeg, onlyWhenTilted = !detailed)
    }
}

private fun DrawScope.drawCropFrame(aspect: AspectRatioOption) {
    val w = size.width.toInt().coerceAtLeast(1)
    val h = size.height.toInt().coerceAtLeast(1)
    val r = CropMath.centerCrop(Size2(w, h), aspect)
    val shade = Color.Black.copy(alpha = 0.45f)
    drawRect(shade, Offset.Zero, Size(size.width, r.top.toFloat()))
    drawRect(shade, Offset(0f, r.bottom.toFloat()), Size(size.width, size.height - r.bottom))
    drawRect(shade, Offset(0f, r.top.toFloat()), Size(r.left.toFloat(), r.height.toFloat()))
    drawRect(shade, Offset(r.right.toFloat(), r.top.toFloat()), Size(size.width - r.right, r.height.toFloat()))
    drawRect(Color.White, Offset(r.left.toFloat(), r.top.toFloat()), Size(r.width.toFloat(), r.height.toFloat()), style = Stroke(2f))
}

private fun DrawScope.drawMarkers(state: CaptureUiState) {
    val markers = state.analysis?.markers ?: return
    markers.forEach { m ->
        if (m.corners.size < 4) return@forEach
        val path = Path().apply {
            moveTo(m.corners[0].x * size.width, m.corners[0].y * size.height)
            for (i in 1 until 4) lineTo(m.corners[i].x * size.width, m.corners[i].y * size.height)
            close()
        }
        drawPath(path, if (m.known) DarkPalette.matched else DarkPalette.unknown, style = Stroke(3f))
        drawCircle(DarkPalette.error, 6f, Offset(m.corners[0].x * size.width, m.corners[0].y * size.height))
    }
}

private fun DrawScope.drawAnchors(state: CaptureUiState) {
    // 基準画像のアンカーを優先し、なければプリセットのアンカー（配布用ガイド線）を表示する
    val anchors = state.displayAnchors.anchors
    if (anchors.isEmpty()) return
    val observed = state.analysis?.anchors.orEmpty().associateBy { it.anchorId }
    fun o(p: NormalizedPoint) = Offset(p.x * size.width, p.y * size.height)
    val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 6f))
    anchors.forEach { a ->
        val color = a.displayColor?.let { Color(it.toInt()) } ?: DarkPalette.primary
        val pts = a.points
        when (a.type) {
            AnchorType.HORIZONTAL_LINE -> when {
                pts.size >= 2 -> drawLine(color, o(pts[0]), o(pts[1]), 3f, pathEffect = dash)
                // 1点だけのときは画面幅いっぱいの水平線
                pts.size == 1 -> drawLine(color, Offset(0f, pts[0].y * size.height), Offset(size.width, pts[0].y * size.height), 3f, pathEffect = dash)
            }
            AnchorType.VERTICAL_LINE -> when {
                pts.size >= 2 -> drawLine(color, o(pts[0]), o(pts[1]), 3f, pathEffect = dash)
                pts.size == 1 -> drawLine(color, Offset(pts[0].x * size.width, 0f), Offset(pts[0].x * size.width, size.height), 3f, pathEffect = dash)
            }
            AnchorType.LINE, AnchorType.REFERENCE_SCALE ->
                if (pts.size >= 2) drawLine(color, o(pts[0]), o(pts[1]), 3f, pathEffect = dash)
            AnchorType.BOUNDING_BOX, AnchorType.ROI -> if (pts.size >= 2) {
                val l = minOf(pts[0].x, pts[1].x); val t = minOf(pts[0].y, pts[1].y)
                drawRect(color, Offset(l * size.width, t * size.height), Size(abs(pts[1].x - pts[0].x) * size.width, abs(pts[1].y - pts[0].y) * size.height), style = Stroke(2f))
            }
            else -> pts.forEach { drawCircle(color, 8f, o(it), style = Stroke(2f)) }
        }
        observed[a.id]?.let { obs ->
            val c = if (obs.errorRatio <= state.tolerance.anchorErrorPercent / 100.0) DarkPalette.matched else DarkPalette.adjust
            obs.observed.forEachIndexed { i, p ->
                drawCircle(c, 6f, o(p))
                pts.getOrNull(i)?.let { r -> drawLine(c, o(r), o(p), 2f) }
            }
        }
    }
}

/**
 * 水準器（UI-002）。横持ち・縦持ちは画面回転で補正し、真上・真下向きでは気泡で表示する。
 * [onlyWhenTilted] なら、水平のときは何も描かず、傾いたときだけ知らせる。
 */
private fun DrawScope.drawLevel(m: MotionState, displayRotationDeg: Int, onlyWhenTilted: Boolean) {
    val center = Offset(size.width / 2, size.height / 2)
    if (m.isFlat) {
        if (onlyWhenTilted && m.flatTiltDeg < LEVEL_HIDE_DEG) return
        val r = size.minDimension * 0.12f
        drawCircle(Color.White.copy(alpha = 0.6f), r, center, style = Stroke(2f))
        val k = r / 10f
        val bubble = Offset(center.x + (m.rollDeg.toFloat().coerceIn(-10f, 10f)) * k, center.y + (m.pitchDeg.toFloat().coerceIn(-10f, 10f)) * k)
        val ok = m.flatTiltDeg < 0.5
        drawCircle(if (ok) DarkPalette.matched else DarkPalette.adjust, r * 0.18f, if (ok) center else bubble)
        return
    }
    val roll = normalizeRoll(m.rollDeg - displayRotationDeg)
    if (onlyWhenTilted && abs(roll) < LEVEL_HIDE_DEG) return
    val ok = abs(roll) < 0.5
    val len = size.minDimension * 0.35f
    rotate(-roll.toFloat(), center) {
        drawLine(if (ok) DarkPalette.matched else Color.White, Offset(center.x - len, center.y), Offset(center.x - len * 0.25f, center.y), 3f)
        drawLine(if (ok) DarkPalette.matched else Color.White, Offset(center.x + len * 0.25f, center.y), Offset(center.x + len, center.y), 3f)
    }
    drawLine(DarkPalette.accent.copy(alpha = 0.7f), Offset(center.x - len * 0.2f, center.y), Offset(center.x + len * 0.2f, center.y), 1.5f)
}

internal fun normalizeRoll(deg: Double): Double {
    var d = ((deg % 360) + 360) % 360
    if (d > 180) d -= 360
    // 90度単位の回転は持ち方の違いとして扱い、最も近い水平からのずれを返す
    while (d > 45) d -= 90
    while (d < -45) d += 90
    return d
}
