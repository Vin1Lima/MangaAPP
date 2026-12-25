package mangaapp.discover

import eu.kanade.tachiyomi.data.track.myanimelist.MyAnimeListApi
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.POST
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.Headers.Companion.headersOf
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * What to ask each service for. Adult works are left out where the service allows it, unless the filter has them. The
 * ones with minors never come.
 */
internal object CatalogueRequests {

    fun page(filter: CatalogueFilter, page: Int): Request = when (filter.service) {
        RankingService.MangaBaka -> GET(mangaBaka(filter, page))
        RankingService.MyAnimeList ->
            GET(myAnimeList(filter, page), headersOf("X-MAL-CLIENT-ID", MyAnimeListApi.CLIENT_ID))
        RankingService.AniList ->
            POST("https://graphql.anilist.co", body = aniList(filter, page).toRequestBody(JSON))
        RankingService.Kitsu -> GET(kitsu(filter, page))
    }

    /** The same work in MangaBaka, which has the scores of all the services. */
    fun lookup(entry: CatalogueEntry): Request? {
        val service = when (entry.service) {
            RankingService.MangaBaka -> return null
            RankingService.MyAnimeList -> "my-anime-list"
            RankingService.AniList -> "anilist"
            RankingService.Kitsu -> "kitsu"
        }
        return GET("$MANGABAKA/source/$service/${entry.id}")
    }

    fun mangaBaka(filter: CatalogueFilter, page: Int): HttpUrl =
        "$MANGABAKA/series/search".toHttpUrl().newBuilder().apply {
            addQueryParameter("page", page.toString())
            addQueryParameter("limit", "30")
            // Popularity is a position there, so the first is the lowest
            when {
                // The closest names first
                filter.query != null -> addQueryParameter("q", filter.query)
                filter.order == CatalogueOrder.TopRated -> addQueryParameter("sort_by", "score_desc")
                else -> addQueryParameter("sort_by", "popularity_asc")
            }
            (filter.type?.let(::listOf) ?: WorkType.entries).forEach { addQueryParameter("type", it.id) }
            filter.genre?.let { addQueryParameter("genre", it.mangaBaka) }
            filter.status?.let {
                addQueryParameter("status", if (it == WorkStatus.Ongoing) "releasing" else "completed")
            }
            if (filter.isYaoi) addQueryParameter("genre", "boys_love")
            listOf("lolicon", "shotacon").forEach { addQueryParameter("genre_not", it) }
            if (!filter.includesAdult) {
                addQueryParameter("not_content_rating", "pornographic")
                // Outside of yaoi it also covers works like Berserk
                if (filter.isYaoi) addQueryParameter("not_content_rating", "erotica")
                listOf("hentai", "adult", "smut", "erotica").forEach { addQueryParameter("genre_not", it) }
            }
        }.build()

    fun myAnimeList(filter: CatalogueFilter, page: Int): HttpUrl {
        if (filter.query != null) {
            return "https://api.myanimelist.net/v2/manga".toHttpUrl().newBuilder()
                .addQueryParameter("q", filter.query)
                // Without it the ones it isn't sure about don't come either
                .addQueryParameter("nsfw", "true")
                .addQueryParameter("limit", MAL_SEARCH_PAGE.toString())
                .addQueryParameter("offset", ((page - 1) * MAL_SEARCH_PAGE).toString())
                .addQueryParameter("fields", MAL_FIELDS)
                .build()
        }
        // The app does the filtering, so it needs more to choose from
        val limit = when {
            // Few of the works there, and the most it accepts
            filter.isYaoi -> 500
            filter.count > 0 -> 300
            else -> 60
        }
        return "https://api.myanimelist.net/v2/manga/ranking".toHttpUrl().newBuilder().apply {
            addQueryParameter(
                "ranking_type",
                if (filter.order == CatalogueOrder.TopRated) filter.type?.id ?: "all" else "bypopularity",
            )
            addQueryParameter("limit", limit.toString())
            addQueryParameter("offset", ((page - 1) * limit).toString())
            addQueryParameter("fields", MAL_FIELDS)
        }.build()
    }

    fun aniList(filter: CatalogueFilter, page: Int): String = buildJsonObject {
        put("query", ANILIST_QUERY)
        // What is left out isn't filtered
        putJsonObject("variables") {
            put("page", page)
            putJsonArray("sort") {
                add(
                    when {
                        filter.query != null -> "SEARCH_MATCH"
                        filter.order == CatalogueOrder.TopRated -> "SCORE_DESC"
                        filter.order == CatalogueOrder.Trending -> "TRENDING_DESC"
                        else -> "POPULARITY_DESC"
                    },
                )
            }
            filter.query?.let { put("search", it) }
            if (filter.includesAdult) {
                putJsonArray("tagsNot") { MINORS_TAGS.forEach { add(it) } }
            } else {
                put("adult", false)
            }
            if (filter.isYaoi) {
                put("tag", "Boys' Love")
                // From 0 to 100. Below this it's only a detail of the story.
                put("minimumTagRank", 70)
            }
            filter.genre?.let {
                when {
                    !it.isAniListTag -> put("genre", it.aniList)
                    // It takes a single tag, so the app looks for the other one
                    !filter.isYaoi -> put("tag", it.aniList)
                }
            }
            filter.type?.let { put("country", it.country) }
            filter.status?.let { put("status", if (it == WorkStatus.Ongoing) "RELEASING" else "FINISHED") }
        }
    }.toString()

    fun kitsu(filter: CatalogueFilter, page: Int): HttpUrl =
        "https://kitsu.app/api/edge/manga".toHttpUrl().newBuilder().apply {
            if (filter.query != null) {
                addQueryParameter("filter[text]", filter.query)
            } else {
                val isTopRated = filter.order == CatalogueOrder.TopRated
                addQueryParameter("sort", if (isTopRated) "ratingRank" else "popularityRank")
            }
            addQueryParameter("page[limit]", KITSU_PAGE.toString())
            addQueryParameter("page[offset]", ((page - 1) * KITSU_PAGE).toString())
            addQueryParameter("filter[subtype]", filter.type?.id ?: WorkType.entries.joinToString(",") { it.id })
            // Its "yaoi" is mostly explicit works, often rated as if they weren't. Not for the filter with 18+ works
            // either, because there is no way to leave out the ones with minors.
            val categories = listOfNotNull("shounen-ai".takeIf { filter.isYaoi }, filter.genre?.kitsu)
            if (categories.isNotEmpty()) addQueryParameter("filter[categories]", categories.joinToString(","))
            filter.status?.let {
                addQueryParameter("filter[status]", if (it == WorkStatus.Ongoing) "current" else "finished")
            }
            addQueryParameter(
                "fields[manga]",
                "canonicalTitle,titles,slug,averageRating,posterImage,ageRating,subtype,status,synopsis,startDate",
            )
        }.build()

    /** In AniList. */
    val MINORS_TAGS = listOf("Shota", "Loli")

    private const val MANGABAKA = "https://api.mangabaka.org/v1"

    val HOSTS = listOf(MANGABAKA, "https://api.myanimelist.net", "https://graphql.anilist.co", "https://kitsu.app")

    /** The most it accepts. */
    private const val KITSU_PAGE = 20
    private const val MAL_SEARCH_PAGE = 100

    private const val MAL_FIELDS =
        "alternative_titles,main_picture,mean,genres,status,media_type,nsfw,synopsis,start_date"

    private val JSON = "application/json".toMediaType()

    private val ANILIST_QUERY = """
        query (${'$'}page: Int, ${'$'}sort: [MediaSort], ${'$'}genre: String, ${'$'}tag: String,
               ${'$'}country: CountryCode, ${'$'}status: MediaStatus, ${'$'}minimumTagRank: Int,
               ${'$'}search: String, ${'$'}adult: Boolean, ${'$'}tagsNot: [String]) {
          Page(page: ${'$'}page, perPage: 50) {
            pageInfo { hasNextPage }
            media(type: MANGA, isAdult: ${'$'}adult, format_in: [MANGA, ONE_SHOT], sort: ${'$'}sort,
                  search: ${'$'}search, tag_not_in: ${'$'}tagsNot,
                  genre: ${'$'}genre, tag: ${'$'}tag, minimumTagRank: ${'$'}minimumTagRank,
                  countryOfOrigin: ${'$'}country, status: ${'$'}status) {
              id
              title { romaji english }
              coverImage { large }
              averageScore
              siteUrl
              description(asHtml: false)
              genres
              tags { name }
              isAdult
              countryOfOrigin
              status
              startDate { year }
            }
          }
        }
    """.trimIndent()
}
