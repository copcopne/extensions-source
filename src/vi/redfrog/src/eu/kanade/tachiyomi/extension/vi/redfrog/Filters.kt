package eu.kanade.tachiyomi.extension.vi.redfrog

import eu.kanade.tachiyomi.source.model.Filter
import eu.kanade.tachiyomi.source.model.FilterList
import keiyoushi.source.model.SManga

// The site's catalog pages, by their page slug
enum class Catalog(val title: String, val slug: String, val status: SManga.Status) {
    ONGOING("On-going", "on-going", SManga.Status.ONGOING),
    COMPLETE("Complete", "complete", SManga.Status.COMPLETED),
    ONESHOT("Oneshot", "oneshot", SManga.Status.COMPLETED),
    COLLAB("Collab", "collab", SManga.Status.UNKNOWN),
    NON_BL("Non-BL", "non-bl", SManga.Status.UNKNOWN),
    DROP("Drop", "drop", SManga.Status.CANCELLED),
}

class CatalogFilter :
    Filter.Select<String>(
        "Danh sách",
        arrayOf("Tất cả") + Catalog.entries.map { it.title },
    ) {
    val catalog get() = Catalog.entries.getOrNull(state - 1)
}

fun getFilters() = FilterList(CatalogFilter())
