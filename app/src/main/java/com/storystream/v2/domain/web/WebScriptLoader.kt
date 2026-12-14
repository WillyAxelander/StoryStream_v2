package com.storystream.v2.domain.web

import android.content.Context

/** The script injected into browser pages. Injecting it again into the same page does nothing. */
class WebScriptLoader(context: Context) {
    private val appContext = context.applicationContext

    private val script: String by lazy {
        appContext.assets.open(ASSET_PATH).bufferedReader().use { it.readText() }
    }

    fun load(): String = script

    private companion object {
        const val ASSET_PATH = "js/storystream_web.js"
    }
}
