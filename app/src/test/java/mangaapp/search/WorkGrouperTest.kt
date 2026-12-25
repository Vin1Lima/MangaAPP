package mangaapp.search

import eu.kanade.tachiyomi.source.Source
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.model.StubSource

class WorkGrouperTest {

    private var nextId = 0L

    private fun source(name: String) = StubSource(id = name.hashCode().toLong(), lang = "pt-BR", name = name)

    private fun results(vararg found: Pair<String, List<String>>): Map<Source, List<Manga>> =
        found.associate { (name, titles) ->
            val source = source(name)
            source to titles.map { Manga.create().copy(id = nextId++, source = source.id, title = it) }
        }

    private fun group(query: String, results: Map<Source, List<Manga>>, vararg known: KnownWork) =
        WorkGrouper().group(query, results, known.toList())

    private val attackOnTitan = KnownWork(
        id = "aot",
        title = "Ataque dos titãs",
        names = listOf("Shingeki no Kyojin", "Attack on Titan", "SnK", "Ataque dos titãs", "進撃の巨人"),
        searchNames = listOf("Ataque dos titãs", "Attack on Titan", "Shingeki no Kyojin"),
    )

    @Test
    fun `joins titles that only differ in how they are written`() {
        val works = group(
            "one piece",
            results("A" to listOf("One Piece"), "B" to listOf("ONE PIECE (PT-BR)"), "C" to listOf("One-Piece!")),
        )

        works.single().sourceCount shouldBe 3
    }

    @Test
    fun `keeps other editions and novels apart`() {
        val titles = listOf("Solo Leveling", "Solo Leveling (Novel)", "Solo Leveling: Ragnarok")

        group("solo leveling", results("A" to titles)).map { it.title } shouldContainExactly titles
    }

    @Test
    fun `joins the names the catalogue knows for a work`() {
        val work = group(
            "attack on titan",
            results("A" to listOf("Shingeki no Kyojin"), "B" to listOf("Ataque dos Titãs"), "C" to listOf("進撃の巨人")),
            attackOnTitan,
        ).single()

        work.sourceCount shouldBe 3
        work.title shouldBe "Attack on Titan"
        work.otherName shouldBe "Ataque dos titãs"
        work.searchNames shouldContainExactly listOf("Ataque dos titãs", "Shingeki no Kyojin")
    }

    @Test
    fun `a shared name belongs to the most popular work`() {
        val popular = KnownWork(
            id = "1",
            title = "Demon Slayer",
            names = listOf("Kimetsu no Yaiba", "Demon Slayer"),
            searchNames = listOf("Demon Slayer", "Kimetsu no Yaiba"),
        )
        val namesake = KnownWork("2", "Demon Slayer", listOf("Demon Slayer"), listOf("Demon Slayer"))

        val work = group(
            "demon slayer",
            results("A" to listOf("Demon Slayer"), "B" to listOf("Kimetsu no Yaiba")),
            popular,
            namesake,
        ).single()

        work.sourceCount shouldBe 2
        work.searchNames shouldContainExactly listOf("Kimetsu no Yaiba")
    }

    @Test
    fun `tells when works have the same title`() {
        fun known(id: String, title: String) = KnownWork(id, title, listOf(title), listOf(title))
        val works = group(
            "wind",
            results("A" to listOf("Wind Breaker", "Wind Boy")),
            known("1", "Wind Breaker"),
            known("2", "WIND BREAKER"),
            known("3", "Wind Boy"),
        )

        works.associate { it.title to it.sharesTitle } shouldBe mapOf("Wind Breaker" to true, "Wind Boy" to false)
    }

    @Test
    fun `the closest name comes first when equally relevant`() {
        val works = group(
            "shingeki",
            results("A" to listOf("Shingeki no Kyojin: Lost Girls", "Attack on Titan")),
            attackOnTitan,
        )

        works.map { it.title } shouldContainExactly listOf("Ataque dos titãs", "Shingeki no Kyojin: Lost Girls")
    }

    @Test
    fun `puts the searched title first and unrelated ones last`() {
        val works = group(
            "one piece",
            results(
                "A" to listOf("Naruto", "Cursed One Piece", "One Piece Academy", "One Piece"),
                "B" to listOf("Naruto"),
            ),
        )

        works.map { it.title } shouldContainExactly
            listOf("One Piece", "One Piece Academy", "Cursed One Piece", "Naruto")
    }

    @Test
    fun `works in more sources come first when equally relevant`() {
        val works = group("piece", results("A" to listOf("Piece A", "Piece B"), "B" to listOf("Piece B")))

        works.map { it.title } shouldContainExactly listOf("Piece B", "Piece A")
    }

    @Test
    fun `titles made only of symbols stay apart`() {
        group("x", results("A" to listOf("!!", "??"))).size shouldBe 2
    }

    @Test
    fun `every work has its own key`() {
        val works = group(
            "titan",
            results("A" to listOf("Shingeki no Kyojin", "Titan", "SnK"), "B" to listOf("Attack on Titan")),
            attackOnTitan,
        )

        works.map { it.key }.distinct().size shouldBe works.size
    }
}
