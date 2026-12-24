package mihon.bandit.library

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.PagerState
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.category.visualName
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Check
import tachiyomi.domain.category.model.Category
import tachiyomi.presentation.core.components.material.SECONDARY_ALPHA
import tachiyomi.presentation.core.i18n.stringResource

/**
 * The library's tabs: a chip per reading status and manual category, and buttons for the subsections of the current
 * status, such as Caught up and Behind under Reading. Pages stay one flat list, so swiping walks through every
 * subsection in turn.
 */
@Composable
internal fun ReadingSectionTabs(
    categories: List<Category>,
    pagerState: PagerState,
    getItemCountForCategory: (Category) -> Int?,
    onTabItemClick: (Int) -> Unit,
) {
    val currentPage = pagerState.targetPage.coerceAtMost(categories.lastIndex)
    val groups = remember(categories) { groupPages(categories) }
    val currentGroupIndex = groups.indexOfFirst { currentPage in it.pages }.coerceAtLeast(0)
    val subsectionPages = groups.getOrNull(currentGroupIndex)?.pages.orEmpty()

    val chips = @Composable { modifier: Modifier ->
        SectionChips(
            categories = categories,
            groups = groups,
            currentGroupIndex = currentGroupIndex,
            getItemCountForCategory = getItemCountForCategory,
            onGroupClick = { onTabItemClick(it.pages.first()) },
            modifier = modifier,
        )
    }
    val subsections = @Composable { modifier: Modifier ->
        SubsectionButtons(
            categories = categories,
            pages = subsectionPages,
            currentPage = currentPage,
            getItemCountForCategory = getItemCountForCategory,
            onPageClick = onTabItemClick,
            modifier = modifier,
        )
    }

    BoxWithConstraints {
        if (maxWidth >= SideBySideWidth) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                chips(Modifier.weight(1f))
                if (subsectionPages.size > 1) {
                    subsections(
                        Modifier
                            .width(SubsectionsWidth)
                            .padding(end = 16.dp),
                    )
                }
            }
        } else {
            Column {
                chips(Modifier)
                AnimatedVisibility(visible = subsectionPages.size > 1) {
                    subsections(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp))
                }
            }
        }
    }
}

private val SideBySideWidth = 640.dp
private val SubsectionsWidth = 320.dp

@Composable
private fun SectionChips(
    categories: List<Category>,
    groups: List<PageGroup>,
    currentGroupIndex: Int,
    getItemCountForCategory: (Category) -> Int?,
    onGroupClick: (PageGroup) -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = currentGroupIndex)
    LaunchedEffect(currentGroupIndex) {
        // Leaves the end of the chip before it in view, so it's clear there is one
        listState.animateScrollToItem(currentGroupIndex, scrollOffset = -listState.layoutInfo.viewportSize.width / 6)
    }
    LazyRow(
        modifier = modifier,
        state = listState,
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        itemsIndexed(groups, key = { _, group -> group.pages.first() }) { index, group ->
            val isSelected = index == currentGroupIndex
            val counts = group.pages.map { getItemCountForCategory(categories[it]) }
            FilterChip(
                selected = isSelected,
                onClick = { onGroupClick(group) },
                label = {
                    CountedLabel(
                        text = group.status?.let { stringResource(it.label) }
                            ?: categories[group.pages.first()].visualName,
                        count = if (counts.any { it == null }) null else counts.sumOf { it ?: 0 },
                    )
                },
                leadingIcon = if (isSelected) {
                    {
                        Icon(
                            imageVector = MaterialSymbols.Rounded.Check,
                            contentDescription = null,
                            modifier = Modifier.size(FilterChipDefaults.IconSize),
                        )
                    }
                } else {
                    null
                },
                shape = MaterialTheme.shapes.medium,
                colors = FilterChipDefaults.filterChipColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    labelColor = MaterialTheme.colorScheme.onSurface,
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
                border = null,
            )
        }
    }
}

@Composable
private fun SubsectionButtons(
    categories: List<Category>,
    pages: List<Int>,
    currentPage: Int,
    getItemCountForCategory: (Category) -> Int?,
    onPageClick: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        pages.forEachIndexed { index, page ->
            ToggleButton(
                checked = page == currentPage,
                onCheckedChange = { onPageClick(page) },
                modifier = Modifier
                    .weight(1f)
                    .semantics { role = Role.Tab },
                shapes = when (index) {
                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                    pages.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                },
            ) {
                CountedLabel(
                    text = categories[page].visualName,
                    count = getItemCountForCategory(categories[page]),
                )
            }
        }
    }
}

@Composable
private fun CountedLabel(text: String, count: Int?) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(text = text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        if (count != null) {
            Text(text = "$count", maxLines = 1, modifier = Modifier.alpha(SECONDARY_ALPHA))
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
