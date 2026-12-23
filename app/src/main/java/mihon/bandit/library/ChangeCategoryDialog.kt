package mihon.bandit.library

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.lifecycle.ViewModel
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import dev.zacsweers.metrox.viewmodel.metroViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import mihon.bandit.hidden.HiddenManga
import mihon.core.metro.AppCoroutineScope
import tachiyomi.core.common.preference.CheckboxState
import tachiyomi.domain.category.interactor.GetCategories
import tachiyomi.domain.category.model.Category
import tachiyomi.domain.chapter.interactor.GetChaptersByMangaId
import tachiyomi.domain.library.model.LibraryManga
import tachiyomi.domain.manga.interactor.GetLibraryManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource
import eu.kanade.presentation.category.components.ChangeCategoryDialog as CategoryDialog

/**
 * Upstream's category dialog with the reading statuses above the categories, for [manga] about to join the library or
 * already in it. The categories named like a status are left out, as the statuses stand in for them.
 */
@Composable
fun ChangeCategoryDialog(
    manga: List<Manga>,
    initialSelection: List<CheckboxState<Category>>,
    onDismissRequest: () -> Unit,
    onEditCategories: () -> Unit,
    onConfirm: (include: List<Long>, exclude: List<Long>) -> Unit,
) {
    val viewModel = metroViewModel<StatusChoiceViewModel>()
    val loadedChoice by produceState<StatusChoice?>(null, manga) { value = viewModel.load(manga) }
    val choice = loadedChoice ?: return

    val (statusCategories, ownCategories) = initialSelection.partition { it.value.id in choice.statusCategoryIds }
    if (choice.isNew && choice.manga.isEmpty() && ownCategories.isEmpty()) {
        // Nothing to ask about a series that is about to be hidden
        LaunchedEffect(Unit) {
            onDismissRequest()
            onConfirm(emptyList(), emptyList())
        }
        return
    }

    var status by remember(choice) { mutableStateOf(choice.status) }
    CategoryDialog(
        initialSelection = ownCategories,
        onDismissRequest = onDismissRequest,
        onEditCategories = onEditCategories,
        onConfirm = { include, exclude ->
            val pickedStatus = status?.takeIf { choice.manga.isNotEmpty() && (choice.isNew || it != choice.status) }
            if (pickedStatus == null) {
                val keptCategoryIds = statusCategories
                    .filter { it is CheckboxState.State.Checked }
                    .map { it.value.id }
                onConfirm(include + keptCategoryIds, exclude)
            } else {
                onConfirm(include, exclude + choice.statusCategoryIds)
                viewModel.setStatus(choice.manga, pickedStatus)
            }
        },
        header = if (choice.manga.isEmpty()) {
            null
        } else {
            {
                ReadingStatus.entries.forEach { entry ->
                    StatusRow(
                        label = stringResource(entry.label),
                        selected = entry == status,
                        onClick = { status = entry },
                    )
                }
                if (ownCategories.isNotEmpty()) {
                    HorizontalDivider(modifier = Modifier.padding(vertical = MaterialTheme.padding.small))
                }
            }
        },
    )
}

@Composable
private fun StatusRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(
            selected = selected,
            onClick = null,
            modifier = Modifier.minimumInteractiveComponentSize(),
        )
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = MaterialTheme.padding.medium),
        )
    }
}

/**
 * What the dialog starts from.
 *
 * @property manga the series that can have a status, which leaves out hidden ones, as they are in no section.
 * @property status the status all of [manga] have, or null if they differ or are in Hiatus.
 * @property isNew whether the dialog adds to the library, rather than changing what's in it.
 * @property statusCategoryIds the reader's own categories named like a status.
 */
data class StatusChoice(
    val manga: List<Manga>,
    val status: ReadingStatus?,
    val isNew: Boolean,
    val statusCategoryIds: Set</* Category */ Long>,
)

@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class, binding = binding<ViewModel>())
class StatusChoiceViewModel(
    @AppCoroutineScope private val appScope: CoroutineScope,
    private val getCategories: GetCategories,
    private val getChaptersByMangaId: GetChaptersByMangaId,
    private val getLibraryManga: GetLibraryManga,
    private val hiddenManga: HiddenManga,
    private val readingSections: ReadingSections,
    private val setReadingStatus: SetReadingStatus,
) : ViewModel() {

    suspend fun load(manga: List<Manga>): StatusChoice {
        val incognito = hiddenManga.incognito.first()
        val shown = manga.filterNot { hiddenManga.isHidden(it) || (incognito && !it.favorite) }
        return StatusChoice(
            manga = shown,
            status = readingSections.statuses(asLibraryManga(shown)).distinct().singleOrNull(),
            isNew = manga.none { it.favorite },
            statusCategoryIds = readingSections.statusCategoryIds(getCategories.await()),
        )
    }

    fun setStatus(manga: List<Manga>, status: ReadingStatus) {
        appScope.launch { setReadingStatus.await(manga, status) }
    }

    private suspend fun asLibraryManga(manga: List<Manga>): List<LibraryManga> {
        val library = if (manga.any { it.favorite }) getLibraryManga.await().associateBy { it.id } else emptyMap()
        return manga.map { library[it.id] ?: notInLibrary(it) }
    }

    private suspend fun notInLibrary(manga: Manga): LibraryManga {
        val chapters = getChaptersByMangaId.await(manga.id, applyScanlatorFilter = true)
        return LibraryManga(
            manga = manga,
            categories = getCategories.await(manga.id).map { it.id },
            totalChapters = chapters.size.toLong(),
            readCount = chapters.count { it.read }.toLong(),
            bookmarkCount = 0,
            latestUpload = null,
            chapterFetchedAt = null,
            lastRead = null,
        )
    }
}
