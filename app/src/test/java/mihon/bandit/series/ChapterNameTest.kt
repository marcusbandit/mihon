package mihon.bandit.series

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class ChapterNameTest {

    @Test
    fun `takes the number off however the source writes it`() {
        listOf("Chapter 34: Wax Seal", "Ch.34 - Wax Seal", "Ch. 034 Wax Seal", "34 - Wax Seal", "#34 Wax Seal")
            .forEach { splitChapterName(it, 34.0) shouldBe ChapterName("Wax Seal", null) }
        splitChapterName("Episode 7.5: Interlude", 7.5) shouldBe ChapterName("Interlude", null)
    }

    @Test
    fun `leaves no title when the name is only the number`() {
        listOf("Chapter 34", "34", "Ch.034", "chapter 34 -")
            .forEach { splitChapterName(it, 34.0) shouldBe ChapterName(null, null) }
    }

    @Test
    fun `keeps the volume apart`() {
        splitChapterName("Vol.5 Ch.34 - Wax Seal", 34.0) shouldBe ChapterName("Wax Seal", "Vol.5")
        splitChapterName("Volume 5, Chapter 34", 34.0) shouldBe ChapterName(null, "Volume 5")
    }

    @Test
    fun `keeps names whole that don't start with the chapter's number`() {
        mapOf(
            "100 Days" to 100.0,
            "The Ninth Ferry 34" to 34.0,
            "Chapter 34" to 35.0,
            "Chapter 34.5" to 34.0,
            "Chapters of old" to 3.0,
            "Prologue" to -1.0,
            "Vol.5 extras" to 34.0,
        ).forEach { (name, number) -> splitChapterName(name, number) shouldBe ChapterName(name, null) }
    }
}
