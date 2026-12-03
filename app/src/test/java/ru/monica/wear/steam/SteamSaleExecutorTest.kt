package ru.monica.wear.steam

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test
import ru.monica.wear.model.WearState
import ru.monica.wear.steam.market.*
import java.io.IOException

class SteamSaleExecutorTest {
    private fun entry(key: String, quantity: Int=1) = SteamBatchSellEntry(
        SteamInventoryItemStack(SteamInventoryItem(730,"2",key,key,"0",1,key,key,"item","",true,true,false,null),
            listOf("$key-a","$key-b","$key-c")),100,quantity)

    @Test fun mixedSaleCheckpointsBeforeEveryRequestAndAggregatesConfirmation() = runBlocking {
        val journal=mutableMapOf<String,SteamSaleReceipt>()
        val assets=mutableListOf<String>()
        val result=SteamSaleExecutor.execute(1,listOf(entry("A",2),entry("B")),emptyList(),{ journal[it.id]=it }) { _,_,asset ->
            assertTrue(journal.values.any { it.assetId==asset && it.outcome==SteamSaleOutcome.Sending })
            assets+=asset
            SteamMarketSellResult(true,asset=="B-a",null)
        }
        assertEquals(listOf("A-a","A-b","B-a"),assets)
        assertEquals(3,result.listed)
        assertTrue(result.requiresConfirmation)
        assertTrue(journal.values.all { it.outcome==SteamSaleOutcome.Listed })
    }

    @Test fun rejectionStopsLaterAssetsAndRetainsExactPartialResult() = runBlocking {
        val receipts=mutableMapOf<String,SteamSaleReceipt>()
        var calls=0
        val result=SteamSaleExecutor.execute(1,listOf(entry("A",3)),emptyList(),{ receipts[it.id]=it }) { _,_,_ ->
            calls++
            SteamMarketSellResult(calls==1,false,null)
        }
        assertEquals(2,calls)
        assertEquals(1,result.listed)
        assertEquals(3,result.total)
        assertFalse(result.unknown)
        assertEquals(setOf(SteamSaleOutcome.Listed,SteamSaleOutcome.Rejected),receipts.values.map { it.outcome }.toSet())
    }

    @Test fun timeoutIsUnknownAndSurvivesSerializationToBlockDuplicateSale() = runBlocking {
        var state=WearState()
        val plan=listOf(entry("A"),entry("B"))
        var calls=0
        val checkpoint: suspend (SteamSaleReceipt)->Unit = { receipt -> state=state.copy(saleReceipts=state.saleReceipts.filterNot { it.id==receipt.id }+receipt) }
        val result=SteamSaleExecutor.execute(1,plan,emptyList(),checkpoint) { _,_,_ -> calls++; throw IOException("timeout") }
        assertTrue(result.unknown)
        assertEquals(1,calls)
        val restored=Json.decodeFromString<WearState>(Json.encodeToString(state))
        assertEquals(SteamSaleOutcome.Unknown,restored.saleReceipts.single().outcome)
        try {
            SteamSaleExecutor.execute(1,plan,restored.saleReceipts,checkpoint) { _,_,_ -> calls++; SteamMarketSellResult(true,false,null) }
            fail("Duplicate ambiguous sale must be blocked")
        } catch(_: IllegalArgumentException) { }
        assertEquals(1,calls)
        assertFalse(restored.saleReceipts.single().blocks(2,plan.first().stack.item,"A-a"))
    }

    @Test fun cancellationLeavesDurableSendingRecordAndDoesNotAttemptNextItem() = runBlocking {
        val receipts=mutableListOf<SteamSaleReceipt>()
        var calls=0
        try {
            SteamSaleExecutor.execute(1,listOf(entry("A"),entry("B")),emptyList(),{ receipts+=it }) { _,_,_ ->
                calls++; throw CancellationException("locked")
            }
            fail("Cancellation must propagate")
        } catch(_: CancellationException) { }
        assertEquals(1,calls)
        assertEquals(SteamSaleOutcome.Sending,receipts.single().outcome)
    }

    @Test fun failedCheckpointPreventsRemoteMutation() = runBlocking {
        var calls=0
        try {
            SteamSaleExecutor.execute(1,listOf(entry("A")),emptyList(),{ throw IOException("disk full") }) { _,_,_ ->
                calls++; SteamMarketSellResult(true,false,null)
            }
            fail("Storage failure must propagate")
        } catch(_: IOException) { }
        assertEquals(0,calls)
    }

    @Test fun invalidLaterItemRejectsEntirePlanBeforeFirstRequest() = runBlocking {
        var calls=0
        try {
            SteamSaleExecutor.execute(1,listOf(entry("A"),entry("B").copy(priceReceive=0)),emptyList(),{ }) { _,_,_ ->
                calls++; SteamMarketSellResult(true,false,null)
            }
            fail("Validate whole plan first")
        } catch(_: IllegalArgumentException) { }
        assertEquals(0,calls)
    }
}
