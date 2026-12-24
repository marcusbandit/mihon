package mihon.bandit.progress

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.util.formatChapterNumber
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.ui.manga.ChapterList
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import mihon.bandit.series.SeriesRows
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Flag
import mihon.icons.materialsymbols.roundedfilled.Flag
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource as mokoStringResource

/** [chapters] with a line where the reader has got to on their tracker, if they have. */
@Composable
internal fun rememberMarkedChapters(chapters: List<ChapterList>, descending: Boolean): List<ChapterList> {
    val progress = LocalTrackerProgress.current ?: return chapters
    return remember(chapters, descending, progress) { progress.mark(chapters, descending) }
}

/** Scrolls [listState], which ends with [rows], to the tracker's line, or null when there is none. */
@Composable
internal fun scrollToTrackerMarkAction(rows: SeriesRows, listState: LazyListState): AppBar.Action? {
    val scope = rememberCoroutineScope()
    if (rows.unfolded.none { it is ChapterList.TrackerMark }) return null
    val isFoldedAway = rows.shown.none { it is ChapterList.TrackerMark }
    return AppBar.Action(
        title = stringResource(R.string.bandit_scroll_to_progress),
        icon = MaterialSymbols.Rounded.Flag,
        onClick = {
            scope.launch {
                val chapters = if (isFoldedAway) rows.unfolded else rows.shown
                if (isFoldedAway) {
                    val unfoldedCount = listState.layoutInfo.totalItemsCount - rows.shown.size + chapters.size
                    rows.onToggleFold()
                    snapshotFlow { listState.layoutInfo.totalItemsCount }.first { it == unfoldedCount }
                }
                val layoutInfo = listState.layoutInfo
                listState.animateScrollToItem(
                    index = layoutInfo.totalItemsCount - chapters.size +
                        chapters.indexOfFirst { it is ChapterList.TrackerMark },
                    // Clear of the top bar, with the next chapters to read in view above it
                    scrollOffset = -layoutInfo.viewportSize.height / 3,
                )
            }
        },
    )
}

@Composable
internal fun TrackerMarkListItem(progress: TrackerProgress) {
    val color = MaterialTheme.colorScheme.primary
    val chapter = mokoStringResource(MR.strings.display_mode_chapter, formatChapterNumber(progress.chapterNumber))
    Row(
        modifier = Modifier.padding(
            horizontal = MaterialTheme.padding.medium,
            vertical = MaterialTheme.padding.small,
        ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
    ) {
        HorizontalDivider(modifier = Modifier.weight(1f), thickness = 2.dp, color = color)
        Icon(
            imageVector = MaterialSymbols.RoundedFilled.Flag,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
            tint = color,
        )
        Text(
            text = "${progress.trackerName} · $chapter",
            color = color,
            style = MaterialTheme.typography.labelMedium,
        )
        HorizontalDivider(modifier = Modifier.weight(1f), thickness = 2.dp, color = color)
    }
}
