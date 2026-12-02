package io.karelisio.wenn.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.karelisio.wenn.domain.AppMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** Thème clair/sombre (réglage par appareil). */
enum class ThemeMode(val value: String) {
    SYSTEM("system"),
    LIGHT("light"),
    DARK("dark");

    companion object {
        fun fromValue(value: String?): ThemeMode = entries.firstOrNull { it.value == value } ?: SYSTEM
    }
}

/** Mode choisi (null avant le choix) et onboarding terminé ou non. */
data class LaunchState(val mode: AppMode?, val onboardingDone: Boolean)

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

/** Réglages de l'appareil (DataStore Preferences). */
class SettingsStore(context: Context) {
    private val store = context.settingsDataStore

    private fun <T> read(transform: (Preferences) -> T): Flow<T> = store.data.map(transform).distinctUntilChanged()

    /** null tant que le mode n'a pas été choisi (premier lancement). */
    val mode: Flow<AppMode?> = read { AppMode.fromValue(it[MODE]) }
    /** Vrai une fois l'onboarding du premier lancement terminé (ou passé). */
    val onboardingDone: Flow<Boolean> = read { it[ONBOARDING_DONE] ?: false }
    /** Lu ensemble au démarrage, avant de quitter l'écran de démarrage. */
    val launchState: Flow<LaunchState> = read { LaunchState(AppMode.fromValue(it[MODE]), it[ONBOARDING_DONE] ?: false) }
    val themeMode: Flow<ThemeMode> = read { ThemeMode.fromValue(it[THEME_MODE]) }
    val uiScale: Flow<Float> = read { prefs -> prefs[UI_SCALE]?.takeIf { it in UI_SCALES } ?: DEFAULT_UI_SCALE }
    val notificationsDaysBefore: Flow<Int> = read { it[NOTIFICATIONS_DAYS_BEFORE] ?: DEFAULT_NOTIFICATIONS_DAYS_BEFORE }
    val reminderEnabled: Flow<Boolean> = read { it[REMINDER_ENABLED] ?: false }
    /** Dernière vérification réussie des mises à jour (ms epoch, 0 = jamais). */
    val lastUpdateCheck: Flow<Long> = read { it[LAST_UPDATE_CHECK] ?: 0L }

    suspend fun setMode(mode: AppMode?) {
        store.edit { if (mode == null) it.remove(MODE) else it[MODE] = mode.value }
    }

    suspend fun setOnboardingDone(done: Boolean) {
        store.edit { it[ONBOARDING_DONE] = done }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        store.edit { it[THEME_MODE] = mode.value }
    }

    suspend fun setUiScale(scale: Float) {
        require(scale in UI_SCALES) { "Taille d'affichage inconnue" }
        store.edit { it[UI_SCALE] = scale }
    }

    suspend fun setNotificationsDaysBefore(days: Int) {
        store.edit { it[NOTIFICATIONS_DAYS_BEFORE] = days }
    }

    suspend fun setReminderEnabled(enabled: Boolean) {
        store.edit { it[REMINDER_ENABLED] = enabled }
    }

    suspend fun setLastUpdateCheck(timeMillis: Long) {
        store.edit { it[LAST_UPDATE_CHECK] = timeMillis }
    }

    companion object {
        val UI_SCALES = listOf(0.85f, 1f, 1.15f, 1.3f)
        const val DEFAULT_UI_SCALE = 1f
        const val DEFAULT_NOTIFICATIONS_DAYS_BEFORE = 2

        private val MODE = stringPreferencesKey("mode")
        private val THEME_MODE = stringPreferencesKey("theme_mode")
        private val UI_SCALE = floatPreferencesKey("ui_scale")
        private val NOTIFICATIONS_DAYS_BEFORE = intPreferencesKey("notifications_days_before")
        private val REMINDER_ENABLED = booleanPreferencesKey("reminder_enabled")
        private val LAST_UPDATE_CHECK = longPreferencesKey("last_update_check")
        private val ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
    }
}
