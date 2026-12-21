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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import mihon.bandit.hidden.HiddenManga
import mihon.core.metro.AppCoroutineScope
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.domain.category.interactor.GetCategories
import tachiyomi.domain.category.model.Category
import tachiyomi.domain.library.model.LibraryManga
import tachiyomi.domain.manga.interactor.GetLibraryManga
import tachiyomi.domain.track.interactor.GetTracksPerManga
import tachiyomi.domain.track.model.Track
import kotlin.time.Clock

/** Places library entries in [ReadingSection]s and keeps the hiatus record in step with the library. */
@Inject
@SingleIn(AppScope::class)
class ReadingSections(
    private val context: Context,
    private val getLibraryManga: GetLibraryManga,
    private val getTracksPerManga: GetTracksPerManga,
    private val getCategories: GetCategories,
    private val trackerManager: TrackerManager,
    private val trackPreferences: TrackPreferences,
    private val hiatusStore: HiatusStore,
    private val hiddenManga: HiddenManga,
    @AppCoroutineScope private val appScope: CoroutineScope,
) {

    data class Inputs(
        val trackerStatuses: Map</* Manga */ Long, ReadingStatus> = emptyMap(),
        val categoryStatuses: Map</* Category */ Long, ReadingStatus> = emptyMap(),
        val hiatusRecords: Map</* Manga */ Long, HiatusRecord> = emptyMap(),
        val hiddenIds: Set</* Manga */ Long> = emptySet(),
        val showHidden: Boolean = false,
    )

    /**
     * Tracker and category statuses, hiatus records and hidden series for [group]. Collecting it also brings the
     * hiatus records up to date in the background, for changes made since the last library update, without holding up
     * the library's first frame.
     */
    fun subscribe(): Flow<Inputs> {
        return combine(
            getTracksPerManga.subscribe().map(::trackerStatuses),
            getCategories.subscribe().map(::categoryStatuses),
            hiatusStore.changes(),
            hiddenManga.ids,
            hiddenManga.incognito,
            ::Inputs,
        )
            .onStart { appScope.launch { reconcile() } }
            .distinctUntilChanged()
    }

    /**
     * Records entries whose source went on hiatus, forgets the ones whose source status moved on, and ends the reader's
     * own hiatus marks once a chapter arrives. Trackers that still say reading for a finished series read to the end
     * are told it's completed, unless it's hidden.
     */
    suspend fun reconcile() {
        val library = getLibraryManga.await()
        val tracksPerManga = getTracksPerManga.await()
        if (trackPreferences.autoUpdateTrack.get()) {
            completeOnTrackers(library.filterNot { hiddenManga.isHidden(it.manga) }, tracksPerManga)
        }
        val trackerStatuses = trackerStatuses(tracksPerManga)
        val categoryStatuses = categoryStatuses(getCategories.await())
        val statedStatuses = library
            .mapNotNull { manga -> statedStatus(manga, trackerStatuses, categoryStatuses)?.let { manga.id to it } }
            .toMap()
        hiatusStore.update { records ->
            ReadingSectionRules.reconcileHiatus(
                library = library,
                statedStatuses = statedStatuses,
                records = records,
                now = Clock.System.now(),
            )
        }
    }

    /** The ids of the library entries in On hold > Hiatus, whatever the library's search and filters show. */
    fun subscribeHiatusIds(): Flow<Set<Long>> {
        return combine(getLibraryManga.subscribe(), subscribe()) { library, inputs ->
            library
                .filter { resolveShown(it, inputs) == ReadingSection.Hiatus }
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
        val inputs = Inputs(
            trackerStatuses = trackerStatuses(getTracksPerManga.await()),
            categoryStatuses = categoryStatuses(getCategories.await()),
            hiatusRecords = hiatusStore.get(),
            hiddenIds = hiddenManga.ids.first(),
        )
        return library.filter { resolve(it, inputs) == section }
    }

    /**
     * Groups [items] by section as virtual categories, ahead of the manual ones. Every section shows even when empty,
     * since the library addresses its pages by index and a section coming and going would move the reader elsewhere.
     * Only Hidden comes and goes, with incognito mode.
     */
    fun group(
        items: List<LibraryItem>,
        inputs: Inputs,
        categories: List<Category>,
    ): Map<Category, List</* LibraryItem */ Long>> {
        val itemsBySection = items.groupBy({ resolve(it.libraryManga, inputs) }, { it.id })
        val flags = categories.find { it.isSystemCategory }?.flags ?: 0L
        return ReadingSection.entries
            .filter { it != ReadingSection.Hidden || inputs.showHidden }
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
        return if (manga.id in inputs.hiddenIds) ReadingSection.Hidden else resolveShown(manga, inputs)
    }

    /** The section [manga] is in when it isn't hidden. */
    private fun resolveShown(manga: LibraryManga, inputs: Inputs): ReadingSection {
        return ReadingSectionRules.resolve(
            manga = manga,
            statedStatus = statedStatus(manga, inputs.trackerStatuses, inputs.categoryStatuses),
            hiatus = inputs.hiatusRecords[manga.id],
        )
    }

    /** [categories] without the ones named like a reading status, whose entries the sections already show. */
    fun withoutStatusCategories(categories: List<Category>): List<Category> {
        val statusCategoryIds = categoryStatuses(categories).keys
        return categories.filterNot { it.id in statusCategoryIds }
    }

    private fun label(section: ReadingSection): String = when (section) {
        ReadingSection.CaughtUp -> context.getString(R.string.bandit_section_caught_up)
        ReadingSection.Behind -> context.getString(R.string.bandit_section_behind)
        ReadingSection.Hiatus -> context.getString(R.string.bandit_section_hiatus)
        ReadingSection.PlanToRead -> context.stringResource(ReadingStatus.PlanToRead.label)
        ReadingSection.Completed -> context.stringResource(ReadingStatus.Completed.label)
        ReadingSection.OnHold -> context.stringResource(ReadingStatus.OnHold.label)
        ReadingSection.Dropped -> context.stringResource(ReadingStatus.Dropped.label)
        ReadingSection.Hidden -> context.getString(R.string.bandit_section_hidden)
    }

    /** A linked tracker decides, and the reader's own category only speaks for entries on no tracker. */
    private fun statedStatus(
        manga: LibraryManga,
        trackerStatuses: Map<Long, ReadingStatus>,
        categoryStatuses: Map<Long, ReadingStatus>,
    ): ReadingStatus? {
        return trackerStatuses[manga.id] ?: ReadingSectionRules.categoryStatus(manga, categoryStatuses)
    }

    /** The categories named like a reading status, such as the reader's own Reading or On Hold. */
    private fun categoryStatuses(categories: List<Category>): Map<Long, ReadingStatus> {
        val statusesByLabel = ReadingStatus.entries.associateBy { context.stringResource(it.label).lowercase() }
        return categories
            .filterNot { it.isSystemCategory }
            .mapNotNull { category ->
                statusesByLabel[category.name.trim().lowercase()]?.let { category.id to it }
            }
            .toMap()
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
