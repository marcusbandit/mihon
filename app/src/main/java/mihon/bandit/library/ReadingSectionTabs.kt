package mihon.bandit.library

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.pager.PagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.category.visualName
import tachiyomi.domain.category.model.Category
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.TabText
import tachiyomi.presentation.core.i18n.stringResource

/**
 * The library's tabs in two rows: one tab per reading status and manual category, and below it the subsections of
 * the current status, such as Caught up and Behind under Reading. Pages stay one flat list, so swiping walks through
 * every subsection in turn.
 */
@Composable
internal fun ReadingSectionTabs(
    categories: List<Category>,
    pagerState: PagerState,
    getItemCountForCategory: (Category) -> Int?,
    onTabItemClick: (Int) -> Unit,
) {
    val currentPage = pagerState.currentPage.coerceAtMost(categories.lastIndex)
    val groups = remember(categories) { groupPages(categories) }
    val currentGroupIndex = groups.indexOfFirst { currentPage in it.pages }.coerceAtLeast(0)
    val currentGroup = groups.getOrNull(currentGroupIndex)

    Column {
        PrimaryScrollableTabRow(
            selectedTabIndex = currentGroupIndex,
            edgePadding = 0.dp,
        ) {
            groups.forEachIndexed { index, group ->
                val counts = group.pages.map { getItemCountForCategory(categories[it]) }
                Tab(
                    selected = index == currentGroupIndex,
                    onClick = { onTabItemClick(group.pages.first()) },
                    text = {
                        TabText(
                            text = group.status?.let { statusLabel(it) } ?: categories[group.pages.first()].visualName,
                            badgeCount = if (counts.any { it == null }) null else counts.sumOf { it ?: 0 },
                        )
                    },
                    unselectedContentColor = MaterialTheme.colorScheme.onSurface,
                )
            }
        }

        val subsectionPages = currentGroup?.pages.orEmpty()
        AnimatedVisibility(visible = subsectionPages.size > 1) {
            SecondaryTabRow(selectedTabIndex = subsectionPages.indexOf(currentPage).coerceAtLeast(0)) {
                subsectionPages.forEach { page ->
                    val category = categories[page]
                    Tab(
                        selected = page == currentPage,
                        onClick = { onTabItemClick(page) },
                        text = {
                            TabText(
                                text = category.visualName,
                                badgeCount = getItemCountForCategory(category),
                            )
                        },
                        unselectedContentColor = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}

/** Pages that share a top tab: the subsections of one reading status, or a single manual category. */
private data class PageGroup(val status: ReadingStatus?, val pages: List<Int>)

private fun groupPages(categories: List<Category>): List<PageGroup> {
    val groups = mutableListOf<PageGroup>()
    categories.forEachIndexed { page, category ->
        val status = ReadingSection.fromCategoryId(category.id)?.status
        val last = groups.lastOrNull()
        if (status != null && last?.status == status) {
            groups[groups.lastIndex] = last.copy(pages = last.pages + page)
        } else {
            groups += PageGroup(status, listOf(page))
        }
    }
    return groups
}

@Composable
private fun statusLabel(status: ReadingStatus): String = when (status) {
    ReadingStatus.Reading -> stringResource(MR.strings.reading)
    ReadingStatus.PlanToRead -> stringResource(MR.strings.plan_to_read)
    ReadingStatus.Completed -> stringResource(MR.strings.completed)
    ReadingStatus.OnHold -> stringResource(MR.strings.on_hold)
    ReadingStatus.Dropped -> stringResource(MR.strings.dropped)
}
