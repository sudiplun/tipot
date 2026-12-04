package com.sudiplun.notes

import androidx.compose.runtime.remember
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

fun main() = application {
    val scope = remember { CoroutineScope(SupervisorJob() + Dispatchers.Main) }
    val services = remember {
        createDesktopAppServices(scope, desktopSyncConfig(), appVersion = "1.0.0")
    }
    Window(
        onCloseRequest = {
            scope.cancel()
            exitApplication()
        },
        title = "Note Safe",
    ) {
        App(services)
    }
}
