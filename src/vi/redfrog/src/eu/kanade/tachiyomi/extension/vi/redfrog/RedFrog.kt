package eu.kanade.tachiyomi.extension.vi.redfrog

import androidx.preference.EditTextPreference
import androidx.preference.PreferenceScreen
import eu.kanade.tachiyomi.source.ConfigurableSource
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
import keiyoushi.utils.getPreferencesLazy
import keiyoushi.utils.parseAs
import keiyoushi.utils.stringOrNull
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.jsoup.nodes.Document
import java.io.IOException

@Source
abstract class RedFrog :
    KeiSource(),
    ConfigurableSource {

    private val preferences by getPreferencesLazy()

    // The site only lists its series on catalog pages, without dates
    override val supportsLatest = false

    override suspend fun getPopularMangaList(page: Int): MangasPage {
        val catalog = Catalog.entries[page - 1]
        return MangasPage(getCatalog(catalog), page < Catalog.entries.size)
    }

    override suspend fun getLatestMangaList(page: Int): MangasPage = throw UnsupportedOperationException()

    // The site has no search for series: the catalogs are filtered by title
    override suspend fun getSearchMangaList(page: Int, query: String, filters: FilterList): MangasPage {
        val catalog = filters.firstInstanceOrNull<CatalogFilter>()?.catalog
        if (catalog != null && query.isBlank()) return MangasPage(getCatalog(catalog), false)
        val mangas = (catalog?.let(::listOf) ?: Catalog.entries)
            .flatMap { getCatalog(it) }
            .distinctBy { it.url }
            .filter { it.title.contains(query.trim(), ignoreCase = true) }
        return MangasPage(mangas, false)
    }

    // A catalog page links each series' cover to the series' post
    private suspend fun getCatalog(catalog: Catalog): List<SManga> {
        val url = apiUrl("pages").newBuilder()
            .addQueryParameter("slug", catalog.slug)
            .addQueryParameter("_fields", "id,content")
            .build()
        val document = client.get(url, Fetch.XHR).parseAs<List<PostDto>>().first().content!!.rendered.asJsoup(baseUrl)
        val covers = document.select("a:has(img)").mapNotNull { link ->
            link.absUrl("href").toPostRef()?.let { it to link.selectFirst("img")!!.absUrl("src") }
        }.distinctBy { it.first }
        val posts = getPosts(covers.map { it.first })
        return covers.mapNotNull { (ref, cover) ->
            val post = posts[ref] ?: return@mapNotNull null
            SManga(
                url = post.id.toString(),
                title = post.name,
                thumbnailUrl = cover,
                memo = buildJsonObject { put("catalog", catalog.slug) },
            )
        }
    }

    override suspend fun getMangaByUrl(url: HttpUrl): SManga? {
        val ref = url.toString().toPostRef() ?: return null
        val post = getPosts(listOf(ref))[ref] ?: return null
        return getMangaUpdate(SManga(url = post.id.toString(), title = post.name), emptyList(), fetchDetails = true, fetchChapters = false).manga()
    }

    // Details and the table of contents are both in the series' post
    override suspend fun getMangaUpdate(
        manga: SManga,
        chapters: List<SChapter>,
        fetchDetails: Boolean,
        fetchChapters: Boolean,
    ): SMangaUpdate {
        val post = getPost(manga.url)
        val document = post.content!!.rendered.asJsoup(baseUrl)
        return SMangaUpdate(parseDetails(manga, post, document), parseChapters(post, document))
    }

    private fun parseDetails(manga: SManga, post: PostDto, document: Document) = SManga(
        url = manga.url,
        title = post.name,
        thumbnailUrl = manga.thumbnailUrl ?: document.selectFirst("img")?.absUrl("src"),
        author = document.info("Tác giả"),
        genres = document.info("Thể loại")?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty(),
        status = Catalog.entries.firstOrNull { it.slug == manga.memo["catalog"]?.stringOrNull }?.status ?: SManga.Status.UNKNOWN,
        description = MarkdownDescription.Builder()
            .description(document.info("Nội dung"))
            .altTitles(listOfNotNull(document.info("Tên khác")), "Tên khác")
            .build(),
        memo = manga.memo,
    )

    // The info box lays out each field as a label div followed by its value div
    private fun Document.info(label: String) = select("div").firstOrNull { it.ownText() == "$label:" }
        ?.nextElementSibling()
        ?.text()
        ?.takeIf { it.isNotBlank() }

    // The table of contents links the chapters' posts, oldest first
    private suspend fun parseChapters(post: PostDto, document: Document): List<SChapter> {
        val refs = document.select("a[href]")
            .mapNotNull { it.absUrl("href").toPostRef() }
            .distinct()
            .filter { it != post.slug && it != post.id.toString() }
        val posts = getPosts(refs)
        return refs.mapNotNull { posts[it]?.toSChapter() }.reversed()
    }

    override suspend fun getPageList(chapter: SChapter): List<Page> {
        val password = preferences.getString(PASSWORD_PREF, null)?.trim().orEmpty()
        val url = apiUrl("posts/${chapter.url}").newBuilder()
            .addQueryParameter("_fields", "id,content")
            .apply { if (password.isNotEmpty()) addQueryParameter("password", password) }
            .build()
        val response = client.get(url, Fetch.XHR, ensureSuccess = false)
        if (response.code == 403) {
            response.close()
            throw IOException("Sai mật khẩu, hãy sửa trong cài đặt của extension")
        }
        val content = response.parseAs<PostDto>().content!!
        if (content.isProtected && content.rendered.isBlank()) {
            throw IOException("Chương này có mật khẩu, hãy nhập trong cài đặt của extension")
        }
        return content.rendered.asJsoup(baseUrl).select("img")
            .mapIndexed { index, img -> Page(index, imageUrl = img.absUrl("src")) }
    }

    override fun getMangaUrl(manga: SManga) = "$baseUrl/?p=${manga.url}"

    override fun getChapterUrl(chapter: SChapter) = "$baseUrl/?p=${chapter.url}"

    override fun getFilterList(data: JsonElement?): FilterList = getFilters()

    override fun setupPreferenceScreen(screen: PreferenceScreen) {
        EditTextPreference(screen.context).apply {
            key = PASSWORD_PREF
            title = "Mật khẩu"
            summary = "Mật khẩu của nhóm để đọc các chương bị khoá"
            dialogTitle = "Mật khẩu"
        }.also(screen::addPreference)
    }

    // A post's link is /yyyy/mm/dd/<slug>/; some posts are linked by their id in place of the slug
    private fun String.toPostRef(): String? {
        val url = toHttpUrlOrNull() ?: return null
        if (url.host != baseUrl.toHttpUrl().host) return null
        val segments = url.encodedPathSegments.filter { it.isNotEmpty() }
        if (segments.size != 4 || !segments.take(3).all { part -> part.all(Char::isDigit) }) return null
        // The API gives non-ASCII slugs percent-encoded in lowercase
        return segments[3].lowercase()
    }

    private suspend fun getPost(id: String): PostDto {
        val url = apiUrl("posts/$id").newBuilder()
            .addQueryParameter("_fields", "id,slug,title,content")
            .build()
        return client.get(url, Fetch.XHR).parseAs()
    }

    // Looks posts up by slug or id, keyed by the reference they were asked for
    private suspend fun getPosts(refs: List<String>): Map<String, PostDto> {
        val (ids, slugs) = refs.distinct().partition { ref -> ref.all(Char::isDigit) }
        val byId = ids.chunked(PER_PAGE).flatMap { queryPosts("include", it) }.associateBy { it.id.toString() }
        val bySlug = slugs.chunked(PER_PAGE).flatMap { queryPosts("slug", it) }.associateBy { it.slug }
        return byId + bySlug
    }

    private suspend fun queryPosts(parameter: String, values: List<String>): List<PostDto> {
        val url = apiUrl("posts").newBuilder()
            .addEncodedQueryParameter(parameter, values.joinToString(","))
            .addQueryParameter("per_page", PER_PAGE.toString())
            .addQueryParameter("_fields", "id,slug,title,date_gmt,content.protected")
            .build()
        return client.get(url, Fetch.XHR).parseAs()
    }

    // WordPress.com serves the blog's REST API from its own host
    private fun apiUrl(path: String) = "https://public-api.wordpress.com/wp/v2/sites/${baseUrl.toHttpUrl().host}/$path".toHttpUrl()

    companion object {
        private const val PASSWORD_PREF = "password"
        private const val PER_PAGE = 100
    }
}
