package eu.kanade.tachiyomi.ui.browse.source.globalsearch

import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import dev.zacsweers.metrox.viewmodel.assistedMetroViewModel
import eu.kanade.presentation.browse.GlobalSearchScreen
import eu.kanade.presentation.util.Screen
import eu.kanade.tachiyomi.ui.browse.source.browse.BrowseSourceScreen
import eu.kanade.tachiyomi.ui.manga.MangaScreen
import mangaapp.search.FindingWorkScreen
import mangaapp.search.ReadOptionsScreen
import tachiyomi.core.common.preference.toggle
import tachiyomi.presentation.core.screens.LoadingScreen
import tachiyomi.presentation.core.util.collectAsState

class GlobalSearchScreen(
    val searchQuery: String = "",
    private val extensionFilter: String? = null,
    /** Names of a work to go straight to, instead of a text to search for. */
    private val workNames: List<String> = emptyList(),
) : Screen() {

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow

        val viewModel =
            assistedMetroViewModel<GlobalSearchViewModel, GlobalSearchViewModel.Factory> {
                create(
                    initialQuery = searchQuery,
                    initialExtensionFilter = extensionFilter,
                    workNames = workNames,
                )
            }
        val state by viewModel.state.collectAsState()
        var showSingleLoadingScreen by remember {
            mutableStateOf(searchQuery.isNotEmpty() && !extensionFilter.isNullOrEmpty() && state.total == 1)
        }

        if (showSingleLoadingScreen) {
            LoadingScreen()

            LaunchedEffect(state.items) {
                when (val result = state.items.values.singleOrNull()) {
                    SearchItemResult.Loading -> return@LaunchedEffect
                    is SearchItemResult.Success -> {
                        val manga = result.result.singleOrNull()
                        if (manga != null) {
                            navigator.replace(MangaScreen(manga.id, true))
                        } else {
                            // Backoff to result screen
                            showSingleLoadingScreen = false
                        }
                    }
                    else -> showSingleLoadingScreen = false
                }
            }
            return
        }

        val workSearch = viewModel.workSearch
        val workState = workSearch?.state?.collectAsState()?.value
        val searchByManga by viewModel.searchByManga.collectAsState()
        val worksListState = key(state.submittedQuery) { rememberLazyListState() }
        val opened = workState?.opened

        // Coming from a manga, what matters is where to read it
        val isAboutWork = workNames.isNotEmpty()
        val isFinding = workSearch?.isFinding?.collectAsState()?.value == true

        if (isFinding && opened == null) {
            FindingWorkScreen(title = workNames.first(), navigateUp = navigator::pop)
        } else if (workSearch != null && (searchByManga || isAboutWork) && opened != null) {
            ReadOptionsScreen(
                opened = opened,
                favorites = workState.favorites,
                navigateUp = { if (workSearch.isOpenedByFind) navigator.pop() else workSearch.close() },
                onClickOption = { navigator.push(MangaScreen(it.id, true)) },
                onSearchOtherNames = workSearch::searchOtherNames,
            )
        } else {
            GlobalSearchScreen(
                state = state,
                navigateUp = navigator::pop,
                onChangeSearchQuery = viewModel::updateSearchQuery,
                onSearch = { viewModel.search() },
                getManga = { viewModel.getManga(it) },
                onChangeSearchFilter = viewModel::setSourceFilter,
                onToggleResults = viewModel::toggleFilterResults,
                onClickSource = {
                    navigator.push(BrowseSourceScreen(it.id, state.searchQuery))
                },
                onClickItem = { navigator.push(MangaScreen(it.id, true)) },
                onLongClickItem = { navigator.push(MangaScreen(it.id, true)) },
                works = workState?.works.orEmpty(),
                favorites = workState?.favorites.orEmpty(),
                onRetryFailed = viewModel::retryFailed,
                searchByManga = searchByManga.takeIf { workSearch != null },
                onToggleSearchByManga = viewModel.searchByManga::toggle,
                worksListState = worksListState,
                onClickWork = { workSearch?.open(it) },
            )
        }
    }
}
