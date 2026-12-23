package mihon.bandit.library

import eu.kanade.domain.track.model.toDbTrack
import eu.kanade.tachiyomi.data.track.BaseTracker
import eu.kanade.tachiyomi.data.track.TrackerManager
import io.kotest.matchers.maps.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Test
import tachiyomi.core.common.preference.InMemoryPreferenceStore
import tachiyomi.domain.track.interactor.GetTracks
import tachiyomi.domain.track.interactor.UpsertTrack
import tachiyomi.domain.track.model.Track
import tachiyomi.i18n.MR
import java.io.IOException
import eu.kanade.tachiyomi.data.database.models.Track as DbTrack

class HiatusHoldsTest {

    /** What the tracker's site has, by remote id. */
    private val remote = mutableMapOf<Long, Track>()

    /** What the app has, by remote id. */
    private val local = mutableMapOf<Long, Track>()

    private val tracker = mockk<BaseTracker> {
        every { id } returns TRACKER
        every { name } returns "Tracker"
        every { isLoggedIn } returns true
        every { getStatusList() } returns statusNames.keys.toList()
        every { getStatus(any()) } answers { statusNames[firstArg()] }
        coEvery { refresh(any()) } answers {
            val track = firstArg<DbTrack>()
            remote.getValue(track.remote_id).toDbTrack()
        }
        coEvery { setRemoteStatus(any(), any()) } coAnswers {
            val track = firstArg<DbTrack>().apply { status = secondArg() }
            val _ = update(track)
            local[track.remote_id] = remote.getValue(track.remote_id)
        }
        coEvery { update(any(), any()) } answers {
            val track = firstArg<DbTrack>()
            remote[track.remote_id] = remote.getValue(track.remote_id)
                .copy(status = track.status, lastChapterRead = track.last_chapter_read)
            track
        }
    }

    private val upsertTrack = mockk<UpsertTrack> {
        coEvery { await(any()) } answers {
            val track = firstArg<Track>()
            local[track.remoteId] = track
        }
    }

    private val holds = HiatusHolds(
        preferenceStore = InMemoryPreferenceStore(),
        json = Json,
        trackerManager = mockk<TrackerManager> { every { get(TRACKER) } returns tracker },
        getTracks = mockk<GetTracks> { coEvery { await(any<Long>()) } answers { tracks() } },
        upsertTrack = upsertTrack,
    )

    @Test
    fun `a series goes on hold with its hiatus and gets its own status back after`() = runTest {
        add(status = REREADING)

        sync(onHiatus = true)
        remote.getValue(1).status shouldBe ON_HOLD
        HiatusHolds.ownStatus(tracker, local.getValue(1), holds.getAll()) shouldBe ReadingStatus.Reading

        sync(onHiatus = false)
        remote.getValue(1).status shouldBe REREADING
        local.getValue(1).status shouldBe REREADING
        holds.getAll().shouldBeEmpty()
    }

    @Test
    fun `a status the reader gave the tracker stays`() = runTest {
        listOf(ON_HOLD, DROPPED, COMPLETED).forEach { status ->
            add(status)

            sync(onHiatus = true)
            sync(onHiatus = false)

            remote.getValue(1).status shouldBe status
        }
        coVerify(exactly = 0) { val _ = tracker.update(any(), any()) }
    }

    @Test
    fun `a status changed on the tracker's site during the hiatus stays`() = runTest {
        add(status = READING)
        sync(onHiatus = true)
        remote[1] = remote.getValue(1).copy(status = DROPPED)

        sync(onHiatus = false)

        remote.getValue(1).status shouldBe DROPPED
        holds.getAll().shouldBeEmpty()
    }

    @Test
    fun `going on hold keeps progress made on the tracker's site`() = runTest {
        add(status = READING)
        remote[1] = remote.getValue(1).copy(lastChapterRead = 12.0)

        sync(onHiatus = true)

        remote.getValue(1).lastChapterRead shouldBe 12.0
        local.getValue(1).lastChapterRead shouldBe 12.0
    }

    @Test
    fun `a status the reader picks during the hiatus stays after it`() = runTest {
        add(status = READING)
        sync(onHiatus = true)

        holds.pick(local.getValue(1), ON_HOLD)
        sync(onHiatus = false)

        remote.getValue(1).status shouldBe ON_HOLD
        HiatusHolds.ownStatus(tracker, local.getValue(1), holds.getAll()) shouldBe ReadingStatus.OnHold
    }

    @Test
    fun `a pick that doesn't reach the tracker leaves its own status to go back to`() = runTest {
        add(status = READING)
        sync(onHiatus = true)
        coEvery { tracker.setRemoteStatus(any(), any()) } returns Unit

        holds.pick(local.getValue(1), COMPLETED)
        sync(onHiatus = false)

        remote.getValue(1).status shouldBe READING
    }

    @Test
    fun `reading on during the hiatus keeps a rereading to go back to`() = runTest {
        add(status = REREADING)
        sync(onHiatus = true)
        remote[1] = remote.getValue(1).copy(status = READING, lastChapterRead = 11.0)
        local[1] = remote.getValue(1)

        sync(onHiatus = true)
        remote.getValue(1).status shouldBe ON_HOLD
        sync(onHiatus = false)

        remote.getValue(1).status shouldBe REREADING
        remote.getValue(1).lastChapterRead shouldBe 11.0
    }

    @Test
    fun `a status picked while a sync runs isn't put on hold after`() = runTest {
        add(status = READING)
        var picked = false

        holds.sync {
            val entries = entries(onHiatus = !picked)
            if (!picked) {
                picked = true
                holds.pick(local.getValue(1), REREADING)
            }
            entries
        }

        remote.getValue(1).status shouldBe REREADING
        holds.getAll().shouldBeEmpty()
    }

    @Test
    fun `an entry that is hidden or unlinked while a sync runs is left alone`() = runTest {
        add(status = READING)
        var loads = 0

        holds.sync { if (loads++ == 0) entries(onHiatus = true) else HiatusHolds.Entries(emptyList(), emptyList()) }

        remote.getValue(1).status shouldBe READING
        holds.getAll().shouldBeEmpty()
    }

    @Test
    fun `both copies of a series from two sources get the status back`() = runTest {
        add(status = READING)
        sync(onHiatus = true)
        val saved = mutableMapOf<Long, Long>()
        coEvery { upsertTrack.await(any()) } answers { firstArg<Track>().let { saved[it.mangaId] = it.status } }
        coEvery { tracker.refresh(any()) } answers {
            val track = firstArg<DbTrack>()
            track.apply { status = remote.getValue(remote_id).status }
        }
        val copies = listOf(local.getValue(1), local.getValue(1).copy(id = 2, mangaId = 2))

        holds.sync { HiatusHolds.Entries(onHiatus = emptyList(), others = copies) }

        saved shouldBe mapOf(1L to READING, 2L to READING)
    }

    @Test
    fun `an unreachable tracker is asked once and tried again the next time`() = runTest {
        add(status = READING)
        add(status = READING, remoteId = 2)
        val online = remote.toMap()
        coEvery { tracker.refresh(any()) } throws IOException()

        sync(onHiatus = true)
        coVerify(exactly = 1) { val _ = tracker.refresh(any()) }

        coEvery { tracker.refresh(any()) } answers { online.getValue(firstArg<DbTrack>().remote_id).toDbTrack() }
        sync(onHiatus = true)
        remote.values.map { it.status } shouldBe listOf(ON_HOLD, ON_HOLD)
    }

    @Test
    fun `a series that is also in the library from a source without the hiatus stays on hold`() = runTest {
        add(status = READING)
        val secondSource = local.getValue(1).copy(id = 2, mangaId = 2)

        holds.sync { HiatusHolds.Entries(onHiatus = tracks(), others = listOf(secondSource)) }

        remote.getValue(1).status shouldBe ON_HOLD
    }

    private suspend fun sync(onHiatus: Boolean) = holds.sync { entries(onHiatus) }

    private fun entries(onHiatus: Boolean): HiatusHolds.Entries {
        val (paused, others) = tracks().partition { onHiatus }
        return HiatusHolds.Entries(paused, others)
    }

    private fun tracks(): List<Track> = local.values.toList()

    private fun add(status: Long, remoteId: Long = 1) {
        val track = Track(
            id = remoteId,
            mangaId = remoteId,
            trackerId = TRACKER,
            remoteId = remoteId,
            libraryId = null,
            title = "Paper Moons",
            lastChapterRead = 10.0,
            totalChapters = 0,
            status = status,
            score = 0.0,
            remoteUrl = "",
            startDate = null,
            finishDate = null,
            private = false,
        )
        remote[remoteId] = track
        local[remoteId] = track
    }

    private companion object {
        const val TRACKER = 2L
        const val READING = 1L
        const val COMPLETED = 2L
        const val ON_HOLD = 3L
        const val DROPPED = 4L
        const val REREADING = 6L

        val statusNames = mapOf(
            READING to MR.strings.reading,
            COMPLETED to MR.strings.completed,
            ON_HOLD to MR.strings.on_hold,
            DROPPED to MR.strings.dropped,
            REREADING to MR.strings.repeating,
        )
    }
}
