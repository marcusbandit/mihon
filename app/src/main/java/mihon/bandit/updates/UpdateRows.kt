package mihon.bandit.updates

import androidx.compose.runtime.Immutable
import eu.kanade.tachiyomi.ui.updates.UpdatesItem
import eu.kanade.tachiyomi.util.lang.toLocalDate
import kotlinx.datetime.LocalDate
import mihon.bandit.series.parseChapterName
import kotlin.math.abs

/** A row of the updates list. The ones between two [Day]s show as one card. */
@Immutable
internal sealed interface UpdateRow {
    val key: String

    /** The updates a long press on the row selects. */
    val items: List<UpdatesItem>

    data class Day(val date: LocalDate) : UpdateRow {
        override val key = "day-$date"
        override val items = emptyList<UpdatesItem>()
    }

    /** What's new in one series on one day, in reading order. */
    data class Series(
        override val key: String,
        override val items: List<UpdatesItem>,
        val isExpanded: Boolean,
    ) : UpdateRow

    /** The day's read chapters, folded away. */
    data class ReadFold(
        override val key: String,
        override val items: List<UpdatesItem>,
        val isExpanded: Boolean,
    ) : UpdateRow

    /** One chapter below the row it belongs to. */
    data class Chapter(val item: UpdatesItem, val showSeries: Boolean) : UpdateRow {
        override val key = "chapter-${item.update.chapterId}"
        override val items = listOf(item)
    }
}

/** Groups updates by day and series. With [foldRead], what has been read goes behind one row at the end of its day. */
internal fun List<UpdatesItem>.toUpdateRows(expandedKeys: Set<String>, foldRead: Boolean): List<UpdateRow> {
    return groupBy { it.update.dateFetch.toLocalDate() }.flatMap { (date, items) ->
        val (read, unread) = items.partition { foldRead && it.update.read }
        buildList {
            add(UpdateRow.Day(date))
            unread.groupBy { it.update.mangaId }.forEach { (mangaId, chapters) ->
                val key = "series-$date-$mangaId"
                val inReadingOrder = chapters.inReadingOrder()
                val isExpanded = chapters.size > 1 && key in expandedKeys
                add(UpdateRow.Series(key, inReadingOrder, isExpanded))
                if (isExpanded) inReadingOrder.mapTo(this) { UpdateRow.Chapter(it, showSeries = false) }
            }
            if (read.isNotEmpty()) {
                val key = "read-$date"
                val isExpanded = key in expandedKeys
                add(UpdateRow.ReadFold(key, read, isExpanded))
                if (isExpanded) read.mapTo(this) { UpdateRow.Chapter(it, showSeries = true) }
            }
        }
    }
}

/** By number, or oldest first as far as the list tells when the names don't say. */
private fun List<UpdatesItem>.inReadingOrder(): List<UpdatesItem> {
    val numbers = associateWith { parseChapterName(it.update.chapterName)?.number }
    return if (numbers.values.any { it == null }) asReversed() else sortedBy { numbers.getValue(it) }
}

/**
 * What a long press on the row at [pressed] selects: everything on screen from the nearest selected row to it, or just
 * the row when nothing is selected.
 */
internal fun List<UpdateRow>.itemsToSelect(pressed: Int): List<UpdatesItem> {
    val selectable = indices.filter { it == pressed || !this[it].isHeader() }
    val anchor = selectable
        .filter { index -> this[index].items.any { it.selected } }
        .minByOrNull { abs(it - pressed) }
        ?: pressed
    val range = minOf(anchor, pressed)..maxOf(anchor, pressed)
    return selectable
        .filter { it in range }
        .flatMap { this[it].items }
        .distinctBy { it.update.chapterId }
}

/** Whether the row stands for chapters that have rows of their own, or that are folded away. */
private fun UpdateRow.isHeader() = this is UpdateRow.ReadFold || (this is UpdateRow.Series && isExpanded)
