package eu.kanade.tachiyomi.extension.vi.thewaywewere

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
import keiyoushi.utils.parseAs
import kotlinx.serialization.json.JsonElement
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import org.jsoup.nodes.Document
import java.io.IOException

@Source
abstract class TheWayWeWere : KeiSource() {

    // The site ranks nothing: series come latest updated first
    override val supportsLatest = false

    override fun OkHttpClient.Builder.configureClient(): OkHttpClient.Builder = addInterceptor(::fixImageExtension)

    // Some chapters link their pages as .jpg while the uploaded file is a .png (the site's reader shows them broken too)
    private fun fixImageExtension(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val response = chain.proceed(request)
        val url = request.url
        if (response.code != 404 || url.host != "img.${baseUrl.toHttpUrl().host}") return response
        val extension = url.pathSegments.last().substringAfterLast('.', "").lowercase()
        if (extension !in IMAGE_EXTENSIONS) return response
        // The chain takes another request only once the previous response is closed
        var last = response
        for (other in IMAGE_EXTENSIONS - extension) {
            last.close()
            val name = url.pathSegments.last().substringBeforeLast('.') + ".$other"
            last = chain.proceed(request.newBuilder().url(url.newBuilder().setPathSegment(url.pathSize - 1, name).build()).build())
            if (last.isSuccessful) break
        }
        return last
    }

    override suspend fun getPopularMangaList(page: Int) = getSeries(page, SERIES_CATEGORY, null)

    override suspend fun getLatestMangaList(page: Int): MangasPage = throw UnsupportedOperationException()

    override suspend fun getSearchMangaList(page: Int, query: String, filters: FilterList): MangasPage {
        val category = filters.firstInstanceOrNull<StatusFilter>()?.category ?: SERIES_CATEGORY
        return getSeries(page, category, query.trim().takeIf { it.isNotEmpty() })
    }

    // Series are posts in the series categories; their chapters are uncategorized posts
    private suspend fun getSeries(page: Int, category: Int, query: String?): MangasPage {
        val url = apiUrl("posts").newBuilder()
            .addQueryParameter("categories", category.toString())
            .addQueryParameter("orderby", "modified")
            .addQueryParameter("per_page", "24")
            .addQueryParameter("page", page.toString())
            .apply { if (query != null) addQueryParameter("search", query) }
            .addQueryParameter("_embed", "wp:featuredmedia")
            .addQueryParameter("_fields", "id,slug,title,_links.wp:featuredmedia,_embedded")
            .build()
        val response = client.get(url, Fetch.XHR)
        val totalPages = response.header("X-WP-TotalPages")?.toIntOrNull() ?: 1
        // Novels are filed as series too, with text in place of pages
        val mangas = response.parseAs<List<PostDto>>()
            .filterNot { it.name.startsWith("[NOVEL]", ignoreCase = true) }
            .map { it.toSManga() }
        return MangasPage(mangas, page < totalPages)
    }

    override suspend fun getMangaByUrl(url: HttpUrl): SManga? {
        if (url.host.removePrefix("www.") != baseUrl.toHttpUrl().host) return null
        val slug = url.pathSegments.singleOrNull { it.isNotEmpty() } ?: return null
        val post = getPostsBySlug(listOf(slug)).firstOrNull() ?: return null
        if (SERIES_CATEGORY !in post.categories) return null
        return getMangaUpdate(SManga(url = post.id.toString(), title = post.name), emptyList(), fetchDetails = true, fetchChapters = false).manga()
    }

    // Details and the chapter list are both in the series' post
    override suspend fun getMangaUpdate(
        manga: SManga,
        chapters: List<SChapter>,
        fetchDetails: Boolean,
        fetchChapters: Boolean,
    ): SMangaUpdate {
        val url = apiUrl("posts/${manga.url}").newBuilder()
            .addQueryParameter("_embed", "wp:featuredmedia")
            .addQueryParameter("_fields", "id,slug,title,categories,content,_links.wp:featuredmedia,_embedded")
            .build()
        val post = client.get(url, Fetch.XHR).parseAs<PostDto>()
        val document = post.content!!.rendered.asJsoup(baseUrl)
        return SMangaUpdate(parseDetails(manga, post, document), parseChapters(document))
    }

    private fun parseDetails(manga: SManga, post: PostDto, document: Document) = SManga(
        url = manga.url,
        title = post.name,
        thumbnailUrl = post.cover,
        author = document.info("Tác giả"),
        artist = document.info("Họa sĩ"),
        genres = document.select(".manga-info-container .genre-tag").map { it.text() },
        status = when {
            COMPLETED_CATEGORY in post.categories -> SManga.Status.COMPLETED
            ONGOING_CATEGORY in post.categories -> SManga.Status.ONGOING
            else -> SManga.Status.UNKNOWN
        },
        description = MarkdownDescription.Builder()
            .description(document.selectFirst(".glass-body"))
            .altTitles(listOfNotNull(document.info("Tên khác")), "Tên khác")
            .build(),
    )

    private fun Document.info(label: String) = select(".manga-info-container .info-item")
        .firstOrNull { it.selectFirst(".info-label")?.text() == "$label:" }
        ?.selectFirst(".info-value")?.text()
        ?.takeIf { it.isNotEmpty() }

    // The chapter list is oldest first; the posts give the dates and which chapters are locked
    private suspend fun parseChapters(document: Document): List<SChapter> {
        val slugs = document.select(".chapter-grid a.chapter-item[href]")
            .associate { it.absUrl("href").toHttpUrl().pathSegments.first { segment -> segment.isNotEmpty() } to it.text() }
        val posts = getPostsBySlug(slugs.keys.toList()).associateBy { it.slug }
        return slugs.map { (slug, name) ->
            val post = posts[slug]
            SChapter(
                url = slug,
                name = if (post?.content?.isProtected == true) "🔒 $name" else name,
                dateUpload = post?.date ?: 0L,
            )
        }.reversed()
    }

    private suspend fun getPostsBySlug(slugs: List<String>): List<PostDto> = slugs.chunked(100).flatMap { chunk ->
        val url = apiUrl("posts").newBuilder()
            .addQueryParameter("slug", chunk.joinToString(","))
            .addQueryParameter("per_page", "100")
            .addQueryParameter("_fields", "id,slug,title,date_gmt,categories,content.protected")
            .build()
        client.get(url, Fetch.XHR).parseAs<List<PostDto>>()
    }

    // A locked chapter shows its pages once its password is entered in WebView, whose cookie the client shares
    override suspend fun getPageList(chapter: SChapter): List<Page> {
        val content = client.get(getChapterUrl(chapter), Fetch.DOCUMENT).asJsoup().selectFirst(".entry-content")!!
        if (content.selectFirst(".post-password-form") != null) {
            throw IOException("Chương có mật khẩu: mở chương trong WebView và nhập mật khẩu")
        }
        // Lazy-loaded images keep their URL in data-src, next to a copy for browsers without JavaScript
        return content.select("img")
            .map { it.absUrl("data-src").ifEmpty { it.absUrl("src") } }
            .filter { it.startsWith("http") }
            .distinct()
            .mapIndexed { index, url -> Page(index, imageUrl = url) }
    }

    override fun getMangaUrl(manga: SManga) = "$baseUrl/?p=${manga.url}"

    override fun getChapterUrl(chapter: SChapter) = "$baseUrl/${chapter.url}/"

    override fun getFilterList(data: JsonElement?): FilterList = getFilters()

    private fun apiUrl(path: String) = "$baseUrl/wp-json/wp/v2/$path".toHttpUrl()

    companion object {
        private val IMAGE_EXTENSIONS = listOf("png", "jpg", "jpeg", "webp")
    }
}
