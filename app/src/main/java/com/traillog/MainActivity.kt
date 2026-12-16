package com.traillog

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Log
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.core.net.toUri
import androidx.core.view.WindowCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.traillog.biometric.BiometricGate
import com.traillog.core.domain.repository.SettingsRepository
import com.traillog.core.domain.settings.AppSettings
import com.traillog.ui.navigation.TrailLogNav
import com.traillog.ui.theme.TrailLogTheme
import com.traillog.ui.theme.resolveDarkTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import org.koin.android.ext.android.inject

class MainActivity : FragmentActivity() {

    private val settingsRepository: SettingsRepository by inject()

    private val deepLinkState = MutableStateFlow<Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        deepLinkState.value = resolveDeepLink(intent)
        // Consume the intent so rotation does not replay the deep link.
        setIntent(Intent())
        setContent {
            // Remembered so the catch operator is not re-applied on every
            // recomposition. Never strand the user on the blank loading
            // surface: fall back to defaults and let the app run.
            val settingsFlow = remember {
                settingsRepository.settings.catch { error ->
                    Log.e("TrailLog", "Settings failed to load; using defaults", error)
                    emit(AppSettings())
                }
            }
            val settingsState =
                settingsFlow.collectAsStateWithLifecycle(
                    initialValue = null as AppSettings?
                )
            val settings = settingsState.value
            if (settings == null) {
                // Wait for DataStore so the biometric gate never flashes
                // unlocked content on cold start.
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {}
                return@setContent
            }
            TrailLogTheme(
                themeMode = settings.themeMode,
                dynamicColor = settings.dynamicColor
            ) {
                val dark = resolveDarkTheme(settings.themeMode)
                SideEffect {
                    WindowCompat.getInsetsController(window, window.decorView).apply {
                        isAppearanceLightStatusBars = !dark
                        isAppearanceLightNavigationBars = !dark
                    }
                }
                // Paint behind the system bars. The navigation bar or scaffold
                // consumes the bottom inset, including when the IME is open.
                Surface(modifier = Modifier.fillMaxSize()) {
                    Box(
                        Modifier.windowInsetsPadding(
                            WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
                        )
                    ) {
                        BiometricGate(
                            enabled = settings.biometricLockEnabled,
                            activity = this@MainActivity
                        ) {
                            TrailLogNav(
                                deepLinkUri = deepLinkState,
                                onDeepLinkConsumed = { deepLinkState.value = null }
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        deepLinkState.value = resolveDeepLink(intent)
        setIntent(Intent())
    }

    private fun resolveDeepLink(intent: Intent?): Uri? {
        if (intent == null) return null
        val fromWidget = intent.getStringExtra("deep_link")?.let { it.toUri() }
        if (fromWidget != null) return fromWidget
        val data = intent.data ?: return null
        return if (data.scheme == "traillog") data else null
    }
}
