package mangaapp.source.officialsite

import mangaapp.source.mangadex.MangaDexRequests
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl

/**
 * MangaDex lists the releases of official sites with a link to their readers, so these are MangaDex addresses and the
 * sites themselves are never queried.
 *
 * @param group id of the site among the MangaDex groups.
 * @param openingChapters chapter numbers of which every series has at least one, where `none` is a chapter without
 * number.
 */
internal class OfficialSiteRequests(private val group: String, private val openingChapters: List<String>) {

    /** The opening chapters of every series, which is the shortest list that has all of them. */
    fun catalogue(page: Int): HttpUrl = officialChapters((page - 1) * PAGE_SIZE) {
        openingChapters.forEach { addQueryParameter("chapter[]", it) }
    }

    fun latest(page: Int): HttpUrl = officialChapters((page - 1) * PAGE_SIZE) {
        addQueryParameter("order[readableAt]", "desc")
    }

    fun chapters(mangaId: String, offset: Int): HttpUrl = officialChapters(offset) {
        addQueryParameter("manga", mangaId)
    }

    fun mangas(ids: List<String>, query: String): HttpUrl =
        "${MangaDexRequests.API_URL}/manga".toHttpUrl().newBuilder().apply {
            val text = query.trim()
            addQueryParameter("limit", PAGE_SIZE.toString())
            ids.forEach { addQueryParameter("ids[]", it) }
            if (text.isNotEmpty()) addQueryParameter("title", text)
            addQueryParameter(if (text.isEmpty()) "order[followedCount]" else "order[relevance]", "desc")
            listOf("cover_art", "author", "artist").forEach { addQueryParameter("includes[]", it) }
            ratings()
        }.build()

    private fun officialChapters(offset: Int, block: HttpUrl.Builder.() -> Unit): HttpUrl =
        "${MangaDexRequests.API_URL}/chapter".toHttpUrl().newBuilder().apply {
            addQueryParameter("limit", PAGE_SIZE.toString())
            addQueryParameter("offset", offset.toString())
            addQueryParameter("groups[]", group)
            addQueryParameter("translatedLanguage[]", "pt-br")
            addQueryParameter("includeExternalUrl", "1")
            addQueryParameter("includeFuturePublishAt", "0")
            ratings()
            block()
        }.build()

    private fun HttpUrl.Builder.ratings() =
        listOf("safe", "suggestive").forEach { addQueryParameter("contentRating[]", it) }

    companion object {
        const val PAGE_SIZE = 100
    }
}
