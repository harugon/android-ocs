package com.harugon.ocapture.core.vision

import com.harugon.ocapture.core.model.CompositeOperation
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfFloat
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.core.TermCriteria
import org.opencv.imgcodecs.Imgcodecs
import org.opencv.imgproc.Imgproc
import org.opencv.photo.Photo
import org.opencv.video.Video
import java.io.File

/**
 * 複数フレーム合成（Phase 4）。入力の原本は読み込むだけで変更しない。
 * 出力は派生画像として呼び出し側が別ファイルに保存し、処理履歴を記録する。
 */
object Compositor {

    data class Output(val image: Mat, val operation: CompositeOperation, val parameters: Map<String, String>)

    fun run(operation: CompositeOperation, inputs: List<File>, exposureTimesNs: List<Long>? = null): Output {
        require(inputs.size >= 2) { "at least 2 frames are required" }
        val frames = inputs.map { f ->
            Imgcodecs.imread(f.absolutePath, Imgcodecs.IMREAD_COLOR).also { require(!it.empty()) { "cannot read ${f.name}" } }
        }
        require(frames.all { it.size() == frames[0].size() }) { "frames must have the same size" }
        try {
            return when (operation) {
                CompositeOperation.FOCUS_STACK -> focusStack(frames)
                CompositeOperation.EXPOSURE_FUSION -> exposureFusion(frames)
                CompositeOperation.HDR_MERGE -> hdrMerge(frames, requireNotNull(exposureTimesNs) { "exposure times are required" })
                CompositeOperation.MULTI_FRAME_DENOISE -> denoise(frames)
                CompositeOperation.MULTI_FRAME_SUPER_RESOLUTION -> superResolution(frames)
            }
        } finally {
            frames.forEach { it.release() }
        }
    }

    /** 1枚目を基準に ECC（ユークリッド変換）で位置合わせする。 */
    private fun align(frames: List<Mat>, motion: Int = Video.MOTION_EUCLIDEAN, scaleForEstimate: Double = 0.25): List<Mat> {
        val refGray = smallGray(frames[0], scaleForEstimate)
        val out = mutableListOf(frames[0].clone())
        for (i in 1 until frames.size) {
            val gray = smallGray(frames[i], scaleForEstimate)
            val warp = Mat.eye(2, 3, CvType.CV_32F)
            try {
                Video.findTransformECC(refGray, gray, warp, motion,
                    TermCriteria(TermCriteria.COUNT + TermCriteria.EPS, 100, 1e-5), Mat(), 5)
                // 縮小画像で求めた並進を原寸へ換算
                val tx = warp.get(0, 2)[0] / scaleForEstimate
                val ty = warp.get(1, 2)[0] / scaleForEstimate
                warp.put(0, 2, tx); warp.put(1, 2, ty)
                val aligned = Mat()
                Imgproc.warpAffine(frames[i], aligned, warp, frames[i].size(), Imgproc.INTER_LINEAR + Imgproc.WARP_INVERSE_MAP, Core.BORDER_REPLICATE)
                out += aligned
            } catch (_: Exception) {
                out += frames[i].clone() // 収束しない場合は位置合わせせずに使う
            } finally {
                warp.release(); gray.release()
            }
        }
        refGray.release()
        return out
    }

    private fun smallGray(m: Mat, s: Double): Mat {
        val g = Mat()
        Imgproc.cvtColor(m, g, Imgproc.COLOR_BGR2GRAY)
        val small = Mat()
        Imgproc.resize(g, small, Size(), s, s, Imgproc.INTER_AREA)
        g.release()
        return small
    }

    /** フォーカススタッキング：画素ごとに最も鮮鋭なフレームを選び、境界を平滑化する。 */
    private fun focusStack(frames: List<Mat>): Output {
        val aligned = align(frames, Video.MOTION_AFFINE)
        val sharpness = aligned.map { f ->
            val g = Mat(); Imgproc.cvtColor(f, g, Imgproc.COLOR_BGR2GRAY)
            val lap = Mat(); Imgproc.Laplacian(g, lap, CvType.CV_32F, 3)
            val abs = Mat(); Core.absdiff(lap, Scalar(0.0), abs)
            val blur = Mat(); Imgproc.GaussianBlur(abs, blur, Size(31.0, 31.0), 0.0)
            g.release(); lap.release(); abs.release()
            blur
        }
        val best = Mat(frames[0].size(), CvType.CV_32F, Scalar(-1.0))
        val index = Mat(frames[0].size(), CvType.CV_8U, Scalar(0.0))
        sharpness.forEachIndexed { i, s ->
            val mask = Mat()
            Core.compare(s, best, mask, Core.CMP_GT)
            s.copyTo(best, mask)
            index.setTo(Scalar(i.toDouble()), mask)
            mask.release()
        }
        val result = Mat(frames[0].size(), frames[0].type(), Scalar(0.0, 0.0, 0.0))
        aligned.forEachIndexed { i, f ->
            val mask = Mat()
            Core.compare(index, Scalar(i.toDouble()), mask, Core.CMP_EQ)
            f.copyTo(result, mask)
            mask.release()
        }
        aligned.forEach { it.release() }; sharpness.forEach { it.release() }; best.release(); index.release()
        return Output(result, CompositeOperation.FOCUS_STACK, mapOf("frames" to frames.size.toString(), "align" to "ECC_AFFINE", "measure" to "laplacian"))
    }

    /** 露出合成（Mertens）。露光時間を必要としない。 */
    private fun exposureFusion(frames: List<Mat>): Output {
        val aligned = alignMtb(frames)
        val fusion = Mat()
        Photo.createMergeMertens().process(aligned, fusion)
        val out = Mat()
        fusion.convertTo(out, CvType.CV_8UC3, 255.0)
        fusion.release(); aligned.forEach { it.release() }
        return Output(out, CompositeOperation.EXPOSURE_FUSION, mapOf("frames" to frames.size.toString(), "method" to "Mertens", "align" to "MTB"))
    }

    /** HDR合成（Debevec）＋トーンマップ。 */
    private fun hdrMerge(frames: List<Mat>, exposureTimesNs: List<Long>): Output {
        require(exposureTimesNs.size == frames.size)
        val aligned = alignMtb(frames)
        val times = MatOfFloat(*exposureTimesNs.map { (it / 1e9).toFloat() }.toFloatArray())
        val response = Mat()
        Photo.createCalibrateDebevec().process(aligned, response, times)
        val hdr = Mat()
        Photo.createMergeDebevec().process(aligned, hdr, times, response)
        val ldr = Mat()
        Photo.createTonemapReinhard(1.0f, 0f, 0f, 0f).process(hdr, ldr)
        val out = Mat()
        ldr.convertTo(out, CvType.CV_8UC3, 255.0)
        aligned.forEach { it.release() }; times.release(); response.release(); hdr.release(); ldr.release()
        return Output(out, CompositeOperation.HDR_MERGE, mapOf("frames" to frames.size.toString(), "method" to "Debevec+Reinhard", "align" to "MTB"))
    }

    private fun alignMtb(frames: List<Mat>): List<Mat> {
        val src = frames.map { it.clone() }
        val dst = mutableListOf<Mat>()
        Photo.createAlignMTB().process(src, dst)
        src.forEach { it.release() }
        return dst
    }

    /** マルチフレームノイズ低減：位置合わせ後の平均。 */
    private fun denoise(frames: List<Mat>): Output {
        val aligned = align(frames)
        val acc = Mat(frames[0].size(), CvType.CV_32FC3, Scalar(0.0, 0.0, 0.0))
        aligned.forEach { f ->
            val tmp = Mat(); f.convertTo(tmp, CvType.CV_32FC3)
            Core.add(acc, tmp, acc); tmp.release()
        }
        val out = Mat()
        acc.convertTo(out, CvType.CV_8UC3, 1.0 / aligned.size)
        acc.release(); aligned.forEach { it.release() }
        return Output(out, CompositeOperation.MULTI_FRAME_DENOISE, mapOf("frames" to frames.size.toString(), "align" to "ECC_EUCLIDEAN", "method" to "mean"))
    }

    /**
     * マルチフレーム超解像（実験的）：2倍に拡大した格子上で手ぶれによるサブピクセルのずれを使って平均する。
     * 効果は撮影条件に強く依存するため、採否は画質検証の結果で判断する（仕様書17章 Phase 4）。
     */
    private fun superResolution(frames: List<Mat>): Output {
        val up = frames.map { f -> Mat().also { Imgproc.resize(f, it, Size(), 2.0, 2.0, Imgproc.INTER_CUBIC) } }
        val aligned = align(up, Video.MOTION_EUCLIDEAN, 0.125)
        up.forEach { it.release() }
        val acc = Mat(aligned[0].size(), CvType.CV_32FC3, Scalar(0.0, 0.0, 0.0))
        aligned.forEach { f -> val t = Mat(); f.convertTo(t, CvType.CV_32FC3); Core.add(acc, t, acc); t.release() }
        val mean = Mat()
        acc.convertTo(mean, CvType.CV_8UC3, 1.0 / aligned.size)
        // 軽いアンシャープマスクで平均化によるぼけを補う
        val blur = Mat(); Imgproc.GaussianBlur(mean, blur, Size(0.0, 0.0), 1.2)
        val out = Mat(); Core.addWeighted(mean, 1.5, blur, -0.5, 0.0, out)
        acc.release(); mean.release(); blur.release(); aligned.forEach { it.release() }
        return Output(out, CompositeOperation.MULTI_FRAME_SUPER_RESOLUTION,
            mapOf("frames" to frames.size.toString(), "scale" to "2", "method" to "upsample-align-mean+unsharp", "status" to "experimental"))
    }

    /** JPEGとして保存する（派生画像）。 */
    fun writeJpeg(mat: Mat, file: File, quality: Int): Boolean =
        Imgcodecs.imwrite(file.absolutePath, mat, org.opencv.core.MatOfInt(Imgcodecs.IMWRITE_JPEG_QUALITY, quality))
}
