package mangaapp.search

import androidx.compose.runtime.Immutable
import tachiyomi.domain.chapter.model.Chapter
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** What is known about reading a work in a source. */
@Immutable
sealed interface SourceCheck {
    data object Loading : SourceCheck
    data object Failed : SourceCheck

    /**
     * @param chapterCount chapters with different whole numbers, so split or repeated chapters don't count twice.
     * @param newestChapter null when the chapters aren't numbered.
     * @param isNewestConfirmed whether the source also has the chapters right before the newest one.
     * @param chapters in the order of the source.
     */
    data class Done(
        val chapterCount: Int,
        val newestChapter: Double?,
        val responseTime: Duration,
        val isNewestConfirmed: Boolean = false,
        val chapters: List<FoundChapter> = emptyList(),
    ) : SourceCheck
}

/** What weighed for or against a source, in the order it is shown. */
@Immutable
sealed interface RatingReason {
    data object Official : RatingReason
    data object OnDevice : RatingReason
    data class Language(val lang: String) : RatingReason
    data class Chapters(val count: Int, val newest: Double?) : RatingReason
    data class Behind(val chapters: Int) : RatingReason
    data object OpensOnSite : RatingReason
    data object Slow : RatingReason
}

/** @param score from 0 to 100, or null while there is nothing to rate. */
@Immutable
data class RatedOption(
    val option: WorkOption,
    val check: SourceCheck,
    val score: Int?,
    val reasons: List<RatingReason>,
)

@Immutable
data class SourceTraits(val lang: String, val isOfficial: Boolean = false, val isLocal: Boolean = false)

/**
 * Rates the sources of a work against each other, the best first. Having all the chapters and being up to date weigh
 * the most, then the language, being an official release and how fast the source answers.
 *
 * @param language language of the reader, such as `pt`.
 */
fun rateOptions(
    options: List<Pair<WorkOption, SourceCheck>>,
    language: String,
    traits: (WorkOption) -> SourceTraits,
): List<RatedOption> {
    val answers = options.map { it.second }.filterIsInstance<SourceCheck.Done>()
    val mostChapters = answers.maxOfOrNull { it.chapterCount } ?: 0
    val numbered = answers.filter { it.newestChapter != null }
    val newestChapter = numbered.filter { isPlausible(it, mostChapters, numbered) }
        .ifEmpty { numbered }
        .mapNotNull { it.newestChapter }
        .maxOrNull()

    return options
        .map { (option, check) ->
            if (check is SourceCheck.Done && check.chapterCount > 0) {
                // A number that stands out is a mistake, and then nothing is known about how recent the source is
                val isWrong =
                    newestChapter != null && check.newestChapter != null && check.newestChapter > newestChapter
                val known = if (isWrong) check.copy(newestChapter = null) else check
                rate(option, known, traits(option), language, mostChapters, newestChapter)
            } else {
                RatedOption(option, check, score = null, reasons = emptyList())
            }
        }
        .sortedWith(
            compareBy<RatedOption> {
                when {
                    it.score != null -> 0
                    it.check is SourceCheck.Loading -> 1
                    it.check is SourceCheck.Done -> 2
                    else -> 3
                }
            }.thenByDescending { it.score },
        )
}

/**
 * A single chapter like "Especial 2023" can't be the newest one of a work with 100 chapters. Big numbers are fine when
 * there are as many chapters, when the source has the ones before it, since official sites only keep the first and the
 * last ones, or when another source is about there.
 */
private fun isPlausible(check: SourceCheck.Done, mostChapters: Int, all: List<SourceCheck.Done>): Boolean {
    val newest = check.newestChapter ?: return false
    return check.isNewestConfirmed ||
        newest <= mostChapters * 2 ||
        all.any { it !== check && it.newestChapter != null && it.newestChapter in newest * 0.9..newest / 0.9 }
}

private fun rate(
    option: WorkOption,
    check: SourceCheck.Done,
    traits: SourceTraits,
    language: String,
    mostChapters: Int,
    newestChapter: Double?,
): RatedOption {
    val behind = when {
        newestChapter == null || check.newestChapter == null -> null
        else -> floor(newestChapter - check.newestChapter).toInt()
    }
    val chapterPoints = CHAPTER_POINTS * check.chapterCount / mostChapters
    val freshnessPoints = when {
        newestChapter == null -> FRESHNESS_POINTS
        // Without numbers there is no telling, so neither good nor bad
        behind == null -> FRESHNESS_POINTS / 2
        else -> (FRESHNESS_POINTS - behind).coerceAtLeast(0.0)
    }
    val languagePoints = when (if (traits.isLocal) 0 else languageRank(traits.lang, language)) {
        0 -> 20
        1 -> 15
        2 -> 10
        else -> 0
    }
    val speedPoints = when {
        check.responseTime <= FAST -> 10
        check.responseTime <= SLOW -> 5
        else -> 0
    }
    val officialPoints = if (traits.isOfficial) 10 else 0

    return RatedOption(
        option = option,
        check = check,
        score = (chapterPoints + freshnessPoints + languagePoints + speedPoints + officialPoints).roundToInt(),
        reasons = buildList {
            if (traits.isOfficial) add(RatingReason.Official)
            add(if (traits.isLocal) RatingReason.OnDevice else RatingReason.Language(traits.lang))
            add(RatingReason.Chapters(check.chapterCount, check.newestChapter))
            if (behind != null && behind > 0) add(RatingReason.Behind(behind))
            if (traits.isOfficial) add(RatingReason.OpensOnSite)
            if (check.responseTime > SLOW) add(RatingReason.Slow)
        },
    )
}

/** The lower, the better to read for someone who speaks [language]. */
internal fun languageRank(lang: String, language: String): Int = when {
    lang.substringBefore('-') == language -> 0
    lang.substringBefore('-') == "pt" -> 1
    lang == "all" -> 2
    else -> 3
}

private const val CHAPTER_POINTS = 40.0
private const val FRESHNESS_POINTS = 20.0
private val FAST = 4.seconds
private val SLOW = 10.seconds

/** @param numbers number of every chapter, negative when unknown. */
fun chaptersFound(numbers: List<Double>, responseTime: Duration): SourceCheck.Done {
    val known = numbers.filter { it >= 0 }
    val distinct = known.distinctBy(::floor).size
    // With few numbers, or nearly always the same ones, they are something else in the names, like a season
    val areNumbered = known.size * 2 >= numbers.size && distinct * MAX_REPEATS >= known.size
    val newest = if (areNumbered) known.maxOrNull() else null
    return SourceCheck.Done(
        chapterCount = if (areNumbered) distinct else numbers.size,
        newestChapter = newest,
        responseTime = responseTime,
        // Two are not enough: there can be a "Especial 2022" and a "Especial 2023"
        isNewestConfirmed = newest != null &&
            known.filter { it >= newest - RECENT_CHAPTERS }.distinctBy(::floor).size >= 3,
    )
}

/**
 * Whether many chapters share their numbers with others of the same group, like the ones of a season that starts again
 * from 1. Then the numbers don't tell which chapter it is.
 */
internal fun hasNumbersStartingOver(chapters: List<Chapter>, numbers: List<Double>): Boolean {
    val known = chapters.zip(numbers).filter { (_, number) -> number >= 0 }
    val repeated = known.groupBy { (chapter, number) -> chapter.scanlator to number }
        .count { (_, same) -> same.distinctBy { (chapter, _) -> chapter.name }.size > 1 }
    return repeated >= 3 && repeated * 5 >= known.distinctBy { (_, number) -> number }.size
}

/** How many times each chapter may be listed: by several groups or split in parts. */
private const val MAX_REPEATS = 5

private const val RECENT_CHAPTERS = 5
