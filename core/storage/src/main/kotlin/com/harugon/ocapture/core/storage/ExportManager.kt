package com.harugon.ocapture.core.storage

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.harugon.ocapture.core.model.CaptureMetadata
import com.harugon.ocapture.core.model.CaptureRecord
import com.harugon.ocapture.core.model.ExportContent
import com.harugon.ocapture.core.model.ExportOptions
import com.harugon.ocapture.core.model.FileNameTemplate
import com.harugon.ocapture.core.model.FileRole
import com.harugon.ocapture.core.model.OCaptureJson
import com.harugon.ocapture.core.model.SchemaIds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.io.IOException
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

sealed interface ExportTarget {
    /** SAFで選択したフォルダ（ACTION_OPEN_DOCUMENT_TREE）。 */
    data class Folder(val treeUri: Uri) : ExportTarget

    /** SAFで作成したZIPファイル（ACTION_CREATE_DOCUMENT）。 */
    data class Zip(val documentUri: Uri) : ExportTarget
}

/** 書き出し時に追加するファイル（比較画像など）。 */
data class ExtraFile(val name: String, val mimeType: String, val bytes: ByteArray)

/** 名前付けに使う情報。 */
data class ExportNaming(
    val project: String? = null,
    val session: String? = null,
    val task: String? = null,
    val preset: String? = null,
    val lens: String? = null,
)

@Serializable
data class ExportManifest(
    val schema: String = SchemaIds.EXPORT_MANIFEST,
    val schemaVersion: Int = SchemaIds.CURRENT_VERSION,
    val exportedAtEpochMs: Long,
    val options: ExportOptions,
    val files: List<ExportedFile>,
)

@Serializable
data class ExportedFile(val name: String, val captureId: String?, val kind: String, val derived: Boolean)

data class ExportResult(val written: List<String>, val errors: List<String>)

/**
 * 書き出し（仕様書14章）。外部サービスへの自動送信は行わず、ユーザーが選んだ場所へ保存する。
 * 原本はバイト単位でコピーし、再圧縮しない。クロップ・リサイズ時のみ派生JPEGを生成する。
 */
class ExportManager(private val context: Context, private val storage: CaptureStorage) {
    private val resolver: ContentResolver = context.contentResolver

    suspend fun export(
        records: List<CaptureRecord>,
        options: ExportOptions,
        target: ExportTarget,
        naming: (CaptureRecord) -> ExportNaming = { ExportNaming() },
        extras: List<ExtraFile> = emptyList(),
        now: Long = System.currentTimeMillis(),
        onProgress: (Int, Int) -> Unit = { _, _ -> },
    ): ExportResult = withContext(Dispatchers.IO) {
        val written = mutableListOf<String>()
        val errors = mutableListOf<String>()
        val manifest = mutableListOf<ExportedFile>()
        val sink: FileSink = when (target) {
            is ExportTarget.Folder -> FolderSink(target.treeUri)
            is ExportTarget.Zip -> ZipSink(resolver.openOutputStream(target.documentUri, "w") ?: throw IOException("cannot open zip"))
        }
        val usedNames = HashSet<String>()
        fun unique(name: String): String {
            if (usedNames.add(name)) return name
            val dot = name.lastIndexOf('.')
            var i = 2
            while (true) {
                val n = if (dot > 0) "${name.substring(0, dot)}_$i${name.substring(dot)}" else "${name}_$i"
                if (usedNames.add(n)) return n
                i++
            }
        }
        try {
            records.forEachIndexed { index, r ->
                onProgress(index, records.size)
                val n = naming(r)
                val base = FileNameTemplate.render(options.fileNameTemplate, FileNameTemplate.Values(
                    project = n.project, session = n.session, task = n.task, preset = n.preset,
                    epochMs = r.capturedAtEpochMs, sequence = index + 1, lens = n.lens, captureId = r.captureId,
                ))
                val meta = r.metadata
                fun copy(role: FileRole, ext: String, kind: String) {
                    val f = meta.files.firstOrNull { it.role == role } ?: return
                    val name = unique("$base.$ext")
                    try {
                        storage.openInput(f.uri)?.use { input -> sink.write(name, f.mimeType) { input.copyTo(it) } }
                            ?: throw IOException("missing ${f.fileName}")
                        written += name
                        manifest += ExportedFile(name, r.captureId, kind, derived = false)
                    } catch (e: Exception) {
                        errors += "${r.captureId}: ${e.message}"
                    }
                }
                val wantOriginal = ExportContent.ORIGINAL in options.contents
                val wantJpeg = ExportContent.JPEG in options.contents
                val wantRaw = ExportContent.RAW in options.contents
                if (wantOriginal || (wantJpeg && !options.requiresDerived)) {
                    copy(FileRole.ORIGINAL_JPEG, "jpg", "original-jpeg")
                    copy(FileRole.DERIVED_COMPOSITE, "jpg", "composite")
                }
                if (wantOriginal || wantRaw) copy(FileRole.ORIGINAL_RAW, "dng", "original-raw")
                if (wantJpeg && options.requiresDerived) {
                    val src = meta.files.firstOrNull { it.role == FileRole.ORIGINAL_JPEG || it.role == FileRole.DERIVED_COMPOSITE }
                    if (src != null) {
                        try {
                            val (bytes, _) = ImageOps.derivedJpeg({ storage.openInput(src.uri) }, options.aspect, options.resize, options.jpegQuality)
                                ?: throw IOException("decode failed")
                            val name = unique("${base}_export.jpg")
                            sink.write(name, "image/jpeg") { it.write(bytes) }
                            written += name
                            manifest += ExportedFile(name, r.captureId, "derived-jpeg", derived = true)
                        } catch (e: Exception) {
                            errors += "${r.captureId}: ${e.message}"
                        }
                    }
                }
                if (ExportContent.METADATA in options.contents) {
                    val name = unique("$base.json")
                    sink.write(name, "application/json") { it.write(OCaptureJson.pretty.encodeToString(CaptureMetadata.serializer(), meta).toByteArray()) }
                    written += name
                    manifest += ExportedFile(name, r.captureId, "metadata", derived = false)
                }
            }
            extras.forEach { e ->
                val name = unique(e.name)
                sink.write(name, e.mimeType) { it.write(e.bytes) }
                written += name
                manifest += ExportedFile(name, null, "extra", derived = true)
            }
            if (target is ExportTarget.Zip) {
                val m = ExportManifest(exportedAtEpochMs = now, options = options, files = manifest)
                sink.write("manifest.json", "application/json") { it.write(OCaptureJson.pretty.encodeToString(ExportManifest.serializer(), m).toByteArray()) }
            }
            onProgress(records.size, records.size)
        } finally {
            sink.close()
        }
        ExportResult(written, errors)
    }

    private interface FileSink : AutoCloseable {
        fun write(name: String, mimeType: String, block: (OutputStream) -> Unit)
    }

    private inner class FolderSink(tree: Uri) : FileSink {
        private val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))

        override fun write(name: String, mimeType: String, block: (OutputStream) -> Unit) {
            val doc = DocumentsContract.createDocument(resolver, parent, mimeType, name) ?: throw IOException("cannot create $name")
            try {
                resolver.openOutputStream(doc, "w")?.buffered(1 shl 20)?.use { block(it) } ?: throw IOException("cannot open $name")
            } catch (e: Exception) {
                runCatching { DocumentsContract.deleteDocument(resolver, doc) }
                throw e
            }
        }

        override fun close() = Unit
    }

    private class ZipSink(out: OutputStream) : FileSink {
        private val zip = ZipOutputStream(out.buffered(1 shl 20))

        override fun write(name: String, mimeType: String, block: (OutputStream) -> Unit) {
            zip.putNextEntry(ZipEntry(name))
            val guard = object : OutputStream() {
                override fun write(b: Int) = zip.write(b)
                override fun write(b: ByteArray, off: Int, len: Int) = zip.write(b, off, len)
                override fun close() = Unit
            }
            block(guard)
            zip.closeEntry()
        }

        override fun close() = zip.close()
    }
}
