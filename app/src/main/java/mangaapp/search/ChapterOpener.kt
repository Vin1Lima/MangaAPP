package mangaapp.search

import dev.zacsweers.metro.Inject
import eu.kanade.domain.chapter.interactor.SyncChaptersWithSource
import eu.kanade.domain.chapter.model.toSChapter
import eu.kanade.tachiyomi.data.cache.ChapterCache
import eu.kanade.tachiyomi.data.download.DownloadManager
import kotlinx.coroutines.CoroutineScope
import mangaapp.source.officialsite.isReadOnSite
import mihon.core.metro.AppCoroutineScope
import tachiyomi.domain.chapter.interactor.GetChaptersByMangaId
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.manga.interactor.GetManga
import tachiyomi.source.local.isLocal
import java.io.IOException

/** Gets a chapter ready for the reader from the first source that really has it. The library isn't touched. */
@Inject
class ChapterOpener(
    @AppCoroutineScope scope: CoroutineScope,
    private val getManga: GetManga,
    private val getChaptersByMangaId: GetChaptersByMangaId,
    private val syncChaptersWithSource: SyncChaptersWithSource,
    private val chapterCache: ChapterCache,
    private val downloadManager: DownloadManager,
) {

    private val calls = SourceCalls(scope, MAX_CALLS)

    /**
     * @param versions the ones to try, in order.
     * @param chaptersOf all the chapters of a source, so that the reader can go on to the next ones.
     * @return the chapter as the reader knows it, or null when no source could open it.
     */
    suspend fun prepare(versions: List<ChapterVersion>, chaptersOf: (WorkOption) -> List<Chapter>): Chapter? =
        versions.take(MAX_VERSIONS).firstNotNullOfOrNull { version ->
            calls.attempt { prepare(version, chaptersOf(version.option)) }
        }

    private suspend fun prepare(version: ChapterVersion, chapters: List<Chapter>): Chapter {
        val source = version.option.source
        val manga = getManga.await(version.option.manga.id) ?: throw IOException("The manga is gone")
        // The reader takes the chapters from the database. The list may be from a while ago, and saving it again would
        // delete the newer ones that were saved since, along with what was read.
        val saved = getChaptersByMangaId.await(manga.id).mapTo(HashSet()) { it.url }
        if (chapters.any { it.url !in saved }) {
            syncChaptersWithSource.await(chapters.map { it.toSChapter() }, manga, source)
        }
        val chapter = getChaptersByMangaId.await(manga.id).find { it.url == version.chapter.url }
            ?: throw IOException("The chapter is gone")

        val needsNoPages = isReadOnSite(source.id) || source.isLocal() ||
            downloadManager.isChapterDownloaded(
                chapter.name,
                chapter.scanlator,
                chapter.url,
                manga.title,
                manga.source,
            )
        if (!needsNoPages) {
            val pages = source.getPageList(chapter.toSChapter())
            if (pages.isEmpty()) throw IOException("No pages")
            // So the reader doesn't ask for them again
            chapterCache.putPageListToCache(chapter, pages)
        }
        return chapter
    }

    private companion object {
        const val MAX_VERSIONS = 5
        const val MAX_CALLS = 8
    }
}
