package mihon.bandit.library

import tachiyomi.domain.library.model.LibraryManga
import tachiyomi.domain.manga.model.MangaStatus
import kotlin.time.Instant

/** Pure rules that place library entries in [ReadingSection]s and keep the hiatus record current. */
object ReadingSectionRules {

    /** Source statuses after which no more chapters are expected. */
    private val finishedStatuses = setOf(MangaStatus.Completed, MangaStatus.Cancelled)

    fun progressStatus(manga: LibraryManga): ReadingStatus = when {
        !manga.hasStarted -> ReadingStatus.PlanToRead
        manga.unreadCount == 0L && manga.manga.status in finishedStatuses -> ReadingStatus.Completed
        else -> ReadingStatus.Reading
    }

    /**
     * @param trackerStatus the status of a linked tracker, which wins over read progress.
     * @param hiatusSince when the entry was moved out of Reading for a hiatus, or null if it hasn't been recorded yet.
     */
    fun resolve(manga: LibraryManga, trackerStatus: ReadingStatus?, hiatusSince: Instant?): ReadingSection {
        return when (trackerStatus ?: progressStatus(manga)) {
            ReadingStatus.Reading -> when {
                isPausedForHiatus(manga, hiatusSince) -> ReadingSection.Hiatus
                manga.unreadCount > 0L -> ReadingSection.Behind
                else -> ReadingSection.CaughtUp
            }
            ReadingStatus.PlanToRead -> ReadingSection.PlanToRead
            ReadingStatus.Completed -> ReadingSection.Completed
            ReadingStatus.OnHold -> ReadingSection.OnHold
            ReadingStatus.Dropped -> ReadingSection.Dropped
        }
    }

    /**
     * Returns the hiatus record for [library]: when each entry that was in Reading went on hiatus. An entry gets a
     * record the first time it is seen in Reading with the source status ON_HIATUS, keeps it while the source says so,
     * and loses it once the source status changes. A chapter fetched after the record moves the entry back to Reading
     * before that, see [resolve]. Entries in any other status never get one, so Plan to read stays where it is.
     */
    fun reconcileHiatus(
        library: List<LibraryManga>,
        trackerStatuses: Map<Long, ReadingStatus>,
        hiatusSince: Map<Long, Instant>,
        now: Instant,
    ): Map<Long, Instant> {
        return library
            .filter { it.manga.status == MangaStatus.OnHiatus }
            .mapNotNull { manga ->
                val since = hiatusSince[manga.id]
                    ?: now.takeIf { (trackerStatuses[manga.id] ?: progressStatus(manga)) == ReadingStatus.Reading }
                since?.let { manga.id to it }
            }
            .toMap()
    }

    private fun isPausedForHiatus(manga: LibraryManga, hiatusSince: Instant?): Boolean {
        if (manga.manga.status != MangaStatus.OnHiatus) return false
        val lastFetch = manga.chapterFetchedAt
        return hiatusSince == null || lastFetch == null || lastFetch <= hiatusSince
    }
}
