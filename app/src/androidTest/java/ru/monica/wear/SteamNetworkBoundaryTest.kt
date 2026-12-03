package ru.monica.wear

import android.content.ContextWrapper
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.*
import okhttp3.*
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import ru.monica.wear.steam.SteamController
import ru.monica.wear.steam.importer.SteamMaFileParser
import ru.monica.wear.steam.market.SteamMarketService
import ru.monica.wear.steam.network.*
import ru.monica.wear.storage.WearRepository
import ru.monica.wear.sync.AndroidVaultProjection
import java.io.File
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.CopyOnWriteArrayList

class SteamNetworkBoundaryTest {
    private val account=AndroidVaultProjection.account(SteamMaFileParser().parse("""{"shared_secret":"MTIzNDU2Nzg5MDEyMzQ1Njc4OTA=","identity_secret":"YWJjZGVmZ2hpamtsbW5vcHFyc3Q=","steamid":"76561198000000000","account_name":"synthetic","device_id":"android:test","revocation_code":"R12345"}"""),7).copy(accessToken="synthetic-access",refreshToken="synthetic-refresh")
    @Test fun lostBatchConfirmationResponseDoesNotReplayIndividualActions() {
        val paths=mutableListOf<String>()
        val client=OkHttpClient.Builder().addInterceptor { chain ->
            paths+=chain.request().url.encodedPath
            val body=chain.request().body as FormBody
            assertEquals(listOf("first","second"),(0 until body.size).filter { body.name(it)=="cid[]" }.map { body.value(it) })
            assertEquals("allow",body.value((0 until body.size).first { body.name(it)=="op" }))
            throw IOException("Synthetic response lost")
        }.build()
        try {
            val list=listOf("first","second").map { SteamConfirmation(it,"nonce","2",it,"Synthetic", "",1) }
            val result=SteamConfirmationService(SteamApiClient(client)).respondMultiple(account,list,true,1700000000)
            assertEquals(2,result.unknown); assertEquals(0,result.ok); assertEquals(0,result.failed)
            assertEquals(listOf("/mobileconf/multiajaxop"),paths)
        } finally { client.connectionPool.evictAll(); client.dispatcher.executorService.shutdown() }
    }
    @Test fun destructiveOperationsSendOnceAndDoNotReportLostResponsesAsSuccess() {
        val paths=mutableListOf<String>()
        val client=OkHttpClient.Builder().addInterceptor { chain -> paths+=chain.request().url.encodedPath; throw IOException("Synthetic lost response") }.build()
        try {
            val api=SteamApiClient(client)
            assertTrue(runCatching { SteamLoginApprovalService(api).respondToSession(account,123,1,true) }.isFailure)
            assertTrue(runCatching { SteamAuthenticatorService(api).remove(account) }.isFailure)
            assertFalse(SteamMarketService(api).cancelListing(account,"listing-123"))
            assertEquals(listOf("/IAuthenticationService/UpdateAuthSessionWithMobileConfirmation/v1/","/ITwoFactorService/RemoveAuthenticator/v1/","/market/removelisting/listing-123"),paths)
        } finally { client.connectionPool.evictAll(); client.dispatcher.executorService.shutdown() }
    }
    @Test fun lockDuringRefreshCannotWriteTokensOrExecuteReviewedOperation()=runBlocking {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val root=File(context.cacheDir,"network-session-${java.util.UUID.randomUUID()}").apply { mkdirs() }
        val isolated=object: ContextWrapper(context) { override fun getNoBackupFilesDir()=root }
        val repo=WearRepository(isolated); repo.load(); repo.update { it.copy(vault=it.vault.copy(steamAccounts=listOf(account))) }
        val entered=CountDownLatch(1); val release=CountDownLatch(1); val paths=CopyOnWriteArrayList<String>()
        val client=OkHttpClient.Builder().addInterceptor { chain ->
            paths+=chain.request().url.encodedPath; entered.countDown(); check(release.await(10,TimeUnit.SECONDS))
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("Synthetic")
                .body(SteamProtoWriter().apply { writeString(1,"late-access") }.toByteArray().toResponseBody(null)).build()
        }.build()
        try {
            val steam=SteamController(repo,client); var executed=false
            val task=async(Dispatchers.Default) { runCatching { steam.withAccount(account.id) { executed=true } } }
            assertTrue(entered.await(10,TimeUnit.SECONDS)); repo.clearMemory(); repo.load(); release.countDown()
            assertTrue(task.await().isFailure); assertFalse(executed)
            assertEquals("synthetic-access",repo.state.value!!.vault.steamAccounts.single().accessToken)
            assertEquals(listOf("/IAuthenticationService/GenerateAccessTokenForApp/v1/"),paths.toList())
        } finally { release.countDown(); client.connectionPool.evictAll(); client.dispatcher.executorService.shutdown(); root.deleteRecursively() }
    }
}
