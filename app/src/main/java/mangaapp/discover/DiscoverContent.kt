package mangaapp.discover

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.icerock.moko.resources.StringResource
import eu.kanade.presentation.components.AdaptiveSheet
import eu.kanade.presentation.manga.components.MangaCover
import eu.kanade.presentation.util.formattedMessage
import kotlinx.coroutines.flow.Flow
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Close
import mihon.icons.materialsymbols.rounded.FilterList
import mihon.icons.materialsymbols.rounded.Refresh
import mihon.icons.materialsymbols.rounded.Search
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.screens.EmptyScreen
import tachiyomi.presentation.core.screens.EmptyScreenAction
import tachiyomi.presentation.core.screens.LoadingScreen
import java.util.Locale

@Composable
fun DiscoverContent(
    state: DiscoverViewModel.State,
    focusSearch: Flow<Unit>,
    onClickSearch: () -> Unit,
    onChangeFilter: (CatalogueFilter) -> Unit,
    onLoadMore: () -> Unit,
    onKeepLooking: () -> Unit,
    onRetry: () -> Unit,
    onClickEntry: (CatalogueEntry) -> Unit,
) {
    var showFilters by rememberSaveable { mutableStateOf(false) }
    // Starts from the top with every filter, but stays in place when coming back
    val gridState = key(state.filter) { rememberLazyGridState() }

    Scaffold(
        topBar = {
            Surface {
                Column(modifier = Modifier.statusBarsPadding()) {
                    val onClickFilters = { showFilters = true }
                    if (LocalConfiguration.current.screenHeightDp < COMPACT_HEIGHT) {
                        // A phone on its side has no room for three rows
                        ChipRow {
                            if (state.filter.isYaoi) {
                                SearchInput(state.filter, focusSearch, onChangeFilter, Modifier.width(240.dp))
                            } else {
                                IconButton(onClick = onClickSearch) {
                                    Icon(MaterialSymbols.Rounded.Search, stringResource(MR.strings.discover_search))
                                }
                            }
                            ServiceChips(state.filter, onChangeFilter)
                            OrderChips(state.filter, onChangeFilter, onClickFilters)
                        }
                    } else {
                        if (state.filter.isYaoi) {
                            SearchInput(
                                filter = state.filter,
                                focus = focusSearch,
                                onChangeFilter = onChangeFilter,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(
                                        horizontal = MaterialTheme.padding.medium,
                                        vertical = MaterialTheme.padding.small,
                                    ),
                            )
                        } else {
                            SearchField(onClick = onClickSearch)
                        }
                        ChipRow { ServiceChips(state.filter, onChangeFilter) }
                        ChipRow { OrderChips(state.filter, onChangeFilter, onClickFilters) }
                    }
                }
            }
        },
    ) { contentPadding ->
        val context = LocalContext.current
        when {
            state.entries.isNotEmpty() ->
                CatalogueGrid(state, gridState, contentPadding, onLoadMore, onKeepLooking, onRetry, onClickEntry)
            state.error != null -> EmptyScreen(
                message = with(context) { state.error.formattedMessage },
                modifier = Modifier.padding(contentPadding),
                actions = listOf(
                    EmptyScreenAction(MR.strings.action_retry, MaterialSymbols.Rounded.Refresh, onRetry),
                ),
            )
            state.isLoading -> LoadingScreen(Modifier.padding(contentPadding))
            // The app may still have pages to look for matches in
            state.nextPage != null -> EmptyScreen(
                stringRes = MR.strings.no_results_found,
                modifier = Modifier.padding(contentPadding),
                actions = listOf(
                    EmptyScreenAction(MR.strings.discover_keep_looking, MaterialSymbols.Rounded.Search, onKeepLooking),
                ),
            )
            state.filter.isQueryTooShort ->
                EmptyScreen(MR.strings.discover_query_too_short, Modifier.padding(contentPadding))
            else -> EmptyScreen(MR.strings.no_results_found, Modifier.padding(contentPadding))
        }
    }

    if (showFilters) {
        AdaptiveSheet(onDismissRequest = { showFilters = false }) {
            FilterSheet(state.filter, onChangeFilter)
        }
    }
}

@Composable
private fun SearchField(onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = MaterialTheme.padding.medium, vertical = MaterialTheme.padding.small),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(
            modifier = Modifier.padding(MaterialTheme.padding.medium),
            horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.medium),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(imageVector = MaterialSymbols.Rounded.Search, contentDescription = null)
            Text(text = stringResource(MR.strings.discover_search))
        }
    }
}

/** Looks in the catalogue itself, and not in the sources: that is where it is known what a work is about. */
@Composable
private fun SearchInput(
    filter: CatalogueFilter,
    focus: Flow<Unit>,
    onChangeFilter: (CatalogueFilter) -> Unit,
    modifier: Modifier = Modifier,
) {
    var text by rememberSaveable { mutableStateOf(filter.query.orEmpty()) }
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val search = { value: String ->
        text = value
        onChangeFilter(filter.copy(query = value.trim().ifEmpty { null }))
    }

    // Android gives the text back after closing the app, but not the catalogue
    LaunchedEffect(Unit) { if (filter.query == null && text.isNotBlank()) search(text) }
    LaunchedEffect(focus) { focus.collect { focusRequester.requestFocus() } }
    BackHandler(enabled = text.isNotEmpty()) {
        search("")
        focusManager.clearFocus()
    }

    TextField(
        value = text,
        onValueChange = search,
        modifier = modifier.focusRequester(focusRequester),
        placeholder = { Text(stringResource(MR.strings.discover_search_yaoi)) },
        leadingIcon = { Icon(MaterialSymbols.Rounded.Search, contentDescription = null) },
        trailingIcon = {
            if (text.isNotEmpty()) {
                IconButton(onClick = { search("") }) {
                    Icon(MaterialSymbols.Rounded.Close, stringResource(MR.strings.action_reset))
                }
            }
        },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
        shape = CircleShape,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
        ),
    )
}

@Composable
private fun ServiceChips(filter: CatalogueFilter, onChangeFilter: (CatalogueFilter) -> Unit) {
    RankingService.entries.forEach { service ->
        FilterChip(
            selected = filter.service == service,
            onClick = { onChangeFilter(filter.with(service)) },
            label = {
                Text(
                    when (service) {
                        RankingService.MangaBaka -> stringResource(MR.strings.discover_all_services)
                        else -> service.siteName
                    },
                )
            },
        )
    }
}

@Composable
private fun OrderChips(
    filter: CatalogueFilter,
    onChangeFilter: (CatalogueFilter) -> Unit,
    onClickFilters: () -> Unit,
) {
    // What is looked for comes in the order of the closest names
    if (filter.query == null) {
        filter.service.orders.forEach { order ->
            FilterChip(
                selected = filter.order == order,
                onClick = { onChangeFilter(filter.copy(order = order)) },
                label = { Text(stringResource(order.label)) },
            )
        }
    }
    val isManhwa = filter.type == WorkType.Manhwa
    FilterChip(
        selected = isManhwa,
        onClick = { onChangeFilter(filter.copy(type = if (isManhwa) null else WorkType.Manhwa)) },
        label = { Text(stringResource(WorkType.Manhwa.label)) },
    )
    FilterChip(
        selected = filter.count > 0,
        onClick = onClickFilters,
        leadingIcon = { Icon(MaterialSymbols.Rounded.FilterList, contentDescription = null) },
        label = {
            val label = stringResource(MR.strings.action_filter)
            Text(if (filter.count > 0) "$label (${filter.count})" else label)
        },
    )
}

@Composable
private fun ChipRow(content: @Composable () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = MaterialTheme.padding.medium),
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        content()
    }
}

@Composable
private fun CatalogueGrid(
    state: DiscoverViewModel.State,
    gridState: LazyGridState,
    contentPadding: PaddingValues,
    onLoadMore: () -> Unit,
    onKeepLooking: () -> Unit,
    onRetry: () -> Unit,
    onClickEntry: (CatalogueEntry) -> Unit,
) {
    LaunchedEffect(gridState, state.entries.size) {
        snapshotFlow { gridState.layoutInfo }.collect { layout ->
            val last = layout.visibleItemsInfo.lastOrNull()?.index ?: return@collect
            if (last >= layout.totalItemsCount - LOAD_AHEAD) onLoadMore()
        }
    }

    // The keyboard would cover half of the covers
    val focusManager = LocalFocusManager.current
    LaunchedEffect(gridState.isScrollInProgress) {
        if (gridState.isScrollInProgress) focusManager.clearFocus()
    }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 104.dp),
        state = gridState,
        contentPadding = PaddingValues(
            start = MaterialTheme.padding.small,
            end = MaterialTheme.padding.small,
            top = contentPadding.calculateTopPadding() + MaterialTheme.padding.small,
            bottom = contentPadding.calculateBottomPadding() + MaterialTheme.padding.small,
        ),
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.extraSmall),
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.extraSmall),
    ) {
        item(key = "credit", span = { GridItemSpan(maxLineSpan) }) {
            Text(
                text = when (state.filter.service) {
                    RankingService.MangaBaka -> stringResource(MR.strings.discover_credit_all)
                    else -> stringResource(MR.strings.discover_credit, state.filter.service.siteName)
                },
                modifier = Modifier.padding(horizontal = MaterialTheme.padding.small),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        items(state.entries, key = { it.id }) { entry ->
            CatalogueItem(entry, onClick = { onClickEntry(entry) })
        }
        if (state.isLoading || state.isPaused || state.error != null) {
            item(key = "status", span = { GridItemSpan(maxLineSpan) }) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(MaterialTheme.padding.medium),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (state.error != null) {
                        val context = LocalContext.current
                        Text(with(context) { state.error.formattedMessage })
                        TextButton(onClick = onRetry) { Text(stringResource(MR.strings.action_retry)) }
                    } else if (state.isPaused) {
                        TextButton(onClick = onKeepLooking) { Text(stringResource(MR.strings.discover_keep_looking)) }
                    } else {
                        CircularProgressIndicator()
                    }
                }
            }
        }
    }
}

@Composable
private fun CatalogueItem(entry: CatalogueEntry, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .clip(MaterialTheme.shapes.small)
            .clickable(onClick = onClick)
            .padding(MaterialTheme.padding.extraSmall),
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.extraSmall),
    ) {
        Box {
            MangaCover.Book(data = entry.coverUrl, modifier = Modifier.fillMaxWidth())
            entry.score?.let {
                Badge("★ ${formatScore(it)}", MaterialTheme.colorScheme.secondary, Modifier.align(Alignment.TopStart))
            }
            if (entry.isAdult && entry.allowsAdult) {
                Badge("+18", MaterialTheme.colorScheme.error, Modifier.align(Alignment.TopEnd))
            }
            // The ones that are read by scrolling
            entry.type?.takeIf { it.isLongStrip }?.let {
                Badge(
                    text = stringResource(it.label),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.align(Alignment.BottomStart),
                )
            }
        }
        Text(
            text = entry.title,
            style = MaterialTheme.typography.titleSmall,
            // The same height for all, so the covers of a row stay aligned
            minLines = 2,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun Badge(text: String, color: Color, modifier: Modifier) {
    Surface(
        modifier = modifier.padding(MaterialTheme.padding.extraSmall),
        shape = MaterialTheme.shapes.extraSmall,
        color = color,
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
            style = MaterialTheme.typography.labelSmall,
        )
    }
}

@Composable
private fun FilterSheet(filter: CatalogueFilter, onChangeFilter: (CatalogueFilter) -> Unit) {
    Column(
        modifier = Modifier
            .verticalScroll(rememberScrollState())
            .padding(MaterialTheme.padding.medium),
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(MR.strings.action_filter),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleLarge,
            )
            TextButton(
                onClick = { onChangeFilter(filter.cleared()) },
                enabled = filter.count > 0,
            ) {
                Text(stringResource(MR.strings.action_reset))
            }
        }
        FilterGroup(MR.strings.discover_type, WorkType.entries, filter.type, { it.label }) {
            onChangeFilter(filter.copy(type = it))
        }
        FilterGroup(MR.strings.status, WorkStatus.entries, filter.status, { it.label }) {
            onChangeFilter(filter.copy(status = it))
        }
        FilterGroup(MR.strings.discover_genre, Genre.entries, filter.genre, { it.label }) {
            onChangeFilter(filter.copy(genre = it))
        }
    }
}

/** One choice at most: tapping the chosen one again clears it. */
@Composable
private fun <T> FilterGroup(
    title: StringResource,
    options: List<T>,
    selected: T?,
    label: (T) -> StringResource,
    onSelect: (T?) -> Unit,
) {
    Text(text = stringResource(title), style = MaterialTheme.typography.titleSmall)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small)) {
        options.forEach { option ->
            FilterChip(
                selected = option == selected,
                onClick = { onSelect(option.takeIf { it != selected }) },
                label = { Text(stringResource(label(option))) },
            )
        }
    }
}

internal fun formatScore(score: Double): String = String.format(Locale.getDefault(), "%.1f", score)

private val CatalogueOrder.label: StringResource
    get() = when (this) {
        CatalogueOrder.Popular -> MR.strings.discover_popular
        CatalogueOrder.TopRated -> MR.strings.discover_top_rated
        CatalogueOrder.Trending -> MR.strings.discover_trending
    }

internal val WorkType.label: StringResource
    get() = when (this) {
        WorkType.Manga -> MR.strings.discover_type_manga
        WorkType.Manhwa -> MR.strings.discover_type_manhwa
        WorkType.Manhua -> MR.strings.discover_type_manhua
    }

internal val WorkStatus.label: StringResource
    get() = when (this) {
        WorkStatus.Ongoing -> MR.strings.ongoing
        WorkStatus.Completed -> MR.strings.completed
    }

internal val Genre.label: StringResource
    get() = when (this) {
        Genre.Action -> MR.strings.genre_action
        Genre.Adventure -> MR.strings.genre_adventure
        Genre.Comedy -> MR.strings.genre_comedy
        Genre.Drama -> MR.strings.genre_drama
        Genre.Fantasy -> MR.strings.genre_fantasy
        Genre.Horror -> MR.strings.genre_horror
        Genre.Mystery -> MR.strings.genre_mystery
        Genre.Psychological -> MR.strings.genre_psychological
        Genre.Romance -> MR.strings.genre_romance
        Genre.SciFi -> MR.strings.genre_sci_fi
        Genre.SliceOfLife -> MR.strings.genre_slice_of_life
        Genre.Sports -> MR.strings.genre_sports
        Genre.Supernatural -> MR.strings.genre_supernatural
        Genre.Shounen -> MR.strings.genre_shounen
        Genre.Shoujo -> MR.strings.genre_shoujo
        Genre.Seinen -> MR.strings.genre_seinen
        Genre.Josei -> MR.strings.genre_josei
    }

/** Items left to scroll when the next page is asked for. */
private const val LOAD_AHEAD = 9

/** In dp. */
private const val COMPACT_HEIGHT = 480
