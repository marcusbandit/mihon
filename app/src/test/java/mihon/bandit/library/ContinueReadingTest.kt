package mihon.bandit.library

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import tachiyomi.domain.chapter.model.Chapter

class ContinueReadingTest {

    @Test
    fun `goes on with the chapter last read until it's finished`() {
        val chapters = chapters(1L to true, 2L to false, 3L to false)

        chapters.nextAfter(2)?.id shouldBe 2
        chapters.nextAfter(1)?.id shouldBe 2
    }

    @Test
    fun `skips read chapters after the last one, and unread ones before it`() {
        val chapters = chapters(1L to false, 2L to true, 3L to true, 4L to false)

        chapters.nextAfter(2)?.id shouldBe 4
    }

    @Test
    fun `has nothing to go on with once the rest is read or the chapter is gone`() {
        chapters(1L to false, 2L to true).nextAfter(2) shouldBe null
        chapters(1L to false).nextAfter(9) shouldBe null
    }

    private fun chapters(vararg read: Pair<Long, Boolean>): List<Chapter> {
        return read.map { (id, isRead) -> Chapter.create().copy(id = id, read = isRead) }
    }
}
