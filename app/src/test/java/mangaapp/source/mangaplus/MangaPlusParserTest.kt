package mangaapp.source.mangaplus

import eu.kanade.tachiyomi.source.model.SManga
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class MangaPlusParserTest {

    private fun fixture(name: String): String =
        checkNotNull(javaClass.getResource("/mangaplus/$name.json")).readText()

    private val parser = MangaPlusParser()

    private fun chapters(name: String, mangaId: String = "x", status: Int = SManga.ONGOING) =
        parser.readableChapters(listOf(fixture(name)), mangaId, status)

    @Test
    fun `ongoing series keep the first and the latest three chapters`() {
        chapters("onepiece").map { it.chapter_number } shouldContainExactly
            listOf(1202f, 1201f, 1200f, 3f, 2f, 1f)
    }

    @Test
    fun `completed series only keep the first three chapters`() {
        chapters("onepiece", status = SManga.COMPLETED).map { it.chapter_number } shouldContainExactly
            listOf(3f, 2f, 1f)
    }

    @Test
    fun `series that are free from start to end keep every chapter once`() {
        val chapters = chapters("hitoner", mangaId = "59ef045c-0712-4f15-bb54-52bffd87481b")

        // The response has 19, with chapter 2 repeated
        chapters shouldHaveSize 18
        chapters.first().chapter_number shouldBe 16.5f
        chapters.last().chapter_number shouldBe 2f
    }

    @Test
    fun `uses the entry that has a reader address when a chapter is listed twice`() {
        chapters("kindergarten").map { it.chapter_number } shouldContainExactly
            listOf(150.5f, 150f, 149f, 3f, 2f, 1f)
    }

    @Test
    fun `chapters point to the official reader and credit it`() {
        val chapter = chapters("onepiece").first()

        chapter.url shouldBe "/viewer/5001299"
        chapter.scanlator shouldBe "MANGA Plus"
        chapter.name.startsWith("Cap.1202") shouldBe true
    }

    @Test
    fun `only accepts addresses of the official reader`() {
        fun urls(address: String) = parser.readableChapters(
            listOf(
                """{"data":[{"id":"a","attributes":{"chapter":"1","externalUrl":"$address",
                    "readableAt":"2026-01-01T00:00:00+00:00"}}],"limit":100,"offset":0,"total":1}""",
            ),
            "x",
            SManga.ONGOING,
        ).map { it.url }

        urls("https://mangaplus.shueisha.co.jp/viewer/12") shouldContainExactly listOf("/viewer/12")
        urls("https://mangaplus.shueisha.co.jp/") shouldBe emptyList()
        urls("https://exemplo.test/viewer/12") shouldBe emptyList()
        urls("https://mangaplus.shueisha.co.jp.exemplo.test/viewer/12") shouldBe emptyList()
        urls("nada") shouldBe emptyList()
    }

    @Test
    fun `chapters split over several responses are read as one list`() {
        fun page(number: Int) =
            """{"data":[{"id":"$number","attributes":{"chapter":"$number",
                "externalUrl":"https://mangaplus.shueisha.co.jp/viewer/$number",
                "readableAt":"2026-01-0${number}T00:00:00+00:00"}}],"limit":1,"offset":${number - 1},"total":8}"""

        parser.readableChapters((1..8).map(::page), "x", SManga.ONGOING).map { it.chapter_number } shouldContainExactly
            listOf(8f, 7f, 6f, 3f, 2f, 1f)
    }
}
