package com.traillog.core.data.repository

import androidx.datastore.core.CorruptionException
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.traillog.core.domain.repository.SettingsRepository
import com.traillog.core.domain.settings.AppSettings
import com.traillog.core.domain.settings.DistanceUnits
import com.traillog.core.domain.settings.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

class SettingsRepositoryImpl(
    private val dataStore: DataStore<Preferences>
) : SettingsRepository {

    override val settings: Flow<AppSettings> = dataStore.data
        .catch { error ->
            // CorruptionException is an IOException; either means "fall
            // back to defaults" here rather than failing every collector.
            if (error is CorruptionException || error is java.io.IOException) {
                emit(emptyPreferences())
            } else {
                throw error
            }
        }
        .map { preferences ->
            val defaults = AppSettings()
            AppSettings(
                themeMode = preferences[THEME_MODE]?.let { value ->
                    runCatching { ThemeMode.valueOf(value) }.getOrDefault(defaults.themeMode)
                } ?: defaults.themeMode,
                dynamicColor = preferences[DYNAMIC_COLOR] ?: defaults.dynamicColor,
                units = preferences[UNITS]?.let { value ->
                    runCatching { DistanceUnits.valueOf(value) }.getOrDefault(defaults.units)
                } ?: defaults.units,
                simulatorEnabled = preferences[SIMULATOR_ENABLED] ?: defaults.simulatorEnabled,
                biometricLockEnabled = preferences[BIOMETRIC_LOCK] ?: defaults.biometricLockEnabled,
                samplesSeeded = preferences[SAMPLES_SEEDED] ?: defaults.samplesSeeded
            )
        }
        .distinctUntilChanged()

    override suspend fun setThemeMode(mode: ThemeMode) {
        dataStore.edit { it[THEME_MODE] = mode.name }
    }

    override suspend fun setDynamicColor(enabled: Boolean) {
        dataStore.edit { it[DYNAMIC_COLOR] = enabled }
    }

    override suspend fun setUnits(units: DistanceUnits) {
        dataStore.edit { it[UNITS] = units.name }
    }

    override suspend fun setSimulatorEnabled(enabled: Boolean) {
        dataStore.edit { it[SIMULATOR_ENABLED] = enabled }
    }

    override suspend fun setBiometricLockEnabled(enabled: Boolean) {
        dataStore.edit { it[BIOMETRIC_LOCK] = enabled }
    }

    override suspend fun setSamplesSeeded(seeded: Boolean) {
        dataStore.edit { it[SAMPLES_SEEDED] = seeded }
    }

    private companion object {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val UNITS = stringPreferencesKey("units")
        val SIMULATOR_ENABLED = booleanPreferencesKey("simulator_enabled")
        val BIOMETRIC_LOCK = booleanPreferencesKey("biometric_lock_enabled")
        val SAMPLES_SEEDED = booleanPreferencesKey("samples_seeded")
    }
}
