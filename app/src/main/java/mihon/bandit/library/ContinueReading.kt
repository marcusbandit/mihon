package mihon.bandit.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.presentation.manga.components.MangaCover
import eu.kanade.tachiyomi.ui.reader.ReaderActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import mihon.bandit.series.CoverTheme
import mihon.bandit.series.chapterNumberLabel
import mihon.bandit.ui.coverOrigin
import mihon.bandit.ui.rememberCoverOpener
import mihon.core.navigation.LocalNavigator
import mihon.core.navigation.MangaRoute
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.roundedfilled.PlayArrow
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.chapter.service.getChapterSort
import tachiyomi.domain.history.interactor.GetHistory
import tachiyomi.domain.manga.interactor.GetMangaWithChapters
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.asMangaCover
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource
import kotlin.time.Duration.Companion.seconds

/** The series last read, and the [chapter] to go on with. */
@Immutable
data class ContinueReading(val manga: Manga, val chapter: Chapter, val readCount: Int, val chapterCount: Int)

/** The chapter to go on with after [lastChapterId]: that one until it's finished, then the first unread one after it. */
internal fun List<Chapter>.nextAfter(lastChapterId: Long): Chapter? {
    return dropWhile { it.id != lastChapterId }.firstOrNull { !it.read }
}

/**
 * The card that goes on with the series last read, or null while it isn't [wanted] or would leave no room for covers.
 */
@Composable
internal fun continueReadingCard(wanted: Boolean, enabled: Boolean): (@Composable () -> Unit)? {
    val viewModel = metroViewModel<ContinueReadingViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val windowSize = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.toSize().toDpSize() }
    val continueReading = state?.takeIf { wanted && windowSize.height >= MinWindowHeight } ?: return null
    val navigator = LocalNavigator.current
    val context = LocalContext.current
    return {
        val mangaId = continueReading.manga.id
        val openCover = rememberCoverOpener(mangaId)
        ContinueReadingCard(
            continueReading = continueReading,
            enabled = enabled,
            onClick = {
                openCover()
                navigator.push(MangaRoute(mangaId))
            },
            onContinueClick = {
                val chapter = continueReading.chapter
                context.startActivity(ReaderActivity.newIntent(context, chapter.mangaId, chapter.id))
            },
            modifier = Modifier
                .padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 8.dp)
                .widthIn(max = if (windowSize.width < WideWindow) Dp.Unspecified else WideWindowCardWidth),
        )
    }
}

private val MinWindowHeight = 480.dp
private val WideWindow = 600.dp

/** Keeps the card beside the navigation rail on one side of an unfolded phone's hinge. */
private val WideWindowCardWidth = 328.dp

@Composable
private fun ContinueReadingCard(
    continueReading: ContinueReading,
    enabled: Boolean,
    onClick: () -> Unit,
    onContinueClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val manga = continueReading.manga
    val chapter = continueReading.chapter
    CoverTheme(manga.id, manga.asMangaCover()) {
        Surface(
            modifier = modifier,
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Row(
                modifier = Modifier
                    .clickable(enabled = enabled, onClick = onClick)
                    .padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MangaCover.Book(
                    modifier = Modifier
                        .size(width = 64.dp, height = 96.dp)
                        .coverOrigin(manga.id),
                    data = manga.asMangaCover(),
                    shape = RoundedCornerShape(16.dp),
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = manga.title,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = listOfNotNull(
                            chapterNumberLabel(chapter.chapterNumber)
                                ?.let { stringResource(MR.strings.display_mode_chapter, it) }
                                ?: chapter.name,
                            chapter.lastPageRead.takeIf { it > 0 }
                                ?.let { stringResource(MR.strings.chapter_progress, it + 1) },
                        ).joinToString(" • "),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    LinearWavyProgressIndicator(
                        progress = { continueReading.readCount.toFloat() / continueReading.chapterCount },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp),
                        // Standing still, since nothing is loading
                        waveSpeed = 0.dp,
                    )
                }
                FilledIconButton(
                    onClick = onContinueClick,
                    enabled = enabled,
                    modifier = Modifier.size(60.dp),
                    shape = RoundedCornerShape(20.dp),
                ) {
                    Icon(
                        imageVector = MaterialSymbols.RoundedFilled.PlayArrow,
                        contentDescription = stringResource(MR.strings.action_resume),
                        modifier = Modifier.size(30.dp),
                    )
                }
            }
        }
    }
}

@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class, binding = binding<ViewModel>())
class ContinueReadingViewModel(
    getHistory: GetHistory,
    getMangaWithChapters: GetMangaWithChapters,
) : ViewModel() {

    val state: StateFlow<ContinueReading?> = getHistory.subscribe(query = "")
        .map { history -> history.firstOrNull()?.let { it.mangaId to it.chapterId } }
        .distinctUntilChanged()
        .flatMapLatest { last ->
            val (mangaId, lastChapterId) = last ?: return@flatMapLatest flowOf(null)
            getMangaWithChapters.subscribe(mangaId, applyScanlatorFilter = true).map { (manga, chapters) ->
                val inReadingOrder = chapters.sortedWith(getChapterSort(manga, sortDescending = false))
                val next = inReadingOrder.nextAfter(lastChapterId) ?: return@map null
                ContinueReading(
                    manga = manga,
                    chapter = next,
                    readCount = chapters.count { it.read },
                    chapterCount = chapters.size,
                )
            }
        }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5.seconds.inWholeMilliseconds), null)
}
