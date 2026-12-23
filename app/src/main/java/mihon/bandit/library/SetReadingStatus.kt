package mihon.bandit.library

import android.content.Context
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.domain.track.model.toDbTrack
import eu.kanade.presentation.util.formattedMessage
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.track.EnhancedTracker
import eu.kanade.tachiyomi.data.track.Tracker
import eu.kanade.tachiyomi.data.track.TrackerManager
import eu.kanade.tachiyomi.data.track.model.TrackSearch
import eu.kanade.tachiyomi.util.system.toast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.chapter.interactor.GetChaptersByMangaId
import tachiyomi.domain.manga.interactor.GetManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.track.interactor.GetTracks
import tachiyomi.domain.track.model.Track
import kotlin.time.Clock

/**
 * Gives series the status the reader picked, on their trackers. A series on no tracker is looked up on the logged in
 * ones and added there when exactly one result has its title, and otherwise the app remembers the pick itself.
 */
@Inject
@SingleIn(AppScope::class)
class SetReadingStatus(
    private val context: Context,
    private val getManga: GetManga,
    private val getTracks: GetTracks,
    private val getChaptersByMangaId: GetChaptersByMangaId,
    private val trackerManager: TrackerManager,
    private val statusPicks: StatusPicks,
    private val readingSections: ReadingSections,
) {

    suspend fun await(mangaList: List<Manga>, status: ReadingStatus) {
        val hiatusIds = readingSections.subscribeHiatusIds().first()
        val onHiatus = mangaList.map { it.id }.filter { it in hiatusIds }
        // A hiatus holds a series in its own section whatever its status
        if (onHiatus.isNotEmpty()) readingSections.markHiatus(onHiatus, onHiatus = false)

        val notFound = mutableListOf<Manga>()
        val lookupErrors = mutableListOf<Exception>()
        mangaList.forEach { manga ->
            if (tracksOf(manga.id).isEmpty()) {
                statusPicks.set(manga, StatusPick(status, readCount = readCount(manga.id)))
                val errors = link(manga)
                lookupErrors += errors
                if (errors.isEmpty() && tracksOf(manga.id).isEmpty()) notFound += manga
            }
            updateTrackers(manga, tracksOf(manga.id), status)
        }

        val trackers = loggedInTrackers()
        if (trackers.isEmpty()) return
        val notFoundMessage = context.getString(
            R.string.bandit_status_not_found,
            trackers.joinToString { it.name },
            notFound.joinToString { it.title },
        )
            .takeIf { notFound.isNotEmpty() }
        val messages = lookupErrors.map { with(context) { it.formattedMessage } }.distinct() +
            listOfNotNull(notFoundMessage)
        if (messages.isEmpty()) return
        withContext(Dispatchers.Main) { context.toast(messages.joinToString("\n")) }
    }

    /** Hands the status picked for [mangaId], if it still holds, to the tracker the reader just linked it to. */
    suspend fun onLinked(mangaId: Long, trackerId: Long) {
        val manga = getManga.await(mangaId) ?: return
        val pick = currentPick(manga) ?: return
        updateTrackers(manga, tracksOf(mangaId).filter { it.trackerId == trackerId }, pick.status)
    }

    /** Carries the status picked for [from], if it still holds, over to [to], whose chapters may count differently. */
    suspend fun onMigrate(from: Manga, to: Manga) {
        val pick = currentPick(from) ?: return
        statusPicks.set(to, pick.copy(readCount = readCount(to.id)))
    }

    private suspend fun currentPick(manga: Manga): StatusPick? {
        return statusPicks.getAll()[StatusPicks.key(manga)]
            ?.takeIf { ReadingSectionRules.pickedStatus(readCount(manga.id), it) != null }
    }

    /** Sets [status] on [tracks] of [manga]. Once a tracker has it, the app no longer needs to remember it. */
    private suspend fun updateTrackers(manga: Manga, tracks: List<Track>, status: ReadingStatus) {
        tracks.forEach { track ->
            val tracker = trackerManager.get(track.trackerId) ?: return@forEach
            if (hasStatus(track, status)) return@forEach
            val trackerStatus = trackerStatus(tracker, status) ?: return@forEach

            val dbTrack = track.toDbTrack()
            if (status == ReadingStatus.Completed && dbTrack.finished_reading_date == 0L) {
                dbTrack.finished_reading_date = Clock.System.now().toEpochMilliseconds()
            }
            tracker.setRemoteStatus(dbTrack, trackerStatus)
        }
        if (tracksOf(manga.id).any { hasStatus(it, status) }) statusPicks.set(manga, null)
    }

    private fun hasStatus(track: Track, status: ReadingStatus): Boolean {
        val trackerStatus = trackerManager.get(track.trackerId)?.getStatus(track.status)
        return TrackerStatusNames.statusFor(trackerStatus) == status
    }

    /** Adds [manga] to the trackers that have it, and returns what kept it from being looked up on the others. */
    private suspend fun link(manga: Manga): List<Exception> {
        return loggedInTrackers().mapNotNull { tracker ->
            try {
                val match = withContext(Dispatchers.IO) { findMatch(manga.title, tracker.search(manga.title)) }
                if (match != null) tracker.register(match, manga.id)
                null
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                logcat(LogPriority.WARN, e) { "Failed to look up a series on ${tracker.name}" }
                e
            }
        }
    }

    private suspend fun tracksOf(mangaId: Long): List<Track> {
        val trackerIds = loggedInTrackers().map { it.id }
        return getTracks.await(mangaId).filter { it.trackerId in trackerIds }
    }

    private suspend fun readCount(mangaId: Long): Long {
        return getChaptersByMangaId.await(mangaId, applyScanlatorFilter = true).count { it.read }.toLong()
    }

    /** Enhanced trackers mirror read progress, so they take no status from the reader. */
    private fun loggedInTrackers(): List<Tracker> = trackerManager.loggedInTrackers().filter { it !is EnhancedTracker }

    companion object {
        /** The only one of [results] with [title], ignoring case and punctuation, or null when there's none or more. */
        fun findMatch(title: String, results: List<TrackSearch>): TrackSearch? {
            val wanted = comparable(title).ifEmpty { return null }
            return results
                .distinctBy { it.remote_id }
                .filter { comparable(it.title) == wanted }
                .singleOrNull()
        }

        private fun comparable(title: String): String = title.lowercase().filter(Char::isLetterOrDigit)

        /** The number [tracker] gives [status]. */
        private fun trackerStatus(tracker: Tracker, status: ReadingStatus): Long? {
            return tracker.getStatusList().firstOrNull {
                TrackerStatusNames.statusFor(tracker.getStatus(it)) == status
            }
        }
    }
}
