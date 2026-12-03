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
    fun beginDocumentInteraction() { documentActive=true; handler.removeCallbacks(documentTimeout); handler.postDelayed(documentTimeout,120_000) }
    fun endDocumentInteraction() { documentActive=false; handler.removeCallbacks(documentTimeout) }
    lateinit var repository: WearRepository; private set
    lateinit var sync: WearLanSync; private set
    lateinit var steam: SteamController; private set
    lateinit var steamRecovery: ru.monica.wear.storage.SteamRecoveryStore; private set
    override fun onCreate() {
        super<Application>.onCreate()
        repository=WearRepository(this); sync=WearLanSync(this,repository); steam=SteamController(repository)
        steamRecovery=ru.monica.wear.storage.SteamRecoveryStore(this)
        ProcessLifecycleOwner.get().lifecycle.addObserver(this)
        val screenLock=object: BroadcastReceiver() { override fun onReceive(context: Context, intent: Intent) { lock() } }
        if(android.os.Build.VERSION.SDK_INT>=33) registerReceiver(screenLock,IntentFilter(Intent.ACTION_SCREEN_OFF),Context.RECEIVER_NOT_EXPORTED)
        else registerReceiver(screenLock,IntentFilter(Intent.ACTION_SCREEN_OFF))
    }
    override fun onStart(owner: LifecycleOwner) { if(getSystemService(KeyguardManager::class.java).isDeviceLocked) lock() }
    override fun onStop(owner: LifecycleOwner) { if(!credentialActive && !documentActive) lock() }
    fun lock() { credentialActive=false; endDocumentInteraction(); sync.cancel(); repository.clearMemory() }
}
