package ru.monica.wear

import android.content.ContextWrapper
import android.graphics.Bitmap
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import androidx.wear.compose.material3.*
import kotlinx.coroutines.runBlocking
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.*
import org.junit.Assert.*
import ru.monica.wear.steam.SteamController
import ru.monica.wear.steam.importer.SteamMaFileParser
import ru.monica.wear.steam.market.*
import ru.monica.wear.storage.WearRepository
import ru.monica.wear.sync.AndroidVaultProjection
import ru.monica.wear.ui.*
import java.io.File
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList

class WearMarketFlowTest {
    @get:Rule val rule=createComposeRule()
    private val context get()=InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var previousLocale: java.util.Locale
    @Before fun prepare() { previousLocale=java.util.Locale.getDefault(); java.util.Locale.setDefault(java.util.Locale.ENGLISH) }
    @After fun finish() { java.util.Locale.setDefault(previousLocale) }
    @Test fun batchScreenPricesMixedItemsAndRetainsUncertainSaleAfterReload() {
        val root=File(context.cacheDir,"market-test-${java.util.UUID.randomUUID()}").apply { mkdirs() }
        val isolated=object: ContextWrapper(context) { override fun getNoBackupFilesDir(): File=root }
        val repository=WearRepository(isolated)
        val requests=CopyOnWriteArrayList<String>()
        val client=OkHttpClient.Builder().addInterceptor { chain ->
            val request=chain.request()
            val payload=when(request.url.encodedPath) {
                "/market/priceoverview/" -> """{"success":true,"lowest_price":"$1.15","median_price":"$1.15","volume":"1"}"""
                "/market/pricehistory/" -> """{"success":true,"prices":[["Today",1.15,1]]}"""
                "/market/sellitem/" -> {
                    val body=request.body as FormBody
                    val form=(0 until body.size).associate { body.name(it) to body.value(it) }
                    assertEquals("1",form["amount"])
                    assertEquals("100",form["price"])
                    requests+=requireNotNull(form["assetid"])
                    if(requests.size==2) throw IOException("synthetic lost response")
                    """{"success":true,"needs_mobile_confirmation":true}"""
                }
                else -> throw AssertionError("Unexpected HTTP path")
            }
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("Synthetic")
                .body(payload.toResponseBody("application/json".toMediaType())).build()
        }.build()
        try {
            val account=AndroidVaultProjection.account(SteamMaFileParser().parse("""{"steamid":"76561198000000000","account_name":"fixture","shared_secret":"MTIzNDU2Nzg5MDEyMzQ1Njc4OTA="}""",allowMissingSteamId=false),7)
            runBlocking { repository.load(); repository.update { it.copy(vault=it.vault.copy(steamAccounts=listOf(account))) } }
            val steam=SteamController(repository,client)
            fun stack(key: String)=SteamInventoryItemStack(SteamInventoryItem(730,"2",key,key,"0",1,key,key,"Synthetic item","",true,true,false,null),listOf(key))
            val stacks=listOf(stack("Alpha"),stack("Beta"))
            lateinit var actions: UiActions
            var completed=false
            rule.setContent {
                val scope=rememberCoroutineScope()
                actions=remember { UiActions(scope) { true } }
                CompositionLocalProvider(LocalActions provides actions) {
                    MaterialTheme { AppScaffold { SteamBatchSale(7,stacks,SteamWalletInfo.Fallback,steam,{ }) { completed=true } } }
                }
            }
            rule.waitUntil(10_000) { rule.onAllNodesWithText("Receive per item",substring=true).fetchSemanticsNodes().isNotEmpty() }
            val folder=File(context.getExternalFilesDir(null),"verification").apply { mkdirs() }
            File(folder,"batch-pricing.png").outputStream().use { rule.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG,100,it) }
            repeat(20) {
                if(runCatching { rule.onNodeWithText("Review sale").assertIsDisplayed() }.isFailure)
                    rule.onRoot().performTouchInput { swipeUp(startY=centerY+height*0.22f,endY=centerY-height*0.22f) }
            }
            rule.onNodeWithText("Review sale").performClick()
            rule.runOnIdle { assertTrue(actions.pending!!.detail.contains("Alpha")); assertTrue(actions.pending!!.detail.contains("Beta")); actions.accept() }
            rule.waitUntil(10_000) { completed }
            assertEquals(listOf("Alpha","Beta"),requests.toList())
            runBlocking {
                repository.clearMemory(); repository.load()
                val receipts=repository.state.value!!.saleReceipts
                assertEquals(setOf(SteamSaleOutcome.Listed,SteamSaleOutcome.Unknown),receipts.map { it.outcome }.toSet())
                try { steam.sellBatch(7,stacks.map { SteamBatchSellEntry(it,100) }); fail("Uncertain sale must block retries") }
                catch(_: IllegalArgumentException) { }
            }
            assertEquals(2,requests.size)
        } finally { client.connectionPool.evictAll(); client.dispatcher.executorService.shutdown(); root.deleteRecursively() }
    }
}
