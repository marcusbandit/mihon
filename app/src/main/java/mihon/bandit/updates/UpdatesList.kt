package mihon.bandit.updates

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.components.relativeDateText
import eu.kanade.presentation.manga.components.ChapterDownloadAction
import eu.kanade.presentation.manga.components.ChapterDownloadIndicator
import eu.kanade.presentation.manga.components.MangaCover
import eu.kanade.presentation.util.formatChapterNumber
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.download.model.Download
import eu.kanade.tachiyomi.ui.updates.UpdatesItem
import mihon.bandit.series.parseChapterName
import mihon.bandit.ui.LocalCoverPlace
import mihon.bandit.ui.SegmentGap
import mihon.bandit.ui.coverOrigin
import mihon.bandit.ui.rememberCoverOpener
import mihon.bandit.ui.segmentShape
import mihon.bandit.ui.unreadState
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.KeyboardArrowDown
import mihon.icons.materialsymbols.roundedfilled.Bookmark
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.SECONDARY_ALPHA
import tachiyomi.presentation.core.i18n.pluralStringResource as mokoPluralStringResource
import tachiyomi.presentation.core.i18n.stringResource as mokoStringResource

@Immutable
internal data class UpdatesListState(val rows: List<UpdateRow>, val onToggle: (UpdateRow) -> Unit)

/** Groups [items] for the list. A filter already picks what shows, so nothing is folded then. */
@Composable
internal fun rememberUpdatesListState(items: List<UpdatesItem>, hasActiveFilters: Boolean): UpdatesListState {
    var expandedKeys by rememberSaveable { mutableStateOf(emptySet<String>()) }
    return remember(items, hasActiveFilters, expandedKeys) {
        UpdatesListState(
            rows = items.toUpdateRows(expandedKeys, foldRead = !hasActiveFilters),
            onToggle = { expandedKeys = if (it.key in expandedKeys) expandedKeys - it.key else expandedKeys + it.key },
        )
    }
}

internal fun LazyListScope.updateRows(
    state: UpdatesListState,
    selectionMode: Boolean,
    onUpdateSelected: (UpdatesItem, Boolean, Boolean) -> Unit,
    onClickCover: (UpdatesItem) -> Unit,
    onClickUpdate: (UpdatesItem) -> Unit,
    onDownloadChapter: (List<UpdatesItem>, ChapterDownloadAction) -> Unit,
) {
    val rows = state.rows
    itemsIndexed(rows, key = { _, row -> row.key }, contentType = { _, row -> row::class }) { index, row ->
        val haptic = LocalHapticFeedback.current
        val modifier = Modifier
            .animateItem()
            .padding(start = 16.dp, end = 16.dp, bottom = SegmentGap)
        val shape = segmentShape(
            isFirst = rows.getOrNull(index - 1).let { it == null || it is UpdateRow.Day },
            isLast = rows.getOrNull(index + 1).let { it == null || it is UpdateRow.Day },
        )
        val onLongClick = {
            if (row.items.all { it.selected }) {
                row.items.forEach { onUpdateSelected(it, false, false) }
            } else {
                rows.itemsToSelect(index).filterNot { it.selected }.forEach { onUpdateSelected(it, true, false) }
            }
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        }
        val onDownload = { action: ChapterDownloadAction -> onDownloadChapter(row.items, action) }
            .takeIf { !selectionMode }
        val onClick = {
            if (selectionMode) {
                val select = row.items.any { !it.selected }
                row.items.filter { it.selected != select }.forEach { onUpdateSelected(it, select, false) }
            } else {
                onClickUpdate(row.items.firstOrNull { !it.update.read } ?: row.items.first())
            }
        }
        when (row) {
            is UpdateRow.Day -> DayHeader(row, Modifier.animateItem())
            is UpdateRow.Series -> CompositionLocalProvider(LocalCoverPlace provides row.key) {
                SeriesUpdateRow(
                    row = row,
                    shape = shape,
                    onClick = onClick,
                    onLongClick = onLongClick,
                    onClickCover = { onClickCover(row.items.first()) }.takeIf { !selectionMode },
                    onDownload = onDownload,
                    onToggle = { state.onToggle(row) },
                    modifier = modifier,
                )
            }
            is UpdateRow.ReadFold -> ReadUpdatesRow(
                row = row,
                shape = shape,
                onClick = { state.onToggle(row) },
                modifier = modifier,
            )
            is UpdateRow.Chapter -> ChapterUpdateRow(
                row = row,
                shape = shape,
                onClick = onClick,
                onLongClick = onLongClick,
                onClickCover = { onClickCover(row.item) }.takeIf { !selectionMode },
                onDownload = onDownload,
                modifier = modifier,
            )
        }
    }
}

@Composable
private fun DayHeader(row: UpdateRow.Day, modifier: Modifier = Modifier) {
    Text(
        text = relativeDateText(row.date),
        modifier = modifier.padding(start = 20.dp, top = 16.dp, end = 20.dp, bottom = 8.dp),
        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        color = MaterialTheme.colorScheme.primary,
    )
}

@Composable
private fun UpdateSurface(
    isSelected: Boolean,
    shape: Shape,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = modifier,
        shape = shape,
        color = if (isSelected) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        },
        content = content,
    )
}

@Composable
private fun SeriesUpdateRow(
    row: UpdateRow.Series,
    shape: Shape,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onClickCover: (() -> Unit)?,
    onDownload: ((ChapterDownloadAction) -> Unit)?,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val first = row.items.first().update
    val openCover = rememberCoverOpener(first.mangaId)
    val isRead = row.items.all { it.update.read }
    UpdateSurface(isSelected = row.items.all { it.selected }, shape = shape, modifier = modifier) {
        Row(
            modifier = Modifier
                .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                .unreadState(isRead)
                .padding(start = 10.dp, top = 10.dp, end = 8.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MangaCover.Book(
                modifier = Modifier
                    .size(width = 60.dp, height = 90.dp)
                    .coverOrigin(first.mangaId)
                    .alpha(if (isRead) SECONDARY_ALPHA else 1f),
                data = first.coverData,
                shape = RoundedCornerShape(14.dp),
                onClick = onClickCover?.let {
                    {
                        openCover()
                        it()
                    }
                },
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 14.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = first.mangaTitle,
                    color = updateTextColor(isDimmed = isRead),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                UpdateDetails(row.items)
            }
            RowDownloadIndicator(row.items, onDownload)
            if (row.items.size > 1) ToggleButton(isExpanded = row.isExpanded, onClick = onToggle)
        }
    }
}

@Composable
private fun UpdateDetails(items: List<UpdatesItem>) {
    val single = items.singleOrNull()?.update
    val title = single?.let { parseChapterName(it.chapterName)?.title }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        if (items.any { it.update.bookmark }) BookmarkIcon()
        Text(
            text = chaptersLabel(items.map { it.update.chapterName }),
            color = updateTextColor(isDimmed = items.all { it.update.read }),
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
    val details = listOfNotNull(title, single?.let { pageLabel(it.read, it.lastPageRead) })
    if (details.isNotEmpty()) {
        Text(
            text = details.joinToString(" • "),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun pageLabel(isRead: Boolean, lastPageRead: Int): String? {
    if (isRead || lastPageRead <= 0) return null
    return mokoStringResource(MR.strings.chapter_progress, lastPageRead + 1)
}

/** Such as "Chapter 5", "Chapters 5 and 6" or "Chapters 5 to 9", or how many there are when they aren't in a row. */
@Composable
private fun chaptersLabel(names: List<String>): String {
    val numbers = names.map { parseChapterName(it)?.number }.distinct()
    val known = numbers.filterNotNull()
    val isInARow = known.size == numbers.size && known.zipWithNext().all { (before, after) -> after - before <= 1 }
    return when {
        names.size == 1 && known.isEmpty() -> names.single()
        known.size == 1 && numbers.size == 1 -> {
            mokoStringResource(MR.strings.display_mode_chapter, formatChapterNumber(known.single()))
        }
        known.size == 2 && numbers.size == 2 -> {
            val (first, second) = known.map(::formatChapterNumber)
            stringResource(R.string.bandit_chapters_two, first, second)
        }
        isInARow -> {
            val first = formatChapterNumber(known.first())
            stringResource(R.string.bandit_chapters_range, first, formatChapterNumber(known.last()))
        }
        else -> mokoPluralStringResource(MR.plurals.manga_num_chapters, count = names.size, names.size)
    }
}

@Composable
private fun ReadUpdatesRow(
    row: UpdateRow.ReadFold,
    shape: Shape,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val covers = remember(row.items) { row.items.map { it.update.coverData }.distinctBy { it.mangaId }.take(3) }
    val isSelected = row.items.any { it.selected }
    UpdateSurface(isSelected = isSelected, shape = shape, modifier = modifier) {
        Row(
            modifier = Modifier
                .clickable(onClick = onClick)
                .padding(start = 10.dp, top = 8.dp, end = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy((-14).dp)) {
                covers.forEach { cover ->
                    MangaCover.Book(
                        modifier = Modifier
                            .size(width = 34.dp, height = 48.dp)
                            .border(2.dp, MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(10.dp)),
                        data = cover,
                        shape = RoundedCornerShape(10.dp),
                    )
                }
            }
            Text(
                text = pluralStringResource(R.plurals.bandit_read_count, row.items.size, row.items.size),
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 14.dp),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            ToggleButton(isExpanded = row.isExpanded, onClick = onClick)
        }
    }
}

@Composable
private fun ChapterUpdateRow(
    row: UpdateRow.Chapter,
    shape: Shape,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onClickCover: (() -> Unit)?,
    onDownload: ((ChapterDownloadAction) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val update = row.item.update
    UpdateSurface(isSelected = row.item.selected, shape = shape, modifier = modifier) {
        Row(
            modifier = Modifier
                .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                .unreadState(update.read)
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .padding(start = 10.dp, top = 6.dp, end = 8.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (row.showSeries) {
                MangaCover.Book(
                    modifier = Modifier
                        .size(width = 34.dp, height = 48.dp)
                        .alpha(SECONDARY_ALPHA),
                    data = update.coverData,
                    shape = RoundedCornerShape(10.dp),
                    onClick = onClickCover,
                )
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = if (row.showSeries) 14.dp else 10.dp),
            ) {
                if (row.showSeries) {
                    Text(
                        text = update.mangaTitle,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (update.bookmark) BookmarkIcon()
                    Text(
                        text = listOfNotNull(update.chapterName, pageLabel(update.read, update.lastPageRead))
                            .joinToString(" • "),
                        style = MaterialTheme.typography.bodyMedium,
                        color = updateTextColor(isDimmed = update.read),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            RowDownloadIndicator(row.items, onDownload)
        }
    }
}

@Composable
private fun updateTextColor(isDimmed: Boolean): Color {
    return if (isDimmed) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
}

@Composable
private fun BookmarkIcon() {
    Icon(
        imageVector = MaterialSymbols.RoundedFilled.Bookmark,
        contentDescription = mokoStringResource(MR.strings.action_filter_bookmarked),
        modifier = Modifier.size(16.dp),
        tint = MaterialTheme.colorScheme.primary,
    )
}

@Composable
private fun ToggleButton(isExpanded: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(
            imageVector = MaterialSymbols.Rounded.KeyboardArrowDown,
            contentDescription = mokoStringResource(
                if (isExpanded) MR.strings.manga_info_collapse else MR.strings.manga_info_expand,
            ),
            modifier = Modifier.rotate(if (isExpanded) 180f else 0f),
        )
    }
}

/** One indicator for all of [items], which is only done once every one of them is. */
@Composable
private fun RowDownloadIndicator(items: List<UpdatesItem>, onDownload: ((ChapterDownloadAction) -> Unit)?) {
    ChapterDownloadIndicator(
        enabled = onDownload != null,
        downloadStateProvider = { combinedDownloadState(items.map { it.downloadStateProvider() }) },
        downloadProgressProvider = {
            items.sumOf {
                if (it.downloadStateProvider() == Download.State.DOWNLOADED) 100 else it.downloadProgressProvider()
            } / items.size
        },
        onClick = { onDownload?.invoke(it) },
    )
}

internal fun combinedDownloadState(states: List<Download.State>): Download.State {
    return when {
        states.all { it == Download.State.DOWNLOADED } -> Download.State.DOWNLOADED
        Download.State.DOWNLOADING in states -> Download.State.DOWNLOADING
        Download.State.QUEUE in states -> Download.State.QUEUE
        Download.State.ERROR in states -> Download.State.ERROR
        else -> Download.State.NOT_DOWNLOADED
    }
}
