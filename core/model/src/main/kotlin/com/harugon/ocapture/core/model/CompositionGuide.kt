package com.harugon.ocapture.core.model

import kotlinx.serialization.Serializable

/**
 * 構図ガイドの図形の種類（UI-003）。
 *
 * - [SUBJECT_BOX]：被写体を収める範囲。points[0]=左上, points[1]=右下。
 * - [LINE]：床・壁の境目などに合わせる直線。points[0]→points[1]。
 * - [POLYLINE]：机の角などの折れ線。3点以上。
 * - [CIRCLE]：被写体の中心と大きさ。points[0]=中心, points[1]=円周上の1点。
 */
@Serializable
enum class GuideShapeType { SUBJECT_BOX, LINE, POLYLINE, CIRCLE }

/** 構図ガイドの図形1つ。座標はプレビューに対する正規化座標（0〜1）。 */
@Serializable
data class GuideShape(
    val type: GuideShapeType,
    val points: List<NormalizedPoint>,
) {
    val requiredPointCount: Int get() = if (type == GuideShapeType.POLYLINE) 3 else 2
    val isComplete: Boolean get() = points.size >= requiredPointCount
}

/**
 * 構図ガイド（UI-003）。基準画像がなくても「被写体をどこに置くか」を点線の図形で示す。
 *
 * アンカー（ALN-030）と違って追跡・照合には使わず、表示だけに使う。
 * そのため一致度の判定や自動シャッターの条件には影響しない。
 */
@Serializable
data class CompositionGuide(val shapes: List<GuideShape> = emptyList()) {
    val isEmpty: Boolean get() = shapes.none { it.isComplete }
}

/** 標準プリセットの構図ガイドと、表示するガイドの決定。 */
object CompositionGuides {
    private fun p(x: Float, y: Float) = NormalizedPoint(x, y)
    private fun box(l: Float, t: Float, r: Float, b: Float) = GuideShape(GuideShapeType.SUBJECT_BOX, listOf(p(l, t), p(r, b)))
    private fun line(x0: Float, y0: Float, x1: Float, y1: Float) = GuideShape(GuideShapeType.LINE, listOf(p(x0, y0), p(x1, y1)))
    private fun circle(cx: Float, cy: Float, r: Float) = GuideShape(GuideShapeType.CIRCLE, listOf(p(cx, cy), p(cx + r, cy)))

    /** 正面・背面：被写体を中央に置き、接地面の線を下に合わせる。 */
    private val STRAIGHT_ON = CompositionGuide(listOf(box(0.22f, 0.24f, 0.78f, 0.74f), line(0.06f, 0.78f, 0.94f, 0.78f)))

    private val builtIn: Map<String, CompositionGuide> = mapOf(
        BuiltInPresets.FRONT to STRAIGHT_ON,
        BuiltInPresets.BACK to STRAIGHT_ON,
        // 真横：横長の被写体を想定して少し広めの枠
        BuiltInPresets.SIDE to CompositionGuide(listOf(box(0.2f, 0.3f, 0.8f, 0.74f), line(0.05f, 0.78f, 0.95f, 0.78f))),
        // 斜め45°：机の手前の角が「へ」の字に見える
        BuiltInPresets.OBLIQUE_45 to CompositionGuide(
            listOf(
                box(0.3f, 0.24f, 0.7f, 0.68f),
                GuideShape(GuideShapeType.POLYLINE, listOf(p(0f, 0.72f), p(0.5f, 0.46f), p(1f, 0.72f))),
            ),
        ),
        // 真上・俯瞰：中央の正方形に収めて中心を合わせる
        BuiltInPresets.TOP_DOWN to CompositionGuide(listOf(box(0.2f, 0.25f, 0.8f, 0.75f), circle(0.5f, 0.5f, 0.04f))),
        // マクロ：見せたい部分を中央の円に入れる
        BuiltInPresets.MACRO to CompositionGuide(listOf(circle(0.5f, 0.5f, 0.22f))),
        BuiltInPresets.PRODUCT_COMPARISON to STRAIGHT_ON,
        // カラーチャート：チャートを中央の枠いっぱいに
        BuiltInPresets.COLOR_CHART to CompositionGuide(listOf(box(0.18f, 0.32f, 0.82f, 0.68f))),
    )

    /** 標準プリセットの既定の構図ガイド。ないときは空。 */
    fun builtInFor(presetId: String): CompositionGuide = builtIn[presetId] ?: CompositionGuide()

    /**
     * プリセットで表示する構図ガイド。プリセットに書かれたガイドを優先し、
     * なければ標準プリセットの既定ガイドを使う（端末に保存済みの標準プリセットにも表示されるように）。
     */
    fun forPreset(preset: CapturePreset?): CompositionGuide {
        if (preset == null) return CompositionGuide()
        return preset.guide.takeIf { !it.isEmpty } ?: builtInFor(preset.id)
    }
}
