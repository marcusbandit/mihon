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
    private val hiatusHolds: HiatusHolds,
    private val hiddenManga: HiddenManga,
    private val statusPicks: StatusPicks,
    private val layoutStore: LibraryLayoutStore,
    @AppCoroutineScope private val appScope: CoroutineScope,
) {

    data class Inputs(
        val stated: StatedStatuses = StatedStatuses(),
        val hiatusRecords: Map</* Manga */ Long, HiatusRecord> = emptyMap(),
        val hiddenIds: Set</* Manga */ Long> = emptySet(),
        val showHidden: Boolean = false,
        val layout: LibraryLayout = LibraryLayout(),
    )

    /** Every place a status can come from besides read progress. */
    data class StatedStatuses(
        val trackers: Map</* Manga */ Long, ReadingStatus> = emptyMap(),
        val picks: Map</* StatusPicks.key */ String, StatusPick> = emptyMap(),
        val loggedOutTrackers: Map</* Manga */ Long, ReadingStatus> = emptyMap(),
        val categories: Map</* Category */ Long, ReadingStatus> = emptyMap(),
    )

    /**
     * Stated statuses, hiatus records, hidden series and the reader's layout for [group]. Collecting it also brings
     * the hiatus records up to date in the background, for changes made since the last library update, without holding
     * up the library's first frame.
     */
    fun subscribe(): Flow<Inputs> {
        return combine(
            combine(
                getTracksPerManga.subscribe(),
                hiatusHolds.changes(),
                statusPicks.changes(),
                getCategories.subscribe(),
                ::statedStatuses,
            ),
            hiatusStore.changes(),
            hiddenManga.ids,
            hiddenManga.incognito,
            layoutStore.changes(),
            ::Inputs,
        )
            .onStart { appScope.launch { reconcile() } }
            .distinctUntilChanged()
    }

    /**
     * Records entries whose source went on hiatus, forgets the ones whose source status moved on, and ends the reader's
     * own hiatus marks once a chapter arrives. Then tells the trackers of every series that isn't hidden: it's on hold
     * while in Hiatus, and completed once it's finished and read to the end.
     */
    suspend fun reconcile() {
        val library = getLibraryManga.await()
        val stated = currentInputs().stated
        val statedStatuses = library
            .mapNotNull { manga -> statedStatus(manga, stated)?.let { manga.id to it } }
            .toMap()
        hiatusStore.update { records ->
            ReadingSectionRules.reconcileHiatus(
                library = library,
                statedStatuses = statedStatuses,
                records = records,
                now = Clock.System.now(),
            )
        }

        hiatusHolds.sync(::trackerEntries)
        if (trackPreferences.autoUpdateTrack.get()) {
            // The sync may have taken minutes, so what was loaded before it no longer holds
            val shown = getLibraryManga.await().filterNot { hiddenManga.isHidden(it.manga) }
            completeOnTrackers(shown, getTracksPerManga.await())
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
            setHiatus(getLibraryManga.await().filter { it.id in mangaIds }, onHiatus)
            reconcile()
        }
    }

    /**
     * Takes the entries with [mangaIds] out of Hiatus for a status the reader picked, which goes to their trackers
     * through [HiatusHolds.pick].
     */
    suspend fun endHiatus(mangaIds: Set</* Manga */ Long>) {
        val inputs = currentInputs()
        val onHiatus = getLibraryManga.await()
            .filter { it.id in mangaIds && resolveShown(it, inputs) == ReadingSection.Hiatus }
        setHiatus(onHiatus, onHiatus = false)
    }

    private fun setHiatus(library: List<LibraryManga>, onHiatus: Boolean) {
        hiatusStore.update { records ->
            ReadingSectionRules.markHiatus(library, records, onHiatus, Clock.System.now())
        }
    }

    /** The entries of [library] that the library shows in any of the sections and categories with [categoryIds]. */
    suspend fun filter(library: List<LibraryManga>, categoryIds: Set</* Category */ Long>): List<LibraryManga> {
        val inputs = currentInputs().copy(hiddenIds = hiddenManga.ids.first())
        return library.filter { manga ->
            val section = resolve(manga, inputs)
            val isInCategory = section != ReadingSection.Hidden && manga.categories.any { it in categoryIds }
            section.categoryId in categoryIds || isInCategory
        }
    }

    /**
     * The status [manga] shows under when it isn't hidden, whether or not it's in the library. Null in Hiatus, which
     * holds a series whatever its status, so that any status picked for it takes it out.
     */
    suspend fun statuses(manga: List<LibraryManga>): List<ReadingStatus?> {
        val inputs = currentInputs()
        return manga.map { entry ->
            resolveShown(entry, inputs).takeUnless { it == ReadingSection.Hiatus }?.status
        }
    }

    private suspend fun currentInputs() = Inputs(
        stated = statedStatuses(
            tracksPerManga = getTracksPerManga.await(),
            holds = hiatusHolds.getAll(),
            picks = statusPicks.getAll(),
            categories = getCategories.await(),
        ),
        hiatusRecords = hiatusStore.get(),
    )

    /**
     * Groups [items] by section as virtual categories. Every section shows even when empty, so they don't come and go
     * as the reader moves along. Only Hidden does, with incognito mode.
     */
    fun group(
        items: List<LibraryItem>,
        inputs: Inputs,
        categories: List<Category>,
    ): Map<Category, List</* LibraryItem */ Long>> {
        val itemsBySection = items.groupBy({ resolve(it.libraryManga, inputs) }, { it.id })
        return sectionCategories(categories)
            .associateWith { itemsBySection[ReadingSection.fromCategoryId(it.id)].orEmpty() }
            .filterKeys { it.id != ReadingSection.Hidden.categoryId || inputs.showHidden }
    }

    /** Every section as a virtual category, with the display settings of the default one among [categories]. */
    fun sectionCategories(categories: List<Category>): List<Category> {
        val flags = categories.find { it.isSystemCategory }?.flags ?: 0L
        return ReadingSection.entries.map { section ->
            Category(
                id = section.categoryId,
                name = label(section),
                order = section.ordinal.toLong(),
                flags = flags,
            )
        }
    }

    /** [groups] in the order the reader arranged the library in. */
    fun <T : Any> arrange(groups: Map<Category, T>, layout: LibraryLayout): Map<Category, T> {
        return layout.tabs(groups.keys)
            .flatMap { it.categories }
            .associateWith { groups.getValue(it) }
    }

    private fun resolve(manga: LibraryManga, inputs: Inputs): ReadingSection {
        return if (manga.id in inputs.hiddenIds) ReadingSection.Hidden else resolveShown(manga, inputs)
    }

    /** The section [manga] is in when it isn't hidden. */
    private fun resolveShown(manga: LibraryManga, inputs: Inputs): ReadingSection {
        return ReadingSectionRules.resolve(
            manga = manga,
            statedStatus = statedStatus(manga, inputs.stated),
            hiatus = inputs.hiatusRecords[manga.id],
        )
    }

    /** [categories] without the ones named like a reading status, whose entries the sections already show. */
    fun withoutStatusCategories(categories: List<Category>): List<Category> {
        val statusCategoryIds = statusCategoryIds(categories)
        return categories.filterNot { it.id in statusCategoryIds }
    }

    fun statusCategoryIds(categories: List<Category>): Set</* Category */ Long> = categoryStatuses(categories).keys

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

    private fun statedStatuses(
        tracksPerManga: Map<Long, List<Track>>,
        holds: Map<String, Long>,
        picks: Map<String, StatusPick>,
        categories: List<Category>,
    ) = StatedStatuses(
        trackers = trackerStatuses(tracksPerManga, holds, loggedIn = true),
        picks = picks,
        loggedOutTrackers = trackerStatuses(tracksPerManga, holds, loggedIn = false),
        categories = categoryStatuses(categories),
    )

    /**
     * A linked tracker decides, and the reader's own pick or category only speaks for entries on no tracker. What a
     * tracker the reader has logged out of last said is out of date, so a pick comes before it.
     */
    private fun statedStatus(manga: LibraryManga, stated: StatedStatuses): ReadingStatus? {
        return stated.trackers[manga.id]
            ?: ReadingSectionRules.pickedStatus(manga.readCount, stated.picks[StatusPicks.key(manga.manga)])
            ?: stated.loggedOutTrackers[manga.id]
            ?: ReadingSectionRules.categoryStatus(manga, stated.categories)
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

    /**
     * A hiatus the reader marked goes to the trackers even while they aren't updated automatically. Series no longer in
     * the library count as out of Hiatus, so they don't stay on hold.
     */
    private suspend fun trackerEntries(): HiatusHolds.Entries {
        val inputs = currentInputs()
        val tracksPerManga = getTracksPerManga.await() - hiddenManga.ids.first()
        val onHiatus = getLibraryManga.await().filter { resolveShown(it, inputs) == ReadingSection.Hiatus }
        val autoUpdate = trackPreferences.autoUpdateTrack.get()
        return HiatusHolds.Entries(
            onHiatus = onHiatus
                .filter { autoUpdate || inputs.hiatusRecords[it.id]?.manual == true }
                .flatMap { tracksPerManga[it.id].orEmpty() },
            others = (tracksPerManga - onHiatus.mapTo(HashSet()) { it.id }).values.flatten(),
        )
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
     * Reads each entry's status from its [loggedIn] trackers, or from the others. With more than one, the tracker with
     * the most chapters read is the most likely to be current, so it wins. Enhanced trackers are skipped: they mirror
     * read progress rather than say what the reader intends, and would call every caught up series Completed.
     */
    private fun trackerStatuses(
        tracksPerManga: Map<Long, List<Track>>,
        holds: Map<String, Long>,
        loggedIn: Boolean,
    ): Map<Long, ReadingStatus> {
        val trackers = trackerManager.trackers
            .filter { it.isLoggedIn == loggedIn && it !is EnhancedTracker }
            .associateBy { it.id }
        return tracksPerManga.mapNotNull { (mangaId, tracks) ->
            tracks
                .sortedByDescending { it.lastChapterRead }
                .firstNotNullOfOrNull { track ->
                    trackers[track.trackerId]?.let { HiatusHolds.ownStatus(it, track, holds) }
                }
                ?.let { mangaId to it }
        }
            .toMap()
    }
}
