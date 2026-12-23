package mihon.bandit.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import mihon.bandit.hidden.HiddenManga
import mihon.core.metro.AppCoroutineScope
import tachiyomi.domain.category.interactor.GetCategories
import tachiyomi.domain.category.interactor.ReorderCategory
import tachiyomi.domain.category.model.Category
import kotlin.time.Duration.Companion.seconds

@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class, binding = binding<ViewModel>())
class LibraryTabsViewModel(
    @AppCoroutineScope private val appScope: CoroutineScope,
    private val getCategories: GetCategories,
    hiddenManga: HiddenManga,
    private val layoutStore: LibraryLayoutStore,
    private val readingSections: ReadingSections,
    private val reorderCategory: ReorderCategory,
) : ViewModel() {

    private val reorderMutex = Mutex()

    val state: StateFlow<State?> = combine(
        getCategories.subscribe(),
        layoutStore.changes(),
        hiddenManga.incognito,
    ) { categories, layout, incognito ->
        val (statusCategories, ownCategories) = readingSections.statusCategoryIds(categories)
            .let { ids -> categories.partition { it.id in ids } }
        val allTabs = layout.tabs(readingSections.sectionCategories(categories) + ownCategories)
        State(
            tabs = allTabs.filter { incognito || it.categories.first().id != ReadingSection.Hidden.categoryId },
            allTabs = allTabs,
            statusCategories = statusCategories,
            start = layout.start,
        )
    }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5.seconds.inWholeMilliseconds), null)

    /** Saves the order of [tabs], for the library's tabs and for the lists that only have the reader's categories. */
    fun arrange(tabs: List<LibraryTab>) {
        val allTabs = state.value?.allTabs ?: return
        layoutStore.update { it.arrange(shown = tabs, all = allTabs) }

        appScope.launch {
            reorderMutex.withLock { reorderCategories() }
        }
    }

    /** Puts the reader's categories in the order of the layout as it is now, which an earlier drop may not have seen. */
    private suspend fun reorderCategories() {
        val current = getCategories.await().filterNot { it.isSystemCategory }
        val arranged = layoutStore.get().tabs(current).flatMap { it.categories }
        if (arranged == current) return
        arranged.forEachIndexed { index, category -> val _ = reorderCategory.await(category, index) }
    }

    fun setStart(key: String) {
        layoutStore.update { it.copy(start = key) }
    }

    fun onRename(category: Category, name: String) {
        layoutStore.update { it.rename(category, name) }
    }

    /**
     * @property allTabs [tabs] and, outside incognito mode, Hidden, whose place is kept without showing it.
     * @property statusCategories the reader's categories named like a status, which have no tab of their own.
     */
    data class State(
        val tabs: List<LibraryTab>,
        val allTabs: List<LibraryTab>,
        val statusCategories: List<Category>,
        val start: String,
    )
}
