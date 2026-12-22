package mangaapp.source.mangaplus

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class MangaPlusRequestsTest {

    private val requests = MangaPlusRequests()

    @Test
    fun `catalogue asks for the opening chapters of the official group in portuguese`() {
        val url = requests.catalogue(page = 2)

        url.encodedPath shouldBe "/chapter"
        url.queryParameter("offset") shouldBe "100"
        url.queryParameterValues("groups[]") shouldBe listOf("4f1de6a2-f0c5-4ac5-bce5-02c7dbb67deb")
        url.queryParameterValues("translatedLanguage[]") shouldBe listOf("pt-br")
        // Not every series has its first chapter registered as 1
        url.queryParameterValues("chapter[]") shouldBe listOf("1", "2")
        url.queryParameter("includeExternalUrl") shouldBe "1"
    }

    @Test
    fun `latest is ordered by release`() {
        requests.latest(page = 1).queryParameter("order[readableAt]") shouldBe "desc"
    }

    @Test
    fun `search only looks inside the given titles`() {
        val url = requests.mangas(listOf("a", "b"), " one piece ")

        url.queryParameterValues("ids[]") shouldBe listOf("a", "b")
        url.queryParameter("title") shouldBe "one piece"
        url.queryParameter("order[relevance]") shouldBe "desc"
    }

    @Test
    fun `without text the titles are ordered by followers`() {
        val url = requests.mangas(listOf("a"), "")

        url.queryParameter("title") shouldBe null
        url.queryParameter("order[followedCount]") shouldBe "desc"
    }

    @Test
    fun `chapters are limited to the series and the official group`() {
        val url = requests.chapters("id", offset = 100)

        url.queryParameter("manga") shouldBe "id"
        url.queryParameter("offset") shouldBe "100"
        url.queryParameterValues("groups[]") shouldBe listOf("4f1de6a2-f0c5-4ac5-bce5-02c7dbb67deb")
        url.queryParameter("chapter[]") shouldBe null
    }
}
