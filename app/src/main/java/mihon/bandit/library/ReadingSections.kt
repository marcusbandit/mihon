package mihon.bandit.library

import android.content.Context
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.domain.track.model.toDbTrack
import eu.kanade.domain.track.service.TrackPreferences
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.track.EnhancedTracker
import eu.kanade.tachiyomi.data.track.TrackerManager
import eu.kanade.tachiyomi.ui.library.LibraryItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import mihon.core.metro.AppCoroutineScope
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.domain.category.model.Category
import tachiyomi.domain.library.model.LibraryManga
import tachiyomi.domain.manga.interactor.GetLibraryManga
import tachiyomi.domain.track.interactor.GetTracksPerManga
import tachiyomi.domain.track.model.Track
import tachiyomi.i18n.MR
import kotlin.time.Clock

/** Places library entries in [ReadingSection]s and keeps the hiatus record in step with the library. */
@Inject
@SingleIn(AppScope::class)
class ReadingSections(
    private val context: Context,
    private val getLibraryManga: GetLibraryManga,
    private val getTracksPerManga: GetTracksPerManga,
    private val trackerManager: TrackerManager,
    private val trackPreferences: TrackPreferences,
    private val hiatusStore: HiatusStore,
    @AppCoroutineScope private val appScope: CoroutineScope,
) {

    data class Inputs(
        val trackerStatuses: Map</* Manga */ Long, ReadingStatus> = emptyMap(),
        val hiatusRecords: Map</* Manga */ Long, HiatusRecord> = emptyMap(),
    )

    /**
     * Tracker statuses and hiatus records for [group]. Collecting it also brings the hiatus records up to date in the
     * background, for changes made since the last library update, without holding up the library's first frame.
     */
    fun subscribe(): Flow<Inputs> {
        return combine(
            getTracksPerManga.subscribe().map(::trackerStatuses),
            hiatusStore.changes(),
            ::Inputs,
        )
            .onStart { appScope.launch { reconcile() } }
            .distinctUntilChanged()
    }

    /**
     * Records entries whose source went on hiatus, forgets the ones whose source status moved on, and ends the reader's
     * own hiatus marks once a chapter arrives. Trackers that still say reading for a finished series read to the end
     * are told it's completed.
     */
    suspend fun reconcile() {
        val library = getLibraryManga.await()
        val tracksPerManga = getTracksPerManga.await()
        if (trackPreferences.autoUpdateTrack.get()) completeOnTrackers(library, tracksPerManga)
        val trackerStatuses = trackerStatuses(tracksPerManga)
        hiatusStore.update { records ->
            ReadingSectionRules.reconcileHiatus(
                library = library,
                trackerStatuses = trackerStatuses,
                records = records,
                now = Clock.System.now(),
            )
        }
    }

    /** The ids of the library entries in On hold > Hiatus, whatever the library's search and filters show. */
    fun subscribeHiatusIds(): Flow<Set<Long>> {
        return combine(getLibraryManga.subscribe(), subscribe()) { library, inputs ->
            library
                .filter { resolve(it, inputs) == ReadingSection.Hiatus }
                .mapTo(HashSet()) { it.id }
        }
            .distinctUntilChanged()
    }

    /** Puts the entries with [mangaIds] in Hiatus until a chapter arrives, or takes them out of it. */
    fun markHiatus(mangaIds: Collection<Long>, onHiatus: Boolean) {
        appScope.launch {
            val library = getLibraryManga.await().filter { it.id in mangaIds }
            hiatusStore.update { records ->
                ReadingSectionRules.markHiatus(library, records, onHiatus, Clock.System.now())
            }
        }
    }

    suspend fun filter(library: List<LibraryManga>, section: ReadingSection): List<LibraryManga> {
        val inputs = Inputs(trackerStatuses(getTracksPerManga.await()), hiatusStore.get())
        return library.filter { resolve(it, inputs) == section }
    }

    /**
     * Groups [items] by section as virtual categories, ahead of the manual ones. Every section shows even when empty,
     * since the library addresses its pages by index and a section coming and going would move the reader elsewhere.
     */
    fun group(
        items: List<LibraryItem>,
        inputs: Inputs,
        categories: List<Category>,
    ): Map<Category, List</* LibraryItem */ Long>> {
        val itemsBySection = items.groupBy({ resolve(it.libraryManga, inputs) }, { it.id })
        val flags = categories.find { it.isSystemCategory }?.flags ?: 0L
        return ReadingSection.entries
            .associate { section ->
                val category = Category(
                    id = section.categoryId,
                    name = label(section),
                    order = section.ordinal.toLong(),
                    flags = flags,
                )
                category to itemsBySection[section].orEmpty()
            }
    }

    private fun resolve(manga: LibraryManga, inputs: Inputs): ReadingSection {
        return ReadingSectionRules.resolve(
            manga = manga,
            trackerStatus = inputs.trackerStatuses[manga.id],
            hiatus = inputs.hiatusRecords[manga.id],
        )
    }

    private fun label(section: ReadingSection): String = when (section) {
        ReadingSection.CaughtUp -> context.getString(R.string.bandit_section_caught_up)
        ReadingSection.Behind -> context.getString(R.string.bandit_section_behind)
        ReadingSection.PlanToRead -> context.stringResource(MR.strings.plan_to_read)
        ReadingSection.Completed -> context.stringResource(MR.strings.completed)
        ReadingSection.OnHold -> context.stringResource(MR.strings.on_hold)
        ReadingSection.Hiatus -> context.getString(R.string.bandit_section_hiatus)
        ReadingSection.Dropped -> context.stringResource(MR.strings.dropped)
    }

    private suspend fun completeOnTrackers(library: List<LibraryManga>, tracksPerManga: Map<Long, List<Track>>) {
        val now = Clock.System.now().toEpochMilliseconds()
        library.forEach { manga ->
            tracksPerManga[manga.id].orEmpty().forEach { track ->
                val tracker = trackerManager.get(track.trackerId)
                    ?.takeIf { it.isLoggedIn && it !is EnhancedTracker }
                    ?: return@forEach
                val trackerStatus = TrackerStatusNames.statusFor(tracker.getStatus(track.status))
                if (!ReadingSectionRules.isAheadOfTracker(manga, trackerStatus)) return@forEach

                val dbTrack = track.toDbTrack()
                if (dbTrack.finished_reading_date == 0L) dbTrack.finished_reading_date = now
                tracker.setRemoteStatus(dbTrack, tracker.getCompletionStatus())
            }
        }
    }

    /**
     * Reads each entry's status from its trackers. With more than one, the tracker with the most chapters read is the
     * most likely to be current, so it wins. Enhanced trackers are skipped: they mirror read progress rather than say
     * what the reader intends, and would call every caught up series Completed.
     */
    private fun trackerStatuses(tracksPerManga: Map<Long, List<Track>>): Map<Long, ReadingStatus> {
        return tracksPerManga.mapNotNull { (mangaId, tracks) ->
            tracks
                .sortedByDescending { it.lastChapterRead }
                .firstNotNullOfOrNull { track ->
                    val tracker = trackerManager.get(track.trackerId)?.takeIf { it !is EnhancedTracker }
                    TrackerStatusNames.statusFor(tracker?.getStatus(track.status))
                }
                ?.let { mangaId to it }
        }
            .toMap()
    }
}
