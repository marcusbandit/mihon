package mihon.bandit.ui

import androidx.compose.material3.IconButtonColors
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** The colour behind each icon button in an app bar. */
val LocalAppBarButtonColor = compositionLocalOf { Color.Transparent }

/** The style of an app bar's title, or null for the app bar's own. */
val LocalAppBarTitleStyle = compositionLocalOf<TextStyle?> { null }

@Composable
internal fun appBarButtonColors(): IconButtonColors {
    return IconButtonDefaults.iconButtonColors(containerColor = LocalAppBarButtonColor.current)
}

/** Gives the app bars of the app's main tabs a large title and buttons that stand on their own. */
@Composable
internal fun MainTabStyle(content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalAppBarButtonColor provides MaterialTheme.colorScheme.surfaceContainerHigh,
        LocalAppBarTitleStyle provides MaterialTheme.typography.headlineLarge.copy(
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.5).sp,
        ),
        content = content,
    )
}
