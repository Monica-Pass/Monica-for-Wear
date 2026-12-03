package ru.monica.wear.steam

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import ru.monica.wear.storage.WearRepository
import ru.monica.wear.steam.data.SteamAccount
import ru.monica.wear.steam.network.*
import ru.monica.wear.steam.market.*

class SteamController(private val repository: WearRepository,
    val httpClient: okhttp3.OkHttpClient=okhttp3.OkHttpClient.Builder().connectTimeout(15,java.util.concurrent.TimeUnit.SECONDS).readTimeout(30,java.util.concurrent.TimeUnit.SECONDS).callTimeout(45,java.util.concurrent.TimeUnit.SECONDS).build()) {
    val api=SteamApiClient(httpClient)
    val confirmations=SteamConfirmationService(api)
    val logins=SteamLoginApprovalService(api)
    val devices=SteamAuthorizedDeviceService(api)
    val inventory=SteamInventoryService(api)
    val market=SteamMarketService(api)
    private val mutex=Mutex()
    private val saleMutex=Mutex()
    suspend fun sellBatch(id: Long, entries: List<SteamBatchSellEntry>, expectedSession: Long=repository.sessionId): SteamSaleSummary = saleMutex.withLock {
        val session=expectedSession
        check(session==repository.sessionId)
        val existing=requireNotNull(repository.state.value).saleReceipts
        SteamSaleExecutor.execute(id,entries,existing,checkpoint={ receipt ->
            repository.update(session) { current -> current.copy(saleReceipts=current.saleReceipts.filterNot { it.id==receipt.id }+receipt) }
        },sell={ item,price,asset ->
            check(session==repository.sessionId)
            withAccount(id,session) { market.sell(it,item,price,asset) }
        })
    }
    suspend fun <T> withAccount(id: Long, expectedSession: Long=repository.sessionId, operation: (SteamAccount)->T): T = mutex.withLock {
        val session=expectedSession
        withContext(Dispatchers.IO) {
            check(session==repository.sessionId)
            var account=requireNotNull(repository.state.value).vault.steamAccounts.first { it.id==id }
            SteamSessionRefreshService(api).refreshIfNeeded(account)?.let { refreshed ->
                account=account.copy(accessToken=refreshed.accessToken,refreshToken=refreshed.refreshToken ?: account.refreshToken,steamLoginSecure="${account.steamId}||${refreshed.accessToken}")
                val updated=account
                repository.update(session) { it.copy(vault=it.vault.copy(steamAccounts=it.vault.steamAccounts.map { old -> if(old.id==id)updated else old })) }
            }
            check(session==repository.sessionId)
            operation(account)
        }
    }
}
