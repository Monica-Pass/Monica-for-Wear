package ru.monica.wear

import android.app.Activity
import android.app.KeyguardManager
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import ru.monica.wear.ui.*
import androidx.wear.compose.material3.*

class MainActivity : ComponentActivity() {
    private var deviceSecure by mutableStateOf(false)
    private var credential: CompletableDeferred<Boolean>?=null
    private val credentialLauncher=registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result -> credential?.complete(result.resultCode==Activity.RESULT_OK); credential=null }
    private suspend fun verify(): Boolean {
        val keyguard=getSystemService(KeyguardManager::class.java)
        if(!keyguard.isDeviceSecure) return false
        val request=keyguard.createConfirmDeviceCredentialIntent("Monica Wear",words("验证设备锁以继续","Verify your device lock to continue")) ?: return false
        val pending=CompletableDeferred<Boolean>(); credential=pending
        val app=application as MonicaApplication
        app.credentialActive=true
        try { credentialLauncher.launch(request); return pending.await() }
        finally { app.credentialActive=false }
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
    override fun onDestroy() { credential?.cancel(); super.onDestroy() }
}
