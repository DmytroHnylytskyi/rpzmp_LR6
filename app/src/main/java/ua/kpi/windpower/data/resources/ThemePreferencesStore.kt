package ua.kpi.windpower.data.resources

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Постійне сховище налаштувань теми та частоти моніторингу UI (ПЗ №26).
 *
 * Зберігає вибір темної/світлої теми, акцентної палітри, щільності інтерфейсу
 * та періоду опитування ресурсів у [android.content.SharedPreferences] і передає
 * зміни кореневій композиції через [StateFlow].
 */
class ThemePreferencesStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(readPersisted())
    val settings: StateFlow<UiThemeSettings> = _settings.asStateFlow()

    fun setDarkTheme(enabled: Boolean) {
        update { it.copy(darkTheme = enabled) }
    }

    fun setAccentPalette(palette: AccentPalette) {
        update { it.copy(accentPalette = palette) }
    }

    fun setCompactMode(enabled: Boolean) {
        update { it.copy(compactMode = enabled) }
    }

    fun setPollingIntervalMs(intervalMs: Long) {
        val safe = intervalMs.coerceIn(500L, 5000L)
        update { it.copy(pollingIntervalMs = safe) }
    }

    private fun update(transform: (UiThemeSettings) -> UiThemeSettings) {
        val next = transform(_settings.value)
        _settings.value = next
        prefs.edit()
            .putBoolean(KEY_DARK_THEME, next.darkTheme)
            .putString(KEY_ACCENT, next.accentPalette.name)
            .putBoolean(KEY_COMPACT, next.compactMode)
            .putLong(KEY_POLLING_MS, next.pollingIntervalMs)
            .apply()
    }

    private fun readPersisted(): UiThemeSettings = UiThemeSettings(
        darkTheme = prefs.getBoolean(KEY_DARK_THEME, true),
        accentPalette = AccentPalette.fromWire(prefs.getString(KEY_ACCENT, AccentPalette.EMERALD_ECO.name)),
        compactMode = prefs.getBoolean(KEY_COMPACT, false),
        pollingIntervalMs = prefs.getLong(KEY_POLLING_MS, 1000L).coerceIn(500L, 5000L)
    )

    companion object {
        private const val PREFS_NAME = "aerogrid_ui_theme_prefs"
        private const val KEY_DARK_THEME = "dark_theme"
        private const val KEY_ACCENT = "accent_palette"
        private const val KEY_COMPACT = "compact_mode"
        private const val KEY_POLLING_MS = "polling_interval_ms"
    }
}
