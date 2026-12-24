package mihon.bandit.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import tachiyomi.presentation.core.components.material.LocalFloatingBarInsets

private val BarHeight = 64.dp
private val BarMargin = 12.dp
private val BarInsets = WindowInsets(bottom = BarHeight + BarMargin + BarMargin)

/** Lays [bar] over the bottom of [content], whose scaffolds keep room for it even while it isn't visible. */
@Composable
internal fun FloatingTabBarLayout(
    hasBar: Boolean,
    isBarVisible: Boolean,
    bar: @Composable RowScope.() -> Unit,
    content: @Composable () -> Unit,
) {
    Box {
        CompositionLocalProvider(
            LocalFloatingBarInsets provides if (hasBar) BarInsets else WindowInsets(),
            content = content,
        )
        AnimatedVisibility(
            visible = isBarVisible,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) { it },
            exit = slideOutVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) { it },
        ) {
            Surface(
                modifier = Modifier
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(BarMargin)
                    .height(BarHeight),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                shadowElevation = 6.dp,
            ) {
                Row(
                    modifier = Modifier
                        .padding(horizontal = 6.dp)
                        .selectableGroup(),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    content = bar,
                )
            }
        }
    }
}

@Composable
internal fun RowScope.FloatingTabBarItem(
    selected: Boolean,
    title: String,
    icon: Painter,
    badge: (@Composable () -> Unit)?,
    onClick: () -> Unit,
) {
    val containerColor = if (selected) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerHighest
    }
    Surface(
        // Takes the room the other tabs leave, so a long title is cut off instead of the last tab
        modifier = if (selected) Modifier.weight(1f, fill = false) else Modifier,
        shape = CircleShape,
        color = containerColor,
        contentColor = if (selected) contentColorFor(containerColor) else MaterialTheme.colorScheme.onSurfaceVariant,
    ) {
        Row(
            modifier = Modifier
                .selectable(selected = selected, role = Role.Tab, onClick = onClick)
                .height(52.dp)
                .widthIn(min = 48.dp)
                .padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BadgedBox(badge = { badge?.invoke() }) {
                Icon(painter = icon, contentDescription = title.takeIf { !selected })
            }
            AnimatedVisibility(visible = selected) {
                Text(
                    text = title,
                    modifier = Modifier.padding(start = 8.dp),
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
