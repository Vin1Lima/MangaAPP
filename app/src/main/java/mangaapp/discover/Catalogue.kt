package mangaapp.discover

import androidx.compose.runtime.Immutable
import java.io.Serializable

/** Where the catalogue and its order come from. */
enum class RankingService(val siteName: String, val orders: List<CatalogueOrder>) {
    /** Gathers the ratings of all the others. */
    MangaBaka("MangaBaka", listOf(CatalogueOrder.Popular, CatalogueOrder.TopRated)),
    MyAnimeList("MyAnimeList", listOf(CatalogueOrder.Popular, CatalogueOrder.TopRated)),
    AniList("AniList", listOf(CatalogueOrder.Popular, CatalogueOrder.TopRated, CatalogueOrder.Trending)),
    Kitsu("Kitsu", listOf(CatalogueOrder.Popular, CatalogueOrder.TopRated)),
}

enum class CatalogueOrder { Popular, TopRated, Trending }

/** @param aniList a genre of AniList, or one of its tags when [isAniListTag]. */
enum class Genre(
    val mangaBaka: String,
    val myAnimeList: String,
    val aniList: String,
    val kitsu: String,
    val isAniListTag: Boolean = false,
) {
    Action("action", "Action", "Action", "action"),
    Adventure("adventure", "Adventure", "Adventure", "adventure"),
    Comedy("comedy", "Comedy", "Comedy", "comedy"),
    Drama("drama", "Drama", "Drama", "drama"),
    Fantasy("fantasy", "Fantasy", "Fantasy", "fantasy"),
    Horror("horror", "Horror", "Horror", "horror"),
    Mystery("mystery", "Mystery", "Mystery", "mystery"),
    Psychological("psychological", "Psychological", "Psychological", "psychological"),
    Romance("romance", "Romance", "Romance", "romance"),
    SciFi("sci-fi", "Sci-Fi", "Sci-Fi", "science-fiction"),
    SliceOfLife("slice_of_life", "Slice of Life", "Slice of Life", "slice-of-life"),
    Sports("sports", "Sports", "Sports", "sports"),
    Supernatural("supernatural", "Supernatural", "Supernatural", "supernatural"),
    Shounen("shounen", "Shounen", "Shounen", "shounen", isAniListTag = true),
    Shoujo("shoujo", "Shoujo", "Shoujo", "shoujo", isAniListTag = true),
    Seinen("seinen", "Seinen", "Seinen", "seinen", isAniListTag = true),
    Josei("josei", "Josei", "Josei", "josei", isAniListTag = true),
}

/** @param country of origin, which is how AniList tells them apart. */
enum class WorkType(val id: String, val country: String) {
    Manga("manga", "JP"),
    Manhwa("manhwa", "KR"),
    Manhua("manhua", "CN"),
}

/** Made to be read by scrolling, without pages. */
val WorkType.isLongStrip: Boolean get() = this != WorkType.Manga

enum class WorkStatus { Ongoing, Completed }

/**
 * @param isYaoi only works of romance between men. A part of the catalogue, and not one of the choices of the reader.
 * @param showsAdult whether the reader turned on the 18+ works in the settings. Only for [isYaoi].
 * @param query what the reader is looking for. Null for the whole catalogue.
 */
@Immutable
data class CatalogueFilter(
    val service: RankingService = RankingService.MangaBaka,
    val order: CatalogueOrder = CatalogueOrder.Popular,
    val genre: Genre? = null,
    val type: WorkType? = null,
    val status: WorkStatus? = null,
    val isYaoi: Boolean = false,
    val showsAdult: Boolean = false,
    val query: String? = null,
) {
    /** How many were chosen besides the service and the order. */
    val count: Int = listOfNotNull(genre, type, status).size

    /** Someone who looks for an 18+ work by its name finds it, even with them turned off. */
    val includesAdult: Boolean = isYaoi && (showsAdult || query != null)

    /** MyAnimeList refuses names this short. */
    val isQueryTooShort: Boolean = service == RankingService.MyAnimeList && query != null && query.length < 3

    /** Without what [count] counts. */
    fun cleared(): CatalogueFilter = copy(genre = null, type = null, status = null)

    fun with(service: RankingService): CatalogueFilter =
        copy(service = service, order = order.takeIf { it in service.orders } ?: CatalogueOrder.Popular)
}

/**
 * A work of the catalogue. It isn't in any source yet.
 *
 * @param names the ones sources are the most likely to use, the best first.
 * @param score from 0 to 10, in [service].
 * @param scores the ones of other services, when they came along.
 * @param isAdult whether the service says that it is an 18+ work.
 * @param allowsAdult whether it came from a part of the catalogue with 18+ works, so sources can be asked for them.
 */
@Immutable
data class CatalogueEntry(
    val id: String,
    val service: RankingService,
    val title: String,
    val names: List<String>,
    val coverUrl: String?,
    val score: Double?,
    val url: String,
    val synopsis: String?,
    val genres: List<String>,
    val type: WorkType?,
    val status: WorkStatus?,
    val year: Int?,
    val scores: List<ServiceScore> = emptyList(),
    val isAdult: Boolean = false,
    val allowsAdult: Boolean = false,
) : Serializable

/** @param score from 0 to 10. */
@Immutable
data class ServiceScore(val site: String, val score: Double) : Serializable

/** @param nextPage null after the last one. */
data class CataloguePage(val entries: List<CatalogueEntry>, val nextPage: Int?)
