package com.storystream.v2.data.tts

/** The locked voice profile. */
object KokoroDefaults {
    const val MODEL = "kokoro"
    const val VOICE = "af_heart"
    const val GENERATION_SPEED = 1.2f

    /** Applied at playback time by ExoPlayer, not sent to the server. */
    const val BASELINE_PITCH = 0.9f
    const val PREFERRED_FORMAT = "mp3"
}
