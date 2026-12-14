package com.storystream.v2.data

import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient

/**
 * Manual dependency container: one instance per process, owned by the Application.
 * Repositories and clients are added here as lazy properties.
 */
class AppContainer {
    val okHttpClient: OkHttpClient by lazy { OkHttpClient() }

    val json: Json by lazy { Json { ignoreUnknownKeys = true } }
}
