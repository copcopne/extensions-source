package eu.kanade.tachiyomi.extension.vi.destintranslationteam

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
            "Nguyện Thạch nhiều nhất" to "power",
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

class AgeRatingFilter :
    QueryFilter(
        "Độ tuổi",
        "age_rating",
        arrayOf(
            "Tất cả" to "",
            "Mọi lứa tuổi" to "all",
            "13+" to "13+",
            "16+" to "16+",
            "18+" to "18+",
        ),
    )

fun getFilters(genres: List<GenreOption>) = FilterList(
    buildList {
        add(SortFilter())
        add(StatusFilter())
        add(AgeRatingFilter())
        if (genres.isNotEmpty()) add(GenreFilter(genres))
    },
)
