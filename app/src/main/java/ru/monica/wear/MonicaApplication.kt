package ru.monica.wear

import android.app.Application
import androidx.lifecycle.*
import ru.monica.wear.storage.WearRepository
import ru.monica.wear.sync.WearLanSync
import ru.monica.wear.steam.SteamController
import android.app.KeyguardManager
import android.content.*
import android.os.Handler
import android.os.Looper

class MonicaApplication : Application(), DefaultLifecycleObserver {
    private val handler=Handler(Looper.getMainLooper())
    private val credentialTimeout=Runnable { credentialActive=false; lock() }
    var credentialActive=false
        set(value) { field=value; handler.removeCallbacks(credentialTimeout); if(value) handler.postDelayed(credentialTimeout,120_000) }
    private var documentActive=false
    private val documentTimeout=Runnable { documentActive=false; lock() }
    private val graceLockRunnable=Runnable { lock() }
    fun beginDocumentInteraction() { documentActive=true; handler.removeCallbacks(documentTimeout); handler.postDelayed(documentTimeout,120_000) }
    fun endDocumentInteraction() { documentActive=false; handler.removeCallbacks(documentTimeout) }
    private fun scheduleOrLock() {
        if(credentialActive || documentActive) return
        val graceSeconds=(repository.state.value?.autoLockSeconds ?: 0).coerceIn(0,300)
        handler.removeCallbacks(graceLockRunnable)
        if(graceSeconds<=0) lock()
        else handler.postDelayed(graceLockRunnable,graceSeconds*1000L)
    }
    lateinit var repository: WearRepository; private set
    lateinit var sync: WearLanSync; private set
    lateinit var steam: SteamController; private set
    lateinit var steamRecovery: ru.monica.wear.storage.SteamRecoveryStore; private set
    override fun onCreate() {
        super<Application>.onCreate()
        repository=WearRepository(this); sync=WearLanSync(this,repository); steam=SteamController(repository)
        steamRecovery=ru.monica.wear.storage.SteamRecoveryStore(this)
        ProcessLifecycleOwner.get().lifecycle.addObserver(this)
        val screenLock=object: BroadcastReceiver() { override fun onReceive(context: Context, intent: Intent) { scheduleOrLock() } }
        if(android.os.Build.VERSION.SDK_INT>=33) registerReceiver(screenLock,IntentFilter(Intent.ACTION_SCREEN_OFF),Context.RECEIVER_NOT_EXPORTED)
        else registerReceiver(screenLock,IntentFilter(Intent.ACTION_SCREEN_OFF))
    }
    override fun onStart(owner: LifecycleOwner) {
        handler.removeCallbacks(graceLockRunnable)
        if(getSystemService(KeyguardManager::class.java).isDeviceLocked) lock()
    }
    override fun onStop(owner: LifecycleOwner) { scheduleOrLock() }
    fun lock() { handler.removeCallbacks(graceLockRunnable); credentialActive=false; endDocumentInteraction(); sync.cancel(); repository.clearMemory() }
}
