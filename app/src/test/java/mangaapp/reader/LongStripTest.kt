package mangaapp.reader

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class LongStripTest {

    @Test
    fun `knows a work read by scrolling by its genres`() {
        listOf("Manhwa", "manhua", "Webtoon (rolagem)", "Long Strip", "Webtoons").forEach {
            isLongStrip(listOf("Drama", it)) shouldBe true
        }
    }

    @Test
    fun `the others keep the mode of the settings`() {
        isLongStrip(listOf("Drama", "Yaoi", "Manga")) shouldBe false
        isLongStrip(emptyList()) shouldBe false
        isLongStrip(null) shouldBe false
    }

    @Test
    fun `knows the sites that only have works read by scrolling`() {
        listOf("Webcomics", "MangaToon", "Blade Toons", "WEBTOON", "Manta").forEach {
            isLongStrip(null, it) shouldBe true
        }
        listOf("MangaDex", "MANGA Plus", "Comic Fury", "Cartoon Mania", "Mantarraya").forEach {
            isLongStrip(null, it) shouldBe false
        }
    }
}
