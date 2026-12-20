package eu.kanade.tachiyomi.extension.vi.redfrog

import keiyoushi.source.model.SChapter
import keiyoushi.utils.tryParseDateTime
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import org.jsoup.parser.Parser
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

@Serializable
class PostDto(
    val id: Int,
    val slug: String = "",
    private val title: RenderedDto?,
    @SerialName("date_gmt") private val dateGmt: String?,
    val content: ContentDto?,
) {
    val name get() = Parser.unescapeEntities(title!!.rendered, false).replace('\u00a0', ' ').trim()

    fun toSChapter() = SChapter(
        url = id.toString(),
        name = if (content?.isProtected == true) "🔒 $name" else name,
        dateUpload = DateTimeFormatter.ISO_LOCAL_DATE_TIME.tryParseDateTime(dateGmt, ZoneOffset.UTC),
    )
}

@Serializable
class ContentDto(
    val rendered: String = "",
    @SerialName("protected") val isProtected: Boolean = false,
)

@Serializable
class RenderedDto(val rendered: String)
