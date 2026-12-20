package eu.kanade.tachiyomi.extension.vi.mangadm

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
import keiyoushi.utils.array
import keiyoushi.utils.asJsoup
import keiyoushi.utils.firstInstanceOrNull
import keiyoushi.utils.string
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.putJsonArray
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element

@Source
abstract class MangaDM : KeiSource() {

    // The home page already lists the series by their latest update
    override val supportsLatest = false

    override suspend fun getPopularMangaList(page: Int) = MangasPage(getCatalog(Catalog.HOME), false)

    override suspend fun getLatestMangaList(page: Int): MangasPage = throw UnsupportedOperationException()

    // The site's search only finds chapter posts: the catalogs are filtered by title
    override suspend fun getSearchMangaList(page: Int, query: String, filters: FilterList): MangasPage {
        val catalog = filters.firstInstanceOrNull<CatalogFilter>()?.catalog ?: Catalog.HOME
        if (query.isBlank()) return MangasPage(getCatalog(catalog), false)
        val mangas = Catalog.entries
            .flatMap { getCatalog(it) }
            .distinctBy { it.url }
            .filter { it.title.contains(query.trim(), ignoreCase = true) }
        return MangasPage(mangas, false)
    }

    // Each series is a cover with its title linked in the caption
    private suspend fun getCatalog(catalog: Catalog): List<SManga> = client.get("$baseUrl/${catalog.path}", Fetch.DOCUMENT).asJsoup()
        .select(".entry-content figure:not(.wp-block-gallery):has(img):has(figcaption a[href])")
        .mapNotNull { figure ->
            val link = figure.selectFirst("figcaption a[href]")!!
            SManga(
                url = link.absUrl("href").toPostSlug() ?: return@mapNotNull null,
                title = link.text(),
                thumbnailUrl = figure.selectFirst("img")?.absUrl("src"),
            )
        }
        .distinctBy { it.url }

    override suspend fun getMangaByUrl(url: HttpUrl): SManga? {
        val slug = url.toString().toPostSlug() ?: return null
        return getMangaUpdate(SManga(url = slug, title = ""), emptyList(), fetchDetails = true, fetchChapters = false).manga()
    }

    // Details and the chapter links are both in the series' post
    override suspend fun getMangaUpdate(
        manga: SManga,
        chapters: List<SChapter>,
        fetchDetails: Boolean,
        fetchChapters: Boolean,
    ): SMangaUpdate {
        val document = client.get(getMangaUrl(manga), Fetch.DOCUMENT).asJsoup()
        return SMangaUpdate(parseDetails(manga, document), parseChapters(manga, document))
    }

    private fun parseDetails(manga: SManga, document: Document): SManga {
        val content = document.selectFirst(".entry-content")!!
        // The fields are paragraphs led by a bold label, before the chapter list's separator
        val paragraphs = content.select("> p").takeWhile { p -> p.previousElementSiblings().none { it.normalName() == "hr" } }
        val fields = paragraphs.mapNotNull { p ->
            val label = p.selectFirst("> strong")?.text()?.removeSuffix(":")?.trim() ?: return@mapNotNull null
            label to p.ownText()
        }.toMap()
        return SManga(
            url = manga.url,
            title = document.selectFirst("h1.entry-title")!!.text(),
            thumbnailUrl = manga.thumbnailUrl ?: content.selectFirst("img")?.absUrl("src"),
            author = fields["Tác giả"]?.takeIf { it.isNotEmpty() },
            genres = (fields["Thể loại"] ?: fields["Nhãn"])?.split(",")?.map { it.trim().removeSuffix(".") }?.filter { it.isNotEmpty() }.orEmpty(),
            description = MarkdownDescription.Builder()
                .description(paragraphs.filter { it.isDescription() }.joinToString("\n\n") { it.wholeText().trim() }.removePrefix("Giới thiệu:").trim())
                .build(),
        )
    }

    private fun Element.isDescription(): Boolean {
        val label = selectFirst("> strong")?.text()?.removeSuffix(":")?.trim()
        return label == null || label == "Giới thiệu"
    }

    // Chapters are linked oldest first; a split chapter links its first part as "22" or "22a" and the next ones as "b", "c"...
    private fun parseChapters(manga: SManga, document: Document): List<SChapter> {
        val chapters = mutableListOf<ChapterParts>()
        document.select(".entry-content a[href]")
            .mapNotNull { link ->
                val slug = link.absUrl("href").toPostSlug() ?: return@mapNotNull null
                val text = link.text()
                if (slug == manga.url || text.isEmpty()) null else slug to text
            }
            .distinctBy { it.first }
            .forEach { (slug, text) ->
                val numbered = NUMBER_REGEX.matchEntire(text)
                val number = numbered?.let { fullNumber(it.groupValues[1], slug) }
                val part = numbered?.groupValues?.get(2) ?: text.takeIf { it.length == 1 && it[0].isLetter() }.orEmpty()
                val previous = chapters.lastOrNull()
                // An "a" always starts a chapter: a new season can restart at the number the last one ended on
                if (previous != null && part.isNotEmpty() && part != "a" && (number == null || number == previous.number)) {
                    previous.slugs += slug
                } else {
                    chapters += ChapterParts(number, if (number != null) "Chap $number" else text, mutableListOf(slug))
                }
            }
        return chapters.asReversed().map { chapter ->
            SChapter(
                url = chapter.slugs.first(),
                name = chapter.name,
                memo = buildJsonObject {
                    putJsonArray("parts") { chapter.slugs.forEach { add(it) } }
                },
            )
        }
    }

    private class ChapterParts(val number: String?, val name: String, val slugs: MutableList<String>)

    // Some links cover only one of the two digits, such as "2" for /jinx20
    private fun fullNumber(digits: String, slug: String): String {
        val slugNumber = SLUG_NUMBER_REGEX.find(slug)?.groupValues?.get(1) ?: return digits
        return if (digits.length == 1 && slugNumber.length == 2 && digits in slugNumber) slugNumber else digits
    }

    override suspend fun getPageList(chapter: SChapter): List<Page> {
        // Chapters stored before the parts were merged have no memo
        val parts = chapter.memo["parts"]?.array?.map { it.string } ?: listOf(chapter.url)
        return parts
            .flatMap { client.get("$baseUrl/$it/", Fetch.DOCUMENT).asJsoup().select(".entry-content img") }
            .mapIndexed { index, img -> Page(index, imageUrl = img.absUrl("src")) }
    }

    // Short links (/Slug) and permalinks (/yyyy/mm/dd/slug/) both redirect from /slug/
    override fun getMangaUrl(manga: SManga) = "$baseUrl/${manga.url}/"

    override fun getChapterUrl(chapter: SChapter) = "$baseUrl/${chapter.url}/"

    override fun getFilterList(data: JsonElement?): FilterList = getFilters()

    private fun String.toPostSlug(): String? {
        val url = toHttpUrlOrNull() ?: return null
        // Some chapters are still linked on the former domain, which only differs by its TLD
        if (url.host.substringBeforeLast('.') != baseUrl.toHttpUrl().host.substringBeforeLast('.')) return null
        val segments = url.pathSegments.filter { it.isNotEmpty() }
        val isPermalink = segments.size == 4 && segments.take(3).all { part -> part.all(Char::isDigit) }
        if (segments.size != 1 && !isPermalink) return null
        return segments.last().lowercase()
    }

    companion object {
        private val NUMBER_REGEX = Regex("""(\d+(?:\.\d+)?)([a-z]?)""")
        private val SLUG_NUMBER_REGEX = Regex("""(\d+)[a-z]?$""")
    }
}
