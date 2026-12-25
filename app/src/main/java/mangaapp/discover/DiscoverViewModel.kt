package mangaapp.discover

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class, binding = binding<ViewModel>())
class DiscoverViewModel(private val repository: CatalogueRepository) : ViewModel() {

    @Immutable
    data class State(
        val filter: CatalogueFilter = CatalogueFilter(),
        val entries: List<CatalogueEntry> = emptyList(),
        val nextPage: Int? = 1,
        val isLoading: Boolean = false,
        /** Few matches so far: the reader decides whether to keep looking, instead of the scroll. */
        val isPaused: Boolean = false,
        val error: Throwable? = null,
    )

    val state: StateFlow<State>
        field = MutableStateFlow(State())

    private var job: Job? = null

    init {
        loadMore()
    }

    fun setFilter(filter: CatalogueFilter) {
        if (filter == state.value.filter) return
        job?.cancel()
        state.value = State(filter)
        // Leaves time to choose more than one filter
        load(wait = 400.milliseconds)
    }

    fun retry() {
        state.update { it.copy(error = null) }
        loadMore()
    }

    fun keepLooking() {
        state.update { it.copy(isPaused = false) }
        loadMore()
    }

    /** Does nothing after an error, so that scrolling doesn't keep asking a service that is down. */
    fun loadMore() = load(wait = Duration.ZERO)

    private fun load(wait: Duration) {
        val current = state.value
        val page = current.nextPage
        if (current.isLoading || current.isPaused || current.error != null || page == null) return
        state.update { it.copy(isLoading = true) }

        job = viewModelScope.launch {
            try {
                delay(wait)
                val found = repository.page(current.filter, page)
                state.update {
                    it.copy(
                        // The order may change between two pages, and bring a work again
                        entries = (it.entries + found.entries).distinctBy(CatalogueEntry::id),
                        nextPage = found.nextPage,
                        isLoading = false,
                        isPaused = found.nextPage != null && found.entries.size < CatalogueRepository.MIN_ENTRIES,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Not the problem of the filter chosen since
                ensureActive()
                logcat(LogPriority.WARN, e)
                state.update { it.copy(isLoading = false, error = e) }
            }
        }
    }
}
