package com.storystream.v2.data.tts

/** The locked voice profile. */
object KokoroDefaults {
    const val MODEL = "kokoro"
    const val VOICE = "af_heart"
    const val GENERATION_SPEED = 1.0f

    /** Hidden baselines, applied at playback time by ExoPlayer and never sent to the server. */
    const val BASELINE_SPEED = 1.2f
    const val BASELINE_PITCH = 0.9f
    const val PREFERRED_FORMAT = "mp3"
}
