package com.sudiplun.notes.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/**
 * Linux desktop [SecureStorage] over libsecret's `secret-tool` CLI.
 *
 * `flutter_secure_storage_linux` uses libsecret directly; invoking
 * `secret-tool` with the same service/account attributes stores the values in
 * the user's Secret Service collection.
 */
class JvmSecretToolSecureStorage(
    private val service: String = "ntsapp",
    private val label: String = "Note Safe",
) : SecureStorage {

    override suspend fun read(key: String): String? = withContext(Dispatchers.IO) {
        val result = run(listOf(TOOL, "lookup", "service", service, "account", key), null)
        if (result.exitCode != 0) null else result.output
    }

    override suspend fun write(key: String, value: String) {
        withContext(Dispatchers.IO) {
            run(
                listOf(
                    TOOL,
                    "store",
                    "--label=$label",
                    "service",
                    service,
                    "account",
                    key,
                ),
                value,
            )
        }
    }

    override suspend fun delete(key: String) {
        withContext(Dispatchers.IO) {
            run(listOf(TOOL, "clear", "service", service, "account", key), null)
        }
    }

    override suspend fun containsKey(key: String): Boolean = read(key) != null

    private data class Result(val exitCode: Int, val output: String)

    private fun run(command: List<String>, input: String?): Result {
        val process = ProcessBuilder(command).redirectErrorStream(true).start()
        if (input != null) {
            process.outputStream.bufferedWriter().use { it.write(input) }
        } else {
            process.outputStream.close()
        }
        val output = process.inputStream.bufferedReader().use { it.readText() }
        process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        return Result(process.exitValue(), output.trimEnd('\n'))
    }

    private companion object {
        const val TOOL = "secret-tool"
        const val TIMEOUT_SECONDS = 10L
    }
}
