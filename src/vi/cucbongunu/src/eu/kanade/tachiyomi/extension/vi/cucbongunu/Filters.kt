package eu.kanade.tachiyomi.extension.vi.cucbongunu

import eu.kanade.tachiyomi.source.model.Filter
import eu.kanade.tachiyomi.source.model.FilterList

class ListFilter :
    Filter.Select<String>(
        "Danh sách",
        arrayOf("Mới cập nhật", "Đã hoàn"),
    ) {
    val completed get() = state == 1
}

class TagFilter : Filter.Text("Tag")

fun getFilters() = FilterList(
    ListFilter(),
    Filter.Header("Tìm theo tag bỏ qua danh sách và từ khoá"),
    TagFilter(),
)
