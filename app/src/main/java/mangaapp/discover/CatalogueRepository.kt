package mangaapp.discover

import dev.zacsweers.metro.Inject
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.awaitSuccess
import eu.kanade.tachiyomi.network.interceptor.rateLimitHost
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import logcat.LogPriority
import okhttp3.Request
import tachiyomi.core.common.util.system.logcat
import kotlin.time.Duration.Companion.seconds

@Inject
class CatalogueRepository(network: NetworkHelper) {

    // Each service at its own pace, below the lowest of their limits, which is 30 a minute
    private val client = network.client.newBuilder()
        .apply { CatalogueRequests.HOSTS.forEach { rateLimitHost(it, permits = 5, period = 10.seconds) } }
        .build()

    /**
     * MyAnimeList can't filter and AniList not by everything, so this asks for more until there are [MIN_ENTRIES]
     * matches, but gives up after a few requests. What was found before a failure is kept, and the next page is the one
     * that failed.
     */
    suspend fun page(filter: CatalogueFilter, page: Int): CataloguePage = withContext(Dispatchers.IO) {
        if (filter.isQueryTooShort) return@withContext CataloguePage(emptyList(), nextPage = null)
        val entries = mutableListOf<CatalogueEntry>()
        var next: Int? = page
        var requests = 0
        while (next != null && entries.size < MIN_ENTRIES && requests < MAX_REQUESTS) {
            val found = try {
                fetchPage(filter, next)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ensureActive()
                if (entries.isEmpty()) throw e
                logcat(LogPriority.WARN, e)
                break
            }
            entries += found.entries.map { it.copy(allowsAdult = filter.includesAdult) }
            next = found.nextPage
            requests++
        }
        CataloguePage(entries, next)
    }

    private suspend fun fetchPage(filter: CatalogueFilter, page: Int): CataloguePage {
        val body = fetch(CatalogueRequests.page(filter, page))
        return when (filter.service) {
            RankingService.MangaBaka -> CatalogueParser.mangaBaka(body, page, filter)
            RankingService.MyAnimeList -> CatalogueParser.myAnimeList(body, page, filter)
            RankingService.AniList -> CatalogueParser.aniList(body, page, filter)
            RankingService.Kitsu -> CatalogueParser.kitsu(body, page, filter)
        }
    }

    /** The scores and names the other services have for a work, or null when it isn't known there. */
    suspend fun lookup(entry: CatalogueEntry): CatalogueEntry? = withContext(Dispatchers.IO) {
        CatalogueRequests.lookup(entry)?.let { CatalogueParser.mangaBakaLookup(fetch(it)) }
    }

    private suspend fun fetch(request: Request): String =
        client.newCall(request).awaitSuccess().use { it.body.string() }

    companion object {
        const val MIN_ENTRIES = 15
        private const val MAX_REQUESTS = 4
    }
}
