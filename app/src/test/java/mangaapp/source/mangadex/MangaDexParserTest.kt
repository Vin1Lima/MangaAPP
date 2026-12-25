package mangaapp.source.mangadex

import eu.kanade.tachiyomi.source.model.Filter
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SManga
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldStartWith
import org.junit.jupiter.api.Test

class MangaDexParserTest {

    private fun fixture(name: String): String =
        checkNotNull(javaClass.getResource("/mangadex/$name.json")).readText()

    private val portuguese = MangaDexParser("pt-br")

    @Test
    fun `reads manga list from a real response`() {
        val mangas = portuguese.mangaList(fixture("manga")).mangas

        mangas.map { it.url } shouldContainExactly listOf(
            "/manga/32d76d19-8a05-4db0-9fc2-e0b0648fe9d0",
            "/manga/aa6c76f7-5f5f-46b6-a800-911145f81b9b",
        )
        mangas[1].author shouldBe "Fukuda Shinichi"
        mangas[1].artist shouldBe "Fukuda Shinichi"
        mangas[1].status shouldBe SManga.COMPLETED
        mangas[1].thumbnail_url shouldBe
            "https://uploads.mangadex.org/covers/aa6c76f7-5f5f-46b6-a800-911145f81b9b/" +
            "d3e909b9-c667-48a5-beec-ac96f23fa228.jpg.512.jpg"
    }

    @Test
    fun `prefers a readable title over the romanized one`() {
        portuguese.mangaList(fixture("manga")).mangas.map { it.title } shouldContainExactly
            listOf("Solo Leveling", "My Dress-Up Darling")
    }

    @Test
    fun `accepts empty maps sent as arrays`() {
        val body = """{"data":[{"id":"x","attributes":{"title":{"ja-ro":"Nome"},"altTitles":[],"description":[],
            "status":"hiatus","tags":[]},"relationships":[]}],"limit":1,"offset":0,"total":1}"""

        val manga = portuguese.mangaList(body).mangas.single()

        manga.title shouldBe "Nome"
        manga.description shouldBe null
        manga.status shouldBe SManga.ON_HIATUS
        manga.thumbnail_url shouldBe null
    }

    @Test
    fun `translates genres to portuguese only in the portuguese source`() {
        val body = """{"data":[{"id":"x","attributes":{"title":{"en":"A"},"publicationDemographic":"shounen",
            "contentRating":"suggestive","tags":[
            {"id":"391b0423-d847-456f-aff0-8b0cfc03066b","attributes":{"name":{"en":"Action"}}},
            {"id":"desconhecida","attributes":{"name":{"en":"Brand New"}}}]}}],"limit":1,"offset":0,"total":1}"""

        portuguese.mangaList(body).mangas.single().getGenres()!! shouldContainExactly
            listOf("Shounen", "Ação", "Brand New")
        MangaDexParser("en").mangaList(body).mangas.single().getGenres()!! shouldContain "Action"
    }

    @Test
    fun `drops the list of links below the synopsis`() {
        fun description(text: String) = portuguese.mangaList(
            """{"data":[{"id":"x","attributes":{"title":{"en":"A"},"description":{"pt-br":"$text"}}}]}""",
        ).mangas.single().description

        description("Um herói - e só.\\n\\n---\\n\\n- [Loja](https://a.test)") shouldBe "Um herói - e só."
        description("Sem links") shouldBe "Sem links"
        description("---\\n- [Loja](https://a.test)") shouldBe null
    }

    @Test
    fun `knows when there is another page`() {
        fun page(offset: Int, total: Int) =
            portuguese.mangaList("""{"data":[],"limit":20,"offset":$offset,"total":$total}""").hasNextPage

        page(0, 21) shouldBe true
        page(20, 40) shouldBe false
        // The API refuses offset + limit above 10000
        page(9980, 13228) shouldBe false
    }

    @Test
    fun `reads chapters and credits the scanlation group`() {
        val feed = portuguese.chapterFeed(fixture("feed"))

        feed.chapters.map { it.name } shouldContainExactly
            listOf("Vol.1 Cap.3", "Vol.1 Cap.2", "Vol.1 Cap.1 - Ch. 01")
        val first = feed.chapters.first()
        first.url shouldBe "/chapter/82625848-f46c-4a7d-b07e-f276dc575492"
        first.chapter_number shouldBe 3f
        first.scanlator shouldBe "Mega-Scan"
        first.date_upload shouldBe 1773924297000L
    }

    @Test
    fun `skips chapters that cannot be read in the app`() {
        fun chapter(id: String, extra: String) =
            """{"id":"$id","attributes":{"chapter":"1","readableAt":"2026-01-01T00:00:00+00:00",$extra},
                "relationships":[]}"""
        val body = """{"data":[
            ${chapter("externo", """"pages":0,"externalUrl":"https://exemplo.test"""")},
            ${chapter("removido", """"pages":5,"isUnavailable":true""")},
            ${chapter("bom", """"pages":5""")}],"limit":500,"offset":0,"total":3}"""

        val chapters = portuguese.chapterFeed(body).chapters

        chapters.map { it.url } shouldContainExactly listOf("/chapter/bom")
        chapters.single().scanlator shouldBe "Sem grupo"
    }

    @Test
    fun `names a chapter without number as oneshot`() {
        val body = """{"data":[{"id":"a","attributes":{"chapter":null,"title":null,"pages":3,
            "readableAt":"2026-01-01T00:00:00+00:00"},"relationships":[]}],"limit":500,"offset":0,"total":1}"""

        portuguese.chapterFeed(body).chapters.single().name shouldBe "Oneshot"
    }

    @Test
    fun `page keys do not depend on the temporary image server`() {
        val (server, pages) = portuguese.pages("cap", fixture("athome"))

        server shouldBe "https://cmdxd98sb0x3yprd.mangadex.network"
        pages.size shouldBe 3
        pages.forEach {
            portuguese.chapterId(it) shouldBe "cap"
            it.imageUrl!! shouldStartWith "/data/adf03ff581aa14de0bacdc77e9365f2d/"
        }
    }

    @Test
    fun `cached pages work between this source and the extension`() {
        val url = "https://no.test,https://api.mangadex.org/at-home/server/cap?forcePort443=true,17"
        val fromExtension = Page(0, url, "/data/h/1.png")
        portuguese.chapterId(fromExtension) shouldBe "cap"

        // The extension reads exactly three parts, with the time in the last one
        val (_, tokenUrl, time) = portuguese.pages("cap", fixture("athome")).second.first().url.split(",")
        tokenUrl shouldBe "https://api.mangadex.org/at-home/server/cap"
        time.toLong() shouldBe 0L
    }

    @Test
    fun `every known genre shown on a manga has a filter with the same name`() {
        listOf("pt-br" to true, "en" to false).forEach { (language, isPortuguese) ->
            val filterNames = mangaDexFilters(isPortuguese).filterIsInstance<Filter.Group<*>>()
                .flatMap { it.state }.filterIsInstance<Filter<*>>().map { it.name }
            val tags = tagNames.keys.joinToString { """{"id":"$it","attributes":{"name":{"en":"?"}}}""" }
            val body = """{"data":[{"id":"x","attributes":{"title":{"en":"A"},"contentRating":"erotica",
                "publicationDemographic":"josei","tags":[$tags]}}],"limit":1,"offset":0,"total":1}"""

            val genres = MangaDexParser(language).mangaList(body).mangas.single().getGenres()!!

            (genres - filterNames.toSet()) shouldBe emptyList()
        }
    }

    @Test
    fun `lists the names of a work with the one in the language as title`() {
        val body = """{"data":[{"id":"x","attributes":{"title":{"ja-ro":"Shingeki no Kyojin"},"altTitles":[
            {"en":"Attack on Titan"},{"ja-ro":"SnK"},{"pt-br":"Ataque dos titãs"}]}},
            {"id":"sem-nome","attributes":{"title":[],"altTitles":[]}}],"limit":20,"offset":0,"total":2}"""

        val work = portuguese.knownWorks(body).works.single()

        work.title shouldBe "Ataque dos titãs"
        work.names shouldContainExactly listOf("Shingeki no Kyojin", "Attack on Titan", "SnK", "Ataque dos titãs")
        work.searchNames shouldContainExactly listOf("Ataque dos titãs", "Attack on Titan", "Shingeki no Kyojin")
    }
}
