package com.storystream.v2.domain

/** Reachability of the Kokoro server. */
enum class ServerStatus {
    NOT_CONFIGURED,
    CHECKING,
    ONLINE,
    OFFLINE,
}
