package mangaapp.discover

import eu.kanade.tachiyomi.network.NetworkHelper
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.jupiter.api.Test
import java.io.IOException

class CatalogueRepositoryTest {

    private val asked = mutableListOf<String?>()

    /** @param answer the body for each request, or null for no connection. */
    private fun repository(answer: (Int) -> String?): CatalogueRepository {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            asked += chain.request().url.queryParameter("offset")
            val body = answer(asked.size) ?: throw IOException("offline")
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body(body.toResponseBody())
                .build()
        }.build()
        // Answers before the limits of requests, which are added after it
        return CatalogueRepository(mockk<NetworkHelper> { every { this@mockk.client } returns client })
    }

    private fun ranking(id: Int) = """
        {"data":[{"node":{"id":$id,"title":"Obra $id","media_type":"manga","nsfw":"white"}}],"paging":{"next":"x"}}
    """

    private val filter = CatalogueFilter(RankingService.MyAnimeList)

    @Test
    fun `gives up after a few requests with few matches`() = runBlocking<Unit> {
        val page = repository(::ranking).page(filter, 1)

        page.entries.map { it.title } shouldContainExactly listOf("Obra 1", "Obra 2", "Obra 3", "Obra 4")
        page.nextPage shouldBe 5
    }

    @Test
    fun `keeps what was found before a failure`() = runBlocking<Unit> {
        val page = repository { if (it < 3) ranking(it) else null }.page(filter, 1)

        page.entries.map { it.title } shouldContainExactly listOf("Obra 1", "Obra 2")
        page.nextPage shouldBe 3
    }

    @Test
    fun `fails when there is nothing to show`() = runBlocking<Unit> {
        shouldThrow<IOException> { repository { null }.page(filter, 1) }
    }
}
