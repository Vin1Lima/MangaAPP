package mangaapp.source.mangaplus

import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import mangaapp.source.mangadex.ChapterDto
import mangaapp.source.mangadex.ListDto
import mangaapp.source.mangadex.MangaDexParser
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Finds the chapters that can be read for free on MANGA Plus. Has no network or Android code. */
internal class MangaPlusParser {

    private val mangaDex = MangaDexParser("pt-br")

    /**
     * MangaDex keeps listing chapters after MANGA Plus takes them down, so this applies the rule shown on the site:
     * the first three chapters stay, and ongoing series also have the latest three.
     *
     * @param responses every page of the chapter list of a series.
     * @param status status of the series, one of the [SManga] constants.
     */
    fun readableChapters(responses: List<String>, mangaId: String, status: Int): List<SChapter> {
        val all = responses.flatMap { MangaDexParser.json.decodeFromString<ListDto<ChapterDto>>(it).data }
        // Taken before looking at links: when a first chapter has none, a later one must not take its place
        val firstNumbers = all.mapNotNull { it.attributes.chapter?.toFloatOrNull() }.distinct().sorted()
            .take(OPEN_CHAPTERS)

        val linked = all.mapNotNull(::officialChapter).distinctBy { it.url }.sortedWith(NEWEST_FIRST)
        if (mangaId in FULLY_OPEN) return linked.sortedWith(HIGHEST_FIRST)

        val latest = if (status == SManga.COMPLETED) emptyList() else linked.take(OPEN_CHAPTERS)
        val first = linked.filter { it.chapter_number in firstNumbers }.distinctBy { it.chapter_number }
        return (latest + first).distinctBy { it.url }.sortedWith(HIGHEST_FIRST)
    }

    private fun officialChapter(dto: ChapterDto): SChapter? {
        val address = dto.attributes.externalUrl?.toHttpUrlOrNull() ?: return null
        if (address.host != HOST || !VIEWER_PATH.matches(address.encodedPath)) return null
        return mangaDex.chapter(dto).apply {
            url = address.encodedPath
            scanlator = MangaPlus.NAME
        }
    }

    companion object {
        const val HOST = "mangaplus.shueisha.co.jp"

        private const val OPEN_CHAPTERS = 3
        private val VIEWER_PATH = Regex("/viewer/\\d+")

        /** Series the site offers from start to end. Nothing in the MangaDex data tells them apart. */
        private val FULLY_OPEN = setOf(
            "a5ee781b-e01f-4da8-90ca-962056cb5435", // MAD
            "59ef045c-0712-4f15-bb54-52bffd87481b", // Hitoner
        )

        private val NEWEST_FIRST = compareByDescending(SChapter::date_upload)
            .thenByDescending(SChapter::chapter_number)
        private val HIGHEST_FIRST = compareByDescending(SChapter::chapter_number)
            .thenByDescending(SChapter::date_upload)
    }
}
