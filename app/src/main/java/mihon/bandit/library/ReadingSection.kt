package mihon.bandit.library

import dev.icerock.moko.resources.StringResource
import tachiyomi.domain.category.model.Category
import tachiyomi.i18n.MR

/** Where a library entry stands for the reader, from its tracker, its own category or its read progress. */
enum class ReadingStatus(val label: StringResource) {
    Reading(MR.strings.reading),
    PlanToRead(MR.strings.plan_to_read),
    Completed(MR.strings.completed),
    OnHold(MR.strings.on_hold),
    Dropped(MR.strings.dropped),
}

/**
 * A library section, shown ahead of the manual categories in this order until the reader rearranges them. Each one is
 * a virtual category with a negative id that the database never holds, so the pager, sorting and selection treat it
 * like any category.
 */
enum class ReadingSection(val categoryId: Long, val status: ReadingStatus?) {
    CaughtUp(-101L, ReadingStatus.Reading),
    Behind(-102L, ReadingStatus.Reading),
    PlanToRead(-103L, ReadingStatus.PlanToRead),
    Completed(-104L, ReadingStatus.Completed),
    OnHold(-105L, ReadingStatus.OnHold),
    Hiatus(-106L, ReadingStatus.OnHold),
    Dropped(-107L, ReadingStatus.Dropped),

    /** Series in no other section or category. Unlike the rest, it only shows in incognito mode. */
    Hidden(-108L, null),
    ;

    companion object {
        fun fromCategoryId(categoryId: Long): ReadingSection? = entries.find { it.categoryId == categoryId }

        /**
         * The category whose display settings apply while [active] is shown. Sections share the default category's,
         * since a sort set on a virtual category would otherwise overwrite every category's sort.
         */
        fun settingsCategory(active: Category?, categories: List<Category>): Category? {
            if (active == null || fromCategoryId(active.id) == null) return active
            return categories.find { it.isSystemCategory }
        }
    }
}
