package ru.monica.wear.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.pager.rememberPagerState
import androidx.wear.compose.material3.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.monica.wear.MonicaApplication
import ru.monica.wear.model.WearState
import ru.monica.wear.model.isSteamFavorite
import ru.monica.wear.steam.SteamController
import ru.monica.wear.steam.core.SteamIdentityConverter
import ru.monica.wear.steam.core.SteamTotp
import ru.monica.wear.steam.data.SteamAccount
import ru.monica.wear.steam.importer.*
import ru.monica.wear.steam.network.*
import ru.monica.wear.steam.service.SteamLoginImportService
import ru.monica.wear.storage.WearRepository
import ru.monica.wear.utils.StringResolver

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable fun SteamAccounts(state: WearState, open: (Long)->Unit, login: ()->Unit, recovery: ()->Unit, import: ()->Unit) {
    val input=rememberWatchInput()
    var query by remember { mutableStateOf("") }; var folder by remember { mutableStateOf<String?>(null) }
    val folders=state.vault.steamAccounts.map { it.watchFolder }.distinct().sorted()
    WearPage(
        title = "Steam",
        headerIcon = Icons.Rounded.SportsEsports,
        headerShape = MaterialShapes.Clover4Leaf,
        headerTone = WearActionTone.Tertiary,
    ) {
        items(state.vault.steamAccounts.filter { "${it.displayName} ${it.accountName} ${it.visibleSteamId}".contains(query,true) && (folder==null || it.watchFolder==folder) }.sortedBy { it.sortOrder },key={it.id}) { account ->
            WearAction(
                title = account.displayName,
                subtitle = if(account.canUseConfirmations) words("令牌与在线功能","Guard & online features") else words("离线令牌","Offline Guard"),
                icon = Icons.Rounded.SportsEsports,
                iconShape = MaterialShapes.Clover4Leaf,
                tone = WearActionTone.Tertiary,
            ) { open(account.id) }
        }
        item {
            WearSearchBar(
                label = words("搜索账号", "Search accounts"),
                query = query,
                tone = WearActionTone.Tertiary,
                onClear = { query = "" },
            ) { input(words("名称或 SteamID", "Name or SteamID"), query, false) { query = it } }
        }
        if (folders.any { it.isNotBlank() }) item {
            WearFormField(
                label = words("本机文件夹筛选", "Local folder filter"),
                value = folder?.ifBlank { words("未分组", "Unfiled") } ?: words("全部", "All"),
                icon = Icons.Rounded.Folder,
                iconShape = MaterialShapes.Arch,
                tone = WearActionTone.Tertiary,
                picker = true,
            ) { val all = listOf<String?>(null) + folders; folder = all[(all.indexOf(folder) + 1) % all.size] }
        }
        if(state.vault.steamAccounts.isEmpty()) item { EmptyMessage(words("没有 Steam 账号","No Steam accounts"),words("从 Android 同步或导入 maFile。","Sync from Android or import a maFile."),icon=Icons.Rounded.SportsEsports,polygon=MaterialShapes.Clover4Leaf,tone=WearActionTone.Tertiary) }
        item { WearAction(words("导入文件／离线密钥","Import files / offline secret"),icon=Icons.Rounded.FileOpen,iconShape=MaterialShapes.Arch) { import() } }
        item { WearAction(words("Steam 登录 / 添加","Steam sign in / add"),primary=true,icon=Icons.AutoMirrored.Rounded.Login,iconShape=MaterialShapes.Clover4Leaf,tone=WearActionTone.Tertiary) { login() } }
        item { WearAction(words("激活恢复","Enrollment recovery"),icon=Icons.Rounded.Restore,iconShape=MaterialShapes.Cookie4Sided) { recovery() } }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable internal fun SteamDetailsOverlay(account: SteamAccount, onClose: () -> Unit) {
    val context = LocalContext.current
    val view = LocalView.current
    val actions = LocalActions.current
    var recovery by remember(account.id) { mutableStateOf(false) }
    var showMoreIds by remember(account.id) { mutableStateOf(false) }
    val identity = remember(account.steamId) { SteamIdentityConverter.fromSteamId64(account.steamId) }

    fun copyField(label: String, value: String, sensitive: Boolean = false) {
        if (value.isBlank()) return
        copyCode(context, value)
        wearHaptic(view, confirm = true)
        actions.notify(
            if (sensitive) words("已复制 · 30秒后清除", "Copied · clears in 30s")
            else words("已复制 $label", "Copied $label"),
        )
    }

    WearPage(
        title = words("Steam 账号资料", "Steam account info"),
        headerIcon = Icons.Rounded.Badge,
        headerShape = MaterialShapes.Pentagon,
        headerTone = WearActionTone.Tertiary,
    ) {
        item(key = "__steam_info_hint__") {
            WearPillNote(
                text = words("点按任意条目即可复制", "Tap any item to copy"),
                icon = Icons.Rounded.ContentCopy,
            )
        }
        // Core everyday fields — each is one clean tap-to-copy row.
        item(key = "__steam_account_name__") {
            val label = words("账号名", "Account")
            WearAction(
                title = label,
                subtitle = account.accountName.ifBlank { "—" },
                enabled = account.accountName.isNotBlank(),
                icon = Icons.Rounded.Person,
                iconShape = MaterialShapes.Pentagon,
                tone = WearActionTone.Tertiary,
            ) { copyField(label, account.accountName, sensitive = true) }
        }
        if (identity != null) {
            item(key = "__steam_friend_code__") {
                val label = words("好友代码", "Friend code")
                WearAction(
                    title = label,
                    subtitle = identity.accountId,
                    icon = Icons.Rounded.SportsEsports,
                    iconShape = MaterialShapes.Clover4Leaf,
                    tone = WearActionTone.Tertiary,
                ) { copyField(label, identity.accountId) }
            }
        }
        item(key = "__steam_id64__") {
            WearAction(
                title = "SteamID",
                subtitle = account.visibleSteamId.ifBlank { "—" },
                enabled = account.visibleSteamId.isNotBlank(),
                icon = Icons.Rounded.Badge,
                iconShape = MaterialShapes.Cookie6Sided,
                tone = WearActionTone.Tertiary,
            ) { copyField("SteamID", account.visibleSteamId) }
        }
        // Recovery code — single compact row: tap to confirm reveal, tap again to copy.
        item(key = "__steam_recovery_code__") {
            val hasRecovery = !account.revocationCode.isNullOrBlank()
            if (!recovery) {
                WearAction(
                    title = words("恢复码", "Recovery code"),
                    subtitle = if (hasRecovery) words("•••••• · 点击显示", "•••••• · Tap to reveal") else words("未保存", "Not saved"),
                    enabled = hasRecovery,
                    icon = Icons.Rounded.Shield,
                    iconShape = MaterialShapes.SoftBurst,
                ) {
                    actions.ask(
                        words("显示恢复码？", "Reveal recovery code?"),
                        words("恢复码可解除验证器，请勿向他人展示。", "The recovery code can remove your authenticator. Keep it private."),
                    ) { recovery = true }
                }
            } else {
                WearAction(
                    title = words("恢复码 · 点击复制", "Recovery code · Tap to copy"),
                    subtitle = account.revocationCode.orEmpty(),
                    primary = true,
                    icon = Icons.Rounded.ContentCopy,
                    iconShape = MaterialShapes.SoftBurst,
                    tone = WearActionTone.Error,
                ) { copyField(words("恢复码", "Recovery code"), account.revocationCode.orEmpty(), sensitive = true) }
            }
        }
        if (recovery) {
            item(key = "__steam_hide_recovery__") {
                WearAction(
                    title = words("隐藏恢复码", "Hide recovery code"),
                    icon = Icons.Rounded.VisibilityOff,
                    iconShape = MaterialShapes.Cookie4Sided,
                ) { recovery = false }
            }
        }
        // Collapsible technical identifiers (SteamID3, SteamID2, Device ID) to keep the main list uncluttered.
        item(key = "__steam_more_ids_toggle__") {
            WearAction(
                title = words("更多标识", "More IDs"),
                subtitle = if (showMoreIds) {
                    words("收起 SteamID2 / ID3 / 设备标识", "Hide SteamID2 / ID3 / Device")
                } else {
                    words("展开 SteamID2 / ID3 / 设备标识", "Show SteamID2 / ID3 / Device")
                },
                icon = if (showMoreIds) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                iconShape = MaterialShapes.Cookie9Sided,
            ) { showMoreIds = !showMoreIds }
        }
        if (showMoreIds) {
            if (identity != null) {
                item(key = "__steam_id3__") {
                    WearAction(
                        title = "SteamID3",
                        subtitle = identity.steamId3,
                        icon = Icons.Rounded.SportsEsports,
                        iconShape = MaterialShapes.Cookie4Sided,
                    ) { copyField("SteamID3", identity.steamId3) }
                }
                item(key = "__steam_id2__") {
                    WearAction(
                        title = "SteamID2",
                        subtitle = identity.steamId2,
                        icon = Icons.Rounded.SportsEsports,
                        iconShape = MaterialShapes.Cookie4Sided,
                    ) { copyField("SteamID2", identity.steamId2) }
                }
            }
            item(key = "__steam_device_id__") {
                val label = words("设备标识", "Device ID")
                WearAction(
                    title = label,
                    subtitle = account.deviceId.ifBlank { "—" },
                    enabled = account.deviceId.isNotBlank(),
                    subtitleLines = 2,
                    icon = Icons.Rounded.Devices,
                    iconShape = MaterialShapes.Cookie4Sided,
                ) { copyField(label, account.deviceId, sensitive = true) }
            }
        }
        if (identity != null) {
            item(key = "__steam_profile_link__") {
                WearAction(
                    title = words("打开 Steam 个人资料", "Open Steam profile"),
                    icon = Icons.AutoMirrored.Rounded.OpenInNew,
                    iconShape = MaterialShapes.Diamond,
                ) { openWebsite(context, identity.communityProfileUrl, actions) }
            }
        }
        item(key = "__steam_info_back__") {
            WearAction(
                title = words("返回", "Back"),
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                iconShape = MaterialShapes.Arch,
            ) { onClose() }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable internal fun SteamToolsPage(
    account: SteamAccount,
    state: WearState,
    repository: WearRepository,
    steam: SteamController,
    now: Long,
    revealed: Boolean,
    onToggleReveal: () -> Unit,
    openFeature: (String) -> Unit,
    login: () -> Unit,
    onShowDetails: () -> Unit,
    onDeleted: () -> Unit = {},
) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val actions = LocalActions.current
    val input = rememberWatchInput()
    val app = context.applicationContext as MonicaApplication
    val fav = state.isSteamFavorite(account)
    var togglingFav by remember(account.id) { mutableStateOf(false) }
    var exportAccount by remember { mutableStateOf<SteamAccount?>(null) }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        app.endDocumentInteraction()
        val selected = exportAccount
        if (uri != null && selected != null) actions.run {
            withContext(Dispatchers.IO) {
                context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(SteamMaFileBackupCodec.encode(selected).toByteArray()) }
            }
            actions.notify(words("maFile 已导出", "maFile exported"))
        }
        exportAccount = null
    }
    var showMoreOnline by remember(account.id) { mutableStateOf(false) }
    var showAccountManage by remember(account.id) { mutableStateOf(false) }
    val code = runCatching { SteamTotp.generateAuthCode(account.sharedSecret, now) }.getOrNull()

    WearPage(
        title = account.displayName,
        headerIcon = Icons.Rounded.SportsEsports,
        headerShape = MaterialShapes.Clover4Leaf,
        headerTone = WearActionTone.Tertiary,
    ) {
        if (code == null) item { WearInfoCard(words("令牌密钥无效，请重新导入。", "Invalid Guard secret. Import this account again."), icon = Icons.Rounded.Shield, polygon = MaterialShapes.SoftBurst, tone = WearActionTone.Error) }
        // Official Wear Compose 1.7.2 M3E ButtonGroup for 1-tap Guard actions.
        item(key = "__steam_quick_group__") {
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
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.tertiary,
                        contentColor = MaterialTheme.colorScheme.onTertiary,
                    ),
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = words("快捷复制令牌", "Quick copy Guard"))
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
                    Icon(if (revealed) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, contentDescription = words("切换令牌显示", "Toggle Guard visibility"))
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
                                        it.copy(favoriteOverrides = it.favoriteOverrides + ("steam:${account.id}" to !it.isSteamFavorite(account)))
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
                    Icon(if (fav) Icons.Rounded.Star else Icons.Rounded.StarOutline, contentDescription = words("切换 Steam 收藏", "Toggle Steam favorite"))
                }
            }
        }
        // High-frequency everyday actions right at the top.
        item { WearAction(words("交易确认", "Confirmations"), enabled = account.canUseConfirmations, icon = Icons.Rounded.CheckCircle, iconShape = MaterialShapes.Sunny, tone = WearActionTone.Tertiary) { openFeature("confirmations") } }
        item { WearAction(words("登录请求 / 二维码", "Logins / QR link"), enabled = account.canApproveLogins, icon = Icons.AutoMirrored.Rounded.Login, iconShape = MaterialShapes.Diamond) { openFeature("logins") } }
        item { WearAction(words("账号资料与恢复码", "Account info & recovery code"), icon = Icons.Rounded.Badge, iconShape = MaterialShapes.Pentagon) { onShowDetails() } }
        if (!account.canUseConfirmations) item { WearInfoCard(words("在线功能需要正确的 SteamID、确认密钥及有效会话。可重新从手机同步或登录。", "Online features require the correct SteamID, identity secret and valid session. Sync again or sign in."), icon = Icons.Rounded.VerifiedUser, polygon = MaterialShapes.Cookie6Sided) }
        if (!account.hasRealSteamId) item { WearAction(words("补全 SteamID", "Complete SteamID"), icon = Icons.Rounded.Badge, iconShape = MaterialShapes.Pentagon, tone = WearActionTone.Tertiary) {
            input("SteamID / AccountID32", "", false) { value -> actions.run {
                val parsed = SteamMaFileParser().parse(SteamMaFileBackupCodec.encode(account), steamIdOverride = value.trim())
                require(parsed.hasRealSteamId)
                actions.ask(words("绑定此 SteamID？", "Use this SteamID?"), parsed.steamId + "\n" + words("请确认身份与此令牌匹配。离线密钥不变，在线功能仍需要有效会话。", "Confirm this identity matches the Guard. The secret is kept. Online features still need a valid session.")) {
                    repository.update { current ->
                        require(current.vault.steamAccounts.none { it.id != account.id && it.steamId == parsed.steamId })
                        current.copy(vault = current.vault.copy(steamAccounts = current.vault.steamAccounts.map { old ->
                            if (old.id == account.id) old.copy(steamId = parsed.steamId, rawSteamGuardJson = parsed.rawJson) else old
                        }))
                    }
                }
            } }
        } }
        // Collapsible secondary online features (Inventory, Market listings, Authorized devices).
        item(key = "__steam_more_online_toggle__") {
            WearAction(
                title = words("库存 · 市集 · 设备", "Inventory, market & devices"),
                subtitle = if (showMoreOnline) words("点击收起", "Tap to collapse") else words("展开更多在线功能", "Expand online tools"),
                icon = if (showMoreOnline) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                iconShape = MaterialShapes.Gem,
            ) { showMoreOnline = !showMoreOnline }
        }
        if (showMoreOnline) {
            item { WearAction(words("库存", "Inventory"), enabled = account.hasRealSteamId, icon = Icons.Rounded.Inventory2, iconShape = MaterialShapes.Gem) { openFeature("inventory") } }
            item { WearAction(words("我的市集上架", "My market listings"), enabled = account.hasRealSteamId, icon = Icons.Rounded.Storefront, iconShape = MaterialShapes.Diamond) { openFeature("market") } }
            item { WearAction(words("授权设备", "Authorized devices"), enabled = account.hasRealSteamId, icon = Icons.Rounded.Devices, iconShape = MaterialShapes.Cookie9Sided) { openFeature("devices") } }
        }
        // Collapsible account management & danger actions.
        item(key = "__steam_manage_toggle__") {
            WearAction(
                title = words("账号与安全管理", "Account & safety"),
                subtitle = if (showAccountManage) words("点击收起", "Tap to collapse") else words("会话 · 重命名 · 文件夹 · 导出 · 删除", "Session · Rename · Folder · Export · Delete"),
                icon = if (showAccountManage) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                iconShape = MaterialShapes.Cookie9Sided,
            ) { showAccountManage = !showAccountManage }
        }
        if (showAccountManage) {
            item { WearAction(words("登录 / 更新会话", "Sign in / refresh session"), icon = Icons.Rounded.VerifiedUser, iconShape = MaterialShapes.Clover4Leaf) { login() } }
            item { WearAction(words("重命名", "Rename"), icon = Icons.Rounded.Edit, iconShape = MaterialShapes.Pentagon) { input(words("名称", "Name"), account.displayName, false) { title -> actions.run { require(title.isNotBlank()); repository.update { it.copy(vault = it.vault.copy(steamAccounts = it.vault.steamAccounts.map { old -> if (old.id == account.id) old.copy(displayName = title) else old })) }; wearHaptic(view, confirm = true); actions.notify(words("已保存", "Saved")) } } } }
            item { WearAction(words("本机文件夹", "Local folder"), account.watchFolder.ifBlank { words("未分组", "Unfiled") }, icon = Icons.Rounded.Folder, iconShape = MaterialShapes.Arch) {
                input(words("文件夹，留空移到未分组", "Folder; empty for unfiled"), account.watchFolder, false) { value -> actions.run {
                    val target = value.trim(); require(target.length <= 256)
                    repository.update { current -> current.copy(vault = current.vault.copy(steamAccounts = current.vault.steamAccounts.map { if (it.id == account.id) it.copy(watchFolder = target) else it })) }
                    wearHaptic(view, confirm = true)
                    actions.notify(words("已保存", "Saved"))
                } }
            } }
            item { WearAction(words("导出 maFile", "Export maFile"), icon = Icons.Rounded.FileDownload, iconShape = MaterialShapes.Arch) { actions.ask(words("导出明文密钥？", "Export plaintext secrets?"), words("maFile 含完整令牌与会话密钥，请保存在安全位置。", "The maFile contains Guard and session secrets. Save it securely.")) { exportAccount = account; try { app.beginDocumentInteraction(); export.launch(SteamMaFileBackupCodec.fileName(account)) } catch (_: android.content.ActivityNotFoundException) { app.endDocumentInteraction(); exportAccount = null; actions.message = words("此手表没有文件保存器，无法导出。请在 Android 端管理备份。", "This watch has no file provider for export. Manage backups on Android.") } } } }
            item { WearAction(words("删除本机副本", "Delete local copy"), icon = Icons.Rounded.DeleteOutline, tone = WearActionTone.Error) { actions.ask(words("删除 Steam 副本？", "Delete Steam copy?"), account.displayName + "\n" + words("不会解除 Steam 官方验证器。", "Does not remove the authenticator from Steam.")) { repository.update { it.copy(vault = it.vault.copy(steamAccounts = it.vault.steamAccounts.filterNot { a -> a.id == account.id }), excludedIds = it.excludedIds + "steam:${account.id}") }; onDeleted() } } }
            item { WearAction(words("解除 Steam 验证器", "Remove Steam authenticator"), enabled = account.hasRealSteamId && !account.revocationCode.isNullOrBlank() && (!account.accessToken.isNullOrBlank() || !account.refreshToken.isNullOrBlank()), icon = Icons.Rounded.DeleteForever, tone = WearActionTone.Error) { actions.ask(words("解除官方验证器？", "Remove authenticator from Steam?"), account.displayName + "\n" + words("此操作会关闭账号的 Steam Guard 移动验证器并删除手表副本，可能触发交易限制。", "This disables Steam Guard, deletes the watch copy and may cause trade restrictions.")) { val result = steam.withAccount(account.id) { SteamAuthenticatorService(steam.api).remove(it) }; check(result.success); repository.update { it.copy(vault = it.vault.copy(steamAccounts = it.vault.steamAccounts.filterNot { a -> a.id == account.id }), excludedIds = it.excludedIds + "steam:${account.id}") }; actions.message = words("Steam 验证器已解除，请在账号设置中检查安全状态。", "Steam authenticator removed. Check account security in Steam."); onDeleted() } } }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable fun SteamDetail(account: SteamAccount, state: WearState, repository: WearRepository, steam: SteamController, open: (String)->Unit, login: ()->Unit) {
    val now = rememberSeconds(state.timeOffset)
    val context = LocalContext.current
    val view = LocalView.current
    val actions = LocalActions.current
    var revealed by remember(state.hiddenCodes) { mutableStateOf(!state.hiddenCodes) }
    var details by remember { mutableStateOf(false) }
    BackHandler(details) { details = false }
    if (details) {
        SteamDetailsOverlay(account = account, onClose = { details = false })
        return
    }
    val code = runCatching { SteamTotp.generateAuthCode(account.sharedSecret, now) }.getOrNull()
    val remaining = if (code != null) SteamTotp.secondsRemaining(now) else null
    val nextCode = if (code != null && remaining != null) runCatching { SteamTotp.generateAuthCode(account.sharedSecret, now + remaining) }.getOrNull() else null
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { 2 })
    WearHorizontalPager(pagerState = pagerState) { page ->
        if (page == 0) {
            // Page 0: Dedicated full-screen Steam Guard rotating M3E dial.
            CodeDialPage(
                code = if (revealed) code ?: "—" else "•••••",
                account = account.accountName.ifBlank { "Steam Guard" },
                remaining = remaining,
                issuer = account.displayName,
                nextCode = nextCode,
                isSteam = true,
                hidden = !revealed,
                errorNote = if (code == null) words("密钥无效 · 左滑操作", "Invalid secret · swipe left") else null,
                animate = pagerState.currentPage == 0,
                dialShape = state.dialShape,
                countdownVibration = state.countdownVibration,
                onDialClick = code?.let { active ->
                    {
                        if (!revealed) {
                            wearHaptic(view)
                            revealed = true
                        } else {
                            copyCode(context, active)
                            wearHaptic(view, confirm = true)
                            actions.notify(words("已复制 · 30秒后清除", "Copied · clears in 30s"))
                        }
                    }
                },
            )
        } else {
            // Page 1 (swipe left): Steam Guard tools & online actions.
            SteamToolsPage(
                account = account,
                state = state,
                repository = repository,
                steam = steam,
                now = now,
                revealed = revealed,
                onToggleReveal = { revealed = !revealed },
                openFeature = open,
                login = login,
                onShowDetails = { details = true },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable fun SteamConfirmations(id: Long, steam: SteamController) {
    val actions=LocalActions.current; var revision by remember { mutableIntStateOf(0) }; var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    NetworkPage(words("交易确认","Confirmations"),id to revision,{ steam.withAccount(id) { steam.confirmations.fetch(it) } },headerIcon=Icons.Rounded.CheckCircle,headerShape=MaterialShapes.Sunny) { list ->
        if(list.isEmpty()) item { EmptyMessage(words("没有待确认交易","No pending confirmations"),words("稍后下拉刷新或检查 Steam。", "Refresh later or check Steam."),icon=Icons.Rounded.CheckCircle,polygon=MaterialShapes.Sunny,tone=WearActionTone.Tertiary) }
        if(list.isNotEmpty() && selected.isNotEmpty()) {
            for(accept in listOf(true,false)) item(key="confirm-top-$accept") {
                WearAction(
                    title = if(accept) words("批准所选 (${selected.size})","Approve (${selected.size})") else words("拒绝所选 (${selected.size})","Reject (${selected.size})"),
                    primary = accept,
                    icon = if(accept) Icons.Rounded.CheckCircle else Icons.Rounded.Cancel,
                    iconShape = if(accept) MaterialShapes.Sunny else MaterialShapes.SoftBurst,
                    tone = if(accept) WearActionTone.Tertiary else WearActionTone.Error,
                ) { val chosen=list.filter { it.id in selected }; actions.ask(words("核对交易","Review transactions"),chosen.joinToString("\n\n") { it.headline+"\n"+it.summary }) { val result=steam.withAccount(id) { steam.confirmations.respondMultiple(it,chosen,accept) }; selected=emptySet(); revision++; actions.message=words("成功 ${result.ok}，拒绝 ${result.failed}，未知 ${result.unknown}。未知结果请刷新并核对 Steam，不会自动重发。","Succeeded ${result.ok}; rejected ${result.failed}; unknown ${result.unknown}. Refresh and check Steam for unknown results. No automatic replay.") } }
            }
        }
        items(list,key={it.id}) { item ->
            val checked = item.id in selected
            WearAction(
                title = (if(checked)"☑ " else "☐ ")+item.headline,
                subtitle = item.summary+"\n"+java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT,java.text.DateFormat.SHORT).format(java.util.Date(item.creationTime*1000)),
                icon = if(checked) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank,
                iconShape = if(checked) MaterialShapes.Sunny else MaterialShapes.Cookie6Sided,
                tone = if(checked) WearActionTone.Tertiary else WearActionTone.Default,
            ) { selected=if(checked) selected-item.id else selected+item.id }
        }
        if(list.isNotEmpty()) {
            item { WearAction(words("全选 / 清空","Select all / clear"),icon=Icons.Rounded.SelectAll,iconShape=MaterialShapes.Cookie4Sided) { selected=if(selected.size==list.size) emptySet() else list.map { it.id }.toSet() } }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable fun SteamLogins(id: Long, steam: SteamController) {
    val actions=LocalActions.current; val input=rememberWatchInput(); var revision by remember { mutableIntStateOf(0) }
    NetworkPage(words("登录请求","Login requests"),id to revision,{ steam.withAccount(id) { steam.logins.pendingLogins(it) } },headerIcon=Icons.AutoMirrored.Rounded.Login,headerShape=MaterialShapes.Diamond) { list ->
        if(list.isEmpty()) item { EmptyMessage(words("没有待处理登录","No pending logins"),words("也可扫描或输入 Steam 二维码链接。", "You can also approve a Steam QR link below."),icon=Icons.AutoMirrored.Rounded.Login,polygon=MaterialShapes.Diamond,tone=WearActionTone.Tertiary) }
        items(list,key={it.clientId}) { login -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            WearInfoCard(login.deviceName+"\n"+login.location+"\n"+login.ip,icon=Icons.Rounded.Devices,polygon=MaterialShapes.Cookie9Sided,tone=WearActionTone.Tertiary)
            for(approve in listOf(true,false)) WearAction(
                title = if(approve)words("批准登录","Approve login") else words("拒绝登录","Deny login"),
                primary = approve,
                icon = if(approve) Icons.Rounded.CheckCircle else Icons.Rounded.Close,
                iconShape = if(approve) MaterialShapes.Sunny else MaterialShapes.SoftBurst,
                tone = if(approve) WearActionTone.Tertiary else WearActionTone.Error,
            ) { actions.ask(words("核对登录请求","Review login request"),login.deviceName+"\n"+login.location+"\n"+login.ip) { check(steam.withAccount(id) { steam.logins.respondToSession(it,login.clientId,login.version,approve) }); revision++ } }
        } }
        for(approve in listOf(true,false)) item {
            WearAction(
                title = if(approve) words("批准 Steam 二维码链接","Approve Steam QR link") else words("拒绝 Steam 二维码链接","Deny Steam QR link"),
                icon = Icons.Rounded.QrCode2,
                iconShape = MaterialShapes.Diamond,
                tone = if(approve) WearActionTone.Tertiary else WearActionTone.Error,
            ) { input(words("二维码链接","QR link"),"",false) { value ->
                val challenge=SteamQrChallenge.parse(value)
                if(challenge==null) actions.message=words("Steam 二维码链接无效","Invalid Steam QR link") else actions.run(cancellable = true) {
                    val info=steam.withAccount(id) { steam.logins.sessionInfo(it,challenge.clientId) }; requireNotNull(info)
                    actions.ask(if(approve) words("批准二维码登录？","Approve QR login?") else words("拒绝二维码登录？","Deny QR login?"),info.deviceName+"\n"+info.location+"\n"+info.ip) { check(steam.withAccount(id) { steam.logins.respondToQr(it,challenge,approve) }); revision++ }
                }
            } }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable fun SteamDevices(id: Long, steam: SteamController) {
    val actions=LocalActions.current; val input=rememberWatchInput(); val context=LocalContext.current
    var revision by remember { mutableIntStateOf(0) }
    val service=remember { SteamLoginImportService(object: StringResolver { override fun get(resourceId: Int,vararg arguments: Any): String=context.getString(resourceId,*arguments) },steam.httpClient) }
    NetworkPage(words("授权设备","Authorized devices"),id to revision,{ steam.withAccount(id) { steam.devices.fetch(it) } },headerIcon=Icons.Rounded.Devices,headerShape=MaterialShapes.Cookie9Sided) { list ->
        if(list.isEmpty()) item { EmptyMessage(words("没有可见设备","No visible devices"),words("可能需要重新登录以刷新列表。","You may need to sign in again."),icon=Icons.Rounded.Devices,polygon=MaterialShapes.Cookie9Sided,tone=WearActionTone.Tertiary) }
        items(list,key={it.tokenId}) { device -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            WearInfoCard(device.description+(if(device.isCurrent)words("（当前）"," (current)") else "")+"\n"+device.lastSeen?.location.orEmpty()+"\n"+device.lastSeen?.timeSeconds?.let { java.text.DateFormat.getDateTimeInstance().format(java.util.Date(it*1000)) }.orEmpty(),icon=Icons.Rounded.Devices,polygon=MaterialShapes.Cookie9Sided,tone=if(device.isCurrent) WearActionTone.Tertiary else WearActionTone.Default)
            WearAction(words("撤销设备授权","Revoke device"),icon=Icons.Rounded.LinkOff,tone=WearActionTone.Error) { input(words("Steam 密码","Steam password"),"",true) { password ->
                actions.ask(words("撤销此设备？","Revoke this device?"),device.description+"\n"+device.lastSeen?.location.orEmpty()+(if(device.isCurrent)words("\n这也会注销本机 Steam 会话。","\nThis also signs out the current Steam session.") else "")) {
                    val account=steam.withAccount(id) { it }
                    val result=service.revokeAuthorizedDevice(account.accountName,password,account.sharedSecret,device.tokenId)
                    when(result) { is SteamLoginImportService.AuthorizedDeviceRevokeResult.Success -> { revision++; actions.message=words("已撤销授权","Device revoked") }; is SteamLoginImportService.AuthorizedDeviceRevokeResult.Failure -> actions.message=result.message }
                }
            } }
        } }
    }
}
