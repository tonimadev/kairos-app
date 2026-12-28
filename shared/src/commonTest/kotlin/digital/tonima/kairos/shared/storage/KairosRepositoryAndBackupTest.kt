package digital.tonima.kairos.shared.storage

import digital.tonima.kairos.shared.model.StoredEvent
import digital.tonima.kairos.shared.platform.PlatformStorage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private class InMemoryPlatformStorage : PlatformStorage {
    private val files = mutableMapOf<String, String>()

    override fun readText(fileName: String): String? = files[fileName]

    override fun writeText(
        fileName: String,
        content: String,
    ): Boolean {
        files[fileName] = content
        return true
    }

    override fun storageDirectoryPath(): String = "/memory"
}

class KairosRepositoryAndBackupTest {
    @Test
    fun `persists events, checklists and round-trips Android-compatible backup JSON`() {
        val storage = InMemoryPlatformStorage()
        val repo = KairosRepository(storage)

        val saved =
            repo.createOrUpdateLocalEvent(
                StoredEvent(
                    id = 0L,
                    calendarId = 1L,
                    title = "Design Review",
                    startTime = 1_798_452_000_000L,
                    endTime = 1_798_455_600_000L,
                ),
            )
        repo.addChecklistItem(saved.id, "Prepare slides")
        repo.updatePreferences { it.copy(alarmOffsetMinutes = 30L, skipWeekendsEnabled = true) }

        val backupJson = repo.exportBackupJson()

        val restoredRepo = KairosRepository(InMemoryPlatformStorage())
        val importResult = restoredRepo.importBackupJson(backupJson)
        assertTrue(importResult.isSuccess)
        assertEquals(30L, restoredRepo.state.value.preferences.alarmOffsetMinutes)
        assertTrue(restoredRepo.state.value.preferences.skipWeekendsEnabled)
        assertEquals(1, restoredRepo.state.value.checklists.size)
        assertEquals("Prepare slides", restoredRepo.state.value.checklists.first().text)
    }
}
