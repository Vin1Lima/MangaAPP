package mangaapp.discover

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import dev.zacsweers.metrox.viewmodel.assistedMetroViewModel
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.manga.components.MangaCover
import eu.kanade.presentation.util.Screen
import eu.kanade.presentation.util.formatChapterNumber
import eu.kanade.tachiyomi.ui.browse.source.globalsearch.GlobalSearchScreen
import eu.kanade.tachiyomi.ui.browse.source.globalsearch.SearchItemResult
import eu.kanade.tachiyomi.ui.manga.MangaScreen
import eu.kanade.tachiyomi.ui.reader.ReaderActivity
import eu.kanade.tachiyomi.util.system.toast
import mangaapp.search.ReadOptionsScreen
import mangaapp.search.ReadProgress
import mangaapp.search.WorkChapter
import mangaapp.search.normalizeTitle
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource

/** A work of the catalogue: what it is about, its score in each service and its chapters, whatever source has them. */
class CatalogueEntryScreen(private val initial: CatalogueEntry) : Screen() {

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val context = LocalContext.current
        val uriHandler = LocalUriHandler.current
        val viewModel = assistedMetroViewModel<CatalogueEntryViewModel, CatalogueEntryViewModel.Factory> {
            create(initial)
        }
        val entry by viewModel.entry.collectAsStateWithLifecycle()
        val found by viewModel.workSearch.state.collectAsStateWithLifecycle()
        val search by viewModel.state.collectAsStateWithLifecycle()
        val chapters by viewModel.chapters.collectAsStateWithLifecycle()
        val isFinding by viewModel.workSearch.isFinding.collectAsStateWithLifecycle()
        val isPreparing by viewModel.isPreparing.collectAsStateWithLifecycle()
        val openingChapter by viewModel.openingChapter.collectAsStateWithLifecycle()
        var showSources by rememberSaveable { mutableStateOf(false) }
        var isOldestFirst by rememberSaveable { mutableStateOf(false) }
        val listState = rememberLazyListState()

        // Android doesn't let the reader open while the app is in the background
        val lifecycleOwner = LocalLifecycleOwner.current
        LaunchedEffect(lifecycleOwner) {
            lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.eventFlow.collect { event ->
                    when (event) {
                        is CatalogueEntryViewModel.Event.OpenReader ->
                            context.startActivity(ReaderActivity.newIntent(context, event.mangaId, event.chapterId))
                        CatalogueEntryViewModel.Event.ChapterUnavailable ->
                            context.toast(MR.strings.catalogue_chapter_unavailable)
                    }
                }
            }
        }

        val opened = found.opened
        if (showSources && opened != null) {
            ReadOptionsScreen(
                opened = opened,
                favorites = found.favorites,
                navigateUp = { showSources = false },
                onClickOption = { navigator.push(MangaScreen(it.id, true)) },
                onSearchOtherNames = viewModel.workSearch::searchOtherNames,
            )
            return
        }

        Scaffold(
            topBar = { AppBar(title = entry.title, navigateUp = navigator::pop, scrollBehavior = it) },
        ) { contentPadding ->
            LazyColumn(state = listState, contentPadding = contentPadding) {
                item(key = "details") {
                    Column(
                        modifier = Modifier.padding(MaterialTheme.padding.medium),
                        verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.medium),
                    ) {
                        Header(entry)
                        chapters.next?.let {
                            ReadButton(it, chapters.progress, openingChapter) { viewModel.open(it) }
                        }
                        Scores(entry)
                        Genres(entry)
                        entry.synopsis?.let { Synopsis(it) }
                        TextButton(onClick = { uriHandler.openUri(entry.url) }) {
                            Text(stringResource(MR.strings.discover_open_site, entry.service.siteName))
                        }
                    }
                }
                catalogueChapters(
                    chapters = chapters,
                    opened = opened,
                    isSearching = isPreparing || isFinding || search.isSearching,
                    failedSources = search.items.count { it.value is SearchItemResult.Error },
                    openingChapter = openingChapter,
                    isOldestFirst = isOldestFirst,
                    onReverse = { isOldestFirst = !isOldestFirst },
                    onClickChapter = viewModel::open,
                    onClickSources = {
                        viewModel.cancelOpening()
                        showSources = true
                    },
                    onClickSearch = {
                        viewModel.cancelOpening()
                        navigator.push(GlobalSearchScreen(entry.title))
                    },
                    onRetry = viewModel::retry,
                )
            }
        }
    }
}

@Composable
private fun Header(entry: CatalogueEntry) {
    Row(horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.medium)) {
        MangaCover.Book(data = entry.coverUrl, modifier = Modifier.width(120.dp))
        Column(verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.extraSmall)) {
            Text(entry.title, style = MaterialTheme.typography.titleLarge)
            entry.names.find {
                normalizeTitle(it) != normalizeTitle(entry.title)
            }?.let { SecondaryText(it) }
            SecondaryText(
                listOfNotNull(
                    entry.type?.let { stringResource(it.label) },
                    entry.year?.toString(),
                    entry.status?.let { stringResource(it.label) },
                ).joinToString(" · "),
            )
        }
    }
}

@Composable
private fun ReadButton(chapter: WorkChapter, progress: ReadProgress, openingChapter: String?, onClick: () -> Unit) {
    val hasStarted = progress.read.isNotEmpty() || progress.started.isNotEmpty()
    Button(onClick = onClick, enabled = openingChapter == null, modifier = Modifier.fillMaxWidth()) {
        if (openingChapter == chapter.key) {
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        } else {
            val number = chapter.number?.let(::formatChapterNumber)
            Text(
                when {
                    number == null -> stringResource(
                        if (hasStarted) MR.strings.action_resume else MR.strings.action_start,
                    )
                    hasStarted -> stringResource(MR.strings.catalogue_continue_chapter, number)
                    else -> stringResource(MR.strings.catalogue_read_chapter, number)
                },
            )
        }
    }
}

@Composable
private fun Genres(entry: CatalogueEntry) {
    if (entry.genres.isEmpty()) return
    val genres = entry.genres.map { name ->
        Genre.entries.find { it.myAnimeList.equals(name, ignoreCase = true) }
            ?.let { stringResource(it.label) }
            ?: name
    }
    SecondaryText(genres.joinToString(" · "))
}

/** Only the beginning until it is tapped, since the chapters are below it. */
@Composable
private fun Synopsis(text: String) {
    var isExpanded by rememberSaveable { mutableStateOf(false) }
    Text(
        text = text,
        modifier = Modifier
            .clickable { isExpanded = !isExpanded }
            .animateContentSize(),
        style = MaterialTheme.typography.bodyMedium,
        maxLines = if (isExpanded) Int.MAX_VALUE else 4,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun Scores(entry: CatalogueEntry) {
    val scores = entry.allScores()
    if (scores.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small)) {
        Text(stringResource(MR.strings.discover_scores), style = MaterialTheme.typography.titleSmall)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
            verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
        ) {
            scores.forEach { (site, score) ->
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    Column(
                        modifier = Modifier.padding(MaterialTheme.padding.small),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = "★ ${formatScore(score)}",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(site, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}

@Composable
internal fun SecondaryText(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** Adds what [other], the same work in another service, knows and this one doesn't. */
internal fun CatalogueEntry.completedWith(other: CatalogueEntry): CatalogueEntry = copy(
    // The other one has the name in Portuguese, which is the first when there is one
    names = (other.names.take(1) + names + other.names).distinctBy(::normalizeTitle),
    genres = genres.ifEmpty { other.genres },
    synopsis = synopsis ?: other.synopsis,
    year = year ?: other.year,
    scores = other.scores,
    type = type ?: other.type,
    isAdult = isAdult || other.isAdult,
)

/** One score for each service, with the one the work was found in as that service gave it. */
internal fun CatalogueEntry.allScores(): List<ServiceScore> {
    if (service == RankingService.MangaBaka) return scores
    val own = score?.let { ServiceScore(service.siteName, it) }
    return listOfNotNull(own) + scores.filter { it.site != own?.site }
}
