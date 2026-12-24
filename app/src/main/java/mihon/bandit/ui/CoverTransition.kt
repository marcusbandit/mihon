package mihon.bandit.ui

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.scene.Scene
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import mihon.core.navigation.MangaRoute

private const val OPEN_FADE_MILLIS = 120
private const val CLOSE_FADE_MILLIS = 250

private const val MANGA_ID_KEY = "coverPageMangaId"

/** Metadata for the page of [mangaId], for [CoverTransitions] to tell its scene by. */
internal fun coverPage(mangaId: Long): Map<String, Any> = mapOf(MANGA_ID_KEY to mangaId)

/**
 * Which cover the series page on screen grew out of. Only the one that was tapped takes part, since a series can have
 * its cover in several places at once.
 */
@Stable
internal class CoverTransitions(private val sharedScope: SharedTransitionScope) {
    private var origin by mutableStateOf<Origin?>(null)

    /** The entry of the page that grew out of [origin], for [onPop] to know it by. */
    private var pageKey: Any? = null

    fun open(place: String, mangaId: Long) {
        origin = Origin(place, mangaId)
    }

    fun isOrigin(place: String, mangaId: Long): Boolean = origin == Origin(place, mangaId)

    fun isOpen(mangaId: Long): Boolean = origin?.mangaId == mangaId

    fun onShown(entry: NavEntry<*>) {
        if (isPage(entry)) pageKey = entry.contentKey
    }

    /** Forgets the cover once its page is gone, so opening the page from anywhere else doesn't involve it. */
    fun onPop(contentKey: Any) {
        if (contentKey != pageKey) return
        origin = null
        pageKey = null
    }

    /** Whether [route] is the series page that grew out of the cover. */
    fun isPage(route: NavKey): Boolean = route is MangaRoute && isOpen(route.mangaId)

    /** Whether [scene] shows the series page that grew out of the cover. */
    fun isPage(scene: Scene<*>): Boolean = scene.entries.lastOrNull()?.let(::isPage) ?: false

    private fun isPage(entry: NavEntry<*>): Boolean {
        val mangaId = entry.metadata[MANGA_ID_KEY] as? Long ?: return false
        return isOpen(mangaId)
    }

    @Composable
    fun Modifier.shared(mangaId: Long, visibilityScope: AnimatedVisibilityScope, isPage: Boolean): Modifier {
        val boundsSpec = MaterialTheme.motionScheme.defaultSpatialSpec<Rect>()
        return with(sharedScope) {
            sharedElement(
                sharedContentState = rememberSharedContentState("cover-$mangaId"),
                animatedVisibilityScope = visibilityScope,
                boundsTransform = BoundsTransform { _, _ -> boundsSpec },
                // The page's own cover belongs behind its title, while a list would cut the returning one off
                renderInOverlayDuringTransition = !isPage,
                clipInOverlayDuringTransition = OverlayClip(RoundedCornerShape(20.dp)),
            )
        }
    }

    private data class Origin(val place: String, val mangaId: Long)
}

private val LocalCoverTransitions = staticCompositionLocalOf<CoverTransitions?> { null }

/** The screen's own visibility. The one navigation provides is the tab's on screens inside a tab. */
private val LocalScreenVisibility = compositionLocalOf<AnimatedVisibilityScope?> { null }

/**
 * Tells covers of the same series apart, such as the ones on two pages of the library. Null while a tap on one doesn't
 * open its page.
 */
internal val LocalCoverPlace = compositionLocalOf<String?> { "" }

@Composable
internal fun CoverTransitionLayout(content: @Composable (CoverTransitions) -> Unit) {
    SharedTransitionLayout {
        val transitions = remember(this) { CoverTransitions(this) }
        CompositionLocalProvider(LocalCoverTransitions provides transitions) { content(transitions) }
    }
}

@Composable
internal fun <T : Any> rememberCoverTransitionNavEntryDecorator(covers: CoverTransitions): NavEntryDecorator<T> {
    return remember(covers) {
        NavEntryDecorator(onPop = covers::onPop) { entry ->
            SideEffect { covers.onShown(entry) }
            CompositionLocalProvider(LocalScreenVisibility provides LocalNavAnimatedContentScope.current) {
                entry.Content()
            }
        }
    }
}

/** Fades the series page in over the screen it was opened from, which stays until the page covers it. */
internal fun coverOpen(): ContentTransform {
    return fadeIn(tween(OPEN_FADE_MILLIS)) togetherWith fadeOut(snap(delayMillis = OPEN_FADE_MILLIS))
}

/** Fades the series page away from the screen it was opened from while the cover shrinks back. */
internal fun coverClose(): ContentTransform = EnterTransition.None togetherWith fadeOut(tween(CLOSE_FADE_MILLIS))

/** Lets this cover grow into the page of [mangaId] once [rememberCoverOpener] says it was tapped. */
@Composable
internal fun Modifier.coverOrigin(mangaId: Long): Modifier {
    val transitions = LocalCoverTransitions.current ?: return this
    val visibility = LocalScreenVisibility.current ?: return this
    val place = LocalCoverPlace.current ?: return this
    if (!transitions.isOrigin(place, mangaId)) return this
    return with(transitions) { shared(mangaId, visibility, isPage = false) }
}

/** Marks the cover at the top of the page of [mangaId]. */
@Composable
internal fun Modifier.coverTarget(mangaId: Long): Modifier {
    val transitions = LocalCoverTransitions.current ?: return this
    val visibility = LocalScreenVisibility.current ?: return this
    if (!transitions.isOpen(mangaId)) return this
    return with(transitions) { shared(mangaId, visibility, isPage = true) }
}

/** To be called when a tap on the cover opens the page of [mangaId]. */
@Composable
internal fun rememberCoverOpener(mangaId: Long): () -> Unit {
    val transitions = LocalCoverTransitions.current
    val place = LocalCoverPlace.current
    return remember(transitions, place, mangaId) {
        { if (place != null) transitions?.open(place, mangaId) }
    }
}
