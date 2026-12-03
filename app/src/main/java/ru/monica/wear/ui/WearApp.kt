package ru.monica.wear.ui

import android.animation.ValueAnimator
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ImportExport
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.rememberSwipeToDismissBoxState
import androidx.wear.compose.material3.ButtonGroup
import androidx.wear.compose.material3.FilledIconButton
import androidx.wear.compose.material3.FilledTonalIconButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.IconButtonDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import androidx.wear.compose.navigation.*
import ru.monica.wear.model.WearState
import ru.monica.wear.steam.SteamController
import ru.monica.wear.storage.WearRepository
import ru.monica.wear.sync.WearLanSync

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable fun WearApp(state: WearState, repository: WearRepository, sync: WearLanSync, steam: SteamController, verify: suspend ()->Boolean, lock: ()->Unit) {
    val nav=rememberSwipeDismissableNavController()
    val swipeState=rememberSwipeToDismissBoxState()
    val navHostState=rememberSwipeDismissableNavHostState(swipeState)
    val scope=rememberCoroutineScope()
    val actions=remember { UiActions(scope,verify) }
    val liveState by rememberUpdatedState(state)
    var pendingFocusKey by rememberSaveable { mutableStateOf<String?>(null) }
    CompositionLocalProvider(
        LocalActions provides actions,
        LocalSwipeToDismissBoxState provides swipeState,
        LocalAllowScreenshots provides liveState.allowScreenshots,
    ) {
        val pending=actions.pending
        Box(Modifier.fillMaxSize()) {
            val covered=pending!=null || actions.busy || actions.message!=null
            Box(Modifier.fillMaxSize().then(if(covered) Modifier.clearAndSetSemantics {} else Modifier)) {
            SwipeDismissableNavHost(navController=nav,startDestination="codes",state=navHostState) {
                composable("codes") {
                    val current = liveState
                    OtpHub(
                        state = current,
                        repository = repository,
                        steam = steam,
                        focusKey = pendingFocusKey,
                        onFocusConsumed = { pendingFocusKey = null },
                        openMenu = { nav.navigate("menu") },
                        openSync = { nav.navigate("sync") },
                        edit = { nav.navigate("edit/${Uri.encode(it)}") },
                        openSteamFeature = { id, feature -> nav.navigate("$feature/$id") },
                        openSteamLogin = { id -> nav.navigate("login/$id") },
                    ) { openCodes ->
                        MonicaMenuPage(
                            state = current,
                            openCodes = openCodes,
                            navigate = { nav.navigate(it) },
                            lock = lock,
                        )
                    }
                }
                composable("code/{id}") { back ->
                    val current = liveState
                    val id=back.arguments?.getString("id")
                    val entry=current.vault.authenticators.firstOrNull { it.id==id }
                    if(entry!=null) OtpDetail(entry,current,repository,{ nav.navigate("edit/${Uri.encode(entry.id)}") },{ nav.popBackStack() })
                    else WearPage(words("验证码不存在","Code unavailable"),headerIcon=Icons.Rounded.WarningAmber,headerShape=MaterialShapes.SoftBurst,headerTone=WearActionTone.Error) { item { WearAction(words("返回","Back"),icon=Icons.AutoMirrored.Rounded.ArrowBack,iconShape=MaterialShapes.Arch) { nav.popBackStack() } } }
                }
                composable("edit/{id}") { back ->
                    val current = liveState
                    val id = back.arguments?.getString("id")
                    val existing = current.vault.authenticators.firstOrNull { it.id == id }
                    OtpEditor(existing, repository) { savedId ->
                        if (existing == null) pendingFocusKey = "otp:$savedId"
                        nav.popBackStack()
                    }
                }
                composable("menu") {
                    val current = liveState
                    MonicaMenuPage(
                        state = current,
                        openCodes = { nav.popBackStack("codes", false) },
                        navigate = { nav.navigate(it) },
                        lock = lock,
                    )
                }
                composable("sync") { SyncScreen(liveState,sync,repository) }
                composable("settings") { SettingsScreen(liveState,repository,openDialShape = { nav.navigate("dial-shape") },lock = lock) }
                composable("dial-shape") { DialShapeScreen(liveState,repository) { nav.popBackStack() } }
                composable("otp-manage") { OtpManageScreen(liveState,repository) }
                composable("otp-transfer") { OtpTransferScreen(liveState,repository) }
                composable("steam") { SteamAccounts(liveState,{ nav.navigate("steam/$it") },{ nav.navigate("login/new") },{ nav.navigate("enrollment-recovery") },{ nav.navigate("steam-import") }) }
                composable("steam-import") { SteamImportScreen(repository) { nav.popBackStack() } }
                composable("enrollment-recovery") { SteamRecoveryScreen(repository) { nav.navigate("resume-enrollment/${Uri.encode(it)}") } }
                composable("resume-enrollment/{id}") { back -> SteamLoginScreen(null,repository,back.arguments!!.getString("id")) { nav.popBackStack() } }
                composable("steam/{id}") { back -> val current = liveState; val id=back.arguments?.getString("id")?.toLongOrNull(); val account=current.vault.steamAccounts.firstOrNull { it.id==id }; if(account!=null) SteamDetail(account,current,repository,steam,{ feature -> nav.navigate("$feature/${account.id}") },{ nav.navigate("login/${account.id}") }) else WearPage(words("账号已删除","Account removed"),headerIcon=Icons.Rounded.WarningAmber,headerShape=MaterialShapes.SoftBurst,headerTone=WearActionTone.Error) { item { WearAction(words("返回","Back"),icon=Icons.AutoMirrored.Rounded.ArrowBack,iconShape=MaterialShapes.Arch) { nav.popBackStack() } } } }
                composable("confirmations/{id}") { back -> SteamConfirmations(back.arguments!!.getString("id")!!.toLong(),steam) }
                composable("logins/{id}") { back -> SteamLogins(back.arguments!!.getString("id")!!.toLong(),steam) }
                composable("devices/{id}") { back -> SteamDevices(back.arguments!!.getString("id")!!.toLong(),steam) }
                composable("inventory/{id}") { back -> SteamInventory(back.arguments!!.getString("id")!!.toLong(),steam,repository) }
                composable("market/{id}") { back -> SteamListings(back.arguments!!.getString("id")!!.toLong(),steam) }
                composable("login/{id}") { back -> SteamLoginScreen(back.arguments!!.getString("id")!!.toLongOrNull(),repository) { nav.popBackStack() } }
            }
            }
            if(covered) {
                BackHandler {
                    when {
                        actions.busy -> if (actions.busyCancellable) actions.cancelBusy()
                        else -> { actions.pending = null; actions.message = null }
                    }
                }
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    // Block the covered navigation below the content. A pointer handler on
                    // this parent would also consume scrolling inside long confirmations.
                    Box(Modifier.matchParentSize().pointerInput(Unit) { awaitPointerEventScope { while(true) { awaitPointerEvent().changes.forEach { it.consume() } } } })
                    when {
                        pending!=null -> WearPage(
                            title = pending.title,
                            headerIcon = Icons.Rounded.WarningAmber,
                            headerShape = MaterialShapes.SoftBurst,
                        ) {
                            item {
                                WearInfoCard(
                                    text = pending.detail,
                                    icon = Icons.Rounded.Shield,
                                    polygon = MaterialShapes.Pentagon,
                                )
                            }
                            item { WearAction(words("确认","Confirm"),primary=true,icon=Icons.Rounded.Check,iconShape=MaterialShapes.Sunny) { actions.accept() } }
                            item { WearAction(words("取消","Cancel"),icon=Icons.Rounded.Close,iconShape=MaterialShapes.Cookie4Sided) { actions.pending=null } }
                        }
                        actions.busy -> WearPage(
                            title = words("正在处理","Working"),
                            headerIcon = Icons.Rounded.Shield,
                            headerShape = MaterialShapes.Cookie12Sided,
                        ) {
                            item {
                                Column(Modifier.fillMaxWidth().padding(vertical=6.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(6.dp)) {
                                    if(ValueAnimator.areAnimatorsEnabled()) ContainedLoadingIndicator(Modifier.size(48.dp),containerColor=MaterialTheme.colorScheme.primaryContainer,indicatorColor=MaterialTheme.colorScheme.primary)
                                    else ContainedLoadingIndicator(progress={0f},modifier=Modifier.size(48.dp),containerColor=MaterialTheme.colorScheme.primaryContainer,indicatorColor=MaterialTheme.colorScheme.primary)
                                    WearNote(words("请稍候…","Please wait…"))
                                }
                            }
                            if (actions.busyCancellable) {
                                item { WearAction(words("取消","Cancel"),icon=Icons.Rounded.Close,iconShape=MaterialShapes.Cookie4Sided) { actions.cancelBusy() } }
                            }
                        }
                        else -> WearPage(
                            title = "Monica",
                            headerIcon = Icons.Rounded.Info,
                            headerShape = MaterialShapes.Sunny,
                        ) {
                            item {
                                WearInfoCard(
                                    text = actions.message.orEmpty(),
                                    icon = Icons.Rounded.Info,
                                    polygon = MaterialShapes.Sunny,
                                )
                            }
                            item { WearAction(words("知道了","OK"),primary=true,icon=Icons.Rounded.Check,iconShape=MaterialShapes.Sunny) { actions.message=null } }
                        }
                    }
                }
            }
            AnimatedVisibility(
                visible = actions.toast != null && !covered,
                enter = fadeIn(tween(180)) + scaleIn(initialScale = 0.88f, animationSpec = tween(180)),
                exit = fadeOut(tween(180)) + scaleOut(targetScale = 0.92f, animationSpec = tween(180)),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 14.dp, start = 20.dp, end = 20.dp),
            ) {
                Row(
                    modifier = Modifier
                        .testTag("wear-toast")
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary, CircleShape)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                        tint = MaterialTheme.colorScheme.onPrimary,
                    )
                    Text(
                        text = actions.toast.orEmpty(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun MonicaMenuPage(
    state: WearState,
    openCodes: () -> Unit,
    navigate: (String) -> Unit,
    lock: () -> Unit,
) {
    WearPage(
        title = "Monica",
        headerIcon = Icons.Rounded.Shield,
        headerShape = MaterialShapes.Cookie12Sided,
    ) {
        // Expressive Wear M3E quick-launch ButtonGroup right at the top of the hub.
        item(key = "__menu_quick_group__") {
            val codesSrc = remember { MutableInteractionSource() }
            val steamSrc = remember { MutableInteractionSource() }
            val lockSrc = remember { MutableInteractionSource() }
            ButtonGroup(
                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
            ) {
                FilledIconButton(
                    onClick = openCodes,
                    modifier = Modifier.weight(1f).animateWidth(codesSrc),
                    interactionSource = codesSrc,
                    shapes = IconButtonDefaults.animatedShapes(),
                ) {
                    Icon(Icons.Rounded.VpnKey, contentDescription = words("快速进入验证码", "Quick open codes"))
                }
                FilledTonalIconButton(
                    onClick = { navigate("steam") },
                    modifier = Modifier.weight(1f).animateWidth(steamSrc),
                    interactionSource = steamSrc,
                    shapes = IconButtonDefaults.animatedShapes(),
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.tertiary,
                    ),
                ) {
                    Icon(Icons.Rounded.SportsEsports, contentDescription = words("快速进入 Steam", "Quick open Steam"))
                }
                FilledTonalIconButton(
                    onClick = lock,
                    modifier = Modifier.weight(1f).animateWidth(lockSrc),
                    interactionSource = lockSrc,
                    shapes = IconButtonDefaults.animatedShapes(),
                ) {
                    Icon(Icons.Rounded.Lock, contentDescription = words("快速锁定", "Quick lock"))
                }
            }
        }
        item { WearAction(words("验证码", "Codes"), "${state.vault.authenticators.size}", icon = Icons.Rounded.VpnKey, iconShape = MaterialShapes.Pentagon) { openCodes() } }
        item { WearAction("Steam", "${state.vault.steamAccounts.size}", icon = Icons.Rounded.SportsEsports, iconShape = MaterialShapes.Clover4Leaf, tone = WearActionTone.Tertiary) { navigate("steam") } }
        item { WearAction(words("批量管理验证码", "Manage codes"), icon = Icons.Rounded.Checklist, iconShape = MaterialShapes.Cookie6Sided) { navigate("otp-manage") } }
        item { WearAction(words("验证码导入与备份", "Import & backup codes"), icon = Icons.Rounded.ImportExport, iconShape = MaterialShapes.Arch) { navigate("otp-transfer") } }
        item { WearAction(words("WiFi 同步", "WiFi sync"), icon = Icons.Rounded.Wifi, iconShape = MaterialShapes.Sunny) { navigate("sync") } }
        item { WearAction(words("设置", "Settings"), icon = Icons.Rounded.Settings, iconShape = MaterialShapes.Flower) { navigate("settings") } }
        item { WearAction(words("锁定", "Lock"), icon = Icons.Rounded.Lock, iconShape = MaterialShapes.Cookie12Sided) { lock() } }
    }
}
