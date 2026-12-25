package mangaapp.source.mangadex

import eu.kanade.tachiyomi.source.model.Filter
import eu.kanade.tachiyomi.source.model.FilterList
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class MangaDexRequestsTest {

    private val requests = MangaDexRequests("pt-br")

    @Test
    fun `popular asks for followed titles with chapters in the language`() {
        val url = requests.popular(page = 3)

        url.queryParameter("offset") shouldBe "40"
        url.queryParameter("order[followedCount]") shouldBe "desc"
        url.queryParameterValues("availableTranslatedLanguage[]") shouldBe listOf("pt-br")
        url.queryParameterValues("contentRating[]") shouldContainExactlyInAnyOrder listOf("safe", "suggestive")
    }

    @Test
    fun `text search is ordered by relevance`() {
        val url = requests.search(1, " solo leveling ", mangaDexFilters(portuguese = true))

        url.queryParameter("title") shouldBe "solo leveling"
        url.queryParameter("order[relevance]") shouldBe "desc"
        url.queryParameter("order[followedCount]") shouldBe null
    }

    @Test
    fun `search without text or filters behaves like popular`() {
        requests.search(1, "", FilterList()).queryParameter("order[followedCount]") shouldBe "desc"
    }

    @Test
    fun `filters reach the request`() {
        val filters = mangaDexFilters(portuguese = true)
        filters.filterIsInstance<GenreFilter>().single().state.apply {
            single { it.name == "Ação" }.state = Filter.TriState.STATE_INCLUDE
            single { it.name == "Terror" }.state = Filter.TriState.STATE_EXCLUDE
        }
        filters.filterIsInstance<StatusFilter>().single().state.single { it.value == "completed" }.state = true
        filters.filterIsInstance<RatingFilter>().single().state.single { it.value == "erotica" }.state = true
        filters.filterIsInstance<SortFilter>().single().state = Filter.Sort.Selection(3, true)

        val url = requests.search(1, "x", filters)

        url.queryParameterValues("includedTags[]") shouldBe listOf("391b0423-d847-456f-aff0-8b0cfc03066b")
        url.queryParameterValues("excludedTags[]") shouldBe listOf("cdad7e68-1419-41dd-bdce-27753074a640")
        url.queryParameterValues("status[]") shouldBe listOf("completed")
        url.queryParameterValues("contentRating[]") shouldContainExactlyInAnyOrder
            listOf("safe", "suggestive", "erotica")
        url.queryParameter("order[title]") shouldBe "asc"
        url.queryParameter("order[relevance]") shouldBe null
    }

    @Test
    fun `unchecking every rating keeps the safe default`() {
        val filters = mangaDexFilters(portuguese = true)
        filters.filterIsInstance<RatingFilter>().single().state.forEach { it.state = false }

        requests.search(1, "", filters).queryParameterValues("contentRating[]") shouldContainExactlyInAnyOrder
            listOf("safe", "suggestive")
    }

    @Test
    fun `relevance ignores the direction`() {
        val filters = mangaDexFilters(portuguese = true)
        filters.filterIsInstance<SortFilter>().single().state = Filter.Sort.Selection(0, true)

        requests.search(1, "x", filters).queryParameter("order[relevance]") shouldBe "desc"
        requests.search(1, "", filters).queryParameter("order[followedCount]") shouldBe "desc"
    }

    @Test
    fun `names are looked up also for works without chapters`() {
        val url = requests.titles(" ataque dos titãs ", order = "followedCount")

        url.queryParameter("title") shouldBe "ataque dos titãs"
        url.queryParameter("order[followedCount]") shouldBe "desc"
        url.queryParameter("hasAvailableChapters") shouldBe null
        url.queryParameter("availableTranslatedLanguage[]") shouldBe null
        url.queryParameterValues("contentRating[]") shouldContainExactlyInAnyOrder listOf("safe", "suggestive")
    }
}
