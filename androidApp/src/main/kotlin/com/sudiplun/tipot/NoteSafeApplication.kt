package com.sudiplun.tipot

import android.app.Application
import com.sudiplun.tipot.mobile.Mobile
import java.io.File

class NoteSafeApplication : Application() {
    var coreError: String? = null
        private set

    override fun onCreate() {
        super.onCreate()
        val root = filesDir
        try {
            Mobile.startCore(
                File(root, "tipot.db").absolutePath,
                File(root, "secure").absolutePath,
                File(root, "ntsmedia").absolutePath,
                BuildConfig.SUPABASE_URL,
                BuildConfig.SUPABASE_KEY,
                "127.0.0.1:8787",
            )
        } catch (t: Throwable) {
            coreError = t.message ?: "core start failed"
        }
    }
}
