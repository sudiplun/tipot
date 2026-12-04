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

    var installedAt by mutableStateOf(0L)
        private set

    var reviewDialogShown by mutableStateOf(false)
        private set

    suspend fun load(store: SettingStore?) {
        this.store = store
        val store = store ?: return
        darkMode = when (store.get(THEME_KEY)) {
            "dark" -> true
            "light" -> false
            else -> null
        }
        fontScale = store.getDouble(FONT_SCALE_KEY)
            ?.takeIf { it in MIN_FONT_SCALE..MAX_FONT_SCALE }
            ?: DEFAULT_FONT_SCALE
        localAuth = store.getBoolean(LOCAL_AUTH_KEY)
        timeFormat = store.get(TIME_FORMAT_KEY, H12)
        autoOpenGroupId = store.get(AUTO_OPEN_GROUP_KEY) ?: ""
        locale = store.get(LOCALE_KEY)?.takeIf { it.isNotEmpty() }
        loggingEnabled = store.getBoolean(LOGGING_KEY)
        val savedInstalledAt = store.get(INSTALLED_AT_KEY)?.toLongOrNull() ?: 0L
        installedAt = if (savedInstalledAt > 0L) {
            savedInstalledAt
        } else {
            val now = kotlin.time.Clock.System.now().toEpochMilliseconds()
            store.put(INSTALLED_AT_KEY, now.toString())
            now
        }
        reviewDialogShown = store.getBoolean(REVIEW_SHOWN_KEY)
    }

    suspend fun setDarkMode(dark: Boolean) {
        darkMode = dark
        store?.put(THEME_KEY, if (dark) "dark" else "light")
    }

    suspend fun toggleTheme(currentlyDark: Boolean) = setDarkMode(!currentlyDark)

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

    suspend fun shouldShowReviewDialog(): Boolean {
        if (reviewDialogShown) return false
        val now = kotlin.time.Clock.System.now().toEpochMilliseconds()
        if (now - installedAt < REVIEW_DELAY_MILLIS) return false
        reviewDialogShown = true
        store?.put(REVIEW_SHOWN_KEY, "yes")
        return true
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
        const val FONT_SCALE_KEY = "fontScale"
        const val LOCAL_AUTH_KEY = "local_auth"
        const val TIME_FORMAT_KEY = "time_format"
        const val AUTO_OPEN_GROUP_KEY = "autoopengroup"
        const val LOCALE_KEY = "app_locale"
        const val LOGGING_KEY = "logging_enabled"
        const val INSTALLED_AT_KEY = "installed_at"
        const val REVIEW_SHOWN_KEY = "review_dialog_shown"

        const val H12 = "H12"
        const val H24 = "H24"

        const val DEFAULT_FONT_SCALE = 1.2
        const val MIN_FONT_SCALE = 0.7
        const val MAX_FONT_SCALE = 1.8
        const val STEP = 0.1
        const val REVIEW_DELAY_MILLIS = 10L * 60L * 1000L
    }
}
