package mangaapp.discover

import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class DiscoverViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val asked = mutableListOf<Pair<CatalogueFilter, Int>>()
    private var answer: suspend (CatalogueFilter, Int) -> CataloguePage = { _, page -> page(page, size = 30) }
    private val repository = mockk<CatalogueRepository> {
        coEvery { page(any(), any()) } coAnswers {
            asked += firstArg<CatalogueFilter>() to secondArg<Int>()
            answer(firstArg(), secondArg())
        }
    }

    private fun page(page: Int, size: Int) = CataloguePage(
        entries = List(size) { mockk<CatalogueEntry> { every { id } returns "$page-$it" } },
        nextPage = page + 1,
    )

    @BeforeEach
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `scrolling brings the next page`() = runTest(dispatcher) {
        val viewModel = DiscoverViewModel(CatalogueFilter(), repository)
        advanceUntilIdle()
        viewModel.loadMore()
        advanceUntilIdle()

        viewModel.state.value.entries.size shouldBe 60
        asked.map { it.second } shouldContainExactly listOf(1, 2)
    }

    @Test
    fun `only the reader keeps looking when there are few matches`() = runTest(dispatcher) {
        answer = { _, page -> page(page, size = 2) }
        val viewModel = DiscoverViewModel(CatalogueFilter(), repository)
        advanceUntilIdle()
        viewModel.loadMore()
        advanceUntilIdle()

        viewModel.state.value.isPaused shouldBe true
        asked.size shouldBe 1

        viewModel.keepLooking()
        advanceUntilIdle()
        viewModel.state.value.entries.size shouldBe 4
        asked.size shouldBe 2
    }

    @Test
    fun `filters chosen in a row make a single request`() = runTest(dispatcher) {
        val viewModel = DiscoverViewModel(CatalogueFilter(), repository)
        advanceUntilIdle()
        asked.clear()
        viewModel.setFilter(CatalogueFilter(genre = Genre.Action))
        viewModel.setFilter(CatalogueFilter(genre = Genre.Action, type = WorkType.Manhwa))
        advanceUntilIdle()

        asked shouldContainExactly listOf(CatalogueFilter(genre = Genre.Action, type = WorkType.Manhwa) to 1)
    }

    @Test
    fun `the failure of the previous filter isn't shown in the new one`() = runTest(dispatcher) {
        val failure = CompletableDeferred<Unit>()
        answer = { filter, page ->
            if (filter.genre == null) {
                // A download that doesn't stop when cancelled
                withContext(NonCancellable) { failure.await() }
                throw IOException()
            }
            page(page, size = 30)
        }
        val viewModel = DiscoverViewModel(CatalogueFilter(), repository)
        testScheduler.runCurrent()
        viewModel.setFilter(CatalogueFilter(genre = Genre.Action))
        failure.complete(Unit)
        advanceUntilIdle()

        viewModel.state.value.error shouldBe null
        viewModel.state.value.entries.size shouldBe 30
    }

    @Test
    fun `typing makes a single request, with the whole name`() = runTest(dispatcher) {
        val yaoi = CatalogueFilter(isYaoi = true)
        val viewModel = DiscoverViewModel(yaoi, repository)
        advanceUntilIdle()
        asked.clear()
        listOf("t", "te", "ten").forEach { viewModel.setFilter(yaoi.copy(query = it)) }
        advanceUntilIdle()

        asked shouldContainExactly listOf(yaoi.copy(query = "ten") to 1)
    }
}
