package mangaapp.source.mangadex

import eu.kanade.tachiyomi.source.model.FilterList
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl

/** Builds the MangaDex API addresses. */
internal class MangaDexRequests(private val language: String) {

    fun popular(page: Int): HttpUrl = mangaList(page) {
        ratings(DEFAULT_RATINGS)
        addQueryParameter("order[followedCount]", "desc")
    }

    fun search(page: Int, query: String, filters: FilterList): HttpUrl = mangaList(page) {
        val text = query.trim()
        if (text.isNotEmpty()) addQueryParameter("title", text)

        ratings(
            filters.filterIsInstance<RatingFilter>().firstOrNull()?.selected.orEmpty().ifEmpty { DEFAULT_RATINGS },
        )
        filters.forEach { filter ->
            when (filter) {
                is StatusFilter -> filter.selected.forEach { addQueryParameter("status[]", it) }
                is DemographicFilter -> filter.selected.forEach {
                    addQueryParameter("publicationDemographic[]", it)
                }
                is TagFilter -> filter.state.forEach { tag ->
                    if (tag.isIncluded()) addQueryParameter("includedTags[]", tag.id)
                    if (tag.isExcluded()) addQueryParameter("excludedTags[]", tag.id)
                }
                else -> Unit
            }
        }

        val sort = filters.filterIsInstance<SortFilter>().firstOrNull()
        when {
            sort != null && !sort.isDefault -> addQueryParameter("order[${sort.key}]", sort.direction)
            text.isNotEmpty() -> addQueryParameter("order[relevance]", "desc")
            else -> addQueryParameter("order[followedCount]", "desc")
        }
    }

    /** Every work with this name, also those without chapters in MangaDex. */
    fun titles(
        query: String,
        order: String,
        includesAdult: Boolean = false,
    ): HttpUrl = "$API_URL/manga".toHttpUrl().newBuilder().apply {
        addQueryParameter("limit", TITLES_PAGE_SIZE.toString())
        addQueryParameter("title", query.trim())
        addQueryParameter("order[$order]", "desc")
        // There can be dozens of them with the name of a popular work
        addQueryParameter("excludedTags[]", DOUJINSHI_TAG)
        if (includesAdult) {
            MinorsFilter().state.forEach { addQueryParameter("excludedTags[]", it.id) }
            ratings(ALL_RATINGS)
        } else {
            ratings(DEFAULT_RATINGS)
        }
    }.build()

    fun latestChapters(page: Int): HttpUrl = "$API_URL/chapter".toHttpUrl().newBuilder().apply {
        page(page, LATEST_PAGE_SIZE)
        addQueryParameter("translatedLanguage[]", language)
        addQueryParameter("order[readableAt]", "desc")
        readableOnly()
        ratings(DEFAULT_RATINGS)
    }.build()

    fun mangasById(ids: List<String>): HttpUrl = "$API_URL/manga".toHttpUrl().newBuilder().apply {
        addQueryParameter("limit", ids.size.toString())
        ids.forEach { addQueryParameter("ids[]", it) }
        ratings(DEFAULT_RATINGS)
        mangaIncludes()
    }.build()

    fun details(mangaId: String): HttpUrl =
        "$API_URL/manga/$mangaId".toHttpUrl().newBuilder().apply { mangaIncludes() }.build()

    fun chapters(mangaId: String, offset: Int): HttpUrl =
        "$API_URL/manga/$mangaId/feed".toHttpUrl().newBuilder().apply {
            addQueryParameter("limit", FEED_PAGE_SIZE.toString())
            addQueryParameter("offset", offset.toString())
            addQueryParameter("translatedLanguage[]", language)
            addQueryParameter("order[volume]", "desc")
            addQueryParameter("order[chapter]", "desc")
            addQueryParameter("includes[]", "scanlation_group")
            readableOnly()
            ratings(ALL_RATINGS)
        }.build()

    fun imageServer(chapterId: String): HttpUrl = "$API_URL/at-home/server/$chapterId".toHttpUrl()

    private fun mangaList(page: Int, block: HttpUrl.Builder.() -> Unit): HttpUrl =
        "$API_URL/manga".toHttpUrl().newBuilder().apply {
            page(page, MANGA_PAGE_SIZE)
            addQueryParameter("availableTranslatedLanguage[]", language)
            addQueryParameter("hasAvailableChapters", "true")
            mangaIncludes()
            block()
        }.build()

    private fun HttpUrl.Builder.page(page: Int, size: Int) {
        addQueryParameter("limit", size.toString())
        addQueryParameter("offset", ((page - 1) * size).toString())
    }

    private fun HttpUrl.Builder.mangaIncludes() =
        listOf("cover_art", "author", "artist").forEach { addQueryParameter("includes[]", it) }

    private fun HttpUrl.Builder.ratings(ratings: List<String>) =
        ratings.forEach { addQueryParameter("contentRating[]", it) }

    private fun HttpUrl.Builder.readableOnly() {
        addQueryParameter("includeFuturePublishAt", "0")
        addQueryParameter("includeEmptyPages", "0")
        addQueryParameter("includeExternalUrl", "0")
    }

    companion object {
        const val API_URL = "https://api.mangadex.org"
        const val FEED_PAGE_SIZE = 500
        private const val MANGA_PAGE_SIZE = 20
        private const val TITLES_PAGE_SIZE = 100
        private const val DOUJINSHI_TAG = "b13b2a48-c720-44a9-9c77-39c9979373fb"
        private const val LATEST_PAGE_SIZE = 100
        private val DEFAULT_RATINGS = listOf("safe", "suggestive")
        private val ALL_RATINGS = DEFAULT_RATINGS + listOf("erotica", "pornographic")
    }
}
