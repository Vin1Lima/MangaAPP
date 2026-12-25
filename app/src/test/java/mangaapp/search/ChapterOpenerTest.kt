package mangaapp.search

import eu.kanade.domain.chapter.interactor.SyncChaptersWithSource
import eu.kanade.tachiyomi.data.cache.ChapterCache
import eu.kanade.tachiyomi.data.download.DownloadManager
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.model.Page
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import tachiyomi.domain.chapter.interactor.GetChaptersByMangaId
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.manga.interactor.GetManga
import tachiyomi.domain.manga.model.Manga
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList

class ChapterOpenerTest {

    private val scope = CoroutineScope(Dispatchers.Default)
    private val asked = CopyOnWriteArrayList<Long>()
    private val saved = CopyOnWriteArrayList<Long>()
    private var isDownloaded = false

    private val getManga = mockk<GetManga> {
        coEvery { await(any<Long>()) } answers { Manga.create().copy(id = firstArg(), source = firstArg()) }
    }
    private val getChapters = mockk<GetChaptersByMangaId> {
        coEvery { await(any(), any()) } answers {
            val id = firstArg<Long>()
            if (id in saved) listOf(chapter(id).copy(id = id * 10, mangaId = id)) else emptyList()
        }
    }
    private val sync = mockk<SyncChaptersWithSource> {
        coEvery { await(any(), any(), any(), any(), any()) } answers {
            saved += secondArg<Manga>().id
            emptyList()
        }
    }
    private val cache = mockk<ChapterCache>(relaxed = true)
    private val downloads = mockk<DownloadManager> {
        every { isChapterDownloaded(any(), any(), any(), any(), any()) } answers { isDownloaded }
    }
    private val opener = ChapterOpener(scope, getManga, getChapters, sync, cache, downloads)

    @AfterEach
    fun tearDown() = scope.cancel()

    private fun chapter(mangaId: Long) = Chapter.create().copy(url = "/$mangaId", name = "Capítulo 1")

    private fun version(sourceId: Long, pages: () -> List<Page>): ChapterVersion {
        val source = mockk<Source> {
            every { id } returns sourceId
            coEvery { getPageList(any()) } answers {
                asked += sourceId
                pages()
            }
        }
        return ChapterVersion(WorkOption(source, Manga.create().copy(id = sourceId)), chapter(sourceId))
    }

    private fun prepare(vararg versions: ChapterVersion) = runBlocking {
        opener.prepare(versions.toList()) { listOf(chapter(it.manga.id)) }
    }

    @Test
    fun `opens in the first source`() {
        val pages = listOf(Page(0))

        prepare(version(1) { pages }, version(2) { pages })?.id shouldBe 10
        asked shouldContainExactly listOf(1L)
        saved shouldContainExactly listOf(1L)
        verify { cache.putPageListToCache(match { it.id == 10L }, pages) }
    }

    @Test
    fun `doesn't save an old list over newer chapters`() {
        saved += 1

        prepare(version(1) { listOf(Page(0)) })?.id shouldBe 10
        saved shouldContainExactly listOf(1L)
    }

    @Test
    fun `goes to the next source when one fails, is outdated or has no pages`() {
        val opened = prepare(
            version(1) { throw IOException() },
            version(2) { throw NoSuchMethodError() },
            version(3) { emptyList() },
            version(4) { listOf(Page(0)) },
        )

        opened?.mangaId shouldBe 4
        asked shouldContainExactly listOf(1L, 2L, 3L, 4L)
    }

    @Test
    fun `gives up when no source has the pages`() {
        prepare(version(1) { throw IOException() }) shouldBe null
        prepare() shouldBe null
    }

    @Test
    fun `a downloaded chapter opens without asking the source`() {
        isDownloaded = true

        prepare(version(1) { throw IOException() })?.id shouldBe 10
        asked shouldBe emptyList()
    }
}
