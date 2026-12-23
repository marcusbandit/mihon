package mihon.bandit.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.PagerState
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.util.fastMap
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.presentation.category.components.CategoryCreateDialog
import eu.kanade.presentation.category.components.CategoryDeleteDialog
import eu.kanade.presentation.category.components.CategoryFloatingActionButton
import eu.kanade.presentation.category.components.CategoryRenameDialog
import eu.kanade.presentation.category.visualName
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.more.settings.Preference
import eu.kanade.presentation.more.settings.widget.ListPreferenceWidget
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.ui.category.CategoryDialog
import eu.kanade.tachiyomi.ui.category.CategoryEvent
import eu.kanade.tachiyomi.ui.category.CategoryScreenState
import eu.kanade.tachiyomi.ui.category.CategoryViewModel
import eu.kanade.tachiyomi.util.system.toast
import kotlinx.coroutines.flow.collectLatest
import mihon.core.navigation.LocalNavigator
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.automirroredrounded.Label
import mihon.icons.materialsymbols.rounded.Delete
import mihon.icons.materialsymbols.rounded.DragHandle
import mihon.icons.materialsymbols.rounded.Edit
import mihon.icons.materialsymbols.rounded.SwapVert
import sh.calvin.reorderable.ReorderableCollectionItemScope
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import tachiyomi.domain.category.model.Category
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.screens.LoadingScreen
import tachiyomi.presentation.core.util.plus
import androidx.compose.ui.res.stringResource as androidStringResource

/** Upstream's category screen with the reading statuses in the same list, so every library tab can be moved. */
@Composable
fun LibraryTabsScreen() {
    val context = LocalContext.current
    val navigator = LocalNavigator.current
    val categoryViewModel = metroViewModel<CategoryViewModel>()
    val tabsViewModel = metroViewModel<LibraryTabsViewModel>()
    val categoryState by categoryViewModel.state.collectAsStateWithLifecycle()
    val tabsState by tabsViewModel.state.collectAsStateWithLifecycle()

    val loadedCategories = categoryState as? CategoryScreenState.Success
    val loadedTabs = tabsState
    if (loadedCategories == null || loadedTabs == null) {
        LoadingScreen()
        return
    }

    LibraryTabsContent(
        state = loadedTabs,
        onClickCreate = { categoryViewModel.showDialog(CategoryDialog.Create) },
        onClickRename = { categoryViewModel.showDialog(CategoryDialog.Rename(it)) },
        onClickDelete = { categoryViewModel.showDialog(CategoryDialog.Delete(it)) },
        onArrange = tabsViewModel::arrange,
        onSelectStart = tabsViewModel::setStart,
        navigateUp = navigator::pop,
    )

    val categoryNames = loadedCategories.categories.fastMap { it.name }
    when (val dialog = loadedCategories.dialog) {
        null -> {}
        CategoryDialog.Create -> {
            CategoryCreateDialog(
                onDismissRequest = categoryViewModel::dismissDialog,
                onCreate = categoryViewModel::createCategory,
                categories = categoryNames,
            )
        }
        is CategoryDialog.Rename -> {
            CategoryRenameDialog(
                onDismissRequest = categoryViewModel::dismissDialog,
                onRename = {
                    tabsViewModel.onRename(dialog.category, it)
                    categoryViewModel.renameCategory(dialog.category, it)
                },
                categories = categoryNames,
                category = dialog.category.name,
            )
        }
        is CategoryDialog.Delete -> {
            CategoryDeleteDialog(
                onDismissRequest = categoryViewModel::dismissDialog,
                onDelete = { categoryViewModel.deleteCategory(dialog.category.id) },
                category = dialog.category.name,
            )
        }
    }

    LaunchedEffect(Unit) {
        categoryViewModel.events.collectLatest { event ->
            if (event is CategoryEvent.LocalizedMessage) {
                context.toast(event.stringRes)
            }
        }
    }
}

@Composable
private fun LibraryTabsContent(
    state: LibraryTabsViewModel.State,
    onClickCreate: () -> Unit,
    onClickRename: (Category) -> Unit,
    onClickDelete: (Category) -> Unit,
    onArrange: (List<LibraryTab>) -> Unit,
    onSelectStart: (String) -> Unit,
    navigateUp: () -> Unit,
) {
    val lazyListState = rememberLazyListState()
    Scaffold(
        topBar = { scrollBehavior ->
            AppBar(
                title = libraryTabsTitle(),
                navigateUp = navigateUp,
                scrollBehavior = scrollBehavior,
            )
        },
        floatingActionButton = {
            CategoryFloatingActionButton(
                lazyListState = lazyListState,
                onCreate = onClickCreate,
            )
        },
    ) { paddingValues ->
        val tabs = remember { state.tabs.toMutableStateList() }
        val reorderableState = rememberReorderableLazyListState(lazyListState, paddingValues) { from, to ->
            val fromIndex = tabs.indexOfFirst { it.key == from.key }
            val toIndex = tabs.indexOfFirst { it.key == to.key }
            // The start tab's row sits above the tabs and isn't one
            if (fromIndex != -1 && toIndex != -1) tabs.add(toIndex, tabs.removeAt(fromIndex))
        }

        LaunchedEffect(state.tabs) {
            if (!reorderableState.isAnyItemDragging) {
                tabs.clear()
                tabs.addAll(state.tabs)
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = lazyListState,
            contentPadding = paddingValues + PaddingValues(bottom = MaterialTheme.padding.small),
            verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
        ) {
            item(key = "start") {
                val entries = startEntries(state.tabs)
                val start = selectedStart(state, entries)
                // Maps in another order are equal, so without the key the list would keep its old order
                key(entries.keys.toList()) {
                    ListPreferenceWidget(
                        value = start,
                        title = androidStringResource(R.string.bandit_start_tab),
                        subtitle = entries[start],
                        icon = null,
                        entries = entries,
                        onValueChange = onSelectStart,
                    )
                }
            }
            items(
                items = tabs,
                key = { it.key },
            ) { tab ->
                ReorderableItem(
                    state = reorderableState,
                    key = tab.key,
                    modifier = Modifier.padding(horizontal = MaterialTheme.padding.medium),
                ) {
                    LibraryTabItem(
                        tab = tab,
                        onDropped = { onArrange(tabs.toList()) },
                        onSwapSections = {
                            onArrange(
                                tabs.map {
                                    if (it.key == tab.key) it.copy(categories = it.categories.reversed()) else it
                                },
                            )
                        },
                        onRename = onClickRename,
                        onDelete = onClickDelete,
                    )
                }
            }
            items(
                items = state.statusCategories,
                key = { "status-category-${it.id}" },
            ) { category ->
                StatusCategoryItem(
                    category = category,
                    onRename = onClickRename,
                    onDelete = onClickDelete,
                    modifier = Modifier.padding(horizontal = MaterialTheme.padding.medium),
                )
            }
        }
    }
}

@Composable
private fun ReorderableCollectionItemScope.LibraryTabItem(
    tab: LibraryTab,
    onDropped: () -> Unit,
    onSwapSections: () -> Unit,
    onRename: (Category) -> Unit,
    onDelete: (Category) -> Unit,
) {
    ElevatedCard {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = MaterialTheme.padding.small)
                .padding(
                    start = MaterialTheme.padding.small,
                    end = MaterialTheme.padding.medium,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = MaterialSymbols.Rounded.DragHandle,
                contentDescription = null,
                modifier = Modifier
                    .draggableHandle(onDragStopped = onDropped)
                    .padding(MaterialTheme.padding.medium),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(text = tab.title, style = MaterialTheme.typography.bodyLarge)
                if (tab.categories.size > 1) {
                    Text(
                        text = tab.categories.joinToString(" · ") { it.name },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (tab.categories.size > 1) {
                IconButton(onClick = onSwapSections) {
                    Icon(
                        imageVector = MaterialSymbols.Rounded.SwapVert,
                        contentDescription = androidStringResource(R.string.bandit_swap_sections),
                    )
                }
            }
            tab.categories.singleOrNull()?.takeIf { it.id > 0L }?.let { category ->
                CategoryButtons(category, onRename, onDelete)
            }
        }
    }
}

/** A category that has no tab to move, as it's named like a status whose sections show its entries. */
@Composable
private fun StatusCategoryItem(
    category: Category,
    onRename: (Category) -> Unit,
    onDelete: (Category) -> Unit,
    modifier: Modifier = Modifier,
) {
    ElevatedCard(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = MaterialTheme.padding.small)
                .padding(
                    start = MaterialTheme.padding.small,
                    end = MaterialTheme.padding.medium,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = MaterialSymbols.AutoMirroredRounded.Label,
                contentDescription = null,
                modifier = Modifier.padding(MaterialTheme.padding.medium),
            )
            Text(
                text = category.name,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyLarge,
            )
            CategoryButtons(category, onRename, onDelete)
        }
    }
}

@Composable
private fun CategoryButtons(
    category: Category,
    onRename: (Category) -> Unit,
    onDelete: (Category) -> Unit,
) {
    IconButton(onClick = { onRename(category) }) {
        Icon(
            imageVector = MaterialSymbols.Rounded.Edit,
            contentDescription = stringResource(MR.strings.action_rename_category),
        )
    }
    IconButton(onClick = { onDelete(category) }) {
        Icon(
            imageVector = MaterialSymbols.Rounded.Delete,
            contentDescription = stringResource(MR.strings.action_delete),
        )
    }
}

private val LibraryTab.title: String
    @Composable
    get() = status?.let { stringResource(it.label) } ?: categories.first().visualName

@Composable
fun libraryTabsTitle(): String = androidStringResource(R.string.bandit_library_tabs)

/** The library setting for the tab it opens on. */
@Composable
fun startTabPreference(): Preference.PreferenceItem.BasicListPreference {
    val viewModel = metroViewModel<LibraryTabsViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val entries = startEntries(state?.tabs.orEmpty())
    return Preference.PreferenceItem.BasicListPreference(
        value = selectedStart(state, entries),
        entries = entries,
        title = androidStringResource(R.string.bandit_start_tab),
        subtitleProvider = { value, labels -> labels[value] },
        onValueChanged = { viewModel.setStart(it) },
    )
}

/** What the library can open on, by key. Hidden is left out, as it isn't there outside incognito mode. */
@Composable
private fun startEntries(tabs: List<LibraryTab>): Map<String, String> {
    return tabs
        .flatMap { tab ->
            tab.categories.map { category ->
                category to if (tab.categories.size > 1) "${tab.title} > ${category.name}" else tab.title
            }
        }
        .filterNot { (category, _) -> category.id == ReadingSection.Hidden.categoryId }
        .associate { (category, label) -> LibraryLayout.pageKey(category) to label }
}

/** The chosen start among [entries], or the first one while none is chosen or the chosen category is gone. */
private fun selectedStart(state: LibraryTabsViewModel.State?, entries: Map<String, String>): String {
    return state?.start?.takeIf { it in entries } ?: entries.keys.firstOrNull().orEmpty()
}

/** Stays on the section or category being viewed when the library's [categories] are rearranged, come or go. */
@Composable
internal fun KeepCurrentPage(categories: List<Category>, pagerState: PagerState) {
    var currentId by rememberSaveable { mutableStateOf<Long?>(null) }
    LaunchedEffect(categories) {
        val page = categories.indexOfFirst { it.id == currentId }
        if (page != -1 && page != pagerState.currentPage) pagerState.scrollToPage(page)
        snapshotFlow { pagerState.currentPage }.collect { currentId = categories.getOrNull(it)?.id }
    }
}
