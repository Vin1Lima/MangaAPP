package mangaapp.source.mangaplus

import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.awaitSuccess
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.MangasPage
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.model.SMangaUpdate
import eu.kanade.tachiyomi.source.online.HttpSource
import mangaapp.source.mangadex.MangaDexHttp
import mangaapp.source.mangadex.MangaDexParser
import okhttp3.Headers
import okhttp3.HttpUrl
import okhttp3.OkHttpClient

/**
 * Official releases of MANGA Plus in Portuguese. Only the catalogue is shown in the app: chapters open in the reader
 * of the MANGA Plus site, see [isReadOnSite].
 */
internal class MangaPlus(private val http: MangaDexHttp) : HttpSource() {

    override val name = NAME
    override val lang = "pt-BR"
    override val id = ID
    override val baseUrl = "https://${MangaPlusParser.HOST}"
    override val supportsLatest = true
    override val client: OkHttpClient get() = http.client

    private val requests = MangaPlusRequests()
    private val parser = MangaPlusParser()
    private val mangaDex = MangaDexParser("pt-br")

    // Data and covers come from MangaDex, which requires an honest User-Agent
    override fun headersBuilder(): Headers.Builder = http.headers.newBuilder()

    override suspend fun getPopularManga(page: Int): MangasPage = titles(requests.catalogue(page))

    override suspend fun getSearchManga(page: Int, query: String, filters: FilterList): MangasPage =
        titles(requests.catalogue(page), query)

    override suspend fun getLatestUpdates(page: Int): MangasPage {
        val (ids, hasNextPage) = mangaDex.latestMangaIds(fetch(requests.latest(page)))
        val mangas = titles(ids).associateBy { it.url }
        return MangasPage(ids.mapNotNull { mangas["/manga/$it"] }, hasNextPage)
    }

    override suspend fun getMangaUpdate(
        manga: SManga,
        chapters: List<SChapter>,
        fetchDetails: Boolean,
        fetchChapters: Boolean,
    ): SMangaUpdate {
        val mangaId = manga.url.substringAfterLast('/')
        val details = if (fetchDetails) {
            titles(listOf(mangaId)).single().apply { initialized = true }
        } else {
            manga
        }
        return SMangaUpdate(
            manga = details,
            chapters = if (fetchChapters) {
                parser.readableChapters(chapterPages(mangaId), mangaId, details.status)
            } else {
                chapters
            },
        )
    }

    override suspend fun getPageList(chapter: SChapter): List<Page> =
        throw UnsupportedOperationException("Este capítulo só pode ser lido no site do MANGA Plus")

    override fun getMangaUrl(manga: SManga): String = "https://mangadex.org/title/${manga.url.substringAfterLast('/')}"

    override fun getChapterUrl(chapter: SChapter): String = "$baseUrl${chapter.url}"

    private suspend fun titles(source: HttpUrl, query: String = ""): MangasPage {
        val (ids, hasNextPage) = mangaDex.latestMangaIds(fetch(source))
        return MangasPage(titles(ids, query), hasNextPage)
    }

    private suspend fun titles(ids: List<String>, query: String = ""): List<SManga> {
        // Without ids the API would answer with every manga it has
        if (ids.isEmpty()) return emptyList()
        return mangaDex.mangaList(fetch(requests.mangas(ids, query))).mangas
    }

    private suspend fun chapterPages(mangaId: String): List<String> = buildList {
        var offset = 0
        do {
            val body = fetch(requests.chapters(mangaId, offset))
            add(body)
            offset += MangaPlusRequests.PAGE_SIZE
        } while (mangaDex.chapterFeed(body).hasNextPage)
    }

    private suspend fun fetch(url: HttpUrl): String =
        client.newCall(GET(url, headers)).awaitSuccess().use { it.body.string() }

    companion object {
        const val NAME = "MANGA Plus"

        /** Same value [generateId] gives for this name and language. Fixed so screens can check it without the source. */
        const val ID = 5635272970054125079L
    }
}

/** Whether chapters of this source open on its site, which also means they can't be downloaded. */
fun isReadOnSite(sourceId: Long): Boolean = sourceId == MangaPlus.ID
