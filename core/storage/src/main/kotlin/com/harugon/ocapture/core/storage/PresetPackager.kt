package com.harugon.ocapture.core.storage

import com.harugon.ocapture.core.model.CapturePreset
import com.harugon.ocapture.core.model.OCaptureJson
import com.harugon.ocapture.core.model.PresetValidator
import com.harugon.ocapture.core.model.ReferenceImage
import com.harugon.ocapture.core.model.SchemaIds
import kotlinx.serialization.Serializable
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** プリセットのZIPパッケージの目次。 */
@Serializable
data class PresetPackageIndex(
    val schema: String = SchemaIds.PRESET_PACKAGE,
    val schemaVersion: Int = SchemaIds.CURRENT_VERSION,
    val presetFile: String = "preset.json",
    val referenceFile: String? = null,
    val referenceImageFile: String? = null,
    val featureFile: String? = null,
)

data class PresetPackage(
    val preset: CapturePreset,
    val reference: ReferenceImage? = null,
    val referenceImage: ByteArray? = null,
    val features: ByteArray? = null,
)

sealed interface PresetImportResult {
    data class Success(val pkg: PresetPackage) : PresetImportResult
    data class Failure(val errors: List<String>) : PresetImportResult
}

/**
 * プリセットのインポート・エクスポート（仕様書10.5節）。
 * JSON単体、または基準画像を含むZIP。インポート時にスキーマとバリデーションを確認する。
 */
object PresetPackager {
    private const val MAX_ENTRY_BYTES = 64L * 1024 * 1024

    fun toJson(preset: CapturePreset): ByteArray = OCaptureJson.pretty.encodeToString(CapturePreset.serializer(), preset).toByteArray()

    fun toZip(pkg: PresetPackage): ByteArray {
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { zip ->
            fun put(name: String, bytes: ByteArray) {
                zip.putNextEntry(ZipEntry(name)); zip.write(bytes); zip.closeEntry()
            }
            val index = PresetPackageIndex(
                referenceFile = pkg.reference?.let { "reference.json" },
                referenceImageFile = pkg.referenceImage?.let { "reference.jpg" },
                featureFile = pkg.features?.let { "features.bin" },
            )
            put("index.json", OCaptureJson.pretty.encodeToString(PresetPackageIndex.serializer(), index).toByteArray())
            put(index.presetFile, toJson(pkg.preset))
            pkg.reference?.let { put("reference.json", OCaptureJson.pretty.encodeToString(ReferenceImage.serializer(), it).toByteArray()) }
            pkg.referenceImage?.let { put("reference.jpg", it) }
            pkg.features?.let { put("features.bin", it) }
        }
        return bos.toByteArray()
    }

    fun import(bytes: ByteArray): PresetImportResult {
        val isZip = bytes.size >= 4 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()
        return if (isZip) importZip(bytes) else importJson(bytes)
    }

    private fun importJson(bytes: ByteArray): PresetImportResult {
        val preset = runCatching { OCaptureJson.default.decodeFromString(CapturePreset.serializer(), bytes.decodeToString()) }
            .getOrElse { return PresetImportResult.Failure(listOf("invalid JSON: ${it.message}")) }
        val errors = PresetValidator.validate(preset)
        return if (errors.isEmpty()) PresetImportResult.Success(PresetPackage(preset)) else PresetImportResult.Failure(errors)
    }

    private fun importZip(bytes: ByteArray): PresetImportResult {
        val entries = mutableMapOf<String, ByteArray>()
        try {
            ZipInputStream(ByteArrayInputStream(bytes)).use { zin ->
                var e = zin.nextEntry
                while (e != null) {
                    val name = e.name
                    // パス走査を防ぐ
                    if (!e.isDirectory && !name.contains("..") && !name.startsWith("/")) {
                        val out = ByteArrayOutputStream()
                        val buf = ByteArray(64 * 1024)
                        var total = 0L
                        while (true) {
                            val n = zin.read(buf)
                            if (n < 0) break
                            total += n
                            if (total > MAX_ENTRY_BYTES) return PresetImportResult.Failure(listOf("entry too large: $name"))
                            out.write(buf, 0, n)
                        }
                        entries[name] = out.toByteArray()
                    }
                    e = zin.nextEntry
                }
            }
        } catch (ex: Exception) {
            return PresetImportResult.Failure(listOf("invalid ZIP: ${ex.message}"))
        }
        val index = entries["index.json"]?.let {
            runCatching { OCaptureJson.default.decodeFromString(PresetPackageIndex.serializer(), it.decodeToString()) }.getOrNull()
        } ?: PresetPackageIndex()
        if (index.schema != SchemaIds.PRESET_PACKAGE) return PresetImportResult.Failure(listOf("schema must be ${SchemaIds.PRESET_PACKAGE}"))
        if (index.schemaVersion > SchemaIds.CURRENT_VERSION) return PresetImportResult.Failure(listOf("unsupported schemaVersion"))
        val presetBytes = entries[index.presetFile] ?: return PresetImportResult.Failure(listOf("missing ${index.presetFile}"))
        val base = importJson(presetBytes)
        if (base is PresetImportResult.Failure) return base
        val preset = (base as PresetImportResult.Success).pkg.preset
        val reference = index.referenceFile?.let { f ->
            entries[f]?.let { runCatching { OCaptureJson.default.decodeFromString(ReferenceImage.serializer(), it.decodeToString()) }.getOrNull() }
        }
        return PresetImportResult.Success(PresetPackage(preset, reference, index.referenceImageFile?.let { entries[it] }, index.featureFile?.let { entries[it] }))
    }
}
