package mangaapp.extension

import eu.kanade.tachiyomi.extension.ExtensionManager
import eu.kanade.tachiyomi.extension.model.Extension
import eu.kanade.tachiyomi.extension.model.InstallStep
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test

class ExtensionInstallsTest {

    private val scope = CoroutineScope(Dispatchers.Default)
    private val step = MutableStateFlow<InstallStep>(InstallStep.Pending)
    private val extension = mockk<Extension.Available> { every { pkgName } returns "a" }
    private val manager = mockk<ExtensionManager>(relaxed = true) {
        every { installExtension(extension, any()) } returns step
    }
    private val installs = ExtensionInstalls(scope, manager)

    @AfterEach
    fun tearDown() = scope.cancel()

    private suspend fun await(expected: InstallStep?) =
        withTimeout(10_000) { installs.steps.first { it["a"] == expected } }

    @Test
    fun `follows an install until it is done`() = runBlocking<Unit> {
        installs.install(extension)
        await(InstallStep.Pending)
        step.value = InstallStep.Downloading
        await(InstallStep.Downloading)
        step.value = InstallStep.Installed
        await(null)
    }

    @Test
    fun `a failure stays visible until the next try`() = runBlocking<Unit> {
        installs.install(extension)
        await(InstallStep.Pending)
        step.value = InstallStep.Error
        await(InstallStep.Error)
        withTimeout(10_000) { step.subscriptionCount.first { it == 0 } }
        installs.steps.value["a"] shouldBe InstallStep.Error

        step.value = InstallStep.Pending
        installs.install(extension)
        await(InstallStep.Pending)
    }

    @Test
    fun `stops following a cancelled install`() = runBlocking<Unit> {
        installs.install(extension)
        await(InstallStep.Pending)
        installs.cancel(extension)
        await(null)
        withTimeout(10_000) { step.subscriptionCount.first { it == 0 } }
        verify { manager.cancelInstallUpdateExtension(extension) }
    }
}
