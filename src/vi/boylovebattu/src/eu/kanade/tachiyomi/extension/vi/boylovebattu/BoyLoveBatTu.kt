package eu.kanade.tachiyomi.extension.vi.boylovebattu

import eu.kanade.tachiyomi.multisrc.initmanga.InitManga
import eu.kanade.tachiyomi.source.model.FilterList
import keiyoushi.annotation.Source
import keiyoushi.network.Fetch
import keiyoushi.network.get
import keiyoushi.network.rateLimit
import keiyoushi.source.model.MangasPage
import keiyoushi.utils.asJsoup
import keiyoushi.utils.firstInstanceOrNull
import keiyoushi.utils.parseAs
import keiyoushi.utils.toJsonElement
import kotlinx.serialization.json.JsonElement
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import java.time.ZoneId
import java.time.ZoneOffset

@Source
abstract class BoyLoveBatTu : InitManga() {

    override val mangaUrlDirectory = "truyen"

    override val authorLabel = "Tác giả"

    override val chapterPrefix = "Chap"

    override val altTitleLabel = "Tên khác"

    override val siteZone: ZoneId = ZoneOffset.ofHours(7)

    override fun OkHttpClient.Builder.configureClient(): OkHttpClient.Builder = addImageDecryptInterceptor().rateLimit(3)

    override suspend fun getPopularMangaList(page: Int): MangasPage = getMangaList(comicsUrl().addQueryParameter("sort", "views"), page)

    override suspend fun getLatestMangaList(page: Int): MangasPage = getMangaList(comicsUrl().addQueryParameter("sort", "updated"), page)

    override suspend fun getSearchMangaList(page: Int, query: String, filters: FilterList): MangasPage {
        val url = comicsUrl().apply {
            if (query.isNotBlank()) addQueryParameter("q", query.trim())
            filters.filterIsInstance<QueryFilter>().forEach { addQueryParameter(it.parameter, it.value) }
            filters.firstInstanceOrNull<GenreFilter>()?.state?.forEach { genre ->
                if (genre.isIncluded()) addQueryParameter("genre[]", genre.slug)
                if (genre.isExcluded()) addQueryParameter("genre_ex[]", genre.slug)
            }
        }
        return getMangaList(url, page)
    }

    // The site's other lists and its live search mix in novels, which have no pages, and can't leave out a genre
    private fun comicsUrl(): HttpUrl.Builder = siteUrl(FILTER_PATH)
        .addQueryParameter("type", "comic")
        .addQueryParameter("genre_ex[]", EXCLUDED_GENRE)

    override suspend fun fetchFilterData(): JsonElement = client.get(siteUrl(FILTER_PATH).addPathSegment("").build(), Fetch.DOCUMENT).asJsoup()
        .select("input.genre-checkbox:not([value=$EXCLUDED_GENRE])")
        .map { GenreOption(it.attr("data-genre-name"), it.attr("value")) }
        .toJsonElement()

    override fun getFilterList(data: JsonElement?): FilterList = getFilters(data?.parseAs<List<GenreOption>>().orEmpty())

    companion object {
        private const val FILTER_PATH = "bo-loc-nang-cao"
        private const val EXCLUDED_GENRE = "shota"
    }
}
