package mihon.bandit.library

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import eu.kanade.presentation.components.AppBar
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.ui.library.LibraryViewModel

/**
 * The library selection's hiatus action: takes the selection out of Hiatus when all of it is there, and otherwise puts
 * it in.
 */
@Composable
internal fun hiatusSelectionAction(
    state: LibraryViewModel.State,
    readingSections: ReadingSections,
    onDone: () -> Unit,
): AppBar.OverflowAction {
    val inHiatus = state.getItemsForCategoryId(ReadingSection.Hiatus.categoryId).mapTo(HashSet()) { it.id }
    val selection = state.selection
    val allInHiatus = selection.all { it in inHiatus }
    val title = if (allInHiatus) R.string.bandit_action_remove_hiatus else R.string.bandit_action_mark_hiatus
    return AppBar.OverflowAction(
        title = stringResource(title),
        onClick = {
            readingSections.markHiatus(selection, onHiatus = !allInHiatus)
            onDone()
        },
    )
}
