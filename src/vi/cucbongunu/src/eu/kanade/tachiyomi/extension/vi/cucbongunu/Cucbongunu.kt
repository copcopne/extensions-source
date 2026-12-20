package eu.kanade.tachiyomi.extension.vi.cucbongunu

import eu.kanade.tachiyomi.source.model.FilterList
import keiyoushi.annotation.Source
import keiyoushi.network.Fetch
import keiyoushi.network.get
import keiyoushi.source.KeiSource
import keiyoushi.source.model.MangasPage
import keiyoushi.source.model.Page
import keiyoushi.source.model.SChapter
import keiyoushi.source.model.SManga
import keiyoushi.source.model.SMangaUpdate
import keiyoushi.utils.MarkdownDescription
import keiyoushi.utils.asJsoup
import keiyoushi.utils.firstInstanceOrNull
import kotlinx.serialization.json.JsonElement
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element

@Source
abstract class Cucbongunu : KeiSource() {

    // The site ranks no more than its top ten: its list is the latest updates
    override val supportsLatest = false

    override suspend fun getPopularMangaList(page: Int) = getMangaList(
        baseUrl.toHttpUrl().newBuilder().addQueryParameter("new_page", page.toString()).build(),
        "#new-update",
    )

    override suspend fun getLatestMangaList(page: Int): MangasPage = throw UnsupportedOperationException()

    override suspend fun getSearchMangaList(page: Int, query: String, filters: FilterList): MangasPage {
        val tag = filters.firstInstanceOrNull<TagFilter>()?.state?.trim().orEmpty()
        if (tag.isNotEmpty() || query.isNotBlank()) {
            // Search gives every result on one page
            val url = "$baseUrl/tim-kiem.html".toHttpUrl().newBuilder()
                .apply { if (tag.isNotEmpty()) addQueryParameter("tag", tag) else addQueryParameter("q", query.trim()) }
                .build()
            return MangasPage(parseCards(client.get(url, Fetch.DOCUMENT).asJsoup(), ".cb-story-grid"), false)
        }
        if (filters.firstInstanceOrNull<ListFilter>()?.completed == true) {
            val url = "$baseUrl/da-hoan".toHttpUrl().newBuilder().addQueryParameter("completed_page", page.toString()).build()
            return getMangaList(url, "#completed-stories")
        }
        return getPopularMangaList(page)
    }

    private suspend fun getMangaList(url: HttpUrl, section: String): MangasPage {
        val document = client.get(url, Fetch.DOCUMENT).asJsoup()
        // Pages past the last one show the last one again, without a next link
        return MangasPage(parseCards(document, section), document.selectFirst("$section a.cb-pagination__arrow[aria-label=Trang tiếp theo]") != null)
    }

    private fun parseCards(document: Document, container: String) = document.select("$container article.cb-story-card").map { card ->
        val link = card.selectFirst("h3 a")!!
        SManga(
            url = link.absUrl("href").toHttpUrl().pathSegments.last(),
            title = link.text(),
            thumbnailUrl = card.selectFirst("img.cb-story-cover__img")?.absUrl("src"),
        )
    }

    override suspend fun getMangaByUrl(url: HttpUrl): SManga? {
        if (url.host.removePrefix("www.") != baseUrl.toHttpUrl().host) return null
        val segments = url.pathSegments.filter { it.isNotEmpty() }
        if (segments.size != 2 || segments[0] != "truyen-tranh") return null
        // Chapter pages are named after their story: <story>-chap-<n>.html
        val slug = segments[1].takeIf { !it.endsWith(".html") }
            ?: client.get(url, Fetch.DOCUMENT).asJsoup().selectFirst(".cb-reader-nav__story")?.absUrl("href")?.toHttpUrl()?.pathSegments?.last()
            ?: return null
        return getMangaUpdate(SManga(url = slug, title = ""), emptyList(), fetchDetails = true, fetchChapters = false).manga()
    }

    // Details and chapters come from the story's page
    override suspend fun getMangaUpdate(
        manga: SManga,
        chapters: List<SChapter>,
        fetchDetails: Boolean,
        fetchChapters: Boolean,
    ): SMangaUpdate {
        val document = client.get(getMangaUrl(manga), Fetch.DOCUMENT).asJsoup()
        return SMangaUpdate(parseDetails(manga, document), parseChapters(document))
    }

    private fun parseDetails(manga: SManga, document: Document): SManga {
        val info = document.selectFirst(".cb-detail-info")!!
        val group = info.selectFirst(".cb-detail-team-link span")?.text()
        return SManga(
            url = manga.url,
            title = info.selectFirst("h1")!!.text(),
            thumbnailUrl = document.selectFirst("img.cb-detail-cover__img")?.absUrl("src"),
            author = info.field("Tác giả"),
            genres = document.select(".cb-detail-extra .cb-tag-row a.cb-tag").map { it.text() },
            status = when (info.field("Tình trạng")?.lowercase()) {
                "hoàn thành" -> SManga.Status.COMPLETED
                "ngang raw" -> SManga.Status.ONGOING
                else -> SManga.Status.UNKNOWN
            },
            description = MarkdownDescription.Builder()
                .description(document.selectFirst(".cb-story-summary__content"))
                .field("Nhóm dịch", group)
                .altTitles(listOfNotNull(info.field("Tên khác")), "Tên khác")
                .build(),
        )
    }

    private fun Element.field(label: String) = select("> p").firstNotNullOfOrNull { p ->
        p.text().takeIf { it.startsWith("$label:") }?.removePrefix("$label:")?.trim()?.takeIf { it.isNotEmpty() }
    }

    // The list is newest first
    private fun parseChapters(document: Document) = document.select(".cb-chapter-list a.cb-chapter-row").map { row ->
        SChapter(
            url = row.absUrl("href").toHttpUrl().pathSegments.last().removeSuffix(".html"),
            name = row.selectFirst(".cb-chapter-meta strong")!!.text(),
            chapterNumber = row.attr("data-chapter-order").toFloatOrNull() ?: -1f,
            thumbnail = row.selectFirst(".cb-chapter-thumb img")?.absUrl("src")?.let { SChapter.Thumbnail(it) },
        )
    }

    override suspend fun getPageList(chapter: SChapter): List<Page> = client.get(getChapterUrl(chapter), Fetch.DOCUMENT).asJsoup()
        .select(".cb-reader-content img")
        .mapIndexed { index, img -> Page(index, imageUrl = img.absUrl("src")) }

    override fun getMangaUrl(manga: SManga) = "$baseUrl/truyen-tranh/${manga.url}"

    override fun getChapterUrl(chapter: SChapter) = "$baseUrl/truyen-tranh/${chapter.url}.html"

    override fun getFilterList(data: JsonElement?): FilterList = getFilters()
}
