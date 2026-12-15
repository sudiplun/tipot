package com.sudiplun.notes

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import com.sudiplun.notes.resources.Res
import com.sudiplun.notes.resources.tipot_icon
import java.net.StandardProtocolFamily
import java.net.UnixDomainSocketAddress
import java.nio.ByteBuffer
import java.nio.channels.SocketChannel
import java.nio.charset.StandardCharsets
import kotlin.system.exitProcess
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.jetbrains.compose.resources.painterResource

fun main(args: Array<String>) {
    if ("--background" in args) {
        runBackground()
        return
    }
    val lock = startGuiInstance()
    if (lock == null) {
        System.err.println("Tipot is already running.")
        return
    }
    application {
        val scope = remember { CoroutineScope(SupervisorJob() + Dispatchers.Main) }
        val services = remember {
            createDesktopAppServices(scope, desktopSyncConfig(), appVersion = "1.0.0")
        }
        lateinit var server: DesktopControlServer
        val onQuit = {
            runCatching { server.stop() }
            runCatching { lock.close() }
            exitApplication()
        }
        server = remember { DesktopControlServer(scope, services, onQuit = onQuit) }
        DisposableEffect(server) {
            server.start()
            onDispose {
                runCatching { server.stop() }
                runCatching { lock.close() }
            }
        }
        val icon = painterResource(Res.drawable.tipot_icon)
        Window(
            onCloseRequest = {
                runCatching { server.stop() }
                runCatching { lock.close() }
                scope.cancel()
                exitApplication()
            },
            title = "Tipot",
            icon = icon,
        ) {
            App(services)
        }
    }
}

private fun startGuiInstance(): InstanceLock? {
    quitRunningDaemon()
    val deadline = System.currentTimeMillis() + LOCK_WAIT_MILLIS
    while (System.currentTimeMillis() < deadline) {
        InstanceLock.tryAcquire()?.let { return it }
        Thread.sleep(100)
    }
    return InstanceLock.tryAcquire()
}

private fun quitRunningDaemon() {
    runCatching {
        SocketChannel.open(StandardProtocolFamily.UNIX).use { channel ->
            channel.connect(UnixDomainSocketAddress.of(DesktopPaths.socketFile.toPath()))
            val buffer =
                ByteBuffer.wrap(
                    "{\"cmd\":\"quit\"}\n".toByteArray(StandardCharsets.UTF_8)
                )
            while (buffer.hasRemaining()) channel.write(buffer)
        }
    }
}

private fun runBackground() {
    val lock = acquireBackgroundLock()
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val services = createDesktopAppServices(scope, desktopSyncConfig(), appVersion = "1.0.0")
    services.start()
    val container = services.sync
    if (container != null) {
        runBlocking {
            runCatching {
                container.start()
                withTimeoutOrNull(NOTES_WAIT_MILLIS) {
                    container.notesFlow.first { it != null }
                }
            }
        }
        runCatching { services.account?.start() }
    }
    val onQuit = {
        runCatching { lock.close() }
        scope.cancel()
        exitProcess(0)
    }
    val server = DesktopControlServer(scope, services, onQuit = onQuit, background = true)
    server.start()
    while (true) {
        Thread.sleep(LONG_WAIT_MILLIS)
    }
}

private fun acquireBackgroundLock(): InstanceLock {
    while (true) {
        InstanceLock.tryAcquire()?.let { return it }
        Thread.sleep(200)
    }
}

private const val LOCK_WAIT_MILLIS = 15_000L

private const val NOTES_WAIT_MILLIS = 10_000L

private const val LONG_WAIT_MILLIS = 60_000L
