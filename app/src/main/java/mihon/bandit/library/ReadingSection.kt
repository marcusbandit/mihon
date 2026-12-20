package mihon.bandit.library

/** Where a library entry stands for the reader, from its tracker status or else its read progress. */
enum class ReadingStatus {
    Reading,
    PlanToRead,
    Completed,
    OnHold,
    Dropped,
}

/**
 * A library section shown ahead of the manual categories, in this order. Each one is a virtual category with a
 * negative id that the database never holds, so the pager, sorting and selection treat it like any category.
 */
enum class ReadingSection(val categoryId: Long, val status: ReadingStatus) {
    CaughtUp(-101L, ReadingStatus.Reading),
    Behind(-102L, ReadingStatus.Reading),
    PlanToRead(-103L, ReadingStatus.PlanToRead),
    Completed(-104L, ReadingStatus.Completed),
    OnHold(-105L, ReadingStatus.OnHold),
    Hiatus(-106L, ReadingStatus.OnHold),
    Dropped(-107L, ReadingStatus.Dropped),
    ;

    companion object {
        fun fromCategoryId(categoryId: Long): ReadingSection? = entries.find { it.categoryId == categoryId }
    }
}
