package mangaapp.source.mangaplus

import mangaapp.source.mangadex.MangaDexHttp
import mangaapp.source.officialsite.OfficialSiteRequests
import mangaapp.source.officialsite.OfficialSiteSource

/** Official releases of MANGA Plus in Portuguese. */
internal class MangaPlus(http: MangaDexHttp) : OfficialSiteSource(
    http = http,
    requests = OfficialSiteRequests(
        group = "4f1de6a2-f0c5-4ac5-bce5-02c7dbb67deb",
        // Not every series has its first chapter registered as 1
        openingChapters = listOf("1", "2"),
    ),
    parser = MangaPlusParser(),
) {
    override val name = NAME
    override val id = ID
    override val baseUrl = "https://${MangaPlusParser.HOST}"

    companion object {
        const val NAME = "MANGA Plus"

        /** Same value [generateId] gives for this name and language. Fixed so screens can check it without the source. */
        const val ID = 5635272970054125079L
    }
}
