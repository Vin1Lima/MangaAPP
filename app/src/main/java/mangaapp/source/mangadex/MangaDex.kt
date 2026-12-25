package mangaapp.source.mangadex

import eu.kanade.tachiyomi.BuildConfig
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.POST
import eu.kanade.tachiyomi.network.awaitSuccess
import eu.kanade.tachiyomi.network.interceptor.rateLimitHost
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.MangasPage
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.model.SMangaUpdate
import eu.kanade.tachiyomi.source.online.HttpSource
import mangaapp.search.AdultSearch
import mangaapp.search.KnownWork
import mangaapp.search.TitleCatalogue
import okhttp3.CacheControl
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Headers
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import kotlin.time.Duration.Companion.minutes

/**
 * MangaDex, built into the app. Name, language and addresses match the MangaDex extension, so both share the same
 * source id and an installed extension takes over without breaking the library.
 */
internal class MangaDex(
    override val lang: String,
    private val apiLanguage: String,
    private val http: MangaDexHttp,
) : HttpSource(), TitleCatalogue, AdultSearch {

    override val name = "MangaDex"
    override val baseUrl = "https://mangadex.org"
    override val supportsLatest = true
    override val client: OkHttpClient get() = http.client

    private val requests = MangaDexRequests(apiLanguage)
    private val parser = MangaDexParser(apiLanguage)

    override fun headersBuilder(): Headers.Builder = http.headers.newBuilder()

    override fun getFilterList(): FilterList = mangaDexFilters(portuguese = apiLanguage.startsWith("pt"))

    override fun getAdultFilterList(): FilterList = mangaDexAdultFilters(portuguese = apiLanguage.startsWith("pt"))

    override suspend fun getPopularManga(page: Int): MangasPage = parser.mangaList(fetch(requests.popular(page)))

    override suspend fun getSearchManga(page: Int, query: String, filters: FilterList): MangasPage =
        parser.mangaList(fetch(requests.search(page, query, filters)))

    override suspend fun findWorks(query: String, includesAdult: Boolean): List<KnownWork> {
        val popular = parser.knownWorks(fetch(requests.titles(query, order = "followedCount", includesAdult)))
        if (!popular.hasNextPage) return popular.works
        // The name is so common that the work searched may not be among the popular ones
        val relevant = parser.knownWorks(fetch(requests.titles(query, order = "relevance", includesAdult)))
        return (popular.works + relevant.works).distinctBy { it.id }
    }

    override suspend fun getLatestUpdates(page: Int): MangasPage {
        val (ids, hasNextPage) = parser.latestMangaIds(fetch(requests.latestChapters(page)))
        if (ids.isEmpty()) return MangasPage(emptyList(), false)
        val mangas = parser.mangaList(fetch(requests.mangasById(ids))).mangas.associateBy { it.url }
        return MangasPage(ids.mapNotNull { mangas["/manga/$it"] }, hasNextPage)
    }

    override suspend fun getMangaUpdate(
        manga: SManga,
        chapters: List<SChapter>,
        fetchDetails: Boolean,
        fetchChapters: Boolean,
    ): SMangaUpdate = SMangaUpdate(
        manga = if (fetchDetails) parser.mangaDetails(fetch(requests.details(manga.url.id()))) else manga,
        chapters = if (fetchChapters) fetchAllChapters(manga.url.id()) else chapters,
    )

    private suspend fun fetchAllChapters(mangaId: String): List<SChapter> = buildList {
        var offset = 0
        do {
            val feed = parser.chapterFeed(fetch(requests.chapters(mangaId, offset)))
            addAll(feed.chapters)
            offset += MangaDexRequests.FEED_PAGE_SIZE
        } while (feed.hasNextPage)
    }

    override suspend fun getPageList(chapter: SChapter): List<Page> {
        val chapterId = chapter.url.id()
        val request = GET(requests.imageServer(chapterId), headers, CacheControl.FORCE_NETWORK)
        val body = http.serverClient.newCall(request).awaitSuccess().use { it.body.string() }
        val (server, pages) = parser.pages(chapterId, body)
        http.servers.put(chapterId, server)
        return pages
    }

    override fun imageRequest(page: Page): Request {
        val chapterId = parser.chapterId(page)
        val image = AtHomeImage(chapterId, page.imageUrl!!, http.servers.get(chapterId))
        return GET(image.url, headers).newBuilder().tag(AtHomeImage::class.java, image).build()
    }

    override fun getMangaUrl(manga: SManga): String = "$baseUrl/title/${manga.url.id()}"

    override fun getChapterUrl(chapter: SChapter): String = "$baseUrl${chapter.url}"

    private suspend fun fetch(url: HttpUrl): String =
        client.newCall(GET(url, headers)).awaitSuccess().use { it.body.string() }

    private fun String.id() = substringAfterLast('/')
}

/** Network pieces shared by every language, so the request limit applies to the app as a whole. */
internal class MangaDexHttp(private val network: NetworkHelper) {

    // MangaDex requires an honest User-Agent
    val headers: Headers = Headers.headersOf("User-Agent", "MangaAPP/${BuildConfig.VERSION_NAME} (Android)")

    val servers = AtHomeServers { chapterId ->
        val url = MangaDexRequests("").imageServer(chapterId)
        serverClient.newCall(GET(url, headers, CacheControl.FORCE_NETWORK)).execute().use { response ->
            if (!response.isSuccessful) throw IOException("MangaDex: HTTP ${response.code}")
            MangaDexParser("").imageServer(response.body.string())
        }
    }

    val client: OkHttpClient by lazy {
        network.client.newBuilder()
            .addInterceptor(AtHomeInterceptor(servers, ::sendReport))
            .rateLimitHost(MangaDexRequests.API_URL, permits = 4)
            .build()
    }

    /** For the address that gives image servers, which has a lower limit of 40 requests per minute. */
    val serverClient: OkHttpClient by lazy {
        client.newBuilder().rateLimitHost(MangaDexRequests.API_URL, permits = 40, period = 1.minutes).build()
    }

    private fun sendReport(report: AtHomeReport) {
        val body = MangaDexParser.json.encodeToString(report).toByteArray().toRequestBody(JSON_TYPE)
        network.client.newCall(POST(REPORT_URL, headers, body)).enqueue(
            object : Callback {
                // Only helps MangaDex pick servers, so a lost report doesn't matter to the reader
                override fun onFailure(call: Call, e: IOException) = Unit
                override fun onResponse(call: Call, response: Response) = response.close()
            },
        )
    }

    private companion object {
        const val REPORT_URL = "https://api.mangadex.network/report"
        val JSON_TYPE = "application/json".toMediaType()
    }
}

internal fun mangaDexSources(http: MangaDexHttp): List<MangaDex> = listOf(
    MangaDex(lang = "pt-BR", apiLanguage = "pt-br", http = http),
    MangaDex(lang = "en", apiLanguage = "en", http = http),
)
