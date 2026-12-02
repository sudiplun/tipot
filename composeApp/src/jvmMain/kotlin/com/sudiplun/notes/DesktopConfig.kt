package com.sudiplun.notes

import com.sudiplun.notes.sync.SyncConfig
import java.io.File

/**
 * Supabase keys for the desktop app, from the environment or a `.env` file —
 * the desktop equivalent of `--dart-define-from-file=.env`.
 *
 * The file is looked up in the working directory and its parents, so running
 * the app from `ntsapp-kmp/` finds the repo-root `.env`. Missing keys return
 * null and the app runs offline-only.
 */
internal fun desktopSyncConfig(): SyncConfig? {
    val url = valueFor("SUPABASE_URL") ?: return null
    val key = valueFor("SUPABASE_KEY") ?: return null
    return SyncConfig(url, key)
}

private fun valueFor(name: String): String? =
    System.getenv(name)?.takeIf { it.isNotEmpty() }
        ?: dotEnvValues()[name]?.takeIf { it.isNotEmpty() }

private fun dotEnvValues(): Map<String, String> {
    var dir: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
    repeat(MAX_LOOKUP_LEVELS) {
        val candidate = dir?.let { File(it, ".env") }
        if (candidate != null && candidate.isFile) return parseDotEnv(candidate)
        dir = dir?.parentFile
    }
    return emptyMap()
}

private fun parseDotEnv(file: File): Map<String, String> = buildMap {
    file.readLines().forEach { line ->
        val trimmed = line.trim()
        if (trimmed.isEmpty() || trimmed.startsWith("#")) return@forEach
        val index = trimmed.indexOf('=')
        if (index > 0) {
            put(trimmed.substring(0, index).trim(), trimmed.substring(index + 1).trim())
        }
    }
}

private const val MAX_LOOKUP_LEVELS = 4
