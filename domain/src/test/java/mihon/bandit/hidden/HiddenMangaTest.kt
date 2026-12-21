package mihon.bandit.hidden

import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import tachiyomi.core.common.preference.InMemoryPreferenceStore.InMemoryPreference
import tachiyomi.core.common.preference.PreferenceStore
import tachiyomi.domain.library.model.LibraryManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.MangaUpdate
import tachiyomi.domain.manga.repository.MangaRepository
import kotlin.time.Instant

class HiddenMangaTest {

    private val hiddenPreference = InMemoryPreference<Set<String>>("hidden", null, emptySet())
    private val incognitoMode = InMemoryPreference("incognito", null, false)
    private val preferenceStore = mockk<PreferenceStore> {
        every { getStringSet(any(), any()) } returns hiddenPreference
        every { getBoolean(any(), any()) } returns incognitoMode
    }

    private val first = manga(id = 1)
    private val second = manga(id = 2)
    private val database = mutableListOf(first, second)
    private val library = MutableStateFlow(emptyList<LibraryManga>())
    private val mangaRepository = mockk<MangaRepository> {
        coEvery { getMangaById(any()) } answers { database.first { it.id == firstArg<Long>() } }
        coEvery { getMangaByUrlAndSourceId(any(), any()) } answers {
            database.find { it.url == firstArg<String>() && it.source == secondArg<Long>() }
        }
        every { getLibraryMangaAsFlow() } returns library
    }

    @Test
    fun `a series added in incognito mode is hidden and one added outside of it isn't`() = runTest {
        val hiddenManga = hiddenManga()

        incognitoMode.set(true)
        hiddenManga.onUpdate(added(first))
        incognitoMode.set(false)
        hiddenManga.onUpdate(added(second))

        hiddenManga.ids.first() shouldBe setOf(first.id)
    }

    @Test
    fun `adding a hidden series again outside incognito mode shows it`() = runTest {
        val hiddenManga = hiddenManga()
        hiddenManga.setHidden(listOf(first.id), hidden = true)

        hiddenManga.onUpdate(MangaUpdate(first.id) { favoriteAt = null })
        hiddenManga.isHidden(first) shouldBe true

        hiddenManga.onUpdate(added(first))
        hiddenManga.isHidden(first) shouldBe false
    }

    @Test
    fun `other updates in incognito mode hide nothing`() = runTest {
        val hiddenManga = hiddenManga()
        incognitoMode.set(true)

        hiddenManga.onUpdate(MangaUpdate(first.id) { notes = "Example" })

        hiddenManga.isHidden(first) shouldBe false
    }

    @Test
    fun `hidden series are left out of lists except in incognito mode`() = runTest {
        val hiddenManga = hiddenManga()
        hiddenManga.setHidden(listOf(first.id), hidden = true)
        val list = flowOf(listOf(first.id, second.id))

        hiddenManga.conceal(list) { it }.first() shouldBe listOf(second.id)
        hiddenManga.isConcealed(first.id) shouldBe true

        incognitoMode.set(true)
        hiddenManga.conceal(list) { it }.first() shouldBe listOf(first.id, second.id)
        hiddenManga.conceal(list, evenInIncognito = true) { it }.first() shouldBe listOf(second.id)
        hiddenManga.isConcealed(first.id) shouldBe false
    }

    @Test
    fun `a series keeps its place when it's migrated, whatever the mode`() = runTest {
        val hiddenManga = hiddenManga()
        hiddenManga.setHidden(listOf(first.id), hidden = true)
        val migratedHidden = manga(id = 3)
        val migratedShown = manga(id = 4)

        hiddenManga.onMigrate(from = first, to = migratedHidden)
        incognitoMode.set(true)
        hiddenManga.onMigrate(from = second, to = migratedShown)

        hiddenManga.isHidden(migratedHidden) shouldBe true
        hiddenManga.isHidden(migratedShown) shouldBe false
    }

    @Test
    fun `a series is still hidden once a restore gives it a new id`() = runTest {
        val hiddenManga = hiddenManga()
        hiddenManga.setHidden(listOf(first.id), hidden = true)
        val restored = first.copy(id = 9)

        database.clear()
        hiddenManga.ids.first() shouldBe emptySet()

        database += restored
        library.value = listOf(libraryManga(restored))
        hiddenManga.ids.first { it.isNotEmpty() } shouldBe setOf(restored.id)
    }

    private fun TestScope.hiddenManga() = HiddenManga(preferenceStore, mangaRepository, backgroundScope)

    private fun added(manga: Manga) = MangaUpdate(manga.id) { favoriteAt = Instant.fromEpochSeconds(1) }

    private fun manga(id: Long) = Manga.create().copy(id = id, source = 1, url = "/example/$id")

    private fun libraryManga(manga: Manga) = LibraryManga(
        manga = manga,
        categories = emptyList(),
        totalChapters = 1,
        readCount = 0,
        bookmarkCount = 0,
        latestUpload = null,
        chapterFetchedAt = null,
        lastRead = null,
    )
}
