package ru.monica.wear.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Notes
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Numbers
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Pin
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.pager.rememberPagerState
import androidx.wear.compose.material3.ButtonGroup
import androidx.wear.compose.material3.FilledIconButton
import androidx.wear.compose.material3.FilledTonalIconButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.IconButtonDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.lazy.transformedHeight
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ru.monica.wear.crypto.OtpGenerator
import ru.monica.wear.model.*
import ru.monica.wear.steam.SteamController
import ru.monica.wear.steam.core.SteamTotp
import ru.monica.wear.steam.data.SteamAccount
import ru.monica.wear.storage.WearRepository
import ru.monica.wear.sync.OtpImport
import ru.monica.wear.sync.OtpTransfer

@Composable fun rememberSeconds(offset: Int = 0): Long {
    var seconds by remember { mutableLongStateOf(System.currentTimeMillis() / 1000 + offset) }
    LaunchedEffect(offset) {
        while (true) {
            val nowMs = System.currentTimeMillis()
            seconds = nowMs / 1000 + offset
            val waitMs = (1000L - (nowMs % 1000L)).coerceIn(50L, 1000L)
            delay(waitMs)
        }
    }
    return seconds
}

fun copyCode(context: Context, code: String) {
    val clipboard = context.getSystemService(ClipboardManager::class.java)
    clipboard.setPrimaryClip(ClipData.newPlainText("OTP", code).apply {
        description.extras = android.os.PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
    })
    android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
        if (clipboard.primaryClip?.getItemAt(0)?.text?.toString() == code) clipboard.clearPrimaryClip()
    }, 30_000)
}

private sealed interface DialItem {
    val key: String
    data class Otp(val entry: AuthenticatorEntry) : DialItem {
        override val key: String = "otp:${entry.id}"
    }
    data class Steam(val account: SteamAccount) : DialItem {
        override val key: String = "steam:${account.id}"
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable fun OtpList(
    state: WearState,
    open: (String) -> Unit,
    menu: () -> Unit,
    edit: (String) -> Unit,
    sync: (() -> Unit)? = null,
    animate: Boolean = true,
) {
    var query by remember { mutableStateOf("") }
    var favoriteOnly by remember { mutableStateOf(false) }
    var folder by remember { mutableStateOf("") }
    var type by remember { mutableStateOf<OtpType?>(null) }
    var showMoreFilters by remember { mutableStateOf(false) }
    val input = rememberWatchInput()
    val now = rememberSeconds(state.timeOffset)
    val folders = (state.vault.authenticators.map { it.folder } + state.vault.steamAccounts.map { it.watchFolder })
        .filter(String::isNotBlank)
        .distinct()
        .sorted()
    val entries = state.vault.authenticators
        .filter {
            (query.isBlank() || "${it.issuer} ${it.account}".contains(query, true)) &&
                (!favoriteOnly || state.isFavorite(it)) &&
                (folder.isBlank() || it.folder == folder) &&
                (type == null || it.type == type)
        }
        .sortedWith(compareByDescending<AuthenticatorEntry> { state.isFavorite(it) }.thenBy { it.issuer.lowercase() }.thenBy { it.id })
    val steamAccounts = state.vault.steamAccounts
        .filter {
            (!favoriteOnly || state.isSteamFavorite(it)) &&
                (type == null || type == OtpType.STEAM) &&
                (query.isBlank() || "${it.displayName} ${it.accountName} ${it.visibleSteamId}".contains(query, true)) &&
                (folder.isBlank() || it.watchFolder == folder)
        }
        .sortedWith(compareByDescending<SteamAccount> { state.isSteamFavorite(it) }.thenBy { it.sortOrder }.thenBy { it.displayName.lowercase() }.thenBy { it.id })
    val displayItems = (entries.map { DialItem.Otp(it) } + steamAccounts.map { DialItem.Steam(it) })
        .sortedByDescending { item ->
            when (item) {
                is DialItem.Otp -> state.isFavorite(item.entry)
                is DialItem.Steam -> state.isSteamFavorite(item.account)
            }
        }
    val totalCount = state.vault.authenticators.size + state.vault.steamAccounts.size

    WearPage(
        title = words("验证码", "Codes"),
        headerIcon = Icons.Rounded.VpnKey,
        headerShape = MaterialShapes.Cookie9Sided,
    ) {
        if (totalCount > 0) {
            item(key = "__otp_list_top_actions__") {
                val searchSrc = remember { MutableInteractionSource() }
                val addSrc = remember { MutableInteractionSource() }
                val menuSrc = remember { MutableInteractionSource() }
                ButtonGroup(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                    FilledTonalIconButton(
                        onClick = { input(words("名称或账号", "Name or account"), query, false) { query = it } },
                        modifier = Modifier.weight(1f).animateWidth(searchSrc),
                        interactionSource = searchSrc,
                        shapes = IconButtonDefaults.animatedShapes(),
                        colors = if (query.isNotBlank()) {
                            IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                contentColor = MaterialTheme.colorScheme.tertiary,
                            )
                        } else {
                            IconButtonDefaults.filledTonalIconButtonColors()
                        },
                    ) {
                        Icon(Icons.Rounded.Search, contentDescription = words("快速搜索", "Quick search"))
                    }
                    FilledIconButton(
                        onClick = { edit("new") },
                        modifier = Modifier.weight(1f).animateWidth(addSrc),
                        interactionSource = addSrc,
                        shapes = IconButtonDefaults.animatedShapes(),
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = words("快捷添加验证码", "Quick add code"))
                    }
                    FilledTonalIconButton(
                        onClick = menu,
                        modifier = Modifier.weight(1f).animateWidth(menuSrc),
                        interactionSource = menuSrc,
                        shapes = IconButtonDefaults.animatedShapes(),
                    ) {
                        Icon(Icons.Rounded.Apps, contentDescription = words("打开 Monica 菜单", "Open Monica menu"))
                    }
                }
            }
            if (query.isNotBlank()) {
                item(key = "__otp_active_query__") {
                    WearSearchBar(
                        label = words("搜索", "Search"),
                        query = query,
                        onClear = { query = "" },
                    ) { input(words("名称或账号", "Name or account"), query, false) { query = it } }
                }
            }
            item(key = "__otp_favorite_filter__") {
                WearAction(
                    if (favoriteOnly) words("已筛选收藏", "Favorites only") else words("全部验证码", "All codes"),
                    icon = if (favoriteOnly) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                    iconShape = MaterialShapes.Sunny,
                    tone = if (favoriteOnly) WearActionTone.Tertiary else WearActionTone.Default,
                ) { favoriteOnly = !favoriteOnly }
            }
        }
        items(displayItems, key = { it.key }) { item ->
            val spec = LocalWearTransformationSpec.current
            when (item) {
                is DialItem.Otp -> {
                    val entry = item.entry
                    val code = if (state.hiddenCodes) "••••••" else runCatching { OtpGenerator.code(entry, now) }.getOrNull()
                    CodeTile(
                        title = entry.issuer.ifBlank { entry.account },
                        account = entry.account,
                        code = code,
                        remaining = if (entry.type != OtpType.HOTP && code != null && OtpGenerator.period(entry) > 0) OtpGenerator.remaining(OtpGenerator.period(entry), now) else null,
                        period = OtpGenerator.period(entry),
                        type = entry.type,
                        favorite = state.isFavorite(entry),
                        animate = animate,
                        modifier = if (spec != null) Modifier.transformedHeight(this, spec) else Modifier,
                        transformation = spec?.let { SurfaceTransformation(it) },
                    ) { open(item.key) }
                }
                is DialItem.Steam -> {
                    val account = item.account
                    val code = if (state.hiddenCodes) "•••••" else runCatching { SteamTotp.generateAuthCode(account.sharedSecret, now) }.getOrNull()
                    CodeTile(
                        title = account.displayName,
                        account = account.accountName.ifBlank { "Steam Guard" },
                        code = code,
                        remaining = if (code != null) SteamTotp.secondsRemaining(now) else null,
                        period = 30,
                        type = OtpType.STEAM,
                        favorite = state.isSteamFavorite(account),
                        animate = animate,
                        modifier = if (spec != null) Modifier.transformedHeight(this, spec) else Modifier,
                        transformation = spec?.let { SurfaceTransformation(it) },
                    ) { open(item.key) }
                }
            }
        }
        if (entries.isEmpty() && steamAccounts.isEmpty()) {
            item {
                EmptyMessage(
                    title = words("没有验证码", "No codes"),
                    detail = words("添加验证码或从 Android 同步。", "Add a code or sync from Android."),
                    icon = Icons.Rounded.VpnKey,
                    polygon = MaterialShapes.Cookie9Sided,
                )
            }
            if (totalCount == 0 && sync != null) {
                item {
                    WearAction(
                        title = words("WiFi 同步", "WiFi sync"),
                        subtitle = words("从手机同步验证码与 Steam", "Sync codes & Steam from phone"),
                        primary = true,
                        icon = Icons.Rounded.Wifi,
                        iconShape = MaterialShapes.Sunny,
                        tone = WearActionTone.Tertiary,
                    ) { sync() }
                }
            }
        }
        if (totalCount > 0) {
            val hasExtraFilter = type != null || folder.isNotBlank()
            item(key = "__otp_more_filters_toggle__") {
                val activeSummary = listOfNotNull(
                    type?.name,
                    folder.takeIf(String::isNotBlank),
                ).joinToString(" · ")
                WearAction(
                    title = words("更多筛选", "More filters"),
                    subtitle = activeSummary.ifBlank {
                        if (showMoreFilters) words("收起类型 / 文件夹", "Hide type / folder")
                        else words("按类型 / 文件夹筛选", "Filter by type / folder")
                    },
                    icon = if (showMoreFilters || hasExtraFilter) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    iconShape = MaterialShapes.Diamond,
                    tone = if (hasExtraFilter) WearActionTone.Tertiary else WearActionTone.Default,
                ) { showMoreFilters = !showMoreFilters }
            }
            if (showMoreFilters || hasExtraFilter) {
                item {
                    WearFormField(
                        label = words("类型", "Type"),
                        value = type?.name ?: words("全部", "All"),
                        icon = Icons.Rounded.Category,
                        iconShape = MaterialShapes.Diamond,
                        picker = true,
                    ) {
                        val all = listOf<OtpType?>(null) + OtpType.entries
                        type = all[(all.indexOf(type) + 1) % all.size]
                    }
                }
                if (folders.isNotEmpty()) {
                    item {
                        WearFormField(
                            label = words("文件夹", "Folder"),
                            value = folder.ifBlank { words("全部", "All") },
                            icon = Icons.Rounded.Folder,
                            iconShape = MaterialShapes.Arch,
                            picker = true,
                        ) {
                            val all = listOf("") + folders
                            folder = all[(all.indexOf(folder) + 1) % all.size]
                        }
                    }
                }
            }
        }
        item { WearAction(words("添加验证码", "Add code"), primary = totalCount > 0 || sync == null, icon = Icons.Rounded.Add, iconShape = MaterialShapes.Clover4Leaf) { edit("new") } }
        item { WearAction("Monica", words("Steam · WiFi · 设置", "Steam · WiFi · Settings"), icon = Icons.Rounded.Apps, iconShape = MaterialShapes.Cookie12Sided) { menu() } }
    }
}

/**
 * Main Wear OS unified authenticator & Steam Guard hub:
 * - When OTP codes or Steam accounts exist: 3-page HorizontalPager centered on Page 1 (dedicated
 *   full-screen dial with VerticalPager to swipe up/down across all OTP & Steam Guard codes):
 *     [Page 0: Codes List]  ←  [Page 1: Dial VerticalPager (default)]  →  [Page 2: Code / Steam Tools]
 * - When empty: 2-page HorizontalPager [Page 0: Empty Codes List + WiFi sync] → [Page 1: Monica Menu].
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun OtpHub(
    state: WearState,
    repository: WearRepository,
    steam: SteamController,
    focusKey: String? = null,
    onFocusConsumed: () -> Unit = {},
    openMenu: () -> Unit,
    openSync: () -> Unit,
    edit: (String) -> Unit,
    openSteamFeature: (Long, String) -> Unit,
    openSteamLogin: (Long) -> Unit,
    emptyMenuContent: @Composable (openCodes: () -> Unit) -> Unit,
) {
    val allItems = remember(state.vault.authenticators, state.vault.steamAccounts, state.favoriteOverrides, state.localFavorites) {
        val otps = state.vault.authenticators
            .sortedWith(
                compareByDescending<AuthenticatorEntry> { state.isFavorite(it) }
                    .thenBy { it.issuer.lowercase() }
                    .thenBy { it.id }
            )
            .map { DialItem.Otp(it) }
        val steams = state.vault.steamAccounts
            .sortedWith(
                compareByDescending<SteamAccount> { state.isSteamFavorite(it) }
                    .thenBy { it.sortOrder }
                    .thenBy { it.displayName.lowercase() }
                    .thenBy { it.id }
            )
            .map { DialItem.Steam(it) }
        (otps + steams).sortedByDescending { item ->
            when (item) {
                is DialItem.Otp -> state.isFavorite(item.entry)
                is DialItem.Steam -> state.isSteamFavorite(item.account)
            }
        }
    }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val view = LocalView.current
    val actions = LocalActions.current

    if (allItems.isEmpty()) {
        val emptyPager = rememberPagerState(initialPage = 0, pageCount = { 2 })
        WearHorizontalPager(pagerState = emptyPager, enableEdgeDismiss = false, homePage = 0) { page ->
            if (page == 0) {
                OtpList(
                    state = state,
                    open = {},
                    menu = { scope.launch { emptyPager.animateScrollToPage(1) } },
                    edit = edit,
                    sync = openSync,
                    animate = emptyPager.currentPage == 0,
                )
            } else {
                emptyMenuContent { scope.launch { emptyPager.animateScrollToPage(0) } }
            }
        }
        return
    }

    val now = rememberSeconds(state.timeOffset)
    var revealed by remember(state.hiddenCodes) { mutableStateOf(!state.hiddenCodes) }
    var transferEntryId by rememberSaveable { mutableStateOf<String?>(null) }
    val transferEntry = transferEntryId?.let { id -> state.vault.authenticators.firstOrNull { it.id == id } }
    BackHandler(transferEntry != null) { transferEntryId = null }
    if (transferEntry != null) {
        OtpTransferQrPage(entry = transferEntry, onHide = { transferEntryId = null })
        return
    }

    var detailsSteamId by rememberSaveable { mutableStateOf<Long?>(null) }
    val detailsSteamAccount = detailsSteamId?.let { id -> state.vault.steamAccounts.firstOrNull { it.id == id } }
    BackHandler(detailsSteamAccount != null) { detailsSteamId = null }
    if (detailsSteamAccount != null) {
        SteamDetailsOverlay(account = detailsSteamAccount, onClose = { detailsSteamId = null })
        return
    }

    var activeItemKey by rememberSaveable {
        val preferred = state.lastViewedKey.takeIf { key -> key.isNotBlank() && allItems.any { it.key == key } }
        mutableStateOf<String?>(preferred ?: allItems.first().key)
    }
    val verticalPager = rememberPagerState(
        initialPage = allItems.indexOfFirst { it.key == activeItemKey }.coerceAtLeast(0),
        pageCount = { allItems.size },
    )
    LaunchedEffect(verticalPager.settledPage) {
        val settled = allItems.getOrNull(verticalPager.settledPage.coerceIn(0, allItems.lastIndex))
        if (settled != null) activeItemKey = settled.key
    }
    LaunchedEffect(allItems, activeItemKey) {
        val idx = activeItemKey?.let { key -> allItems.indexOfFirst { it.key == key } } ?: -1
        if (idx >= 0) {
            if (verticalPager.currentPage != idx) verticalPager.scrollToPage(idx)
        } else {
            val preferred = state.lastViewedKey.takeIf { key -> key.isNotBlank() && allItems.any { it.key == key } }
            activeItemKey = preferred ?: allItems[verticalPager.currentPage.coerceIn(0, allItems.lastIndex)].key
        }
    }
    LaunchedEffect(activeItemKey) {
        val key = activeItemKey ?: return@LaunchedEffect
        if (key.isBlank() || key == state.lastViewedKey) return@LaunchedEffect
        runCatching {
            repository.update { if (it.lastViewedKey == key) it else it.copy(lastViewedKey = key) }
        }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
    }
    val currentItem = activeItemKey?.let { key -> allItems.firstOrNull { it.key == key } }
        ?: allItems[verticalPager.currentPage.coerceIn(0, allItems.lastIndex)]

    val hubPager = rememberPagerState(initialPage = 1, pageCount = { 3 })
    LaunchedEffect(focusKey, allItems) {
        if (focusKey == null) return@LaunchedEffect
        val idx = allItems.indexOfFirst { it.key == focusKey }
        if (idx >= 0) {
            activeItemKey = focusKey
            if (verticalPager.currentPage != idx) verticalPager.scrollToPage(idx)
            if (hubPager.currentPage != 1) hubPager.animateScrollToPage(1)
            onFocusConsumed()
        }
    }
    WearHorizontalPager(pagerState = hubPager, enableEdgeDismiss = false, homePage = 1) { page ->
        when (page) {
            0 -> {
                // Page 0 (left side): Full Codes List (OTP + Steam, Search, Filters, Add, Monica).
                OtpList(
                    state = state,
                    open = { key ->
                        val idx = allItems.indexOfFirst { it.key == key }
                        if (idx >= 0) {
                            activeItemKey = key
                            scope.launch {
                                verticalPager.scrollToPage(idx)
                                hubPager.animateScrollToPage(1)
                            }
                        }
                    },
                    menu = openMenu,
                    edit = edit,
                    sync = openSync,
                    animate = hubPager.currentPage == 0,
                )
            }
            1 -> {
                // Page 1 (center, default): Dedicated full-screen rotating M3E dial with
                // vertical swipe up/down across all OTP & Steam Guard codes.
                WearVerticalPager(
                    pagerState = verticalPager,
                    key = { index -> allItems.getOrNull(index)?.key ?: "slot-$index" },
                ) { codeIndex ->
                    val item = allItems.getOrNull(codeIndex) ?: return@WearVerticalPager
                    val animateDial = hubPager.currentPage == 1 && verticalPager.currentPage == codeIndex
                    when (item) {
                        is DialItem.Otp -> {
                            val entry = item.entry
                            val period = OtpGenerator.period(entry)
                            val remaining = if (period > 0) OtpGenerator.remaining(period, now) else null
                            val code = runCatching { OtpGenerator.code(entry, now) }.getOrNull()
                            val nextCode = if (entry.type != OtpType.HOTP && code != null && remaining != null) runCatching { OtpGenerator.code(entry, now + remaining) }.getOrNull() else null
                            CodeDialPage(
                                code = if (revealed) code ?: "—" else "••••••",
                                account = entry.account,
                                remaining = if (entry.type != OtpType.HOTP && code != null) remaining else null,
                                period = period,
                                issuer = entry.issuer.ifBlank { entry.account },
                                nextCode = nextCode,
                                type = entry.type,
                                isSteam = entry.type == OtpType.STEAM,
                                hidden = !revealed,
                                errorNote = if (code == null) words("参数无效 · 右页编辑", "Invalid parameters · edit in tools") else null,
                                animate = animateDial,
                                dialShape = state.dialShape,
                                countdownVibration = state.countdownVibration,
                                onDialClick = code?.let { activeCode ->
                                    {
                                        if (!revealed) {
                                            wearHaptic(view)
                                            revealed = true
                                        } else {
                                            copyCode(context, activeCode)
                                            wearHaptic(view, confirm = true)
                                            actions.notify(words("已复制 · 30秒后清除", "Copied · clears in 30s"))
                                        }
                                    }
                                },
                            )
                        }
                        is DialItem.Steam -> {
                            val account = item.account
                            val code = runCatching { SteamTotp.generateAuthCode(account.sharedSecret, now) }.getOrNull()
                            val remaining = if (code != null) SteamTotp.secondsRemaining(now) else null
                            val nextCode = if (code != null && remaining != null) runCatching { SteamTotp.generateAuthCode(account.sharedSecret, now + remaining) }.getOrNull() else null
                            CodeDialPage(
                                code = if (revealed) code ?: "—" else "•••••",
                                account = account.accountName.ifBlank { "Steam Guard" },
                                remaining = remaining,
                                period = 30,
                                issuer = account.displayName,
                                nextCode = nextCode,
                                type = OtpType.STEAM,
                                isSteam = true,
                                hidden = !revealed,
                                errorNote = if (code == null) words("密钥无效 · 左滑操作", "Invalid secret · swipe left") else null,
                                animate = animateDial,
                                dialShape = state.dialShape,
                                countdownVibration = state.countdownVibration,
                                onDialClick = code?.let { activeCode ->
                                    {
                                        if (!revealed) {
                                            wearHaptic(view)
                                            revealed = true
                                        } else {
                                            copyCode(context, activeCode)
                                            wearHaptic(view, confirm = true)
                                            actions.notify(words("已复制 · 30秒后清除", "Copied · clears in 30s"))
                                        }
                                    }
                                },
                            )
                        }
                    }
                }
            }
            else -> {
                // Page 2 (right side): Tools & Actions menu for the active dial code (OTP or Steam).
                when (currentItem) {
                    is DialItem.Otp -> {
                        OtpToolsPage(
                            entry = currentItem.entry,
                            state = state,
                            repository = repository,
                            now = now,
                            revealed = revealed,
                            onToggleReveal = { revealed = !revealed },
                            onShowTransfer = { transferEntryId = currentItem.entry.id },
                            edit = { edit(currentItem.entry.id) },
                            onDeleted = {
                                scope.launch { hubPager.animateScrollToPage(1) }
                            },
                        )
                    }
                    is DialItem.Steam -> {
                        SteamToolsPage(
                            account = currentItem.account,
                            state = state,
                            repository = repository,
                            steam = steam,
                            now = now,
                            revealed = revealed,
                            onToggleReveal = { revealed = !revealed },
                            openFeature = { feature -> openSteamFeature(currentItem.account.id, feature) },
                            login = { openSteamLogin(currentItem.account.id) },
                            onShowDetails = { detailsSteamId = currentItem.account.id },
                            onDeleted = {
                                scope.launch { hubPager.animateScrollToPage(1) }
                            },
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun OtpTransferQrPage(entry: AuthenticatorEntry, onHide: () -> Unit) {
    WearPage(
        title = words("转移验证码", "Transfer code"),
        headerIcon = Icons.Rounded.QrCode2,
        headerShape = MaterialShapes.Diamond,
    ) {
        item { WearPillNote(entry.issuer + " · " + entry.account, icon = Icons.Rounded.VpnKey) }
        item { PairingQr(OtpTransfer.uri(entry), words("验证码永久密钥二维码", "Authenticator secret QR")) }
        item {
            WearInfoCard(
                text = words("含永久密钥及 PIN，仅让可信设备扫描。备注和文件夹请用 JSON 备份。", "Contains a permanent secret and PIN. Only let trusted devices scan. Use a JSON backup for notes and folders."),
                icon = Icons.Rounded.Security,
                polygon = MaterialShapes.SoftBurst,
            )
        }
        item { WearAction(words("隐藏并返回", "Hide & return"), icon = Icons.Rounded.VisibilityOff, iconShape = MaterialShapes.Arch) { onHide() } }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun OtpToolsPage(
    entry: AuthenticatorEntry,
    state: WearState,
    repository: WearRepository,
    now: Long,
    revealed: Boolean,
    onToggleReveal: () -> Unit,
    onShowTransfer: () -> Unit,
    edit: () -> Unit,
    onDeleted: () -> Unit,
) {
    val period = OtpGenerator.period(entry)
    val remaining = if (period > 0) OtpGenerator.remaining(period, now) else null
    val code = runCatching { OtpGenerator.code(entry, now) }.getOrNull()
    val context = LocalContext.current
    val view = LocalView.current
    val actions = LocalActions.current
    val scope = rememberCoroutineScope()
    val fav = state.isFavorite(entry)
    var togglingFav by remember(entry.id) { mutableStateOf(false) }

    WearPage(
        title = entry.issuer.ifBlank { words("工具与操作", "Code tools") },
        headerIcon = Icons.Rounded.Tune,
        headerShape = MaterialShapes.Cookie6Sided,
    ) {
        if (code == null) {
            item {
                WearInfoCard(
                    words("参数无效，请编辑后重试。", "Invalid parameters. Edit this code to continue."),
                    icon = Icons.Rounded.Security,
                    polygon = MaterialShapes.SoftBurst,
                    tone = WearActionTone.Error,
                )
            }
        }
        // Official Wear Compose 1.7.2 M3E morphing ButtonGroup: Copy · Hide/Show · Favorite.
        item(key = "__otp_quick_group__") {
            val copySrc = remember { MutableInteractionSource() }
            val visSrc = remember { MutableInteractionSource() }
            val favSrc = remember { MutableInteractionSource() }
            ButtonGroup(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                FilledIconButton(
                    onClick = {
                        code?.let {
                            copyCode(context, it)
                            wearHaptic(view, confirm = true)
                            actions.notify(words("已复制 · 30秒后清除", "Copied · clears in 30s"))
                        }
                    },
                    enabled = code != null,
                    modifier = Modifier.weight(1f).animateWidth(copySrc),
                    interactionSource = copySrc,
                    shapes = IconButtonDefaults.animatedShapes(),
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = words("快捷复制", "Quick copy"))
                }
                FilledTonalIconButton(
                    onClick = {
                        wearHaptic(view)
                        onToggleReveal()
                    },
                    modifier = Modifier.weight(1f).animateWidth(visSrc),
                    interactionSource = visSrc,
                    shapes = IconButtonDefaults.animatedShapes(),
                    colors = if (!revealed) {
                        IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.secondary,
                        )
                    } else {
                        IconButtonDefaults.filledTonalIconButtonColors()
                    },
                ) {
                    Icon(
                        if (revealed) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = words("切换显示", "Toggle visibility"),
                    )
                }
                FilledTonalIconButton(
                    onClick = {
                        if (!togglingFav) {
                            togglingFav = true
                            val nextFav = !fav
                            wearHaptic(view)
                            scope.launch {
                                try {
                                    repository.update {
                                        it.copy(favoriteOverrides = it.favoriteOverrides + (entry.id to !it.isFavorite(entry)))
                                    }
                                    actions.notify(if (nextFav) words("已收藏", "Favorited") else words("已取消收藏", "Unfavorited"))
                                } catch (cancel: kotlinx.coroutines.CancellationException) {
                                    throw cancel
                                } catch (_: Exception) {
                                    actions.message = words("收藏保存失败，请重试。", "Could not save favorite. Retry.")
                                } finally {
                                    togglingFav = false
                                }
                            }
                        }
                    },
                    enabled = !togglingFav,
                    modifier = Modifier.weight(1f).animateWidth(favSrc),
                    interactionSource = favSrc,
                    shapes = IconButtonDefaults.animatedShapes(),
                    colors = if (fav) {
                        IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                            contentColor = MaterialTheme.colorScheme.tertiary,
                        )
                    } else {
                        IconButtonDefaults.filledTonalIconButtonColors()
                    },
                ) {
                    Icon(
                        if (fav) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                        contentDescription = words("切换收藏", "Toggle favorite"),
                    )
                }
            }
        }
        if (entry.type == OtpType.HOTP) {
            item {
                WearAction(
                    words("生成下一个", "Advance counter"),
                    "#${entry.counter}",
                    enabled = entry.counter < Long.MAX_VALUE,
                    icon = Icons.Rounded.FastForward,
                    iconShape = MaterialShapes.Clover4Leaf,
                ) {
                    actions.ask(words("推进 HOTP？", "Advance HOTP?"), words("计数器加一，无法撤销。", "Increases the counter by one. This cannot be undone.")) {
                        repository.saveOtp(entry.copy(counter = entry.counter + 1))
                    }
                }
            }
        }
        if (entry.notes.isNotBlank()) item { WearInfoCard(entry.notes, icon = Icons.AutoMirrored.Rounded.Notes, polygon = MaterialShapes.Arch) }
        item { WearAction(words("编辑", "Edit"), icon = Icons.Rounded.Edit, iconShape = MaterialShapes.Pentagon) { edit() } }
        item {
            WearAction(words("转移密钥二维码", "Transfer secret QR"), enabled = code != null, icon = Icons.Rounded.QrCode2, iconShape = MaterialShapes.Diamond) {
                actions.ask(words("显示永久密钥？", "Show permanent secret?"), words("任何扫描者都可生成验证码。仅向可信设备显示。", "Anyone who scans can generate your codes. Show only to trusted devices.")) {
                    onShowTransfer()
                }
            }
        }
        item {
            WearAction(words("删除本机副本", "Delete local copy"), icon = Icons.Rounded.DeleteOutline, tone = WearActionTone.Error) {
                actions.ask(words("删除验证码？", "Delete code?"), entry.issuer + "\n" + words("Android 上的数据不受影响。", "Android data is unaffected.")) {
                    repository.update {
                        it.copy(
                            vault = it.vault.copy(authenticators = it.vault.authenticators.filterNot { otp -> otp.id == entry.id }),
                            excludedIds = it.excludedIds + entry.id,
                        )
                    }
                    onDeleted()
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable fun OtpDetail(entry: AuthenticatorEntry, state: WearState, repository: WearRepository, edit: () -> Unit, back: () -> Unit) {
    val now = rememberSeconds(state.timeOffset)
    val period = OtpGenerator.period(entry)
    val remaining = if (period > 0) OtpGenerator.remaining(period, now) else null
    val code = runCatching { OtpGenerator.code(entry, now) }.getOrNull()
    val nextCode = if (entry.type != OtpType.HOTP && code != null && remaining != null) runCatching { OtpGenerator.code(entry, now + remaining) }.getOrNull() else null
    val context = LocalContext.current
    val view = LocalView.current
    val actions = LocalActions.current
    var revealed by remember(state.hiddenCodes) { mutableStateOf(!state.hiddenCodes) }
    var transfer by remember { mutableStateOf(false) }
    BackHandler(transfer) { transfer = false }
    if (transfer) {
        OtpTransferQrPage(entry = entry, onHide = { transfer = false })
        return
    }
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { 2 })
    WearHorizontalPager(pagerState = pagerState) { page ->
        if (page == 0) {
            CodeDialPage(
                code = if (revealed) code ?: "—" else "••••••",
                account = entry.account,
                remaining = if (entry.type != OtpType.HOTP && code != null) remaining else null,
                period = period,
                issuer = entry.issuer.ifBlank { entry.account },
                nextCode = nextCode,
                type = entry.type,
                isSteam = entry.type == OtpType.STEAM,
                hidden = !revealed,
                errorNote = if (code == null) words("参数无效 · 左滑编辑", "Invalid parameters · swipe left") else null,
                animate = pagerState.currentPage == 0,
                dialShape = state.dialShape,
                countdownVibration = state.countdownVibration,
                onDialClick = code?.let { activeCode ->
                    {
                        if (!revealed) {
                            wearHaptic(view)
                            revealed = true
                        } else {
                            copyCode(context, activeCode)
                            wearHaptic(view, confirm = true)
                            actions.notify(words("已复制 · 30秒后清除", "Copied · clears in 30s"))
                        }
                    }
                },
            )
        } else {
            OtpToolsPage(
                entry = entry,
                state = state,
                repository = repository,
                now = now,
                revealed = revealed,
                onToggleReveal = { revealed = !revealed },
                onShowTransfer = { transfer = true },
                edit = edit,
                onDeleted = back,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable fun OtpEditor(original: AuthenticatorEntry?, repository: WearRepository, saved: (String) -> Unit) {
    var draft by remember(original?.id) { mutableStateOf(original ?: AuthenticatorEntry(java.util.UUID.randomUUID().toString(), "", "", "")) }
    val input = rememberWatchInput()
    val view = LocalView.current
    val actions = LocalActions.current
    var attemptedSave by remember(original?.id) { mutableStateOf(false) }
    var showAdvanced by remember(original?.id) { mutableStateOf(false) }
    val validation = otpEditorError(draft)
    val advancedExpanded = showAdvanced || (attemptedSave && validation == OtpEditorError.ParametersInvalid)
    WearPage(
        title = if (original == null) words("添加验证码", "Add code") else words("编辑验证码", "Edit code"),
        headerIcon = if (original == null) Icons.Rounded.Add else Icons.Rounded.Edit,
        headerShape = MaterialShapes.Pentagon,
    ) {
        item {
            WearAction(words("导入 URI 或密钥", "Import URI or secret"), icon = Icons.Rounded.QrCodeScanner, iconShape = MaterialShapes.Diamond) {
                input("otpauth://", "", true) { value ->
                    runCatching {
                        val text = value.trim()
                        if (!text.contains("://") && !text.startsWith("{")) draft.copy(secret = text).also { OtpGenerator.validate(it) }
                        else OtpImport.parse(text, draft.id, draft.issuer, draft.account).copy(notes = draft.notes, folder = draft.folder, favorite = draft.favorite, link = draft.link, associatedApp = draft.associatedApp)
                    }.onSuccess { draft = it }.onFailure { actions.message = words("验证码格式或参数无效，请检查永久密钥及类型。", "Invalid code format or parameters. Check the permanent secret and type.") }
                }
            }
        }
        item {
            WearFormField(
                label = words("名称", "Issuer"),
                value = draft.issuer,
                placeholder = words("如 GitHub / Google", "e.g. GitHub / Google"),
                icon = Icons.Rounded.Badge,
                iconShape = MaterialShapes.Pentagon,
                isError = attemptedSave && validation == OtpEditorError.NameRequired,
            ) { input(words("名称", "Issuer"), draft.issuer, false) { draft = draft.copy(issuer = it) } }
        }
        item {
            WearFormField(
                label = words("账号", "Account"),
                value = draft.account,
                placeholder = words("邮箱或用户名", "Email or username"),
                icon = Icons.Rounded.Person,
                iconShape = MaterialShapes.Cookie6Sided,
                isError = attemptedSave && validation == OtpEditorError.NameRequired,
            ) { input(words("账号", "Account"), draft.account, false) { draft = draft.copy(account = it) } }
        }
        item {
            WearFormField(
                label = words("密钥", "Secret"),
                value = if (draft.secret.isBlank()) "" else "••••••",
                placeholder = words("必填 · 输入密钥", "Required · Enter secret"),
                icon = Icons.Rounded.Key,
                iconShape = MaterialShapes.Cookie9Sided,
                secret = true,
                isError = attemptedSave && (validation == OtpEditorError.SecretRequired || validation == OtpEditorError.SecretInvalid),
            ) { input(words("密钥", "Secret"), draft.secret, true) { draft = draft.copy(secret = it) } }
        }
        item {
            WearFormField(
                label = words("类型", "Type"),
                value = draft.type.name,
                icon = Icons.Rounded.Category,
                iconShape = MaterialShapes.Diamond,
                picker = true,
            ) {
                val all = OtpType.entries
                val next = all[(all.indexOf(draft.type) + 1) % all.size]
                draft = draft.copy(type = next, period = if (next == OtpType.MOTP) 10 else 30, digits = if (next == OtpType.STEAM) 5 else 6)
            }
        }
        if (draft.type == OtpType.HOTP) item {
            WearFormField(
                label = words("计数器", "Counter"),
                value = draft.counter.toString(),
                icon = Icons.Rounded.Dialpad,
                iconShape = MaterialShapes.Cookie6Sided,
            ) { input(words("计数器", "Counter"), draft.counter.toString(), false) { v -> v.toLongOrNull()?.takeIf { it >= 0 }?.let { draft = draft.copy(counter = it) } } }
        }
        if (draft.type == OtpType.MOTP || draft.type == OtpType.YANDEX) item {
            WearFormField(
                label = "PIN",
                value = if (draft.pin.isBlank()) "" else "••••",
                placeholder = words("4 位数字 PIN", "4-digit PIN"),
                icon = Icons.Rounded.Pin,
                iconShape = MaterialShapes.Pentagon,
                secret = true,
                isError = attemptedSave && validation == OtpEditorError.PinInvalid,
            ) { input("PIN", draft.pin, true) { draft = draft.copy(pin = it) } }
        }
        if (attemptedSave && validation != null) item { WearInfoCard(otpEditorErrorMessage(validation), icon = Icons.Rounded.Security, polygon = MaterialShapes.SoftBurst, tone = WearActionTone.Error) }
        item {
            WearAction(words("保存", "Save"), enabled = !actions.busy, primary = true, icon = Icons.Rounded.Check, iconShape = MaterialShapes.Sunny) {
                attemptedSave = true
                if (validation != null) actions.message = otpEditorErrorMessage(validation)
                else actions.run {
                    try {
                        repository.saveOtp(draft)
                    } catch (cancel: kotlinx.coroutines.CancellationException) {
                        throw cancel
                    } catch (_: Exception) {
                        actions.message = if (repository.state.value == null) words("应用已锁定，请重新解锁后保存。", "The app is locked. Unlock it before saving.")
                        else words("无法写入本机存储，草稿已保留。请检查可用空间后重试。", "Could not write to local storage. Your draft is kept. Check available space and retry.")
                        return@run
                    }
                    wearHaptic(view, confirm = true)
                    actions.notify(words("已保存", "Saved"))
                    saved(draft.id)
                }
            }
        }
        // Collapsible advanced parameters (Algorithm, Digits, Period, Folder, Notes) keep the form concise on a small watch.
        item(key = "__otp_editor_advanced_toggle__") {
            WearAction(
                title = words("高级参数", "Advanced parameters"),
                subtitle = "${draft.algorithm} · ${draft.digits}${words("位", "d")} · ${draft.period}s",
                icon = if (advancedExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                iconShape = MaterialShapes.Cookie9Sided,
            ) { showAdvanced = !showAdvanced }
        }
        if (advancedExpanded) {
            item {
                WearFormField(
                    label = words("算法", "Algorithm"),
                    value = draft.algorithm,
                    icon = Icons.Rounded.Security,
                    iconShape = MaterialShapes.Clover4Leaf,
                    picker = true,
                ) {
                    val all = listOf("SHA1", "SHA256", "SHA512")
                    draft = draft.copy(algorithm = all[(all.indexOf(draft.algorithm) + 1) % all.size])
                }
            }
            item {
                WearFormField(
                    label = words("位数", "Digits"),
                    value = draft.digits.toString(),
                    icon = Icons.Rounded.Numbers,
                    iconShape = MaterialShapes.Cookie4Sided,
                    isError = attemptedSave && validation == OtpEditorError.ParametersInvalid,
                ) { input(words("位数 1–10", "Digits 1–10"), draft.digits.toString(), false) { v -> v.toIntOrNull()?.takeIf { it in 1..10 }?.let { draft = draft.copy(digits = it) } } }
            }
            item {
                WearFormField(
                    label = words("周期（秒）", "Period (seconds)"),
                    value = draft.period.toString(),
                    icon = Icons.Rounded.Schedule,
                    iconShape = MaterialShapes.Sunny,
                    isError = attemptedSave && validation == OtpEditorError.ParametersInvalid,
                ) { input(words("周期", "Period"), draft.period.toString(), false) { v -> v.toIntOrNull()?.takeIf { it in 1..86400 }?.let { draft = draft.copy(period = it) } } }
            }
            item {
                WearFormField(
                    label = words("文件夹", "Folder"),
                    value = draft.folder,
                    placeholder = words("可选分类", "Optional folder"),
                    icon = Icons.Rounded.Folder,
                    iconShape = MaterialShapes.Arch,
                ) { input(words("文件夹", "Folder"), draft.folder, false) { draft = draft.copy(folder = it) } }
            }
            item {
                WearFormField(
                    label = words("备注", "Notes"),
                    value = draft.notes,
                    placeholder = words("可选备注", "Optional notes"),
                    icon = Icons.AutoMirrored.Rounded.Notes,
                    iconShape = MaterialShapes.Arch,
                ) { input(words("备注", "Notes"), draft.notes, false) { draft = draft.copy(notes = it) } }
            }
        }
    }
}

private fun otpEditorErrorMessage(error: OtpEditorError): String = when (error) {
    OtpEditorError.NameRequired -> words("请填写名称或账号后保存。", "Enter an issuer or account before saving.")
    OtpEditorError.SecretRequired -> words("请填写永久密钥，不是当前的六位验证码。", "Enter the permanent secret, not the current six-digit code.")
    OtpEditorError.ParametersInvalid -> words("OTP 参数无效，请检查类型、算法、位数、周期和计数器。", "Invalid OTP parameters. Check the type, algorithm, digits, period and counter.")
    OtpEditorError.PinInvalid -> words("mOTP 需要四位数字 PIN。", "mOTP requires a four-digit PIN.")
    OtpEditorError.SecretInvalid -> words("密钥格式无效，请检查永久密钥及类型。可使用“导入 URI 或密钥”粘贴完整链接。", "Invalid secret. Check the permanent secret and type, or paste the full link using Import URI or secret.")
}
