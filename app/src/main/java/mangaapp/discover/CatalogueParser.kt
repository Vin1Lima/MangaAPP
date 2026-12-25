package mangaapp.discover

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import mangaapp.search.normalizeTitle
import org.jsoup.parser.Parser

/**
 * Turns the responses of the ranking services into the catalogue. Has no network or Android code.
 *
 * Adult works are left out here when a service can't do it by itself.
 */
internal object CatalogueParser {

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    fun mangaBaka(body: String, page: Int): CataloguePage {
        val response = json.decodeFromString<BakaList>(body)
        return CataloguePage(
            entries = response.data.map(::entry),
            nextPage = (page + 1).takeIf { response.pagination?.next != null },
        )
    }

    /** The work of another service in MangaBaka, or null when it isn't there. */
    fun mangaBakaLookup(body: String): CatalogueEntry? =
        json.decodeFromString<BakaLookup>(body).data.series.firstOrNull()?.let(::entry)

    /** The ranking has no filters besides the type, so they are applied to its answers. */
    fun myAnimeList(body: String, page: Int, filter: CatalogueFilter): CataloguePage {
        val response = json.decodeFromString<MalList>(body)
        return CataloguePage(
            entries = response.data.map { it.node }
                .filter { it.matches(filter) }
                .map(::entry),
            nextPage = (page + 1).takeIf { response.paging?.next != null },
        )
    }

    fun aniList(body: String, page: Int, filter: CatalogueFilter): CataloguePage {
        val response = json.decodeFromString<AniListResponse>(body).data.page
        // Couldn't be asked together with the tag of yaoi
        val tag = filter.genre?.takeIf { filter.isYaoi && it.isAniListTag }?.aniList
        return CataloguePage(
            entries = response.media
                .filter { work -> tag == null || work.tags.any { it.name == tag } }
                .map(::entry),
            nextPage = (page + 1).takeIf { response.pageInfo.hasNextPage },
        )
    }

    fun kitsu(body: String, page: Int): CataloguePage {
        val response = json.decodeFromString<KitsuList>(body)
        return CataloguePage(
            // Many well known works have no rating there, so the ones without it stay
            entries = response.data.filter { it.attributes.ageRating != "R18" }.map(::entry),
            nextPage = (page + 1).takeIf { response.links?.next != null },
        )
    }

    private fun entry(dto: BakaSeries): CatalogueEntry {
        fun name(language: String) = dto.titles
            .filter { it.language == language && it.title.isNotBlank() }
            .maxByOrNull { (if (it.isPrimary) 2 else 0) + (if ("official" in it.traits) 1 else 0) }
            ?.title
        val portuguese = name("pt-br") ?: name("pt")
        val sources = dto.source
        return CatalogueEntry(
            id = dto.id.toString(),
            service = RankingService.MangaBaka,
            title = portuguese ?: dto.title,
            names = names(portuguese, name("en"), dto.title, dto.romanizedTitle),
            coverUrl = dto.cover?.x250?.x2 ?: dto.cover?.x250?.x1 ?: dto.cover?.raw?.url,
            score = dto.rating?.div(10),
            url = dto.canonicalUrl ?: "https://mangabaka.org/manga/${dto.id}",
            synopsis = dto.description.plain(),
            genres = dto.genres.orEmpty().map { genre ->
                genre.split('_').joinToString(" ") { it.replaceFirstChar(Char::uppercase) }
            },
            type = WorkType.entries.find { it.id == dto.type },
            status = status(dto.status),
            year = dto.year,
            scores = listOfNotNull(
                sources["my_anime_list"].score("MyAnimeList"),
                sources["anilist"].score("AniList"),
                sources["kitsu"].score("Kitsu"),
                sources["manga_updates"].score("MangaUpdates"),
                // Goes from 0 to 5 there
                sources["anime_planet"]?.normalized?.let { ServiceScore("Anime-Planet", it / 10) },
            ),
        )
    }

    private fun BakaSource?.score(site: String): ServiceScore? = this?.rating?.let { ServiceScore(site, it) }

    private fun entry(dto: MalManga) = CatalogueEntry(
        id = dto.id.toString(),
        service = RankingService.MyAnimeList,
        title = dto.titles?.english?.ifBlank { null } ?: dto.title,
        names = names(dto.titles?.english, dto.title),
        coverUrl = dto.picture?.large ?: dto.picture?.medium,
        score = dto.mean,
        url = "https://myanimelist.net/manga/${dto.id}",
        synopsis = dto.synopsis.plain(),
        genres = dto.genres.map { it.name },
        type = dto.type,
        status = status(dto.status),
        year = dto.startDate.year(),
    )

    private val MalManga.type: WorkType?
        get() = if (mediaType == "one_shot") WorkType.Manga else WorkType.entries.find { it.id == mediaType }

    private fun MalManga.matches(filter: CatalogueFilter): Boolean =
        // Novels are in the same ranking
        type != null &&
            nsfw != "black" &&
            genres.none { it.name in ADULT_GENRES } &&
            (!filter.isYaoi || genres.any { it.name == "Boys Love" }) &&
            (filter.type == null || type == filter.type) &&
            (filter.genre == null || genres.any { it.name == filter.genre.myAnimeList }) &&
            (filter.status == null || status(status) == filter.status)

    private fun entry(dto: AniListMedia) = CatalogueEntry(
        id = dto.id.toString(),
        service = RankingService.AniList,
        title = dto.title.english?.ifBlank { null } ?: dto.title.romaji.orEmpty(),
        names = names(dto.title.english, dto.title.romaji),
        coverUrl = dto.coverImage?.large,
        score = dto.averageScore?.div(10.0),
        url = dto.siteUrl ?: "https://anilist.co/manga/${dto.id}",
        synopsis = dto.description.plain(),
        genres = dto.genres,
        type = WorkType.entries.find { it.country == dto.countryOfOrigin },
        status = status(dto.status),
        year = dto.startDate?.year,
    )

    private fun entry(dto: KitsuManga): CatalogueEntry {
        val manga = dto.attributes
        val english = manga.titles["en"] ?: manga.titles["en_us"]
        return CatalogueEntry(
            id = dto.id,
            service = RankingService.Kitsu,
            title = english?.ifBlank { null } ?: manga.canonicalTitle,
            names = names(manga.titles["pt_br"], english, manga.canonicalTitle, manga.titles["en_jp"]),
            coverUrl = manga.posterImage?.medium ?: manga.posterImage?.small,
            score = manga.averageRating?.toDoubleOrNull()?.div(10),
            url = "https://kitsu.app/manga/${manga.slug ?: dto.id}",
            synopsis = manga.synopsis.plain(),
            genres = emptyList(),
            type = WorkType.entries.find { it.id == manga.subtype },
            status = status(manga.status),
            year = manga.startDate.year(),
        )
    }

    private fun names(vararg names: String?): List<String> =
        names.filterNotNull().filter { it.isNotBlank() }.distinctBy(::normalizeTitle)

    private fun status(status: String?): WorkStatus? = when (status?.lowercase()) {
        "releasing", "currently_publishing", "current" -> WorkStatus.Ongoing
        "completed", "finished" -> WorkStatus.Completed
        else -> null
    }

    private fun String?.year(): Int? = this?.take(4)?.toIntOrNull()

    /** Synopses come with bits of HTML or Markdown. */
    private fun String?.plain(): String? = this
        ?.replace(LINE_BREAK, "\n")
        ?.replace(HTML_TAG, "")
        ?.let { Parser.unescapeEntities(it, false) }
        ?.replace(EMPHASIS, "")
        ?.replace(BLANK_LINES, "\n\n")
        ?.trim()
        ?.ifEmpty { null }

    private val LINE_BREAK = Regex("""<br\s*/?>\s*""", RegexOption.IGNORE_CASE)
    private val HTML_TAG = Regex("""</?[a-zA-Z][^>]*>""")
    private val EMPHASIS = Regex("""\*+|__""")
    private val BLANK_LINES = Regex("""\s*\n\s*\n\s*""")
    private val ADULT_GENRES = setOf("Hentai", "Erotica")
}

@Serializable
private class BakaList(val data: List<BakaSeries>, val pagination: BakaPagination? = null)

@Serializable
private class BakaPagination(val next: String? = null)

@Serializable
private class BakaLookup(val data: BakaLookupData)

@Serializable
private class BakaLookupData(val series: List<BakaSeries> = emptyList())

@Serializable
private class BakaSeries(
    val id: Long,
    val title: String,
    @SerialName("romanized_title") val romanizedTitle: String? = null,
    @SerialName("canonical_url") val canonicalUrl: String? = null,
    val titles: List<BakaTitle> = emptyList(),
    val cover: BakaCover? = null,
    val rating: Double? = null,
    val description: String? = null,
    val genres: List<String>? = null,
    val type: String? = null,
    val status: String? = null,
    val year: Int? = null,
    val source: Map<String, BakaSource?> = emptyMap(),
)

@Serializable
private class BakaTitle(
    val language: String,
    val title: String,
    val traits: List<String> = emptyList(),
    @SerialName("is_primary") val isPrimary: Boolean = false,
)

@Serializable
private class BakaCover(val raw: BakaImage? = null, val x250: BakaSizes? = null)

@Serializable
private class BakaImage(val url: String? = null)

@Serializable
private class BakaSizes(val x1: String? = null, val x2: String? = null)

@Serializable
private class BakaSource(
    val rating: Double? = null,
    @SerialName("rating_normalized") val normalized: Double? = null,
)

@Serializable
private class MalList(val data: List<MalItem>, val paging: MalPaging? = null)

@Serializable
private class MalItem(val node: MalManga)

@Serializable
private class MalPaging(val next: String? = null)

@Serializable
private class MalManga(
    val id: Long,
    val title: String,
    @SerialName("alternative_titles") val titles: MalTitles? = null,
    @SerialName("main_picture") val picture: MalPicture? = null,
    val mean: Double? = null,
    val genres: List<MalGenre> = emptyList(),
    val status: String? = null,
    @SerialName("media_type") val mediaType: String? = null,
    val nsfw: String? = null,
    val synopsis: String? = null,
    @SerialName("start_date") val startDate: String? = null,
)

@Serializable
private class MalTitles(@SerialName("en") val english: String? = null)

@Serializable
private class MalPicture(val medium: String? = null, val large: String? = null)

@Serializable
private class MalGenre(val name: String)

@Serializable
private class AniListResponse(val data: AniListData)

@Serializable
private class AniListData(@SerialName("Page") val page: AniListPage)

@Serializable
private class AniListPage(val pageInfo: AniListPageInfo, val media: List<AniListMedia>)

@Serializable
private class AniListPageInfo(val hasNextPage: Boolean = false)

@Serializable
private class AniListMedia(
    val id: Long,
    val title: AniListTitle,
    val coverImage: AniListCover? = null,
    val averageScore: Int? = null,
    val siteUrl: String? = null,
    val description: String? = null,
    val genres: List<String> = emptyList(),
    val tags: List<AniListTag> = emptyList(),
    val countryOfOrigin: String? = null,
    val status: String? = null,
    val startDate: AniListDate? = null,
)

@Serializable
private class AniListTag(val name: String)

@Serializable
private class AniListTitle(val romaji: String? = null, val english: String? = null)

@Serializable
private class AniListCover(val large: String? = null)

@Serializable
private class AniListDate(val year: Int? = null)

@Serializable
private class KitsuList(val data: List<KitsuManga>, val links: KitsuLinks? = null)

@Serializable
private class KitsuLinks(val next: String? = null)

@Serializable
private class KitsuManga(val id: String, val attributes: KitsuAttributes)

@Serializable
private class KitsuAttributes(
    val canonicalTitle: String,
    val titles: Map<String, String?> = emptyMap(),
    val slug: String? = null,
    val averageRating: String? = null,
    val posterImage: KitsuPoster? = null,
    val ageRating: String? = null,
    val subtype: String? = null,
    val status: String? = null,
    val synopsis: String? = null,
    val startDate: String? = null,
)

@Serializable
private class KitsuPoster(val small: String? = null, val medium: String? = null)
