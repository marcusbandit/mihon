package mihon.bandit.library

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.DpOffset
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.presentation.category.visualName
import eu.kanade.presentation.components.DropdownMenu
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import mihon.bandit.ui.LocalAppBarButtonColor
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Refresh
import tachiyomi.domain.category.model.Category
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.IconButtonTokens
import tachiyomi.presentation.core.i18n.stringResource
import kotlin.time.Duration.Companion.seconds

/**
 * Updates the checked ones of [categories], the library's sections and categories. A long press opens the menu that
 * checks them, and so does a tap while none is.
 */
@Composable
internal fun UpdateLibraryButton(categories: List<Category>, onUpdate: (List<Category>) -> Unit) {
    val viewModel = metroViewModel<UpdateLibraryButtonViewModel>()
    val checkedKeys by viewModel.checkedKeys.collectAsStateWithLifecycle()
    val checked = categories.filter { LibraryLayout.pageKey(it) in checkedKeys }
    var menuShown by rememberSaveable { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .size(IconButtonTokens.StateLayerSize)
            .clip(CircleShape)
            .background(LocalAppBarButtonColor.current)
            .combinedClickable(
                enabled = categories.isNotEmpty(),
                role = Role.Button,
                onLongClick = { menuShown = true },
                onClick = { if (checked.isEmpty()) menuShown = true else onUpdate(checked) },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = MaterialSymbols.Rounded.Refresh,
            contentDescription = stringResource(MR.strings.action_update_library),
        )
        DropdownMenu(
            expanded = menuShown,
            onDismissRequest = { menuShown = false },
            offset = DpOffset.Zero,
        ) {
            categories.forEach { category ->
                val isChecked = category in checked
                DropdownMenuItem(
                    text = { Text(text = category.visualName) },
                    onClick = { viewModel.toggle(category) },
                    modifier = Modifier.semantics { toggleableState = ToggleableState(isChecked) },
                    leadingIcon = { Checkbox(checked = isChecked, onCheckedChange = null) },
                )
            }
        }
    }
}

@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class, binding = binding<ViewModel>())
class UpdateLibraryButtonViewModel(private val layoutStore: LibraryLayoutStore) : ViewModel() {

    val checkedKeys: StateFlow<Set<String>> = layoutStore.changes()
        .map { it.update }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5.seconds.inWholeMilliseconds),
            layoutStore.get().update,
        )

    fun toggle(category: Category) {
        layoutStore.update { it.toggleUpdate(category) }
    }
}
