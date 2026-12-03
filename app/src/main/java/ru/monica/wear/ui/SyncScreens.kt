package ru.monica.wear.ui

import android.animation.ValueAnimator
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Info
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
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.material3.LinearProgressIndicator
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ProgressIndicatorDefaults
import androidx.wear.compose.material3.SwitchButton
import androidx.wear.compose.material3.Text
import kotlinx.coroutines.launch
import ru.monica.wear.model.*
import ru.monica.wear.storage.WearRepository
import ru.monica.wear.sync.WearLanSync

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

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable fun SyncScreen(state: WearState, sync: WearLanSync, repository: WearRepository) {
    val progress by sync.state.collectAsState()
    val actions=LocalActions.current
    val wifiConnected = rememberWifiConnected()
    DisposableEffect(Unit) { onDispose { sync.cancel() } }
    val active = progress.phase in listOf(SyncPhase.Connecting, SyncPhase.Receiving, SyncPhase.Applying, SyncPhase.Pairing)
    KeepScreenOn(active || progress.invitation.isNotBlank())

    WearPage(
        title = words("WiFi 同步","WiFi sync"),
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
                        WearPillNote(
                            text = when (progress.phase) {
                                SyncPhase.Pairing -> words("等待手机连接", "Waiting for phone")
                                SyncPhase.Applying -> words("正在保存数据", "Saving data")
                                SyncPhase.Receiving -> "${progress.transferred / 1024} / ${progress.total / 1024} KiB"
                                else -> words("正在连接手机", "Connecting to phone")
                            },
                            icon = Icons.Rounded.Sync,
                        )
                    }
                }
                progress.phase == SyncPhase.Complete -> {
                    WearInfoCard(
                        text = if (progress.message == "paired") words("配对成功。请在手机发起同步，然后点下方手机接收数据。", "Paired. Start sync on your phone, then tap the phone below to receive data.") else words("数据已同步并加密保存。", "Data synced and saved encrypted."),
                        icon = Icons.Rounded.CheckCircle,
                        polygon = MaterialShapes.Sunny,
                        tone = WearActionTone.Tertiary,
                    )
                }
                progress.phase == SyncPhase.Failed -> {
                    WearInfoCard(
                        text = words("同步失败", "Sync failed") + " · " + progress.message,
                        icon = Icons.Rounded.WarningAmber,
                        polygon = MaterialShapes.SoftBurst,
                        tone = WearActionTone.Error,
                    )
                }
                else -> {
                    WearInfoCard(
                        text = words("手表和手机连接同一 WiFi。手机 Monica → 附近设备同步，扫描手表二维码完成配对。", "Connect both devices to the same WiFi. In Android Monica, open Nearby device sync and scan the watch QR code."),
                        icon = Icons.Rounded.Wifi,
                        polygon = MaterialShapes.Clover4Leaf,
                    )
                }
            }
        }
        item(key = "__sync_wifi_status__") {
            if (wifiConnected) {
                WearPillNote(words("WiFi 已连接 · 局域网就绪", "WiFi connected · LAN ready"), icon = Icons.Rounded.Wifi)
            } else {
                WearInfoCard(
                    text = words("手表未连接 WiFi。请先在手表设置中连接与手机相同的 WiFi，否则局域网同步无法发现手机。", "Watch is not on WiFi. Connect to the same WiFi as your phone in watch Settings so LAN sync can find it."),
                    icon = Icons.Rounded.WarningAmber,
                    polygon = MaterialShapes.SoftBurst,
                    tone = WearActionTone.Error,
                )
            }
        }
        if(progress.invitation.isNotBlank()) {
            item { PairingQr(progress.invitation) }
            item { WearPillNote(words("一次性密钥 · 3 分钟有效","One-time key · valid 3 min"),icon=Icons.Rounded.Schedule) }
        }
        if(progress.phase==SyncPhase.Reviewing) {
            item {
                WearInfoCard(
                    text = words("手机删除了 ${progress.deletions} 个条目。是否同时删除手表副本？","The phone deleted ${progress.deletions} entries. Delete the watch copies too?"),
                    icon = Icons.Rounded.DeleteSweep,
                    polygon = MaterialShapes.SoftBurst,
                    tone = WearActionTone.Error,
                )
            }
            item { WearAction(words("同步删除","Apply deletions"),primary=true,icon=Icons.Rounded.DeleteSweep,tone=WearActionTone.Error) { sync.review(true) } }
            item { WearAction(words("保留手表副本","Keep watch copies"),icon=Icons.Rounded.Shield,iconShape=MaterialShapes.Pentagon) { sync.review(false) } }
        }
        if(active) {
            item { WearAction(words("取消","Cancel"),icon=Icons.Rounded.Close,iconShape=MaterialShapes.Cookie4Sided) { sync.cancel() } }
        } else {
            item { WearAction(words("配对新手机","Pair new phone"),primary=true,icon=Icons.Rounded.QrCode2,iconShape=MaterialShapes.Diamond) { sync.startPairing() } }
            items(state.phones,key={it.deviceId}) { phone -> WearAction(phone.name,words("从此手机接收","Receive from this phone"),icon=Icons.Rounded.PhoneAndroid,iconShape=MaterialShapes.Clover4Leaf,tone=WearActionTone.Tertiary) { sync.synchronize(phone) } }
            items(state.phones,key={"forget-"+it.deviceId}) { phone -> WearAction(words("取消配对","Forget")+" · "+phone.name,icon=Icons.Rounded.LinkOff,tone=WearActionTone.Error) { actions.ask(words("取消信任？","Forget phone?"),phone.name) { repository.update { it.copy(phones=it.phones.filterNot { p -> p.deviceId==phone.deviceId }) } } } }
        }
        item { WearNote(words("手表仅接收验证码与 Steam。手表上的编辑不会回写手机。同步期间请保持此页面打开。","The watch receives codes and Steam accounts. Watch edits do not write back to the phone. Keep this page open while syncing.")) }
        state.vault.lastSyncedAt?.let { time -> item { WearPillNote(words("上次同步：","Last sync: ")+java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT,java.text.DateFormat.SHORT).format(java.util.Date(time)),icon=Icons.Rounded.Schedule) } }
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
@Composable fun SettingsScreen(state: WearState, repository: WearRepository, lock: ()->Unit) {
    val actions = LocalActions.current
    val input = rememberWatchInput()
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    var savingToggle by remember { mutableStateOf(false) }
    WearPage(
        title = words("设置","Settings"),
        headerIcon = Icons.Rounded.Settings,
        headerShape = MaterialShapes.Flower,
    ) {
        item {
            WearInfoCard(
                text = words("退到后台后自动锁定。数据仅保存在本机加密存储中。","Automatically locks in the background. Data is encrypted locally."),
                icon = Icons.Rounded.Shield,
                polygon = MaterialShapes.Pentagon,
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
                text = "Monica Wear 1.0.0\n" + words("开源许可证：MIT，Android 协议来源见项目文档。", "MIT license. Android protocol sources documented in the project."),
                icon = Icons.Rounded.Info,
                polygon = MaterialShapes.Sunny,
            )
        }
    }
}
