package eu.kanade.tachiyomi.extension.vi.crescentmoon

import eu.kanade.tachiyomi.source.model.Filter

class SearchFilter(private val data: FilterDto) :
    Filter.Select<String>(
        data.name,
        data.options.map { it.name }.toTypedArray(),
    ) {
    val parameter get() = data.parameter
    val value get() = data.options[state].value
}
