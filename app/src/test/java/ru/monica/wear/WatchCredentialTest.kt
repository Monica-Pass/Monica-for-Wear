package ru.monica.wear

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import ru.monica.wear.ui.AppUnlockFlow
import ru.monica.wear.ui.UnlockPhase

class WatchCredentialTest {
    @Test fun unavailableConfirmationCanUseSystemPrompt() = runBlocking {
        for (launch in listOf<() -> Boolean>({ false }, { throw SecurityException() }, { error("missing activity") })) {
            val request = WatchCredential()
            assertTrue(request.verify({ true }, launch) { request.finish(true) })
        }
    }

    @Test fun activityResultIsFinalEvenOnCancellation() = runBlocking {
        for (accepted in listOf(true, false)) {
            val request = WatchCredential()
            val result = request.verify({ true }, { request.finish(accepted); true }) { fail("second prompt") }
            assertEquals(accepted, result)
        }
    }

    @Test(expected = CancellationException::class)
    fun lifecycleCancellationDoesNotLaunchPrompt() = runBlocking<Unit> {
        WatchCredential().verify({ true }, { throw CancellationException() }) { fail("second prompt") }
    }

    @Test fun missingOrRemovedLockPreventsAcceptance() = runBlocking {
        assertFalse(WatchCredential().verify({ false }, { error("unexpected launch") }) { fail() })
        var secure = true
        assertFalse(WatchCredential().verify({ secure }, { secure = false; false }) { fail() })
        secure = true
        val request = WatchCredential()
        assertFalse(request.verify({ secure }, { false }) { secure = false; request.finish(true) })
    }

    @Test fun timeoutAndLateSuccessCannotOpenDataOrCompleteRetry() = runBlocking {
        val expired = WatchCredential()
        assertFalse(expired.verify({ true }, { false }) { expired.finish(false); expired.finish(true) })
        val retry = WatchCredential()
        assertFalse(retry.verify({ true }, { false }) { expired.finish(true); retry.finish(false) })
    }

    @Test fun promptFailureKeepsVaultClosedAndAllowsRetry() = runBlocking {
        var opens = 0
        var attempts = 0
        val flow = AppUnlockFlow({
            val request = WatchCredential()
            request.verify({ true }, { false }) {
                if (attempts++ == 0) request.fail(12) else request.finish(true)
            }
        }, { opens++ })
        flow.unlock()
        assertEquals(0, opens)
        assertEquals(UnlockPhase.VerificationFailed, flow.phase)
        flow.unlock()
        assertEquals(1, opens)
    }
}
