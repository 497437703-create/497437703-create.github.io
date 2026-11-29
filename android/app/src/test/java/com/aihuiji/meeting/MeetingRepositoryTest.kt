package com.aihuiji.meeting

import com.aihuiji.meeting.core.model.Lang
import com.aihuiji.meeting.core.model.MeetingMode
import com.aihuiji.meeting.core.model.MeetingRecord
import com.aihuiji.meeting.core.model.MeetingState
import com.aihuiji.meeting.data.MeetingRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class MeetingRepositoryTest {
    @get:Rule val tmp = TemporaryFolder()

    private val live = MeetingRecord(
        id = "m1",
        code = "ABCD23",
        title = "项目周会",
        mode = MeetingMode.IN_ROOM,
        startedAtEpochMs = 0,
        state = MeetingState.LIVE,
        primaryLang = Lang.ZH,
        profileId = "enterprise",
        templateId = "general",
    )

    @Test
    fun lateLiveSnapshotCannotOverwriteGeneratingOrDone() = runBlocking {
        val repo = MeetingRepository(tmp.root)
        assertTrue(repo.save(live))
        val generating = live.copy(state = MeetingState.GENERATING, durationMs = 60_000, audioFiles = mapOf(com.aihuiji.meeting.core.model.Channel.LOCAL to "/x/local.wav"))
        assertTrue(repo.save(generating))
        assertFalse(repo.save(live.copy(durationMs = 30_000)))
        assertEquals(MeetingState.GENERATING, repo.get("m1")?.state)
        assertEquals(generating.audioFiles, repo.get("m1")?.audioFiles)

        val done = generating.copy(state = MeetingState.DONE)
        assertTrue(repo.save(done))
        assertFalse(repo.save(live.copy(state = MeetingState.PAUSED)))
        assertFalse(repo.save(live.copy(state = MeetingState.ENDING)))
        assertEquals(MeetingState.DONE, repo.get("m1")?.state)

        val reloaded = MeetingRepository(tmp.root).also { it.load() }
        assertEquals(MeetingState.DONE, reloaded.get("m1")?.state)
    }

    @Test
    fun normalLifecycleAndRegenerationStillSave() {
        assertFalse(MeetingRepository.isStale(null, live))
        assertFalse(MeetingRepository.isStale(live, live.copy(state = MeetingState.PAUSED)))
        assertFalse(MeetingRepository.isStale(live, live.copy(state = MeetingState.GENERATING)))
        assertFalse(MeetingRepository.isStale(live.copy(state = MeetingState.FAILED), live.copy(state = MeetingState.GENERATING)))
        assertFalse(MeetingRepository.isStale(live.copy(state = MeetingState.DONE), live.copy(state = MeetingState.GENERATING)))
        assertTrue(MeetingRepository.isStale(live.copy(state = MeetingState.FAILED), live))
    }
}
