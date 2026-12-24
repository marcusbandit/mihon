package mihon.bandit.series

import eu.kanade.tachiyomi.data.download.model.Download
import eu.kanade.tachiyomi.ui.manga.ChapterList
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import tachiyomi.domain.chapter.model.Chapter

class ReadFoldTest {

    @Test
    fun `folds the read chapters at the old end, in either direction`() {
        val chapters = chapters(unread = 10 downTo 7, read = 6 downTo 1)

        chapters.foldRead(descending = true, expanded = false).describe() shouldBe listOf("10", "9", "8", "7", "+6")
        chapters.reversed().foldRead(descending = false, expanded = false).describe() shouldBe
            listOf("+6", "7", "8", "9", "10")
    }

    @Test
    fun `keeps the folded chapters after their fold while expanded`() {
        val chapters = chapters(unread = 8 downTo 6, read = 5 downTo 1)

        chapters.foldRead(descending = true, expanded = true).describe() shouldBe
            listOf("8", "7", "6", "+5", "5", "4", "3", "2", "1")
        chapters.reversed().foldRead(descending = false, expanded = true).describe() shouldBe
            listOf("+5", "1", "2", "3", "4", "5", "6", "7", "8")
    }

    @Test
    fun `leaves three chapters to see when nothing is unread`() {
        chapters(unread = IntRange.EMPTY, read = 10 downTo 1).foldRead(descending = true, expanded = false)
            .describe() shouldBe listOf("10", "9", "8", "+7")
    }

    @Test
    fun `leaves short runs and read chapters among unread ones alone`() {
        val short = chapters(unread = 7 downTo 5, read = 4 downTo 1)
        short.foldRead(descending = true, expanded = false) shouldBe short

        val scattered =
            chapters(unread = IntRange.EMPTY, read = 9 downTo 2) + chapters(unread = 1..1, read = 1 downTo 2)
        scattered.foldRead(descending = true, expanded = false) shouldBe scattered
    }

    @Test
    fun `folds lines between read chapters away, but not the one above them`() {
        val line = ChapterList.MissingCount(id = "line", count = 1)
        val unread = chapters(unread = 9 downTo 7, read = IntRange.EMPTY)
        val read = chapters(unread = IntRange.EMPTY, read = 6 downTo 1)

        (unread + line + read.take(3) + line + read.drop(3)).foldRead(descending = true, expanded = false)
            .describe() shouldBe listOf("9", "8", "7", "line", "+6")
    }

    private fun chapters(unread: IntProgression, read: IntProgression): List<ChapterList> {
        return unread.map { chapter(it, isRead = false) } + read.map { chapter(it, isRead = true) }
    }

    private fun chapter(number: Int, isRead: Boolean) = ChapterList.Item(
        chapter = Chapter.create().copy(id = number.toLong(), number = number.toString(), read = isRead),
        downloadState = Download.State.NOT_DOWNLOADED,
    )

    private fun List<ChapterList>.describe() = map {
        when (it) {
            is ChapterList.Item -> it.id.toString()
            is ChapterList.ReadFold -> "+${it.count}"
            else -> "line"
        }
    }
}
