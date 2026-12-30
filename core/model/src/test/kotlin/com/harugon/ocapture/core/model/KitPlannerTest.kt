package com.harugon.ocapture.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KitPlannerTest {
    private var seq = 0
    private val image = KitReference("マグカップ 背面", byteArrayOf(1, 2, 3))

    private fun preset(id: String, distance: Double = 500.0) = CapturePreset(id = id, name = "名前 $id", shootingDistanceMm = distance)

    private val kit = ShootingKit(
        name = "キット",
        presets = listOf(preset("a"), preset("b")),
        references = listOf(image),
        tasks = TaskImportFile(
            project = TaskImportProject("サイト"),
            session = TaskImportSession("12月", presetId = "a"),
            tasks = listOf(
                TaskImportItem(id = "1", subject = "正面", presetId = "a"),
                TaskImportItem(id = "2", subject = "背面", presetId = "b"),
                TaskImportItem(id = "3", subject = "標準", presetId = "builtin.free"),
            ),
        ),
        taskReferences = mapOf("2" to image.id),
    )

    private fun plan(kit: ShootingKit, existing: KitExisting, policy: KitPresetPolicy = KitPresetPolicy.ADD_COPY, target: KitTaskTarget? = null) =
        KitPlanner.plan(kit, existing, now = 1000 + seq.toLong(), fallbackSessionName = "読み込み", presetPolicy = policy, taskTarget = target) { "id${seq++}" }

    /** 計画どおりに書き込んだあとの状態。追加しかしないことも確かめる。 */
    private fun KitExisting.after(p: KitPlan): KitExisting {
        val r = KitExisting(
            presets = presets + p.newPresets,
            references = references + p.newReferences.map { ReferenceImage(it.id, it.name, "${it.id}.jpg", Size2(4, 3), createdAtEpochMs = 0) },
            projects = projects + listOfNotNull(p.newProject),
            sessions = sessions + listOfNotNull(p.newSession),
            tasks = tasks + p.newTasks,
        )
        listOf(r.presets.map { it.id }, r.references.map { it.id }, r.projects.map { it.id }, r.sessions.map { it.id }, r.tasks.map { it.id }).forEach {
            assertEquals("duplicate id", it.size, it.toSet().size)
        }
        return r
    }

    private val base = KitExisting(presets = BuiltInPresets.all())

    @Test
    fun emptyAppGetsEverythingWithLinks() {
        val p = plan(kit, base)
        assertEquals(1, p.newReferences.size)
        assertEquals(listOf("a", "b"), p.newPresets.map { it.id })
        assertEquals("サイト", p.newProject?.name)
        assertEquals("12月", p.newSession?.name)
        assertEquals("a", p.newSession?.presetId)
        assertEquals(p.newProject?.id, p.newSession?.projectId)
        assertEquals(3, p.newTasks.size)
        assertEquals(image.id, p.newTasks[1].referenceImageId)
        assertNull(p.newTasks[0].referenceImageId)
        assertEquals(1, p.linkedTasks)
        assertEquals(0, p.tasksWithoutPreset)
        assertNull(p.sessionMatch)
    }

    @Test
    fun sameKitTwiceAddsNothing() {
        val first = base.after(plan(kit, base))
        val again = plan(kit, first)
        assertTrue(again.isEmpty)
        assertEquals(2, again.reusedPresets)
        assertEquals(1, again.reusedReferences)
        assertEquals(3, again.sessionMatch?.same)
        assertEquals(first.sessions.single().id, again.sessionId)
    }

    @Test
    fun valuesFilledOnDeviceAreNotDifferences() {
        val pose = CameraPose(listOf(1.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 1.0), listOf(0.0, 0.0, 500.0), 0.5, 0.9, 4, 16)
        val tuned = preset("a").copy(name = "自分で付けた名前", referencePose = pose, updatedAtEpochMs = 99, capture = CaptureConfig(lensKey = "0/2"))
        val p = plan(kit, base.copy(presets = base.presets + tuned))
        assertTrue(p.conflictingPresets.isEmpty())
        assertEquals(1, p.reusedPresets)
        assertEquals(listOf("b"), p.newPresets.map { it.id })
    }

    @Test
    fun differentPresetIsAddedAsCopyAndUsedByTasks() {
        val existing = base.copy(presets = base.presets + preset("a", distance = 300.0))
        val p = plan(kit, existing)
        assertEquals(listOf("名前 a"), p.conflictingPresets)
        val copy = p.newPresets.first { it.id != "b" }
        assertTrue(copy.id.startsWith("a~"))
        assertEquals("名前 a (2)", copy.name)
        assertEquals(copy.id, p.newTasks[0].presetId)
        assertEquals(copy.id, p.newSession?.presetId)
        // もう一度読み込んでも、足したプリセットを見つけて増やさない
        val again = plan(kit, existing.after(p))
        assertTrue(again.isEmpty)
        assertTrue(again.conflictingPresets.isEmpty())
        assertEquals(2, again.reusedPresets)
    }

    @Test
    fun differentPresetCanUseExisting() {
        val p = plan(kit, base.copy(presets = base.presets + preset("a", distance = 300.0)), KitPresetPolicy.USE_EXISTING)
        assertEquals(listOf("b"), p.newPresets.map { it.id })
        assertEquals("a", p.newTasks[0].presetId)
    }

    @Test
    fun editedCopyIsKeptToo() {
        val existing = base.copy(presets = base.presets + preset("a", distance = 300.0))
        val first = existing.after(plan(kit, existing))
        val edited = first.copy(presets = first.presets.map { if (it.id.startsWith("a~")) it.copy(shootingDistanceMm = 777.0) else it })
        val p = plan(kit, edited)
        assertTrue(p.newPresets.single().id.endsWith("-2"))
        edited.after(p)
    }

    @Test
    fun missingTasksAreAddedWithoutTouchingProgress() {
        val first = base.after(plan(kit, base))
        val progressed = first.copy(tasks = first.tasks.filter { !it.id.endsWith(":3") }.map { it.copy(status = TaskStatus.ACCEPTED, acceptedCaptureId = "c1") })
        val p = plan(kit, progressed)
        assertEquals(KitTaskTarget.ADD_MISSING, p.taskTarget)
        assertNull(p.newSession)
        assertNull(p.newProject)
        assertEquals(listOf("標準"), p.newTasks.map { it.subjectName })
        assertEquals(progressed.sessions.single().id, p.newTasks.single().sessionId)
        assertEquals(2, p.sessionMatch?.same)
        assertEquals(2, p.sessionMatch?.progressed)
        progressed.after(p)
    }

    @Test
    fun changedTasksGoToNewSessionByDefault() {
        // 以前の JSON 読み込みで入れた、画像の結び付いていない同じ名前のセッション
        val old = base.after(plan(kit.copy(taskReferences = emptyMap()), base))
        val p = plan(kit, old)
        assertEquals(KitTaskTarget.NEW_SESSION, p.taskTarget)
        assertEquals(1, p.sessionMatch?.changed)
        assertEquals("12月 (2)", p.newSession?.name)
        assertNull(p.newProject)
        assertEquals(old.projects.single().id, p.newSession?.projectId)
        assertEquals(3, p.newTasks.size)
        val after = old.after(p)
        // 次に読み込むときは、新しく作った方のセッションを同じものとして見つける
        assertTrue(plan(kit, after).isEmpty)

        val add = plan(kit, old, target = KitTaskTarget.ADD_MISSING)
        assertNull(add.newSession)
        assertTrue(add.newTasks.isEmpty())
    }

    @Test
    fun sameNameInAnotherProjectIsNotTheSameSession() {
        val other = base.copy(sessions = listOf(CaptureSession("s", null, "12月", createdAtEpochMs = 0)))
        val p = plan(kit, other)
        assertNull(p.sessionMatch)
        assertEquals("12月", p.newSession?.name)
    }

    @Test
    fun presetReferenceIsMapped() {
        val exported = preset("a").copy(referenceImageId = "ref_of_other_device", featureSetId = "x.feat")
        val p = plan(ShootingKit(presets = listOf(exported, preset("b")), references = listOf(image), presetReferences = mapOf("b" to image.id)), base)
        assertNull(p.newPresets[0].referenceImageId)
        assertNull(p.newPresets[0].featureSetId)
        assertEquals(image.id, p.newPresets[1].referenceImageId)
        assertNull(p.sessionId)
        assertFalse(p.isEmpty)
    }

    @Test
    fun missingPresetIsCounted() {
        val tasks = TaskImportFile(tasks = listOf(TaskImportItem(subject = "x", presetId = "nowhere"), TaskImportItem(subject = "y", presetId = BuiltInPresets.FREE)))
        val p = plan(ShootingKit(tasks = tasks), base)
        assertEquals(1, p.tasksWithoutPreset)
        assertEquals("読み込み", p.newSession?.name)
        assertNotNull(p.sessionId)
        assertNull(p.newProject)
    }

    @Test
    fun builtInPresetIsNeverReplaced() {
        val fake = BuiltInPresets.all().first { it.id == BuiltInPresets.FRONT }.copy(shootingDistanceMm = 1.0)
        val p = plan(ShootingKit(presets = listOf(fake)), base)
        assertFalse(p.newPresets.single().builtIn)
        assertTrue(p.newPresets.single().id.startsWith(BuiltInPresets.FRONT + "~"))
    }

    @Test
    fun sameImageIsAddedOnce() {
        val twin = KitReference("別名", byteArrayOf(1, 2, 3))
        assertEquals(1, plan(ShootingKit(references = listOf(image, twin)), base).newReferences.size)
    }
}
