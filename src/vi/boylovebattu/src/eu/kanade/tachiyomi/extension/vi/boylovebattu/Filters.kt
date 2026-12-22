package eu.kanade.tachiyomi.extension.vi.boylovebattu

import eu.kanade.tachiyomi.source.model.Filter
import eu.kanade.tachiyomi.source.model.FilterList
import kotlinx.serialization.Serializable

@Serializable
class GenreOption(
    val name: String,
    val slug: String,
)

class Genre(name: String, val slug: String) : Filter.TriState(name)

class GenreFilter(genres: List<GenreOption>) : Filter.Group<Genre>("Thể loại", genres.map { Genre(it.name, it.slug) })

open class QueryFilter(
    name: String,
    val parameter: String,
    private val options: Array<Pair<String, String>>,
) : Filter.Select<String>(name, options.map { it.first }.toTypedArray()) {
    val value get() = options[state].second
}

class SortFilter :
    QueryFilter(
        "Sắp xếp",
        "sort",
        arrayOf(
            "Nhiều lượt xem nhất" to "views",
            "Lượt xem hôm nay" to "views_day",
            "Lượt xem tuần này" to "views_week",
            "Lượt xem tháng này" to "views_month",
            "Mới cập nhật" to "updated",
            "Mới nhất" to "new",
            "Cũ nhất" to "old",
            "Đánh giá cao nhất" to "rating",
            "Nhiều đánh giá nhất" to "reviews",
            "Sức mạnh nhiều nhất" to "power",
            "Nhiều người theo dõi nhất" to "follow",
            "Nhiều chương nhất" to "chapters",
            "Tên A–Z" to "title",
            "Tên Z–A" to "title_desc",
        ),
    )

class StatusFilter :
    QueryFilter(
        "Tình trạng",
        "status",
        arrayOf(
            "Tất cả" to "",
            "Đang tiến hành" to "ongoing",
            "Kết thúc mùa" to "season_end",
            "Trọn bộ" to "completed",
            "Nguồn tạm ngưng" to "source_hiatus",
            "Đã theo kịp" to "caught_up",
            "Bị hủy" to "dropped",
        ),
    )

class CountryFilter :
    QueryFilter(
        "Quốc gia",
        "country",
        arrayOf(
            "Tất cả" to "",
            "Nhật Bản" to "Nhật Bản",
            "Hàn Quốc" to "Hàn Quốc",
            "Trung Quốc" to "Trung Quốc",
        ),
    )

fun getFilters(genres: List<GenreOption>) = FilterList(
    buildList {
        add(SortFilter())
        add(StatusFilter())
        add(CountryFilter())
        if (genres.isNotEmpty()) add(GenreFilter(genres))
    },
)
