package mangaapp.search

import androidx.compose.runtime.Immutable
import eu.kanade.domain.chapter.model.copyFromSChapter
import eu.kanade.domain.manga.model.toSManga
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.ui.browse.source.globalsearch.MAX_PARALLEL_SOURCES
import eu.kanade.tachiyomi.ui.browse.source.globalsearch.SearchItemResult
import eu.kanade.tachiyomi.ui.browse.source.globalsearch.SearchViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import logcat.LogPriority
import mangaapp.source.officialsite.isReadOnSite
import mihon.domain.manga.model.toDomainManga
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.chapter.service.ChapterRecognition
import tachiyomi.domain.manga.interactor.NetworkToLocalManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.source.local.isLocal
import java.util.Locale
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/**
 * Turns the global search around: instead of the results of each source, the manga that were found and, for the one
 * that is opened, its sources from the best to the worst.
 *
 * @param search state of the global search, which asks the sources.
 * @param favorites ids of the manga in the library.
 * @param catalogue where to look up other names of a work, if there is any.
 */
class WorkSearch(
    private val scope: CoroutineScope,
    private val search: StateFlow<SearchViewModel.State>,
    private val networkToLocalManga: NetworkToLocalManga,
    favorites: Flow<Set<Long>>,
    private val catalogue: suspend () -> TitleCatalogue?,
) {

    @Immutable
    data class State(
        val works: List<Work> = emptyList(),
        val opened: OpenedWork? = null,
        val favorites: Set<Long> = emptySet(),
    )

    @Immutable
    data class OpenedWork(
        val work: Work,
        val options: List<RatedOption>,
        /** Sources that didn't find the work by the name searched, but may have it under another one. */
        val sourcesLeft: Int,
        val otherNames: OtherNames,
    ) {
        val checked: Int = options.count { it.check !is SourceCheck.Loading }
    }

    /** @param asked sources already asked by the other names, even if they are still to answer. */
    @Immutable
    data class OtherNames(val asked: Set<Long> = emptySet(), val done: Int = 0, val total: Int = 0) {
        val isSearching: Boolean = done < total
    }

    /** What was found besides the search itself. Belongs to a query, so that it never mixes with another one. */
    private data class Extras(
        val query: String? = null,
        val known: List<KnownWork> = emptyList(),
        val results: Map<Source, List<Manga>> = emptyMap(),
    )

    /**
     * Most extensions block the thread until the site answers and can't be interrupted. They run apart, so that giving
     * up on one doesn't wait for it, with room for some abandoned ones.
     */
    private val calls = CoroutineScope(
        scope.coroutineContext + SupervisorJob(scope.coroutineContext.job) +
            Dispatchers.IO.limitedParallelism(MAX_REQUESTS * 4),
    )

    private val grouper = WorkGrouper()
    private val extras = MutableStateFlow(Extras())
    private val openedId = MutableStateFlow<Long?>(null)
    private val checks = MutableStateFlow<Map<Long, SourceCheck>>(emptyMap())
    private val otherNames = MutableStateFlow(OtherNames())
    private var otherNamesJob: Job? = null

    /** Whether [find] is still looking. */
    val isFinding: StateFlow<Boolean>
        field = MutableStateFlow(false)

    /** Whether [find] opened the current work, so there is no list to go back to. */
    @Volatile
    var isOpenedByFind = false
        private set

    private val works: StateFlow<List<Work>> = combine(
        search.map { it.submittedQuery to it.items }.distinctUntilChanged(),
        extras,
        ::Pair,
    )
        .conflate()
        .map { (results, extras) ->
            val (query, items) = results
            if (query == null) return@map emptyList()
            val found = items.mapValues { (_, result) -> (result as? SearchItemResult.Success)?.result.orEmpty() }
            val current = extras.takeIf { it.query == query } ?: Extras(query)
            grouper.group(query, found.mergedWith(current.results.filterKeys { it in items }), current.known)
        }
        .flowOn(Dispatchers.Default)
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    /** Found by one of its manga, since names and sources are still changing while the search goes on. */
    private val openedWork: Flow<Work?> = combine(works, openedId) { works, id ->
        id?.let { works.find { work -> work.options.any { it.manga.id == id } } }
    }.distinctUntilChanged()

    private val openedState: Flow<OpenedWork?> = combine(openedWork, checks, otherNames, search) {
            opened,
            checks,
            otherNames,
            search,
        ->
        opened?.let { work ->
            OpenedWork(
                work = work,
                options = rateOptions(
                    options = work.options.map { it to (checks[it.manga.id] ?: SourceCheck.Loading) },
                    language = Locale.getDefault().language,
                    traits = { SourceTraits(it.source.lang, isReadOnSite(it.source.id), it.source.isLocal()) },
                ),
                sourcesLeft = search.sourcesToAsk(work, otherNames).size,
                otherNames = otherNames,
            )
        }
    }

    val state: StateFlow<State> = combine(
        works,
        openedState,
        // Without waiting for the library
        favorites.onStart { emit(emptySet()) },
        ::State,
    )
        .flowOn(Dispatchers.Default)
        .stateIn(scope, SharingStarted.Eagerly, State())

    init {
        scope.launch {
            search.mapNotNull { it.submittedQuery }.distinctUntilChanged().collectLatest { query ->
                close()
                extras.value = Extras(query)
                val catalogue = catalogue() ?: return@collectLatest
                val known = (attempt { catalogue.findWorks(query) } ?: attempt { catalogue.findWorks(query) }).orEmpty()
                extras.update { if (it.query == query) it.copy(known = known) else it }
            }
        }
        scope.launch {
            openedId.collectLatest { id ->
                // Sources that failed get another chance when the work is opened again
                checks.update { checks -> checks.filterValues { it is SourceCheck.Done } }
                if (id != null) checkSources()
            }
        }
    }

    fun open(work: Work) {
        isOpenedByFind = false
        openedId.value = work.options.first().manga.id
    }

    /**
     * Opens the work with one of these names as soon as a source has it. The next name is only searched when nobody has
     * the work by the previous one.
     *
     * @param submit starts a search.
     */
    fun find(names: List<String>, submit: (String) -> Unit) {
        if (names.isEmpty()) return
        isFinding.value = true
        scope.launch {
            try {
                val wanted = names.mapTo(HashSet(), ::normalizeTitle)
                for (name in names.distinctBy(::normalizeTitle).take(MAX_FIND_NAMES)) {
                    submit(name)
                    val isAnswered = awaitAnswers(name, wanted)
                    // The reader is searching for something else
                    if (search.value.submittedQuery != name) break
                    // The last results or the names of the catalogue may still be on the way
                    val work = works.value.match(wanted)
                        ?: withTimeoutOrNull(2.seconds) { works.first { it.match(wanted) != null }.match(wanted) }
                    if (work != null) {
                        open(work)
                        isOpenedByFind = true
                        // Not to show the list in between
                        withTimeoutOrNull(5.seconds) { state.first { it.opened != null } }
                        break
                    }
                    // Many sources are still in line, and another name would send them all back to the start
                    if (!isAnswered) break
                }
            } finally {
                isFinding.value = false
            }
        }
    }

    private fun List<Work>.match(names: Set<String>) = find { work -> work.names.any { it in names } }

    /**
     * Waits until a source has the work, or there is nothing else to expect from the search.
     *
     * @return false when it takes too long.
     */
    private suspend fun awaitAnswers(query: String, wanted: Set<String>): Boolean {
        // The few sources left are likely to be down when the others have long answered
        val isStuck = search.map { it.progress to it.total }.distinctUntilChanged().transformLatest { (done, total) ->
            emit(false)
            if (done > 0 && total - done <= MAX_PARALLEL_SOURCES) {
                delay(STUCK_AFTER)
                emit(true)
            }
        }
        return withTimeoutOrNull(FIND_TIMEOUT) {
            combine(works, search, extras, isStuck) { works, search, extras, isStuck ->
                search.submittedQuery != query ||
                    (extras.query == query && (works.match(wanted) != null || !search.isSearching || isStuck))
            }.first { it }
        } != null
    }

    fun close() {
        otherNamesJob?.cancel()
        otherNames.value = OtherNames()
        isOpenedByFind = false
        openedId.value = null
    }

    /** Asks the sources that didn't find the opened work, this time by its other names. */
    fun searchOtherNames() {
        val work = state.value.opened?.work ?: return
        val previous = otherNames.value
        if (previous.isSearching) return
        val sources = search.value.sourcesToAsk(work, previous)
        val query = search.value.submittedQuery
        otherNames.value = OtherNames(previous.asked + sources.map { it.id }, done = 0, total = sources.size)

        otherNamesJob = scope.launch(Dispatchers.IO) {
            val limit = Semaphore(MAX_REQUESTS)
            coroutineScope {
                sources.forEach { source ->
                    launch {
                        val found = limit.withPermit { attempt { source.findByOtherNames(work) } }
                        if (!found.isNullOrEmpty()) {
                            extras.update { extras ->
                                if (extras.query != query) return@update extras
                                extras.copy(results = extras.results.mergedWith(mapOf(source to found)))
                            }
                        }
                        otherNames.update { it.copy(done = it.done + 1) }
                    }
                }
            }
        }
    }

    private suspend fun Source.findByOtherNames(work: Work): List<Manga> {
        work.searchNames.take(MAX_OTHER_NAMES).forEach { name ->
            val found = getSearchManga(1, name, getFilterList()).mangas
                .filter { normalizeTitle(it.title) in work.names }
                .distinctBy { it.url }
                .map { it.toDomainManga(id) }
            if (found.isNotEmpty()) return networkToLocalManga(found)
        }
        return emptyList()
    }

    /** Checks the sources of the opened work, including the ones that show up while the search goes on. */
    private suspend fun checkSources() = coroutineScope {
        val limit = Semaphore(MAX_REQUESTS)
        openedWork.collect { work ->
            work?.options.orEmpty().filter { it.manga.id !in checks.value }.forEach { option ->
                checks.update { it + (option.manga.id to SourceCheck.Loading) }
                launch(Dispatchers.IO) {
                    val check = limit.withPermit { check(option) }
                    checks.update { it + (option.manga.id to check) }
                }
            }
        }
    }

    private suspend fun check(option: WorkOption): SourceCheck {
        return attempt {
            val started = TimeSource.Monotonic.markNow()
            // Nothing is saved: the manga screen fetches and saves its own chapters
            val update = option.source.getMangaUpdate(
                manga = option.manga.toSManga(),
                chapters = emptyList(),
                fetchDetails = false,
                fetchChapters = true,
            )
            val responseTime = started.elapsedNow()
            // The same way the manga screen numbers them
            val chapters = update.chapters.distinctBy { it.url }.map { Chapter.create().copyFromSChapter(it) }
            val numbers = ChapterRecognition.parseChapterNumbers(option.manga.title, chapters)
                .map { it.chapter?.let(ChapterRecognition::toDouble) ?: -1.0 }
            chaptersFound(numbers, responseTime)
        } ?: SourceCheck.Failed
    }

    /** Null when it fails or takes too long, since the code of extensions can go wrong in any way. */
    private suspend fun <T : Any> attempt(block: suspend () -> T): T? {
        val call = calls.async { block() }
        return try {
            withTimeoutOrNull(TIMEOUT) { call.await() }
        } catch (_: CancellationException) {
            // Only stop when this was cancelled, not when the source gave up by itself
            currentCoroutineContext().ensureActive()
            null
        } catch (e: Exception) {
            logcat(LogPriority.WARN, e)
            null
        } catch (e: LinkageError) {
            logcat(LogPriority.WARN, e)
            null
        } finally {
            call.cancel()
        }
    }

    /** Sources that already answered without this work. Local manga have the name the reader gave them. */
    private fun SearchViewModel.State.sourcesToAsk(work: Work, otherNames: OtherNames): List<Source> {
        if (work.searchNames.isEmpty()) return emptyList()
        val found = work.options.mapTo(HashSet()) { it.source.id }
        return items
            .filter { (source, result) ->
                result !is SearchItemResult.Loading && !source.isLocal() &&
                    source.id !in found && source.id !in otherNames.asked
            }
            .keys.toList()
    }

    private fun Map<Source, List<Manga>>.mergedWith(other: Map<Source, List<Manga>>): Map<Source, List<Manga>> =
        (keys + other.keys).associateWith { source ->
            (this[source].orEmpty() + other[source].orEmpty()).distinctBy { it.id }
        }

    private companion object {
        const val MAX_REQUESTS = 6
        const val MAX_OTHER_NAMES = 2
        const val MAX_FIND_NAMES = 3
        val TIMEOUT = 25.seconds
        val FIND_TIMEOUT = 30.seconds
        val STUCK_AFTER = 8.seconds
    }
}
