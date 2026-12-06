package com.sudiplun.notes

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.sudiplun.notes.database.SettingStore
import kotlin.math.roundToInt

class AppSettings {
    private var store: SettingStore? = null

    var darkMode: Boolean? by mutableStateOf(null)
        private set

    var amoledDark by mutableStateOf(false)
        private set

    var fontScale by mutableStateOf(DEFAULT_FONT_SCALE)
        private set

    var localAuth by mutableStateOf(false)
        private set

    var timeFormat by mutableStateOf(H12)
        private set

    var autoOpenGroupId by mutableStateOf("")
        private set

    var locale by mutableStateOf<String?>(null)
        private set

    var loggingEnabled by mutableStateOf(false)
        private set

    suspend fun load(store: SettingStore?) {
        this.store = store
        val store = store ?: return
        darkMode =
            when (store.get(THEME_KEY)) {
                "dark" -> true
                "light" -> false
                else -> null
            }
        amoledDark = store.getBoolean(AMOLED_DARK_KEY)
        fontScale =
            store.getDouble(FONT_SCALE_KEY)?.takeIf { it in MIN_FONT_SCALE..MAX_FONT_SCALE }
                ?: DEFAULT_FONT_SCALE
        localAuth = store.getBoolean(LOCAL_AUTH_KEY)
        timeFormat = store.get(TIME_FORMAT_KEY, H12)
        autoOpenGroupId = store.get(AUTO_OPEN_GROUP_KEY) ?: ""
        locale = store.get(LOCALE_KEY)?.takeIf { it.isNotEmpty() }
        loggingEnabled = store.getBoolean(LOGGING_KEY)
    }

    suspend fun setDarkMode(dark: Boolean) {
        darkMode = dark
        store?.put(THEME_KEY, if (dark) "dark" else "light")
    }

    suspend fun toggleTheme(currentlyDark: Boolean) = setDarkMode(!currentlyDark)

    suspend fun setAmoledDark(enabled: Boolean) {
        amoledDark = enabled
        store?.put(AMOLED_DARK_KEY, if (enabled) "yes" else "no")
    }

    suspend fun increaseFontScale() {
        val next = steps(fontScale + STEP)
        if (next <= MAX_FONT_SCALE) setFontScale(next)
    }

    suspend fun decreaseFontScale() {
        val next = steps(fontScale - STEP)
        if (next >= MIN_FONT_SCALE) setFontScale(next)
    }

    suspend fun setFontScale(value: Double) {
        val rounded = steps(value)
        fontScale = rounded
        store?.put(FONT_SCALE_KEY, rounded.toString())
    }

    suspend fun setLocalAuth(enabled: Boolean) {
        localAuth = enabled
        store?.put(LOCAL_AUTH_KEY, if (enabled) "yes" else "no")
    }

    suspend fun setTimeFormat(format: String) {
        timeFormat = format
        store?.put(TIME_FORMAT_KEY, format)
    }

    suspend fun setLocale(code: String?) {
        locale = code?.takeIf { it.isNotEmpty() }
        val chosen = locale
        if (chosen == null) store?.delete(LOCALE_KEY) else store?.put(LOCALE_KEY, chosen)
    }

    suspend fun setLogging(enabled: Boolean) {
        loggingEnabled = enabled
        store?.put(LOGGING_KEY, if (enabled) "yes" else "no")
    }

    suspend fun setAutoOpenGroup(groupId: String?) {
        autoOpenGroupId = groupId.orEmpty()
        if (autoOpenGroupId.isEmpty()) {
            store?.delete(AUTO_OPEN_GROUP_KEY)
        } else {
            store?.put(AUTO_OPEN_GROUP_KEY, autoOpenGroupId)
        }
    }

    private fun steps(value: Double): Double = (value * 10).roundToInt() / 10.0

    companion object {
        const val THEME_KEY = "theme"
        const val AMOLED_DARK_KEY = "amoled_dark"
        const val FONT_SCALE_KEY = "fontScale"
        const val LOCAL_AUTH_KEY = "local_auth"
        const val TIME_FORMAT_KEY = "time_format"
        const val AUTO_OPEN_GROUP_KEY = "autoopengroup"
        const val LOCALE_KEY = "app_locale"
        const val LOGGING_KEY = "logging_enabled"

        const val H12 = "H12"
        const val H24 = "H24"

        const val DEFAULT_FONT_SCALE = 1.2
        const val MIN_FONT_SCALE = 0.7
        const val MAX_FONT_SCALE = 1.8
        const val STEP = 0.1
    }
}
