package mangaapp.source.namicomi

import eu.kanade.tachiyomi.source.model.SManga
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class NamiComiParserTest {

    private val parser = NamiComiParser()

    private fun chapters(vararg responses: String) =
        parser.readableChapters(responses.toList(), "x", SManga.ONGOING)

    private fun response(address: String, number: String? = "1") =
        """{"data":[{"id":"a","attributes":{"chapter":${number?.let { "\"$it\"" }},"externalUrl":"$address",
            "readableAt":"2026-01-01T00:00:00+00:00"}}],"limit":100,"offset":0,"total":1}"""

    @Test
    fun `keeps every chapter from the highest number to the lowest`() {
        val body = checkNotNull(javaClass.getResource("/namicomi/trifolium.json")).readText()

        chapters(body).map { it.chapter_number } shouldContainExactly
            listOf(3.5f, 3f, 2.6f, 2.5f, 2f, 1.5f, 1f)
    }

    @Test
    fun `both kinds of address open the reader in portuguese`() {
        listOf(
            "https://namicomi.com/c/g3AcvnPb?utm_source=md",
            "https://namicomi.com/pt-br/chapter/g3AcvnPb?utm_source=md",
            "https://namicomi.com/en/chapter/g3AcvnPb",
        ).forEach { address ->
            chapters(response(address)).map { it.url } shouldContainExactly listOf("/pt-br/chapter/g3AcvnPb")
        }
    }

    @Test
    fun `ignores addresses that are not a chapter of the site`() {
        listOf(
            "https://namicomi.com/",
            "https://namicomi.com/pt-br/title/g3AcvnPb",
            "https://namicomi.com.exemplo.test/c/g3AcvnPb",
            "nada",
        ).forEach { chapters(response(it)) shouldBe emptyList() }
    }

    @Test
    fun `credits the site and accepts stories without chapter number`() {
        val chapter = chapters(response("https://namicomi.com/c/abc", number = null)).single()

        chapter.name shouldBe "Oneshot"
        chapter.scanlator shouldBe "NamiComi"
    }

    @Test
    fun `the same chapter is listed once`() {
        chapters(
            response("https://namicomi.com/c/abc"),
            response("https://namicomi.com/en/chapter/abc"),
        ).size shouldBe 1
    }
}
