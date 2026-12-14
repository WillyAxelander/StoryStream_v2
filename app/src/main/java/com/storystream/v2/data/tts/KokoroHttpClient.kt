package com.storystream.v2.data.tts

import com.storystream.v2.data.settings.UrlNormalizer
import com.storystream.v2.data.tts.KokoroException.ErrorType
import com.storystream.v2.domain.ServerStatus
import java.io.IOException
import java.io.InterruptedIOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

class KokoroHttpClient(
    okHttpClient: OkHttpClient,
    private val json: Json,
) : KokoroClient {

    private val healthClient = okHttpClient.newBuilder()
        .connectTimeout(HEALTH_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(HEALTH_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .build()

    private val speechClient = okHttpClient.newBuilder()
        .connectTimeout(SPEECH_CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(SPEECH_READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .build()

    override suspend fun checkHealth(baseUrl: String): HealthCheckResult {
        val url = UrlNormalizer.normalize(baseUrl)
        val httpUrl = "$url/health".toHttpUrlOrNull()
            ?: return HealthCheckResult.Unreachable(url, "Invalid URL")

        val startedAt = System.nanoTime()
        return try {
            healthClient.newCall(Request.Builder().url(httpUrl).build()).await { response ->
                if (response.isSuccessful) {
                    HealthCheckResult.Reachable(
                        url = url,
                        device = readDevice(response),
                        latencyMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAt),
                    )
                } else {
                    HealthCheckResult.Unreachable(url, "HTTP ${response.code}")
                }
            }
        } catch (error: InterruptedIOException) {
            HealthCheckResult.Unreachable(url, "Timed out")
        } catch (error: IOException) {
            HealthCheckResult.Unreachable(url, error.message ?: "Connection failed")
        }
    }

    override suspend fun resolveServer(primaryUrl: String, fallbackUrl: String): ServerConnectionInfo {
        val endpoints = listOf(
            ServerEndpointKind.PRIMARY to UrlNormalizer.normalize(primaryUrl),
            ServerEndpointKind.FALLBACK to UrlNormalizer.normalize(fallbackUrl),
        ).filter { (_, url) -> url.isNotEmpty() }

        if (endpoints.isEmpty()) return ServerConnectionInfo(ServerStatus.NOT_CONFIGURED)

        val failures = mutableListOf<String>()
        for ((kind, url) in endpoints) {
            when (val result = checkHealth(url)) {
                is HealthCheckResult.Reachable -> return ServerConnectionInfo(
                    status = ServerStatus.ONLINE,
                    activeUrl = result.url,
                    endpointKind = kind,
                    serverDevice = result.device,
                    latencyMs = result.latencyMs,
                )
                is HealthCheckResult.Unreachable -> {
                    val name = kind.name.lowercase().replaceFirstChar { it.uppercase() }
                    failures += "$name: ${result.reason}"
                }
            }
        }
        return ServerConnectionInfo(ServerStatus.OFFLINE, errorMessage = failures.joinToString("; "))
    }

    override suspend fun synthesize(text: String, primaryUrl: String, fallbackUrl: String): SynthesizedAudio {
        val input = text.trim()
        if (input.isEmpty()) throw KokoroException(ErrorType.BAD_REQUEST, "Text is empty")

        val candidates = listOf(primaryUrl, fallbackUrl)
            .map(UrlNormalizer::normalize)
            .filter { it.isNotEmpty() }
            .distinct()
        if (candidates.isEmpty()) {
            throw KokoroException(ErrorType.NOT_CONFIGURED, "No Kokoro server URL is configured")
        }

        val payload = buildJsonObject {
            put("model", KokoroDefaults.MODEL)
            put("input", input)
            put("voice", KokoroDefaults.VOICE)
            put("speed", KokoroDefaults.GENERATION_SPEED)
            put("response_format", KokoroDefaults.PREFERRED_FORMAT)
        }.toString()

        var lastFailure: KokoroException? = null
        for (url in candidates) {
            try {
                return requestSpeech(url, payload)
            } catch (error: KokoroException) {
                // Only an unreachable server is worth retrying elsewhere; an HTTP answer is final.
                if (error.type != ErrorType.CONNECTION_FAILED && error.type != ErrorType.TIMEOUT) throw error
                lastFailure = error
            }
        }
        throw checkNotNull(lastFailure)
    }

    private suspend fun requestSpeech(baseUrl: String, payload: String): SynthesizedAudio {
        val httpUrl = "$baseUrl/v1/audio/speech".toHttpUrlOrNull()
            ?: throw KokoroException(ErrorType.CONNECTION_FAILED, "Invalid server URL: $baseUrl")
        val request = Request.Builder()
            .url(httpUrl)
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        return try {
            speechClient.newCall(request).await { response -> readAudio(response, baseUrl) }
        } catch (error: KokoroException) {
            throw error
        } catch (error: InterruptedIOException) {
            throw KokoroException(ErrorType.TIMEOUT, "Request to $baseUrl timed out", cause = error)
        } catch (error: IOException) {
            throw KokoroException(
                ErrorType.CONNECTION_FAILED,
                "Connection to $baseUrl failed: ${error.message}",
                cause = error,
            )
        }
    }

    private fun readAudio(response: Response, baseUrl: String): SynthesizedAudio {
        if (!response.isSuccessful) {
            val type = if (response.code in 400..499) ErrorType.BAD_REQUEST else ErrorType.SERVER_ERROR
            val detail = readErrorDetail(response) ?: "HTTP ${response.code}"
            throw KokoroException(type, detail, httpStatusCode = response.code)
        }
        val bytes = response.body?.bytes() ?: ByteArray(0)
        val format = AudioFormatDetector.detect(bytes, response.header("Content-Type"))
            ?: throw KokoroException(
                ErrorType.INVALID_AUDIO,
                "Server response is not playable audio",
                httpStatusCode = response.code,
            )
        return SynthesizedAudio(bytes, format, baseUrl)
    }

    private fun readDevice(response: Response): String? =
        (parseObject(response)?.get("device") as? JsonPrimitive)?.contentOrNull

    /** FastAPI's "detail" is a string, a list of validation errors or, in Kokoro-FastAPI, an object. */
    private fun readErrorDetail(response: Response): String? =
        detailText(parseObject(response)?.get("detail"))

    private fun detailText(detail: JsonElement?): String? = when (detail) {
        is JsonPrimitive -> detail.contentOrNull
        is JsonObject -> detailText(detail["message"] ?: detail["msg"])
        is JsonArray -> detailText(detail.firstOrNull())
        null -> null
    }

    private fun parseObject(response: Response): JsonObject? = try {
        json.parseToJsonElement(response.peekBody(MAX_JSON_BYTES).string()) as? JsonObject
    } catch (error: IOException) {
        null
    } catch (error: IllegalArgumentException) {
        // SerializationException: the body is not JSON.
        null
    }

    /** Runs [parse] on OkHttp's thread, so the body is never read on the caller's dispatcher. */
    private suspend fun <T> Call.await(parse: (Response) -> T): T =
        suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation { cancel() }
            enqueue(
                object : Callback {
                    override fun onFailure(call: Call, e: IOException) {
                        continuation.resumeWithException(e)
                    }

                    override fun onResponse(call: Call, response: Response) {
                        runCatching { response.use(parse) }
                            .onSuccess { continuation.resume(it) }
                            .onFailure { continuation.resumeWithException(it) }
                    }
                },
            )
        }

    private companion object {
        const val HEALTH_TIMEOUT_SECONDS = 4L
        const val SPEECH_CONNECT_TIMEOUT_SECONDS = 5L
        const val SPEECH_READ_TIMEOUT_SECONDS = 90L
        const val MAX_JSON_BYTES = 64L * 1024
        val JSON_MEDIA_TYPE = "application/json".toMediaType()
    }
}
