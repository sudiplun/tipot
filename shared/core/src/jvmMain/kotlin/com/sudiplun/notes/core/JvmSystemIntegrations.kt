package com.sudiplun.notes.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Linux desktop system integration, matching what the Flutter app supports on
 * desktop:
 *
 *  - URLs and files open through `xdg-open`;
 *  - files are chosen and saved through zenity or kdialog (like `file_picker`);
 *  - sharing, contacts, camera/media capture and geolocation are mobile-only in
 *    the Flutter UI, so the desktop contracts stay [UnsupportedShareService] &
 *    friends.
 */
class JvmSystemIntegrations(
    private val runner: ExternalCommandRunner = ExternalCommandRunner(),
) : UrlLauncher, AppFileOpener, FilePicker, MicrophoneService {

    /** No runtime microphone permission on the desktop. */
    override suspend fun requestAccess(): Boolean = true

    override suspend fun canLaunch(url: String): Boolean =
        withContext(Dispatchers.IO) { commandAvailable("xdg-open") }

    override suspend fun launch(url: String): Boolean =
        withContext(Dispatchers.IO) { spawn("xdg-open", url) }

    override suspend fun open(path: String): Boolean =
        withContext(Dispatchers.IO) { spawn("xdg-open", path) }

    override suspend fun pickFiles(allowedExtensions: List<String>): List<PickedFile> =
        withContext(Dispatchers.IO) {
            val filter = allowedExtensions
                .takeIf { it.isNotEmpty() }
                ?.joinToString(" ") { "*.$it" }
            val path = when {
                commandAvailable("zenity") -> runner.run(
                    "zenity", "--file-selection",
                    *if (filter != null) arrayOf("--file-filter=$filter") else emptyArray<String>(),
                )
                commandAvailable("kdialog") -> runner.run(
                    "kdialog", "--getopenfilename", ".",
                    *if (filter != null) arrayOf(filter) else emptyArray<String>(),
                )
                else -> null
            }
            path?.let { listOf(PickedFile(path = it, name = File(it).name)) } ?: emptyList()
        }

    override suspend fun saveFile(fileName: String, bytes: ByteArray): Boolean =
        withContext(Dispatchers.IO) {
            val target = when {
                commandAvailable("zenity") -> runner.run(
                    "zenity", "--file-selection", "--save", "--confirm-overwrite",
                    "--filename=$fileName",
                )
                commandAvailable("kdialog") -> runner.run(
                    "kdialog", "--getsavefilename", fileName,
                )
                else -> null
            } ?: return@withContext false
            runCatching {
                File(target).apply { parentFile?.mkdirs() }.writeBytes(bytes)
                true
            }.getOrDefault(false)
        }

    private fun spawn(vararg command: String): Boolean = runCatching {
        ProcessBuilder(*command).start()
        true
    }.getOrDefault(false)

    private fun commandAvailable(name: String): Boolean =
        runner.run("which", name) != null
}

/** Seam over process execution so the picker can be exercised without a UI. */
class ExternalCommandRunner(
    private val timeoutSeconds: Long = 300,
) {
    /** Runs [command] and returns trimmed stdout, or null on failure/no output. */
    fun run(vararg command: String): String? = runCatching {
        val process = ProcessBuilder(*command)
            .redirectErrorStream(true)
            .start()
        val output = process.inputStream.bufferedReader().use { it.readText() }.trim()
        if (!process.waitFor(timeoutSeconds, TimeUnit.SECONDS)) {
            process.destroyForcibly()
            return null
        }
        if (process.exitValue() != 0 || output.isEmpty()) null else output
    }.getOrNull()
}
