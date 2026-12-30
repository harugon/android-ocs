package com.harugon.ocapture.feature.capture

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import com.harugon.ocapture.core.model.CompositionGuide
import com.harugon.ocapture.core.model.GuideShape
import com.harugon.ocapture.core.model.GuideShapeType
import com.harugon.ocapture.core.model.NormalizedPoint
import kotlin.math.abs
import kotlin.math.hypot

/**
 * 構図ガイド（UI-003）を描く。撮影画面と構図カードの縮小図で同じ見た目にする。
 *
 * 点線＝「ここに合わせる」、実線＝「合っている」。どんな背景でも見えるよう、
 * 線の下に半透明の黒い縁取りを敷く（[shadow]）。
 */
internal fun DrawScope.drawCompositionGuide(
    guide: CompositionGuide,
    color: Color,
    strokeWidth: Float,
    dashed: Boolean = true,
    shadow: Boolean = true,
) {
    if (guide.isEmpty) return
    val dash = if (dashed) PathEffect.dashPathEffect(floatArrayOf(strokeWidth * 4f, strokeWidth * 2.6f)) else null
    guide.shapes.filter { it.isComplete }.forEach { shape ->
        val path = shape.toPath(size)
        if (shadow) {
            // 縁取りも同じ点線にする（実線だと二重線に見えるため）
            drawPath(path, Color.Black.copy(alpha = 0.4f), style = Stroke(strokeWidth * 1.9f, cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = dash))
        }
        drawPath(path, color, style = Stroke(strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = dash))
    }
}

private fun GuideShape.toPath(size: Size): Path {
    fun o(p: NormalizedPoint) = Offset(p.x * size.width, p.y * size.height)
    return Path().apply {
        when (type) {
            GuideShapeType.SUBJECT_BOX -> {
                val a = o(points[0]); val b = o(points[1])
                addRect(androidx.compose.ui.geometry.Rect(minOf(a.x, b.x), minOf(a.y, b.y), maxOf(a.x, b.x), maxOf(a.y, b.y)))
            }
            GuideShapeType.LINE -> {
                moveTo(o(points[0]).x, o(points[0]).y)
                lineTo(o(points[1]).x, o(points[1]).y)
            }
            GuideShapeType.POLYLINE -> {
                moveTo(o(points[0]).x, o(points[0]).y)
                points.drop(1).forEach { lineTo(o(it).x, o(it).y) }
            }
            GuideShapeType.CIRCLE -> {
                val c = o(points[0]); val e = o(points[1])
                // 半径は中心から円周上の点までの画面上の距離（縦横比が違っても楕円にならない）
                val r = hypot(abs(e.x - c.x), abs(e.y - c.y))
                addOval(androidx.compose.ui.geometry.Rect(c.x - r, c.y - r, c.x + r, c.y + r))
            }
        }
    }
}
