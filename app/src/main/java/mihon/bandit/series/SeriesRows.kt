package mihon.bandit.series

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Shape
import eu.kanade.tachiyomi.ui.manga.ChapterList
import eu.kanade.tachiyomi.ui.manga.MangaViewModel
import eu.kanade.tachiyomi.util.chapter.getNextUnread
import mihon.bandit.ui.SegmentGroupCorner
import mihon.bandit.ui.segmentShape

internal val NextChapterShape = RoundedCornerShape(SegmentGroupCorner)

internal val MangaViewModel.State.Success.nextChapterId: Long?
    get() = chapters.getNextUnread(manga, downloadedOnly)?.id

/** Whether every chapter has been read, not just the ones a filter lets through. */
internal val MangaViewModel.State.Success.isCaughtUp: Boolean
    get() = chapters.isNotEmpty() && chapters.all { it.chapter.read }

/** The chapter list as [shown], and as it is with the read chapters [unfolded]. */
@Immutable
internal data class SeriesRows(
    val shown: List<ChapterList>,
    val unfolded: List<ChapterList>,
    val onToggleFold: () -> Unit,
) {
    fun shapeAt(index: Int): Shape {
        return segmentShape(
            isFirst = !shown.getOrNull(index - 1).isRow(),
            isLast = !shown.getOrNull(index + 1).isRow(),
        )
    }

    private fun ChapterList?.isRow() = this is ChapterList.Item || this is ChapterList.ReadFold
}

/** [chapters] with the read ones folded, unless a filter already picks what shows. */
@Composable
internal fun rememberSeriesRows(
    chapters: List<ChapterList>,
    descending: Boolean,
    filterActive: Boolean,
): SeriesRows {
    var expanded by rememberSaveable { mutableStateOf(false) }
    return remember(chapters, descending, filterActive, expanded) {
        SeriesRows(
            shown = if (filterActive) chapters else chapters.foldRead(descending, expanded),
            unfolded = if (filterActive) chapters else chapters.foldRead(descending, expanded = true),
            onToggleFold = { expanded = !expanded },
        )
    }
}
