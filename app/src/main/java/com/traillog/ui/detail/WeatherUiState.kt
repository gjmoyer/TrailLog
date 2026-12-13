package com.traillog.ui.detail

import com.traillog.core.domain.model.Weather

sealed interface WeatherUiState {
    data object Loading : WeatherUiState
    data class Ready(val weather: Weather) : WeatherUiState
    data class Failed(val message: String) : WeatherUiState
}
