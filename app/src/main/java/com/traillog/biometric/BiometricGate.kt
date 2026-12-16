package com.traillog.biometric

import android.content.Context
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

/** Whether weak biometric authentication can be offered on this device. */
fun biometricAvailability(context: Context): Int =
    BiometricManager.from(context)
        .canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK)

fun promptBiometric(
    activity: FragmentActivity,
    onSuccess: () -> Unit,
    onError: (String) -> Unit
) {
    val prompt = BiometricPrompt(
        activity,
        ContextCompat.getMainExecutor(activity),
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                onSuccess()
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                onError(errString.toString())
            }

            override fun onAuthenticationFailed() = Unit
        }
    )
    val info = BiometricPrompt.PromptInfo.Builder()
        .setTitle("Unlock TrailLog")
        .setSubtitle("Use your fingerprint or face to open your activities")
        .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK)
        .setNegativeButtonText("Cancel")
        .build()
    prompt.authenticate(info)
}

/**
 * Gates [content] behind biometric authentication when [enabled] and a
 * biometric is enrolled. When biometrics are unavailable the gate opens
 * without prompting, and the setting itself explains why.
 */
@Composable
fun BiometricGate(
    enabled: Boolean,
    activity: FragmentActivity,
    content: @Composable () -> Unit
) {
    // Saveable so rotation does not re-lock an unlocked session; the
    // ON_STOP observer below still re-locks whenever the app backgrounds.
    var unlocked by rememberSaveable(enabled) { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }
    val available = remember(activity) {
        biometricAvailability(activity) == BiometricManager.BIOMETRIC_SUCCESS
    }

    LaunchedEffect(enabled, available) {
        if (!enabled || !available) {
            unlocked = true
        }
    }

    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, enabled, available) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP && enabled && available) {
                unlocked = false
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    if (unlocked) {
        content()
    } else {
        LaunchedEffect(Unit) {
            promptBiometric(
                activity = activity,
                onSuccess = { unlocked = true },
                onError = { message -> errorText = message }
            )
        }
        Surface(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(bottom = 16.dp)
                        .background(MaterialTheme.colorScheme.primaryContainer, CircleShape)
                        .padding(18.dp).size(32.dp)
                )
                Text(
                    text = "TrailLog is locked",
                    style = MaterialTheme.typography.titleLarge
                )
                Text(
                    text = errorText ?: "Authenticate to view your activities.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 8.dp)
                )
                Button(
                    onClick = {
                        promptBiometric(
                            activity = activity,
                            onSuccess = { unlocked = true },
                            onError = { message -> errorText = message }
                        )
                    }
                ) {
                    Text("Unlock")
                }
            }
        }
    }
}
