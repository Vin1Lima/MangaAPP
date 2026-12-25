package mangaapp.discover

import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class CatalogueParserTest {

    @Test
    fun `MangaBaka gives the name in Portuguese and the scores of the services`() {
        val page = CatalogueParser.mangaBaka(
            """
            {"status":200,"pagination":{"next":"https://api.mangabaka.org/v1/series/search?page=2"},"data":[{
              "id":7,"title":"ATTACK ON TITAN","romanized_title":"Shingeki no Kyojin",
              "canonical_url":"https://mangabaka.org/manga/7/AOT","type":"manga","status":"completed","year":2009,
              "rating":84.9,"description":"Um<br><br>**dois** &amp; três","genres":["action","slice_of_life"],
              "cover":{"raw":{"url":"raw"},"x250":{"x1":"x1","x2":"x2","x3":null}},
              "titles":[
                {"language":"en","title":"AoT","traits":[],"is_primary":false},
                {"language":"en","title":"ATTACK ON TITAN","traits":["official"],"is_primary":true},
                {"language":"pt","title":"Ataque dos Titãs","traits":[],"is_primary":true}],
              "source":{"anilist":{"id":1,"rating":8.4,"rating_normalized":84},
                "anime_planet":{"id":"aot","rating":4.6,"rating_normalized":92},
                "my_anime_list":{"id":2,"rating":8.56,"rating_normalized":86},
                "kitsu":{"id":null,"rating":null,"rating_normalized":null}}}]}
            """,
            page = 1,
        )

        page.nextPage shouldBe 2
        val entry = page.entries.single()
        entry.title shouldBe "Ataque dos Titãs"
        entry.names shouldContainExactly listOf("Ataque dos Titãs", "ATTACK ON TITAN", "Shingeki no Kyojin")
        entry.coverUrl shouldBe "x2"
        entry.synopsis shouldBe "Um\n\ndois & três"
        entry.genres shouldContainExactly listOf("Action", "Slice Of Life")
        entry.type shouldBe WorkType.Manga
        entry.status shouldBe WorkStatus.Completed
        entry.scores shouldContainExactly listOf(
            ServiceScore("MyAnimeList", 8.56),
            ServiceScore("AniList", 8.4),
            ServiceScore("Anime-Planet", 9.2),
        )
    }

    private val myAnimeList = """
        {"data":[
          {"node":{"id":2,"title":"Berserk","mean":9.46,"media_type":"manga","nsfw":"white","status":"currently_publishing",
            "start_date":"1989-08-25","genres":[{"id":1,"name":"Action"}],"alternative_titles":{"en":""}}},
          {"node":{"id":3,"title":"Um romance","media_type":"light_novel","nsfw":"white","genres":[{"id":1,"name":"Action"}]}},
          {"node":{"id":4,"title":"Adulto","media_type":"manga","nsfw":"black","genres":[{"id":1,"name":"Action"}]}},
          {"node":{"id":5,"title":"Erótico","media_type":"manga","nsfw":"gray","genres":[{"id":49,"name":"Erotica"}]}},
          {"node":{"id":6,"title":"Na Honjaman Level Up","media_type":"manhwa","nsfw":"white","status":"finished",
            "genres":[{"id":22,"name":"Romance"}],"alternative_titles":{"en":"Solo Leveling"}}}],
         "paging":{}}
    """

    @Test
    fun `MyAnimeList leaves out novels and adult works`() {
        val page = CatalogueParser.myAnimeList(myAnimeList, 1, CatalogueFilter(RankingService.MyAnimeList))

        page.nextPage shouldBe null
        page.entries.map { it.title } shouldContainExactly listOf("Berserk", "Solo Leveling")
        page.entries.first().run {
            score shouldBe 9.46
            year shouldBe 1989
            url shouldBe "https://myanimelist.net/manga/2"
        }
        page.entries.last().names shouldContainExactly listOf("Solo Leveling", "Na Honjaman Level Up")
    }

    @Test
    fun `MyAnimeList is filtered by the app`() {
        fun titles(filter: CatalogueFilter) =
            CatalogueParser.myAnimeList(myAnimeList, 1, filter).entries.map { it.title }

        titles(CatalogueFilter(genre = Genre.Romance)) shouldContainExactly listOf("Solo Leveling")
        titles(CatalogueFilter(type = WorkType.Manga)) shouldContainExactly listOf("Berserk")
        titles(CatalogueFilter(status = WorkStatus.Completed)) shouldContainExactly listOf("Solo Leveling")
        titles(CatalogueFilter(genre = Genre.Romance, type = WorkType.Manga)) shouldBe emptyList()
    }

    @Test
    fun `reads AniList`() {
        val page = CatalogueParser.aniList(
            """
            {"data":{"Page":{"pageInfo":{"hasNextPage":true},"media":[{"id":30013,"title":{"romaji":"ONE PIECE","english":null},
              "coverImage":{"large":"capa"},"averageScore":91,"siteUrl":"https://anilist.co/manga/30013","description":null,
              "genres":["Action"],"countryOfOrigin":"JP","status":"RELEASING","startDate":{"year":1997}}]}}}
            """,
            page = 3,
            filter = CatalogueFilter(RankingService.AniList),
        )

        page.nextPage shouldBe 4
        page.entries.single().run {
            title shouldBe "ONE PIECE"
            score shouldBe 9.1
            type shouldBe WorkType.Manga
            status shouldBe WorkStatus.Ongoing
            synopsis shouldBe null
        }
    }

    @Test
    fun `reads Kitsu without adult works`() {
        val page = CatalogueParser.kitsu(
            """
            {"data":[
              {"id":"38","attributes":{"canonicalTitle":"One Piece","titles":{"en":null,"en_jp":"One Piece","ja_jp":"x"},
                "slug":"one-piece","averageRating":"85.07","posterImage":{"small":"p","medium":"m"},"ageRating":"PG",
                "subtype":"manga","status":"current","startDate":"1997-07-22"}},
              {"id":"39","attributes":{"canonicalTitle":"Adulto","ageRating":"R18"}}],
             "links":{"next":"https://kitsu.app/api/edge/manga?page"}}
            """,
            page = 1,
        )

        page.nextPage shouldBe 2
        page.entries.single().run {
            title shouldBe "One Piece"
            names shouldContainExactly listOf("One Piece")
            url shouldBe "https://kitsu.app/manga/one-piece"
            coverUrl shouldBe "m"
        }
    }

    @Test
    fun `another service completes a work without replacing its own score`() {
        val other = CatalogueParser.mangaBakaLookup(
            """
            {"status":200,"data":{"source_response":null,"series":[{"id":1,"title":"BERSERK","genres":["action"],
              "titles":[{"language":"pt-br","title":"Berserk BR","traits":["official"],"is_primary":true}],
              "source":{"my_anime_list":{"rating":9.0},"kitsu":{"rating":8.4}}}]}}
            """,
        )!!
        val entry = CatalogueParser.myAnimeList(myAnimeList, 1, CatalogueFilter()).entries.first().completedWith(other)

        entry.names shouldContainExactly listOf("Berserk BR", "Berserk")
        entry.genres shouldContainExactly listOf("Action")
        entry.allScores() shouldContainExactly listOf(ServiceScore("MyAnimeList", 9.46), ServiceScore("Kitsu", 8.4))
        CatalogueParser.mangaBakaLookup("""{"data":{"series":[]}}""") shouldBe null
    }

    @Test
    fun `MyAnimeList only has yaoi when asked, without the explicit ones`() {
        fun node(title: String, vararg genres: String) = """{"node":{"id":${title.hashCode()},"title":"$title",
            "media_type":"manga","nsfw":"gray","genres":[${genres.joinToString { """{"id":1,"name":"$it"}""" }}]}}"""
        val nodes = listOf(
            node("Given", "Boys Love", "Drama"),
            node("Ten Count", "Boys Love", "Erotica"),
            node("Berserk", "Action"),
        )
        val body = """{"data":[${nodes.joinToString()}],"paging":{}}"""

        CatalogueParser.myAnimeList(body, 1, CatalogueFilter(isYaoi = true)).entries.map { it.title } shouldBe
            listOf("Given")
        CatalogueParser.myAnimeList(body, 1, CatalogueFilter()).entries.map { it.title } shouldBe
            listOf("Given", "Berserk")
    }

    @Test
    fun `AniList leaves the demographics of yaoi to the app`() {
        fun media(id: Int, tag: String) =
            """{"id":$id,"title":{"romaji":"Obra $id"},"tags":[{"name":"Boys' Love"},{"name":"$tag"}]}"""
        val body = """{"data":{"Page":{"pageInfo":{"hasNextPage":false},
            "media":[${media(1, "Seinen")},${media(2, "Josei")}]}}}"""
        fun ids(filter: CatalogueFilter) = CatalogueParser.aniList(body, 1, filter).entries.map { it.id }

        ids(CatalogueFilter(genre = Genre.Seinen, isYaoi = true)) shouldBe listOf("1")
        ids(CatalogueFilter(genre = Genre.Drama, isYaoi = true)) shouldBe listOf("1", "2")
        ids(CatalogueFilter(genre = Genre.Seinen)) shouldBe listOf("1", "2")
    }

    private val adultYaoi = CatalogueFilter(isYaoi = true, showsAdult = true)

    @Test
    fun `MyAnimeList brings adult yaoi when asked, but never hentai`() {
        fun node(title: String, genre: String) = """{"node":{"id":${title.hashCode()},"title":"$title",
            "media_type":"manga","nsfw":"gray","genres":[{"id":1,"name":"Boys Love"},{"id":2,"name":"$genre"}]}}"""
        val body = """{"data":[${node("Ten Count", "Erotica")},${node("Outro", "Hentai")}],"paging":{}}"""

        CatalogueParser.myAnimeList(body, 1, adultYaoi).entries.map { it.title to it.isAdult } shouldBe
            listOf("Ten Count" to true)
    }

    @Test
    fun `yaoi with minors is left out even when the service lets it through`() {
        fun series(id: Int, tags: String = "", synopsis: String = "") =
            """{"id":$id,"title":"Obra $id","tags":[$tags],"description":"$synopsis","content_rating":"erotica"}"""
        val list = listOf(
            series(1, tags = "\"Office Romance\""),
            series(2, tags = "\"Shota Uke\""),
            series(3, tags = "\"Pedophilia\""),
            series(4, synopsis = "A shotacon story"),
            series(5, synopsis = "A boy in lolita fashion"),
        )
        val body = """{"data":[${list.joinToString()}],"pagination":{}}"""

        CatalogueParser.mangaBaka(body, 1, adultYaoi).entries.map { it.id } shouldBe listOf("1", "5")

        fun media(id: Int, tag: String) =
            """{"id":$id,"title":{"romaji":"Obra $id"},"isAdult":true,"tags":[{"name":"Boys' Love"},{"name":"$tag"}]}"""
        val aniList = """{"data":{"Page":{"pageInfo":{"hasNextPage":false},
            "media":[${media(1, "Seinen")},${media(2, "Shota")}]}}}"""
        CatalogueParser.aniList(aniList, 1, adultYaoi).entries.map { it.id } shouldBe listOf("1")
    }
}
