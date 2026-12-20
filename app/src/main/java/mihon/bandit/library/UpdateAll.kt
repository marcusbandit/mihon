package mihon.bandit.library

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import eu.kanade.tachiyomi.R

/** Title of the library's action that updates every entry, whatever the update restrictions say. */
@Composable
internal fun updateAllTitle(): String = stringResource(R.string.bandit_update_all)
