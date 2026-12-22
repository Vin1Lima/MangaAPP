package mangaapp.extension

import eu.kanade.tachiyomi.extension.model.Extension
import mihon.domain.extension.model.ContentWarning

/**
 * The Portuguese extensions the app installs in one go. Picked from the Project Nox catalog on 2026-12-22,
 * leaving out the 18+ ones, those whose site is gone and the sources already built into the app.
 */
object ExtensionPack {

    const val STORE_URL = "https://raw.githubusercontent.com/Awerkori/extensoes/repo/index.pb"
    const val SIGNING_KEY = "144f44e865cbfae6bde110489ef7ec142f0b1681f627a093a218650e21db5dad"

    /**
     * What is left to install. The content warning is checked again because the store can change it later.
     */
    fun select(
        available: List<Extension.Available>,
        installed: Set<String>,
        includeMixed: Boolean,
    ): List<Extension.Available> {
        return available
            .filter { it.store.signingKey == SIGNING_KEY && it.pkgName in packages && it.pkgName !in installed }
            .filter {
                when (it.contentWarning) {
                    ContentWarning.SAFE -> true
                    ContentWarning.MIXED -> includeMixed
                    ContentWarning.NSFW -> false
                }
            }
            .distinctBy { it.pkgName }
    }

    val packages: Set<String> = listOf(
        "all.comicomoe",
        "all.comikey",
        "all.d9comics",
        "all.dragonballmultiverse",
        "all.globalcomix",
        "all.honeytoon",
        "all.kagane",
        "all.leagueoflegends",
        "all.lunaranime",
        "all.mangaball",
        "all.mangaclub",
        "all.mangafire",
        "all.mangaleap",
        "all.mangamillion",
        "all.mangamulti",
        "all.mangataro",
        "all.mangatoon",
        "all.manhuarm",
        "all.miauscan",
        "all.niadd",
        "all.novelcool",
        "all.onisaga",
        "all.qtoonunoriginal",
        "all.swarm",
        "all.xcomic",
        "en.mangadotnet",
        "en.tapastic",
        "pt.akaitomangas",
        "pt.amuy",
        "pt.animexnovel",
        "pt.animy",
        "pt.anycomic",
        "pt.apecomics",
        "pt.apenasumafa",
        "pt.argoscomics",
        "pt.argosscan",
        "pt.arthurscan",
        "pt.ascenderscan",
        "pt.astratoons",
        "pt.auratoons",
        "pt.azuretoons",
        "pt.baozinho",
        "pt.bladetoons",
        "pt.blitztoons",
        "pt.borutoexplorer",
        "pt.brscans",
        "pt.cafecomyaoi",
        "pt.cerisescans",
        "pt.corujatoon",
        "pt.dropescan",
        "pt.duoscans",
        "pt.egotoons",
        "pt.flowermanga",
        "pt.funktoon",
        "pt.galaxscanlator",
        "pt.geasscomics",
        "pt.gibiverso",
        "pt.gomangas",
        "pt.hanmokkuscan",
        "pt.hipertoon",
        "pt.hotcabaretscan",
        "pt.hqnow",
        "pt.huntersscans",
        "pt.imperiodabritannia",
        "pt.jondomingues",
        "pt.kamisamaexplorer",
        "pt.karikari",
        "pt.kivaratoons",
        "pt.kuromangas",
        "pt.leitordemangas",
        "pt.leitorreverse",
        "pt.leituramanga",
        "pt.ler999",
        "pt.lermangaonline",
        "pt.littletyrant",
        "pt.lycantoons",
        "pt.maidscan",
        "pt.mangadash",
        "pt.mangaflix",
        "pt.mangalivre",
        "pt.mangalivreblog",
        "pt.mangalivrelat",
        "pt.mangalivreto",
        "pt.manganyx",
        "pt.mangaonline",
        "pt.mangaonlinetv",
        "pt.mangasbrasuka",
        "pt.mangastop",
        "pt.mangaverde",
        "pt.mangeek",
        "pt.mangotoons",
        "pt.manhq",
        "pt.mediocretoons",
        "pt.minitwoscan",
        "pt.montetai",
        "pt.mugiwarasoficial",
        "pt.nebulosascan",
        "pt.neotoons",
        "pt.nexusmangas",
        "pt.ninjascan",
        "pt.nocturnesummer",
        "pt.onereader",
        "pt.pandasuki",
        "pt.pinkrosa",
        "pt.pizzariascan",
        "pt.plumacomics",
        "pt.pointzerotoons",
        "pt.randomscan",
        "pt.reinomanga",
        "pt.rfdragonscan",
        "pt.risentoons",
        "pt.roxinha",
        "pt.saikaiscan",
        "pt.shadowmanga",
        "pt.shiraiscans",
        "pt.spectralscan",
        "pt.sssscanlator",
        "pt.sukimangas",
        "pt.taimumangas",
        "pt.taiyo",
        "pt.taosect",
        "pt.timelinecomics",
        "pt.tomato",
        "pt.toonbr",
        "pt.traducoesdolipe",
        "pt.tsundokutraducoes",
        "pt.vegitoons",
        "pt.verdinha",
        "pt.yaoifanclub",
        "pt.yuriverso",
        "pt.zinnes",
    ).mapTo(LinkedHashSet()) { "eu.kanade.tachiyomi.extension.$it" }
}
