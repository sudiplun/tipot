package com.sudiplun.notes

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.sudiplun.notes.database.SettingStore
import kotlin.math.roundToInt

/**
 * The settings the Compose shell applies globally, backed by the local
 * `setting` table (`ModelSetting` in `lib/models/model_setting.dart`).
 *
 * Key names are the Flutter strings: `theme` (`light`/`dark`/absent = system),
 * `fontScale` (1.2 by default, 0.7..1.8 in 0.1 steps), `local_auth`
 * (`yes`/`no`), `time_format` (`H12`/`H24`) and `autoopengroup`.
 *
 * `locale` (the `app_locale` setting) overrides the resource language; an
 * absent value follows the device locale, like Flutter's `LocaleProvider`.
 *
 * [load] runs once the sync container has opened the database; the setters are
 * safe to call before that (they only update the in-memory state).
 */
class AppSettings {
    private var store: SettingStore? = null

    /** Null follows the device theme, like Flutter's `ThemeMode.system`. */
    var darkMode: Boolean? by mutableStateOf(null)
        private set

    var fontScale by mutableStateOf(DEFAULT_FONT_SCALE)
        private set

    var localAuth by mutableStateOf(false)
        private set

    /** Flutter's `time_format`: `H12` (the default) or `H24`. */
    var timeFormat by mutableStateOf(H12)
        private set

    /** Empty means the home page opens on the categories list. */
    var autoOpenGroupId by mutableStateOf("")
        private set

    /** A BCP 47 language tag, or null to follow the device locale. */
    var locale by mutableStateOf<String?>(null)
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
    }

    suspend fun setDarkMode(dark: Boolean) {
        darkMode = dark
        store?.put(THEME_KEY, if (dark) "dark" else "light")
    }

    /** `_onThemeToggle`: flips the effective theme, then stores the result. */
    suspend fun toggleTheme(currentlyDark: Boolean) = setDarkMode(!currentlyDark)

    /** `FontSizeController.increaseFontSize`: 10% steps up to 1.8. */
    suspend fun increaseFontScale() {
        val next = steps(fontScale + STEP)
        if (next <= MAX_FONT_SCALE) setFontScale(next)
    }

    /** `FontSizeController.decreaseFontSize`: 10% steps down to 0.7. */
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

    /** `_showLanguagePicker`'s choice; null clears the override. */
    suspend fun setLocale(code: String?) {
        locale = code?.takeIf { it.isNotEmpty() }
        val chosen = locale
        if (chosen == null) store?.delete(LOCALE_KEY) else store?.put(LOCALE_KEY, chosen)
    }

    suspend fun setAutoOpenGroup(groupId: String?) {
        autoOpenGroupId = groupId.orEmpty()
        if (autoOpenGroupId.isEmpty()) {
            store?.delete(AUTO_OPEN_GROUP_KEY)
        } else {
            store?.put(AUTO_OPEN_GROUP_KEY, autoOpenGroupId)
        }
    }

    /** The formatted scale, so "1.3" is stored instead of 1.2999999. */
    private fun steps(value: Double): Double = (value * 10).roundToInt() / 10.0

    companion object {
        const val THEME_KEY = "theme"
        const val FONT_SCALE_KEY = "fontScale"
        const val LOCAL_AUTH_KEY = "local_auth"
        const val TIME_FORMAT_KEY = "time_format"
        const val AUTO_OPEN_GROUP_KEY = "autoopengroup"
        const val LOCALE_KEY = "app_locale"

        const val H12 = "H12"
        const val H24 = "H24"

        const val DEFAULT_FONT_SCALE = 1.2
        const val MIN_FONT_SCALE = 0.7
        const val MAX_FONT_SCALE = 1.8
        const val STEP = 0.1
    }
}
