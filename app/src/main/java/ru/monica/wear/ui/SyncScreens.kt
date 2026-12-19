package ru.monica.wear.ui

import android.animation.ValueAnimator
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NoPhotography
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.toShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.material3.LinearProgressIndicator
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ProgressIndicatorDefaults
import androidx.wear.compose.material3.SwitchButton
import androidx.wear.compose.material3.Text
import kotlinx.coroutines.launch
import ru.monica.wear.R
import ru.monica.wear.model.*
import ru.monica.wear.storage.WearRepository
import ru.monica.wear.sync.WearLanSync
import ru.monica.wear.sync.WearLocalNetwork

@Composable
private fun rememberWifiConnected(): Boolean {
    val context = LocalContext.current
    val cm = remember(context) { context.getSystemService(ConnectivityManager::class.java) }
    fun check(): Boolean = runCatching {
        cm?.allNetworks?.any { net ->
            cm.getNetworkCapabilities(net)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        } == true
    }.getOrDefault(true)
    var connected by remember { mutableStateOf(check()) }
    DisposableEffect(cm) {
        if (cm == null) return@DisposableEffect onDispose {}
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { connected = check() }
            override fun onLost(network: Network) { connected = check() }
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) { connected = check() }
        }
        val registered = runCatching { cm.registerDefaultNetworkCallback(callback); true }.getOrDefault(false)
        connected = check()
        onDispose { if (registered) runCatching { cm.unregisterNetworkCallback(callback) } }
    }
    return connected
}

@Composable
private fun syncErrorText(code: String): String = when (code) {
    "native_unavailable" -> stringResource(R.string.sync_native_unavailable)
    "sync_timeout" -> words(
        "连接超时。请确保手机和手表在同一 WiFi，在手机 Monica 打开「附近设备同步」并点击「立即同步」，或使用下方「指定 IP 接收」。",
        "Timed out. Keep both devices on the same WiFi, tap Sync now on Android Monica, or use Receive via IP below.",
    )
    "no_wifi_address" -> words(
        "未获取到手表局域网 IP。请先连接与手机相同的 WiFi 后重试。",
        "No local WiFi IP found. Connect the watch to the same WiFi as your phone and retry.",
    )
    "local_network_only" -> words(
        "仅支持局域网 IPv4 地址（例如 192.168.1.10）。",
        "Enter a local IPv4 address only (for example 192.168.1.10).",
    )
    "invalid_invitation" -> words(
        "配对链接无效，请粘贴手机显示的 monica-lan:2: 链接。",
        "Invalid pairing link. Enter the monica-lan:2: link shown on Android.",
    )
    "connection_failed", "connection_closed", "handshake_failed" -> words(
        "无法连接手机。请检查路由器是否开启 AP 隔离，或改用手机热点后重试。",
        "Could not reach the phone. Check router AP isolation or try a phone hotspot.",
    )
    "sync_direction_conflict" -> words(
        "手机当前为仅接收模式，请在手机将同步方向改为「双向」或「仅发送」。",
        "Phone is set to receive-only. Switch Android sync direction to Bidirectional or Send only.",
    )
    "wear_transfer_limit" -> words(
        "同步数据包超出手表容量上限。",
        "Sync bundle exceeds watch transfer limit.",
    )
    else -> words(
        "同步失败（$code）。请保持手机「附近设备同步」页面在前台后重试。",
        "Sync failed ($code). Keep Nearby device sync open on your phone and retry.",
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable fun SyncScreen(state: WearState, sync: WearLanSync, repository: WearRepository) {
    val progress by sync.state.collectAsState()
    val onlinePeers by sync.onlinePeers.collectAsState()
    val actions = LocalActions.current
    val input = rememberWatchInput()
    val context = LocalContext.current
    val wifiConnected = rememberWifiConnected()
    val localIp = remember(wifiConnected, progress.phase) {
        WearLocalNetwork.localIpv4Addresses(context).firstOrNull().orEmpty()
    }
    DisposableEffect(state.deviceId, state.phones) {
        if (state.phones.isNotEmpty()) {
            sync.startPresence(state.deviceId, state.phones)
        } else {
            sync.stopPresence()
        }
        onDispose { sync.stopPresence() }
    }
    DisposableEffect(Unit) { onDispose { sync.cancel(); sync.stopPresence() } }
    val active = progress.phase in listOf(
        SyncPhase.Discovering,
        SyncPhase.Connecting,
        SyncPhase.Receiving,
        SyncPhase.Applying,
        SyncPhase.Pairing,
    )
    KeepScreenOn(active || progress.invitation.isNotBlank())

    WearPage(
        title = words("WiFi 同步", "WiFi sync"),
        headerIcon = Icons.Rounded.Wifi,
        headerShape = MaterialShapes.Sunny,
    ) {
        // Expressive M3E Sync Status Hero.
        item(key = "__sync_status_hero__") {
            when {
                active -> {
                    Column(
                        Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (ValueAnimator.areAnimatorsEnabled()) {
                            ContainedLoadingIndicator(
                                modifier = Modifier.size(44.dp),
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                indicatorColor = MaterialTheme.colorScheme.primary,
                            )
                        } else {
                            ContainedLoadingIndicator(
                                progress = { 0f },
                                modifier = Modifier.size(44.dp),
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                indicatorColor = MaterialTheme.colorScheme.primary,
                            )
                        }
                        if (progress.phase == SyncPhase.Receiving && progress.total > 0) {
                            val ratio = (progress.transferred.toFloat() / progress.total.toFloat()).coerceIn(0f, 1f)
                            LinearProgressIndicator(
                                progress = { ratio },
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                                colors = ProgressIndicatorDefaults.colors(
                                    indicatorColor = MaterialTheme.colorScheme.primary,
                                    trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                ),
                            )
                        }
                        val statusText = when (progress.phase) {
                            SyncPhase.Pairing -> words("等待手机扫码连接", "Waiting for phone to scan")
                            SyncPhase.Discovering -> words("正在局域网搜索手机", "Searching for phone") +
                                if (progress.detail.isNotBlank()) " · ${progress.detail}" else ""
                            SyncPhase.Applying -> words("正在保存加密数据", "Saving encrypted data")
                            SyncPhase.Receiving -> "${progress.transferred / 1024} / ${progress.total / 1024} KiB"
                            else -> words("等待/连接手机", "Connecting to phone") +
                                if (progress.detail.isNotBlank()) " · ${progress.detail}" else ""
                        }
                        WearPillNote(text = statusText, icon = Icons.Rounded.Sync)
                    }
                }
                progress.phase == SyncPhase.Complete -> {
                    val summary = if (progress.message == "paired") {
                        words(
                            "配对成功。请点下方「手动接收」，并在手机 Monica 点击「立即同步」。",
                            "Paired. Tap Receive now below and tap Sync now on Android Monica.",
                        )
                    } else {
                        val base = words(
                            "同步完成：${progress.syncedOtp} 条验证码、${progress.syncedSteam} 个 Steam。",
                            "Synced ${progress.syncedOtp} codes and ${progress.syncedSteam} Steam accounts.",
                        )
                        if (progress.skipped > 0) {
                            base + words("（已跳过 ${progress.skipped} 条异常记录）", " (${progress.skipped} invalid skipped)")
                        } else {
                            base
                        }
                    }
                    WearInfoCard(
                        text = summary,
                        icon = Icons.Rounded.CheckCircle,
                        polygon = MaterialShapes.Sunny,
                        tone = WearActionTone.Tertiary,
                    )
                }
                progress.phase == SyncPhase.Failed -> {
                    WearInfoCard(
                        text = syncErrorText(progress.message),
                        icon = Icons.Rounded.WarningAmber,
                        polygon = MaterialShapes.SoftBurst,
                        tone = WearActionTone.Error,
                    )
                }
                else -> {
                    WearInfoCard(
                        text = if (state.phones.isEmpty()) {
                            words(
                                "手表和手机连接同一 WiFi。手机 Monica → 附近设备同步，扫描手表二维码或手动输入配对链接。",
                                "Connect both devices to the same WiFi. Open Nearby device sync in Android Monica to scan the watch QR or enter a link.",
                            )
                        } else {
                            words(
                                "请同时打开手机「附近设备同步」并点击下方「手动接收」。若路由器屏蔽发现，请用「指定 IP 接收」。",
                                "Open Nearby device sync on your phone, then tap Receive now below. Use Receive via IP if discovery is blocked.",
                            )
                        },
                        icon = Icons.Rounded.Wifi,
                        polygon = MaterialShapes.Clover4Leaf,
                    )
                }
            }
        }
        item(key = "__sync_wifi_status__") {
            if (wifiConnected) {
                val label = if (localIp.isNotBlank()) {
                    words("WiFi 已连接 · $localIp", "WiFi · $localIp")
                } else {
                    words("WiFi 已连接 · 局域网就绪", "WiFi connected · LAN ready")
                }
                WearPillNote(label, icon = Icons.Rounded.Wifi)
            } else {
                WearInfoCard(
                    text = words(
                        "手表未连接 WiFi。请先在手表设置中连接与手机相同的 WiFi，否则局域网同步无法发现手机。",
                        "Watch is not on WiFi. Connect to the same WiFi as your phone in watch Settings so LAN sync can find it.",
                    ),
                    icon = Icons.Rounded.WarningAmber,
                    polygon = MaterialShapes.SoftBurst,
                    tone = WearActionTone.Error,
                )
            }
        }
        if (progress.invitation.isNotBlank()) {
            item { PairingQr(progress.invitation) }
            if (progress.detail.isNotBlank()) {
                item { WearPillNote(progress.detail, icon = Icons.Rounded.Wifi) }
            }
            item { WearPillNote(words("一次性密钥 · 3 分钟有效", "One-time key · valid 3 min"), icon = Icons.Rounded.Schedule) }
        }
        if (progress.phase == SyncPhase.Reviewing) {
            item {
                WearInfoCard(
                    text = words("手机删除了 ${progress.deletions} 个条目。是否同时删除手表副本？", "The phone deleted ${progress.deletions} entries. Delete the watch copies too?"),
                    icon = Icons.Rounded.DeleteSweep,
                    polygon = MaterialShapes.SoftBurst,
                    tone = WearActionTone.Error,
                )
            }
            item { WearAction(words("同步删除", "Apply deletions"), primary = true, icon = Icons.Rounded.DeleteSweep, tone = WearActionTone.Error) { sync.review(true) } }
            item { WearAction(words("保留手表副本", "Keep watch copies"), icon = Icons.Rounded.Shield, iconShape = MaterialShapes.Pentagon) { sync.review(false) } }
        }
        if (active) {
            item { WearAction(words("取消", "Cancel"), icon = Icons.Rounded.Close, iconShape = MaterialShapes.Cookie4Sided) { sync.cancel() } }
        } else {
            // Manual receive actions come first whenever a phone is already paired.
            items(state.phones, key = { "receive-" + it.deviceId }) { phone ->
                val isOnline = phone.deviceId in onlinePeers
                val subtitle = when {
                    isOnline -> words("在线 · 点击立即接收", "Online · tap to receive")
                    phone.address.isNotBlank() -> words("手动接收 · ${phone.address}", "Receive · ${phone.address}")
                    else -> words("从此手机接收", "Receive from this phone")
                }
                WearAction(
                    title = words("手动接收", "Receive now") + " · " + phone.name,
                    subtitle = subtitle,
                    primary = true,
                    icon = Icons.Rounded.Download,
                    iconShape = MaterialShapes.Sunny,
                ) { sync.synchronize(phone) }
            }
            items(state.phones, key = { "ip-" + it.deviceId }) { phone ->
                WearAction(
                    title = words("指定 IP 接收", "Receive via IP") + " · " + phone.name,
                    subtitle = phone.address.ifBlank { words("输入手机局域网 IP", "Enter phone LAN IP") },
                    icon = Icons.Rounded.PhoneAndroid,
                    iconShape = MaterialShapes.Clover4Leaf,
                    tone = WearActionTone.Tertiary,
                ) {
                    input(
                        words("手机局域网 IP（如 192.168.1.5）", "Phone LAN IP (e.g. 192.168.1.5)"),
                        phone.address,
                        false,
                    ) { entered ->
                        val trimmed = entered.trim()
                        if (trimmed.isNotBlank()) sync.synchronize(phone, overrideAddress = trimmed)
                    }
                }
            }
            item {
                WearAction(
                    title = words("配对新手机", "Pair new phone"),
                    primary = state.phones.isEmpty(),
                    icon = Icons.Rounded.QrCode2,
                    iconShape = MaterialShapes.Diamond,
                ) { sync.startPairing() }
            }
            item {
                WearAction(
                    title = words("手动输入配对链接", "Connect with link"),
                    subtitle = words("输入手机 monica-lan:2: 链接", "Enter Android monica-lan:2: link"),
                    icon = Icons.Rounded.Link,
                    iconShape = MaterialShapes.Arch,
                ) {
                    input(
                        words("粘贴配对链接", "Enter pairing link"),
                        "monica-lan:2:",
                        false,
                    ) { entered ->
                        val trimmed = entered.trim()
                        if (trimmed.isNotBlank()) sync.connectWithInvitation(trimmed)
                    }
                }
            }
            items(state.phones, key = { "forget-" + it.deviceId }) { phone ->
                WearAction(
                    title = words("取消配对", "Forget") + " · " + phone.name,
                    icon = Icons.Rounded.LinkOff,
                    tone = WearActionTone.Error,
                ) {
                    actions.ask(words("取消信任？", "Forget phone?"), phone.name) {
                        repository.update { it.copy(phones = it.phones.filterNot { p -> p.deviceId == phone.deviceId }) }
                    }
                }
            }
        }
        item { WearNote(words("手表仅接收验证码与 Steam。手表上的编辑不会回写手机。同步期间请保持此页面打开。", "The watch receives codes and Steam accounts. Watch edits do not write back to the phone. Keep this page open while syncing.")) }
        state.vault.lastSyncedAt?.let { time ->
            item {
                WearPillNote(
                    words("上次同步：", "Last sync: ") + java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.SHORT).format(java.util.Date(time)),
                    icon = Icons.Rounded.Schedule,
                )
            }
        }
    }
}

@Composable fun PairingQr(value: String, description: String=words("一次性配对二维码","One-time pairing QR code")) {
    KeepScreenOn(true)
    val configuration=LocalConfiguration.current
    val size=minOf(136f,minOf(configuration.screenWidthDp,configuration.screenHeightDp)*0.58f).dp
    val bitmap=remember(value) { runCatching {
        val matrix=com.google.zxing.MultiFormatWriter().encode(value,com.google.zxing.BarcodeFormat.QR_CODE,420,420,mapOf(com.google.zxing.EncodeHintType.MARGIN to 2))
        android.graphics.Bitmap.createBitmap(420,420,android.graphics.Bitmap.Config.ARGB_8888).apply { val pixels=IntArray(420*420) { index -> if(matrix[index%420,index/420]) android.graphics.Color.BLACK else android.graphics.Color.WHITE }; setPixels(pixels,0,420,0,0,420,420) }
    }.getOrNull() }
    if(bitmap!=null) {
        val qrFrame = RoundedCornerShape(22.dp)
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Box(
                modifier = Modifier
                    .clip(qrFrame)
                    .background(Color.White, qrFrame)
                    .border(BorderStroke(2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)), qrFrame)
                    .padding(6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Image(bitmap.asImageBitmap(),contentDescription=description,modifier=Modifier.size(size))
            }
        }
    } else WearNote(words("内容过长，无法生成二维码。请使用文件备份或 WiFi 同步。","Content is too long for a QR. Use a file backup or WiFi sync."),true)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable fun SettingsScreen(
    state: WearState,
    repository: WearRepository,
    openDialShape: () -> Unit = {},
    lock: () -> Unit,
) {
    val actions = LocalActions.current
    val input = rememberWatchInput()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val view = LocalView.current
    var savingToggle by remember { mutableStateOf(false) }
    WearPage(
        title = words("设置","Settings"),
        headerIcon = Icons.Rounded.Settings,
        headerShape = MaterialShapes.Flower,
    ) {
        // Customizable rotating dial shape picker (curated radially-symmetric official M3E shapes).
        item {
            WearAction(
                title = words("表盘形状", "Dial shape"),
                subtitle = dialShapeLabel(state.dialShape),
                icon = Icons.Rounded.AutoAwesome,
                iconShape = dialShapePolygon(state.dialShape),
                tone = WearActionTone.Tertiary,
            ) { openDialShape() }
        }
        // Official Wear Compose 1.7.2 M3E SwitchButton for last-5s countdown heartbeat vibration.
        item {
            SwitchButton(
                checked = state.countdownVibration,
                onCheckedChange = { enabled ->
                    if (!savingToggle) {
                        savingToggle = true
                        if (enabled) wearCountdownTick(context, view) else wearHaptic(view)
                        scope.launch {
                            try {
                                repository.update { it.copy(countdownVibration = enabled) }
                            } catch (cancel: kotlinx.coroutines.CancellationException) {
                                throw cancel
                            } catch (_: Exception) {
                                actions.message = words("设置保存失败，请重试。", "Could not save setting. Retry.")
                            } finally {
                                savingToggle = false
                            }
                        }
                    }
                },
                enabled = !savingToggle,
                modifier = Modifier.fillMaxWidth(),
                icon = {
                    ExpressiveShapeBadge(
                        icon = Icons.Rounded.Vibration,
                        polygon = MaterialShapes.SoftBurst,
                        size = 26.dp,
                        iconSize = 14.dp,
                        containerColor = if (state.countdownVibration) MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.85f) else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
                        iconTint = if (state.countdownVibration) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
                    )
                },
                secondaryLabel = { Text(if (state.countdownVibration) words("最后 5 秒震动", "Last 5s tick") else words("已关闭", "Off"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                label = { Text(words("倒计时 5 秒震动", "5s expiry vibration"), maxLines = 2, overflow = TextOverflow.Ellipsis) },
            )
        }
        // Official Wear Compose 1.7.2 M3E SwitchButton for hiding codes by default (non-blocking).
        item {
            SwitchButton(
                checked = state.hiddenCodes,
                onCheckedChange = { checked ->
                    if (!savingToggle) {
                        savingToggle = true
                        wearHaptic(view)
                        scope.launch {
                            try {
                                repository.update { it.copy(hiddenCodes = checked) }
                            } catch (cancel: kotlinx.coroutines.CancellationException) {
                                throw cancel
                            } catch (_: Exception) {
                                actions.message = words("设置保存失败，请重试。", "Could not save setting. Retry.")
                            } finally {
                                savingToggle = false
                            }
                        }
                    }
                },
                enabled = !savingToggle,
                modifier = Modifier.fillMaxWidth(),
                icon = {
                    ExpressiveShapeBadge(
                        icon = if (state.hiddenCodes) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        polygon = MaterialShapes.Cookie6Sided,
                        size = 26.dp,
                        iconSize = 14.dp,
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
                        iconTint = MaterialTheme.colorScheme.primary,
                    )
                },
                secondaryLabel = { Text(if (state.hiddenCodes) words("已开启", "On") else words("已关闭", "Off"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                label = { Text(words("默认隐藏验证码", "Hide codes by default"), maxLines = 2, overflow = TextOverflow.Ellipsis) },
            )
        }
        // Official Wear Compose 1.7.2 M3E SwitchButton for screenshot protection (FLAG_SECURE).
        item {
            val blockScreenshots = !state.allowScreenshots
            SwitchButton(
                checked = blockScreenshots,
                onCheckedChange = { block ->
                    if (!savingToggle) {
                        savingToggle = true
                        wearHaptic(view)
                        scope.launch {
                            try {
                                repository.update { it.copy(allowScreenshots = !block) }
                            } catch (cancel: kotlinx.coroutines.CancellationException) {
                                throw cancel
                            } catch (_: Exception) {
                                actions.message = words("设置保存失败，请重试。", "Could not save setting. Retry.")
                            } finally {
                                savingToggle = false
                            }
                        }
                    }
                },
                enabled = !savingToggle,
                modifier = Modifier.fillMaxWidth(),
                icon = {
                    ExpressiveShapeBadge(
                        icon = if (blockScreenshots) Icons.Rounded.NoPhotography else Icons.Rounded.PhotoCamera,
                        polygon = MaterialShapes.Pentagon,
                        size = 26.dp,
                        iconSize = 14.dp,
                        containerColor = if (blockScreenshots) MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.85f) else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
                        iconTint = if (blockScreenshots) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
                    )
                },
                secondaryLabel = { Text(if (blockScreenshots) words("已禁止截屏", "Blocked") else words("允许截屏", "Allowed"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                label = { Text(words("防截屏保护", "Block screenshots"), maxLines = 2, overflow = TextOverflow.Ellipsis) },
            )
        }
        item {
            val graceOptions = listOf(0, 30, 60, 180)
            val currentGrace = state.autoLockSeconds
            val graceLabel = when (currentGrace) {
                0 -> words("立即锁定", "Immediately")
                30 -> words("30 秒后", "After 30 s")
                60 -> words("1 分钟后", "After 1 min")
                180 -> words("3 分钟后", "After 3 min")
                else -> words("${currentGrace} 秒后", "After ${currentGrace} s")
            }
            WearFormField(
                label = words("后台自动锁定", "Auto-lock delay"),
                value = graceLabel,
                icon = Icons.Rounded.Lock,
                iconShape = MaterialShapes.Cookie12Sided,
                picker = true,
            ) {
                if (!savingToggle) {
                    val idx = graceOptions.indexOf(currentGrace)
                    val next = graceOptions[(idx + 1) % graceOptions.size]
                    savingToggle = true
                    wearHaptic(view)
                    scope.launch {
                        try {
                            repository.update { it.copy(autoLockSeconds = next) }
                        } catch (cancel: kotlinx.coroutines.CancellationException) {
                            throw cancel
                        } catch (_: Exception) {
                            actions.message = words("设置保存失败，请重试。", "Could not save setting. Retry.")
                        } finally {
                            savingToggle = false
                        }
                    }
                }
            }
        }
        item {
            WearFormField(
                label = words("时间偏移（秒）", "Time offset (seconds)"),
                value = state.timeOffset.toString(),
                icon = Icons.Rounded.Schedule,
                iconShape = MaterialShapes.Cookie9Sided,
            ) { input(words("时间偏移 −300 到 300", "Time offset −300 to 300"), state.timeOffset.toString(), false) { v -> v.toIntOrNull()?.takeIf { it in -300..300 }?.let { offset -> actions.run { repository.update { it.copy(timeOffset = offset) } } } } }
        }
        item { WearAction(words("恢复已隐藏的同步条目","Restore hidden synced entries"),state.excludedIds.size.toString(),icon=Icons.Rounded.Restore,iconShape=MaterialShapes.Clover4Leaf) { actions.run { repository.update { it.copy(excludedIds=emptySet()) }; actions.message=words("下次同步会重新接收。","Entries will be received again on the next sync.") } } }
        item { WearAction(words("锁定","Lock"),icon=Icons.Rounded.Lock,iconShape=MaterialShapes.Cookie12Sided) { lock() } }
        item { WearAction(words("清除本机数据","Clear local data"),icon=Icons.Rounded.DeleteForever,tone=WearActionTone.Error) { actions.ask(words("清除全部本机数据？","Clear all local data?"),words("删除手表上的验证码、Steam 账号、激活恢复资料和手机配对。手机数据不受影响。请先确认已有备份。","Removes codes, Steam accounts, enrollment recovery and paired phones from this watch. Phone data is unaffected. Check your backup first.")) { repository.clearLocalData(); lock() } } }
        item {
            WearInfoCard(
                text = words("退到后台后自动锁定。数据仅保存在本机加密存储中。","Automatically locks in the background. Data is encrypted locally."),
                icon = Icons.Rounded.Shield,
                polygon = MaterialShapes.Pentagon,
            )
        }
        item {
            WearInfoCard(
                text = "Monica Wear 1.0.0\n" + words("开源许可证：MIT，Android 协议来源见项目文档。", "MIT license. Android protocol sources documented in the project."),
                icon = Icons.Rounded.Info,
                polygon = MaterialShapes.Sunny,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable fun DialShapeScreen(
    state: WearState,
    repository: WearRepository,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val actions = LocalActions.current
    var saving by remember { mutableStateOf(false) }
    val previewShape = dialShapePolygon(state.dialShape).toShape()
    val rotation: Float = if (ValueAnimator.areAnimatorsEnabled()) {
        val transition = rememberInfiniteTransition(label = "dial-shape-preview-spin")
        val angle by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 12_000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "preview-angle",
        )
        angle
    } else {
        0f
    }

    WearPage(
        title = words("表盘形状", "Dial shape"),
        headerIcon = Icons.Rounded.AutoAwesome,
        headerShape = dialShapePolygon(state.dialShape),
        headerTone = WearActionTone.Tertiary,
    ) {
        // Live rotating preview of the selected shape so the user can inspect rotation smoothness.
        item(key = "__dial_shape_preview__") {
            Box(
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier.size(92.dp).testTag("dial-shape-preview"),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { rotationZ = rotation }
                            .clip(previewShape)
                            .background(MaterialTheme.colorScheme.primaryContainer, previewShape),
                    )
                    Text(
                        text = "123 456",
                        style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        maxLines = 1,
                    )
                }
            }
        }
        item(key = "__dial_shape_note__") {
            WearPillNote(
                text = words("仅收录中心对称可优雅旋转的形状", "Radially symmetric rotating shapes"),
                icon = Icons.Rounded.AutoAwesome,
            )
        }
        items(DialShapePreset.entries, key = { it.name }) { preset ->
            val selected = state.dialShape == preset
            WearAction(
                title = dialShapeLabel(preset),
                subtitle = if (selected) words("当前使用", "Selected") else "",
                enabled = !saving,
                primary = selected,
                icon = if (selected) Icons.Rounded.Check else Icons.Rounded.AutoAwesome,
                iconShape = dialShapePolygon(preset),
                tone = if (selected) WearActionTone.Tertiary else WearActionTone.Default,
            ) {
                if (!saving && !selected) {
                    saving = true
                    wearHaptic(view, confirm = true)
                    scope.launch {
                        try {
                            repository.update { it.copy(dialShape = preset) }
                        } catch (cancel: kotlinx.coroutines.CancellationException) {
                            throw cancel
                        } catch (_: Exception) {
                            actions.message = words("保存失败，请重试。", "Could not save shape. Retry.")
                        } finally {
                            saving = false
                        }
                    }
                }
            }
        }
        item(key = "__dial_shape_back__") {
            WearAction(
                title = words("返回", "Back"),
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                iconShape = MaterialShapes.Arch,
            ) { onBack() }
        }
    }
}
