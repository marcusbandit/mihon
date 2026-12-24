package mihon.bandit.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

internal val SegmentGap = 2.dp
internal val SegmentGroupCorner = 24.dp
private val SegmentCorner = 6.dp

/** The shape of a row in a group of rows that read as one card. */
internal fun segmentShape(isFirst: Boolean, isLast: Boolean): Shape {
    val top = if (isFirst) SegmentGroupCorner else SegmentCorner
    val bottom = if (isLast) SegmentGroupCorner else SegmentCorner
    return RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
}
