package mangaapp.discover

import androidx.compose.runtime.Immutable
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactoryKey
import eu.kanade.domain.manga.interactor.SetMangaViewerFlags
import eu.kanade.domain.manga.model.readingMode
import eu.kanade.domain.source.service.SourcePreferences
import eu.kanade.tachiyomi.extension.ExtensionManager
import eu.kanade.tachiyomi.ui.browse.source.globalsearch.SearchViewModel
import eu.kanade.tachiyomi.ui.browse.source.globalsearch.SourceFilter
import eu.kanade.tachiyomi.ui.reader.setting.ReaderPreferences
import eu.kanade.tachiyomi.ui.reader.setting.ReadingMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import logcat.LogPriority
import mangaapp.search.ChapterId
import mangaapp.search.ChapterOpener
import mangaapp.search.RatedOption
import mangaapp.search.ReadProgress
import mangaapp.search.SourceCheck
import mangaapp.search.TitleCatalogue
import mangaapp.search.WorkChapter
import mangaapp.search.WorkSearch
import mangaapp.search.languageRank
import mangaapp.search.mergeChapters
import mangaapp.search.nextToRead
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.chapter.repository.ChapterRepository
import tachiyomi.domain.manga.interactor.GetLibraryManga
import tachiyomi.domain.manga.interactor.GetManga
import tachiyomi.domain.manga.interactor.NetworkToLocalManga
import tachiyomi.domain.source.service.SourceManager
import tachiyomi.source.local.isLocal
import java.util.Locale
import kotlin.time.Duration.Companion.seconds

/** Looks for a work of the catalogue in all the sources and shows its chapters as if they came from a single one. */
@AssistedInject
class CatalogueEntryViewModel(
    @Assisted private val initial: CatalogueEntry,
    private val repository: CatalogueRepository,
    private val chapterRepository: ChapterRepository,
    private val chapterOpener: ChapterOpener,
    private val setMangaViewerFlags: SetMangaViewerFlags,
    private val readerPreferences: ReaderPreferences,
    private val getManga: GetManga,
    sourcePreferences: SourcePreferences,
    sourceManager: SourceManager,
    extensionManager: ExtensionManager,
    networkToLocalManga: NetworkToLocalManga,
    getLibraryManga: GetLibraryManga,
) : SearchViewModel(
    initialState = State(sourceFilter = SourceFilter.All),
    sourcePreferences = sourcePreferences,
    sourceManager = sourceManager,
    extensionManager = extensionManager,
    networkToLocalManga = networkToLocalManga,
    getManga = getManga,
    preferences = sourcePreferences,
) {

    @AssistedFactory
    @ManualViewModelAssistedFactoryKey
    @ContributesIntoMap(AppScope::class)
    interface Factory : ManualViewModelAssistedFactory {
        fun create(initial: CatalogueEntry): CatalogueEntryViewModel
    }

    @Immutable
    data class Chapters(
        val list: List<WorkChapter> = emptyList(),
        val progress: ReadProgress = ReadProgress(),
        val next: WorkChapter? = null,
    )

    sealed interface Event {
        data class OpenReader(val mangaId: Long, val chapterId: Long) : Event
        data object ChapterUnavailable : Event
    }

    override val includesAdult: Boolean get() = initial.allowsAdult

    val entry: StateFlow<CatalogueEntry>
        field = MutableStateFlow(initial)

    val workSearch = WorkSearch(
        scope = viewModelScope,
        search = state,
        networkToLocalManga = networkToLocalManga,
        favorites = getLibraryManga.subscribe()
            .map { library -> library.mapTo(HashSet()) { it.manga.id } }
            .distinctUntilChanged(),
        includesAdult = { includesAdult },
        catalogue = { getEnabledSources().firstNotNullOfOrNull { it as? TitleCatalogue } },
    )

    /** Until the names are known, there is nothing to look for in the sources. */
    val isPreparing: StateFlow<Boolean>
        field = MutableStateFlow(true)

    /** Key of the chapter that is being opened. */
    val openingChapter: StateFlow<String?>
        field = MutableStateFlow<String?>(null)

    private val events = Channel<Event>(Channel.BUFFERED)
    val eventFlow = events.receiveAsFlow()

    private val options = workSearch.state.map { it.opened?.options.orEmpty() }.distinctUntilChanged()

    val chapters: StateFlow<Chapters> = combine(
        options.map { options ->
            mergeChapters(options) {
                if (it.source.isLocal()) 0 else languageRank(it.source.lang, Locale.getDefault().language)
            }
        },
        options.map { options -> options.associate { it.option.manga.id to it.hasNumbers } }
            .distinctUntilChanged()
            .flatMapLatest(::progressOf),
    ) { list, progress -> Chapters(list, progress, nextToRead(list, progress)) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, Chapters())

    private var openJob: Job? = null

    init {
        viewModelScope.launch {
            // The other services know more names, but the sources don't wait long for them
            val lookup = launch { complete() }
            withTimeoutOrNull(4.seconds) { lookup.join() }
            find()
            isPreparing.value = false
        }
        viewModelScope.launch {
            // Sources may have the work by another name, and there is no one to ask
            combine(workSearch.state, state) { found, search ->
                val opened = found.opened
                opened != null && !search.isSearching && opened.sourcesLeft > 0 && opened.otherNames.asked.isEmpty()
            }
                .distinctUntilChanged()
                .filter { it }
                .collect { workSearch.searchOtherNames() }
        }
    }

    private suspend fun complete() {
        try {
            repository.lookup(initial)?.let { entry.value = initial.completedWith(it) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // What the service said is enough to go on
            logcat(LogPriority.WARN, e)
        }
    }

    private fun find() = workSearch.find(entry.value.names, waitForLateOnes = true) { name ->
        updateSearchQuery(name)
        if (state.value.submittedQuery == name) retryFailed() else search()
    }

    fun retry() {
        viewModelScope.launch {
            workSearch.close()
            // Closed for good, so that the sources that failed are asked again
            workSearch.state.first { it.opened == null }
            find()
        }
    }

    /** The reader went somewhere else, and shouldn't be taken to the chapter later. */
    fun cancelOpening() {
        openJob?.cancel()
        openingChapter.value = null
    }

    /** Opens the chapter in the best source that has it. Another tap changes the mind. */
    fun open(chapter: WorkChapter) {
        openJob?.cancel()
        openJob = viewModelScope.launch {
            openingChapter.value = chapter.key
            val started = chapters.value.progress.started
            val chaptersBySource = workSearch.state.value.opened?.options.orEmpty().associate { rated ->
                rated.option.manga.id to (rated.check as? SourceCheck.Done)?.chapters.orEmpty().map { it.chapter }
            }
            val ready = chapterOpener.prepare(
                // The pages are only the same where it was left halfway
                versions = chapter.versions.sortedByDescending { it.id in started },
                chaptersOf = { chaptersBySource[it.manga.id].orEmpty() },
            )
            if (ready != null) readByScrolling(ready.mangaId)
            openingChapter.value = null
            events.send(ready?.let { Event.OpenReader(it.mangaId, it.id) } ?: Event.ChapterUnavailable)
        }
    }

    /** Sources seldom say that a work is a manhwa, but the catalogue knows it. The mode the reader chose stays. */
    private suspend fun readByScrolling(mangaId: Long) {
        if (entry.value.type?.isLongStrip != true || !readerPreferences.longStripForManhwa.get()) return
        if (getManga.await(mangaId)?.readingMode != ReadingMode.DEFAULT.flagValue.toLong()) return
        setMangaViewerFlags.awaitSetReadingMode(mangaId, ReadingMode.WEBTOON.flagValue.toLong())
    }

    /** The numbers tell nothing when the ones of the source aren't used. */
    private val RatedOption.hasNumbers: Boolean
        get() = (check as? SourceCheck.Done)?.chapters.orEmpty().let { it.isEmpty() || it.any { it.number != null } }

    /** @param mangaIds whether the numbers of each one can be used. */
    private fun progressOf(mangaIds: Map<Long, Boolean>): Flow<ReadProgress> {
        if (mangaIds.isEmpty()) return flowOf(ReadProgress())
        val saved = mangaIds.keys.map { id -> flow { emitAll(chapterRepository.getChapterByMangaIdAsFlow(id)) } }
        return combine(saved) { it.toList().flatten().toProgress(mangaIds) }
    }

    private fun List<Chapter>.toProgress(mangaIds: Map<Long, Boolean>): ReadProgress {
        val (read, unread) = partition { it.read }
        return ReadProgress(
            numbers = read.filter {
                it.isRecognizedNumber && mangaIds[it.mangaId] == true
            }.mapTo(HashSet()) { it.chapterNumber },
            read = read.mapTo(HashSet()) { ChapterId(it.mangaId, it.url) },
            started = unread.filter { it.lastPageRead > 0 }.mapTo(HashSet()) { ChapterId(it.mangaId, it.url) },
        )
    }
}
