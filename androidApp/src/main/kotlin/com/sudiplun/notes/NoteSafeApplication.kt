package com.sudiplun.notes

import android.app.Application
import io.github.nadeemiqbal.soundscape.core.AndroidContextHolder

class NoteSafeApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        AndroidContextHolder.install(this)
    }
}
