package mangaapp.extension

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.extension.ExtensionManager
import eu.kanade.tachiyomi.extension.model.Extension
import eu.kanade.tachiyomi.extension.model.InstallStep
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import mihon.core.metro.AppCoroutineScope
import java.util.concurrent.ConcurrentHashMap

/** Installs and updates extensions in the app's scope, so leaving the screen doesn't stop them. */
@Inject
@SingleIn(AppScope::class)
class ExtensionInstalls(
    @AppCoroutineScope private val scope: CoroutineScope,
    private val extensionManager: ExtensionManager,
) {

    /** The ones under way, and the ones that failed, by package. */
    val steps: StateFlow<Map<String, InstallStep>>
        field = MutableStateFlow(emptyMap<String, InstallStep>())

    private val jobs = ConcurrentHashMap<String, Job>()

    fun install(extension: Extension.Available) =
        start(extension.pkgName) { extensionManager.installExtension(extension) }

    fun update(extension: Extension.Installed) =
        start(extension.pkgName) { extensionManager.updateExtension(extension) }

    fun cancel(extension: Extension) {
        extensionManager.cancelInstallUpdateExtension(extension)
        jobs.remove(extension.pkgName)?.cancel()
        steps.update { it - extension.pkgName }
    }

    private fun start(pkgName: String, install: () -> Flow<InstallStep>) {
        jobs.compute(pkgName) { _, previous ->
            scope.launch(Dispatchers.IO) {
                // The end of the previous one would clean up after this one
                previous?.cancelAndJoin()
                try {
                    install()
                        .transformWhile { step ->
                            emit(step)
                            !step.isCompleted()
                        }
                        .collect { step -> steps.update { it + (pkgName to step) } }
                } finally {
                    steps.update { if (it[pkgName] == InstallStep.Error) it else it - pkgName }
                }
            }
        }
    }
}
