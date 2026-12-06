package com.sudiplun.notes

import com.sudiplun.notes.sync.SyncConfig
import java.io.File

internal fun desktopSyncConfig(): SyncConfig? {
    val url = valueFor("SUPABASE_URL") ?: return null
    val key = valueFor("SUPABASE_KEY") ?: return null
    return SyncConfig(url, key)
}

private fun valueFor(name: String): String? =
    System.getenv(name)?.takeIf { it.isNotEmpty() }
        ?: dotEnvValues()[name]?.takeIf { it.isNotEmpty() }
        ?: buildConfigValue(name)?.takeIf { it.isNotEmpty() }

private fun buildConfigValue(name: String): String? =
    when (name) {
        "SUPABASE_URL" -> DesktopBuildConfig.SUPABASE_URL
        "SUPABASE_KEY" -> DesktopBuildConfig.SUPABASE_KEY
        else -> null
    }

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
