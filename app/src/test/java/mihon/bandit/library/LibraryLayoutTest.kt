package mihon.bandit.library

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import tachiyomi.domain.category.model.Category

class LibraryLayoutTest {

    private val caughtUp = section(ReadingSection.CaughtUp)
    private val behind = section(ReadingSection.Behind)
    private val planToRead = section(ReadingSection.PlanToRead)
    private val onHold = section(ReadingSection.OnHold)
    private val hiatus = section(ReadingSection.Hiatus)
    private val hidden = section(ReadingSection.Hidden)
    private val favourites = category(id = 5, name = "Favourites")
    private val all = listOf(caughtUp, behind, planToRead, onHold, hiatus, favourites)

    @Test
    fun `an untouched layout keeps the order and starts on the first page`() {
        pages(LibraryLayout(), all) shouldBe all
        LibraryLayout().startPage(all) shouldBe 0
    }

    @Test
    fun `a status moves with both of its sections, and a category can go first`() {
        val tabs = LibraryLayout().tabs(all).associateBy { it.key }
        val moved = listOf("category/Favourites", "status/Reading", "status/OnHold", "status/PlanToRead")
            .map { tabs.getValue(it) }

        val layout = LibraryLayout().arrange(shown = moved, all = LibraryLayout().tabs(all))

        pages(layout, all) shouldBe listOf(favourites, caughtUp, behind, onHold, hiatus, planToRead)
    }

    @Test
    fun `sections swap within their status`() {
        val tabs = LibraryLayout().tabs(all)
        val swapped = tabs.map { it.copy(categories = it.categories.reversed()) }

        val layout = LibraryLayout().arrange(shown = swapped, all = tabs)

        pages(layout, all) shouldBe listOf(behind, caughtUp, planToRead, hiatus, onHold, favourites)
    }

    @Test
    fun `a tab that isn't shown stays behind the one it followed`() {
        val allTabs = LibraryLayout().tabs(listOf(caughtUp, behind, hidden, planToRead))
        val shown = LibraryLayout().tabs(listOf(planToRead, caughtUp, behind))

        val layout = LibraryLayout().arrange(shown = shown, all = allTabs)

        pages(layout, listOf(caughtUp, behind, hidden, planToRead)) shouldBe
            listOf(planToRead, caughtUp, behind, hidden)
    }

    @Test
    fun `the update button starts with caught up and hiatus, and a renamed category stays checked`() {
        val renamed = favourites.copy(name = "Best")
        val layout = LibraryLayout()

        all.filter { LibraryLayout.pageKey(it) in layout.update } shouldBe listOf(caughtUp, hiatus)
        layout.toggleUpdate(caughtUp).toggleUpdate(favourites).rename(favourites, "Best").update shouldBe
            setOf(LibraryLayout.pageKey(hiatus), LibraryLayout.pageKey(renamed))
    }

    @Test
    fun `a new category goes last`() {
        val layout = LibraryLayout().arrange(shown = LibraryLayout().tabs(all), all = LibraryLayout().tabs(all))
        val added = category(id = 6, name = "New")

        pages(layout, listOf(added) + all) shouldBe all + added
    }

    @Test
    fun `the start page follows its section, and falls back to the first when it's gone`() {
        val layout = LibraryLayout(start = LibraryLayout.pageKey(behind))

        layout.startPage(all) shouldBe 1
        layout.startPage(listOf(favourites, behind, caughtUp)) shouldBe 1
        layout.startPage(listOf(favourites, planToRead)) shouldBe 0
    }

    @Test
    fun `renaming a category keeps its place and the start tab`() {
        val layout =
            LibraryLayout(order = listOf("category/Favourites", "status/Reading"), start = "category/Favourites")
        val renamed = favourites.copy(name = "Best")

        val updated = layout.rename(favourites, "Best")

        pages(updated, listOf(caughtUp, behind, renamed)) shouldBe listOf(renamed, caughtUp, behind)
        updated.startPage(listOf(renamed, caughtUp)) shouldBe 0
        updated.start shouldBe "category/Best"
    }

    @Test
    fun `renaming a category to a deleted one's name doesn't take over its place`() {
        val layout = LibraryLayout(
            order = listOf("category/Favourites", "status/Reading", "category/Gone"),
            start = "category/Gone",
        )
        val renamed = favourites.copy(name = "Gone")

        val updated = layout.rename(favourites, "Gone")

        pages(updated, listOf(caughtUp, behind, renamed)) shouldBe listOf(renamed, caughtUp, behind)
        updated.start shouldBe ""
    }

    private fun pages(layout: LibraryLayout, categories: List<Category>) = layout.tabs(categories).flatMap {
        it.categories
    }

    private fun section(section: ReadingSection) = category(section.categoryId, section.name)

    private fun category(id: Long, name: String) = Category(id = id, name = name, order = 0, flags = 0)
}
