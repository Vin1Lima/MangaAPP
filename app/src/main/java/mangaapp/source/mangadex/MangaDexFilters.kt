package mangaapp.source.mangadex

import eu.kanade.tachiyomi.source.model.Filter
import eu.kanade.tachiyomi.source.model.FilterList

internal class Option(name: String, val value: String, checked: Boolean = false) : Filter.CheckBox(name, checked)

internal abstract class OptionFilter(name: String, options: List<Option>) : Filter.Group<Option>(name, options) {
    val selected: List<String> get() = state.filter { it.state }.map { it.value }
}

internal class StatusFilter : OptionFilter(
    "Situação",
    listOf(
        Option("Em andamento", "ongoing"),
        Option("Completo", "completed"),
        Option("Em hiato", "hiatus"),
        Option("Cancelado", "cancelled"),
    ),
)

internal class DemographicFilter : OptionFilter(
    "Demografia",
    listOf(
        Option("Shounen", "shounen"),
        Option("Shoujo", "shoujo"),
        Option("Seinen", "seinen"),
        Option("Josei", "josei"),
    ),
)

internal class RatingFilter(portuguese: Boolean, includesAdult: Boolean = false) : OptionFilter(
    "Classificação",
    listOfNotNull(
        Option("Livre", "safe", checked = true),
        Option("Sugestivo", "suggestive", checked = true),
        Option(if (portuguese) "Erótico" else "Erotica", "erotica", checked = includesAdult),
        Option("+18", "pornographic", checked = true).takeIf { includesAdult },
    ),
)

internal class Tag(name: String, val id: String) : Filter.TriState(name)

internal class TagName(private val english: String, private val portuguese: String) {
    operator fun invoke(inPortuguese: Boolean) = if (inPortuguese) portuguese else english
}

internal abstract class TagFilter(name: String, tags: Map<String, TagName>, portuguese: Boolean) :
    Filter.Group<Tag>(name, tags.map { (id, tag) -> Tag(tag(portuguese), id) }.sortedBy { it.name })

internal class GenreFilter(portuguese: Boolean) : TagFilter("Gêneros", genres, portuguese)

internal class ThemeFilter(portuguese: Boolean) : TagFilter("Temas", themes, portuguese)

internal class FormatFilter(portuguese: Boolean) : TagFilter("Formato", formats, portuguese)

/** What never comes along with 18+ works. */
internal class MinorsFilter : TagFilter(
    "Menores",
    mapOf(
        "ddefd648-5140-4e5f-ba18-4eca4071d19b" to TagName("Shota", "Shota"),
        "2d1f5d56-a1e5-4d0d-a961-2193588b08ec" to TagName("Loli", "Loli"),
    ),
    portuguese = true,
) {
    init {
        state.forEach { it.state = TriState.STATE_EXCLUDE }
    }
}

internal class SortFilter : Filter.Sort(
    "Ordenar por",
    options.map { it.first }.toTypedArray(),
    default,
) {
    // The first option is relevance, where a direction makes no sense
    val isDefault: Boolean get() = state == null || state?.index == 0
    val key: String get() = options[state?.index ?: 0].second
    val direction: String get() = if (state?.ascending == true) "asc" else "desc"

    private companion object {
        val default = Selection(0, false)
        val options = listOf(
            "Relevância" to "followedCount",
            "Capítulo mais recente" to "latestUploadedChapter",
            "Avaliação" to "rating",
            "Título" to "title",
            "Ano" to "year",
            "Adicionado ao site" to "createdAt",
        )
    }
}

/** Tapping a genre looks for a filter with that exact name, so names follow the language used by [MangaDexParser]. */
internal fun mangaDexFilters(portuguese: Boolean) = FilterList(
    SortFilter(),
    StatusFilter(),
    DemographicFilter(),
    RatingFilter(portuguese),
    GenreFilter(portuguese),
    ThemeFilter(portuguese),
    FormatFilter(portuguese),
)

/** Every rating, for the search of a work that may be 18+. */
internal fun mangaDexAdultFilters(portuguese: Boolean) =
    FilterList(RatingFilter(portuguese, includesAdult = true), MinorsFilter())

private val genres = mapOf(
    "391b0423-d847-456f-aff0-8b0cfc03066b" to TagName("Action", "Ação"),
    "87cc87cd-a395-47af-b27a-93258283bbc6" to TagName("Adventure", "Aventura"),
    "5920b825-4181-4a17-beeb-9918b0ff7a30" to TagName("Boys' Love", "Boys' Love"),
    "4d32cc48-9f00-4cca-9b5a-a839f0764984" to TagName("Comedy", "Comédia"),
    "5ca48985-9a9d-4bd8-be29-80dc0303db72" to TagName("Crime", "Crime"),
    "b9af3a63-f058-46de-a9a0-e0c13906197a" to TagName("Drama", "Drama"),
    "cdc58593-87dd-415e-bbc0-2ec27bf404cc" to TagName("Fantasy", "Fantasia"),
    "a3c67850-4684-404e-9b7f-c69850ee5da6" to TagName("Girls' Love", "Girls' Love"),
    "33771934-028e-4cb3-8744-691e866a923e" to TagName("Historical", "Histórico"),
    "cdad7e68-1419-41dd-bdce-27753074a640" to TagName("Horror", "Terror"),
    "ace04997-f6bd-436e-b261-779182193d3d" to TagName("Isekai", "Isekai"),
    "81c836c9-914a-4eca-981a-560dad663e73" to TagName("Magical Girls", "Garotas mágicas"),
    "50880a9d-5440-4732-9afb-8f457127e836" to TagName("Mecha", "Mecha"),
    "c8cbe35b-1b2b-4a3f-9c37-db84c4514856" to TagName("Medical", "Medicina"),
    "ee968100-4191-4968-93d3-f82d72be7e46" to TagName("Mystery", "Mistério"),
    "b1e97889-25b4-4258-b28b-cd7f4d28ea9b" to TagName("Philosophical", "Filosófico"),
    "3b60b75c-a2d7-4860-ab56-05f391bb889c" to TagName("Psychological", "Psicológico"),
    "423e2eae-a7a2-4a8b-ac03-a8351462d71d" to TagName("Romance", "Romance"),
    "256c8bd9-4904-4360-bf4f-508a76d67183" to TagName("Sci-Fi", "Ficção científica"),
    "e5301a23-ebd9-49dd-a0cb-2add944c7fe9" to TagName("Slice of Life", "Cotidiano"),
    "69964a64-2f90-4d33-beeb-f3ed2875eb4c" to TagName("Sports", "Esportes"),
    "7064a261-a137-4d3a-8848-2d385de3a99c" to TagName("Superhero", "Super-herói"),
    "07251805-a27e-4d59-b488-f0bfbec15168" to TagName("Thriller", "Suspense"),
    "f8f62932-27da-4fe4-8ee1-6779a8c5edba" to TagName("Tragedy", "Tragédia"),
    "acc803a4-c95a-4c22-86fc-eb6b582d82a2" to TagName("Wuxia", "Wuxia"),
    "b29d6a3d-1569-4e7a-8caf-7557bc92cd5d" to TagName("Gore", "Gore"),
    "97893a4c-12af-4dac-b6be-0dffb353568e" to TagName("Sexual Violence", "Violência sexual"),
)

private val themes = mapOf(
    "e64f6742-c834-471d-8d72-dd51fc02b835" to TagName("Aliens", "Alienígenas"),
    "3de8c75d-8ee3-48ff-98ee-e20a65c86451" to TagName("Animals", "Animais"),
    "ea2bc92d-1c26-4930-9b7c-d5c0dc1b6869" to TagName("Cooking", "Culinária"),
    "da2d50ca-3018-4cc0-ac7a-6b7d472a29ea" to TagName("Delinquents", "Delinquentes"),
    "39730448-9a5f-48a2-85b0-a70db87b1233" to TagName("Demons", "Demônios"),
    "3bb26d85-09d5-4d2e-880c-c34b974339e9" to TagName("Ghosts", "Fantasmas"),
    "aafb99c1-7f60-43fa-b75f-fc9502ce29c7" to TagName("Harem", "Harém"),
    "85daba54-a71c-4554-8a28-9901a8b0afad" to TagName("Mafia", "Máfia"),
    "a1f53773-c69a-4ce5-8cab-fffcd90b1565" to TagName("Magic", "Magia"),
    "799c202e-7daa-44eb-9cf7-8a3c0441531e" to TagName("Martial Arts", "Artes marciais"),
    "ac72833b-c4e9-4878-b9db-6c8a4a99444a" to TagName("Military", "Militar"),
    "36fd93ea-e8b8-445e-b836-358f02b3d33d" to TagName("Monsters", "Monstros"),
    "f42fbf9e-188a-447b-9fdc-f19dc1e4d685" to TagName("Music", "Música"),
    "489dd859-9b61-4c37-af75-5b18e88daafc" to TagName("Ninja", "Ninja"),
    "92d6d951-ca5e-429c-ac78-451071cbf064" to TagName("Office Workers", "Trabalho"),
    "df33b754-73a3-4c54-80e6-1a74a8058539" to TagName("Police", "Polícia"),
    "9467335a-1b83-4497-9231-765337a00b96" to TagName("Post-Apocalyptic", "Pós-apocalíptico"),
    "0bc90acb-ccc1-44ca-a34a-b9f3a73259d0" to TagName("Reincarnation", "Reencarnação"),
    "81183756-1453-4c81-aa9e-f6e1b63be016" to TagName("Samurai", "Samurai"),
    "caaa44eb-cd40-4177-b930-79d3ef2afe87" to TagName("School Life", "Vida escolar"),
    "eabc5b4c-6aff-42f3-b657-3e90cbd00b75" to TagName("Supernatural", "Sobrenatural"),
    "5fff9cde-849c-4d78-aab0-0d52b2ee1d25" to TagName("Survival", "Sobrevivência"),
    "292e862b-2d17-4062-90a2-0356caa4ae27" to TagName("Time Travel", "Viagem no tempo"),
    "d7d1730f-6eb0-4ba6-9437-602cac38664c" to TagName("Vampires", "Vampiros"),
    "9438db5a-7e2a-4ac0-b39e-e0d95a34b8a8" to TagName("Video Games", "Videogames"),
    "d14322ac-4d6f-4e9b-afd9-629d5f4d8a41" to TagName("Villainess", "Vilã"),
    "8c86611e-fab7-4986-9dec-d1a2f44acdd5" to TagName("Virtual Reality", "Realidade virtual"),
    "631ef465-9aba-4afb-b0fc-ea10efe274a8" to TagName("Zombies", "Zumbis"),
    "2bd2e8d0-f146-434a-9b51-fc9ff2c5fe6a" to TagName("Genderswap", "Troca de gênero"),
    "31932a7e-5b8e-49a6-9f12-2afa39dc544c" to TagName("Traditional Games", "Jogos tradicionais"),
    "65761a2a-415e-47f3-bef2-a9dababba7a6" to TagName("Reverse Harem", "Harém reverso"),
    "9ab53f92-3eed-4e9b-903a-917c86035ee3" to TagName("Crossdressing", "Crossdressing"),
    "cb562697-929f-4d28-9d66-6d3995bf2592" to TagName("Mahjong", "Mahjong"),
    "dd1f77c5-dea9-4e2b-97ae-224af09caf99" to TagName("Monster Girls", "Garotas-monstro"),
    "fad12b5e-68ba-460e-b933-9ae8318f5b65" to TagName("Gyaru", "Gyaru"),
)

private val formats = mapOf(
    "b11fda93-8f1d-4bef-b2ed-8803d3733170" to TagName("4-Koma", "4-Koma"),
    "f4122d1c-3b44-44d0-9936-ff7502c39ad3" to TagName("Adaptation", "Adaptação"),
    "51d83883-4103-437c-b4b1-731cb73d786c" to TagName("Anthology", "Antologia"),
    "0a39b5a1-b235-4886-a747-1d05d216532d" to TagName("Award Winning", "Premiado"),
    "b13b2a48-c720-44a9-9c77-39c9979373fb" to TagName("Doujinshi", "Doujinshi"),
    "f5ba408b-0e7a-484d-8d49-4e9125ac96de" to TagName("Full Color", "Colorido"),
    "3e2b8dae-350e-4ab8-a8ce-016e844b9f0d" to TagName("Long Strip", "Webtoon (rolagem)"),
    "0234a31e-a729-4e28-9d6a-3f87c4966b9e" to TagName("Oneshot", "Oneshot"),
    "e197df38-d0e7-43b5-9b09-2842d0c326dd" to TagName("Web Comic", "Web comic"),
    "320831a8-4026-470b-94f6-8353740e6f04" to TagName("Official Colored", "Colorido oficial"),
    "7b2ce280-79ef-4c09-9b58-12b7c23a9b78" to TagName("Fan Colored", "Colorido por fãs"),
    "891cf039-b895-47f0-9229-bef4c96eccd4" to TagName("Self-Published", "Publicação independente"),
)

/** Names by MangaDex tag id. Tags that aren't here keep the English name sent by the API. */
internal val tagNames: Map<String, TagName> = genres + themes + formats
