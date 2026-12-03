package ru.monica.wear.steam.market

import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable

@Serializable enum class SteamSaleOutcome { Sending, Listed, Rejected, Unknown }

/** Written before sending. Sending survives a process death as an unresolved request. */
@Serializable data class SteamSaleReceipt(
    val id: String = java.util.UUID.randomUUID().toString(),
    val accountId: Long,
    val appId: Int,
    val contextId: String,
    val assetId: String,
    val name: String,
    val receive: Int,
    val createdAt: Long = System.currentTimeMillis(),
    val outcome: SteamSaleOutcome = SteamSaleOutcome.Sending,
    val requiresConfirmation: Boolean = false,
) {
    fun blocks(account: Long, item: SteamInventoryItem, asset: String) =
        outcome != SteamSaleOutcome.Rejected && accountId == account &&
            appId == item.appId && contextId == item.contextId && assetId == asset
}

data class SteamSaleSummary(val listed: Int, val attempted: Int, val total: Int, val unknown: Boolean, val requiresConfirmation: Boolean)

/** Stops at the first rejection or ambiguous response; never retries an economic mutation. */
object SteamSaleExecutor {
    suspend fun execute(
        accountId: Long,
        entries: List<SteamBatchSellEntry>,
        existing: List<SteamSaleReceipt>,
        checkpoint: suspend (SteamSaleReceipt) -> Unit,
        sell: suspend (SteamInventoryItem, Int, String) -> SteamMarketSellResult,
    ): SteamSaleSummary {
        require(entries.isNotEmpty())
        require(entries.map { Triple(it.stack.item.appId, it.stack.item.contextId, it.stack.item.stackKey) }.distinct().size == entries.size)
        val total = entries.sumOf { it.quantity.toLong() }
        require(total in 1..100 && existing.size + total <= 250)
        // Validate the whole plan before the first irreversible request.
        entries.forEach { entry ->
            require(entry.stack.item.marketable && entry.priceReceive in 1..10_000_000)
            require(entry.quantity in 1..entry.stack.count)
            require(entry.stack.assetIds.take(entry.quantity).none { asset -> existing.any { it.blocks(accountId, entry.stack.item, asset) } })
        }
        var listed = 0
        var attempted = 0
        var needsConfirmation = false
        for (entry in entries) for (asset in entry.stack.assetIds.take(entry.quantity)) {
            val receipt = SteamSaleReceipt(accountId=accountId, appId=entry.stack.item.appId,
                contextId=entry.stack.item.contextId, assetId=asset, name=entry.stack.item.name, receive=entry.priceReceive)
            checkpoint(receipt) // A failed disk write must prevent the remote request.
            attempted++
            val response = try {
                sell(entry.stack.item, entry.priceReceive, asset)
            } catch (cancel: CancellationException) {
                throw cancel // The already durable Sending record blocks an accidental retry.
            } catch (_: Exception) {
                checkpoint(receipt.copy(outcome=SteamSaleOutcome.Unknown))
                return SteamSaleSummary(listed,attempted,total.toInt(),true,needsConfirmation)
            }
            checkpoint(receipt.copy(outcome=if(response.success) SteamSaleOutcome.Listed else SteamSaleOutcome.Rejected,
                requiresConfirmation=response.requiresConfirmation))
            if (!response.success) return SteamSaleSummary(listed,attempted,total.toInt(),false,needsConfirmation)
            listed++
            needsConfirmation = needsConfirmation || response.requiresConfirmation
        }
        return SteamSaleSummary(listed,attempted,total.toInt(),false,needsConfirmation)
    }
}
