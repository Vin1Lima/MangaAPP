package mangaapp.search

import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.model.StubSource
import kotlin.time.Duration.Companion.seconds

class WorkChaptersTest {

    private fun source(
        name: String,
        vararg numbers: Double?,
        lang: String = "pt-BR",
        newest: Double? = numbers.filterNotNull().maxOrNull(),
    ): RatedOption {
        val id = name.hashCode().toLong()
        val option = WorkOption(StubSource(id = id, lang = lang, name = name), Manga.create().copy(id = id))
        val chapters = numbers.mapIndexed { index, number ->
            FoundChapter(number, Chapter.create().copy(url = "/$name/$index", name = "$name $number"))
        }
        val check = SourceCheck.Done(numbers.size, newest, 1.seconds, chapters = chapters)
        return RatedOption(option, check, score = 50, reasons = emptyList())
    }

    private fun numbers(vararg numbers: Number) = numbers.map { it.toDouble() }.toTypedArray()

    private fun merge(vararg options: RatedOption) =
        mergeChapters(options.toList()) { languageRank(it.source.lang, "pt") }

    private fun WorkChapter.sources() = versions.map { it.option.source.name }

    @Test
    fun `puts together what each source has, the newest first`() {
        val chapters = merge(source("A", *numbers(3, 2, 1)), source("B", *numbers(1, 2, 3, 4, 5)))

        chapters.map { it.number } shouldContainExactly listOf(5.0, 4.0, 3.0, 2.0, 1.0)
        chapters.first().sources() shouldContainExactly listOf("B")
        chapters.last().sources() shouldContainExactly listOf("A", "B")
    }

    @Test
    fun `a chapter in the language of the reader comes before a better source`() {
        val chapters = merge(
            source("Inglês", *numbers(1, 2, 3), lang = "en"),
            source("Português", *numbers(1, 2)),
        )

        chapters.map { it.best.option.source.name } shouldContainExactly listOf("Inglês", "Português", "Português")
        chapters.last().sources() shouldContainExactly listOf("Português", "Inglês")
    }

    @Test
    fun `the parts of a chapter don't show up again next to the whole one`() {
        merge(source("A", *numbers(9, 10)), source("B", *numbers(9, 10.1, 10.2)))
            .map { it.number } shouldContainExactly listOf(10.0, 9.0)
        merge(source("A", *numbers(9)), source("B", *numbers(9, 10.1, 10.2)))
            .map { it.number } shouldContainExactly listOf(10.2, 10.1, 9.0)
    }

    @Test
    fun `keeps the extras of the other sources`() {
        merge(source("A", *numbers(10, 11)), source("B", *numbers(10, 10.5)))
            .map { it.number } shouldContainExactly listOf(11.0, 10.5, 10.0)
        // The best source only has the extra
        merge(source("A", *numbers(10.5)), source("B", *numbers(10, 11)))
            .map { it.number } shouldContainExactly listOf(11.0, 10.5, 10.0)
    }

    @Test
    fun `chapters without a trusted number come last and from a single source`() {
        val chapters = merge(
            source("A", 1.0, 2.0, null, 2023.0, newest = 2.0),
            source("B", 1.0, 2.0, null, newest = 2.0),
        )

        chapters.map { it.number } shouldContainExactly listOf(2.0, 1.0, null, null)
        chapters.takeLast(2).map { it.best.chapter.url } shouldContainExactly listOf("/A/2", "/A/3")
    }

    @Test
    fun `follows the best source when nobody has numbers`() {
        val chapters = merge(source("A", null, null), source("B", null))

        chapters.map { it.best.chapter.url } shouldContainExactly listOf("/A/0", "/A/1")
        chapters.map { it.key }.distinct().size shouldBe 2
    }

    @Test
    fun `a chapter listed by several groups is a single one`() {
        val chapters = merge(source("A", *numbers(1, 1, 2)))

        chapters.map { it.number } shouldContainExactly listOf(2.0, 1.0)
        chapters.last().versions.size shouldBe 2
    }

    @Test
    fun `there is nothing without an answer`() {
        merge() shouldBe emptyList()
        merge(source("A").copy(score = null)) shouldBe emptyList()
        merge(source("A").copy(score = null, check = SourceCheck.Failed)) shouldBe emptyList()
    }

    @Test
    fun `what was read in a source counts for all of them`() {
        val chapters = merge(source("A", *numbers(1, 2, 3)))
        val progress = ReadProgress(numbers = setOf(1.0))

        chapters.map(progress::isRead) shouldContainExactly listOf(false, false, true)
        nextToRead(chapters, progress)?.number shouldBe 2.0
    }

    @Test
    fun `goes on where the reader stopped`() {
        val chapters = merge(source("A", *numbers(1, 2, 3)))
        val second = chapters[1]

        nextToRead(chapters, ReadProgress())?.number shouldBe 1.0
        nextToRead(chapters, ReadProgress(numbers = setOf(1.0), started = setOf(second.best.id))) shouldBe second
        nextToRead(chapters, ReadProgress(numbers = setOf(2.0)))?.number shouldBe 3.0
        // A look at the newest one doesn't lose the place
        nextToRead(chapters, ReadProgress(numbers = setOf(1.0, 3.0))) shouldBe second
        nextToRead(chapters, ReadProgress(numbers = setOf(1.0, 2.0, 3.0))) shouldBe null
        nextToRead(emptyList(), ReadProgress()) shouldBe null
    }
}
