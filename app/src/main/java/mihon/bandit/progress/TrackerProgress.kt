package mihon.bandit.progress

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.tachiyomi.data.track.EnhancedTracker
import eu.kanade.tachiyomi.data.track.TrackerManager
import eu.kanade.tachiyomi.ui.manga.ChapterList
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import tachiyomi.domain.track.interactor.GetTracks

/** How far a series has been read according to [trackerName]: up to and including [chapterNumber]. */
data class TrackerProgress(val trackerName: String, val chapterNumber: Double) {

    /**
     * Puts this in [chapters], between the last chapter it covers and the next one. Several scanlators can have the
     * same chapter, so on the reading side of all of those. [descending] says the newest chapter comes first.
     */
    fun mark(chapters: List<ChapterList>, descending: Boolean): List<ChapterList> {
        val numbers = chapters.map { (it as? ChapterList.Item)?.chapter?.chapterNumber }
        if (numbers.all { it == null }) return chapters

        // Chapters whose number the source doesn't give are negative
        val lastRead = numbers.filterNotNull().filter { it in 0.0..chapterNumber }.maxOrNull()
        val index = when {
            lastRead == null -> if (descending) chapters.size else 0
            descending -> numbers.indexOf(lastRead)
            else -> numbers.lastIndexOf(lastRead) + 1
        }
        val mark = ChapterList.TrackerMark(this)
        return chapters.take(index) + mark + chapters.drop(index)
    }
}

internal val LocalTrackerProgress = compositionLocalOf<TrackerProgress?> { null }

/** Tells the manga screen in [content] how far the series with [mangaId] has been read according to its trackers. */
@Composable
fun ProvideTrackerProgress(mangaId: Long, content: @Composable () -> Unit) {
    val viewModel = metroViewModel<TrackerProgressViewModel>()
    val progress by remember(mangaId) { viewModel.subscribe(mangaId) }
        .collectAsStateWithLifecycle(initialValue = null)
    CompositionLocalProvider(LocalTrackerProgress provides progress, content = content)
}

@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class, binding = binding<ViewModel>())
class TrackerProgressViewModel(
    private val getTracks: GetTracks,
    private val trackerManager: TrackerManager,
) : ViewModel() {

    /**
     * The progress on the tracker that is furthest along, or null when nothing has been read on any. Enhanced trackers
     * are left out, as they only mirror what the app or its server already shows as read.
     */
    fun subscribe(mangaId: Long): Flow<TrackerProgress?> {
        return combine(getTracks.subscribe(mangaId), trackerManager.loggedInTrackersFlow()) { tracks, loggedIn ->
            val trackerNames = loggedIn.filter { it !is EnhancedTracker }.associate { it.id to it.name }
            tracks
                .filter { it.lastChapterRead > 0 && it.trackerId in trackerNames }
                .maxByOrNull { it.lastChapterRead }
                ?.let { TrackerProgress(trackerNames.getValue(it.trackerId), it.lastChapterRead) }
        }
            .distinctUntilChanged()
    }
}
