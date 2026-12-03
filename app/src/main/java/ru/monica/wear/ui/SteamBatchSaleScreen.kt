package ru.monica.wear.ui

import androidx.activity.compose.BackHandler
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ShowChart
import androidx.compose.material.icons.rounded.AttachMoney
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Numbers
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Sell
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.runtime.*
import androidx.wear.compose.foundation.lazy.items
import kotlinx.coroutines.CancellationException
import ru.monica.wear.steam.SteamController
import ru.monica.wear.steam.market.*
import ru.monica.wear.storage.WearRepository

internal fun saleResultMessage(result: SteamSaleSummary): String =
    words("已上架 ${result.listed} / ${result.total} 件。", "Listed ${result.listed} / ${result.total} items.") +
        (if(result.unknown) words("有一笔结果未知；请先核对市集与交易确认，再处理相同资产。", "One outcome is unknown. Check market listings and confirmations before selling the same asset again.")
        else if(result.listed<result.total) words("已停止后续上架，未完成项可重新核对。", "Further requests stopped. Review the remaining items." ) else "") +
        (if(result.requiresConfirmation) words("请到交易确认页核对并批准。", "Review and approve in Confirmations.") else "")

private fun SteamBatchPriceMode.label(): String = when(this) {
    SteamBatchPriceMode.LOWEST_LISTING -> words("最低售价", "Lowest listing")
    SteamBatchPriceMode.MEDIAN -> words("成交中位价", "Median")
    SteamBatchPriceMode.RECENT_HIGH -> words("近期最高价", "Recent high")
    SteamBatchPriceMode.RECENT_LOW -> words("近期最低价", "Recent low")
    SteamBatchPriceMode.MANUAL -> words("手动实收", "Manual receive")
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable internal fun SteamBatchSale(
    id: Long, stacks: List<SteamInventoryItemStack>, wallet: SteamWalletInfo,
    steam: SteamController, back: ()->Unit, done: suspend ()->Unit,
) {
    val actions=LocalActions.current
    val input=rememberWatchInput()
    var mode by remember { mutableStateOf(SteamBatchPriceMode.LOWEST_LISTING) }
    var manual by remember { mutableIntStateOf(0) }
    var overrides by remember { mutableStateOf<Map<String,Int>>(emptyMap()) }
    var quantities by remember { mutableStateOf<Map<String,Int>>(emptyMap()) }
    var quotes by remember { mutableStateOf<Map<String,SteamMarketQuote>>(emptyMap()) }
    var loading by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<SteamInventoryItemStack?>(null) }
    suspend fun loadQuotes() {
        loading=true
        try {
            for(stack in stacks) {
                val quote=try { steam.withAccount(id) { account ->
                    SteamMarketQuote(
                        runCatching { steam.market.fetchPriceOverview(stack.item.appId,stack.item.marketHashName,wallet.currency) }.getOrNull(),
                        runCatching { steam.market.fetchPriceHistory(account,stack.item.appId,stack.item.marketHashName) }.getOrDefault(emptyList()))
                } } catch(cancel: CancellationException) { throw cancel } catch(_: Exception) { continue }
                quotes=quotes+(stack.item.stackKey to quote)
            }
        } finally { loading=false }
    }
    LaunchedEffect(id,stacks.map { it.item.stackKey }) { loadQuotes() }
    BackHandler(editing!=null) { editing=null }
    fun priceInput(title: String, current: Int, changed: (Int)->Unit) {
        input(title,if(current==0) "" else java.math.BigDecimal(current).movePointLeft(2).toPlainString(),false) { text ->
            val price=runCatching { text.trim().toBigDecimal().movePointRight(2).intValueExact() }.getOrNull()
            if(price!=null && price in 1..10_000_000) changed(SteamMarketFees(wallet).toValidMarketPrice(price))
            else actions.message=words("金额无效，请使用小数点，最多两位小数。", "Invalid amount. Use a decimal point and up to two decimal places.")
        }
    }
    val entries=SteamBatchPricing.resolveEntries(stacks,mode,quotes,wallet,manual,overrides)
        .map { it.copy(quantity=quantities[it.stack.item.stackKey] ?: 1) }
    val byKey=entries.associateBy { it.stack.item.stackKey }
    val missing=stacks.size-entries.size
    val count=entries.sumOf { it.quantity }
    val total=entries.sumOf { it.priceReceive.toLong()*it.quantity }
    val buyerTotal=entries.sumOf { SteamMarketFees(wallet).breakdown(it.priceReceive,it.stack.item.publisherFeePercent).buyerPays.toLong()*it.quantity }
    val edit=editing
    if(edit!=null) {
        val key=edit.item.stackKey
        WearPage(
            title = edit.item.name,
            headerIcon = Icons.Rounded.Tune,
            headerShape = MaterialShapes.Diamond,
            headerTone = WearActionTone.Tertiary,
        ) {
            item {
                WearFormField(
                    label = words("单项实收覆盖", "Item receive override"),
                    value = byKey[key]?.let { money(it.priceReceive, wallet.currency) } ?: "",
                    placeholder = "—",
                    icon = Icons.Rounded.AttachMoney,
                    iconShape = MaterialShapes.Diamond,
                    tone = WearActionTone.Tertiary,
                ) {
                    priceInput(words("每件实收", "Receive per item"), byKey[key]?.priceReceive ?: 0) { overrides = overrides + (key to it) }
                }
            }
            item {
                WearFormField(
                    label = words("数量", "Quantity"),
                    value = (quantities[key] ?: 1).toString(),
                    icon = Icons.Rounded.Numbers,
                    iconShape = MaterialShapes.Cookie4Sided,
                    tone = WearActionTone.Tertiary,
                ) {
                    val max = minOf(edit.count, 100)
                    input(words("数量 1–$max", "Quantity 1–$max"), (quantities[key] ?: 1).toString(), false) { text ->
                        val quantity = text.toIntOrNull()
                        if (quantity != null && quantity in 1..max) quantities = quantities + (key to quantity)
                        else actions.message = words("数量无效", "Invalid quantity")
                    }
                }
            }
            item { WearAction(words("恢复统一定价", "Use shared pricing"),icon=Icons.Rounded.Restore,iconShape=MaterialShapes.Arch) { overrides=overrides-key } }
            item { WearAction(words("完成", "Done"),primary=true,icon=Icons.Rounded.Check,iconShape=MaterialShapes.Sunny,tone=WearActionTone.Tertiary) { editing=null } }
        }
        return
    }
    WearPage(
        title = words("批量出售", "Batch sale"),
        headerIcon = Icons.Rounded.Sell,
        headerShape = MaterialShapes.Diamond,
        headerTone = WearActionTone.Tertiary,
    ) {
        item { WearPillNote(words("${stacks.size} 种物品 · $count 件", "${stacks.size} item types · $count units"),icon=Icons.Rounded.Inventory2) }
        item {
            WearFormField(
                label = words("统一定价方式", "Shared pricing"),
                value = mode.label(),
                icon = Icons.AutoMirrored.Rounded.ShowChart,
                iconShape = MaterialShapes.Pentagon,
                tone = WearActionTone.Tertiary,
                picker = true,
            ) {
                mode = SteamBatchPriceMode.entries[(mode.ordinal + 1) % SteamBatchPriceMode.entries.size]
            }
        }
        if (mode == SteamBatchPriceMode.MANUAL) item {
            WearFormField(
                label = words("每件统一实收", "Shared receive per item"),
                value = money(manual, wallet.currency),
                icon = Icons.Rounded.AttachMoney,
                iconShape = MaterialShapes.Diamond,
                tone = WearActionTone.Tertiary,
            ) {
                priceInput(words("每件实收", "Receive per item"), manual) { manual = it }
            }
        }
        if(loading) item { WearPillNote(words("正在逐项获取报价…", "Loading quotes…"),icon=Icons.Rounded.Refresh) }
        if(missing>0) item { WearInfoCard(words("$missing 种物品缺少价格，请手动定价或刷新报价。", "$missing item types need a price. Set overrides or refresh quotes."),icon=Icons.Rounded.WarningAmber,polygon=MaterialShapes.SoftBurst,tone=WearActionTone.Error) }
        items(stacks,key={it.item.stackKey}) { stack ->
            val entry=byKey[stack.item.stackKey]
            WearAction(
                title = stack.item.name+" ×${quantities[stack.item.stackKey] ?: 1}",
                subtitle = entry?.let {
                    words("每件实收 ", "Receive per item ")+money(it.priceReceive,wallet.currency)+"\n"+
                        words("买家每件支付 ", "Buyer pays per item ")+money(SteamMarketFees(wallet).breakdown(it.priceReceive,stack.item.publisherFeePercent).buyerPays,wallet.currency)
                } ?: words("未定价 · 点此设置", "No price · tap to set"),
                icon = if(entry != null) Icons.Rounded.Inventory2 else Icons.Rounded.Tune,
                iconShape = if(entry != null) MaterialShapes.Gem else MaterialShapes.SoftBurst,
                tone = if(entry != null) WearActionTone.Default else WearActionTone.Error,
            ) { editing=stack }
        }
        item { WearInfoCard(words("总实收 ", "Total received ")+money(total,wallet.currency)+"\n"+words("买家总支付 ", "Buyer total ")+money(buyerTotal,wallet.currency),icon=Icons.Rounded.Payments,polygon=MaterialShapes.Diamond,tone=WearActionTone.Tertiary) }
        if(count>100) item { WearInfoCard(words("每批最多 100 件，请调整数量。", "Limit 100 units per batch. Reduce quantities."),icon=Icons.Rounded.WarningAmber,polygon=MaterialShapes.SoftBurst,tone=WearActionTone.Error) }
        item { WearAction(words("核对并出售", "Review sale"),enabled=missing==0 && stacks.isNotEmpty() && count in 1..100 && !loading,primary=true,icon=Icons.Rounded.Sell,iconShape=MaterialShapes.Sunny,tone=WearActionTone.Tertiary) {
            val plan=entries.toList()
            val detail=plan.joinToString("\n\n") { "${it.stack.item.name} ×${it.quantity}\n"+words("每件实收 ", "Receive per item ")+money(it.priceReceive,wallet.currency)+"\n"+words("买家每件支付 ", "Buyer pays per item ")+money(SteamMarketFees(wallet).breakdown(it.priceReceive,it.stack.item.publisherFeePercent).buyerPays,wallet.currency) }+
                "\n\n"+words("总实收 ", "Total received ")+money(total,wallet.currency)
            actions.ask(words("确认批量上架？", "List these items?"),detail) {
                val result=steam.sellBatch(id,plan)
                actions.message=saleResultMessage(result)
                done()
            }
        } }
        item { WearAction(words("刷新报价", "Refresh quotes"),enabled=!loading,icon=Icons.Rounded.Refresh,iconShape=MaterialShapes.Cookie6Sided) { actions.run { loadQuotes() } } }
        item { WearAction(words("返回选择", "Back to selection"),icon=Icons.AutoMirrored.Rounded.ArrowBack,iconShape=MaterialShapes.Arch) { back() } }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable internal fun SteamSaleHistory(id: Long, repository: WearRepository, back: ()->Unit) {
    val state by repository.state.collectAsState()
    val actions=LocalActions.current
    val records=state?.saleReceipts.orEmpty().filter { it.accountId==id }.sortedByDescending { it.createdAt }
    WearPage(
        title = words("上架操作记录", "Sale attempt history"),
        headerIcon = Icons.Rounded.History,
        headerShape = MaterialShapes.Arch,
        headerTone = WearActionTone.Tertiary,
    ) {
        item { WearInfoCard(words("结果未知或发送中可能已经在 Steam 生效。请先核对我的上架及交易确认；清除记录才会允许再次出售相同资产。", "Unknown or sending requests may have succeeded on Steam. Check listings and confirmations first. Clearing a record permits selling the same asset again."),icon=Icons.Rounded.History,polygon=MaterialShapes.Arch) }
        if(records.isEmpty()) item { EmptyMessage(words("没有上架记录", "No sale attempts"),"",icon=Icons.Rounded.History,polygon=MaterialShapes.Arch,tone=WearActionTone.Tertiary) }
        items(records,key={it.id}) { record ->
            val (status, icon, shape, tone) = when(record.outcome) {
                SteamSaleOutcome.Sending,SteamSaleOutcome.Unknown -> Quad(words("结果未知，请核对", "Outcome unknown; check Steam"), Icons.Rounded.WarningAmber, MaterialShapes.SoftBurst, WearActionTone.Error)
                SteamSaleOutcome.Listed -> Quad(if(record.requiresConfirmation) words("已上架，待确认", "Listed; needs confirmation") else words("已上架", "Listed"), Icons.Rounded.CheckCircle, MaterialShapes.Sunny, WearActionTone.Tertiary)
                SteamSaleOutcome.Rejected -> Quad(words("Steam 已拒绝", "Rejected by Steam"), Icons.Rounded.Close, MaterialShapes.SoftBurst, WearActionTone.Error)
            }
            WearAction(
                title = record.name,
                subtitle = status+"\n"+java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT,java.text.DateFormat.SHORT).format(java.util.Date(record.createdAt)),
                icon = icon,
                iconShape = shape,
                tone = tone,
            ) {
                actions.ask(words("已核对并清除记录？", "Checked Steam; clear record?"),record.name+"\n"+status+"\n"+words("这不会撤销 Steam 上架。请先核对实际结果，避免重复出售。", "This does not cancel a Steam listing. Check the actual outcome to avoid duplicate sales.")) {
                    repository.update { it.copy(saleReceipts=it.saleReceipts.filterNot { old -> old.id==record.id }) }
                }
            }
        }
        item { WearAction(words("返回库存", "Back to inventory"),icon=Icons.AutoMirrored.Rounded.ArrowBack,iconShape=MaterialShapes.Arch) { back() } }
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
