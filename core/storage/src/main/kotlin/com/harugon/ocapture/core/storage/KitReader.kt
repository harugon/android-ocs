package com.harugon.ocapture.core.storage

import com.harugon.ocapture.core.model.CapturePreset
import com.harugon.ocapture.core.model.KitIndex
import com.harugon.ocapture.core.model.KitProblem
import com.harugon.ocapture.core.model.KitProblemKind
import com.harugon.ocapture.core.model.KitReference
import com.harugon.ocapture.core.model.OCaptureJson
import com.harugon.ocapture.core.model.SchemaIds
import com.harugon.ocapture.core.model.ShootingKit
import com.harugon.ocapture.core.model.TaskImportFile
import com.harugon.ocapture.core.model.TaskImportResult
import com.harugon.ocapture.core.model.TaskImporter
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.charset.Charset
import java.util.zip.ZipInputStream
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

sealed interface KitReadResult {
    data class Success(val kit: ShootingKit) : KitReadResult
    data class Failure(val problems: List<KitProblem>) : KitReadResult
}

/**
 * 撮影キットを読む（仕様書11.6節）。1つでも問題があれば全体を失敗にし、読み込める分だけを返すことはしない。
 *
 * 受け付けるもの：
 * - 目次（`index.json`、schema は [SchemaIds.KIT]）のあるZIP
 * - 目次の無いZIP。中のプリセットJSON・タスクJSON・画像をすべて拾う（結び付けは無し）
 * - プリセットのZIPパッケージ（[PresetPackager]）
 * - プリセットJSON・タスクJSON の単体
 */
object KitReader {
    /** 端末のメモリに載せるため、ファイルと展開後の合計に上限を設ける。 */
    const val MAX_FILE_BYTES = 64L * 1024 * 1024
    private const val MAX_TOTAL_BYTES = 128L * 1024 * 1024
    private val imageExtensions = setOf("jpg", "jpeg", "png", "webp")

    private class Problem(val problem: KitProblem) : Exception(problem.toString())

    private fun fail(kind: KitProblemKind, target: String = "", detail: String = ""): Nothing = throw Problem(KitProblem(kind, target, detail))

    fun read(bytes: ByteArray): KitReadResult = try {
        if (bytes.size > MAX_FILE_BYTES) fail(KitProblemKind.TOO_LARGE)
        val isZip = bytes.size >= 4 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()
        val kit = if (isZip) readZip(bytes) else readLoose(mapOf("" to bytes), jsonOnly = true)
        if (kit.presets.isEmpty() && kit.references.isEmpty() && kit.tasks == null) fail(KitProblemKind.EMPTY)
        KitReadResult.Success(kit)
    } catch (e: Problem) {
        KitReadResult.Failure(listOf(e.problem))
    }

    private fun readZip(bytes: ByteArray): ShootingKit {
        val entries = unzip(bytes)
        val index = entries.keys.filter { it == "index.json" || it.endsWith("/index.json") }
            .sortedBy { it.count { c -> c == '/' } }
            .firstOrNull { schemaOf(entries.getValue(it)) == SchemaIds.KIT }
        return when {
            index != null -> readIndexed(entries, index)
            entries["index.json"]?.let { schemaOf(it) } == SchemaIds.PRESET_PACKAGE -> readPresetPackage(bytes)
            else -> readLoose(entries, jsonOnly = false)
        }
    }

    private fun readIndexed(entries: Map<String, ByteArray>, indexName: String): ShootingKit {
        val index = runCatching { OCaptureJson.default.decodeFromString(KitIndex.serializer(), text(entries.getValue(indexName))) }
            .getOrElse { fail(KitProblemKind.INVALID_INDEX, indexName, it.message.orEmpty()) }
        if (index.schemaVersion > SchemaIds.CURRENT_VERSION) fail(KitProblemKind.UNSUPPORTED_VERSION, detail = index.schemaVersion.toString())
        // フォルダごと圧縮したZIPでも読めるよう、目次のある場所を基準にする
        val base = indexName.removeSuffix("index.json")
        fun file(name: String) = entries[base + name] ?: fail(KitProblemKind.MISSING_FILE, name)

        val presets = index.presets.map { parsePreset(it, file(it)) }
        val tasks = index.tasks?.let { parseTasks(it, file(it)) }
        val presetIds = presets.mapTo(HashSet()) { it.id }
        val taskIds = tasks?.tasks.orEmpty().mapNotNullTo(HashSet()) { it.id }
        val taskReferences = mutableMapOf<String, String>()
        val presetReferences = mutableMapOf<String, String>()
        val references = index.references.map { e ->
            val ref = KitReference(e.name.ifBlank { baseName(e.file) }, file(e.file))
            e.tasks.forEach { id ->
                if (id !in taskIds) fail(KitProblemKind.UNKNOWN_LINK, e.file, id)
                // 1つのタスクに出せるお手本は1枚なので、2枚を結び付けた目次は作り間違いとして止める
                if (taskReferences.put(id, ref.id).let { it != null && it != ref.id }) fail(KitProblemKind.INVALID_INDEX, indexName, "duplicate link: $id")
            }
            e.presets.forEach { id ->
                if (id !in presetIds) fail(KitProblemKind.UNKNOWN_LINK, e.file, id)
                if (presetReferences.put(id, ref.id).let { it != null && it != ref.id }) fail(KitProblemKind.INVALID_INDEX, indexName, "duplicate link: $id")
            }
            ref
        }
        return ShootingKit(index.name, checkUnique(presets), references, tasks, taskReferences, presetReferences)
    }

    private fun readPresetPackage(bytes: ByteArray): ShootingKit = when (val r = PresetPackager.import(bytes)) {
        is PresetImportResult.Failure -> fail(KitProblemKind.INVALID_PRESET, "preset.json", r.errors.joinToString("; "))
        is PresetImportResult.Success -> {
            val ref = r.pkg.referenceImage?.let { KitReference(r.pkg.reference?.name?.ifBlank { null } ?: r.pkg.preset.name, it) }
            ShootingKit(
                presets = listOf(r.pkg.preset),
                references = listOfNotNull(ref),
                presetReferences = if (ref != null) mapOf(r.pkg.preset.id to ref.id) else emptyMap(),
            )
        }
    }

    /** 目次が無いときは、中身の種類（JSONの schema と画像の拡張子）で振り分ける。関係の無いファイルは無視する。 */
    private fun readLoose(entries: Map<String, ByteArray>, jsonOnly: Boolean): ShootingKit {
        val presets = mutableListOf<CapturePreset>()
        val references = mutableListOf<KitReference>()
        var tasks: TaskImportFile? = null
        entries.toSortedMap().forEach { (name, data) ->
            val ext = name.substringAfterLast('.', "").lowercase()
            when {
                ext in imageExtensions -> references += KitReference(baseName(name), data)
                jsonOnly || ext == "json" -> when (schemaOf(data)) {
                    SchemaIds.PRESET -> presets += parsePreset(name, data)
                    SchemaIds.TASKS -> {
                        if (tasks != null) fail(KitProblemKind.MULTIPLE_TASK_FILES, name)
                        tasks = parseTasks(name, data)
                    }
                    // JSON として読めないファイルは、壊れた一部かもしれないので見過ごさない
                    null -> if (jsonObject(data) == null) fail(KitProblemKind.READ_ERROR, name)
                }
            }
        }
        return ShootingKit(presets = checkUnique(presets), references = references, tasks = tasks)
    }

    private fun parsePreset(name: String, data: ByteArray): CapturePreset = when (val r = PresetPackager.import(data)) {
        is PresetImportResult.Success -> r.pkg.preset
        is PresetImportResult.Failure -> fail(KitProblemKind.INVALID_PRESET, name, r.errors.joinToString("; "))
    }

    private fun parseTasks(name: String, data: ByteArray): TaskImportFile = when (val r = TaskImporter.parse(text(data))) {
        is TaskImportResult.Failure -> fail(KitProblemKind.INVALID_TASKS, name, r.errors.joinToString("; "))
        is TaskImportResult.Success -> {
            // ID を省いたタスクには順番の番号が付くので、書いてある ID とぶつからないかも見る
            val ids = r.file.tasks.mapIndexed { i, t -> t.id ?: (i + 1).toString() }
            if (ids.toSet().size != ids.size) fail(KitProblemKind.INVALID_TASKS, name, "duplicate task ids")
            r.file
        }
    }

    private fun checkUnique(presets: List<CapturePreset>): List<CapturePreset> {
        presets.groupBy { it.id }.entries.firstOrNull { it.value.size > 1 }?.let { fail(KitProblemKind.DUPLICATE_PRESET_ID, it.key) }
        return presets
    }

    private fun text(data: ByteArray) = data.decodeToString().removePrefix("\uFEFF")

    private fun jsonObject(data: ByteArray): JsonObject? = runCatching { OCaptureJson.default.parseToJsonElement(text(data)) as? JsonObject }.getOrNull()

    /** JSON の種類。schema を省いたタスクJSON（`tasks` の配列だけ）も受け付ける。 */
    private fun schemaOf(data: ByteArray): String? {
        val obj = jsonObject(data) ?: return null
        return (obj["schema"] as? JsonPrimitive)?.contentOrNull ?: if ("tasks" in obj) SchemaIds.TASKS else null
    }

    private fun baseName(path: String) = path.substringAfterLast('/').substringBeforeLast('.')

    private fun unzip(bytes: ByteArray): Map<String, ByteArray> {
        // ZIPの末尾には項目数の記録がある。途中で切れたファイルを「中身の少ないZIP」として読まないために確かめる
        val expected = entryCount(bytes) ?: fail(KitProblemKind.BROKEN_ZIP)
        return try {
            unzip(bytes, Charsets.UTF_8, expected)
        } catch (e: IllegalArgumentException) {
            // Windows で作ったZIPには、日本語のファイル名が Shift_JIS のものがある
            runCatching { unzip(bytes, Charset.forName("windows-31j"), expected) }
                .getOrElse { if (it is Problem) throw it else fail(KitProblemKind.BROKEN_ZIP, detail = it.message.orEmpty()) }
        } catch (e: java.io.IOException) {
            fail(KitProblemKind.BROKEN_ZIP, detail = e.message.orEmpty())
        }
    }

    private fun unzip(bytes: ByteArray, charset: Charset, expected: Int): Map<String, ByteArray> {
        val entries = LinkedHashMap<String, ByteArray>()
        var count = 0
        var total = 0L
        ZipInputStream(ByteArrayInputStream(bytes), charset).use { zin ->
            while (true) {
                val e = zin.nextEntry ?: break
                count++
                val name = e.name.replace('\\', '/')
                val leaf = name.substringAfterLast('/')
                // フォルダと、macOS が付ける管理用のファイルは読まない
                if (e.isDirectory || leaf.startsWith(".") || name.startsWith("__MACOSX/")) continue
                val out = ByteArrayOutputStream()
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = zin.read(buf)
                    if (n < 0) break
                    total += n
                    if (total > MAX_TOTAL_BYTES) fail(KitProblemKind.TOO_LARGE)
                    out.write(buf, 0, n)
                }
                entries[name] = out.toByteArray()
            }
        }
        if (count != expected) fail(KitProblemKind.BROKEN_ZIP)
        return entries
    }

    /** ZIP の終端レコードにある項目数。見つからなければ null。 */
    private fun entryCount(bytes: ByteArray): Int? {
        val size = 22
        var i = bytes.size - size
        val limit = maxOf(0, i - 0xFFFF)
        while (i >= limit) {
            if (bytes[i] == 0x50.toByte() && bytes[i + 1] == 0x4B.toByte() && bytes[i + 2] == 0x05.toByte() && bytes[i + 3] == 0x06.toByte()) {
                return (bytes[i + 10].toInt() and 0xFF) or ((bytes[i + 11].toInt() and 0xFF) shl 8)
            }
            i--
        }
        return null
    }
}
