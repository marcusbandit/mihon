package mihon.bandit.library

import io.kotest.matchers.maps.shouldBeEmpty
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import tachiyomi.domain.library.model.LibraryManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.MangaStatus
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant

class ReadingSectionRulesTest {

    private val now = Instant.fromEpochMilliseconds(1_800_000_000_000)

    @Test
    fun `unstarted entries are plan to read`() {
        resolve(libraryManga(total = 10, read = 0)) shouldBe ReadingSection.PlanToRead
    }

    @Test
    fun `started entries are behind or caught up by unread chapters`() {
        resolve(libraryManga(total = 10, read = 4)) shouldBe ReadingSection.Behind
        resolve(libraryManga(total = 10, read = 10)) shouldBe ReadingSection.CaughtUp
    }

    @Test
    fun `an entry whose chapters haven't been fetched is behind rather than caught up`() {
        resolve(libraryManga(total = 0, read = 0), statedStatus = ReadingStatus.Reading) shouldBe ReadingSection.Behind
    }

    @Test
    fun `fully read entries of a finished series are completed`() {
        resolve(libraryManga(total = 10, read = 10, status = MangaStatus.Completed)) shouldBe ReadingSection.Completed
        resolve(libraryManga(total = 10, read = 10, status = MangaStatus.Cancelled)) shouldBe ReadingSection.Completed
        resolve(libraryManga(total = 10, read = 9, status = MangaStatus.Completed)) shouldBe ReadingSection.Behind
    }

    @Test
    fun `tracker status wins over read progress`() {
        val manga = libraryManga(total = 10, read = 3)
        resolve(manga, statedStatus = ReadingStatus.OnHold) shouldBe ReadingSection.OnHold
        resolve(manga, statedStatus = ReadingStatus.Dropped) shouldBe ReadingSection.Dropped
        resolve(manga, statedStatus = ReadingStatus.Completed) shouldBe ReadingSection.Completed
        resolve(libraryManga(total = 10, read = 0), statedStatus = ReadingStatus.Reading) shouldBe
            ReadingSection.Behind
    }

    @Test
    fun `the reader's own category places an entry on no tracker`() {
        val unstarted = libraryManga(total = 10, read = 0, categories = listOf(OTHER, READING))
        val onHold = libraryManga(total = 10, read = 4, categories = listOf(ON_HOLD))
        val finished = libraryManga(total = 10, read = 10, status = MangaStatus.Completed, categories = listOf(READING))

        resolve(unstarted, statedStatus = categoryStatus(unstarted)) shouldBe ReadingSection.Behind
        resolve(onHold, statedStatus = categoryStatus(onHold)) shouldBe ReadingSection.OnHold
        resolve(finished, statedStatus = categoryStatus(finished)) shouldBe ReadingSection.Completed
        categoryStatus(libraryManga(total = 10, read = 4, categories = listOf(OTHER))) shouldBe null
    }

    @Test
    fun `starting an entry in the reader's own plan to read moves it to reading`() {
        val unstarted = libraryManga(total = 10, read = 0, categories = listOf(PLAN_TO_READ))
        val started = libraryManga(total = 10, read = 1, categories = listOf(PLAN_TO_READ))

        resolve(unstarted, statedStatus = categoryStatus(unstarted)) shouldBe ReadingSection.PlanToRead
        resolve(started, statedStatus = categoryStatus(started)) shouldBe ReadingSection.Behind
    }

    @Test
    fun `a picked status holds until the reader reads on`() {
        val pick = StatusPick(ReadingStatus.OnHold, readCount = 4)
        val completed = StatusPick(ReadingStatus.Completed, readCount = 4)
        val untouched = libraryManga(total = 10, read = 4)
        val readOn = libraryManga(total = 10, read = 5)

        ReadingSectionRules.pickedStatus(untouched, pick) shouldBe ReadingStatus.OnHold
        ReadingSectionRules.pickedStatus(readOn, pick) shouldBe null
        ReadingSectionRules.pickedStatus(readOn, completed) shouldBe ReadingStatus.Completed
        ReadingSectionRules.pickedStatus(untouched, pick = null) shouldBe null
    }

    @Test
    fun `a finished series read to the end is completed even while its tracker says reading`() {
        val finished = libraryManga(total = 10, read = 10, status = MangaStatus.Completed)
        val ongoing = libraryManga(total = 10, read = 10, status = MangaStatus.Ongoing)

        resolve(finished, statedStatus = ReadingStatus.Reading) shouldBe ReadingSection.Completed
        resolve(finished, statedStatus = ReadingStatus.PlanToRead) shouldBe ReadingSection.Completed
        ReadingSectionRules.isAheadOfTracker(finished, ReadingStatus.Reading) shouldBe true
        resolve(ongoing, statedStatus = ReadingStatus.Reading) shouldBe ReadingSection.CaughtUp
        ReadingSectionRules.isAheadOfTracker(ongoing, ReadingStatus.Reading) shouldBe false
    }

    @Test
    fun `a finished series keeps a tracker's deliberate on hold or drop`() {
        val finished = libraryManga(total = 10, read = 10, status = MangaStatus.Completed)

        resolve(finished, statedStatus = ReadingStatus.OnHold) shouldBe ReadingSection.OnHold
        resolve(finished, statedStatus = ReadingStatus.Dropped) shouldBe ReadingSection.Dropped
        ReadingSectionRules.isAheadOfTracker(finished, ReadingStatus.Dropped) shouldBe false
        ReadingSectionRules.isAheadOfTracker(finished, ReadingStatus.Completed) shouldBe false
    }

    @Test
    fun `reading entries on hiatus move to the hiatus section`() {
        val caughtUp = libraryManga(total = 10, read = 10, status = MangaStatus.OnHiatus, fetchedAt = now - 30.days)
        val behind = libraryManga(total = 10, read = 2, status = MangaStatus.OnHiatus, fetchedAt = now - 30.days)

        resolve(caughtUp) shouldBe ReadingSection.Hiatus
        resolve(caughtUp, hiatus = fromReading(now)) shouldBe ReadingSection.Hiatus
        resolve(behind, hiatus = fromReading(now)) shouldBe ReadingSection.Hiatus
    }

    @Test
    fun `plan to read entries on hiatus stay put even once started`() {
        val unstarted = libraryManga(total = 10, read = 0, status = MangaStatus.OnHiatus)
        val records = ReadingSectionRules.reconcileHiatus(listOf(unstarted), emptyMap(), emptyMap(), now)
        val started = unstarted.copy(readCount = 1)

        resolve(unstarted, hiatus = records[unstarted.id]) shouldBe ReadingSection.PlanToRead
        records shouldBe mapOf(unstarted.id to HiatusRecord(now.toEpochMilliseconds(), fromReading = false))
        resolve(started, hiatus = records[started.id]) shouldBe ReadingSection.Behind
    }

    @Test
    fun `a chapter fetched after the hiatus began moves the entry back to reading`() {
        val manga = libraryManga(total = 11, read = 10, status = MangaStatus.OnHiatus, fetchedAt = now + 1.days)

        resolve(manga, hiatus = fromReading(now)) shouldBe ReadingSection.Behind
    }

    @Test
    fun `the source status changing back moves the entry back to reading`() {
        val manga = libraryManga(total = 10, read = 10, status = MangaStatus.Ongoing, fetchedAt = now - 30.days)

        resolve(manga, hiatus = fromReading(now)) shouldBe ReadingSection.CaughtUp
        ReadingSectionRules.reconcileHiatus(listOf(manga), emptyMap(), mapOf(manga.id to fromReading(now)), now)
            .shouldBeEmpty()
    }

    @Test
    fun `reconcile records new hiatuses and keeps known ones`() {
        val reading = libraryManga(id = 1, total = 10, read = 10, status = MangaStatus.OnHiatus)
        val known = libraryManga(id = 2, total = 10, read = 5, status = MangaStatus.OnHiatus)
        val onHoldOnTracker = libraryManga(id = 3, total = 10, read = 5, status = MangaStatus.OnHiatus)
        val ongoing = libraryManga(id = 4, total = 10, read = 10, status = MangaStatus.Ongoing)
        val earlier = now - 7.days

        val result = ReadingSectionRules.reconcileHiatus(
            library = listOf(reading, known, onHoldOnTracker, ongoing),
            statedStatuses = mapOf(3L to ReadingStatus.OnHold),
            records = mapOf(2L to fromReading(earlier), 4L to fromReading(earlier), 99L to fromReading(earlier)),
            now = now,
        )

        result shouldBe mapOf(
            1L to fromReading(now),
            2L to fromReading(earlier),
            3L to HiatusRecord(now.toEpochMilliseconds(), fromReading = false),
        )
    }

    @Test
    fun `a series the reader marks goes to hiatus whatever its source or tracker says`() {
        val reading = libraryManga(id = 1, total = 10, read = 4, fetchedAt = now - 30.days)
        val unstarted = libraryManga(id = 2, total = 10, read = 0, fetchedAt = now - 30.days)
        val records = ReadingSectionRules.markHiatus(listOf(reading, unstarted), emptyMap(), onHiatus = true, now)

        resolve(reading, hiatus = records[reading.id]) shouldBe ReadingSection.Hiatus
        resolve(unstarted, hiatus = records[unstarted.id]) shouldBe ReadingSection.Hiatus
        resolve(reading, statedStatus = ReadingStatus.Dropped, hiatus = records[reading.id]) shouldBe
            ReadingSection.Hiatus
        ReadingSectionRules.reconcileHiatus(listOf(reading, unstarted), emptyMap(), records, now) shouldBe records
    }

    @Test
    fun `a new chapter ends the reader's hiatus and moves the series to behind`() {
        val marked = libraryManga(total = 10, read = 10, fetchedAt = now - 30.days)
        val records = ReadingSectionRules.markHiatus(listOf(marked), emptyMap(), onHiatus = true, now)
        val withNewChapter = marked.copy(totalChapters = 11, chapterFetchedAt = now + 1.days)

        resolve(withNewChapter, hiatus = records[marked.id]) shouldBe ReadingSection.Behind
        ReadingSectionRules.reconcileHiatus(listOf(withNewChapter), emptyMap(), records, now + 1.days)
            .shouldBeEmpty()
    }

    @Test
    fun `a new chapter ends the reader's hiatus even while the source still says on hiatus`() {
        val marked = libraryManga(total = 10, read = 10, status = MangaStatus.OnHiatus, fetchedAt = now - 30.days)
        val records = ReadingSectionRules.markHiatus(listOf(marked), emptyMap(), onHiatus = true, now)
        val withNewChapter = marked.copy(totalChapters = 11, chapterFetchedAt = now + 1.days)
        val later = now + 2.days

        val reconciled = ReadingSectionRules.reconcileHiatus(listOf(withNewChapter), emptyMap(), records, later)

        resolve(withNewChapter, hiatus = reconciled[marked.id]) shouldBe ReadingSection.Behind
        ReadingSectionRules.reconcileHiatus(listOf(withNewChapter), emptyMap(), reconciled, later + 1.days) shouldBe
            reconciled
    }

    @Test
    fun `removing a series from hiatus holds even while its source says on hiatus`() {
        val sourceOnHiatus = libraryManga(id = 1, total = 10, read = 10, status = MangaStatus.OnHiatus)
        val marked = libraryManga(id = 2, total = 10, read = 4)
        val onHiatus = mapOf(1L to fromReading(now - 7.days)) +
            ReadingSectionRules.markHiatus(listOf(marked), emptyMap(), onHiatus = true, now)

        val removed = ReadingSectionRules.markHiatus(listOf(sourceOnHiatus, marked), onHiatus, onHiatus = false, now)
        val reconciled = ReadingSectionRules.reconcileHiatus(listOf(sourceOnHiatus, marked), emptyMap(), removed, now)

        resolve(sourceOnHiatus, hiatus = reconciled[sourceOnHiatus.id]) shouldBe ReadingSection.CaughtUp
        resolve(marked, hiatus = reconciled[marked.id]) shouldBe ReadingSection.Behind
        reconciled.keys shouldBe setOf(sourceOnHiatus.id)
    }

    private fun resolve(
        manga: LibraryManga,
        statedStatus: ReadingStatus? = null,
        hiatus: HiatusRecord? = null,
    ) = ReadingSectionRules.resolve(manga, statedStatus, hiatus)

    private fun categoryStatus(manga: LibraryManga) = ReadingSectionRules.categoryStatus(
        manga = manga,
        categoryStatuses = mapOf(
            READING to ReadingStatus.Reading,
            PLAN_TO_READ to ReadingStatus.PlanToRead,
            ON_HOLD to ReadingStatus.OnHold,
        ),
    )

    private fun fromReading(since: Instant) = HiatusRecord(since.toEpochMilliseconds(), fromReading = true)

    private fun libraryManga(
        id: Long = 1,
        total: Long,
        read: Long,
        status: MangaStatus = MangaStatus.Ongoing,
        fetchedAt: Instant? = null,
        categories: List<Long> = emptyList(),
    ) = LibraryManga(
        manga = Manga.create().copy(id = id, status = status),
        categories = categories,
        totalChapters = total,
        readCount = read,
        bookmarkCount = 0,
        latestUpload = null,
        chapterFetchedAt = fetchedAt,
        lastRead = null,
    )

    private companion object {
        const val OTHER = 1L
        const val READING = 2L
        const val PLAN_TO_READ = 3L
        const val ON_HOLD = 4L
    }
}
