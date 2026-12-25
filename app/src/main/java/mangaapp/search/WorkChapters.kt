package mangaapp.search

import androidx.compose.runtime.Immutable
import tachiyomi.domain.chapter.model.Chapter
import kotlin.math.floor

/** @param number null when it is unknown, or when the numbers of the source can't be trusted. */
@Immutable
data class FoundChapter(val number: Double?, val chapter: Chapter)

/** A chapter in one of the sources. */
@Immutable
data class ChapterVersion(val option: WorkOption, val chapter: Chapter) {
    val id = ChapterId(option.manga.id, chapter.url)
}

data class ChapterId(val mangaId: Long, val url: String)

/**
 * A chapter of a work, no matter where it comes from.
 *
 * @param versions where it can be read, the best first. Never empty.
 */
@Immutable
data class WorkChapter(val number: Double?, val versions: List<ChapterVersion>) {
    val best: ChapterVersion = versions.first()
    val key: String = number?.toString() ?: best.chapter.url
}

/** What was already read, in any source. */
@Immutable
data class ReadProgress(
    val numbers: Set<Double> = emptySet(),
    val read: Set<ChapterId> = emptySet(),
    val started: Set<ChapterId> = emptySet(),
) {
    fun isRead(chapter: WorkChapter) = chapter.number in numbers || chapter.versions.any { it.id in read }

    fun isStarted(chapter: WorkChapter) = !isRead(chapter) && chapter.versions.any { it.id in started }
}

/**
 * Puts together the chapters of all the sources, the newest first.
 *
 * Each source splits and numbers the extras its own way, so each chapter follows the best source that has all of it, and
 * the others only offer the same number. The ones without a number come last, and only from a single source, since there
 * is no way to tell which are the same.
 *
 * @param options from the best to the worst.
 * @param languageRank how far the language is from the reader's: a chapter in it comes before a better source.
 */
fun mergeChapters(options: List<RatedOption>, languageRank: (WorkOption) -> Int): List<WorkChapter> {
    val sources = options
        .mapNotNull { rated ->
            val chapters = (rated.check as? SourceCheck.Done)?.chapters.orEmpty()
            if (rated.score == null || chapters.isEmpty()) null else SourceChapters(rated.option, chapters)
        }
        .sortedBy { languageRank(it.option) }
    // Numbers above it, like the year of a special, aren't the ones of chapters
    val newest = options.mapNotNull { (it.check as? SourceCheck.Done)?.newestChapter }.maxOrNull()
        ?: return sources.firstOrNull()?.run { chapters.map { WorkChapter(null, listOf(version(it))) } }.orEmpty()

    val numbered = sources
        .map { source -> source to source.chapters.filter { it.number != null && it.number <= newest } }
        .filter { (_, chapters) -> chapters.isNotEmpty() }
    val versions = LinkedHashMap<Double, MutableList<ChapterVersion>>()
    val byWhole = HashMap<Double, MutableList<NumbersOfSource>>()
    numbered.forEach { (source, chapters) ->
        chapters.forEach { versions.getOrPut(it.number!!, ::mutableListOf).add(source.version(it)) }
        chapters.mapTo(LinkedHashSet()) { it.number!! }.groupBy(::floor).forEach { (whole, numbers) ->
            byWhole.getOrPut(whole, ::mutableListOf)
                .add(NumbersOfSource(whole, numbers, languageRank(source.option)))
        }
    }

    val chapters = byWhole.values
        .flatMap { sourcesOfNumber ->
            val main = sourcesOfNumber.minWith(
                compareBy({ !it.isComplete }, { it.languageRank }, { !it.hasWhole }),
            )
            val extras = if (main.hasWhole) sourcesOfNumber.flatMap { it.extras } else emptyList()
            (main.numbers + extras).distinct()
        }
        .sortedDescending()
        .map { WorkChapter(it, versions.getValue(it)) }
    val others = numbered.firstOrNull()?.let { (source, chapters) ->
        (source.chapters - chapters.toSet()).map { WorkChapter(null, listOf(source.version(it))) }
    }
    return chapters + others.orEmpty()
}

private class SourceChapters(val option: WorkOption, val chapters: List<FoundChapter>) {
    fun version(chapter: FoundChapter) = ChapterVersion(option, chapter.chapter)
}

/** Everything a source has from a number until the next one, like 10, 10.1 or 10.5. */
private class NumbersOfSource(whole: Double, val numbers: List<Double>, val languageRank: Int) {
    val hasWhole = whole in numbers

    /** Split in parts, or else it's only an extra. */
    val isComplete = hasWhole || numbers.size > 1 || numbers.single() - whole < 0.15
    val extras = numbers.filter { it - whole == 0.5 }
}

/**
 * The one left halfway, or the one after the last that was read. When that was the newest one, the first of the ones
 * that were skipped. Null when there is nothing left.
 */
fun nextToRead(chapters: List<WorkChapter>, progress: ReadProgress): WorkChapter? {
    val inOrder = chapters.filter { it.number != null }.ifEmpty { chapters }.asReversed()
    val last = inOrder.indexOfLast { progress.isRead(it) || progress.isStarted(it) }
    return when {
        last == -1 -> inOrder.firstOrNull()
        progress.isStarted(inOrder[last]) -> inOrder[last]
        else -> inOrder.getOrNull(last + 1) ?: inOrder.find { !progress.isRead(it) }
    }
}
