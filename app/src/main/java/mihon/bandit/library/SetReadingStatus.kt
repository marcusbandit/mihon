package mihon.bandit.library

import android.content.Context
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.domain.track.model.toDbTrack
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
        mangaList.forEach { manga ->
            if (tracksOf(manga.id).isEmpty()) {
                statusPicks.set(manga, StatusPick(status, readCount = readCount(manga.id)))
                link(manga)
            }
            val isTracked = updateTrackers(manga.id, status)
            if (isTracked) statusPicks.set(manga, null) else notFound += manga
        }

        val trackers = loggedInTrackers()
        if (notFound.isEmpty() || trackers.isEmpty()) return
        withContext(Dispatchers.Main) {
            context.toast(
                context.getString(
                    R.string.bandit_status_not_found,
                    trackers.joinToString { it.name },
                    notFound.joinToString { it.title },
                ),
            )
        }
    }

    /** Hands the status picked for [mangaId], if any, to the tracker the reader just linked it to. */
    suspend fun onLinked(mangaId: Long) {
        val manga = getManga.await(mangaId) ?: return
        val pick = statusPicks.getAll()[StatusPicks.key(manga)] ?: return
        if (updateTrackers(mangaId, pick.status)) statusPicks.set(manga, null)
    }

    /** Sets [status] on every tracker of [mangaId], and returns whether there is any. */
    private suspend fun updateTrackers(mangaId: Long, status: ReadingStatus): Boolean {
        val tracks = tracksOf(mangaId)
        tracks.forEach { track ->
            val tracker = trackerManager.get(track.trackerId) ?: return@forEach
            if (TrackerStatusNames.statusFor(tracker.getStatus(track.status)) == status) return@forEach
            val trackerStatus = trackerStatus(tracker, status) ?: return@forEach

            val dbTrack = track.toDbTrack()
            if (status == ReadingStatus.Completed && dbTrack.finished_reading_date == 0L) {
                dbTrack.finished_reading_date = Clock.System.now().toEpochMilliseconds()
            }
            tracker.setRemoteStatus(dbTrack, trackerStatus)
        }
        return tracks.isNotEmpty()
    }

    private suspend fun link(manga: Manga) {
        loggedInTrackers().forEach { tracker ->
            try {
                val match = withContext(Dispatchers.IO) { findMatch(manga.title, tracker.search(manga.title)) }
                if (match != null) tracker.register(match, manga.id)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                logcat(LogPriority.WARN, e) { "Failed to look up a series on ${tracker.name}" }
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
