package mihon.bandit.series

import eu.kanade.presentation.util.formatChapterNumber

/** What a chapter's name says besides its number, which the chapter list shows on its own. */
internal data class ChapterName(val title: String?, val volume: String?)

private val LeadingVolume =
    Regex("""^((?:vol(?:ume)?|season)\b\.?\s*\d+(?:\.\d+)?)\s*[-:,]?\s*""", RegexOption.IGNORE_CASE)
private val LeadingLabel = Regex("""^(?:chapter|chap|ch|episode|ep)\b\.?\s*|^#\s*""", RegexOption.IGNORE_CASE)
private val LeadingNumber = Regex("""^0*(\d+(?:\.\d+)?)(?![\d.]*\d)""")
private val Separator = Regex("""^\s*[-:.\u2013\u2014]+\s*""")

/** A name that starts with its chapter's [number], the way sources write it. */
internal data class NumberedChapterName(val number: Double, val title: String?, val volume: String?)

/** Reads [name] as a number with whatever stands around it, or null when it doesn't start with one. */
internal fun parseChapterName(name: String): NumberedChapterName? {
    val trimmed = name.trim()
    val volume = LeadingVolume.find(trimmed)
    val afterVolume = if (volume == null) trimmed else trimmed.substring(volume.range.last + 1)
    val label = LeadingLabel.find(afterVolume)
    val afterLabel = if (label == null) afterVolume else afterVolume.substring(label.range.last + 1)
    val number = LeadingNumber.find(afterLabel) ?: return null

    val rest = afterLabel.substring(number.range.last + 1)
    val separator = Separator.find(rest)
    val isPartOfTitle = label == null && separator == null && rest.isNotBlank()
    if (isPartOfTitle) return null

    val title = if (separator == null) rest else rest.substring(separator.range.last + 1)
    return NumberedChapterName(
        number = number.groupValues[1].toDouble(),
        title = title.trim().takeIf { it.isNotEmpty() },
        volume = volume?.groupValues?.get(1)?.trim(),
    )
}

/**
 * Splits [name] around the chapter's [number]. A name that doesn't start with that number is kept whole, since nothing
 * else would then say what the source calls the chapter.
 */
internal fun splitChapterName(name: String, number: Double): ChapterName {
    val parsed = parseChapterName(name)
    if (parsed == null || parsed.number != number) return ChapterName(title = name.trim(), volume = null)
    return ChapterName(title = parsed.title, volume = parsed.volume)
}

internal fun chapterNumberLabel(number: Double): String? = if (number < 0) null else formatChapterNumber(number)
