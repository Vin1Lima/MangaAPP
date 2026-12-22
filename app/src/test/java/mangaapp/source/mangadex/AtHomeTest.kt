package mangaapp.source.mangadex

import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.asResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import okio.ForwardingSource
import okio.buffer
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.io.IOException
import kotlin.time.Duration.Companion.minutes

class AtHomeTest {

    private var now = 0L
    private var fetches = 0
    private val servers = AtHomeServers(clock = { now }) { "https://no${++fetches}.mangadex.network" }

    private val path = "/data/hash/1.png"

    @Test
    fun `reuses the server while it is fresh and renews it before it expires`() {
        servers.put("cap", "https://inicial.test")
        now = 9.minutes.inWholeMilliseconds
        servers.get("cap") shouldBe "https://inicial.test"

        now = 11.minutes.inWholeMilliseconds
        servers.get("cap") shouldBe "https://no1.mangadex.network"
        servers.get("cap") shouldBe "https://no1.mangadex.network"
        fetches shouldBe 1
    }

    @Test
    fun `a late failure keeps the server another page already renewed`() {
        servers.put("cap", "https://velho.test")
        servers.invalidate("cap", "https://velho.test")
        servers.get("cap") shouldBe "https://no1.mangadex.network"

        servers.invalidate("cap", "https://velho.test")

        servers.get("cap") shouldBe "https://no1.mangadex.network"
        fetches shouldBe 1
    }

    @Test
    fun `an image cut halfway drops the server for the next try`() {
        val reports = mutableListOf<AtHomeReport>()
        servers.put("cap", "https://ruim.mangadex.network")
        val client = client(reports) { request ->
            val broken = object : ForwardingSource(Buffer()) {
                override fun read(sink: Buffer, byteCount: Long): Long = throw IOException("caiu")
            }
            reply(request, 200, "").newBuilder().body(broken.buffer().asResponseBody()).build()
        }

        client.newCall(imageRequest()).execute().use { assertThrows<IOException> { it.body.string() } }

        reports.map { it.success } shouldContainExactly listOf(false)
        servers.get("cap") shouldBe "https://no1.mangadex.network"
    }

    @Test
    fun `an already complete download is not the server's fault`() {
        val reports = mutableListOf<AtHomeReport>()
        servers.put("cap", "https://bom.mangadex.network")
        val client = client(reports) { reply(it, 416, "") }

        client.newCall(imageRequest()).execute().use { it.code shouldBe 416 }

        reports shouldBe emptyList()
        fetches shouldBe 0
    }

    @Test
    fun `retries once on another server and reports both results`() {
        val asked = mutableListOf<String>()
        val reports = mutableListOf<AtHomeReport>()
        servers.put("cap", "https://ruim.mangadex.network")
        val client = client(reports) { request ->
            asked += request.url.host
            if (request.url.host.startsWith("ruim")) reply(request, 500, "erro") else reply(request, 200, "imagem")
        }

        client.newCall(imageRequest()).execute().use { it.body.string() shouldBe "imagem" }

        asked shouldContainExactly listOf("ruim.mangadex.network", "no1.mangadex.network")
        reports.map { it.success } shouldContainExactly listOf(false, true)
        reports.last().bytes shouldBe 6L
    }

    @Test
    fun `a dead connection also moves to another server`() {
        val reports = mutableListOf<AtHomeReport>()
        servers.put("cap", "https://ruim.mangadex.network")
        val client = client(reports) { request ->
            if (request.url.host.startsWith("ruim")) throw IOException("sem conexão") else reply(request, 200, "ok")
        }

        client.newCall(imageRequest()).execute().use { it.code shouldBe 200 }
        reports.first().success shouldBe false
    }

    @Test
    fun `gives up after the second failure`() {
        servers.put("cap", "https://ruim.mangadex.network")
        val client = client(mutableListOf()) { throw IOException("sem rede") }

        assertThrows<IOException> { client.newCall(imageRequest()).execute() }
        fetches shouldBe 1
    }

    @Test
    fun `never reports the official servers and leaves other requests alone`() {
        val reports = mutableListOf<AtHomeReport>()
        servers.put("cap", "https://uploads.mangadex.org")
        val client = client(reports) { reply(it, 200, "ok") }

        client.newCall(imageRequest()).execute().use { it.body.string() }
        client.newCall(Request.Builder().url("https://api.mangadex.org/manga").build()).execute()
            .use { it.body.string() }

        reports shouldBe emptyList()
        fetches shouldBe 0
    }

    private fun imageRequest(): Request {
        val image = AtHomeImage("cap", path, servers.get("cap"))
        return Request.Builder().url(image.url).tag(AtHomeImage::class.java, image).build()
    }

    private fun client(reports: MutableList<AtHomeReport>, network: (Request) -> Response) = OkHttpClient.Builder()
        .addInterceptor(AtHomeInterceptor(servers) { reports += it })
        .addInterceptor(Interceptor { network(it.request()) })
        .build()

    private fun reply(request: Request, code: Int, body: String) = Response.Builder()
        .request(request)
        .protocol(Protocol.HTTP_1_1)
        .code(code)
        .message("")
        .body(body.toResponseBody())
        .build()
}
