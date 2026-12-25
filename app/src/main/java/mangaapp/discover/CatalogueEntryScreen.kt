package mangaapp.discover

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactoryKey
import dev.zacsweers.metrox.viewmodel.assistedMetroViewModel
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.manga.components.MangaCover
import eu.kanade.presentation.util.Screen
import eu.kanade.tachiyomi.ui.browse.source.globalsearch.GlobalSearchScreen
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import logcat.LogPriority
import mangaapp.search.normalizeTitle
import tachiyomi.core.common.util.system.logcat
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource

/** A work of the catalogue: what it is about, its score in each service and the way to the sources that have it. */
class CatalogueEntryScreen(private val initial: CatalogueEntry) : Screen() {

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val uriHandler = LocalUriHandler.current
        val viewModel = assistedMetroViewModel<CatalogueEntryViewModel, CatalogueEntryViewModel.Factory> {
            create(initial)
        }
        val entry by viewModel.entry.collectAsStateWithLifecycle()

        Scaffold(
            topBar = { AppBar(title = entry.title, navigateUp = navigator::pop, scrollBehavior = it) },
        ) { contentPadding ->
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(contentPadding)
                    .padding(MaterialTheme.padding.medium),
                verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.medium),
            ) {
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
                Button(
                    onClick = { navigator.push(GlobalSearchScreen(workNames = entry.names)) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(MR.strings.read_options_title))
                }
                Scores(entry)
                if (entry.genres.isNotEmpty()) {
                    val genres = entry.genres.map { name ->
                        Genre.entries.find { it.myAnimeList.equals(name, ignoreCase = true) }
                            ?.let { stringResource(it.label) }
                            ?: name
                    }
                    SecondaryText(genres.joinToString(" · "))
                }
                entry.synopsis?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                TextButton(onClick = { uriHandler.openUri(entry.url) }) {
                    Text(stringResource(MR.strings.discover_open_site, entry.service.siteName))
                }
            }
        }
    }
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
private fun SecondaryText(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@AssistedInject
class CatalogueEntryViewModel(
    @Assisted initial: CatalogueEntry,
    repository: CatalogueRepository,
) : ViewModel() {

    @AssistedFactory
    @ManualViewModelAssistedFactoryKey
    @ContributesIntoMap(AppScope::class)
    interface Factory : ManualViewModelAssistedFactory {
        fun create(initial: CatalogueEntry): CatalogueEntryViewModel
    }

    val entry: StateFlow<CatalogueEntry>
        field = MutableStateFlow(initial)

    init {
        viewModelScope.launch {
            try {
                repository.lookup(initial)?.let { entry.value = initial.completedWith(it) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // What the service said is enough to go on
                logcat(LogPriority.WARN, e)
            }
        }
    }
}

/** Adds what [other], the same work in another service, knows and this one doesn't. */
internal fun CatalogueEntry.completedWith(other: CatalogueEntry): CatalogueEntry = copy(
    // The other one has the name in Portuguese, which is the first when there is one
    names = (other.names.take(1) + names + other.names).distinctBy(::normalizeTitle),
    genres = genres.ifEmpty { other.genres },
    synopsis = synopsis ?: other.synopsis,
    year = year ?: other.year,
    scores = other.scores,
)

/** One score for each service, with the one the work was found in as that service gave it. */
internal fun CatalogueEntry.allScores(): List<ServiceScore> {
    if (service == RankingService.MangaBaka) return scores
    val own = score?.let { ServiceScore(service.siteName, it) }
    return listOfNotNull(own) + scores.filter { it.site != own?.site }
}
