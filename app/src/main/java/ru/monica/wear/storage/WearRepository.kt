package ru.monica.wear.storage

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import ru.monica.wear.model.*

class WearRepository(context: Context) {
    private val store=VaultStore(context)
    private val recovery=SteamRecoveryStore(context)
    private val mutex=Mutex()
    private val mutable=MutableStateFlow<WearState?>(null)
    private val gate=Any()
    @Volatile var sessionId: Long=0; private set
    val state=mutable.asStateFlow()
    suspend fun load() = mutex.withLock { val session=sessionId; withContext(Dispatchers.IO) { val loaded=store.read(); synchronized(gate) { check(session==sessionId); mutable.value=loaded } } }
    suspend fun update(expectedSession: Long=sessionId, change: (WearState)->WearState) = mutex.withLock {
        withContext(Dispatchers.IO) { synchronized(gate) { check(expectedSession==sessionId); val updated=change(requireNotNull(mutable.value)); store.write(updated); mutable.value=updated } }
    }
    fun clearMemory() { synchronized(gate) { sessionId++; mutable.value=null } }
    suspend fun clearLocalData(expectedSession: Long=sessionId) = mutex.withLock {
        withContext(Dispatchers.IO) { synchronized(gate) {
            check(expectedSession==sessionId)
            // Rotate first so an old response cannot restore cleared secrets.
            recovery.clear()
            val cleared=WearState()
            store.write(cleared)
            sessionId++
            mutable.value=cleared
        } }
    }
    suspend fun saveOtp(entry: AuthenticatorEntry) {
        ru.monica.wear.crypto.OtpGenerator.validate(entry)
        update { state ->
            val prior=state.vault.authenticators.firstOrNull { it.id==entry.id }
            state.copy(vault=state.vault.copy(authenticators=state.vault.authenticators.filterNot { it.id==entry.id }+entry),
                folderOverrides=if(prior!=null && prior.folder!=entry.folder) state.folderOverrides+(entry.id to entry.folder) else state.folderOverrides)
        }
    }
}
