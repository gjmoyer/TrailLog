package com.traillog

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.core.net.toUri
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.traillog.biometric.BiometricGate
import androidx.compose.foundation.layout.safeDrawingPadding
import com.traillog.core.domain.repository.SettingsRepository
import com.traillog.core.domain.settings.AppSettings
import com.traillog.ui.navigation.TrailLogNav
import com.traillog.ui.theme.TrailLogTheme
import kotlinx.coroutines.flow.MutableStateFlow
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
            val settingsState =
                settingsRepository.settings.collectAsStateWithLifecycle(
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
                Surface(modifier = Modifier.fillMaxSize().safeDrawingPadding()) {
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
