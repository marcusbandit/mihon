package mihon.bandit.library

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import eu.kanade.presentation.components.AppBar
import eu.kanade.tachiyomi.R

/**
 * The library selection's hiatus action: takes the selection out of Hiatus when all of it is there, and otherwise puts
 * it in.
 */
@Composable
internal fun hiatusSelectionAction(
    selection: Set</* Manga */ Long>,
    hiatusIds: Set</* Manga */ Long>,
    onMarkHiatus: (onHiatus: Boolean) -> Unit,
): AppBar.OverflowAction {
    val allInHiatus = selection.all { it in hiatusIds }
    val title = if (allInHiatus) R.string.bandit_action_remove_hiatus else R.string.bandit_action_mark_hiatus
    return AppBar.OverflowAction(
        title = stringResource(title),
        onClick = { onMarkHiatus(!allInHiatus) },
    )
}
