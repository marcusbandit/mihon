package mihon.bandit.library

import kotlinx.serialization.Serializable
import tachiyomi.domain.library.model.LibraryManga
import tachiyomi.domain.manga.model.MangaStatus
import kotlin.time.Instant

/**
 * What the library knows about an entry's hiatus.
 *
 * @property sinceMillis when the hiatus began: first seen from the source, or marked by the reader.
 * @property fromReading whether the entry was in Reading when its source went on hiatus. Only those move to On hold >
 *  Hiatus; one that was in Plan to read or anywhere else stays where it is, even once the reader starts it.
 * @property manual whether the reader marked it, whatever the source says. It stays in Hiatus until a chapter arrives.
 */
@Serializable
data class HiatusRecord(val sinceMillis: Long, val fromReading: Boolean, val manual: Boolean = false) {
    val since: Instant get() = Instant.fromEpochMilliseconds(sinceMillis)
}

/** Pure rules that place library entries in [ReadingSection]s and keep the hiatus records current. */
object ReadingSectionRules {

    /** Source statuses after which no more chapters are expected. */
    private val finishedStatuses = setOf(MangaStatus.Completed, MangaStatus.Cancelled)

    /** Tracker statuses that a finished series read to the end has outgrown, unlike a deliberate on hold or drop. */
    private val outgrownTrackerStatuses = setOf(ReadingStatus.Reading, ReadingStatus.PlanToRead)

    fun progressStatus(manga: LibraryManga): ReadingStatus = when {
        !manga.hasStarted -> ReadingStatus.PlanToRead
        manga.unreadCount == 0L && manga.manga.status in finishedStatuses -> ReadingStatus.Completed
        else -> ReadingStatus.Reading
    }

    /**
     * The entry's status: [statedStatus], from a linked tracker or else the reader's own category, wins over read
     * progress, except that a finished series read to the end is completed even while it still says reading.
     */
    fun status(manga: LibraryManga, statedStatus: ReadingStatus?): ReadingStatus {
        return if (statedStatus == null || isAheadOfTracker(manga, statedStatus)) {
            progressStatus(manga)
        } else {
            statedStatus
        }
    }

    /**
     * The status the reader gave [manga] by putting it in a category named like one, with [categoryStatuses] by
     * category id. Starting a series outgrows Plan to read, as no tracker is there to move it on.
     */
    fun categoryStatus(manga: LibraryManga, categoryStatuses: Map<Long, ReadingStatus>): ReadingStatus? {
        return manga.categories
            .firstNotNullOfOrNull { categoryStatuses[it] }
            ?.takeUnless { it == ReadingStatus.PlanToRead && manga.hasStarted }
    }

    /**
     * The status the reader picked for an entry that now has [readCount] read chapters. Reading on outgrows any but
     * Completed, as it does on a tracker, which would move the entry to Reading.
     */
    fun pickedStatus(readCount: Long, pick: StatusPick?): ReadingStatus? {
        return pick?.status?.takeUnless { it != ReadingStatus.Completed && readCount > pick.readCount }
    }

    /** Whether [manga] is completed while its tracker, at [trackerStatus], still says it isn't. */
    fun isAheadOfTracker(manga: LibraryManga, trackerStatus: ReadingStatus?): Boolean {
        return progressStatus(manga) == ReadingStatus.Completed && trackerStatus in outgrownTrackerStatuses
    }

    /**
     * @param statedStatus the status of a linked tracker or the reader's own category, used as [status] describes.
     * @param hiatus the entry's hiatus record, or null if none has been made yet.
     */
    fun resolve(manga: LibraryManga, statedStatus: ReadingStatus?, hiatus: HiatusRecord?): ReadingSection {
        if (hiatus?.manual == true && !hasChapterSince(manga, hiatus)) return ReadingSection.Hiatus
        return when (status(manga, statedStatus)) {
            ReadingStatus.Reading -> when {
                isPausedForHiatus(manga, hiatus) -> ReadingSection.Hiatus
                // One added from a list of its source has no chapters until it's first opened or updated
                manga.unreadCount > 0L || manga.totalChapters == 0L -> ReadingSection.Behind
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
     * seen, keeps it while the source says so, and loses it once the source status changes, which moves it back. A
     * record the reader made is kept until a chapter arrives, and then gives way to what the source says.
     */
    fun reconcileHiatus(
        library: List<LibraryManga>,
        statedStatuses: Map<Long, ReadingStatus>,
        records: Map<Long, HiatusRecord>,
        now: Instant,
    ): Map<Long, HiatusRecord> {
        return library
            .mapNotNull { manga ->
                val record = records[manga.id]
                val sourceOnHiatus = manga.manga.status == MangaStatus.OnHiatus
                val reconciled = when {
                    record?.manual == true && !hasChapterSince(manga, record) -> record
                    // The chapter that ended the reader's hiatus also counts against the source's, so it stays out
                    record?.manual == true && sourceOnHiatus -> record.copy(fromReading = true, manual = false)
                    !sourceOnHiatus -> null
                    record != null && !record.manual -> record
                    else -> {
                        val status = status(manga, statedStatuses[manga.id])
                        HiatusRecord(now.toEpochMilliseconds(), fromReading = status == ReadingStatus.Reading)
                    }
                }
                reconciled?.let { manga.id to it }
            }
            .toMap()
    }

    /**
     * Returns [records] with [library] marked as on hiatus by the reader, or taken out of it. An entry taken out while
     * its source still says ON_HIATUS keeps a record that holds it out, or the next reconcile would put it back.
     */
    fun markHiatus(
        library: List<LibraryManga>,
        records: Map<Long, HiatusRecord>,
        onHiatus: Boolean,
        now: Instant,
    ): Map<Long, HiatusRecord> {
        val nowMillis = now.toEpochMilliseconds()
        return records.toMutableMap().apply {
            library.forEach { manga ->
                when {
                    onHiatus -> put(manga.id, HiatusRecord(nowMillis, fromReading = true, manual = true))
                    manga.manga.status == MangaStatus.OnHiatus -> {
                        put(manga.id, HiatusRecord(nowMillis, fromReading = false))
                    }
                    else -> remove(manga.id)
                }
            }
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
        return !hasChapterSince(manga, hiatus)
    }

    private fun hasChapterSince(manga: LibraryManga, hiatus: HiatusRecord): Boolean {
        val lastFetch = manga.chapterFetchedAt
        return lastFetch != null && lastFetch > hiatus.since
    }
}
