package ru.monica.wear

import android.content.ContextWrapper
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.*
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import ru.monica.wear.steam.network.SteamProtoWriter
import ru.monica.wear.steam.service.*
import ru.monica.wear.steam.service.SteamLoginImportService.LoginResult
import ru.monica.wear.storage.*
import ru.monica.wear.utils.StringResolver
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.CopyOnWriteArrayList

class SteamRecoveryTest {
    private val context get()=InstrumentationRegistry.getInstrumentation().targetContext
    private fun record(kind: SteamEnrollmentKind=SteamEnrollmentKind.Activation)=SteamEnrollmentRecovery(
        steamId="76561198000000000",userName="synthetic",kind=kind,deviceId="android:synthetic",
        guardJson="""{"steamid":"76561198000000000","account_name":"synthetic","shared_secret":"MTIzNDU2Nzg5MDEyMzQ1Njc4OTA=","serial_number":"42","revocation_code":"R12345"}""",
        accessToken="synthetic-access",refreshToken="synthetic-refresh")
    private fun isolated(root: File)=object: ContextWrapper(context) { override fun getNoBackupFilesDir()=root.apply { mkdirs() } }
    private val strings=object: StringResolver { override fun get(resourceId: Int,vararg arguments: Any)=context.getString(resourceId,*arguments) }
    private inline fun fixture(block: (File,SteamRecoveryStore,WearRepository)->Unit) {
        val root=File(context.cacheDir,"recovery-${java.util.UUID.randomUUID()}")
        try { block(root,SteamRecoveryStore(isolated(root)),WearRepository(isolated(root))) }
        finally { root.deleteRecursively() }
    }
    @Test fun encryptedJournalSurvivesReloadAndPreservesCorruption()=fixture { root,store,_ ->
        val epoch=store.begin(); val pending=record(); store.save(epoch,pending)
        assertEquals(listOf(pending),SteamRecoveryStore(isolated(root)).read().entries)
        val ready=pending.copy(stage=SteamEnrollmentStage.Ready)
        store.save(epoch,ready); store.save(epoch,pending)
        assertEquals(ready,store.read().entries.single())
        val file=File(root,"steam-recovery.v1"); val bytes=file.readBytes()
        assertFalse(bytes.toString(Charsets.UTF_8).contains("synthetic-access"))
        assertFalse(bytes.toString(Charsets.UTF_8).contains("R12345"))
        bytes[bytes.lastIndex]=(bytes.last().toInt() xor 1).toByte(); file.writeBytes(bytes)
        assertTrue(runCatching { store.read() }.exceptionOrNull() is VaultUnavailableException)
        assertArrayEquals(bytes,file.readBytes())
    }
    @Test fun cancelledActivationStillCheckpointsAndRecoversIdempotently()=fixture { _,store,repo -> runBlocking {
        repo.load(); val epoch=store.begin(); val pending=record(); store.save(epoch,pending)
        val entered=CountDownLatch(1); val release=CountDownLatch(1); val paths=CopyOnWriteArrayList<String>()
        val client=OkHttpClient.Builder().addInterceptor { chain ->
            paths+=chain.request().url.encodedPath; entered.countDown()
            check(release.await(10,TimeUnit.SECONDS))
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("Synthetic")
                .body(SteamProtoWriter().apply { writeBool(1,true) }.toByteArray().toResponseBody("application/octet-stream".toMediaType())).build()
        }.build()
        try {
            val service=SteamLoginImportService(strings,client,recoveryCheckpoint={ store.save(epoch,it) })
            val challenge=service.resumeEnrollment(pending) as LoginResult.ChallengeRequired
            val task=launch(Dispatchers.Default) { service.submitSteamGuardCode(challenge.pendingSessionId,"12345",challenge.challenges.single().confirmationType) }
            assertTrue(entered.await(10,TimeUnit.SECONDS)); task.cancel(); repo.clearMemory(); release.countDown(); task.join()
            assertTrue(task.isCancelled)
            val recovered=store.read().entries.single(); assertEquals(SteamEnrollmentStage.Ready,recovered.stage)
            assertEquals(listOf("/ITwoFactorService/FinalizeAddAuthenticator/v1/"),paths.toList())
            repo.load(); SteamLoginSaver.save(repo,recovered.readyResult())
            val saved=repo.state.value!!.vault.steamAccounts.single()
            SteamLoginSaver.save(repo,recovered.readyResult()); repo.clearMemory(); repo.load()
            assertEquals(saved.id,repo.state.value!!.vault.steamAccounts.single().id)
            assertEquals("R12345",repo.state.value!!.vault.steamAccounts.single().revocationCode)
            store.remove(epoch,recovered.id); assertTrue(store.read().entries.isEmpty())
            assertTrue(runCatching { store.save(epoch,recovered) }.isFailure)
            assertTrue(store.read().entries.isEmpty())
        } finally { release.countDown(); client.connectionPool.evictAll(); client.dispatcher.executorService.shutdown() }
    } }
    @Test fun explicitClearRejectsAnInFlightResponse()=fixture { _,store,repo -> runBlocking {
        repo.load(); val epoch=store.begin(); val pending=record(); store.save(epoch,pending)
        val entered=CountDownLatch(1); val release=CountDownLatch(1)
        val client=OkHttpClient.Builder().addInterceptor { chain ->
            entered.countDown(); check(release.await(10,TimeUnit.SECONDS))
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("Synthetic")
                .body(SteamProtoWriter().apply { writeBool(1,true) }.toByteArray().toResponseBody(null)).build()
        }.build()
        try {
            val service=SteamLoginImportService(strings,client,recoveryCheckpoint={ store.save(epoch,it) })
            val challenge=service.resumeEnrollment(pending) as LoginResult.ChallengeRequired
            val task=async(Dispatchers.Default) { service.submitSteamGuardCode(challenge.pendingSessionId,"12345",challenge.challenges.single().confirmationType) }
            assertTrue(entered.await(10,TimeUnit.SECONDS)); repo.clearLocalData(); release.countDown()
            assertTrue(task.await() is LoginResult.Failure)
            assertNotEquals(epoch,store.read().epoch); assertTrue(store.read().entries.isEmpty())
            assertTrue(repo.state.value!!.vault.steamAccounts.isEmpty())
        } finally { release.countDown(); client.connectionPool.evictAll(); client.dispatcher.executorService.shutdown() }
    } }
    @Test fun lostTransferResponseDoesNotRefreshAndRetry()=fixture { _,store,_ -> runBlocking {
        val epoch=store.begin(); val pending=record(SteamEnrollmentKind.Transfer).copy(guardJson="")
        store.save(epoch,pending); val paths=mutableListOf<String>()
        val client=OkHttpClient.Builder().addInterceptor { chain ->
            paths+=chain.request().url.encodedPath
            throw java.io.IOException("Synthetic response lost after server execution")
        }.build()
        try {
            val service=SteamLoginImportService(strings,client,recoveryCheckpoint={ store.save(epoch,it) })
            val challenge=service.resumeEnrollment(pending) as LoginResult.ChallengeRequired
            assertTrue(service.submitSteamGuardCode(challenge.pendingSessionId,"12345",challenge.challenges.single().confirmationType) is LoginResult.Failure)
            assertEquals(listOf("/ITwoFactorService/RemoveAuthenticatorViaChallengeContinue/v1/"),paths)
            assertEquals(pending,store.read().entries.single())
        } finally { client.connectionPool.evictAll(); client.dispatcher.executorService.shutdown() }
    } }
    @Test fun newActivationCheckpointsBeforeCancelledQrFlowReturns()=fixture { _,store,_ -> runBlocking {
        val epoch=store.begin(); val entered=CountDownLatch(1); val release=CountDownLatch(1)
        val paths=CopyOnWriteArrayList<String>()
        val client=enrollmentClient(paths) { entered.countDown(); check(release.await(10,TimeUnit.SECONDS)) }
        try {
            val service=SteamLoginImportService(strings,client,recoveryCheckpoint={ store.save(epoch,it) })
            val qr=service.beginQrLogin() as SteamLoginImportService.QrLoginResult.ChallengeRequired
            val task=launch(Dispatchers.Default) { service.pollQrLoginSession(qr.pendingSessionId) }
            assertTrue(entered.await(10,TimeUnit.SECONDS)); task.cancel(); release.countDown(); task.join()
            assertTrue(task.isCancelled)
            val saved=store.read().entries.single()
            assertEquals(SteamEnrollmentStage.Pending,saved.stage)
            assertTrue(saved.guardJson.contains("RABCDE")); assertEquals("synthetic-refresh",saved.refreshToken)
            val resumed=SteamLoginImportService(strings,client,recoveryCheckpoint={ store.save(epoch,it) }).resumeEnrollment(saved)
            assertTrue(resumed is LoginResult.ChallengeRequired)
            assertEquals(1,paths.count { it.contains("/AddAuthenticator/") })
            assertEquals(3,paths.size)
        } finally { release.countDown(); client.connectionPool.evictAll(); client.dispatcher.executorService.shutdown() }
    } }
    @Test fun checkpointFailureAfterAddDoesNotCreateAnotherAuthenticator()=fixture { _,store,_ -> runBlocking {
        val epoch=store.begin(); val paths=CopyOnWriteArrayList<String>()
        val client=enrollmentClient(paths) {}
        try {
            val service=SteamLoginImportService(strings,client,recoveryCheckpoint={
                if(it.importAccessToken!=null) throw java.io.IOException("Synthetic storage failure")
                store.save(epoch,it)
            })
            val qr=service.beginQrLogin() as SteamLoginImportService.QrLoginResult.ChallengeRequired
            assertTrue(runCatching { service.pollQrLoginSession(qr.pendingSessionId) }.isFailure)
            assertTrue(store.read().entries.single().guardJson.contains("RABCDE"))
            assertEquals(1,paths.count { it.contains("/AddAuthenticator/") })
            assertEquals(3,paths.size)
        } finally { client.connectionPool.evictAll(); client.dispatcher.executorService.shutdown() }
    } }
    private fun enrollmentClient(paths: MutableList<String>,onAdd: ()->Unit): OkHttpClient {
        val jwt="x."+java.util.Base64.getUrlEncoder().withoutPadding().encodeToString("""{"sub":"76561198000000000"}""".toByteArray())+".y"
        return OkHttpClient.Builder().addInterceptor { chain ->
            val path=chain.request().url.encodedPath; paths+=path
            val response=SteamProtoWriter().apply {
                when {
                    path.contains("/BeginAuthSessionViaQR/") -> { writeVarint(1,123); writeString(2,"https://s.team/q/1/123"); writeBytes(3,byteArrayOf(1,2,3)) }
                    path.contains("/PollAuthSessionStatus/") -> { writeString(3,"synthetic-refresh"); writeString(4,jwt); writeString(6,"synthetic") }
                    path.contains("/AddAuthenticator/") -> { onAdd(); writeBytes(1,"12345678901234567890".toByteArray()); writeFixed64(2,42); writeString(3,"RABCDE"); writeVarint(10,1); writeVarint(12,1) }
                    else -> throw AssertionError("Unexpected enrollment request: $path")
                }
            }.toByteArray()
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("Synthetic").body(response.toResponseBody(null)).build()
        }.build()
    }
    @Test fun transferResumesOriginalChallengeAndCheckpointsReady()=fixture { _,store,_ -> runBlocking {
        val epoch=store.begin(); val pending=record(SteamEnrollmentKind.Transfer).copy(guardJson="")
        store.save(epoch,pending); val paths=mutableListOf<String>()
        val replacement=SteamProtoWriter().apply {
            writeBytes(1,"12345678901234567890".toByteArray()); writeFixed64(2,42)
            writeString(3,"R67890"); writeString(6,"synthetic"); writeFixed64(12,76561198000000000)
        }.toByteArray()
        val client=OkHttpClient.Builder().addInterceptor { chain ->
            paths+=chain.request().url.encodedPath
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("Synthetic")
                .body(SteamProtoWriter().apply { writeBytes(2,replacement) }.toByteArray().toResponseBody(null)).build()
        }.build()
        try {
            val service=SteamLoginImportService(strings,client,recoveryCheckpoint={ store.save(epoch,it) })
            val challenge=service.resumeEnrollment(pending) as LoginResult.ChallengeRequired
            assertTrue(paths.isEmpty())
            val ready=service.submitSteamGuardCode(challenge.pendingSessionId,"12345",challenge.challenges.single().confirmationType)
            assertTrue(ready is LoginResult.ReadyForImport)
            assertEquals(listOf("/ITwoFactorService/RemoveAuthenticatorViaChallengeContinue/v1/"),paths)
            val saved=store.read().entries.single(); assertEquals(pending.id,saved.id)
            assertEquals(SteamEnrollmentStage.Ready,saved.stage); assertTrue(saved.guardJson.contains("R67890"))
        } finally { client.connectionPool.evictAll(); client.dispatcher.executorService.shutdown() }
    } }
}
