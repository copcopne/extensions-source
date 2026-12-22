package eu.kanade.tachiyomi.extension.vi.thewaywewere

import keiyoushi.source.model.SManga
import keiyoushi.utils.tryParseDateTime
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import org.jsoup.parser.Parser
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

@Serializable
class PostDto(
    val id: Int,
    val slug: String,
    private val title: RenderedDto?,
    @SerialName("date_gmt") private val dateGmt: String?,
    val categories: List<Int> = emptyList(),
    val content: ContentDto?,
    @SerialName("_embedded") private val embedded: EmbeddedDto?,
) {
    val name get() = Parser.unescapeEntities(title!!.rendered, false).replace('\u00a0', ' ').trim()

    val date get() = DateTimeFormatter.ISO_LOCAL_DATE_TIME.tryParseDateTime(dateGmt, ZoneOffset.UTC)

    val cover get() = embedded?.featuredMedia?.firstOrNull()?.sourceUrl

    fun toSManga() = SManga(url = id.toString(), title = name, thumbnailUrl = cover)
}

@Serializable
class ContentDto(
    val rendered: String = "",
    @SerialName("protected") val isProtected: Boolean = false,
)

@Serializable
class RenderedDto(val rendered: String)

@Serializable
class EmbeddedDto(@SerialName("wp:featuredmedia") val featuredMedia: List<MediaDto> = emptyList())

@Serializable
class MediaDto(@SerialName("source_url") val sourceUrl: String)
