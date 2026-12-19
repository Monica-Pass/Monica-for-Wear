package ru.monica.wear

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred

/** A single system challenge. Only failure to launch can select the other system UI. */
internal class WatchCredential {
    private val result = CompletableDeferred<Boolean>()

    fun finish(accepted: Boolean) { result.complete(accepted) }
    fun fail(code: Int) { result.completeExceptionally(IllegalStateException("Device credential error $code")) }

    suspend fun verify(
        isSecure: () -> Boolean,
        launchConfirmation: () -> Boolean,
        launchPrompt: (RuntimeException?) -> Unit,
    ): Boolean {
        if (!isSecure()) return false
        var failure: RuntimeException? = null
        val launched = try {
            launchConfirmation()
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: RuntimeException) {
            failure = error
            false
        }
        if (!launched && result.isActive) {
            if (!isSecure()) return false
            launchPrompt(failure)
        }
        return result.await() && isSecure()
    }
}
