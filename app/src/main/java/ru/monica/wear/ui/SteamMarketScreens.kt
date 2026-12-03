package ru.monica.wear.ui

import androidx.activity.compose.BackHandler
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.ShowChart
import androidx.compose.material.icons.automirrored.rounded.TrendingDown
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.AttachMoney
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Numbers
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Sell
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.runtime.*
import androidx.wear.compose.foundation.lazy.items
import ru.monica.wear.steam.SteamController
import ru.monica.wear.steam.market.*
import ru.monica.wear.storage.WearRepository

internal val steamLanguage: String get() = if(java.util.Locale.getDefault().language=="zh") "schinese" else "english"
internal fun money(minor: Int, currency: Int): String = money(minor.toLong(),currency)
internal fun money(minor: Long, currency: Int): String = "${java.math.BigDecimal(minor).movePointLeft(2).toPlainString()} (Steam $currency)"

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable fun SteamInventory(id: Long, steam: SteamController, repository: WearRepository) {
    var game by remember { mutableStateOf<SteamInventoryGame?>(null) }
    var wallet by remember { mutableStateOf(SteamWalletInfo.Fallback) }
    var item by remember { mutableStateOf<SteamInventoryItemStack?>(null) }
    var history by remember { mutableStateOf(false) }
    BackHandler(history) { history=false }
    if(history) { SteamSaleHistory(id,repository,{ history=false }); return }
    BackHandler(game!=null) { if(item!=null) item=null else game=null }
    when {
        item!=null -> SteamSell(id,requireNotNull(item),wallet,steam,repository) { item=null }
        game!=null -> SteamInventoryItems(id,requireNotNull(game),wallet,steam,repository,{ item=it },{ history=true },{ game=null })
        else -> NetworkPage(words("库存","Inventory"),id,{ steam.withAccount(id) { steam.inventory.fetchOverview(it) } },headerIcon=Icons.Rounded.Inventory2,headerShape=MaterialShapes.Gem) { overview ->
            item { WearPillNote(words("选择游戏查看物品","Choose a game to view items"),icon=Icons.Rounded.SportsEsports) }
            item { WearAction(words("上架操作记录","Sale attempt history"),icon=Icons.Rounded.History,iconShape=MaterialShapes.Arch) { history=true } }
            if(overview.games.isEmpty()) item { EmptyMessage(words("没有可见库存","No visible inventory"),words("请在 Steam 客户端检查库存隐私设置。","Check inventory privacy in Steam."),icon=Icons.Rounded.Inventory2,polygon=MaterialShapes.Gem,tone=WearActionTone.Tertiary) }
            items(overview.games,key={"${it.appId}:${it.contextId}"}) { entry -> WearAction(entry.name,"${entry.contextName} · ${entry.itemCount}",icon=Icons.Rounded.SportsEsports,iconShape=MaterialShapes.Clover4Leaf,tone=WearActionTone.Tertiary) { wallet=overview.wallet; game=entry } }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable private fun SteamInventoryItems(id: Long, game: SteamInventoryGame, wallet: SteamWalletInfo, steam: SteamController, repository: WearRepository, open: (SteamInventoryItemStack)->Unit, history: ()->Unit, back: ()->Unit) {
    val actions=LocalActions.current; val input=rememberWatchInput()
    var stacks by remember(game) { mutableStateOf<List<SteamInventoryItemStack>>(emptyList()) }
    var cursor by remember(game) { mutableStateOf<String?>(null) }
    var more by remember(game) { mutableStateOf(true) }; var loading by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }; var query by remember { mutableStateOf("") }
    var selecting by remember { mutableStateOf(false) }; var review by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    val state by repository.state.collectAsState()
    val receipts=state?.saleReceipts.orEmpty()
    val available=stacks.map { stack -> stack.copy(assetIds=stack.assetIds.filter { asset -> receipts.none { it.blocks(id,stack.item,asset) } }) }
    val chosen=available.filter { it.item.stackKey in selected && it.count>0 }
    BackHandler(selecting || review) { if(review) review=false else { selecting=false; selected=emptySet() } }
    suspend fun load(reset: Boolean) {
        loading=true; failed=false
        try {
            val page=steam.withAccount(id) { steam.inventory.fetchItems(it,game.appId,game.contextId,steamLanguage,if(reset)null else cursor) }
            check(!page.hasMore || page.lastAssetId!=cursor) { "inventory_cursor_stalled" }
            stacks=mergeSteamInventoryStacks(if(reset) emptyList() else stacks,page.items); cursor=page.lastAssetId; more=page.hasMore
            if(reset) selected=emptySet()
        } catch(cancel: kotlinx.coroutines.CancellationException) { throw cancel }
        catch(_: Exception) { failed=true } finally { loading=false }
    }
    LaunchedEffect(id,game) { load(true) }
    if(review) {
        SteamBatchSale(id,chosen,wallet,steam,{ review=false },{
            review=false; selected=emptySet(); selecting=false; load(true)
        })
        return
    }
    WearPage(
        title = game.name,
        headerIcon = Icons.Rounded.Inventory2,
        headerShape = MaterialShapes.Gem,
        headerTone = WearActionTone.Tertiary,
    ) {
        item { WearAction(if(selecting) words("退出多选","Exit selection") else words("批量出售","Sell multiple items"),icon=if(selecting) Icons.Rounded.Close else Icons.Rounded.Checklist,iconShape=MaterialShapes.Cookie6Sided,tone=if(selecting) WearActionTone.Error else WearActionTone.Tertiary) { selecting=!selecting; selected=emptySet() } }
        item {
            WearSearchBar(
                label = words("搜索物品", "Search items"),
                query = query,
                tone = WearActionTone.Tertiary,
                onClear = { query = "" },
            ) { input(words("名称", "Name"), query, false) { query = it } }
        }
        if(failed) item { WearInfoCard(words("加载失败，请重试或重新登录。","Load failed. Retry or sign in again."),icon=Icons.Rounded.WarningAmber,polygon=MaterialShapes.SoftBurst,tone=WearActionTone.Error) }
        if(selecting) item { WearAction(words("定价所选物品","Price selected items"),words("${chosen.size} 种 · 最多 25 种 / 100 件","${chosen.size} types · max 25 types / 100 units"),enabled=chosen.isNotEmpty() && !loading,primary=true,icon=Icons.Rounded.Sell,iconShape=MaterialShapes.Sunny,tone=WearActionTone.Tertiary) { review=true } }
        items(available.filter { it.item.name.contains(query,true) },key={it.item.stackKey}) { stack ->
            val checked = stack.item.stackKey in selected
            WearAction(
                title = (if(selecting) { if(checked) "☑ " else "☐ " } else "")+stack.item.name,
                subtitle = "${stack.item.type} · ×${stack.count}"+(if(!stack.item.marketable) words(" · 不可出售"," · Not marketable") else if(stack.count==0) words(" · 请核对上架记录"," · Review sale history") else ""),
                enabled = !selecting || (stack.item.marketable && stack.count>0),
                icon = if(selecting) { if(checked) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank } else Icons.Rounded.Inventory2,
                iconShape = if(checked) MaterialShapes.Sunny else MaterialShapes.Gem,
                tone = if(checked) WearActionTone.Tertiary else WearActionTone.Default,
            ) {
                if(!selecting) open(stack) else if(checked) selected=selected-stack.item.stackKey
                else if(selected.size<25) selected=selected+stack.item.stackKey
                else actions.message=words("每批最多选择 25 种物品。","Select up to 25 item types per batch.")
            }
        }
        item { WearAction(words("上架操作记录","Sale attempt history"),icon=Icons.Rounded.History,iconShape=MaterialShapes.Arch) { history() } }
        if(stacks.isEmpty() && !loading && !failed) item { EmptyMessage(words("库存为空","Inventory is empty"),"",icon=Icons.Rounded.Inventory2,polygon=MaterialShapes.Gem,tone=WearActionTone.Tertiary) }
        if(loading) item { WearPillNote(words("正在加载…","Loading…"),icon=Icons.Rounded.Refresh) }
        if(more) item { WearAction(words("加载更多","Load more"),enabled=!loading,icon=Icons.Rounded.MoreHoriz,iconShape=MaterialShapes.Cookie4Sided) { actions.run(cancellable = true) { load(false) } } }
        item { WearAction(words("刷新库存","Refresh inventory"),enabled=!loading,icon=Icons.Rounded.Refresh,iconShape=MaterialShapes.Sunny) { actions.run(cancellable = true) { load(true) } } }
        item { WearAction(words("选择其他游戏","Choose another game"),icon=Icons.Rounded.SportsEsports,iconShape=MaterialShapes.Clover4Leaf) { back() } }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable private fun SteamSell(id: Long, stack: SteamInventoryItemStack, wallet: SteamWalletInfo, steam: SteamController, repository: WearRepository, done: ()->Unit) {
    val actions=LocalActions.current; val input=rememberWatchInput(); val item=stack.item
    var receive by remember(stack) { mutableIntStateOf(0) }; var quantity by remember(stack) { mutableIntStateOf(1) }
    var history by remember { mutableStateOf(false) }
    val state by repository.state.collectAsState()
    val blocked=stack.count==0 || stack.assetIds.take(quantity).any { asset -> state?.saleReceipts.orEmpty().any { it.blocks(id,item,asset) } }
    NetworkPage(item.name,id to item.stackKey,{ steam.withAccount(id) { account -> SteamMarketQuote(steam.market.fetchPriceOverview(item.appId,item.marketHashName,wallet.currency),steam.market.fetchPriceHistory(account,item.appId,item.marketHashName)) } },headerIcon=Icons.Rounded.Sell,headerShape=MaterialShapes.Diamond) { quote ->
        item { WearInfoCard(item.type+"\n"+words("可用数量：${stack.count}","Available: ${stack.count}"),icon=Icons.Rounded.Inventory2,polygon=MaterialShapes.Gem,tone=WearActionTone.Tertiary) }
        item { WearInfoCard(words("最低：","Lowest: ")+quote.price?.lowestPrice.orEmpty()+"\n"+words("中位：","Median: ")+quote.price?.medianPrice.orEmpty()+"\n"+words("成交量：","Volume: ")+(quote.price?.volume ?: "—"),icon=Icons.AutoMirrored.Rounded.ShowChart,polygon=MaterialShapes.Diamond) }
        item { WearAction(words("价格历史","Price history"),icon=Icons.AutoMirrored.Rounded.ShowChart,iconShape=MaterialShapes.Arch) { history=!history } }
        if(history) items(quote.history.takeLast(20)) { point -> WearNote("${point.label}\n${point.price} · ${point.volume ?: "—"}") }
        if(item.marketable) {
            for(mode in SteamBatchPriceMode.entries.filter { it!=SteamBatchPriceMode.MANUAL }) item {
                val (label, modeIcon, modeShape) = when(mode) {
                    SteamBatchPriceMode.LOWEST_LISTING -> Triple(words("按最低售价","Use lowest listing"), Icons.AutoMirrored.Rounded.TrendingDown, MaterialShapes.Cookie6Sided)
                    SteamBatchPriceMode.MEDIAN -> Triple(words("按成交中位价","Use median"), Icons.AutoMirrored.Rounded.ShowChart, MaterialShapes.Pentagon)
                    SteamBatchPriceMode.RECENT_HIGH -> Triple(words("按近期最高价","Use recent high"), Icons.AutoMirrored.Rounded.TrendingUp, MaterialShapes.Sunny)
                    else -> Triple(words("按近期最低价","Use recent low"), Icons.AutoMirrored.Rounded.TrendingDown, MaterialShapes.Cookie4Sided)
                }
                WearAction(label,icon=modeIcon,iconShape=modeShape) { val price=SteamBatchPricing.resolveSellerReceive(mode,quote,wallet,item.publisherFeePercent); if(price==null) actions.message=words("没有可用报价，请手动定价。","No quote available. Set a manual price.") else receive=price }
            }
            item {
                WearFormField(
                    label = words("每件卖家实收", "Seller receives per item"),
                    value = money(receive, wallet.currency),
                    icon = Icons.Rounded.AttachMoney,
                    iconShape = MaterialShapes.Diamond,
                    tone = WearActionTone.Tertiary,
                ) { input(words("实收金额，使用小数点", "Receive amount, decimal point"), java.math.BigDecimal(receive).movePointLeft(2).toPlainString(), false) { text -> val parsed = runCatching { text.toBigDecimal().movePointRight(2).intValueExact() }.getOrNull(); if (parsed != null && parsed in 1..10_000_000) receive = SteamMarketFees(wallet).toValidMarketPrice(parsed) else actions.message = words("金额无效", "Invalid amount") } }
            }
            item {
                WearFormField(
                    label = words("数量", "Quantity"),
                    value = quantity.toString(),
                    icon = Icons.Rounded.Numbers,
                    iconShape = MaterialShapes.Cookie4Sided,
                    tone = WearActionTone.Tertiary,
                ) { val max = minOf(stack.count, 100); input(words("数量 1–$max", "Quantity 1–$max"), quantity.toString(), false) { text -> text.toIntOrNull()?.takeIf { it in 1..max }?.let { quantity = it } } }
            }
            if(receive>0) item { val fee=SteamMarketFees(wallet).breakdown(receive,item.publisherFeePercent); WearInfoCard(words("买家每件支付：","Buyer pays per item: ")+money(fee.buyerPays,wallet.currency)+"\n"+words("每件手续费：","Fee per item: ")+money(fee.totalFee,wallet.currency),icon=Icons.Rounded.Payments,polygon=MaterialShapes.Diamond,tone=WearActionTone.Tertiary) }
            if(blocked) item { WearInfoCard(words("该资产有待核对的上架记录，请返回库存查看操作记录。","This asset has unresolved sale attempts. Review sale history in Inventory."),icon=Icons.Rounded.WarningAmber,polygon=MaterialShapes.SoftBurst,tone=WearActionTone.Error) }
            item { WearAction(words("确认出售","Review sale"),enabled=receive>0 && !blocked,primary=true,icon=Icons.Rounded.Sell,iconShape=MaterialShapes.Sunny,tone=WearActionTone.Tertiary) {
                val price=receive; val count=quantity
                val fee=SteamMarketFees(wallet).breakdown(price,item.publisherFeePercent)
                actions.ask(words("出售物品？","Sell items?"),"${item.name} ×$count\n"+words("总实收：","Total received: ")+money(Math.multiplyExact(price,count),wallet.currency)+"\n"+words("每件买家支付：","Buyer pays per item: ")+money(fee.buyerPays,wallet.currency)) {
                    val result=steam.sellBatch(id,listOf(SteamBatchSellEntry(stack,price,count)))
                    actions.message=saleResultMessage(result)
                    done()
                }
            } }
        } else item { WearInfoCard(words("此物品不可在市集出售。","This item cannot be sold on the market."),icon=Icons.Rounded.Cancel,polygon=MaterialShapes.SoftBurst) }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable fun SteamListings(id: Long, steam: SteamController) {
    val actions=LocalActions.current
    var offset by remember { mutableIntStateOf(0) }; var revision by remember { mutableIntStateOf(0) }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    NetworkPage(words("市集上架","Market listings"),Triple(id,offset,revision),{ steam.withAccount(id) { steam.market.fetchMyListings(it,steamLanguage,offset,25) } },headerIcon=Icons.Rounded.Storefront,headerShape=MaterialShapes.Diamond) { page ->
        item { WearPillNote(words("共 ${page.totalActive} 项上架","${page.totalActive} active listings"),icon=Icons.Rounded.Storefront) }
        if(page.items.isEmpty()) item { EmptyMessage(words("本页没有上架物品","No listings on this page"),"",icon=Icons.Rounded.Storefront,polygon=MaterialShapes.Diamond,tone=WearActionTone.Tertiary) }
        items(page.items,key={it.listingId}) { listing ->
            val checked = listing.listingId in selected
            WearAction(
                title = (if(checked)"☑ " else "☐ ")+listing.name,
                subtitle = words("实收 / 手续费（最小货币单位）","Receive / fees (minor units)")+"\n${listing.sellerReceives} / ${listing.fee}",
                icon = if(checked) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank,
                iconShape = if(checked) MaterialShapes.Sunny else MaterialShapes.Diamond,
                tone = if(checked) WearActionTone.Tertiary else WearActionTone.Default,
            ) { selected=if(checked) selected-listing.listingId else selected+listing.listingId }
        }
        if(page.items.isNotEmpty()) item { WearAction(words("选择本页 / 清空","Select page / clear"),icon=Icons.Rounded.SelectAll,iconShape=MaterialShapes.Cookie4Sided) { selected=if(selected.isNotEmpty())emptySet() else page.items.map { it.listingId }.toSet() } }
        item { WearAction(words("撤销所选上架","Cancel selected listings"),selected.size.toString(),enabled=selected.isNotEmpty(),icon=Icons.Rounded.Cancel,tone=WearActionTone.Error) { val chosen=page.items.filter { it.listingId in selected }; actions.ask(words("撤销上架？","Cancel listings?"),chosen.joinToString("\n") { it.name }) { var ok=0; chosen.forEach { listing -> if(steam.withAccount(id) { steam.market.cancelListing(it,listing.listingId) })ok++ }; selected=emptySet(); revision++; actions.message=words("已撤销 $ok / ${chosen.size}","Cancelled $ok / ${chosen.size}") } } }
        if(offset>0) item { WearAction(words("上一页","Previous page"),icon=Icons.AutoMirrored.Rounded.ArrowBack,iconShape=MaterialShapes.Arch) { offset=(offset-25).coerceAtLeast(0); selected=emptySet() } }
        if(page.hasMore) item { WearAction(words("下一页","Next page"),icon=Icons.AutoMirrored.Rounded.ArrowForward,iconShape=MaterialShapes.Arch) { offset=page.nextStart; selected=emptySet() } }
    }
}
