package mihon.bandit.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

/** Tells screen readers what only the text's brightness shows. */
@Composable
internal fun Modifier.unreadState(isRead: Boolean): Modifier {
    if (isRead) return this
    val unread = stringResource(MR.strings.unread)
    return semantics { stateDescription = unread }
}
