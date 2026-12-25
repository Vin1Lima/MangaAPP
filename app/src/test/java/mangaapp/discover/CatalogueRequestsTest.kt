package mangaapp.discover

import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Test

class CatalogueRequestsTest {

    private val filtered = CatalogueFilter(
        order = CatalogueOrder.TopRated,
        genre = Genre.SciFi,
        type = WorkType.Manhwa,
        status = WorkStatus.Completed,
    )

    @Test
    fun `MangaBaka never brings adult works or novels`() {
        val url = CatalogueRequests.mangaBaka(CatalogueFilter(), page = 2)

        url.queryParameter("sort_by") shouldBe "popularity_asc"
        url.queryParameter("page") shouldBe "2"
        url.queryParameterValues("type") shouldContainExactly listOf("manga", "manhwa", "manhua")
        url.queryParameterValues("genre_not") shouldContain "hentai"
        url.queryParameter("not_content_rating") shouldBe "pornographic"
    }

    @Test
    fun `each service gets the filters in its own words`() {
        CatalogueRequests.mangaBaka(filtered, 1).run {
            queryParameter("sort_by") shouldBe "score_desc"
            queryParameter("genre") shouldBe "sci-fi"
            queryParameterValues("type") shouldContainExactly listOf("manhwa")
            queryParameter("status") shouldBe "completed"
        }
        CatalogueRequests.kitsu(filtered, 3).run {
            queryParameter("sort") shouldBe "ratingRank"
            queryParameter("filter[categories]") shouldBe "science-fiction"
            queryParameter("page[offset]") shouldBe "40"
        }
        CatalogueRequests.myAnimeList(filtered, 2).run {
            queryParameter("ranking_type") shouldBe "manhwa"
            queryParameter("offset") shouldBe "300"
        }
    }

    @Test
    fun `AniList only gets the filters that were chosen`() {
        fun variables(filter: CatalogueFilter) =
            Json.parseToJsonElement(CatalogueRequests.aniList(filter, 1)).jsonObject["variables"]!!.jsonObject

        variables(CatalogueFilter()).keys shouldBe setOf("page", "sort", "adult")
        variables(filtered).run {
            this["genre"]!!.jsonPrimitive.content shouldBe "Sci-Fi"
            this["country"]!!.jsonPrimitive.content shouldBe "KR"
            this["sort"]!!.jsonArray.single().jsonPrimitive.content shouldBe "SCORE_DESC"
        }
        // The demographics aren't genres there
        variables(CatalogueFilter(genre = Genre.Seinen)).run {
            this["tag"]!!.jsonPrimitive.content shouldBe "Seinen"
            containsKey("genre") shouldBe false
        }
    }

    @Test
    fun `changing to a service without the order goes back to popular`() {
        val trending = CatalogueFilter(RankingService.AniList, CatalogueOrder.Trending, Genre.Action)

        trending.with(RankingService.Kitsu) shouldBe
            CatalogueFilter(RankingService.Kitsu, CatalogueOrder.Popular, Genre.Action)
    }

    @Test
    fun `yaoi adds to the other filters`() {
        val yaoi = filtered.copy(isYaoi = true)

        CatalogueRequests.mangaBaka(yaoi, 1).run {
            queryParameterValues("genre").toSet() shouldBe setOf("boys_love", "sci-fi")
            queryParameterValues("not_content_rating") shouldContainExactly listOf("pornographic", "erotica")
        }
        CatalogueRequests.kitsu(yaoi, 1).queryParameter("filter[categories]") shouldBe "shounen-ai,science-fiction"
        CatalogueRequests.kitsu(CatalogueFilter(), 1).queryParameter("filter[categories]") shouldBe null

        fun variables(filter: CatalogueFilter) =
            Json.parseToJsonElement(CatalogueRequests.aniList(filter, 1)).jsonObject["variables"]!!.jsonObject
        variables(yaoi).run {
            this["tag"]!!.jsonPrimitive.content shouldBe "Boys' Love"
            this["genre"]!!.jsonPrimitive.content shouldBe "Sci-Fi"
        }
        variables(yaoi.copy(genre = Genre.Seinen))["tag"]!!.jsonPrimitive.content shouldBe "Boys' Love"
    }

    @Test
    fun `clearing the filters stays in the same part of the catalogue`() {
        val yaoi = filtered.copy(service = RankingService.Kitsu, isYaoi = true)

        yaoi.cleared() shouldBe CatalogueFilter(RankingService.Kitsu, CatalogueOrder.TopRated, isYaoi = true)
        yaoi.with(RankingService.AniList).isYaoi shouldBe true
    }

    private val adult = CatalogueFilter(isYaoi = true, showsAdult = true)
    private val search = CatalogueFilter(isYaoi = true, query = "ten count")

    private fun aniList(filter: CatalogueFilter) =
        Json.parseToJsonElement(CatalogueRequests.aniList(filter, 1)).jsonObject["variables"]!!.jsonObject

    @Test
    fun `adult works only come in yaoi, when turned on or looked for`() {
        CatalogueFilter(isYaoi = true).includesAdult shouldBe false
        CatalogueFilter(showsAdult = true, query = "x").includesAdult shouldBe false
        adult.includesAdult shouldBe true
        search.includesAdult shouldBe true
    }

    @Test
    fun `adult yaoi never brings the ones with minors`() {
        listOf(adult, search).forEach { filter ->
            CatalogueRequests.mangaBaka(filter, 1).run {
                queryParameterValues("not_content_rating") shouldContainExactly emptyList()
                queryParameterValues("genre_not") shouldContainExactly listOf("lolicon", "shotacon")
            }
            aniList(filter).run {
                containsKey("adult") shouldBe false
                this["tagsNot"]!!.jsonArray.map { it.jsonPrimitive.content } shouldContainExactly
                    listOf("Shota", "Loli")
            }
            CatalogueRequests.kitsu(filter, 1).queryParameter("filter[categories]") shouldBe "shounen-ai"
        }
        aniList(CatalogueFilter())["adult"]!!.jsonPrimitive.content shouldBe "false"
    }

    @Test
    fun `each service is asked for the name`() {
        CatalogueRequests.mangaBaka(search, 1).run {
            queryParameter("q") shouldBe "ten count"
            queryParameter("sort_by") shouldBe null
        }
        CatalogueRequests.myAnimeList(search, 2).run {
            encodedPath shouldBe "/v2/manga"
            queryParameter("q") shouldBe "ten count"
            queryParameter("nsfw") shouldBe "true"
            queryParameter("offset") shouldBe "100"
        }
        CatalogueRequests.kitsu(search, 1).queryParameter("filter[text]") shouldBe "ten count"
        aniList(search).run {
            this["search"]!!.jsonPrimitive.content shouldBe "ten count"
            this["sort"]!!.jsonArray.single().jsonPrimitive.content shouldBe "SEARCH_MATCH"
        }
    }

    @Test
    fun `clearing the filters keeps the search`() {
        search.copy(genre = Genre.Drama).cleared() shouldBe search
        search.with(RankingService.MyAnimeList).isQueryTooShort shouldBe false
        search.copy(service = RankingService.MyAnimeList, query = "te").isQueryTooShort shouldBe true
    }
}
