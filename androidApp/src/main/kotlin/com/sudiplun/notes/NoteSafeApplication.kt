package com.sudiplun.notes

import android.app.Application
import io.github.nadeemiqbal.soundscape.core.AndroidContextHolder

/**
 * Installs the soundscape Android context before any activity starts.
 *
 * The recorder resolves its Android `Context` through
 * [AndroidContextHolder], so it must be installed in
 * `Application.onCreate` — after that the audio recording dialog can open.
 */
class NoteSafeApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        AndroidContextHolder.install(this)
    }
}
