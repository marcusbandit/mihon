package mihon.bandit.series

import eu.kanade.tachiyomi.ui.manga.ChapterList

private const val MIN_SHOWN = 3
private const val MIN_FOLDED = 5

/**
 * Puts the read chapters at the old end of the list behind one [ChapterList.ReadFold], which stands just before them.
 * They stay in the list while [expanded]. A few read chapters always show, and short runs aren't worth folding.
 */
internal fun List<ChapterList>.foldRead(descending: Boolean, expanded: Boolean): List<ChapterList> {
    val oldestFirst = if (descending) asReversed() else this
    val readRun = oldestFirst.takeWhile { it !is ChapterList.Item || it.chapter.read }
    val readCount = readRun.count { it is ChapterList.Item }
    val otherCount = count { it is ChapterList.Item } - readCount
    val foldedCount = readCount - (MIN_SHOWN - otherCount).coerceAtLeast(0)
    if (foldedCount < MIN_FOLDED) return this

    var itemsLeft = foldedCount
    val foldedSize = readRun.takeWhile { it !is ChapterList.Item || itemsLeft-- > 0 }
        // A line between the last folded chapter and the first shown one stays with the shown ones
        .dropLastWhile { it !is ChapterList.Item }
        .size
    val fold = ChapterList.ReadFold(
        count = foldedCount,
        expanded = expanded,
        isAnySelected = oldestFirst.subList(0, foldedSize).any { it is ChapterList.Item && it.selected },
    )
    return if (descending) {
        val firstFolded = size - foldedSize
        subList(0, firstFolded) + fold + if (expanded) subList(firstFolded, size) else emptyList()
    } else {
        listOf(fold) + if (expanded) this else subList(foldedSize, size)
    }
}
