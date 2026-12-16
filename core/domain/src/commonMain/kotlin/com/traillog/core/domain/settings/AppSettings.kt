package com.traillog.core.domain.settings

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK
}

enum class DistanceUnits {
    METRIC,
    IMPERIAL
}

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    /** Use Android dynamic color when the device supports it. */
    val dynamicColor: Boolean = false,
    val units: DistanceUnits = DistanceUnits.METRIC,
    /**
     * Developer convenience for emulator demos: synthesizes track points when
     * no real GPS movement is available. Visible in the UI whenever it is on.
     */
    val simulatorEnabled: Boolean = false,
    val biometricLockEnabled: Boolean = false,
    /** True once first-run sample activities were seeded (even if later deleted). */
    val samplesSeeded: Boolean = false
)
