package mihon.bandit.series

import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.SuggestionChipDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import eu.kanade.presentation.manga.components.ChapterDownloadAction
import eu.kanade.presentation.manga.components.ChapterDownloadIndicator
import eu.kanade.presentation.manga.components.ChapterHeader
import eu.kanade.presentation.manga.components.getSwipeAction
import eu.kanade.presentation.manga.components.swipeActionThreshold
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.download.model.Download
import eu.kanade.tachiyomi.ui.manga.ChapterList
import me.saket.swipe.SwipeableActionsBox
import mihon.bandit.ui.SegmentGap
import mihon.bandit.ui.unreadState
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.HourglassEmpty
import mihon.icons.materialsymbols.rounded.KeyboardArrowDown
import mihon.icons.materialsymbols.roundedfilled.Bookmark
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.library.service.LibraryPreferences
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.DISABLED_ALPHA
import kotlin.time.Instant
import tachiyomi.presentation.core.i18n.stringResource as mokoStringResource

/** The space beside and between the rows, which stand as groups on the page instead of filling its width. */
internal val SeriesRowPadding = Modifier.padding(start = 16.dp, end = 16.dp, bottom = SegmentGap)

@Composable
internal fun SeriesChapterHeader(
    enabled: Boolean,
    chapterCount: Int,
    missingChapterCount: Int,
    nextUpdate: Instant?,
    isUserInterval: Boolean,
    onEditIntervalClicked: (() -> Unit)?,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier.padding(top = 8.dp, end = 16.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ChapterHeader(
            enabled = enabled,
            chapterCount = chapterCount,
            missingChapterCount = missingChapterCount,
            onClick = onClick,
            modifier = Modifier.weight(1f),
        )
        if (onEditIntervalClicked != null) {
            SuggestionChip(
                onClick = onEditIntervalClicked,
                label = { Text(text = nextUpdateLabel(nextUpdate) ?: mokoStringResource(MR.strings.not_applicable)) },
                icon = {
                    Icon(
                        imageVector = MaterialSymbols.Rounded.HourglassEmpty,
                        contentDescription = null,
                        modifier = Modifier.size(SuggestionChipDefaults.IconSize),
                    )
                },
                shape = MaterialTheme.shapes.medium,
                colors = SuggestionChipDefaults.suggestionChipColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    iconContentColor = if (isUserInterval) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                ),
                border = null,
            )
        }
    }
}

/** A chapter with its number standing on its own. [isNext] is the one the page continues at. */
@Composable
internal fun SeriesChapterRow(
    chapter: Chapter,
    showName: Boolean,
    date: String,
    readProgress: String?,
    thumbnail: Any?,
    thumbnailRatio: Float,
    isNext: Boolean,
    selected: Boolean,
    shape: Shape,
    showDownload: Boolean,
    downloadEnabled: Boolean,
    downloadStateProvider: () -> Download.State,
    downloadProgressProvider: () -> Int,
    chapterSwipeStartAction: LibraryPreferences.ChapterSwipeAction,
    chapterSwipeEndAction: LibraryPreferences.ChapterSwipeAction,
    onLongClick: () -> Unit,
    onClick: () -> Unit,
    onDownloadClick: ((ChapterDownloadAction) -> Unit)?,
    onChapterSwipe: (LibraryPreferences.ChapterSwipeAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val containerColor = rowColor(isNext = isNext, selected = selected)
    val swipeActions = listOf(chapterSwipeStartAction, chapterSwipeEndAction).map { action ->
        getSwipeAction(
            action = action,
            read = chapter.read,
            bookmark = chapter.bookmark,
            downloadState = downloadStateProvider(),
            background = MaterialTheme.colorScheme.secondaryContainer,
            onSwipe = { onChapterSwipe(action) },
        )
    }

    SwipeableActionsBox(
        modifier = modifier.clip(shape),
        startActions = listOfNotNull(swipeActions.first()),
        endActions = listOfNotNull(swipeActions.last()),
        swipeThreshold = swipeActionThreshold,
        backgroundUntilSwipeThreshold = MaterialTheme.colorScheme.surfaceContainerLowest,
    ) {
        Surface(color = containerColor, contentColor = contentColorFor(containerColor)) {
            Row(
                modifier = Modifier
                    .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                    .unreadState(chapter.read)
                    .heightIn(min = 64.dp)
                    .padding(start = 16.dp, top = 8.dp, end = 8.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val textAlpha = if (chapter.read) DISABLED_ALPHA else 1f
                val number = chapterNumberLabel(chapter.chapterNumber)
                if (number != null) {
                    Text(
                        text = number,
                        modifier = Modifier.widthIn(min = 36.dp),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = (if (isNext) LocalContentColor.current else MaterialTheme.colorScheme.primary)
                            .copy(alpha = textAlpha),
                        maxLines = 1,
                    )
                }
                if (thumbnail != null) {
                    AsyncImage(
                        model = thumbnail,
                        placeholder = ColorPainter(Color(0x1F888888)),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .height(60.dp)
                            .aspectRatio(thumbnailRatio)
                            .clip(MaterialTheme.shapes.medium),
                    )
                }
                ChapterText(
                    chapter = chapter,
                    showName = showName,
                    date = date,
                    readProgress = readProgress,
                    alpha = textAlpha,
                    modifier = Modifier.weight(1f),
                )
                if (showDownload) {
                    ChapterDownloadIndicator(
                        enabled = downloadEnabled,
                        downloadStateProvider = downloadStateProvider,
                        downloadProgressProvider = downloadProgressProvider,
                        onClick = { onDownloadClick?.invoke(it) },
                    )
                }
            }
        }
    }
}

@Composable
private fun ChapterText(
    chapter: Chapter,
    showName: Boolean,
    date: String,
    readProgress: String?,
    alpha: Float,
    modifier: Modifier = Modifier,
) {
    val name = splitChapterName(chapter.name, chapter.chapterNumber)
    // Nothing else tells chapters without a number apart
    val title = name.title.takeIf { showName || !chapter.isRecognizedNumber }
    val details = listOfNotNull(
        name.volume.takeIf { showName },
        date.takeIf { title != null },
        readProgress,
        chapter.scanlator?.takeIf { it.isNotBlank() },
    )
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (chapter.bookmark) {
                Icon(
                    imageVector = MaterialSymbols.RoundedFilled.Bookmark,
                    contentDescription = mokoStringResource(MR.strings.action_filter_bookmarked),
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
            Text(
                text = title ?: date,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                color = LocalContentColor.current.copy(alpha = alpha),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (details.isNotEmpty()) {
            Text(
                text = details.joinToString(" • "),
                style = MaterialTheme.typography.bodyMedium,
                color = LocalContentColor.current.copy(alpha = if (chapter.read) DISABLED_ALPHA else 0.78f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun ReadFoldRow(fold: ChapterList.ReadFold, shape: Shape, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = shape,
        color = rowColor(isNext = false, selected = fold.isAnySelected),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .heightIn(min = 56.dp)
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ProvideTextStyle(MaterialTheme.typography.bodyLarge) {
                Text(text = pluralStringResource(R.plurals.bandit_read_count, fold.count, fold.count))
            }
            Icon(
                imageVector = MaterialSymbols.Rounded.KeyboardArrowDown,
                contentDescription = mokoStringResource(
                    if (fold.expanded) MR.strings.manga_info_collapse else MR.strings.manga_info_expand,
                ),
                modifier = Modifier
                    .padding(end = 4.dp)
                    .rotate(if (fold.expanded) 180f else 0f),
            )
        }
    }
}

@Composable
private fun rowColor(isNext: Boolean, selected: Boolean): Color {
    return when {
        selected -> MaterialTheme.colorScheme.secondaryContainer
        isNext -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.surfaceContainer
    }
}
