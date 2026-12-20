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
    fun `fully read entries of a finished series are completed`() {
        resolve(libraryManga(total = 10, read = 10, status = MangaStatus.Completed)) shouldBe ReadingSection.Completed
        resolve(libraryManga(total = 10, read = 10, status = MangaStatus.Cancelled)) shouldBe ReadingSection.Completed
        resolve(libraryManga(total = 10, read = 9, status = MangaStatus.Completed)) shouldBe ReadingSection.Behind
    }

    @Test
    fun `tracker status wins over read progress`() {
        val manga = libraryManga(total = 10, read = 3)
        resolve(manga, trackerStatus = ReadingStatus.OnHold) shouldBe ReadingSection.OnHold
        resolve(manga, trackerStatus = ReadingStatus.Dropped) shouldBe ReadingSection.Dropped
        resolve(manga, trackerStatus = ReadingStatus.Completed) shouldBe ReadingSection.Completed
        resolve(libraryManga(total = 10, read = 0), trackerStatus = ReadingStatus.Reading) shouldBe
            ReadingSection.Behind
    }

    @Test
    fun `reading entries on hiatus move to the hiatus section`() {
        val caughtUp = libraryManga(total = 10, read = 10, status = MangaStatus.OnHiatus, fetchedAt = now - 30.days)
        val behind = libraryManga(total = 10, read = 2, status = MangaStatus.OnHiatus, fetchedAt = now - 30.days)

        resolve(caughtUp) shouldBe ReadingSection.Hiatus
        resolve(caughtUp, hiatusSince = now) shouldBe ReadingSection.Hiatus
        resolve(behind, hiatusSince = now) shouldBe ReadingSection.Hiatus
    }

    @Test
    fun `plan to read entries on hiatus stay in plan to read`() {
        val manga = libraryManga(total = 10, read = 0, status = MangaStatus.OnHiatus)

        resolve(manga) shouldBe ReadingSection.PlanToRead
        ReadingSectionRules.reconcileHiatus(listOf(manga), emptyMap(), emptyMap(), now).shouldBeEmpty()
    }

    @Test
    fun `a chapter fetched after the hiatus began moves the entry back to reading`() {
        val manga = libraryManga(total = 11, read = 10, status = MangaStatus.OnHiatus, fetchedAt = now + 1.days)

        resolve(manga, hiatusSince = now) shouldBe ReadingSection.Behind
    }

    @Test
    fun `the source status changing back moves the entry back to reading`() {
        val manga = libraryManga(total = 10, read = 10, status = MangaStatus.Ongoing, fetchedAt = now - 30.days)

        resolve(manga, hiatusSince = now) shouldBe ReadingSection.CaughtUp
        ReadingSectionRules.reconcileHiatus(listOf(manga), emptyMap(), mapOf(manga.id to now), now).shouldBeEmpty()
    }

    @Test
    fun `reconcile records entries in reading and keeps when their hiatus began`() {
        val reading = libraryManga(id = 1, total = 10, read = 10, status = MangaStatus.OnHiatus)
        val known = libraryManga(id = 2, total = 10, read = 5, status = MangaStatus.OnHiatus)
        val onHoldOnTracker = libraryManga(id = 3, total = 10, read = 5, status = MangaStatus.OnHiatus)
        val ongoing = libraryManga(id = 4, total = 10, read = 10, status = MangaStatus.Ongoing)
        val earlier = now - 7.days

        val result = ReadingSectionRules.reconcileHiatus(
            library = listOf(reading, known, onHoldOnTracker, ongoing),
            trackerStatuses = mapOf(3L to ReadingStatus.OnHold),
            hiatusSince = mapOf(2L to earlier, 4L to earlier, 99L to earlier),
            now = now,
        )

        result shouldBe mapOf(1L to now, 2L to earlier)
    }

    private fun resolve(
        manga: LibraryManga,
        trackerStatus: ReadingStatus? = null,
        hiatusSince: Instant? = null,
    ) = ReadingSectionRules.resolve(manga, trackerStatus, hiatusSince)

    private fun libraryManga(
        id: Long = 1,
        total: Long,
        read: Long,
        status: MangaStatus = MangaStatus.Ongoing,
        fetchedAt: Instant? = null,
    ) = LibraryManga(
        manga = Manga.create().copy(id = id, status = status),
        categories = emptyList(),
        totalChapters = total,
        readCount = read,
        bookmarkCount = 0,
        latestUpload = null,
        chapterFetchedAt = fetchedAt,
        lastRead = null,
    )
}
