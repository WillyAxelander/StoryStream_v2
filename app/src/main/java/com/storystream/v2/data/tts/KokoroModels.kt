package com.storystream.v2.data.tts

import com.storystream.v2.domain.ServerStatus
import java.io.IOException

enum class AudioFormat(val mimeType: String, val extension: String) {
    MP3("audio/mpeg", "mp3"),
    WAV("audio/wav", "wav"),
    OGG("audio/ogg", "ogg"),
}

class SynthesizedAudio(
    val bytes: ByteArray,
    val format: AudioFormat,
    val sourceUrl: String,
)

class KokoroException(
    val type: ErrorType,
    message: String,
    val httpStatusCode: Int? = null,
    cause: Throwable? = null,
) : IOException(message, cause) {
    enum class ErrorType {
        NOT_CONFIGURED,
        BAD_REQUEST,
        SERVER_ERROR,
        CONNECTION_FAILED,
        TIMEOUT,
        INVALID_AUDIO,
    }
}

sealed interface HealthCheckResult {
    data class Reachable(val url: String, val device: String?, val latencyMs: Long) : HealthCheckResult

    data class Unreachable(val url: String, val reason: String) : HealthCheckResult
}

enum class ServerEndpointKind {
    PRIMARY,
    FALLBACK,
}

data class ServerConnectionInfo(
    val status: ServerStatus,
    val activeUrl: String? = null,
    val endpointKind: ServerEndpointKind? = null,
    val serverDevice: String? = null,
    val latencyMs: Long? = null,
    val errorMessage: String? = null,
)
