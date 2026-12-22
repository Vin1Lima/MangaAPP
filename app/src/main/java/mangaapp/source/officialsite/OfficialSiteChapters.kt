package mangaapp.source.officialsite

import eu.kanade.tachiyomi.source.model.SChapter
import mangaapp.source.mangadex.ChapterDto
import mangaapp.source.mangadex.ListDto
import mangaapp.source.mangadex.MangaDexParser
import mangaapp.source.mangaplus.MangaPlus
import mangaapp.source.namicomi.NamiComi
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Picks the chapters of a series that can be read on an official site. */
internal fun interface OfficialSiteParser {
    /**
     * @param responses every page of the chapter list of the series.
     * @param status status of the series, one of the SManga constants.
     */
    fun readableChapters(responses: List<String>, mangaId: String, status: Int): List<SChapter>
}

/** Whether chapters of this source open on its site, which also means they can't be downloaded. */
fun isReadOnSite(sourceId: Long): Boolean = sourceId == MangaPlus.ID || sourceId == NamiComi.ID

internal fun chapterEntries(responses: List<String>): List<ChapterDto> =
    responses.flatMap { MangaDexParser.json.decodeFromString<ListDto<ChapterDto>>(it).data }

/**
 * The chapters that have an address on the site, each one once.
 *
 * @param path gives the path of the reader for the address of a chapter, or null when it isn't one.
 */
internal fun List<ChapterDto>.onSite(siteName: String, host: String, path: (HttpUrl) -> String?): List<SChapter> =
    mapNotNull { dto ->
        dto.attributes.externalUrl?.toHttpUrlOrNull()?.takeIf { it.host == host }?.let(path)?.let { chapterPath ->
            mangaDex.chapter(dto).apply {
                url = chapterPath
                scanlator = siteName
            }
        }
    }.distinctBy { it.url }

internal val HIGHEST_FIRST = compareByDescending(SChapter::chapter_number).thenByDescending(SChapter::date_upload)

private val mangaDex = MangaDexParser("pt-br")
