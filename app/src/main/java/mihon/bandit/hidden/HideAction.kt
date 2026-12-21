package mihon.bandit.hidden

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.presentation.components.AppBar
import eu.kanade.tachiyomi.R
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.seconds

/**
 * The menu entry that hides [selection], or shows it again when all of it is hidden. There is none outside incognito
 * mode, so nothing gives away that series can be hidden.
 */
@Composable
internal fun hideSelectionAction(
    selection: Set</* Manga */ Long>,
    onDone: () -> Unit = {},
): AppBar.OverflowAction? {
    val viewModel = metroViewModel<HideViewModel>()
    val hiddenIds = viewModel.hiddenIds.collectAsStateWithLifecycle().value ?: return null
    val allHidden = selection.all { it in hiddenIds }
    return AppBar.OverflowAction(
        title = stringResource(if (allHidden) R.string.bandit_action_unhide else R.string.bandit_action_hide),
        onClick = {
            viewModel.setHidden(selection, !allHidden)
            onDone()
        },
    )
}

@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class, binding = binding<ViewModel>())
class HideViewModel(
    private val hiddenManga: HiddenManga,
) : ViewModel() {

    /** The hidden series, or null outside incognito mode. */
    val hiddenIds: StateFlow<Set</* Manga */ Long>?> =
        combine(hiddenManga.ids, hiddenManga.incognito) { ids, incognito -> ids.takeIf { incognito } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5.seconds.inWholeMilliseconds), null)

    fun setHidden(mangaIds: Set</* Manga */ Long>, hidden: Boolean) {
        viewModelScope.launch { hiddenManga.setHidden(mangaIds, hidden) }
    }
}
