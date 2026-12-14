package com.storystream.v2.data.tts

import com.storystream.v2.data.tts.KokoroException.ErrorType
import com.storystream.v2.domain.ServerStatus
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class KokoroHttpClientTest {
    private val server = MockWebServer()
    private val backup = MockWebServer()
    private val client = KokoroHttpClient(OkHttpClient(), Json)

    private lateinit var url: String
    private lateinit var backupUrl: String
    private lateinit var deadUrl: String

    @Before
    fun setUp() {
        server.start()
        backup.start()
        url = server.url("/").toString().trimEnd('/')
        backupUrl = backup.url("/").toString().trimEnd('/')
        val dead = MockWebServer().apply { start() }
        deadUrl = dead.url("/").toString().trimEnd('/')
        dead.shutdown()
    }

    @After
    fun tearDown() {
        server.shutdown()
        backup.shutdown()
    }

    private fun health(device: String = "cpu") =
        MockResponse().setBody("""{"status":"ok","device":"$device"}""")

    private fun audio(bytes: ByteArray, contentType: String = "application/octet-stream") =
        MockResponse().setHeader("Content-Type", contentType).setBody(Buffer().write(bytes))

    private val wav = "RIFF....WAVE".toByteArray()

    private fun synthesize(primary: String = url, fallback: String = "", text: String = "Hello") =
        runBlocking { client.synthesize(text, primary, fallback) }

    private fun synthesisError(primary: String = url, fallback: String = "", text: String = "Hello") =
        assertThrows(KokoroException::class.java) { synthesize(primary, fallback, text) }

    @Test
    fun `health check reads the device`() = runBlocking<Unit> {
        server.enqueue(health())

        val result = client.checkHealth(url) as HealthCheckResult.Reachable

        assertEquals("cpu", result.device)
        assertEquals(url, result.url)
        assertEquals("/health", server.takeRequest().path)
    }

    @Test
    fun `health check accepts a plain 200`() = runBlocking<Unit> {
        server.enqueue(MockResponse().setBody("OK"))

        assertNull((client.checkHealth(url) as HealthCheckResult.Reachable).device)
    }

    @Test
    fun `health check reports an http error`() = runBlocking<Unit> {
        server.enqueue(MockResponse().setResponseCode(500))

        val result = client.checkHealth(url) as HealthCheckResult.Unreachable

        assertEquals("HTTP 500", result.reason)
    }

    @Test
    fun `health check reports an unreachable port`() = runBlocking<Unit> {
        assertTrue(client.checkHealth(deadUrl) is HealthCheckResult.Unreachable)
    }

    @Test
    fun `resolve without urls is not configured`() = runBlocking<Unit> {
        assertEquals(ServerStatus.NOT_CONFIGURED, client.resolveServer(" ", "").status)
    }

    @Test
    fun `resolve prefers the primary`() = runBlocking<Unit> {
        server.enqueue(health("cuda"))

        val info = client.resolveServer("$url/", backupUrl)

        assertEquals(ServerStatus.ONLINE, info.status)
        assertEquals(ServerEndpointKind.PRIMARY, info.endpointKind)
        assertEquals(url, info.activeUrl)
        assertEquals("cuda", info.serverDevice)
        assertEquals(0, backup.requestCount)
    }

    @Test
    fun `resolve uses the fallback when the primary fails`() = runBlocking<Unit> {
        backup.enqueue(health())

        val info = client.resolveServer(deadUrl, backupUrl)

        assertEquals(ServerStatus.ONLINE, info.status)
        assertEquals(ServerEndpointKind.FALLBACK, info.endpointKind)
        assertEquals(backupUrl, info.activeUrl)
    }

    @Test
    fun `resolve is offline when both fail`() = runBlocking<Unit> {
        server.enqueue(MockResponse().setResponseCode(503))

        val info = client.resolveServer(url, deadUrl)

        assertEquals(ServerStatus.OFFLINE, info.status)
        assertTrue(info.errorMessage!!.startsWith("Primary: HTTP 503; Fallback: "))
    }

    @Test
    fun `synthesize posts the locked profile`() {
        server.enqueue(audio(wav))

        val result = synthesize(text = "  Hello there.  ")

        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/v1/audio/speech", request.path)
        val body = Json.parseToJsonElement(request.body.readUtf8()).jsonObject
        assertEquals(
            mapOf(
                "model" to "kokoro",
                "input" to "Hello there.",
                "voice" to "af_heart",
                "speed" to "1.2",
                "response_format" to "mp3",
            ),
            body.mapValues { it.value.jsonPrimitive.content },
        )
        assertEquals(false, body.getValue("speed").jsonPrimitive.isString)
        assertArrayEquals(wav, result.bytes)
        assertEquals(url, result.sourceUrl)
    }

    @Test
    fun `synthesize fails over to the second url`() {
        backup.enqueue(audio(wav))

        assertEquals(backupUrl, synthesize(deadUrl, backupUrl).sourceUrl)
    }

    @Test
    fun `an http error does not fail over`() {
        server.enqueue(MockResponse().setResponseCode(500))

        assertEquals(ErrorType.SERVER_ERROR, synthesisError(url, backupUrl).type)
        assertEquals(0, backup.requestCount)
    }

    @Test
    fun `synthesize reports when no server can be reached`() {
        assertEquals(ErrorType.CONNECTION_FAILED, synthesisError(deadUrl).type)
    }

    @Test
    fun `blank text and missing urls are rejected`() {
        assertEquals(ErrorType.BAD_REQUEST, synthesisError(text = "  ").type)
        assertEquals(ErrorType.NOT_CONFIGURED, synthesisError(primary = "").type)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `audio format is detected from the bytes before the header`() {
        val samples = listOf(
            wav to AudioFormat.WAV,
            "ID3....".toByteArray() to AudioFormat.MP3,
            byteArrayOf(0xFF.toByte(), 0xFB.toByte(), 0x90.toByte(), 0x00) to AudioFormat.MP3,
            "OggS....".toByteArray() to AudioFormat.OGG,
        )
        samples.forEach { (bytes, expected) ->
            server.enqueue(audio(bytes, contentType = "audio/mpeg"))
            assertEquals(expected, synthesize().format)
        }
    }

    @Test
    fun `audio format falls back to the content type`() {
        server.enqueue(audio(byteArrayOf(1, 2, 3, 4), contentType = "audio/opus"))

        assertEquals(AudioFormat.OGG, synthesize().format)
    }

    @Test
    fun `non-audio responses are rejected`() {
        val responses = listOf(
            MockResponse().setHeader("Content-Type", "text/html").setBody("<html>Error</html>"),
            MockResponse().setHeader("Content-Type", "audio/mpeg").setBody("""{"detail":"nope"}"""),
            MockResponse().setHeader("Content-Type", "audio/wav"),
            audio("garbage".toByteArray()),
        )
        responses.forEach { response ->
            server.enqueue(response)
            assertEquals(ErrorType.INVALID_AUDIO, synthesisError().type)
        }
    }

    @Test
    fun `http 400 carries the server detail`() {
        server.enqueue(MockResponse().setResponseCode(400).setBody("""{"detail":"Unknown voice"}"""))

        val error = synthesisError()

        assertEquals(ErrorType.BAD_REQUEST, error.type)
        assertEquals("Unknown voice", error.message)
        assertEquals(400, error.httpStatusCode)
    }

    @Test
    fun `structured details are unwrapped`() {
        server.enqueue(
            MockResponse().setResponseCode(400)
                .setBody("""{"detail":{"error":"validation_error","message":"Bad voice"}}"""),
        )
        server.enqueue(
            MockResponse().setResponseCode(422).setBody("""{"detail":[{"msg":"Field required"}]}"""),
        )

        assertEquals("Bad voice", synthesisError().message)
        assertEquals("Field required", synthesisError().message)
    }

    @Test
    fun `http 500 is a server error`() {
        server.enqueue(MockResponse().setResponseCode(500).setBody("Internal Server Error"))

        val error = synthesisError()

        assertEquals(ErrorType.SERVER_ERROR, error.type)
        assertEquals("HTTP 500", error.message)
    }
}
