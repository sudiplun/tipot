package com.sudiplun.notes

import androidx.compose.runtime.remember
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import com.sudiplun.notes.resources.Res
import com.sudiplun.notes.resources.tipot_icon
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.jetbrains.compose.resources.painterResource

fun main() = application {
    val scope = remember { CoroutineScope(SupervisorJob() + Dispatchers.Main) }
    val services = remember {
        createDesktopAppServices(scope, desktopSyncConfig(), appVersion = "1.0.0")
    }
    val icon = painterResource(Res.drawable.tipot_icon)
    Window(
        onCloseRequest = {
            scope.cancel()
            exitApplication()
        },
        title = "Tipot",
        icon = icon,
    ) {
        App(services)
    }
}
