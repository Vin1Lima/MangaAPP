package mangaapp.source.mangaplus

import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import mangaapp.source.officialsite.HIGHEST_FIRST
import mangaapp.source.officialsite.OfficialSiteParser
import mangaapp.source.officialsite.chapterEntries
import mangaapp.source.officialsite.onSite

/** Finds the chapters that can be read for free on MANGA Plus. Has no network or Android code. */
internal class MangaPlusParser : OfficialSiteParser {

    /**
     * MangaDex keeps listing chapters after MANGA Plus takes them down, so this applies the rule shown on the site:
     * the first three chapters stay, and ongoing series also have the latest three.
     */
    override fun readableChapters(responses: List<String>, mangaId: String, status: Int): List<SChapter> {
        val all = chapterEntries(responses)
        // Taken before looking at links: when a first chapter has none, a later one must not take its place
        val firstNumbers = all.mapNotNull { it.attributes.chapter?.toFloatOrNull() }.distinct().sorted()
            .take(OPEN_CHAPTERS)

        val linked = all.onSite(MangaPlus.NAME, HOST) { it.encodedPath.takeIf(VIEWER_PATH::matches) }
            .sortedWith(NEWEST_FIRST)
        if (mangaId in FULLY_OPEN) return linked.sortedWith(HIGHEST_FIRST)

        val latest = if (status == SManga.COMPLETED) emptyList() else linked.take(OPEN_CHAPTERS)
        val first = linked.filter { it.chapter_number in firstNumbers }.distinctBy { it.chapter_number }
        return (latest + first).distinctBy { it.url }.sortedWith(HIGHEST_FIRST)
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
    }
}
