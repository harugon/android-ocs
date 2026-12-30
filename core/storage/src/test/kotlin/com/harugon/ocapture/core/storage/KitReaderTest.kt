package com.harugon.ocapture.core.storage

import com.harugon.ocapture.core.model.CapturePreset
import com.harugon.ocapture.core.model.KitProblemKind
import com.harugon.ocapture.core.model.ReferenceImage
import com.harugon.ocapture.core.model.ShootingKit
import com.harugon.ocapture.core.model.Size2
import java.io.ByteArrayOutputStream
import java.nio.charset.Charset
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KitReaderTest {
    private val tasksJson = """{"schema":"com.harugon.ocapture.tasks","tasks":[{"id":"1","subject":"A","presetId":"p1"},{"id":"2","subject":"B"}]}"""
    private val indexJson = """
        {"schema":"com.harugon.ocapture.kit","schemaVersion":1,"name":"キット","presets":["presets/p1.json"],
         "references":[{"file":"references/back.jpg","name":"背面","tasks":["1"],"presets":["p1"]}],"tasks":"tasks.json"}
    """.trimIndent()
    private val image = ByteArray(5000) { (it * 7).toByte() }

    private fun presetJson(id: String) = PresetPackager.toJson(CapturePreset(id = id, name = "名前 $id"))

    private fun zip(vararg files: Pair<String, ByteArray>, charset: Charset = Charsets.UTF_8): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out, charset).use { z -> files.forEach { (n, b) -> z.putNextEntry(ZipEntry(n)); z.write(b); z.closeEntry() } }
        return out.toByteArray()
    }

    private fun full(index: String = indexJson, prefix: String = "") = zip(
        "${prefix}index.json" to index.toByteArray(),
        "${prefix}presets/p1.json" to presetJson("p1"),
        "${prefix}references/back.jpg" to image,
        "${prefix}tasks.json" to tasksJson.toByteArray(),
    )

    private fun ok(bytes: ByteArray): ShootingKit = when (val r = KitReader.read(bytes)) {
        is KitReadResult.Success -> r.kit
        is KitReadResult.Failure -> throw AssertionError(r.problems.toString())
    }

    private fun problem(bytes: ByteArray): KitProblemKind = (KitReader.read(bytes) as KitReadResult.Failure).problems.single().kind

    @Test
    fun readsIndexedKitWithLinks() {
        for (prefix in listOf("", "撮影キット/")) {
            val kit = ok(full(prefix = prefix))
            assertEquals("キット", kit.name)
            assertEquals(listOf("p1"), kit.presets.map { it.id })
            assertEquals("背面", kit.references.single().name)
            assertEquals(2, kit.tasks?.tasks?.size)
            assertEquals(mapOf("1" to kit.references.single().id), kit.taskReferences)
            assertEquals(mapOf("p1" to kit.references.single().id), kit.presetReferences)
        }
    }

    @Test
    fun cutOffFileIsNeverReadPartially() {
        val bytes = full()
        // どこで切れていても、読めた分だけで成功にはしない
        for (n in 1 until bytes.size) assertTrue("cut at $n", KitReader.read(bytes.copyOf(n)) is KitReadResult.Failure)
    }

    @Test
    fun damagedContentIsRejected() {
        val bytes = full()
        val at = String(bytes, Charsets.ISO_8859_1).indexOf("back.jpg") + 200
        bytes[at] = (bytes[at] + 1).toByte()
        assertEquals(KitProblemKind.BROKEN_ZIP, problem(bytes))
    }

    @Test
    fun missingFileAndBadLinksAreRejected() {
        assertEquals(KitProblemKind.MISSING_FILE, problem(zip("index.json" to indexJson.toByteArray(), "presets/p1.json" to presetJson("p1"))))
        assertEquals(KitProblemKind.UNKNOWN_LINK, problem(full(indexJson.replace("\"tasks\":[\"1\"]", "\"tasks\":[\"9\"]"))))
        assertEquals(KitProblemKind.UNSUPPORTED_VERSION, problem(full(indexJson.replace("\"schemaVersion\":1", "\"schemaVersion\":2"))))
    }

    @Test
    fun oneBadPresetRejectsTheWholeKit() {
        val bad = zip("a.json" to presetJson("p1"), "b.json" to presetJson(""), "tasks.json" to tasksJson.toByteArray())
        assertEquals(KitProblemKind.INVALID_PRESET, problem(bad))
        assertEquals(KitProblemKind.READ_ERROR, problem(zip("a.json" to presetJson("p1"), "b.json" to "{\"schema\":".toByteArray())))
        assertEquals(KitProblemKind.DUPLICATE_PRESET_ID, problem(zip("a.json" to presetJson("p1"), "b.json" to presetJson("p1"))))
    }

    @Test
    fun zipWithoutIndexIsSortedByContent() {
        val kit = ok(
            zip(
                "撮影プリセット/presets/p1.json" to presetJson("p1"),
                "撮影プリセット/project/site.tasks.json" to tasksJson.toByteArray(),
                "撮影プリセット/正面.JPG" to image,
                "撮影プリセット/README.md" to "memo".toByteArray(),
                "撮影プリセット/other.json" to "{\"x\":1}".toByteArray(),
                "__MACOSX/撮影プリセット/._正面.JPG" to byteArrayOf(0),
            ),
        )
        assertEquals(1, kit.presets.size)
        assertEquals(listOf("正面"), kit.references.map { it.name })
        assertEquals(2, kit.tasks?.tasks?.size)
        assertEquals(KitProblemKind.MULTIPLE_TASK_FILES, problem(zip("a.json" to tasksJson.toByteArray(), "b.json" to tasksJson.toByteArray())))
        assertEquals(KitProblemKind.EMPTY, problem(zip("README.md" to "memo".toByteArray())))
    }

    @Test
    fun windowsFileNamesAreReadable() {
        val kit = ok(zip("プリセット/表.json" to presetJson("p1"), "写真/正面.jpg" to image, charset = Charset.forName("windows-31j")))
        assertEquals(1, kit.presets.size)
        assertEquals("正面", kit.references.single().name)
    }

    @Test
    fun existingFormatsAreAccepted() {
        assertEquals("p1", ok(presetJson("p1")).presets.single().id)
        assertEquals(2, ok(tasksJson.toByteArray()).tasks?.tasks?.size)
        val ref = ReferenceImage("ref_1", "お手本", "ref_1.jpg", Size2(4, 3), createdAtEpochMs = 0)
        val kit = ok(PresetPackager.toZip(PresetPackage(CapturePreset(id = "p1", name = "n"), ref, image, null)))
        assertEquals("お手本", kit.references.single().name)
        assertEquals(kit.references.single().id, kit.presetReferences["p1"])
        assertEquals(KitProblemKind.READ_ERROR, problem("not json".toByteArray()))
        assertEquals(KitProblemKind.EMPTY, problem("{}".toByteArray()))
    }

    @Test
    fun implicitTaskIdMustNotCollide() {
        val json = """{"schema":"com.harugon.ocapture.tasks","tasks":[{"id":"2","subject":"A"},{"subject":"B"}]}"""
        assertEquals(KitProblemKind.INVALID_TASKS, problem(json.toByteArray()))
    }

    /** 画像4枚（PNG・JPEG・WebP）と目次が入った ZIP。 */
    @Test
    fun kitWithSeveralImageFormatsIsReadable() {
        val kit = ok(javaClass.getResourceAsStream("/sample-kit.zip")!!.use { it.readBytes() })
        assertEquals("お試し キット", kit.name)
        assertEquals(listOf("正面", "背面", "真横", "旧形式"), kit.references.map { it.name })
        assertEquals(listOf("上の線", "上の線"), kit.presets.single().anchors.anchors.map { it.name })
        assertEquals(kit.references.map { it.id }, kit.tasks!!.tasks.map { kit.taskReferences[it.id] })
        assertEquals(mapOf(kit.presets.single().id to kit.references.first().id), kit.presetReferences)
    }
}
