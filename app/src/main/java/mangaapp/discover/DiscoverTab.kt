package mangaapp.discover

import androidx.compose.animation.graphics.res.animatedVectorResource
import androidx.compose.animation.graphics.vector.AnimatedImageVector
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.Navigator
import cafe.adriel.voyager.navigator.currentOrThrow
import cafe.adriel.voyager.navigator.tab.LocalTabNavigator
import cafe.adriel.voyager.navigator.tab.TabOptions
import dev.zacsweers.metrox.viewmodel.assistedMetroViewModel
import eu.kanade.presentation.util.Tab
import eu.kanade.presentation.util.rememberAnimatedVectorPainter
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.ui.browse.source.globalsearch.GlobalSearchScreen
import eu.kanade.tachiyomi.ui.main.MainActivity
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.receiveAsFlow
import mihon.app.di.appGraph
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Favorite
import mihon.icons.materialsymbols.roundedfilled.Favorite
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.collectAsState

/** Where to find something to read, no matter which source has it. */
data object DiscoverTab : Tab {

    override val options: TabOptions
        @Composable
        get() {
            val isSelected = LocalTabNavigator.current.current.key == key
            val enter = AnimatedImageVector.animatedVectorResource(R.drawable.animated_browse_enter)
            val exit = AnimatedImageVector.animatedVectorResource(R.drawable.animated_browse_exit)
            return TabOptions(
                index = 3u,
                title = stringResource(MR.strings.label_discover),
                icon = rememberAnimatedVectorPainter(enter, exit, isSelected),
            )
        }

    override suspend fun onReselect(navigator: Navigator) {
        navigator.push(GlobalSearchScreen())
    }

    @Composable
    override fun Content() = CatalogueTabContent(CatalogueFilter())
}

/** The catalogue with nothing but yaoi. Only there when the reader turns it on in the settings. */
data object YaoiTab : Tab {

    override val options: TabOptions
        @Composable
        get() {
            val isSelected = LocalTabNavigator.current.current.key == key
            return TabOptions(
                index = 4u,
                title = stringResource(MR.strings.label_yaoi),
                icon = rememberVectorPainter(
                    if (isSelected) MaterialSymbols.RoundedFilled.Favorite else MaterialSymbols.Rounded.Favorite,
                ),
            )
        }

    private val focusSearch = Channel<Unit>(Channel.CONFLATED)
    private val focusSearchFlow = focusSearch.receiveAsFlow()

    override suspend fun onReselect(navigator: Navigator) {
        focusSearch.send(Unit)
    }

    @Composable
    override fun Content() {
        val context = LocalContext.current
        val showsAdult by remember { context.appGraph.uiPreferences.showAdultYaoi }.collectAsState()
        CatalogueTabContent(CatalogueFilter(isYaoi = true, showsAdult = showsAdult), focusSearchFlow)
    }
}

@Composable
private fun Tab.CatalogueTabContent(initialFilter: CatalogueFilter, focusSearch: Flow<Unit> = emptyFlow()) {
    val context = LocalContext.current
    val navigator = LocalNavigator.currentOrThrow
    // The tabs share the owner of the view models
    val viewModel = assistedMetroViewModel<DiscoverViewModel, DiscoverViewModel.Factory>(key = key) {
        create(initialFilter)
    }
    val state by viewModel.state.collectAsStateWithLifecycle()

    // Changed in the settings while the tab was open
    LaunchedEffect(initialFilter.showsAdult) {
        viewModel.setFilter(viewModel.state.value.filter.copy(showsAdult = initialFilter.showsAdult))
    }

    DiscoverContent(
        state = state,
        focusSearch = focusSearch,
        onClickSearch = { navigator.push(GlobalSearchScreen()) },
        onChangeFilter = viewModel::setFilter,
        onLoadMore = viewModel::loadMore,
        onKeepLooking = viewModel::keepLooking,
        onRetry = viewModel::retry,
        onClickEntry = { navigator.push(CatalogueEntryScreen(it)) },
    )

    LaunchedEffect(Unit) {
        (context as? MainActivity)?.ready = true
    }
}
