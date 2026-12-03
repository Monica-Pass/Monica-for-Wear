package ru.monica.wear

import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import ru.monica.wear.ui.AppUnlockFlow
import ru.monica.wear.ui.UnlockPhase

class AppUnlockFlowTest {
    @Test fun cancellationNeverLoadsData()=runBlocking {
        var opens=0
        val flow=AppUnlockFlow({false},{opens++})
        flow.unlock()
        assertEquals(0,opens); assertEquals(UnlockPhase.Cancelled,flow.phase)
    }
    @Test fun repeatedTapsCannotStartAnotherVerificationOrRead()=runBlocking {
        val credential=CompletableDeferred<Boolean>(); val load=CompletableDeferred<Unit>()
        var verifies=0; var opens=0
        val flow=AppUnlockFlow({verifies++; credential.await()},{opens++; load.await()})
        val first=launch(start=CoroutineStart.UNDISPATCHED) { flow.unlock() }
        assertEquals(UnlockPhase.Verifying,flow.phase)
        flow.unlock(); assertEquals(1,verifies); assertEquals(0,opens)
        credential.complete(true); yield()
        assertEquals(UnlockPhase.Opening,flow.phase)
        flow.unlock(); assertEquals(1,verifies); assertEquals(1,opens)
        load.complete(Unit); first.join()
        assertEquals(UnlockPhase.Idle,flow.phase)
    }
    @Test fun failedSystemVerificationCannotLoadAndCanRetry()=runBlocking {
        var attempts=0; var opens=0
        val flow=AppUnlockFlow({if(attempts++==0) error("system unavailable"); true},{opens++})
        flow.unlock()
        assertEquals(UnlockPhase.VerificationFailed,flow.phase); assertEquals(0,opens)
        flow.unlock()
        assertEquals(UnlockPhase.Idle,flow.phase); assertEquals(1,opens)
    }
    @Test fun failedReadRequiresFreshVerificationOnRetry()=runBlocking {
        var verifies=0; var opens=0
        val flow=AppUnlockFlow({verifies++; true},{if(opens++==0) error("read failed")})
        flow.unlock(); assertEquals(UnlockPhase.ReadFailed,flow.phase)
        flow.unlock()
        assertEquals(2,verifies); assertEquals(2,opens); assertEquals(UnlockPhase.Idle,flow.phase)
    }
    @Test fun lifecycleCancellationNeverContinuesToLoad()=runBlocking {
        var opens=0
        val flow=AppUnlockFlow({awaitCancellation()},{opens++})
        val job=launch(start=CoroutineStart.UNDISPATCHED) { flow.unlock() }
        job.cancelAndJoin()
        assertEquals(UnlockPhase.Idle,flow.phase); assertEquals(0,opens)
    }
}
