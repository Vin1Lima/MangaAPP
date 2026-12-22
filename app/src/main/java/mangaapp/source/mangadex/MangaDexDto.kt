package mangaapp.source.mangadex

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

private const val MAX_RESULTS = 10_000

@Serializable
internal class ListDto<T>(
    val data: List<T> = emptyList(),
    val limit: Int = 0,
    val offset: Int = 0,
    val total: Int = 0,
) {
    // The API refuses requests where offset + limit goes past MAX_RESULTS
    val hasNextPage: Boolean
        get() = offset + limit < minOf(total, MAX_RESULTS)
}

@Serializable
internal class EntityDto<T>(val data: T)

@Serializable
internal class MangaDto(
    val id: String,
    val attributes: MangaAttributesDto,
    val relationships: List<RelationshipDto> = emptyList(),
)

/** Localized maps are [JsonElement] because the API sends an empty map as `[]`. */
@Serializable
internal class MangaAttributesDto(
    val title: JsonElement? = null,
    val altTitles: List<JsonElement> = emptyList(),
    val description: JsonElement? = null,
    val status: String? = null,
    val publicationDemographic: String? = null,
    val contentRating: String? = null,
    val tags: List<TagDto> = emptyList(),
)

@Serializable
internal class TagDto(val id: String, val attributes: TagAttributesDto)

@Serializable
internal class TagAttributesDto(val name: JsonElement? = null)

@Serializable
internal class RelationshipDto(
    val id: String,
    val type: String,
    val attributes: RelationshipAttributesDto? = null,
)

@Serializable
internal class RelationshipAttributesDto(val name: String? = null, val fileName: String? = null)

@Serializable
internal class ChapterDto(
    val id: String,
    val attributes: ChapterAttributesDto,
    val relationships: List<RelationshipDto> = emptyList(),
)

@Serializable
internal class ChapterAttributesDto(
    val volume: String? = null,
    val chapter: String? = null,
    val title: String? = null,
    val pages: Int = 0,
    val externalUrl: String? = null,
    val isUnavailable: Boolean = false,
    val readableAt: String,
)

@Serializable
internal class AtHomeDto(val baseUrl: String, val chapter: AtHomeChapterDto)

@Serializable
internal class AtHomeChapterDto(val hash: String, val data: List<String>)

@Serializable
internal class AtHomeReport(
    val url: String,
    val success: Boolean,
    val cached: Boolean,
    val bytes: Long,
    val duration: Long,
)

internal fun JsonElement?.localized(): Map<String, String> =
    (this as? JsonObject).orEmpty()
        .mapNotNull { (language, text) -> text.jsonPrimitive.contentOrNull?.let { language to it } }
        .toMap()
