package mangaapp.source.mangadex

import eu.kanade.tachiyomi.source.model.MangasPage
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import kotlinx.serialization.json.Json
import mangaapp.search.KnownWork
import mangaapp.search.normalizeTitle
import java.time.OffsetDateTime

/**
 * Turns MangaDex responses into the app's models. Has no network or Android code.
 *
 * @param language language code as used by the MangaDex API, such as `pt-br`.
 */
internal class MangaDexParser(private val language: String) {

    private val isPortuguese = language.startsWith("pt")

    class KnownWorks(val works: List<KnownWork>, val hasNextPage: Boolean)

    class ChapterFeed(val chapters: List<SChapter>, val hasNextPage: Boolean)

    fun mangaList(body: String): MangasPage {
        val response = json.decodeFromString<ListDto<MangaDto>>(body)
        return MangasPage(response.data.map(::manga), response.hasNextPage)
    }

    /** The names of each work, to recognize it in other sources. */
    fun knownWorks(body: String): KnownWorks {
        val response = json.decodeFromString<ListDto<MangaDto>>(body)
        val works = response.data.mapNotNull { dto ->
            val mainTitle = dto.attributes.title.localized()
            val names = (listOf(mainTitle) + dto.attributes.altTitles.map { it.localized() })
                .flatMap { it.entries }
                .filter { it.value.isNotBlank() }
            fun name(language: String) = names.find { it.key == language }?.value

            val mainName = names.firstOrNull()?.value ?: return@mapNotNull null
            KnownWork(
                id = dto.id,
                title = name(language) ?: name("en") ?: mainName,
                names = names.map { it.value }.distinct(),
                searchNames = listOfNotNull(name(language), name("en"), mainName)
                    .distinctBy(::normalizeTitle),
            )
        }
        return KnownWorks(works, response.hasNextPage)
    }

    fun mangaDetails(body: String): SManga =
        manga(json.decodeFromString<EntityDto<MangaDto>>(body).data).apply { initialized = true }

    fun chapterFeed(body: String): ChapterFeed {
        val response = json.decodeFromString<ListDto<ChapterDto>>(body)
        val chapters = response.data
            .filter { it.attributes.externalUrl == null && !it.attributes.isUnavailable && it.attributes.pages > 0 }
            .map(::chapter)
        return ChapterFeed(chapters, response.hasNextPage)
    }

    /** Ids of the manga with new chapters, newest first, and whether there are more. */
    fun latestMangaIds(body: String): Pair<List<String>, Boolean> {
        val response = json.decodeFromString<ListDto<ChapterDto>>(body)
        val ids = response.data.mapNotNull { chapter -> chapter.relationships.find { it.type == "manga" }?.id }
        return ids.distinct() to response.hasNextPage
    }

    /**
     * Returns the current image server and the pages. The server is temporary while pages get cached on disk, so
     * [Page.imageUrl] only holds the path of the image.
     *
     * The MangaDex extension shares this cache and expects [Page.url] to be "server,address that gives a server,time".
     * A time of 0 makes it ask for a server.
     */
    fun pages(chapterId: String, body: String): Pair<String, List<Page>> {
        val response = json.decodeFromString<AtHomeDto>(body)
        val pages = response.chapter.data.mapIndexed { index, file ->
            Page(
                index = index,
                url = ",${MangaDexRequests.API_URL}/at-home/server/$chapterId,0",
                imageUrl = "/data/${response.chapter.hash}/$file",
            )
        }
        return response.baseUrl to pages
    }

    /** Chapter of a page, whether it was created here or by the extension. */
    fun chapterId(page: Page): String =
        page.url.split(',')[1].substringBefore('?').substringAfterLast('/')

    fun imageServer(body: String): String = json.decodeFromString<AtHomeDto>(body).baseUrl

    private fun manga(dto: MangaDto): SManga = SManga.create().apply {
        val attributes = dto.attributes
        val mainTitle = attributes.title.localized()
        val altTitles = attributes.altTitles.map { it.localized() }
        fun altTitle(lang: String) = altTitles.firstNotNullOfOrNull { it[lang] }

        url = "/manga/${dto.id}"
        title = mainTitle[language] ?: mainTitle["en"] ?: altTitle("en") ?: mainTitle.values.firstOrNull()
            ?: altTitles.firstNotNullOfOrNull { it.values.firstOrNull() } ?: dto.id
        description = attributes.description.localized()
            .let { it[language] ?: it["en"] ?: it.values.firstOrNull() }
            // Below a line of dashes there are only links to stores and trailers
            ?.split(LINKS_SEPARATOR, limit = 2)?.first()
            ?.trim()?.ifEmpty { null }
        author = dto.names("author")
        artist = dto.names("artist")
        status = when (attributes.status) {
            "ongoing" -> SManga.ONGOING
            "completed" -> SManga.COMPLETED
            "hiatus" -> SManga.ON_HIATUS
            "cancelled" -> SManga.CANCELLED
            else -> SManga.UNKNOWN
        }
        genre = buildList {
            attributes.publicationDemographic?.let { add(it.replaceFirstChar(Char::uppercase)) }
            when (attributes.contentRating) {
                "erotica" -> add(if (isPortuguese) "Erótico" else "Erotica")
                "pornographic" -> add("+18")
            }
            attributes.tags.mapNotNullTo(this) { tag ->
                tagNames[tag.id]?.invoke(isPortuguese) ?: tag.attributes.name.localized()["en"]
            }
        }.joinToString()
        thumbnail_url = dto.relationships.firstNotNullOfOrNull { it.attributes?.fileName }
            ?.let { "$UPLOADS_URL/covers/${dto.id}/$it.512.jpg" }
    }

    fun chapter(dto: ChapterDto): SChapter = SChapter.create().apply {
        val attributes = dto.attributes
        val number = listOfNotNull(
            attributes.volume?.takeIf { it.isNotBlank() }?.let { "Vol.$it" },
            attributes.chapter?.takeIf { it.isNotBlank() }?.let { if (isPortuguese) "Cap.$it" else "Ch.$it" },
        ).joinToString(" ")

        url = "/chapter/${dto.id}"
        name = listOf(number, attributes.title.orEmpty().trim()).filter { it.isNotEmpty() }
            .joinToString(" - ")
            .ifEmpty { "Oneshot" }
        chapter_number = attributes.chapter?.toFloatOrNull() ?: -1f
        date_upload = OffsetDateTime.parse(attributes.readableAt).toInstant().toEpochMilli()
        // MangaDex requires crediting the group on every chapter
        scanlator = dto.relationships.filter { it.type == "scanlation_group" }
            .mapNotNull { it.attributes?.name }
            .joinToString(" & ")
            .ifEmpty { if (isPortuguese) "Sem grupo" else "No group" }
    }

    private fun MangaDto.names(type: String): String? = relationships
        .filter { it.type == type }
        .mapNotNull { it.attributes?.name }
        .distinct()
        .joinToString()
        .ifEmpty { null }

    companion object {
        const val UPLOADS_URL = "https://uploads.mangadex.org"

        val json = Json { ignoreUnknownKeys = true }

        private val LINKS_SEPARATOR = Regex("""(?m)^\s*-{3,}\s*$""")
    }
}
