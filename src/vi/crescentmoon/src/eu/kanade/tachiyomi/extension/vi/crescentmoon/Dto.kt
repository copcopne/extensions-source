package eu.kanade.tachiyomi.extension.vi.crescentmoon

import kotlinx.serialization.Serializable

@Serializable
class RefreshRequestDto(
    private val slug: String,
    private val chapter: String,
)

@Serializable
class RefreshResponseDto(val pages: List<PageDto>)

@Serializable
class PageDto(
    val id: String,
    val url: String,
)

@Serializable
class FilterDto(
    val name: String,
    val parameter: String,
    val options: List<OptionDto>,
)

@Serializable
class OptionDto(
    val name: String,
    val value: String,
)
