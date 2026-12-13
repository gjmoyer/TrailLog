package com.traillog.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.traillog.core.domain.repository.SettingsRepository
import com.traillog.core.domain.settings.AppSettings
import com.traillog.core.domain.settings.DistanceUnits
import com.traillog.core.domain.settings.ThemeMode
import com.traillog.health.HealthGateway
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(
    private val settingsRepository: SettingsRepository,
    val healthGateway: HealthGateway,
    private val appContext: android.content.Context
) : ViewModel() {

    val settings: StateFlow<AppSettings> = settingsRepository.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())

    private val _healthState = kotlinx.coroutines.flow.MutableStateFlow(HealthUiState())
    val healthState: StateFlow<HealthUiState> = _healthState

    init {
        refreshHealth()
    }

    fun refreshHealth() {
        viewModelScope.launch {
            val available = healthGateway.isAvailable()
            val granted = if (available) healthGateway.hasWorkoutPermissions() else false
            val steps = if (granted) healthGateway.todaySteps() else null
            _healthState.value = HealthUiState(
                available = available,
                granted = granted,
                stepsToday = steps,
                checked = true
            )
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { settingsRepository.setThemeMode(mode) }
    }

    fun setDynamicColor(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setDynamicColor(enabled) }
    }

    fun setUnits(units: DistanceUnits) {
        viewModelScope.launch {
            settingsRepository.setUnits(units)
            // The widget snapshot stores a formatted distance; re-format
            // it from the stored metres so it follows the units setting.
            runCatching {
                com.traillog.widget.WidgetStateStore.refreshDistanceText(appContext, units)
            }
        }
    }

    fun setSimulatorEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setSimulatorEnabled(enabled) }
    }

    fun setBiometricLock(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setBiometricLockEnabled(enabled) }
    }
}
