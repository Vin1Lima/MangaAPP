package mangaapp.source.mangadex

import okhttp3.Interceptor
import okhttp3.MediaType
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody
import okio.Buffer
import okio.BufferedSource
import okio.ForwardingSource
import okio.buffer
import java.io.IOException
import java.io.InterruptedIOException
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration.Companion.minutes

/**
 * Keeps the image server given to each chapter. MangaDex guarantees a server for 15 minutes only.
 *
 * @param fetch asks the API for a server. It blocks, so [get] can't run on the main thread.
 */
internal class AtHomeServers(
    private val clock: () -> Long = System::currentTimeMillis,
    private val fetch: (chapterId: String) -> String,
) {
    private class Entry(val baseUrl: String, val fetchedAt: Long)

    private val servers = ConcurrentHashMap<String, Entry>()

    fun put(chapterId: String, baseUrl: String) {
        servers[chapterId] = Entry(baseUrl, clock())
    }

    /** Drops [failedServer], unless another page of the chapter already got a new one. */
    fun invalidate(chapterId: String, failedServer: String) {
        servers.computeIfPresent(chapterId) { _, entry -> entry.takeIf { it.baseUrl != failedServer } }
    }

    /** `compute` makes the pages of a chapter that load together share one request. */
    fun get(chapterId: String): String = servers.compute(chapterId) { _, entry ->
        entry?.takeIf { clock() - it.fetchedAt < MAX_AGE } ?: Entry(fetch(chapterId), clock())
    }!!.baseUrl

    private companion object {
        val MAX_AGE = 10.minutes.inWholeMilliseconds
    }
}

/** Tag that marks a request as a chapter image, with the server used and the [path] of the image in it. */
internal class AtHomeImage(val chapterId: String, val path: String, val server: String) {
    val url: String get() = server + path

    fun on(newServer: String) = AtHomeImage(chapterId, path, newServer)
}

/**
 * Retries a failed chapter image once on a new server, and reports how the volunteer servers behave, as the MangaDex
 * docs ask clients to do.
 */
internal class AtHomeInterceptor(
    private val servers: AtHomeServers,
    private val report: (AtHomeReport) -> Unit,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val image = request.tag(AtHomeImage::class.java) ?: return chain.proceed(request)

        val failure = try {
            val response = load(chain, request, image)
            if (response.isSuccessful || response.code == RANGE_NOT_SATISFIABLE) return response
            response.close()
            null
        } catch (e: IOException) {
            if (chain.call().isCanceled()) throw e
            e
        }

        servers.invalidate(image.chapterId, image.server)
        val retry = try {
            image.on(servers.get(image.chapterId))
        } catch (e: IOException) {
            failure?.let(e::addSuppressed)
            throw e
        }
        val newRequest = request.newBuilder().url(retry.url).tag(AtHomeImage::class.java, retry).build()
        return load(chain, newRequest, retry)
    }

    private fun load(chain: Interceptor.Chain, request: Request, image: AtHomeImage): Response {
        val startedAt = System.nanoTime()
        fun send(success: Boolean, cached: Boolean, bytes: Long) {
            if (request.url.host.endsWith("mangadex.org") || chain.call().isCanceled()) return
            val duration = (System.nanoTime() - startedAt) / 1_000_000
            report(AtHomeReport(request.url.toString(), success, cached, bytes, duration))
        }

        val response = try {
            chain.proceed(request)
        } catch (e: IOException) {
            send(success = false, cached = false, bytes = 0)
            throw e
        }
        // A resumed download that was already complete, the server did nothing wrong
        if (response.code == RANGE_NOT_SATISFIABLE) return response
        val cached = response.header("X-Cache").orEmpty().startsWith("HIT")
        if (!response.isSuccessful) {
            send(success = false, cached = cached, bytes = response.body.contentLength().coerceAtLeast(0))
            return response
        }
        return response.newBuilder()
            .body(
                ReportingBody(response.body) { failure, bytes ->
                    // OkHttp also cancels the call on a timeout, but that one is the server's fault
                    val stoppedByUser = chain.call().isCanceled() && failure !is InterruptedIOException
                    if (failure != null && !stoppedByUser) servers.invalidate(image.chapterId, image.server)
                    send(failure == null, cached, bytes)
                },
            )
            .build()
    }

    private companion object {
        const val RANGE_NOT_SATISFIABLE = 416
    }
}

/** Calls [onEnd] once, when the image was fully read or failed midway. */
private class ReportingBody(
    private val body: ResponseBody,
    private val onEnd: (failure: IOException?, bytes: Long) -> Unit,
) : ResponseBody() {

    private val source = object : ForwardingSource(body.source()) {
        private var bytes = 0L
        private var ended = false

        override fun read(sink: Buffer, byteCount: Long): Long {
            val read = try {
                super.read(sink, byteCount)
            } catch (e: IOException) {
                end(e)
                throw e
            }
            if (read == -1L) end(null) else bytes += read
            return read
        }

        private fun end(failure: IOException?) {
            if (ended) return
            ended = true
            onEnd(failure, bytes)
        }
    }.buffer()

    override fun contentType(): MediaType? = body.contentType()

    override fun contentLength(): Long = body.contentLength()

    override fun source(): BufferedSource = source
}
