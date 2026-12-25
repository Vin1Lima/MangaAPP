package mangaapp.discover

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.components.relativeDateText
import eu.kanade.tachiyomi.util.system.LocaleHelper
import mangaapp.search.SourceCheck
import mangaapp.search.WorkChapter
import mangaapp.search.WorkSearch
import mangaapp.search.languageRank
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.ArrowDownward
import mihon.icons.materialsymbols.rounded.ArrowUpward
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.DISABLED_ALPHA
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.pluralStringResource
import tachiyomi.presentation.core.i18n.stringResource
import java.util.Locale

/** The chapters of all the sources, and how the search for them is going. */
internal fun LazyListScope.catalogueChapters(
    chapters: CatalogueEntryViewModel.Chapters,
    opened: WorkSearch.OpenedWork?,
    isSearching: Boolean,
    failedSources: Int,
    openingChapter: String?,
    isOldestFirst: Boolean,
    onReverse: () -> Unit,
    onClickChapter: (WorkChapter) -> Unit,
    onClickSources: () -> Unit,
    onClickSearch: () -> Unit,
    onRetry: () -> Unit,
) {
    val isChecking = opened != null && opened.checked < opened.options.size
    // The other names are asked right after the search ends
    val isAskingOtherNames = opened != null &&
        (opened.otherNames.isSearching || (opened.sourcesLeft > 0 && opened.otherNames.asked.isEmpty()))
    val isLoading = isChecking || isSearching || isAskingOtherNames
    if (chapters.list.isEmpty()) {
        item(key = "no-chapters") {
            NoChapters(
                opened = opened,
                isLoading = isLoading,
                failedSources = failedSources,
                onClickSources = onClickSources,
                onClickSearch = onClickSearch,
                onRetry = onRetry,
            )
        }
        return
    }

    item(key = "chapters") {
        Column(modifier = Modifier.padding(horizontal = MaterialTheme.padding.medium)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = pluralStringResource(
                        MR.plurals.manga_num_chapters,
                        chapters.list.size,
                        chapters.list.size.toString(),
                    ),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                )
                TextButton(onClick = onClickSources) { Text(stringResource(MR.strings.catalogue_choose_source)) }
                IconButton(onClick = onReverse) {
                    Icon(
                        imageVector = with(MaterialSymbols.Rounded) {
                            if (isOldestFirst) ArrowUpward else ArrowDownward
                        },
                        contentDescription = stringResource(MR.strings.catalogue_reverse_order),
                    )
                }
            }
            SecondaryText(
                when {
                    opened != null && isChecking ->
                        stringResource(MR.strings.read_options_checking, opened.checked, opened.options.size)
                    isLoading -> stringResource(MR.strings.read_options_finding)
                    else -> stringResource(MR.strings.catalogue_automatic_source)
                },
            )
            if (opened?.work?.sharesTitle == true) {
                SecondaryText(stringResource(MR.strings.read_options_shared_title))
            }
        }
    }
    items(
        items = if (isOldestFirst) chapters.list.asReversed() else chapters.list,
        key = { "chapter-${it.key}" },
        contentType = { "chapter" },
    ) { chapter ->
        ChapterItem(
            chapter = chapter,
            isRead = chapters.progress.isRead(chapter),
            isOpening = openingChapter == chapter.key,
            onClick = { onClickChapter(chapter) },
        )
    }
}

@Composable
private fun ChapterItem(chapter: WorkChapter, isRead: Boolean, isOpening: Boolean, onClick: () -> Unit) {
    val context = LocalContext.current
    val (option, version) = chapter.best
    val readText = stringResource(MR.strings.catalogue_chapter_read)
    Row(
        modifier = Modifier
            .clickable(onClick = onClick)
            .fillMaxWidth()
            .semantics(mergeDescendants = true) { if (isRead) stateDescription = readText }
            .padding(horizontal = MaterialTheme.padding.medium, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .alpha(if (isRead) DISABLED_ALPHA else 1f),
            verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.extraSmall),
        ) {
            Text(
                text = version.name,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val language = remember(option.source.lang) {
                option.source.lang
                    .takeIf { languageRank(it, Locale.getDefault().language) > 0 && it.isNotEmpty() && it != "other" }
                    ?.let { LocaleHelper.getSourceDisplayName(it, context) }
            }
            SecondaryText(
                listOfNotNull(
                    version.dateUpload?.let { relativeDateText(it) },
                    option.source.name,
                    language,
                ).joinToString(" · "),
            )
        }
        if (isOpening) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
    }
}

@Composable
private fun NoChapters(
    opened: WorkSearch.OpenedWork?,
    isLoading: Boolean,
    failedSources: Int,
    onClickSources: () -> Unit,
    onClickSearch: () -> Unit,
    onRetry: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(MaterialTheme.padding.medium),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
    ) {
        if (isLoading) {
            CircularProgressIndicator()
            SecondaryText(
                stringResource(
                    if (opened == null) MR.strings.read_options_finding else MR.strings.read_options_loading,
                ),
            )
            // A single source can take long
            if (opened != null) {
                TextButton(onClick = onClickSources) { Text(stringResource(MR.strings.catalogue_choose_source)) }
            }
            return@Column
        }
        val failed = opened?.options?.count { it.check is SourceCheck.Failed } ?: failedSources
        SecondaryText(
            when {
                failed > 0 -> pluralStringResource(MR.plurals.sources_not_responding, failed, failed)
                opened != null -> stringResource(MR.strings.no_chapters_error)
                else -> stringResource(MR.strings.catalogue_not_found)
            },
        )
        TextButton(onClick = onRetry) { Text(stringResource(MR.strings.action_retry)) }
        if (opened != null) {
            TextButton(onClick = onClickSources) { Text(stringResource(MR.strings.catalogue_choose_source)) }
        } else {
            TextButton(onClick = onClickSearch) { Text(stringResource(MR.strings.catalogue_search_by_name)) }
        }
    }
}
