package mangaapp.search

import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.MangasPage
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.model.SMangaUpdate
import eu.kanade.tachiyomi.ui.browse.source.globalsearch.SearchItemResult
import eu.kanade.tachiyomi.ui.browse.source.globalsearch.SearchViewModel
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import tachiyomi.domain.manga.interactor.NetworkToLocalManga
import tachiyomi.domain.manga.model.Manga
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.CoroutineContext
import kotlin.random.Random

class WorkSearchTest {

    private class FakeSource(
        override val name: String,
        private val titles: List<String> = emptyList(),
        private val chapters: suspend () -> Int,
    ) : Source {
        override val id = name.hashCode().toLong()
        override val lang = "pt-BR"
        override val supportsLatest = false
        val checks = AtomicInteger()

        override suspend fun getPopularManga(page: Int): MangasPage = error("not used")
        override suspend fun getLatestUpdates(page: Int): MangasPage = error("not used")
        override suspend fun getPageList(chapter: SChapter): List<Page> = error("not used")

        override suspend fun getSearchManga(page: Int, query: String, filters: FilterList) = MangasPage(
            titles.filter { it.contains(query, ignoreCase = true) }.map {
                SManga.create().apply {
                    url = "/$it"
                    title = it
                }
            },
            hasNextPage = false,
        )

        override suspend fun getMangaUpdate(
            manga: SManga,
            chapters: List<SChapter>,
            fetchDetails: Boolean,
            fetchChapters: Boolean,
        ): SMangaUpdate {
            checks.incrementAndGet()
            val list = List(chapters()) { index ->
                SChapter.create().apply {
                    url = "/$index"
                    // The title of the manga has a number too
                    if (this@FakeSource.name != "Sem nome") name = "Kaiju No. 8 Capítulo ${index + 1}"
                    chapter_number = -1f
                }
            }
            return SMangaUpdate(manga, list)
        }
    }

    /** Holds each task back a little, like a busy phone, so that nothing relies on the order they happen to run. */
    private object Busy : CoroutineDispatcher() {
        private val threads = Executors.newScheduledThreadPool(4) { Thread(it).apply { isDaemon = true } }

        override fun dispatch(context: CoroutineContext, block: Runnable) {
            threads.schedule(block, Random.nextLong(5_000), TimeUnit.MICROSECONDS)
        }
    }

    private val scope = CoroutineScope(Busy)
    private val ids = AtomicLong()
    private val networkToLocalManga = mockk<NetworkToLocalManga> {
        coEvery { this@mockk.invoke(any<List<Manga>>()) } answers {
            firstArg<List<Manga>>().map { it.copy(id = ids.incrementAndGet()) }
        }
    }
    private val search = MutableStateFlow(SearchViewModel.State())
    private val favorites = MutableStateFlow(emptySet<Long>())
    private val known = KnownWork(
        id = "aot",
        title = "Ataque dos titãs",
        names = listOf("Shingeki no Kyojin", "Attack on Titan", "Ataque dos titãs"),
        searchNames = listOf("Ataque dos titãs", "Attack on Titan", "Shingeki no Kyojin"),
    )
    private val catalogueCalls = AtomicInteger()
    private val catalogue = object : TitleCatalogue {
        // Fails the first time, like a phone that has just woken up
        override suspend fun findWorks(query: String, includesAdult: Boolean) =
            if (catalogueCalls.incrementAndGet() == 1) throw IOException() else listOf(known)
    }
    private val workSearch = WorkSearch(scope, search, networkToLocalManga, favorites) { catalogue }

    @AfterEach
    fun tearDown() = scope.cancel()

    private fun found(source: Source, vararg titles: String) = source to SearchItemResult.Success(
        titles.map { Manga.create().copy(id = ids.incrementAndGet(), source = source.id, title = it) },
    )

    private fun submit(query: String, vararg results: Pair<Source, SearchItemResult>) = search.update {
        it.copy(searchQuery = query, submittedQuery = query, hasSources = true, items = mapOf(*results))
    }

    private suspend fun awaitState(condition: (WorkSearch.State) -> Boolean) =
        withTimeout(10_000) { workSearch.state.first(condition) }

    private fun run(block: suspend () -> Unit) = runBlocking { block() }

    @Test
    fun `rates the sources of the opened work, including one that answers later`() = run {
        val few = FakeSource("Poucos") { 5 }
        val many = FakeSource("Muitos") { 100 }
        val broken = FakeSource("Quebrada") { throw IOException() }
        val nameless = FakeSource("Sem nome") { 2 }
        val outdated = FakeSource("Incompatível") { throw NoSuchMethodError() }
        val results = arrayOf(
            found(few, "Shingeki no Kyojin"),
            found(broken, "Ataque dos Titãs"),
            found(outdated, "Attack on Titan"),
            found(nameless, "Attack on Titan"),
        )
        submit("attack on titan", *results, many to SearchItemResult.Loading)
        val work = awaitState { it.works.singleOrNull()?.sourceCount == 4 }.works.single()

        workSearch.open(work)
        awaitState { it.opened?.checked == 4 }
        submit("attack on titan", *results, found(many, "Attack on Titan"))

        val opened = awaitState { it.opened?.run { options.size == 5 && checked == 5 } == true }.opened!!
        opened.options.take(2).map { it.option.source.name } shouldContainExactly listOf("Muitos", "Poucos")
        opened.options.drop(2).map { it.check }.toSet() shouldBe setOf(SourceCheck.Failed)
        few.checks.get() shouldBe 1
    }

    @Test
    fun `finds more sources by the other names`() = run {
        val first = FakeSource("Primeira") { 1 }
        val other = FakeSource("Outra", listOf("Shingeki no Kyojin", "Shingeki no Kyojin: Lost Girls")) { 9 }
        val without = FakeSource("Sem") { 0 }
        val late = FakeSource("Atrasada") { 0 }
        submit(
            "ataque dos titãs",
            found(first, "Ataque dos Titãs"),
            other to SearchItemResult.Success(emptyList()),
            without to SearchItemResult.Success(emptyList()),
            late to SearchItemResult.Loading,
        )
        workSearch.open(awaitState { it.works.singleOrNull()?.searchNames?.size == 2 }.works.single())
        awaitState { it.opened?.sourcesLeft == 2 }

        workSearch.searchOtherNames()

        val opened = awaitState {
            it.opened?.run { !otherNames.isSearching && options.size == 2 && checked == 2 } == true
        }.opened!!
        opened.options.map { it.option.manga.title } shouldContainExactly
            listOf("Shingeki no Kyojin", "Ataque dos Titãs")
        opened.sourcesLeft shouldBe 0
        opened.otherNames.asked shouldBe setOf(other.id, without.id)

        // A source that answers later can still be asked
        search.update { it.copy(items = it.items + (late to SearchItemResult.Success(emptyList()))) }
        awaitState { it.opened?.sourcesLeft == 1 }
    }

    @Test
    fun `leaving stops the checks and coming back starts the unfinished ones again`() = run {
        val answer = CompletableDeferred<Int>()
        val started = CompletableDeferred<Unit>()
        val stopped = CompletableDeferred<Unit>()
        val slow = FakeSource("Lenta") {
            started.complete(Unit)
            try {
                answer.await()
            } finally {
                stopped.complete(Unit)
            }
        }
        val fast = FakeSource("Rápida") { 3 }
        submit("attack on titan", found(slow, "Attack on Titan"), found(fast, "Attack on Titan"))
        val work = awaitState { it.works.singleOrNull()?.sourceCount == 2 }.works.single()
        workSearch.open(work)
        awaitState { it.opened?.checked == 1 }
        withTimeout(10_000) { started.await() }

        workSearch.close()
        awaitState { it.opened == null }
        withTimeout(10_000) { stopped.await() }
        answer.complete(4)
        workSearch.open(work)

        awaitState { it.opened?.checked == 2 }
        slow.checks.get() shouldBe 2
        fast.checks.get() shouldBe 1
    }

    @Test
    fun `a new search closes the opened work`() = run {
        val source = FakeSource("Fonte") { 1 }
        submit("attack on titan", found(source, "Attack on Titan"))
        workSearch.open(awaitState { it.works.isNotEmpty() }.works.single())
        awaitState { it.opened != null }

        submit("naruto", found(source, "Naruto"))

        awaitState { it.opened == null && it.works.singleOrNull()?.title == "Naruto" }
    }

    @Test
    fun `a source that blocks does not hold the next work`() = run {
        val release = CountDownLatch(1)
        // Extensions block the thread instead of suspending
        val stuck = List(10) { FakeSource("Travada $it") { release.await().let { 1 } } }
        val fine = FakeSource("Boa") { 3 }
        submit("a", *stuck.map { found(it, "Attack on Titan") }.toTypedArray(), found(fine, "Outra obra"))
        val works = awaitState { it.works.size == 2 }.works
        workSearch.open(works.single { it.sourceCount == 10 })
        awaitState { it.opened != null }
        delay(200)

        workSearch.close()
        workSearch.open(works.single { it.sourceCount == 1 })

        try {
            val check = awaitState { it.opened?.checked == 1 }.opened!!.options.single().check
            (check as SourceCheck.Done).chapterCount shouldBe 3
        } finally {
            release.countDown()
        }
    }

    @Test
    fun `follows the library`() = run {
        favorites.value = setOf(7)
        awaitState { it.favorites == setOf(7L) }
    }

    @Test
    fun `finds a work by the next name when nobody has it by the first`() = run {
        val source = FakeSource("A") { 3 }
        val searched = mutableListOf<String>()
        workSearch.find(listOf("Nome raro", "Outra obra")) { name ->
            searched += name
            if (name ==
                "Nome raro"
            ) {
                submit(name, found(source, "Nada a ver"))
            } else {
                submit(name, found(source, "OUTRA OBRA"))
            }
        }

        awaitState { it.opened?.checked == 1 }.opened!!.work.title shouldBe "OUTRA OBRA"
        searched shouldBe listOf("Nome raro", "Outra obra")
        withTimeout(10_000) { workSearch.isFinding.first { !it } }
    }

    @Test
    fun `opens a work without waiting for all the sources`() = run {
        workSearch.find(listOf("Outra obra")) {
            submit(
                it,
                found(
                    FakeSource("A") {
                        3
                    },
                    "Outra obra",
                ),
                FakeSource("Lenta") { 0 } to SearchItemResult.Loading,
            )
        }

        awaitState { it.opened != null }.opened!!.work.title shouldBe "Outra obra"
    }

    @Test
    fun `stops finding when something else is searched`() = run {
        val slow = FakeSource("Lenta") { 0 }
        workSearch.find(listOf("Obra", "Obra 2")) { submit(it, slow to SearchItemResult.Loading) }
        delay(200)
        submit("naruto", found(slow, "Naruto"))

        withTimeout(10_000) { workSearch.isFinding.first { !it } }
        search.value.submittedQuery shouldBe "naruto"
        awaitState { it.works.size == 1 }.opened shouldBe null
    }

    @Test
    fun `a source that never answers doesn't hold the next name`() = run {
        val source = FakeSource("A") { 3 }
        val stuck = FakeSource("Parada") { 0 } to SearchItemResult.Loading
        workSearch.find(listOf("Nome raro", "Outra obra")) { name ->
            submit(name, stuck, if (name == "Nome raro") found(source, "Nada a ver") else found(source, "Outra obra"))
        }

        withTimeout(20_000) { workSearch.state.first { it.opened != null } }.opened!!.work.title shouldBe "Outra obra"
    }

    @Test
    fun `keeps waiting for a late source when there is no list to show meanwhile`() = run {
        val late = FakeSource("Atrasada") { 3 }
        workSearch.find(listOf("Outra obra"), waitForLateOnes = true) {
            submit(it, found(FakeSource("A") { 0 }, "Nada a ver"), late to SearchItemResult.Loading)
        }
        delay(12_000)
        workSearch.isFinding.value shouldBe true
        submit("Outra obra", found(late, "Outra obra"))

        awaitState { it.opened?.checked == 1 }.opened!!.work.title shouldBe "Outra obra"
        withTimeout(10_000) { workSearch.isFinding.first { !it } }
    }

    @Test
    fun `keeps the chapters of each source`() = run {
        submit("obra", found(FakeSource("A") { 3 }, "Obra"))
        workSearch.open(awaitState { it.works.size == 1 }.works.single())

        val check = awaitState { it.opened?.checked == 1 }.opened!!.options.single().check as SourceCheck.Done
        check.chapters.map { it.number } shouldBe listOf(1.0, 2.0, 3.0)
        check.chapters.map { it.chapter.url } shouldBe listOf("/0", "/1", "/2")
    }

    @Test
    fun `tries the next name after a slow search ends without the work`() = run {
        val slow = List(8) { FakeSource("Lenta $it") { 1 } }
        val source = FakeSource("A") { 3 }
        val searched = mutableListOf<String>()
        workSearch.find(listOf("Nome raro", "Outra obra"), waitForLateOnes = true) { name ->
            searched += name
            if (name == "Nome raro") {
                submit(name, *slow.map { it to SearchItemResult.Loading }.toTypedArray())
            } else {
                submit(name, found(source, "Outra obra"))
            }
        }
        delay(31_000)
        searched shouldBe listOf("Nome raro")
        submit("Nome raro", *slow.map { found(it, "Nada a ver") }.toTypedArray())

        awaitState { it.opened?.checked == 1 }.opened!!.work.title shouldBe "Outra obra"
    }
}
