package ru.monica.wear

import android.app.Activity
import android.app.KeyguardManager
import android.content.Intent
import android.hardware.biometrics.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import android.hardware.biometrics.BiometricPrompt
import android.os.Bundle
import android.os.CancellationSignal
import android.provider.Settings
import android.util.Log
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import java.util.UUID
import ru.monica.wear.ui.*
import androidx.wear.compose.material3.*

class MainActivity : ComponentActivity() {
    private var deviceSecure by mutableStateOf(false)
    @Suppress("DEPRECATION") // Wear settings can provide a PIN screen even without BiometricPrompt support.
    private suspend fun verify(): Boolean {
        val app = application as MonicaApplication
        if (app.credential != null) return false
        val keyguard = getSystemService(KeyguardManager::class.java)
        val pending = WatchCredential()
        // A late activity result must never complete a subsequent attempt.
        val launcher = activityResultRegistry.register(
            UUID.randomUUID().toString(), ActivityResultContracts.StartActivityForResult()
        ) { pending.finish(it.resultCode == Activity.RESULT_OK) }
        val signal = CancellationSignal()
        val description = getString(R.string.watch_verify_lock)
        app.credential = pending
        try {
            val accepted = pending.verify(
                isSecure = { keyguard.isDeviceSecure },
                launchConfirmation = {
                    val request = keyguard.createConfirmDeviceCredentialIntent("Monica Wear", description)
                    if (request != null) launcher.launch(request)
                    request != null
                },
                launchPrompt = { cause ->
                    val reason = cause?.javaClass?.simpleName ?: "missing intent"
                    Log.w("WatchCredential", "System confirmation unavailable ($reason), requesting device credential")
                    requestCredentialPrompt(pending, signal)
                },
            )
            return accepted && app.credential === pending && !keyguard.isDeviceLocked
        } finally {
            if (app.credential === pending) app.credential = null
            launcher.unregister()
            signal.cancel()
        }
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app=application as MonicaApplication
        setContent {
            val state by app.repository.state.collectAsState()
            LaunchedEffect(state?.allowScreenshots) {
                if (state?.allowScreenshots == false) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
            val unlockFlow=remember {
                AppUnlockFlow(::verify) {
                    app.repository.load()
                    window.decorView.performHapticFeedback(android.view.HapticFeedbackConstants.CONFIRM)
                }
            }
            var autoPrompted by remember { mutableStateOf(false) }
            LaunchedEffect(state == null, deviceSecure) {
                if (state != null) {
                    autoPrompted = false
                } else if (deviceSecure && !autoPrompted && unlockFlow.phase == UnlockPhase.Idle) {
                    autoPrompted = true
                    unlockFlow.unlock()
                }
            }
            MonicaWearTheme { AppScaffold {
                if(state==null) LockScreen(deviceSecure,unlockFlow.phase,
                    onUnlock={ lifecycleScope.launch { unlockFlow.unlock() } },
                    onSetUpLock={ startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS)) }
                ) else WearApp(requireNotNull(state),app.repository,app.sync,app.steam,::verify,app::lock)
            } }
        }
    }
    override fun onResume() {
        super.onResume()
        deviceSecure=getSystemService(KeyguardManager::class.java).isDeviceSecure
    }
}

internal fun Activity.requestCredentialPrompt(pending: WatchCredential, signal: CancellationSignal) {
    val prompt = BiometricPrompt.Builder(this)
        .setTitle("Monica Wear")
        .setDescription(getString(R.string.watch_verify_lock))
        .setAllowedAuthenticators(DEVICE_CREDENTIAL)
        .build()
    prompt.authenticate(signal, mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
            pending.finish(result.authenticationType == BiometricPrompt.AUTHENTICATION_RESULT_TYPE_DEVICE_CREDENTIAL)
        }

        override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
            when (errorCode) {
                BiometricPrompt.BIOMETRIC_ERROR_CANCELED,
                BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED -> pending.finish(false)
                else -> {
                    Log.w("WatchCredential", "Device credential error $errorCode")
                    pending.fail(errorCode)
                }
            }
        }
    })
}
