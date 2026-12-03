package ru.monica.wear.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException

enum class UnlockPhase {
    Idle, Verifying, Opening, Cancelled, VerificationFailed, ReadFailed;
    val busy get()=this==Verifying || this==Opening
}

/** The only route to loading the vault is an accepted system credential result. */
class AppUnlockFlow(private val verify: suspend () -> Boolean, private val open: suspend () -> Unit) {
    var phase by mutableStateOf(UnlockPhase.Idle)
        private set

    suspend fun unlock() {
        if(phase.busy) return
        phase=UnlockPhase.Verifying
        try {
            val accepted=try { verify() }
                catch(cancel: CancellationException) { throw cancel }
                catch(_: Exception) { phase=UnlockPhase.VerificationFailed; return }
            if(!accepted) { phase=UnlockPhase.Cancelled; return }
            phase=UnlockPhase.Opening
            try { open(); phase=UnlockPhase.Idle }
            catch(cancel: CancellationException) { throw cancel }
            catch(_: Exception) { phase=UnlockPhase.ReadFailed }
        } catch(cancel: CancellationException) {
            phase=UnlockPhase.Idle
            throw cancel
        }
    }
}
