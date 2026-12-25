package eu.kanade.tachiyomi.ui.browse.source.globalsearch

import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactoryKey
import eu.kanade.domain.source.service.SourcePreferences
import eu.kanade.tachiyomi.extension.ExtensionManager
import eu.kanade.tachiyomi.source.Source
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import mangaapp.search.TitleCatalogue
import mangaapp.search.WorkSearch
import tachiyomi.domain.manga.interactor.GetLibraryManga
import tachiyomi.domain.manga.interactor.GetManga
import tachiyomi.domain.manga.interactor.NetworkToLocalManga
import tachiyomi.domain.source.service.SourceManager

@AssistedInject
class GlobalSearchViewModel(
    @Assisted initialQuery: String,
    @Assisted initialExtensionFilter: String?,
    @Assisted workNames: List<String>,
    sourcePreferences: SourcePreferences,
    sourceManager: SourceManager,
    extensionManager: ExtensionManager,
    networkToLocalManga: NetworkToLocalManga,
    getManga: GetManga,
    getLibraryManga: GetLibraryManga,
    preferences: SourcePreferences,
) : SearchViewModel(
    initialState = State(searchQuery = initialQuery, sourceFilter = SourceFilter.All),
    sourcePreferences = sourcePreferences,
    sourceManager = sourceManager,
    extensionManager = extensionManager,
    networkToLocalManga = networkToLocalManga,
    getManga = getManga,
    preferences = preferences,
) {

    @AssistedFactory
    @ManualViewModelAssistedFactoryKey
    @ContributesIntoMap(AppScope::class)
    interface Factory : ManualViewModelAssistedFactory {
        fun create(
            initialQuery: String,
            initialExtensionFilter: String?,
            workNames: List<String>,
        ): GlobalSearchViewModel
    }

    /** Null when the search is limited to an extension, which is about that source and not about finding a manga. */
    val workSearch = if (initialExtensionFilter == null) {
        WorkSearch(
            scope = viewModelScope,
            search = state,
            networkToLocalManga = networkToLocalManga,
            favorites = getLibraryManga.subscribe()
                .map { library -> library.mapTo(HashSet()) { it.manga.id } }
                .distinctUntilChanged(),
            catalogue = ::titleCatalogue,
        )
    } else {
        null
    }

    val searchByManga = preferences.searchByManga

    init {
        extensionFilter = initialExtensionFilter
        if (initialQuery.isNotBlank() || !initialExtensionFilter.isNullOrBlank()) {
            search()
        }
        workSearch?.find(workNames) { name ->
            updateSearchQuery(name)
            search()
        }
    }

    /** Not limited to the pinned sources, since it is only asked for names. */
    private suspend fun titleCatalogue(): TitleCatalogue? =
        super.getEnabledSources().firstNotNullOfOrNull { it as? TitleCatalogue }

    override suspend fun getEnabledSources(): List<Source> {
        return super.getEnabledSources()
            .filter { state.value.sourceFilter != SourceFilter.PinnedOnly || "${it.id}" in pinnedSources }
    }
}
