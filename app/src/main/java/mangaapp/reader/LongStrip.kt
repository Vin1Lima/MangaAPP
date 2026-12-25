package mangaapp.reader

private val GENRES = Regex("""\b(?:manhwas?|manhuas?|webtoons?|long strip)\b""", RegexOption.IGNORE_CASE)

/** Sites that publish nothing or little else, named after it more often than not. */
private val SOURCES =
    Regex("""(?<!car)toons?\b|toomics|webcomics|manhwa|manhua|\bmanta\b|\btapas\b|lezhin""", RegexOption.IGNORE_CASE)

/** Whether the work is read by scrolling, without pages. Its genres seldom tell, but the source may. */
fun isLongStrip(genres: List<String>?, sourceName: String? = null): Boolean =
    genres.orEmpty().any { it.contains(GENRES) } || sourceName.orEmpty().contains(SOURCES)
