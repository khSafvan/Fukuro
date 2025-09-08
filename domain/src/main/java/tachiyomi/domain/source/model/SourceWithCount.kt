package tachiyomi.domain.source.model

import androidx.compose.runtime.Immutable

@Immutable
data class SourceWithCount(
    val source: Source,
    val count: Long,
) {

    val id: Long
        get() = source.id

    val name: String
        get() = source.name
}
