package ru.monica.wear.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Password
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Pin
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.wear.compose.foundation.lazy.items
import ru.monica.wear.steam.service.SteamLoginImportService
import ru.monica.wear.steam.service.SteamLoginImportService.LoginResult
import ru.monica.wear.storage.WearRepository
import ru.monica.wear.storage.SteamLoginSaver
import ru.monica.wear.utils.StringResolver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.monica.wear.MonicaApplication

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable fun SteamLoginScreen(id: Long?, repository: WearRepository, recoveryId: String?=null, done: ()->Unit) {
    val context=LocalContext.current; val actions=LocalActions.current; val input=rememberWatchInput()
    val app=context.applicationContext as MonicaApplication
    val expectedSession=remember { repository.sessionId }
    val recoveryEpoch=remember { java.util.concurrent.atomic.AtomicReference<String?>(null) }
    val service=remember { SteamLoginImportService(object: StringResolver { override fun get(resourceId: Int, vararg arguments: Any): String = context.getString(resourceId,*arguments) },app.steam.httpClient,
        recoveryCheckpoint={ record -> app.steamRecovery.save(requireNotNull(recoveryEpoch.get()),record) }) }
    var initialized by remember { mutableStateOf(false) }
    var initializationFailed by remember { mutableStateOf(false) }
    var revision by remember { mutableIntStateOf(0) }
    val state by repository.state.collectAsState()
    val account=state?.vault?.steamAccounts?.firstOrNull { it.id==id }
    var username by remember { mutableStateOf(account?.accountName.orEmpty()) }; var password by remember { mutableStateOf("") }
    var challenge by remember { mutableStateOf<LoginResult.ChallengeRequired?>(null) }
    var info by remember { mutableStateOf("") }; var qr by remember { mutableStateOf<String?>(null) }; var qrSession by remember { mutableStateOf<String?>(null) }
    DisposableEffect(service) { onDispose { challenge?.let { service.clearPendingSession(it.pendingSessionId) }; qrSession?.let(service::clearPendingSession); password="" } }
    suspend fun receive(result: LoginResult) {
        when(result) {
            is LoginResult.Failure -> { info=result.message; password="" }
            is LoginResult.ChallengeRequired -> { challenge=result; info=result.message.orEmpty(); password="" }
            is LoginResult.ReadyForImport -> {
                challenge=null; password=""; qr=null
                    SteamLoginSaver.save(repository,result,id,expectedSession)
                    result.recoveryId?.let { recordId -> withContext(Dispatchers.IO) { app.steamRecovery.remove(requireNotNull(recoveryEpoch.get()),recordId) } }
                    done()
                    actions.message=words("Steam 账号已加密保存。","Steam account saved encrypted.")
            }
        }
    }
    suspend fun receiveQr(result: SteamLoginImportService.QrLoginResult) {
        when(result) {
            is SteamLoginImportService.QrLoginResult.ChallengeRequired -> { qrSession=result.pendingSessionId; qr=result.challengeUrl }
            is SteamLoginImportService.QrLoginResult.LoginChallengeRequired -> receive(result.challenge)
            is SteamLoginImportService.QrLoginResult.ReadyForImport -> receive(result.result)
            is SteamLoginImportService.QrLoginResult.Failure -> { info=result.message; qr=null }
        }
    }
    LaunchedEffect(recoveryId,revision) {
        initializationFailed=false
        try {
            val epoch=withContext(Dispatchers.IO) { app.steamRecovery.begin(allowExisting=id!=null || recoveryId!=null) }
            recoveryEpoch.set(epoch)
            if(recoveryId!=null) {
                val record=withContext(Dispatchers.IO) { app.steamRecovery.read().entries.first { it.id==recoveryId } }
                username=record.userName
                receive(withContext(Dispatchers.IO) { service.resumeEnrollment(record) })
            }
            initialized=true
        } catch(cancel: kotlinx.coroutines.CancellationException) { throw cancel }
        catch(_: Exception) { initializationFailed=true }
    }
    if(!initialized) {
        WearPage(
            title = words("Steam 登录","Steam sign in"),
            headerIcon = Icons.AutoMirrored.Rounded.Login,
            headerShape = MaterialShapes.Clover4Leaf,
            headerTone = WearActionTone.Tertiary,
        ) {
            item {
                WearInfoCard(
                    text = if(initializationFailed) words("恢复存储不可用或记录已失效。原文件已保留；先返回激活恢复页面检查。","Recovery storage is unavailable or this record is expired. Original data is preserved. Check Enrollment recovery first.") else words("正在检查加密恢复存储…","Checking encrypted recovery storage…"),
                    icon = if(initializationFailed) Icons.Rounded.WarningAmber else Icons.Rounded.Restore,
                    polygon = if(initializationFailed) MaterialShapes.SoftBurst else MaterialShapes.Cookie4Sided,
                    tone = if(initializationFailed) WearActionTone.Error else WearActionTone.Default,
                )
            }
            if(initializationFailed) item { WearAction(words("重试","Retry"),icon=Icons.Rounded.Refresh,iconShape=MaterialShapes.Sunny) { revision++ } }
        }
        return
    }
    key(qr != null, challenge != null) {
        WearPage(
            title = words("Steam 登录","Steam sign in"),
            headerIcon = Icons.AutoMirrored.Rounded.Login,
            headerShape = MaterialShapes.Clover4Leaf,
            headerTone = WearActionTone.Tertiary,
        ) {
        if(id==null) item { WearInfoCard(words("退出后可在 Steam → 激活恢复继续。请勿重复创建已有的待激活令牌。","Continue interrupted enrollment from Steam → Enrollment recovery. Avoid creating another pending authenticator."),icon=Icons.Rounded.Restore,polygon=MaterialShapes.Cookie4Sided) }
        item { WearInfoCard(if(id==null)words("添加验证器可能需要短信或迁移现有 Steam Guard，并可能触发交易限制。已有账号建议从 Android 同步。","Adding an authenticator may require SMS or transfer of Steam Guard and may cause trade restrictions. Sync existing accounts from Android.") else words("仅更新此账号的会话，保留已有令牌密钥。","Updates this account's session while keeping its Guard secret."),icon=Icons.Rounded.Security,polygon=MaterialShapes.Pentagon,tone=WearActionTone.Tertiary) }
        if(info.isNotBlank()) item { WearInfoCard(info,icon=Icons.Rounded.WarningAmber,polygon=MaterialShapes.SoftBurst,tone=WearActionTone.Error) }
        if(qr!=null) {
            item { PairingQr(requireNotNull(qr),words("Steam 登录授权二维码","Steam sign in authorization QR")) }
            item { WearPillNote(words("用已登录 Steam 的手机扫描","Scan with a phone signed in to Steam"),icon=Icons.Rounded.QrCode2) }
            item { WearAction(words("检查登录结果","Check sign in"),primary=true,icon=Icons.Rounded.CheckCircle,iconShape=MaterialShapes.Sunny,tone=WearActionTone.Tertiary) { actions.run { receiveQr(service.pollQrLoginSession(requireNotNull(qrSession))) } } }
        } else if(challenge!=null) {
            val pending=requireNotNull(challenge)
            item { WearPillNote(words("完成验证：","Complete verification: ")+pending.steamId,icon=Icons.Rounded.VerifiedUser) }
            items(pending.challenges) { option ->
                val type=option.confirmationType
                if(SteamLoginImportService.isCodeChallengeType(type)) WearAction(words("输入验证代码","Enter verification code"),option.associatedMessage,icon=Icons.Rounded.Pin,iconShape=MaterialShapes.Pentagon,tone=WearActionTone.Tertiary) { input(words("验证代码","Verification code"),"",true) { code -> actions.run { receive(service.submitSteamGuardCode(pending.pendingSessionId,code,type)) } } }
                if(SteamLoginImportService.isPollingChallengeType(type)) {
                    WearAction(words("已在其他设备批准","Approved on another device"),option.associatedMessage,icon=Icons.Rounded.Devices,iconShape=MaterialShapes.Cookie9Sided,tone=WearActionTone.Tertiary) { actions.run { receive(service.pollPendingSession(pending.pendingSessionId)) } }
                    SteamLoginImportService.manualCodeTypeForPollingChallenge(type)?.let { manual -> WearAction(words("改用验证码","Use a code instead"),icon=Icons.Rounded.Key,iconShape=MaterialShapes.Diamond) { input(words("验证代码","Verification code"),"",true) { code -> actions.run { receive(service.submitSteamGuardCode(pending.pendingSessionId,code,manual)) } } } }
                }
            }
            item { WearAction(words("取消登录","Cancel sign in"),icon=Icons.Rounded.Close,tone=WearActionTone.Error) { service.clearPendingSession(pending.pendingSessionId); challenge=null; done() } }
        } else {
            item {
                WearFormField(
                    label = words("Steam 账号名", "Steam account name"),
                    value = username,
                    placeholder = words("输入账号名…", "Enter account name…"),
                    icon = Icons.Rounded.Person,
                    iconShape = MaterialShapes.Cookie6Sided,
                    tone = WearActionTone.Tertiary,
                ) { input(words("账号名", "Account name"), username, false) { username = it.trim() } }
            }
            item {
                WearFormField(
                    label = words("密码", "Password"),
                    value = if (password.isEmpty()) "" else "••••••",
                    placeholder = words("尚未输入", "Not entered"),
                    icon = Icons.Rounded.Password,
                    iconShape = MaterialShapes.Cookie12Sided,
                    tone = WearActionTone.Tertiary,
                    secret = true,
                ) { input(words("Steam 密码", "Steam password"), "", true) { password = it } }
            }
            item { WearAction(words("登录","Sign in"),enabled=username.isNotBlank() && password.isNotEmpty(),primary=true,icon=Icons.AutoMirrored.Rounded.Login,iconShape=MaterialShapes.Clover4Leaf,tone=WearActionTone.Tertiary) {
                val user=username; val secret=password; password=""
                val operation: suspend ()->Unit = { receive(if(id==null) service.beginLogin(user,secret) else service.beginSessionLogin(user,secret)) }
                if(id==null) actions.ask(words("添加或迁移 Steam Guard？","Add or transfer Steam Guard?"),words("这会在 Steam 端创建或迁移验证器，可能触发交易限制。请确认要继续。","This may create or transfer the authenticator on Steam and cause trade restrictions. Confirm to proceed."),operation) else actions.run(operation)
            } }
            if(id==null) item { WearAction(words("扫描二维码登录","Sign in with QR"),icon=Icons.Rounded.QrCode2,iconShape=MaterialShapes.Diamond) { actions.ask(words("添加或迁移验证器？","Add or transfer authenticator?"),words("扫码授权后仍可能需要短信或迁移确认。","After QR authorization, SMS or a transfer challenge may still be required.")) { receiveQr(service.beginQrLogin()) } } }
        }
        }
    }
}
