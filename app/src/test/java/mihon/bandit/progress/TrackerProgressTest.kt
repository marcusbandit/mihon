package mihon.bandit.progress

import eu.kanade.tachiyomi.data.download.model.Download
import eu.kanade.tachiyomi.ui.manga.ChapterList
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import tachiyomi.domain.chapter.model.Chapter

class TrackerProgressTest {

    @Test
    fun `marks between the last read chapter and the next, in either direction`() {
        mark(progress = 3.0, 5.0, 4.0, 3.0, 2.0) shouldBe listOf(5.0, 4.0, null, 3.0, 2.0)
        mark(progress = 3.0, 2.0, 3.0, 4.0, 5.0, descending = false) shouldBe listOf(2.0, 3.0, null, 4.0, 5.0)
    }

    @Test
    fun `marks on the reading side of every scanlator's copy of the chapter`() {
        mark(progress = 3.0, 4.0, 3.0, 3.0, 2.0) shouldBe listOf(4.0, null, 3.0, 3.0, 2.0)
        mark(progress = 3.0, 2.0, 3.0, 3.0, 4.0, descending = false) shouldBe listOf(2.0, 3.0, 3.0, null, 4.0)
    }

    @Test
    fun `marks where the chapter would be when the scanlator doesn't have it`() {
        mark(progress = 7.0, 10.0, 9.0, 5.5, 5.0) shouldBe listOf(10.0, 9.0, null, 5.5, 5.0)
        mark(progress = 20.0, 10.0, 9.0) shouldBe listOf(null, 10.0, 9.0)
        mark(progress = 20.0, 9.0, 10.0, descending = false) shouldBe listOf(9.0, 10.0, null)
        mark(progress = 3.0, 10.0, 9.0) shouldBe listOf(10.0, 9.0, null)
        mark(progress = 3.0, 9.0, 10.0, descending = false) shouldBe listOf(null, 9.0, 10.0)
    }

    @Test
    fun `skips chapters without a number, and leaves an empty list alone`() {
        mark(progress = 3.0, -1.0, 4.0, 3.0) shouldBe listOf(-1.0, 4.0, null, 3.0)
        mark(progress = 3.0) shouldBe emptyList()
    }

    /** The chapter numbers after marking [numbers], with null for the mark. */
    private fun mark(progress: Double, vararg numbers: Double, descending: Boolean = true): List<Double?> {
        val chapters = numbers.mapIndexed { index, number ->
            ChapterList.Item(
                chapter = Chapter.create().copy(id = index.toLong(), number = number.toString()),
                downloadState = Download.State.NOT_DOWNLOADED,
            )
        }
        return TrackerProgress("AniList", progress)
            .mark(chapters, descending)
            .map { (it as? ChapterList.Item)?.chapter?.chapterNumber }
    }
}
