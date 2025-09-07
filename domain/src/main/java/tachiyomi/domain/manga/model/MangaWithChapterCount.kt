package tachiyomi.domain.manga.model

import androidx.compose.runtime.Immutable

@Immutable
data class MangaWithChapterCount(
    val manga: Manga,
    val chapterCount: Long,
)
