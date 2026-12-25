package mangaapp.search

import androidx.compose.runtime.Immutable
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.model.FilterList
import tachiyomi.domain.manga.model.Manga
import java.text.Normalizer

/** Gives the names a work is known by, so that sources using different ones can be recognized as the same work. */
interface TitleCatalogue {
    /** The most popular works come first: a name shared by several works belongs to the first one. */
    suspend fun findWorks(query: String, includesAdult: Boolean = false): List<KnownWork>
}

/** A source that keeps the 18+ works out of its searches until it is asked for them. */
interface AdultSearch {
    fun getAdultFilterList(): FilterList
}

fun Source.getFilterList(includesAdult: Boolean): FilterList =
    if (includesAdult && this is AdultSearch) getAdultFilterList() else getFilterList()

/**
 * @param title the name to show.
 * @param names every known name, starting with the main one.
 * @param searchNames the names sources are the most likely to use.
 */
@Immutable
data class KnownWork(val id: String, val title: String, val names: List<String>, val searchNames: List<String>)

/**
 * A manga found by the search, with every source that has it.
 *
 * @param sharesTitle whether another work has the same title, in which case sources may be about any of them.
 */
@Immutable
data class Work(
    val key: String,
    val title: String,
    val otherName: String?,
    val searchNames: List<String>,
    val names: Set<String>,
    val options: List<WorkOption>,
    val sharesTitle: Boolean,
) {
    val sourceCount: Int = options.distinctBy { it.source.id }.size
}

@Immutable
data class WorkOption(val source: Source, val manga: Manga)

/** Turns the results of each source into a list of works. Not safe to use from several threads at once. */
class WorkGrouper {

    // Every answer from a source groups everything again
    private val normalizedTitles = HashMap<String, String>()

    fun group(query: String, results: Map<Source, List<Manga>>, known: List<KnownWork>): List<Work> {
        val knownByName = HashMap<String, KnownWork>()
        known.forEach { work -> work.names.forEach { knownByName.putIfAbsent(normalize(it), work) } }
        val sharedTitles = known.mapNotNull { it.names.firstOrNull()?.let(::normalize) }
            .groupingBy { it }.eachCount().filterValues { it > 1 }.keys

        val groups = LinkedHashMap<Any, MutableList<WorkOption>>()
        results.forEach { (source, mangas) ->
            mangas.forEach { manga ->
                val name = normalize(manga.title)
                groups.getOrPut(knownByName[name] ?: name) { mutableListOf() }.add(WorkOption(source, manga))
            }
        }

        val normalizedQuery = normalize(query)
        return groups
            .map { (key, options) -> work(normalizedQuery, key as? KnownWork, options, sharedTitles) }
            .map { it to relevance(normalizedQuery, it.names) }
            .sortedWith(
                compareBy<Pair<Work, Relevance>> { (_, relevance) -> relevance.level }
                    .thenByDescending { (work, _) -> work.sourceCount }
                    .thenBy { (_, relevance) -> relevance.extraLetters },
            )
            .map { (work, _) -> work }
    }

    fun normalize(title: String): String = normalizedTitles.getOrPut(title) { normalizeTitle(title) }

    private fun work(
        query: String,
        known: KnownWork?,
        options: List<WorkOption>,
        sharedTitles: Set<String>,
    ): Work {
        val found = options.map { it.manga.title }
        val allNames = known?.names.orEmpty() + found
        val title = when {
            known == null -> found.groupingBy { it }.eachCount().maxBy { it.value }.key
            else -> known.names.find { normalize(it) == query } ?: known.title
        }
        return Work(
            // A name is only ever in one work, unlike the names of the catalogue
            key = found.minOf(::normalize),
            title = title,
            otherName = known?.let { listOf(it.title) + it.searchNames }
                ?.find { normalize(it) != normalize(title) },
            searchNames = known?.searchNames.orEmpty().filter { normalize(it) != query },
            names = allNames.mapTo(LinkedHashSet(), ::normalize),
            options = options.distinctBy { it.manga.id },
            sharesTitle = found.any { normalize(it) in sharedTitles },
        )
    }

    /** Lower is better in both. */
    private class Relevance(val level: Int, val extraLetters: Int)

    /** Sources often answer with titles that have little to do with the search. */
    private fun relevance(query: String, names: Set<String>): Relevance {
        val prefix = "$query "
        val words = query.split(' ')
        fun closest(level: Int, matches: (String) -> Boolean) =
            names.filter(matches).minOfOrNull { it.length }?.let { Relevance(level, it - query.length) }

        return closest(0) { it == query }
            ?: closest(1) { it.startsWith(prefix) }
            ?: closest(2) { it.split(' ').containsAll(words) }
            ?: Relevance(3, 0)
    }
}

/**
 * The title without what changes from one source to another: case, accents, punctuation and tags like "(PT-BR)".
 * Anything that may tell two works apart, like "(Novel)" or "Colored", stays.
 */
internal fun normalizeTitle(title: String): String {
    val plain = Normalizer.normalize(title, Normalizer.Form.NFKD).replace(ACCENTS, "").lowercase()
    val words = plain.replace(TAGS, " ").replace(APOSTROPHES, "").replace(SEPARATORS, " ").trim()
    // Titles made only of symbols
    return words.ifEmpty { plain.trim() }
}

private val ACCENTS = Regex("""\p{Mn}+""")
private val APOSTROPHES = Regex("""['’‘`´]""")
private val SEPARATORS = Regex("""[^\p{L}\p{N}]+""")
private val TAGS = Regex(
    """[(\[]\s*(?:pt[- ]?br|br|portugues(?: do brasil)?|manga|manhwa|manhua|webtoon|hq)\s*[)\]]""",
)
