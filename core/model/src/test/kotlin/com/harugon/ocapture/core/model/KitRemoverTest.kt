package com.harugon.ocapture.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KitRemoverTest {
    private var seq = 0
    private val image = KitReference("背面", byteArrayOf(1, 2, 3))

    private val kit = ShootingKit(
        name = "キット",
        presets = listOf(CapturePreset(id = "a", name = "A"), CapturePreset(id = "b", name = "B")),
        references = listOf(image),
        tasks = TaskImportFile(
            project = TaskImportProject("サイト"),
            session = TaskImportSession("12月"),
            tasks = listOf(TaskImportItem(id = "1", subject = "正面", presetId = "a"), TaskImportItem(id = "2", subject = "背面", presetId = "b")),
        ),
        taskReferences = mapOf("2" to image.id),
    )

    /** 読み込む前から入っていたもの。何をしても残る。 */
    private val before = KitExisting(
        presets = BuiltInPresets.all() + CapturePreset(id = "mine", name = "自分の"),
        projects = listOf(Project("p0", "前から", createdAtEpochMs = 0)),
        sessions = listOf(CaptureSession("s0", "p0", "前から", presetId = "mine", createdAtEpochMs = 0)),
        tasks = listOf(CaptureTask("s0:1", "s0", "前から")),
    )

    private fun import(state: KitExisting, now: Long, kit: ShootingKit = this.kit): Pair<KitExisting, KitImportRecord> {
        val p = KitPlanner.plan(kit, state, now, "読み込み") { "id${seq++}" }
        return KitExisting(
            state.presets + p.newPresets,
            state.references + p.newReferences.map { ReferenceImage(it.id, it.name, "${it.id}.jpg", Size2(4, 3), createdAtEpochMs = now) },
            state.projects + listOfNotNull(p.newProject),
            state.sessions + listOfNotNull(p.newSession),
            state.tasks + p.newTasks,
        ) to KitImportRecord.of("k${seq++}", kit.name, now, p)
    }

    private fun KitExisting.after(p: KitRemovalPlan) = KitExisting(
        presets.filter { it.id !in p.presets },
        references - p.references.toSet(),
        projects.filter { it.id != p.projectId },
        sessions.filter { it.id != p.sessionId },
        tasks.filter { it.id !in p.tasks },
    )

    @Test
    fun removingRightAfterImportRestoresPreviousState() {
        val (state, record) = import(before, 100)
        val p = KitRemover.plan(record, listOf(record), state)
        assertEquals(2, p.tasks.size)
        assertEquals(2, p.presets.size)
        assertEquals(1, p.references.size)
        assertEquals(0, p.kept)
        assertNull(p.remaining)
        assertEquals(before, state.after(p))
        assertTrue(KitRemover.plan(record, listOf(record), before).isGone)
    }

    @Test
    fun progressIsCounted() {
        val (state, record) = import(before, 100)
        val shot = state.copy(tasks = state.tasks.map { if (it.id.endsWith(":2")) it.copy(status = TaskStatus.ACCEPTED) else it })
        assertEquals(1, KitRemover.plan(record, listOf(record), shot).progressedTasks)
    }

    @Test
    fun editedItemsAreKeptAndRemembered() {
        val (state, record) = import(before, 100)
        val anchor = Anchor(id = "x", name = "首", type = AnchorType.POINT, points = listOf(NormalizedPoint(0.5f, 0.5f)))
        val edited = state.copy(
            presets = state.presets.map { if (it.id == "a") it.copy(shootingDistanceMm = 1.0, updatedAtEpochMs = 101) else it },
            references = state.references.map { it.copy(anchors = AnchorSet(listOf(anchor))) },
        )
        val p = KitRemover.plan(record, listOf(record), edited)
        assertEquals(listOf("b"), p.presets)
        assertEquals(1, p.editedPresets)
        assertEquals(1, p.editedReferences)
        assertTrue(p.references.isEmpty())
        val rest = p.remaining!!
        assertEquals(listOf("a"), rest.presets)
        // 残したものだけの控えでは、もう消すものが無い
        val again = KitRemover.plan(rest, listOf(rest), edited.after(p))
        assertFalse(again.hasWork)
        assertFalse(again.isGone)
    }

    @Test
    fun itemsUsedElsewhereAreKept() {
        val (state, record) = import(before, 100)
        val used = state.copy(tasks = state.tasks + CaptureTask("s0:2", "s0", "別", presetId = "a", referenceImageId = image.id))
        val p = KitRemover.plan(record, listOf(record), used)
        assertEquals(listOf("b"), p.presets)
        assertEquals(1, p.usedPresets)
        assertEquals(1, p.usedReferences)
        assertTrue(p.references.isEmpty())
    }

    @Test
    fun imageOfAKeptPresetIsKept() {
        val linked = kit.copy(tasks = null, taskReferences = emptyMap(), presetReferences = mapOf("a" to image.id))
        val (state, record) = import(before, 100, linked)
        val edited = state.copy(presets = state.presets.map { if (it.id == "a") it.copy(updatedAtEpochMs = 200) else it })
        assertEquals(1, KitRemover.plan(record, listOf(record), edited).usedReferences)
        assertEquals(1, KitRemover.plan(record, listOf(record), state).references.size)
    }

    @Test
    fun sessionWithOwnTaskStays() {
        val (state, record) = import(before, 100)
        val session = record.sessionId!!
        val p = KitRemover.plan(record, listOf(record), state.copy(tasks = state.tasks + CaptureTask("t", session, "自分で足した", presetId = "a")))
        assertNull(p.sessionId)
        assertNull(p.projectId)
        assertEquals(2, p.tasks.size)
        assertEquals(1, p.usedPresets)
        assertEquals(session, p.remaining?.sessionId)
    }

    @Test
    fun projectWithAnotherSessionStays() {
        val (state, record) = import(before, 100)
        val p = KitRemover.plan(record, listOf(record), state.copy(sessions = state.sessions + CaptureSession("own", record.projectId, "自分の", createdAtEpochMs = 0)))
        assertEquals(record.sessionId, p.sessionId)
        assertNull(p.projectId)
    }

    @Test
    fun secondImportOwnsOnlyWhatItAdded() {
        val (one, r1) = import(before, 100)
        val more = kit.copy(tasks = kit.tasks!!.copy(tasks = kit.tasks!!.tasks + TaskImportItem(id = "3", subject = "側面", presetId = "a")))
        val (two, r2) = import(one, 200, more)
        assertEquals(1, r2.tasks.size)
        assertTrue(r2.presets.isEmpty())
        val p = KitRemover.plan(r2, listOf(r2, r1), two)
        assertEquals(one, two.after(p))
    }

    @Test
    fun reimportedItemBelongsToTheNewerRecord() {
        val (one, r1) = import(before, 100)
        val deleted = one.copy(presets = one.presets.filter { it.id != "a" }, references = emptyList())
        val (two, r2) = import(deleted, 200)
        val old = KitRemover.plan(r1, listOf(r2, r1), two)
        assertEquals(listOf("b"), old.presets)
        assertTrue(old.references.isEmpty())
        assertEquals(0, old.kept)
        val new = KitRemover.plan(r2, listOf(r2, r1), two.after(old))
        assertEquals(listOf("a"), new.presets)
        assertEquals(1, new.references.size)
        assertEquals(before, two.after(old).after(new))
    }
}
