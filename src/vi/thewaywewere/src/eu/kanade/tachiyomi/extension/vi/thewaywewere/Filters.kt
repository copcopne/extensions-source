package eu.kanade.tachiyomi.extension.vi.thewaywewere

import eu.kanade.tachiyomi.source.model.Filter
import eu.kanade.tachiyomi.source.model.FilterList

class StatusFilter :
    Filter.Select<String>(
        "Tình trạng",
        arrayOf("Tất cả", "Đang tiến hành", "Đã hoàn thành"),
    ) {
    val category get() = when (state) {
        1 -> ONGOING_CATEGORY
        2 -> COMPLETED_CATEGORY
        else -> SERIES_CATEGORY
    }
}

fun getFilters() = FilterList(StatusFilter())

// The site's categories: every series is in BL, and in one of the two status categories
const val SERIES_CATEGORY = 18
const val ONGOING_CATEGORY = 8
const val COMPLETED_CATEGORY = 19
