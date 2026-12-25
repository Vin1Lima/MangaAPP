package mangaapp.search

import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.model.StubSource
import kotlin.time.Duration.Companion.seconds

class SourceRatingTest {

    private fun option(name: String, lang: String = "pt-BR") =
        WorkOption(StubSource(id = name.hashCode().toLong(), lang = lang, name = name), Manga.create())

    private fun done(chapters: Int, newest: Double? = chapters.toDouble(), seconds: Int = 1) =
        SourceCheck.Done(chapters, newest, seconds.seconds)

    private fun rate(vararg options: Pair<WorkOption, SourceCheck>, language: String = "pt") =
        rateOptions(options.toList(), language) {
            SourceTraits(it.source.lang, isOfficial = it.source.name == "Oficial", isLocal = it.source.lang == "other")
        }

    private fun List<RatedOption>.names() = map { it.option.source.name }

    @Test
    fun `the most complete source comes first`() {
        val rated = rate(option("Metade") to done(50), option("Completa") to done(100))

        rated.names() shouldContainExactly listOf("Completa", "Metade")
        rated.last().reasons shouldContain RatingReason.Behind(50)
    }

    @Test
    fun `notices numbers that start over`() {
        fun chapter(name: String, group: String? = null) = Chapter.create().copy(name = name, scanlator = group)
        val seasons = (1..2).flatMap { season -> List(10) { chapter("T$season C${it + 1}") } }
        val groups = listOf("A", "B").flatMap { group -> List(10) { chapter("$group ${it + 1}", group) } }
        val numbers = List(20) { it % 10 + 1.0 }

        hasNumbersStartingOver(seasons, numbers) shouldBe true
        hasNumbersStartingOver(groups, numbers) shouldBe false
        hasNumbersStartingOver(seasons, List(20) { it + 1.0 }) shouldBe false
        // Only a chapter posted again
        hasNumbersStartingOver(seasons, List(20) { (it + 1.0).coerceAtMost(19.0) }) shouldBe false
    }

    @Test
    fun `being official decides between equal sources`() {
        val rated = rate(option("Outra") to done(10), option("Oficial") to done(10))

        rated.names() shouldContainExactly listOf("Oficial", "Outra")
        rated.first().score shouldBe 100
    }

    @Test
    fun `the language of the reader comes before other languages`() {
        val options = arrayOf(option("Inglês", "en") to done(100), option("Português") to done(90))

        rate(*options).names().first() shouldBe "Português"
        rate(*options, language = "en").names().first() shouldBe "Inglês"
    }

    @Test
    fun `slow sources lose points and say so`() {
        val rated = rate(option("Lenta") to done(10, seconds = 15), option("Rápida") to done(10))

        rated.names() shouldContainExactly listOf("Rápida", "Lenta")
        rated.last().reasons shouldContain RatingReason.Slow
    }

    @Test
    fun `sources without a rating come after the rated ones`() {
        val rated = rate(
            option("Falhou") to SourceCheck.Failed,
            option("Vazia") to done(0, newest = null),
            option("Carregando") to SourceCheck.Loading,
            option("Fraca", "en") to done(1),
            option("Boa") to done(300),
        )

        rated.names() shouldContainExactly listOf("Boa", "Fraca", "Carregando", "Vazia", "Falhou")
        rated.map { it.score != null } shouldContainExactly listOf(true, true, false, false, false)
    }

    @Test
    fun `scores stay between 0 and 100`() {
        val rated = rate(
            option("Oficial") to done(1000),
            option("Pior", "en") to done(1, seconds = 60),
            option("Sem número", "en") to done(1, newest = null, seconds = 60),
        )

        rated.all { it.score!! in 0..100 } shouldBe true
    }

    @Test
    fun `split and repeated chapters count once`() {
        chaptersFound(listOf(1.0, 1.0, 2.1, 2.2, 3.0, -1.0), 1.seconds) shouldBe done(3).copy(isNewestConfirmed = true)
        chaptersFound(listOf(-1.0), 1.seconds) shouldBe done(1, newest = null)
        chaptersFound(emptyList(), 1.seconds) shouldBe done(0, newest = null)
    }

    @Test
    fun `a single wrong number does not decide the newest chapter`() {
        val rated = rate(option("Especial") to done(60, newest = 2023.0), option("Completa") to done(100))

        rated.names() shouldContainExactly listOf("Completa", "Especial")
        rated.none { it.reasons.any { reason -> reason is RatingReason.Behind } } shouldBe true
        rated.last().reasons shouldContain RatingReason.Chapters(60, newest = null)
    }

    @Test
    fun `official sites that only keep the last chapters still tell the newest one`() {
        val official = chaptersFound(listOf(1.0, 2.0, 3.0, 103.0, 104.0, 105.0), 1.seconds)
        val rated = rate(option("Outra") to done(46), option("Oficial") to official)

        rated.last().reasons shouldContain RatingReason.Chapters(6, 105.0)
        rated.first().reasons shouldContain RatingReason.Behind(59)
    }

    @Test
    fun `yearly specials do not count as the newest chapters`() {
        val specials = chaptersFound(List(60) { it + 1.0 } + listOf(2022.0, 2023.0), 1.seconds)
        val rated = rate(option("Especiais") to specials, option("Completa") to done(100))

        rated.names() shouldContainExactly listOf("Completa", "Especiais")
        rated.none { it.reasons.any { reason -> reason is RatingReason.Behind } } shouldBe true
    }

    @Test
    fun `numbers that are not of chapters are ignored`() {
        // Only one title happens to have a number
        chaptersFound(List(50) { -1.0 } + 100.0, 1.seconds) shouldBe done(51, newest = null)
        // The season instead of the chapter
        chaptersFound(List(50) { 1.0 } + List(50) { 2.0 }, 1.seconds) shouldBe done(100, newest = null)
    }
}
