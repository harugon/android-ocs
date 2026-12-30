package com.harugon.ocapture.core.model

import kotlinx.serialization.Serializable

/** 位置合わせモード（仕様書6.1節）。Hybridは複数を同時に有効化した状態として表す。 */
@Serializable
enum class AlignmentMode { FREE, OVERLAY, FEATURE, MARKER, ANCHOR }

@Serializable
data class AlignmentModes(val enabled: Set<AlignmentMode> = setOf(AlignmentMode.FREE)) {
    /** 位置のずれを測れるモードが入っている（オーバーレイは重ねて見せるだけで、測らない）。 */
    val measuresPosition: Boolean get() = enabled.any { it == AlignmentMode.FEATURE || it == AlignmentMode.MARKER || it == AlignmentMode.ANCHOR }
    val isHybrid: Boolean get() = enabled.count { it != AlignmentMode.FREE } > 1
    operator fun contains(mode: AlignmentMode) = mode in enabled
    fun toggle(mode: AlignmentMode): AlignmentModes {
        if (mode == AlignmentMode.FREE) return AlignmentModes(setOf(AlignmentMode.FREE))
        val next = enabled - AlignmentMode.FREE
        val toggled = if (mode in next) next - mode else next + mode
        return AlignmentModes(toggled.ifEmpty { setOf(AlignmentMode.FREE) })
    }
}

@Serializable
enum class OverlayStyle { NORMAL, GRAYSCALE, EDGES, DIFFERENCE }

/** オーバーレイ表示設定（ALN-001）。 */
@Serializable
data class OverlaySettings(
    val visible: Boolean = true,
    val opacity: Float = 0.5f,
    val style: OverlayStyle = OverlayStyle.NORMAL,
    val blink: Boolean = false,
    val blinkIntervalMs: Long = 500,
    val showReferenceOnly: Boolean = false,
)

@Serializable
enum class FeatureAlgorithm { ORB, AKAZE }

@Serializable
enum class TransformModel { SIMILARITY, AFFINE, HOMOGRAPHY }

/** 特徴点マッチングのパラメータ（ALN-011）。 */
@Serializable
data class FeatureParams(
    val algorithm: FeatureAlgorithm = FeatureAlgorithm.ORB,
    val maxFeatures: Int = 1500,
    val ratioTest: Float = 0.75f,
    val crossCheck: Boolean = true,
    val ransacThresholdPx: Double = 3.0,
    val transformModel: TransformModel = TransformModel.SIMILARITY,
)

/**
 * 特徴点マッチングによる誤差（ALN-012）。
 * 値は解析画像のピクセル単位。[analysisSize] を併記して記録する（仕様書8.2節）。
 * 変換は「基準画像 → 現在フレーム」。
 */
@Serializable
data class FeatureMetrics(
    val dxPx: Double,
    val dyPx: Double,
    /** 画像上の回転（度）。画面上で時計回りが正。 */
    val rotationDeg: Double,
    /** 相対倍率。1.0より大きいと被写体が大きく写っている。 */
    val scale: Double,
    val inliers: Int,
    val matches: Int,
    val inlierRatio: Double,
    val reprojectionErrorPx: Double,
    /** 特徴点の空間的分布（グリッド被覆率 0〜1）。 */
    val coverage: Double,
    val confidence: Double,
    val analysisSize: Size2,
    val model: TransformModel = TransformModel.SIMILARITY,
    /** 3x3変換行列（行優先）。 */
    val transform: List<Double> = emptyList(),
) {
    val dxRatio: Double get() = dxPx / analysisSize.width.coerceAtLeast(1)
    val dyRatio: Double get() = dyPx / analysisSize.height.coerceAtLeast(1)
}

/** 基準画像の特徴点（ALN-010）。記述子はバイナリで保存する。 */
@Serializable
data class FeatureSet(
    val id: String,
    val referenceImageId: String,
    val algorithm: FeatureAlgorithm,
    val imageSize: Size2,
    val keypointCount: Int,
    /** ファイル名（アプリ専用領域内）。 */
    val dataFile: String,
    val roi: NormalizedRect? = null,
    val exclusions: List<NormalizedRect> = emptyList(),
    val createdAtEpochMs: Long,
)

/** マーカーの辞書（ArUco / AprilTag）。名前はOpenCVの定義名に対応する。 */
@Serializable
enum class MarkerDictionary(val family: String, val openCvName: String) {
    ARUCO_4X4_50("ArUco", "DICT_4X4_50"),
    ARUCO_4X4_100("ArUco", "DICT_4X4_100"),
    ARUCO_5X5_100("ArUco", "DICT_5X5_100"),
    ARUCO_6X6_250("ArUco", "DICT_6X6_250"),
    ARUCO_ORIGINAL("ArUco", "DICT_ARUCO_ORIGINAL"),
    APRILTAG_16H5("AprilTag", "DICT_APRILTAG_16h5"),
    APRILTAG_25H9("AprilTag", "DICT_APRILTAG_25h9"),
    APRILTAG_36H10("AprilTag", "DICT_APRILTAG_36h10"),
    APRILTAG_36H11("AprilTag", "DICT_APRILTAG_36h11"),
}

/** 平面上に配置されたマーカー1枚。座標はボード座標系（mm）で、マーカー左上角の位置。 */
@Serializable
data class MarkerPlacement(
    val id: Int,
    val xMm: Double,
    val yMm: Double,
    val sizeMm: Double,
    /** ボード平面内の回転（度）。 */
    val rotationDeg: Double = 0.0,
)

/**
 * マーカーボード（ALN-020）。
 * ボード座標系：X 右、Y 下、Z ボード奥向き（右手系）。単位 mm。
 */
@Serializable
data class MarkerBoard(
    val id: String,
    val name: String,
    val dictionary: MarkerDictionary = MarkerDictionary.ARUCO_4X4_50,
    val markers: List<MarkerPlacement>,
    val note: String? = null,
) {
    /** 各マーカーの4隅（左上・右上・右下・左下）のボード座標（mm, z=0）。 */
    fun cornersOf(placement: MarkerPlacement): List<Triple<Double, Double, Double>> {
        val s = placement.sizeMm
        val rad = Math.toRadians(placement.rotationDeg)
        val c = kotlin.math.cos(rad)
        val sn = kotlin.math.sin(rad)
        val local = listOf(0.0 to 0.0, s to 0.0, s to s, 0.0 to s)
        return local.map { (lx, ly) ->
            Triple(placement.xMm + lx * c - ly * sn, placement.yMm + lx * sn + ly * c, 0.0)
        }
    }

    companion object {
        fun single(id: String, name: String, dictionary: MarkerDictionary, markerId: Int, sizeMm: Double) =
            MarkerBoard(id, name, dictionary, listOf(MarkerPlacement(markerId, 0.0, 0.0, sizeMm)))

        /** 格子状ボード。 */
        fun grid(
            id: String, name: String, dictionary: MarkerDictionary,
            columns: Int, rows: Int, markerSizeMm: Double, separationMm: Double, firstId: Int = 0,
        ): MarkerBoard {
            val markers = buildList {
                var mid = firstId
                for (r in 0 until rows) for (c in 0 until columns) {
                    add(MarkerPlacement(mid++, c * (markerSizeMm + separationMm), r * (markerSizeMm + separationMm), markerSizeMm))
                }
            }
            return MarkerBoard(id, name, dictionary, markers)
        }
    }
}

/**
 * カメラ姿勢（ALN-021）。
 * [rotation] はワールド（ボード）座標→カメラ座標の回転行列（行優先 3x3）、
 * [translation] は同変換の並進（mm）。カメラ座標系はOpenCV準拠（X 右、Y 下、Z 前方）。
 */
@Serializable
data class CameraPose(
    val rotation: List<Double>,
    val translation: List<Double>,
    val reprojectionErrorPx: Double,
    val confidence: Double,
    val markerCount: Int,
    val cornerCount: Int,
    /** 平面姿勢の曖昧性（2解の再投影誤差比）。1に近いほど曖昧。 */
    val ambiguityRatio: Double? = null,
) {
    init {
        require(rotation.size == 9 && translation.size == 3)
    }

    /** カメラ中心のワールド座標（mm）：C = -Rᵀ t */
    val position: Vec3 get() = PoseMath.cameraCenter(rotation, translation)

    /** ボードまでの距離（mm）。 */
    val distanceMm: Double get() = Vec3(translation[0], translation[1], translation[2]).norm()

    /** 表示用のオイラー角（度）。 */
    val eulerDeg: Vec3 get() = PoseMath.eulerXYZDeg(rotation)
}

@Serializable
data class Vec3(val x: Double, val y: Double, val z: Double) {
    operator fun minus(o: Vec3) = Vec3(x - o.x, y - o.y, z - o.z)
    operator fun plus(o: Vec3) = Vec3(x + o.x, y + o.y, z + o.z)
    operator fun times(s: Double) = Vec3(x * s, y * s, z * s)
    fun norm() = kotlin.math.sqrt(x * x + y * y + z * z)
}

/**
 * 基準姿勢との差分。現在のカメラ座標系で表す。
 * 正の値：右へ、下へ、前へ（被写体に近づく）、上を向く、右を向く、時計回りに回す。
 */
@Serializable
data class PoseDelta(
    val rightMm: Double,
    val downMm: Double,
    val forwardMm: Double,
    val tiltUpDeg: Double,
    val panRightDeg: Double,
    val rollClockwiseDeg: Double,
)

@Serializable
enum class AnchorType { POINT, LINE, HORIZONTAL_LINE, VERTICAL_LINE, CENTER, BOUNDING_BOX, ROI, REFERENCE_SCALE }

@Serializable
enum class AnchorRole { FIXED, REFERENCE, MEASUREMENT, IGNORE }

/**
 * 任意基準点（ALN-030）。座標は基準画像に対する正規化座標。
 * LINE系は points[0]→points[1]、BOX系は points[0]=左上, points[1]=右下。
 */
@Serializable
data class Anchor(
    val id: String,
    val name: String,
    val type: AnchorType,
    val role: AnchorRole = AnchorRole.FIXED,
    val points: List<NormalizedPoint>,
    val priority: Int = 0,
    /** REFERENCE_SCALE の実寸（mm）。 */
    val realLengthMm: Double? = null,
    val color: Long? = null,
) {
    val requiredPointCount: Int
        get() = when (type) {
            AnchorType.POINT, AnchorType.CENTER -> 1
            AnchorType.HORIZONTAL_LINE, AnchorType.VERTICAL_LINE -> 1
            else -> 2
        }
    val isComplete: Boolean get() = points.size >= requiredPointCount

    /**
     * 描画用のARGB色。JSONで `0xRRGGBB`（アルファなし）と書かれた色は完全に透明になってしまうため、
     * アルファが0のときは不透明として扱う。
     */
    val displayColor: Long?
        get() = color?.let { if (it and 0xFF000000L == 0L) it or 0xFF000000L else it and 0xFFFFFFFFL }
}

@Serializable
data class AnchorSet(val anchors: List<Anchor> = emptyList()) {
    val fixed: List<Anchor> get() = anchors.filter { it.role == AnchorRole.FIXED && it.isComplete }.sortedByDescending { it.priority }
    val measurement: List<Anchor> get() = anchors.filter { it.role == AnchorRole.MEASUREMENT && it.isComplete }

    companion object {
        /**
         * 撮影画面に表示するアンカー。基準画像にアンカーがあればそれを優先し、
         * なければプリセットに書かれたアンカー（JSONで配布したガイド線など）を使う。
         */
        fun forDisplay(reference: AnchorSet?, preset: AnchorSet?): AnchorSet =
            reference?.takeIf { it.anchors.isNotEmpty() } ?: preset ?: AnchorSet()
    }
}

/** アンカー1つの照合結果。 */
@Serializable
data class AnchorObservation(
    val anchorId: String,
    val observed: List<NormalizedPoint>,
    val errorRatio: Double,
    val confidence: Double,
)

/** 基準画像（ReferenceImage）。 */
@Serializable
data class ReferenceImage(
    val id: String,
    val name: String,
    /** アプリ専用領域内のファイル名。 */
    val fileName: String,
    val size: Size2,
    val sourceCaptureId: String? = null,
    val roi: NormalizedRect? = null,
    val exclusions: List<NormalizedRect> = emptyList(),
    val anchors: AnchorSet = AnchorSet(),
    val featureSetId: String? = null,
    val markerBoardId: String? = null,
    val referencePose: CameraPose? = null,
    /** 基準画像撮影時の平均輝度（0〜1）。露出差の比較に用いる。 */
    val meanLuminance: Double? = null,
    val createdAtEpochMs: Long,
)

/** 位置合わせ結果（AlignmentReport）。 */
@Serializable
data class AlignmentReport(
    val modes: Set<AlignmentMode>,
    val feature: FeatureMetrics? = null,
    val pose: CameraPose? = null,
    val poseDelta: PoseDelta? = null,
    val anchors: List<AnchorObservation> = emptyList(),
    val match: MatchReport? = null,
)
