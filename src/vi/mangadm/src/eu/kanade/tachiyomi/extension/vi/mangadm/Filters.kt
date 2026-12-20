package eu.kanade.tachiyomi.extension.vi.mangadm

import eu.kanade.tachiyomi.source.model.Filter
import eu.kanade.tachiyomi.source.model.FilterList

// The site's catalog pages; the home page lists the series it updates, latest first
enum class Catalog(val title: String, val path: String) {
    HOME("Mới cập nhật", ""),
    MANHWA("Manhwa BL", "2020/08/30/manhwa-2/"),
    MANGA("Manga BL", "2020/08/30/manga-2/"),
    MANHUA("Manhua BL", "2020/08/30/manhua-2/"),
    NON_BL("Non-BL", "truyn-tranh/"),
}

class CatalogFilter :
    Filter.Select<String>(
        "Danh sách",
        Catalog.entries.map { it.title }.toTypedArray(),
    ) {
    val catalog get() = Catalog.entries[state]
}

fun getFilters() = FilterList(CatalogFilter())
