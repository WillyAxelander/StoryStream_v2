package com.storystream.v2.data.tts

interface KokoroClient {
    suspend fun checkHealth(baseUrl: String): HealthCheckResult

    /** Checks the primary server, then the fallback. */
    suspend fun resolveServer(primaryUrl: String, fallbackUrl: String): ServerConnectionInfo

    /** @throws KokoroException if no audio could be produced. */
    suspend fun synthesize(text: String, primaryUrl: String, fallbackUrl: String): SynthesizedAudio
}
