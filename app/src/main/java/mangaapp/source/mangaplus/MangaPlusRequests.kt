package mangaapp.source.mangaplus

import mangaapp.source.mangadex.MangaDexRequests
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl

/**
 * MANGA Plus has no public API. MangaDex lists its official releases with a link to the reader, so these are
 * MangaDex addresses.
 */
internal class MangaPlusRequests {

    /** The opening chapters of every series, which is the shortest list that has all of them. */
    fun catalogue(page: Int): HttpUrl = officialChapters((page - 1) * PAGE_SIZE) {
        // Not every series has its first chapter registered as 1
        listOf("1", "2").forEach { addQueryParameter("chapter[]", it) }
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
            addQueryParameter("groups[]", MANGA_PLUS_GROUP)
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
        private const val MANGA_PLUS_GROUP = "4f1de6a2-f0c5-4ac5-bce5-02c7dbb67deb"
    }
}
