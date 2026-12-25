package mangaapp.search

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.browse.components.InLibraryBadge
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.manga.components.MangaCover
import eu.kanade.presentation.util.formatChapterNumber
import eu.kanade.tachiyomi.util.system.LocaleHelper
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Refresh
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.asMangaCover
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.pluralStringResource
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.screens.EmptyScreen
import tachiyomi.presentation.core.screens.EmptyScreenAction
import tachiyomi.presentation.core.screens.LoadingScreen
import java.util.Locale

/** The manga found by the search, each one once. */
@Composable
fun WorkList(
    works: List<Work>,
    favorites: Set<Long>,
    isSearching: Boolean,
    failedSources: Int,
    onRetryFailed: () -> Unit,
    listState: LazyListState,
    contentPadding: PaddingValues,
    onClickWork: (Work) -> Unit,
) {
    // Better matches show up above as sources answer. The list would stay at the item that was the first until then.
    DisposableEffect(works) {
        Snapshot.withoutReadObservation {
            val isAtTop = listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0
            if (isAtTop && !listState.isScrollInProgress) listState.requestScrollToItem(0)
        }
        onDispose {}
    }

    when {
        works.isEmpty() && isSearching -> LoadingScreen(Modifier.padding(contentPadding))
        works.isEmpty() && failedSources > 0 -> EmptyScreen(
            message = pluralStringResource(MR.plurals.sources_not_responding, failedSources, failedSources),
            modifier = Modifier.padding(contentPadding),
            actions = listOf(
                EmptyScreenAction(MR.strings.action_retry, MaterialSymbols.Rounded.Refresh, onRetryFailed),
            ),
        )
        works.isEmpty() -> EmptyScreen(MR.strings.no_results_found, Modifier.padding(contentPadding))
        else -> LazyColumn(state = listState, contentPadding = contentPadding) {
            items(works, key = { it.key }) { work ->
                WorkItem(
                    work = work,
                    isInLibrary = work.options.any { it.manga.id in favorites },
                    onClick = { onClickWork(work) },
                    modifier = Modifier.animateItem(),
                )
            }
            if (!isSearching && failedSources > 0) {
                item(key = "failed") { FailedSourcesItem(failedSources, onRetryFailed) }
            }
        }
    }
}

@Composable
private fun FailedSourcesItem(count: Int, onRetry: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(MaterialTheme.padding.medium),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        SecondaryText(pluralStringResource(MR.plurals.sources_not_responding, count, count))
        TextButton(onClick = onRetry) {
            Text(stringResource(MR.strings.action_retry))
        }
    }
}

@Composable
private fun WorkItem(work: Work, isInLibrary: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    CoverRow(cover = work.options.cover(), coverWidth = 56, onClick = onClick, modifier = modifier) {
        Text(
            text = work.title,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        work.otherName?.let {
            SecondaryText(it, maxLines = 1)
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = pluralStringResource(MR.plurals.work_source_count, work.sourceCount, work.sourceCount),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            InLibraryBadge(enabled = isInLibrary)
        }
    }
}

/** While no source has the manga yet. */
@Composable
fun FindingWorkScreen(title: String, navigateUp: () -> Unit) {
    Scaffold(
        topBar = { scrollBehavior ->
            AppBar(
                title = title,
                subtitle = stringResource(MR.strings.read_options_finding),
                navigateUp = navigateUp,
                scrollBehavior = scrollBehavior,
            )
        },
    ) { contentPadding ->
        LoadingScreen(Modifier.padding(contentPadding))
    }
}

/** Where the opened manga can be read, the best source first. */
@Composable
fun ReadOptionsScreen(
    opened: WorkSearch.OpenedWork,
    favorites: Set<Long>,
    navigateUp: () -> Unit,
    onClickOption: (Manga) -> Unit,
    onSearchOtherNames: () -> Unit,
) {
    BackHandler(onBack = navigateUp)

    Scaffold(
        topBar = { scrollBehavior ->
            AppBar(
                title = opened.work.title,
                subtitle = stringResource(MR.strings.read_options_title),
                navigateUp = navigateUp,
                scrollBehavior = scrollBehavior,
            )
        },
    ) { contentPadding ->
        LazyColumn(contentPadding = contentPadding) {
            item(key = "status") {
                val total = opened.options.size
                SecondaryText(
                    text = if (opened.checked < total) {
                        stringResource(MR.strings.read_options_checking, opened.checked, total)
                    } else {
                        stringResource(MR.strings.read_options_explanation)
                    },
                    modifier = Modifier.padding(
                        horizontal = MaterialTheme.padding.medium,
                        vertical = MaterialTheme.padding.small,
                    ),
                )
            }
            if (opened.work.sharesTitle) {
                item(key = "shared-title") {
                    SecondaryText(
                        text = stringResource(MR.strings.read_options_shared_title),
                        modifier = Modifier.padding(
                            horizontal = MaterialTheme.padding.medium,
                            vertical = MaterialTheme.padding.small,
                        ),
                    )
                }
            }
            items(opened.options, key = { it.option.manga.id }) { option ->
                ReadOptionItem(
                    rated = option,
                    isBest = option === opened.options.first() && option.score != null && opened.options.size > 1,
                    isInLibrary = option.option.manga.id in favorites,
                    onClick = { onClickOption(option.option.manga) },
                    modifier = Modifier.animateItem(),
                )
            }
            if (opened.sourcesLeft > 0 || opened.otherNames.asked.isNotEmpty()) {
                item(key = "other-names") {
                    OtherNamesItem(opened, onSearchOtherNames)
                }
            }
        }
    }
}

@Composable
private fun ReadOptionItem(
    rated: RatedOption,
    isBest: Boolean,
    isInLibrary: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val manga = rated.option.manga
    Surface(
        modifier = modifier,
        color = if (isBest) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface,
    ) {
        CoverRow(
            cover = manga,
            coverWidth = 48,
            onClick = onClick,
            trailing = { OptionScore(rated) },
        ) {
            if (isBest) {
                Text(
                    text = stringResource(MR.strings.read_options_best),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = rated.option.source.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                InLibraryBadge(enabled = isInLibrary)
            }
            // The title in the source, to notice when it is another edition
            SecondaryText(manga.title, maxLines = 1)
            SecondaryText(optionDescription(rated))
        }
    }
}

@Composable
private fun OptionScore(rated: RatedOption) {
    when {
        rated.score != null -> Text(
            text = String.format(Locale.getDefault(), "%.1f", rated.score / 10.0),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.primary,
        )
        rated.check is SourceCheck.Loading -> CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
    }
}

@Composable
private fun optionDescription(rated: RatedOption): String = when (rated.check) {
    SourceCheck.Loading -> stringResource(MR.strings.read_options_loading)
    SourceCheck.Failed -> stringResource(MR.strings.read_options_failed)
    is SourceCheck.Done -> if (rated.score == null) {
        stringResource(MR.strings.no_chapters_error)
    } else {
        rated.reasons.map { reasonText(it) }.joinToString(" · ")
    }
}

@Composable
private fun reasonText(reason: RatingReason): String = when (reason) {
    RatingReason.Official -> stringResource(MR.strings.read_options_official)
    RatingReason.OnDevice -> stringResource(MR.strings.read_options_on_device)
    is RatingReason.Language -> LocaleHelper.getSourceDisplayName(reason.lang, LocalContext.current)
    is RatingReason.Chapters -> {
        val count = pluralStringResource(MR.plurals.manga_num_chapters, reason.count, reason.count.toString())
        reason.newest?.let { stringResource(MR.strings.read_options_up_to, count, formatChapterNumber(it)) } ?: count
    }
    is RatingReason.Behind ->
        pluralStringResource(MR.plurals.read_options_behind, reason.chapters, reason.chapters)
    RatingReason.OpensOnSite -> stringResource(MR.strings.read_options_on_site)
    RatingReason.Slow -> stringResource(MR.strings.read_options_slow)
}

@Composable
private fun OtherNamesItem(opened: WorkSearch.OpenedWork, onSearch: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(MaterialTheme.padding.medium),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
    ) {
        val search = opened.otherNames
        when {
            search.isSearching ->
                SecondaryText(stringResource(MR.strings.read_options_searching, search.done, search.total))
            opened.sourcesLeft > 0 -> {
                OutlinedButton(onClick = onSearch) {
                    Text(
                        pluralStringResource(
                            MR.plurals.read_options_search_other_names,
                            opened.sourcesLeft,
                            opened.sourcesLeft,
                        ),
                    )
                }
                SecondaryText(opened.work.searchNames.take(2).joinToString(" · "))
            }
            else ->
                SecondaryText(stringResource(MR.strings.read_options_searched))
        }
    }
}

@Composable
private fun CoverRow(
    cover: Manga,
    coverWidth: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: @Composable () -> Unit = {},
    content: @Composable () -> Unit,
) {
    Row(
        modifier = modifier
            .clickable(onClick = onClick)
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {}
            .padding(horizontal = MaterialTheme.padding.medium, vertical = MaterialTheme.padding.small),
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.medium),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MangaCover.Book(data = cover.asMangaCover(), modifier = Modifier.width(coverWidth.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.extraSmall),
        ) {
            content()
        }
        trailing()
    }
}

@Composable
private fun SecondaryText(text: String, modifier: Modifier = Modifier, maxLines: Int = Int.MAX_VALUE) {
    Text(
        text = text,
        modifier = modifier,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
}

private fun List<WorkOption>.cover(): Manga =
    (find { !it.manga.thumbnailUrl.isNullOrEmpty() } ?: first()).manga
