package com.harugon.ocapture.core.storage

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Matrix
import android.graphics.Rect
import androidx.exifinterface.media.ExifInterface
import com.harugon.ocapture.core.model.AspectRatioOption
import com.harugon.ocapture.core.model.CropMath
import com.harugon.ocapture.core.model.ResizeOption
import com.harugon.ocapture.core.model.Size2
import java.io.ByteArrayOutputStream
import java.io.InputStream

/**
 * 派生画像の生成（仕様書13.5節）。原本は読み込むだけで変更しない。
 */
object ImageOps {

    /** EXIFの回転（度）。 */
    fun exifRotation(open: () -> InputStream?): Int = runCatching {
        open()?.use { ExifInterface(it).rotationDegrees } ?: 0
    }.getOrDefault(0)

    fun imageSize(open: () -> InputStream?): Size2? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        // inJustDecodeBounds では decodeStream は常に null を返すため、戻り値ではなく outWidth で判定する
        val input = open() ?: return null
        runCatching { input.use { BitmapFactory.decodeStream(it, null, o) } }
        return if (o.outWidth > 0 && o.outHeight > 0) Size2(o.outWidth, o.outHeight) else null
    }

    /** 表示向き（EXIF適用後）のサイズ。 */
    fun uprightSize(open: () -> InputStream?): Size2? {
        val s = imageSize(open) ?: return null
        val r = exifRotation(open)
        return if (r == 90 || r == 270) Size2(s.height, s.width) else s
    }

    /** 長辺 [maxLongEdge] 以下で、EXIFの向きを適用して読み込む（表示・解析用）。 */
    fun decodeUpright(open: () -> InputStream?, maxLongEdge: Int): Bitmap? {
        val size = imageSize(open) ?: return null
        var sample = 1
        while (size.longEdge / (sample * 2) >= maxLongEdge) sample *= 2
        val bmp = open()?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) } ?: return null
        val rotation = exifRotation(open)
        val scale = minOf(1f, maxLongEdge.toFloat() / maxOf(bmp.width, bmp.height))
        if (rotation == 0 && scale >= 1f) return bmp
        val m = Matrix().apply { postScale(scale, scale); postRotate(rotation.toFloat()) }
        return Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true).also { if (it !== bmp) bmp.recycle() }
    }

    /**
     * アスペクト比のクロップと長辺リサイズを行ったJPEGを生成する（書き出し・派生画像用）。
     * EXIFの回転を画素に適用し、表示向きで切り出す。
     */
    fun derivedJpeg(open: () -> InputStream?, aspect: AspectRatioOption?, resize: ResizeOption, quality: Int): Pair<ByteArray, Size2>? {
        val raw = imageSize(open) ?: return null
        val rotation = exifRotation(open)
        val upright = if (rotation == 90 || rotation == 270) Size2(raw.height, raw.width) else raw
        val cropUpright = CropMath.centerCrop(upright, aspect)
        val outSize = CropMath.resized(Size2(cropUpright.width, cropUpright.height), resize)
        // 表示向きのクロップ矩形を、回転前の画像座標へ戻す
        val cropRaw = when (rotation) {
            90 -> Rect(cropUpright.top, raw.height - cropUpright.right, cropUpright.bottom, raw.height - cropUpright.left)
            180 -> Rect(raw.width - cropUpright.right, raw.height - cropUpright.bottom, raw.width - cropUpright.left, raw.height - cropUpright.top)
            270 -> Rect(raw.width - cropUpright.bottom, cropUpright.left, raw.width - cropUpright.top, cropUpright.right)
            else -> Rect(cropUpright.left, cropUpright.top, cropUpright.right, cropUpright.bottom)
        }
        var sample = 1
        while (minOf(cropRaw.width() / (sample * 2), cropRaw.height() / (sample * 2)) >= minOf(outSize.width, outSize.height)) sample *= 2
        val region = open()?.use { input ->
            val decoder = BitmapRegionDecoder.newInstance(input) ?: return null
            try {
                decoder.decodeRegion(cropRaw, BitmapFactory.Options().apply { inSampleSize = sample })
            } finally {
                decoder.recycle()
            }
        } ?: return null
        val targetW = if (rotation == 90 || rotation == 270) outSize.height else outSize.width
        val targetH = if (rotation == 90 || rotation == 270) outSize.width else outSize.height
        val m = Matrix().apply {
            postScale(targetW.toFloat() / region.width, targetH.toFloat() / region.height)
            postRotate(rotation.toFloat())
        }
        val out = Bitmap.createBitmap(region, 0, 0, region.width, region.height, m, true)
        if (out !== region) region.recycle()
        val bytes = ByteArrayOutputStream().use { bos ->
            out.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(1, 100), bos)
            bos.toByteArray()
        }
        val size = Size2(out.width, out.height)
        out.recycle()
        return bytes to size
    }
}
