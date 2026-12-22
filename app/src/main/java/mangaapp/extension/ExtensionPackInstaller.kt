package mangaapp.extension

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.extension.ExtensionManager
import eu.kanade.tachiyomi.extension.model.InstallStep
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import logcat.LogPriority
import mihon.core.metro.AppCoroutineScope
import mihon.domain.extension.interactor.AddExtensionStore
import mihon.domain.extension.interactor.GetExtensionStores
import mihon.domain.extension.interactor.RemoveExtensionStore
import mihon.domain.extension.repository.ExtensionStoreRepository
import tachiyomi.core.common.util.system.logcat

/**
 * Installs the [ExtensionPack] inside the app, so Android doesn't ask to confirm each extension. Runs in the
 * app's scope, so leaving the screen doesn't stop it.
 */
@Inject
@SingleIn(AppScope::class)
class ExtensionPackInstaller(
    @AppCoroutineScope private val scope: CoroutineScope,
    private val extensionManager: ExtensionManager,
    private val repository: ExtensionStoreRepository,
    private val getExtensionStores: GetExtensionStores,
    private val addExtensionStore: AddExtensionStore,
    private val removeExtensionStore: RemoveExtensionStore,
) {

    val state: StateFlow<State>
        field = MutableStateFlow<State>(State.Idle)

    fun install(includeMixed: Boolean) {
        val previous = state.value
        if (previous.isRunning || !state.compareAndSet(previous, State.Preparing)) return

        scope.launch(Dispatchers.IO) {
            try {
                installAll(includeMixed)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                logcat(LogPriority.ERROR, e) { "Failed to install the extension pack" }
                state.value = State.Unavailable
            }
        }
    }

    /** Forgets the last result, so the next time starts from the beginning. */
    fun reset() {
        state.update { if (it.isRunning) it else State.Idle }
    }

    private suspend fun installAll(includeMixed: Boolean) {
        addStore()

        val available = repository.fetchExtensions()
        check(available.any { it.store.signingKey == ExtensionPack.SIGNING_KEY }) { "The store has no extensions" }
        val installed = extensionManager.getLoadedExtensions() + extensionManager.getNotLoadedExtensions()
        val pending = ExtensionPack.select(available, installed.mapTo(HashSet()) { it.pkgName }, includeMixed)

        state.value = State.Installing(done = 0, total = pending.size)
        val failed = MutableStateFlow(emptyList<String>())
        val downloads = Semaphore(PARALLEL_DOWNLOADS)
        coroutineScope {
            pending.forEach { extension ->
                launch {
                    downloads.withPermit {
                        val result = extensionManager.installExtension(extension, privately = true)
                            .first { it.isCompleted() }
                        if (result != InstallStep.Installed) failed.update { it + extension.name }
                        state.update { if (it is State.Installing) it.copy(done = it.done + 1) else it }
                    }
                }
            }
        }

        state.value = State.Finished(installed = pending.size - failed.value.size, failed = failed.value.sorted())
        extensionManager.findAvailableExtensions()
    }

    private suspend fun addStore() {
        if (getExtensionStores.get().any { it.signingKey == ExtensionPack.SIGNING_KEY }) return

        addExtensionStore(ExtensionPack.STORE_URL).getOrThrow()
        if (getExtensionStores.get().none { it.signingKey == ExtensionPack.SIGNING_KEY }) {
            removeExtensionStore(ExtensionPack.STORE_URL)
            error("The store is signed with another key")
        }
    }

    sealed interface State {
        val isRunning: Boolean get() = this is Preparing || this is Installing

        data object Idle : State
        data object Preparing : State
        data class Installing(val done: Int, val total: Int) : State
        data class Finished(val installed: Int, val failed: List<String>) : State

        /** The store couldn't be reached or can't be trusted. */
        data object Unavailable : State
    }

    private companion object {
        const val PARALLEL_DOWNLOADS = 4
    }
}
