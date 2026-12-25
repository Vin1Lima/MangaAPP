package mangaapp.search

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.withTimeoutOrNull
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * Most extensions block the thread until the site answers and can't be interrupted. They run apart, so that giving up
 * on one doesn't wait for it, with room for some abandoned ones.
 */
internal class SourceCalls(scope: CoroutineScope, parallelism: Int) {

    private val calls = CoroutineScope(
        scope.coroutineContext + SupervisorJob(scope.coroutineContext.job) +
            Dispatchers.IO.limitedParallelism(parallelism),
    )

    /** Null when it fails or takes too long, since the code of extensions can go wrong in any way. */
    suspend fun <T : Any> attempt(timeout: Duration = 25.seconds, block: suspend () -> T): T? {
        val call = calls.async { block() }
        return try {
            withTimeoutOrNull(timeout) { call.await() }
        } catch (_: CancellationException) {
            // Only stop when this was cancelled, not when the source gave up by itself
            currentCoroutineContext().ensureActive()
            null
        } catch (e: Exception) {
            logcat(LogPriority.WARN, e)
            null
        } catch (e: LinkageError) {
            logcat(LogPriority.WARN, e)
            null
        } finally {
            call.cancel()
        }
    }
}
