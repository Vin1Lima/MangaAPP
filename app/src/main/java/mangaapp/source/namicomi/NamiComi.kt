package mangaapp.source.namicomi

import eu.kanade.tachiyomi.source.model.SChapter
import mangaapp.source.mangadex.MangaDexHttp
import mangaapp.source.officialsite.HIGHEST_FIRST
import mangaapp.source.officialsite.OfficialSiteParser
import mangaapp.source.officialsite.OfficialSiteRequests
import mangaapp.source.officialsite.OfficialSiteSource
import mangaapp.source.officialsite.chapterEntries
import mangaapp.source.officialsite.onSite

/**
 * Comics published on NamiComi by their creators, in Portuguese. The terms of the site don't allow apps to query it,
 * so only what MangaDex lists is shown.
 */
internal class NamiComi(http: MangaDexHttp) : OfficialSiteSource(
    http = http,
    requests = OfficialSiteRequests(
        group = "9771ebfe-204f-41f9-8ff5-0f9e0ba38009",
        // Single stories have no chapter number
        openingChapters = listOf("none", "1", "2"),
    ),
    parser = NamiComiParser(),
) {
    override val name = NAME
    override val id = ID
    override val baseUrl = "https://$HOST"

    companion object {
        const val NAME = "NamiComi"
        const val HOST = "namicomi.com"

        /** Not the usual value for this name: the NamiComi extension has it and uses other addresses. */
        const val ID = 3695863587046447759L
    }
}

internal class NamiComiParser : OfficialSiteParser {

    override fun readableChapters(responses: List<String>, mangaId: String, status: Int): List<SChapter> =
        chapterEntries(responses)
            .onSite(NamiComi.NAME, NamiComi.HOST) { address ->
                CHAPTER_PATH.matchEntire(address.encodedPath)?.let { "/pt-br/chapter/${it.groupValues[1]}" }
            }
            .sortedWith(HIGHEST_FIRST)

    private companion object {
        val CHAPTER_PATH = Regex("/(?:c|[a-z-]+/chapter)/(\\w+)")
    }
}
