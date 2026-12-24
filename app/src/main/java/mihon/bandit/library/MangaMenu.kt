package mihon.bandit.library

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.presentation.components.AppBar
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import mihon.bandit.downloads.DeleteDownloads
import mihon.bandit.hidden.hideSelectionAction
import mihon.bandit.progress.ProvideTrackerProgress
import mihon.bandit.series.SeriesTheme
import tachiyomi.domain.manga.interactor.GetLibraryManga
import tachiyomi.domain.manga.interactor.GetManga
import tachiyomi.domain.manga.model.MangaCover
import tachiyomi.domain.manga.model.asMangaCover
import kotlin.time.Duration.Companion.seconds

/** Entries the fork adds to the end of the manga screen's overflow menu. */
val LocalMangaMenuActions = compositionLocalOf { emptyList<AppBar.AppBarAction>() }

/** Whether the manga on the manga screen is in Hiatus, which its status line then shows over the source's status. */
val LocalMangaOnHiatus = compositionLocalOf { false }

/**
 * Gives the manga screen in [content] the fork's entries in its overflow and download menus, and tells it whether the
 * manga is in Hiatus and how far its tracker is. Its colours come from the cover. The overflow entries only show while
 * the manga is in the library.
 */
@Composable
fun MangaMenu(mangaId: Long, content: @Composable () -> Unit) {
    val viewModel = metroViewModel<MangaMenuViewModel>()
    val libraryIds by viewModel.libraryIds.collectAsStateWithLifecycle()
    val hiatusIds by viewModel.hiatusIds.collectAsStateWithLifecycle()
    val cover by remember(mangaId) { viewModel.cover(mangaId) }.collectAsStateWithLifecycle(initialValue = null)
    val hideAction = hideSelectionAction(setOf(mangaId))
    val hiatusAction = hiatusSelectionAction(setOf(mangaId), hiatusIds) { onHiatus ->
        viewModel.markHiatus(mangaId, onHiatus)
    }
    val actions = if (mangaId in libraryIds) listOfNotNull(hiatusAction, hideAction) else emptyList()
    CompositionLocalProvider(
        LocalMangaMenuActions provides actions,
        LocalMangaOnHiatus provides (mangaId in hiatusIds),
    ) {
        DeleteDownloads(mangaId) {
            ProvideTrackerProgress(mangaId) {
                SeriesTheme(mangaId, cover, content)
            }
        }
    }
}

@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class, binding = binding<ViewModel>())
class MangaMenuViewModel(
    getLibraryManga: GetLibraryManga,
    private val getManga: GetManga,
    private val readingSections: ReadingSections,
) : ViewModel() {

    val libraryIds: StateFlow<Set</* Manga */ Long>> = getLibraryManga.subscribe()
        .map { library -> library.mapTo(HashSet()) { it.id } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5.seconds.inWholeMilliseconds), emptySet())

    val hiatusIds: StateFlow<Set</* Manga */ Long>> = readingSections.subscribeHiatusIds()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5.seconds.inWholeMilliseconds), emptySet())

    fun cover(mangaId: Long): Flow<MangaCover> {
        return getManga.subscribe(mangaId).map { it.asMangaCover() }.distinctUntilChanged()
    }

    fun markHiatus(mangaId: Long, onHiatus: Boolean) {
        readingSections.markHiatus(listOf(mangaId), onHiatus)
    }
}
