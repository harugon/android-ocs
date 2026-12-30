package com.harugon.ocapture.core.storage

import android.content.Context
import android.graphics.Bitmap
import com.harugon.ocapture.core.model.Size2
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream

/**
 * 基準画像・特徴点ファイルの保存先（アプリ専用領域）。
 * 基準画像は表示向き（EXIF適用済み）の作業用コピーで、撮影原本とは別に管理する。
 */
class ReferenceStore(private val context: Context) {
    private val refDir = File(context.filesDir, "references").apply { mkdirs() }
    private val featureDir = File(context.filesDir, "features").apply { mkdirs() }

    fun referenceFile(fileName: String) = File(refDir, fileName)
    fun featureFile(fileName: String) = File(featureDir, fileName)

    /** 入力画像から基準画像の作業用コピーを作る（長辺 [maxLongEdge] 以下、表示向き）。 */
    suspend fun importReference(id: String, open: () -> InputStream?, maxLongEdge: Int = 2048): Pair<String, Size2>? = withContext(Dispatchers.IO) {
        val bmp = ImageOps.decodeUpright(open, maxLongEdge) ?: return@withContext null
        val name = "$id.jpg"
        File(refDir, name).outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        val size = Size2(bmp.width, bmp.height)
        bmp.recycle()
        name to size
    }

    fun delete(fileName: String?, featureFileName: String?) {
        fileName?.let { File(refDir, it).delete() }
        featureFileName?.let { File(featureDir, it).delete() }
    }

    fun exists(fileName: String) = File(refDir, fileName).exists()
}
