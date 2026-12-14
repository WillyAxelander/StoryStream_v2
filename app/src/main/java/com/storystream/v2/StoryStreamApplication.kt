package com.storystream.v2

import android.app.Application
import com.storystream.v2.data.AppContainer

class StoryStreamApplication : Application() {
    val container: AppContainer by lazy { AppContainer(this) }
}
