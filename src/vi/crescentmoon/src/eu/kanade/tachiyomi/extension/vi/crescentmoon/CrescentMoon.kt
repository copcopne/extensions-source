package eu.kanade.tachiyomi.extension.vi.crescentmoon

import eu.kanade.tachiyomi.source.model.FilterList
import keiyoushi.annotation.Source
import keiyoushi.network.Fetch
import keiyoushi.network.fetch
import keiyoushi.network.get
import keiyoushi.source.KeiSource
import keiyoushi.source.model.MangasPage
import keiyoushi.source.model.Page
import keiyoushi.source.model.SChapter
import keiyoushi.source.model.SManga
import keiyoushi.source.model.SMangaUpdate
import keiyoushi.utils.MarkdownDescription
import keiyoushi.utils.asJsoup
import keiyoushi.utils.parseAs
import keiyoushi.utils.toJsonElement
import keiyoushi.utils.toJsonRequestBody
import keiyoushi.utils.tryParseDate
import kotlinx.serialization.json.JsonElement
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import org.jsoup.nodes.Document
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

@Source
abstract class CrescentMoon : KeiSource() {

    // The site ranks no more than a few series: its full list is by latest update
    override val supportsLatest = false

    override fun OkHttpClient.Builder.configureClient(): OkHttpClient.Builder = addInterceptor(::refreshPageUrl)

    // Page links expire five minutes after the chapter is opened; the site's reader asks for new ones too
    private fun refreshPageUrl(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val response = chain.proceed(request)
        val chapter = request.url.fragment
        if (response.code != 403 || chapter == null) return response
        response.close()

        val (slug, number) = chapter.split("/")
        val refreshRequest = request.newBuilder()
            .url("$baseUrl/api/reader/refresh-pages")
            .post(RefreshRequestDto(slug, number).toJsonRequestBody())
            .fetch(Fetch.XHR)
            .build()
        val pageId = request.url.pathSegments.last()
        val url = chain.proceed(refreshRequest).parseAs<RefreshResponseDto>().pages.first { it.id == pageId }.url
        return chain.proceed(request.newBuilder().url("$baseUrl$url").build())
    }

    override suspend fun getPopularMangaList(page: Int) = getSearchMangaList(page, "", FilterList())

    override suspend fun getLatestMangaList(page: Int): MangasPage = throw UnsupportedOperationException()

    // The search page gives every result at once
    override suspend fun getSearchMangaList(page: Int, query: String, filters: FilterList): MangasPage {
        val url = "$baseUrl/search".toHttpUrl().newBuilder()
            .addQueryParameter("q", query.trim())
            .apply { filters.filterIsInstance<SearchFilter>().forEach { addQueryParameter(it.parameter, it.value) } }
            .build()
        val mangas = client.get(url, Fetch.DOCUMENT).asJsoup().select("section.grid a.card").map { card ->
            SManga(
                url = card.absUrl("href").toHttpUrl().pathSegments.last(),
                title = card.selectFirst("h3")!!.text(),
                thumbnailUrl = card.selectFirst("img")?.absUrl("src"),
            )
        }
        return MangasPage(mangas, false)
    }

    override suspend fun getMangaByUrl(url: HttpUrl): SManga? {
        if (url.host != baseUrl.toHttpUrl().host) return null
        val segments = url.pathSegments.filter { it.isNotEmpty() }
        if (segments.size < 2 || segments[0] !in listOf("manga", "read")) return null
        return getMangaUpdate(SManga(url = segments[1], title = ""), emptyList(), fetchDetails = true, fetchChapters = false).manga()
    }

    // Details and chapters are both on the series' page
    override suspend fun getMangaUpdate(
        manga: SManga,
        chapters: List<SChapter>,
        fetchDetails: Boolean,
        fetchChapters: Boolean,
    ): SMangaUpdate {
        val document = client.get(getMangaUrl(manga), Fetch.DOCUMENT).asJsoup()
        return SMangaUpdate(parseDetails(manga, document), parseChapters(document))
    }

    private fun parseDetails(manga: SManga, document: Document) = SManga(
        url = manga.url,
        title = document.selectFirst(".manga-info h1")!!.text(),
        thumbnailUrl = document.selectFirst(".manga-detail-cover img")?.absUrl("src"),
        author = document.info("Tác giả"),
        genres = document.select(".manga-info a.taxonomy-pill").map { it.text() },
        status = when (document.info("Trạng thái")) {
            "Đang tiến hành" -> SManga.Status.ONGOING
            "Hoàn thành" -> SManga.Status.COMPLETED
            "Tạm ngưng" -> SManga.Status.ON_HIATUS
            "Drop" -> SManga.Status.CANCELLED
            else -> SManga.Status.UNKNOWN
        },
        description = MarkdownDescription.Builder()
            .description(document.selectFirst(".intro-section .rich-content"))
            .altTitles(document.selectFirst(".series-alternative-title")?.ownText()?.split("; ").orEmpty(), "Tên khác")
            .build(),
    )

    private fun Document.info(label: String) = select(".series-info-row")
        .firstOrNull { it.selectFirst("b")?.text() == "$label:" }
        ?.text()
        ?.substringAfter("$label:")
        ?.trim()

    // The list is newest first
    private fun parseChapters(document: Document) = document.select(".chapter-list a.chapter").map { link ->
        val (slug, number) = link.absUrl("href").toHttpUrl().pathSegments.takeLast(2)
        SChapter(
            url = "$slug/$number",
            name = link.selectFirst("span")!!.text(),
            chapterNumber = number.toFloatOrNull() ?: -1f,
            dateUpload = DATE_FORMAT.tryParseDate(link.selectFirst(".chapter-right .meta")?.text(), ZoneOffset.ofHours(7)),
        )
    }

    override suspend fun getPageList(chapter: SChapter): List<Page> = client.get(getChapterUrl(chapter), Fetch.DOCUMENT).asJsoup()
        .select("canvas.reader-canvas")
        .mapIndexed { index, canvas -> Page(index, imageUrl = "${canvas.absUrl("data-src")}#${chapter.url}") }

    override fun getMangaUrl(manga: SManga) = "$baseUrl/manga/${manga.url}"

    override fun getChapterUrl(chapter: SChapter) = "$baseUrl/read/${chapter.url}"

    override val supportsFilterFetching = true

    override suspend fun fetchFilterData(): JsonElement = client.get("$baseUrl/search", Fetch.DOCUMENT).asJsoup()
        .select(".advanced-filter-grid label")
        .map { label ->
            FilterDto(
                name = label.selectFirst("span")!!.text().removeSuffix(":").lowercase().replaceFirstChar { it.titlecase(Locale.ROOT) },
                parameter = label.selectFirst("select")!!.attr("name"),
                options = label.select("option").map { OptionDto(it.text(), it.attr("value")) },
            )
        }
        .toJsonElement()

    override fun getFilterList(data: JsonElement?) = FilterList(data?.parseAs<List<FilterDto>>().orEmpty().map(::SearchFilter))

    companion object {
        private val DATE_FORMAT = DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale.ROOT)
    }
}
