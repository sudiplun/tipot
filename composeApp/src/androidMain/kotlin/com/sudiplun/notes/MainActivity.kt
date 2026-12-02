package com.sudiplun.notes

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.sudiplun.notes.sync.SyncConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

class MainActivity : ComponentActivity() {

    private val servicesScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Must run before the activity is started: it registers the activity
        // result launchers used by the system integrations.
        val services = createAndroidAppServices(this, servicesScope, buildSyncConfig())
        enableEdgeToEdge()
        setContent { App(services) }
    }

    override fun onDestroy() {
        servicesScope.cancel()
        super.onDestroy()
    }

    /** The build's Supabase keys; empty when the build had no `.env`. */
    private fun buildSyncConfig(): SyncConfig? {
        val url = BuildConfig.SUPABASE_URL
        val key = BuildConfig.SUPABASE_KEY
        if (url.isEmpty() || key.isEmpty()) return null
        return SyncConfig(url, key)
    }
}
