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
        coEvery { update(any(), any()) } answers {
            val track = firstArg<DbTrack>()
            remote[track.remote_id] = remote.getValue(track.remote_id)
                .copy(status = track.status, lastChapterRead = track.last_chapter_read)
            track
        }
    }

    private val holds = HiatusHolds(
        preferenceStore = InMemoryPreferenceStore(),
        json = Json,
        trackerManager = mockk<TrackerManager> { every { get(TRACKER) } returns tracker },
        upsertTrack = mockk<UpsertTrack> {
            coEvery { await(any()) } answers {
                val track = firstArg<Track>()
                local[track.remoteId] = track
            }
        },
    )

    @Test
    fun `a series goes on hold with its hiatus and gets its own status back after`() = runTest {
        add(status = REREADING)

        sync(onHiatus = tracks(), others = emptyList())
        remote.getValue(1).status shouldBe ON_HOLD
        HiatusHolds.ownStatus(tracker, local.getValue(1), holds.getAll()) shouldBe ReadingStatus.Reading

        sync(onHiatus = emptyList(), others = tracks())
        remote.getValue(1).status shouldBe REREADING
        local.getValue(1).status shouldBe REREADING
        holds.getAll().shouldBeEmpty()
    }

    @Test
    fun `a status the reader gave the tracker stays`() = runTest {
        listOf(ON_HOLD, DROPPED, COMPLETED).forEach { status ->
            add(status)

            sync(onHiatus = tracks(), others = emptyList())
            sync(onHiatus = emptyList(), others = tracks())

            remote.getValue(1).status shouldBe status
        }
        coVerify(exactly = 0) { val _ = tracker.update(any(), any()) }
    }

    @Test
    fun `a status changed on the tracker's site during the hiatus stays`() = runTest {
        add(status = READING)
        sync(onHiatus = tracks(), others = emptyList())
        remote[1] = remote.getValue(1).copy(status = DROPPED)

        sync(onHiatus = emptyList(), others = tracks())

        remote.getValue(1).status shouldBe DROPPED
        holds.getAll().shouldBeEmpty()
    }

    @Test
    fun `going on hold keeps progress made on the tracker's site`() = runTest {
        add(status = READING)
        remote[1] = remote.getValue(1).copy(lastChapterRead = 12.0)

        sync(onHiatus = tracks(), others = emptyList())

        remote.getValue(1).lastChapterRead shouldBe 12.0
        local.getValue(1).lastChapterRead shouldBe 12.0
    }

    @Test
    fun `a forgotten hold leaves the tracker as it is`() = runTest {
        add(status = READING)
        sync(onHiatus = tracks(), others = emptyList())

        holds.forget(tracks())
        sync(onHiatus = emptyList(), others = tracks())

        remote.getValue(1).status shouldBe ON_HOLD
        HiatusHolds.ownStatus(tracker, local.getValue(1), holds.getAll()) shouldBe ReadingStatus.OnHold
    }

    @Test
    fun `a status picked while a sync runs isn't put on hold after`() = runTest {
        add(status = READING)

        holds.sync {
            val entries = HiatusHolds.Entries(onHiatus = tracks(), others = emptyList())
            holds.forget(tracks())
            entries
        }

        remote.getValue(1).status shouldBe READING
    }

    @Test
    fun `an unreachable tracker is asked once and tried again the next time`() = runTest {
        add(status = READING)
        add(status = READING, remoteId = 2)
        val online = remote.toMap()
        coEvery { tracker.refresh(any()) } throws IOException()

        sync(onHiatus = tracks(), others = emptyList())
        coVerify(exactly = 1) { val _ = tracker.refresh(any()) }

        coEvery { tracker.refresh(any()) } answers { online.getValue(firstArg<DbTrack>().remote_id).toDbTrack() }
        sync(onHiatus = tracks(), others = emptyList())
        remote.values.map { it.status } shouldBe listOf(ON_HOLD, ON_HOLD)
    }

    @Test
    fun `a series that is also in the library from a source without the hiatus stays on hold`() = runTest {
        add(status = READING)
        sync(onHiatus = tracks(), others = tracks())

        remote.getValue(1).status shouldBe ON_HOLD
    }

    private suspend fun sync(onHiatus: List<Track>, others: List<Track>) {
        holds.sync { HiatusHolds.Entries(onHiatus, others) }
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
