package purpl.schlong.ui.util

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

sealed class StrongAuthAvailability {
    data object Available : StrongAuthAvailability()
    data class Unavailable(val reason: String) : StrongAuthAvailability()
}

/**
 * Verifies whether the device supports and has enabled strong authentication
 * (Class 3 biometric or secure screen lock credential backed by device encryption).
 * Weak (Class 2) biometrics alone do not qualify.
 */
fun checkStrongScreenLockAvailability(context: Context): StrongAuthAvailability {
    val keyguard = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        ?: return StrongAuthAvailability.Unavailable("This device does not support screen lock authentication.")

    if (!keyguard.isDeviceSecure) {
        return StrongAuthAvailability.Unavailable(
            "Set up a secure screen lock (PIN, pattern, password, or strong biometric) in Android settings first."
        )
    }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        val authenticators =
            BiometricManager.Authenticators.BIOMETRIC_STRONG or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL
        return when (BiometricManager.from(context).canAuthenticate(authenticators)) {
            BiometricManager.BIOMETRIC_SUCCESS -> StrongAuthAvailability.Available
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> StrongAuthAvailability.Unavailable(
                "No strong biometric or secure screen lock is enrolled in Android settings."
            )
            BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE,
            BiometricManager.BIOMETRIC_ERROR_UNSUPPORTED -> StrongAuthAvailability.Unavailable(
                "This device does not support strong biometric or hardware-backed screen lock authentication."
            )
            BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE -> StrongAuthAvailability.Unavailable(
                "Security hardware is currently unavailable. Try again shortly."
            )
            BiometricManager.BIOMETRIC_ERROR_SECURITY_UPDATE_REQUIRED -> StrongAuthAvailability.Unavailable(
                "A system security update is required before strong authentication can be enabled."
            )
            else -> StrongAuthAvailability.Unavailable(
                "Strong authentication is not available on this device."
            )
        }
    }

    return StrongAuthAvailability.Available
}

/**
 * Callback interface returned by [rememberScreenLockRequester] to gate
 * sensitive UI actions (revealing PIN codes, copying hidden PINs, showing
 * the bridge bearer token, or disabling secret lock protection) behind
 * strong biometric or secure device credential authentication.
 */
class ScreenLockRequester internal constructor(
    private val launch: (title: String, subtitle: String, onSuccess: () -> Unit, onFailure: (String) -> Unit) -> Unit,
) {
    fun requireAuth(
        title: String,
        subtitle: String,
        onSuccess: () -> Unit,
        onFailure: (String) -> Unit = {},
    ) = launch(title, subtitle, onSuccess, onFailure)
}

@Composable
fun rememberScreenLockRequester(): ScreenLockRequester {
    val context = LocalContext.current
    var pendingLegacySuccess by remember { mutableStateOf<(() -> Unit)?>(null) }
    var pendingLegacyFailure by remember { mutableStateOf<((String) -> Unit)?>(null) }

    val legacyConfirmLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val onSuccess = pendingLegacySuccess
        val onFailure = pendingLegacyFailure
        pendingLegacySuccess = null
        pendingLegacyFailure = null
        if (result.resultCode == Activity.RESULT_OK) {
            onSuccess?.invoke()
        } else {
            onFailure?.invoke("Authentication canceled")
        }
    }

    return remember(context, legacyConfirmLauncher) {
        ScreenLockRequester { title, subtitle, onSuccess, onFailure ->
            val activity = context.findFragmentActivity()
            if (activity == null) {
                onFailure("Unable to open screen lock prompt.")
                return@ScreenLockRequester
            }

            when (val availability = checkStrongScreenLockAvailability(activity)) {
                is StrongAuthAvailability.Unavailable -> {
                    onFailure(availability.reason)
                    return@ScreenLockRequester
                }
                StrongAuthAvailability.Available -> Unit
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val authenticators =
                    BiometricManager.Authenticators.BIOMETRIC_STRONG or
                        BiometricManager.Authenticators.DEVICE_CREDENTIAL

                val prompt = BiometricPrompt(
                    activity,
                    ContextCompat.getMainExecutor(activity),
                    object : BiometricPrompt.AuthenticationCallback() {
                        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                            onSuccess()
                        }

                        override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                            if (
                                errorCode != BiometricPrompt.ERROR_USER_CANCELED &&
                                errorCode != BiometricPrompt.ERROR_NEGATIVE_BUTTON &&
                                errorCode != BiometricPrompt.ERROR_CANCELED
                            ) {
                                onFailure(errString.toString().ifBlank { "Authentication failed" })
                            }
                        }
                    },
                )

                val promptInfo = BiometricPrompt.PromptInfo.Builder()
                    .setTitle(title)
                    .setSubtitle(subtitle)
                    .setAllowedAuthenticators(authenticators)
                    .build()

                prompt.authenticate(promptInfo)
            } else {
                // API 24-29 fallback: native system confirm device credential intent
                val keyguard = activity.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
                @Suppress("DEPRECATION")
                val intent = keyguard?.createConfirmDeviceCredentialIntent(title, subtitle)
                if (intent == null) {
                    onFailure("Set up a secure screen lock in Android settings to reveal this.")
                    return@ScreenLockRequester
                }
                pendingLegacySuccess = onSuccess
                pendingLegacyFailure = onFailure
                legacyConfirmLauncher.launch(intent)
            }
        }
    }
}

private tailrec fun Context.findFragmentActivity(): FragmentActivity? = when (this) {
    is FragmentActivity -> this
    is ContextWrapper -> baseContext.findFragmentActivity()
    else -> null
}
