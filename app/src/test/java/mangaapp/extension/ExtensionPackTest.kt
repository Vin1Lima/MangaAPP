package mangaapp.extension

import eu.kanade.tachiyomi.extension.model.Extension
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import mihon.domain.extension.model.ContentWarning
import mihon.domain.extension.model.ExtensionStore
import org.junit.jupiter.api.Test

class ExtensionPackTest {

    private val listed = ExtensionPack.packages.first()

    private fun extension(
        pkgName: String = listed,
        warning: ContentWarning = ContentWarning.SAFE,
        key: String = ExtensionPack.SIGNING_KEY,
    ) = Extension.Available(
        name = pkgName,
        pkgName = pkgName,
        versionName = "1.6.1",
        versionCode = 1,
        libVersion = 1.6,
        lang = "pt-BR",
        contentWarning = warning,
        sources = emptyList(),
        apkUrl = "",
        iconUrl = "",
        store = ExtensionStore("", "", "", key, ExtensionStore.Contact("", null), false, null),
    )

    private fun select(
        vararg available: Extension.Available,
        installed: Set<String> = emptySet(),
        includeMixed: Boolean = true,
    ) = ExtensionPack.select(available.toList(), installed, includeMixed).map { it.pkgName }

    @Test
    fun `picks only the extensions of the pack`() {
        select(extension(), extension("eu.kanade.tachiyomi.extension.pt.outra")) shouldContainExactly listOf(listed)
    }

    @Test
    fun `never picks an extension that became 18+`() {
        select(extension(warning = ContentWarning.NSFW)).shouldBeEmpty()
    }

    @Test
    fun `picks mixed extensions only when asked`() {
        val mixed = extension(warning = ContentWarning.MIXED)

        select(mixed) shouldContainExactly listOf(listed)
        select(mixed, includeMixed = false).shouldBeEmpty()
    }

    @Test
    fun `leaves out what is installed`() {
        select(extension(), installed = setOf(listed)).shouldBeEmpty()
    }

    @Test
    fun `ignores the same extension from another store`() {
        select(extension(key = "outra")).shouldBeEmpty()
    }

    @Test
    fun `leaves out the sources built into the app`() {
        listOf("mangadex", "mangaplus", "namicomi")
            .filter { "eu.kanade.tachiyomi.extension.all.$it" in ExtensionPack.packages }
            .shouldBeEmpty()
    }
}
