package mangaapp.source.officialsite

import io.kotest.matchers.shouldBe
import mangaapp.source.mangaplus.MangaPlus
import mangaapp.source.namicomi.NamiComi
import org.junit.jupiter.api.Test

class ReadOnSiteTest {

    @Test
    fun `only the official site sources open outside the reader of the app`() {
        isReadOnSite(MangaPlus.ID) shouldBe true
        isReadOnSite(NamiComi.ID) shouldBe true
        isReadOnSite(0) shouldBe false
    }
}
