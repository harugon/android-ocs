package com.harugon.ocapture.core.storage

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import android.util.Log
import com.harugon.ocapture.core.model.CaptureIds
import com.harugon.ocapture.core.model.CaptureMetadata
import com.harugon.ocapture.core.model.FileRecord
import com.harugon.ocapture.core.model.FileRole
import com.harugon.ocapture.core.model.OCaptureJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.DigestOutputStream
import java.security.MessageDigest

/**
 * 撮影画像の保存（仕様書13.3〜13.4節）。
 *
 * - 画像原本は MediaStore（Pictures/OCaptureStudio/）へ IS_PENDING 付きで書き込み、完了後に公開する。
 * - 書き込みに失敗した場合は不完全なファイルを削除し、正常ファイルとして登録しない（18.1節）。
 * - JSONメタデータはアプリ専用領域に保存する（クラウドバックアップ対象外）。
 */
class CaptureStorage(private val context: Context) {
    private val resolver: ContentResolver = context.contentResolver
    private val metadataDir = File(context.filesDir, "captures").apply { mkdirs() }
    private val workDir = File(context.filesDir, "work").apply { mkdirs() }

    /** 1回の撮影で書き込んだファイル。途中で失敗したら [rollback] で削除する。 */
    inner class Transaction(val captureId: String) {
        val files = mutableListOf<FileRecord>()
        private val inserted = mutableListOf<Uri>()

        suspend fun writeImage(
            role: FileRole, extension: String, mimeType: String, width: Int?, height: Int?, suffix: String? = null,
            writer: (OutputStream) -> Unit,
        ): FileRecord = withContext(Dispatchers.IO) {
            val name = CaptureIds.fileName(captureId, extension, suffix)
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                put(MediaStore.MediaColumns.RELATIVE_PATH, RELATIVE_PATH)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
                width?.let { put(MediaStore.MediaColumns.WIDTH, it) }
                height?.let { put(MediaStore.MediaColumns.HEIGHT, it) }
            }
            val uri = resolver.insert(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values)
                ?: throw IOException("MediaStore insert failed for $name")
            inserted += uri
            val digest = MessageDigest.getInstance("SHA-256")
            var size = 0L
            resolver.openOutputStream(uri, "w")?.use { raw ->
                val counting = CountingOutputStream(DigestOutputStream(raw.buffered(1 shl 20), digest))
                writer(counting)
                counting.flush()
                size = counting.count
            } ?: throw IOException("cannot open $uri")
            if (size <= 0L) throw IOException("empty file $name")
            FileRecord(role, name, mimeType, uri.toString(), size, width, height, digest.digest().toHex()).also { files += it }
        }

        /** すべて書き終えたら公開する。 */
        suspend fun commit() = withContext(Dispatchers.IO) {
            inserted.forEach { uri ->
                resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            }
        }

        suspend fun rollback() = withContext(Dispatchers.IO) {
            inserted.forEach { runCatching { resolver.delete(it, null, null) } }
            inserted.clear()
            files.clear()
        }
    }

    fun begin(captureId: String) = Transaction(captureId)

    suspend fun saveMetadata(meta: CaptureMetadata) = withContext(Dispatchers.IO) {
        val target = metadataFile(meta.captureId)
        val tmp = File(target.parentFile, target.name + ".tmp")
        tmp.writeText(OCaptureJson.pretty.encodeToString(CaptureMetadata.serializer(), meta))
        if (!tmp.renameTo(target)) {
            target.delete()
            tmp.renameTo(target)
        }
    }

    fun metadataFile(captureId: String) = File(metadataDir, "$captureId.json")

    fun openInput(uri: String): InputStream? = runCatching {
        if (uri.startsWith("content:") || uri.startsWith("file:")) resolver.openInputStream(Uri.parse(uri))
        else File(context.filesDir, uri).inputStream()
    }.getOrNull()

    /** 画像ファイルが存在するか（基準画像消失などの検知用）。 */
    fun exists(uri: String): Boolean = runCatching { openInput(uri)?.use { true } ?: false }.getOrDefault(false)

    /** 作業用ファイル（合成の入力展開など）。 */
    suspend fun copyToWork(uri: String, name: String): File? = withContext(Dispatchers.IO) {
        val out = File(workDir, name)
        openInput(uri)?.use { input -> out.outputStream().use { input.copyTo(it) } } ?: return@withContext null
        out
    }

    fun clearWork() {
        workDir.listFiles()?.forEach { it.delete() }
    }

    /** 撮影記録とファイルを削除する（ユーザー操作時のみ）。 */
    suspend fun delete(meta: CaptureMetadata) = withContext(Dispatchers.IO) {
        meta.files.forEach { f ->
            if (f.uri.startsWith("content:")) runCatching { resolver.delete(Uri.parse(f.uri), null, null) }
        }
        metadataFile(meta.captureId).delete()
    }

    /**
     * 強制終了などで残った不完全ファイル（IS_PENDING=1）を削除する（15.2節）。
     * @return 削除件数
     */
    suspend fun cleanupPending(): Int = withContext(Dispatchers.IO) {
        val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val args = Bundle().apply {
            putInt(MediaStore.QUERY_ARG_MATCH_PENDING, MediaStore.MATCH_ONLY)
            putString(ContentResolver.QUERY_ARG_SQL_SELECTION, "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?")
            putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, arrayOf("$RELATIVE_PATH%"))
        }
        var count = 0
        runCatching {
            resolver.query(collection, arrayOf(MediaStore.MediaColumns._ID), args, null)?.use { c ->
                while (c.moveToNext()) {
                    val uri = android.content.ContentUris.withAppendedId(collection, c.getLong(0))
                    if (resolver.delete(uri, null, null) > 0) count++
                }
            }
        }.onFailure { Log.w(TAG, "cleanupPending", it) }
        metadataDir.listFiles { f -> f.name.endsWith(".tmp") }?.forEach { it.delete() }
        clearWork()
        count
    }

    /** 共有ストレージの空き容量（バイト）。 */
    fun freeBytes(): Long = runCatching {
        StatFs(Environment.getExternalStorageDirectory().absolutePath).availableBytes
    }.getOrDefault(Long.MAX_VALUE)

    /** 撮影に必要な空き容量があるか。 */
    fun hasSpaceFor(estimatedBytes: Long): Boolean = freeBytes() > estimatedBytes + MIN_FREE_BYTES

    companion object {
        private const val TAG = "CaptureStorage"
        const val RELATIVE_PATH = "Pictures/OCaptureStudio/"
        const val MIN_FREE_BYTES = 200L * 1024 * 1024
        const val MIME_DNG = "image/x-adobe-dng"
    }
}

internal class CountingOutputStream(private val out: OutputStream) : OutputStream() {
    var count = 0L
        private set

    override fun write(b: Int) {
        out.write(b); count++
    }

    override fun write(b: ByteArray, off: Int, len: Int) {
        out.write(b, off, len); count += len
    }

    override fun flush() = out.flush()
    override fun close() = out.close()
}

internal fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
