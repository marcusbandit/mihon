package mihon.bandit.hidden

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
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
import eu.kanade.presentation.more.settings.widget.SwitchPreferenceWidget
import eu.kanade.tachiyomi.R
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.roundedfilled.VisibilityOff
import tachiyomi.presentation.core.components.material.padding
import kotlin.time.Duration.Companion.seconds

/**
 * Hides an extension and its sources outside incognito mode. The switch itself only shows in incognito mode, so nothing
 * gives away that extensions can be hidden.
 */
@Composable
internal fun HideExtensionSwitch(pkgName: String) {
    val viewModel = metroViewModel<HideExtensionViewModel>()
    val hiddenPackages = viewModel.hiddenPackages.collectAsStateWithLifecycle().value ?: return
    SwitchPreferenceWidget(
        modifier = Modifier.padding(horizontal = MaterialTheme.padding.small),
        title = stringResource(R.string.bandit_hide_extension),
        icon = MaterialSymbols.RoundedFilled.VisibilityOff,
        checked = pkgName in hiddenPackages,
        onCheckedChanged = { viewModel.setHidden(pkgName, it) },
    )
}

@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class, binding = binding<ViewModel>())
class HideExtensionViewModel(
    private val hiddenExtensions: HiddenExtensions,
) : ViewModel() {

    /** The hidden extensions, or null outside incognito mode. */
    val hiddenPackages: StateFlow<Set<String>?> =
        combine(hiddenExtensions.packages, hiddenExtensions.incognito) { packages, incognito ->
            packages.takeIf { incognito }
        }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5.seconds.inWholeMilliseconds), null)

    fun setHidden(pkgName: String, hidden: Boolean) {
        hiddenExtensions.setHidden(pkgName, hidden)
    }
}
