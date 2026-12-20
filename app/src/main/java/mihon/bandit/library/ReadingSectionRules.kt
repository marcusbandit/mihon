package mihon.bandit.library

import kotlinx.serialization.Serializable
import tachiyomi.domain.library.model.LibraryManga
import tachiyomi.domain.manga.model.MangaStatus
import kotlin.time.Instant

/**
 * What the library saw when an entry's source went on hiatus.
 *
 * @property sinceMillis when the hiatus was first seen.
 * @property fromReading whether the entry was in Reading then. Only those move to On hold > Hiatus; one that was in
 *  Plan to read or anywhere else stays where it is, even once the reader starts it.
 */
@Serializable
data class HiatusRecord(val sinceMillis: Long, val fromReading: Boolean) {
    val since: Instant get() = Instant.fromEpochMilliseconds(sinceMillis)
}

/** Pure rules that place library entries in [ReadingSection]s and keep the hiatus records current. */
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
     * @param hiatus the entry's hiatus record, or null if none has been made yet.
     */
    fun resolve(manga: LibraryManga, trackerStatus: ReadingStatus?, hiatus: HiatusRecord?): ReadingSection {
        return when (trackerStatus ?: progressStatus(manga)) {
            ReadingStatus.Reading -> when {
                isPausedForHiatus(manga, hiatus) -> ReadingSection.Hiatus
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
     * Returns the hiatus records for [library]. An entry whose source is ON_HIATUS gets a record the first time it is
     * seen, keeps it while the source says so, and loses it once the source status changes, which moves it back.
     */
    fun reconcileHiatus(
        library: List<LibraryManga>,
        trackerStatuses: Map<Long, ReadingStatus>,
        records: Map<Long, HiatusRecord>,
        now: Instant,
    ): Map<Long, HiatusRecord> {
        return library
            .filter { it.manga.status == MangaStatus.OnHiatus }
            .associate { manga ->
                val record = records[manga.id] ?: run {
                    val status = trackerStatuses[manga.id] ?: progressStatus(manga)
                    HiatusRecord(now.toEpochMilliseconds(), fromReading = status == ReadingStatus.Reading)
                }
                manga.id to record
            }
    }

    /**
     * An entry in Reading pauses while its source is on hiatus, until a chapter arrives after the hiatus began. Without
     * a record yet, the hiatus is taken to have begun while it was being read.
     */
    private fun isPausedForHiatus(manga: LibraryManga, hiatus: HiatusRecord?): Boolean {
        if (manga.manga.status != MangaStatus.OnHiatus) return false
        if (hiatus == null) return true
        if (!hiatus.fromReading) return false
        val lastFetch = manga.chapterFetchedAt
        return lastFetch == null || lastFetch <= hiatus.since
    }
}
