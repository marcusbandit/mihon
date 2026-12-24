package mihon.bandit.series

import android.content.Context
import androidx.collection.LruCache
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamiccolor.ColorSpec
import com.materialkolor.ktx.DynamicScheme
import com.materialkolor.ktx.themeColorOrNull
import com.materialkolor.toColorScheme
import eu.kanade.presentation.theme.colorscheme.BaseColorScheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import mihon.app.di.appGraph
import mihon.bandit.ui.LocalAppBarButtonColor
import tachiyomi.domain.manga.model.MangaCover

private const val SEED_IMAGE_SIZE = 128

/** The colour each cover was last seen to have, so a page opened again has its colours from the first frame. */
private val seeds = LruCache</* Manga */ Long, CoverSeed>(200)

private data class CoverSeed(val cover: MangaCover, val color: Color)

private class CoverColorScheme(private val seed: Color) : BaseColorScheme() {
    override val darkScheme by lazy { colorScheme(isDark = true) }
    override val lightScheme by lazy { colorScheme(isDark = false) }

    private fun colorScheme(isDark: Boolean) = DynamicScheme(
        seedColor = seed,
        isDark = isDark,
        specVersion = ColorSpec.SpecVersion.SPEC_2025,
        style = PaletteStyle.TonalSpot,
    )
        .toColorScheme(isAmoled = false)
}

/** Gives [content] colours made from [cover], and the app's own until they're known or when the cover has none. */
@Composable
internal fun CoverTheme(mangaId: Long, cover: MangaCover?, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val seed by produceState(initialValue = seeds[mangaId]?.color, mangaId, cover) {
        val known = seeds[mangaId]
        value = known?.color
        if (cover == null || known?.cover == cover) return@produceState
        value = context.loadSeed(cover)?.also { seeds.put(mangaId, CoverSeed(cover, it)) }
    }
    val isDark = isSystemInDarkTheme()
    val isAmoled = remember { context.appGraph.uiPreferences.themeDarkAmoled.get() }
    val coverColorScheme = remember(seed, isDark, isAmoled) {
        seed?.let {
            CoverColorScheme(it).getColorScheme(
                isDark = isDark,
                isAmoled = isAmoled,
                overrideDarkSurfaceContainers = true,
            )
        }
    }
    // Wraps the content even without a colour, or it would start over once there is one
    MaterialExpressiveTheme(colorScheme = coverColorScheme ?: MaterialTheme.colorScheme, content = content)
}

/** The colours of a series' page, with its app bar's buttons standing on the cover. */
@Composable
internal fun SeriesTheme(mangaId: Long, cover: MangaCover?, content: @Composable () -> Unit) {
    CoverTheme(mangaId, cover) {
        CompositionLocalProvider(
            LocalAppBarButtonColor provides MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.65f),
            content = content,
        )
    }
}

private suspend fun Context.loadSeed(cover: MangaCover): Color? {
    val request = ImageRequest.Builder(this)
        .data(cover)
        .size(SEED_IMAGE_SIZE)
        // The pixels have to be read
        .allowHardware(false)
        .build()
    val image = imageLoader.execute(request).image ?: return null
    return withContext(Dispatchers.Default) { image.toBitmap().asImageBitmap().themeColorOrNull() }
}
