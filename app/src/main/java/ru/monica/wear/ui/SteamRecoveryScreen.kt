package ru.monica.wear.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.wear.compose.foundation.lazy.items
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.monica.wear.MonicaApplication
import ru.monica.wear.steam.importer.SteamMaFileBackupCodec
import ru.monica.wear.steam.importer.SteamMaFileParser
import ru.monica.wear.steam.service.*
import ru.monica.wear.storage.*
import ru.monica.wear.sync.AndroidVaultProjection

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable fun SteamRecoveryScreen(repository: WearRepository,recoveryStore: SteamRecoveryStore?=null,resume: (String)->Unit) {
    val context=LocalContext.current
    val app=context.applicationContext as MonicaApplication
    val store=recoveryStore ?: app.steamRecovery
    val actions=LocalActions.current
    val session=remember { repository.sessionId }
    var journal by remember { mutableStateOf<SteamRecoveryStore.Journal?>(null) }
    var failed by remember { mutableStateOf(false) }
    var revision by remember { mutableIntStateOf(0) }
    var selected by remember { mutableStateOf<String?>(null) }
    var exportText by remember { mutableStateOf<String?>(null) }
    val export=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        app.endDocumentInteraction()
        val payload=exportText; exportText=null
        if(uri!=null && payload!=null) actions.run {
            withContext(Dispatchers.IO) { requireNotNull(context.contentResolver.openOutputStream(uri,"wt")).use { it.write(payload.toByteArray()) } }
            actions.message=words("恢复 maFile 已导出。","Recovery maFile exported.")
        }
    }
    LaunchedEffect(revision) {
        failed=false
        try { journal=withContext(Dispatchers.IO) { store.read() } }
        catch(cancel: kotlinx.coroutines.CancellationException) { throw cancel }
        catch(_: Exception) { failed=true }
    }
    val record=journal?.entries?.firstOrNull { it.id==selected }
    BackHandler(selected!=null) { selected=null }
    fun status(entry: SteamEnrollmentRecovery)=if(entry.stage==SteamEnrollmentStage.Ready) words("已完成，待保存到账户","Completed; save account")
        else if(entry.kind==SteamEnrollmentKind.Activation) words("激活待继续／结果待核对","Activation pending / check result")
        else words("迁移待继续／结果待核对","Transfer pending / check result")
    key(record != null) {
        WearPage(
            title = words("Steam 激活恢复","Enrollment recovery"),
            headerIcon = Icons.Rounded.Restore,
            headerShape = MaterialShapes.Cookie4Sided,
            headerTone = WearActionTone.Tertiary,
        ) {
        if(failed) item { WearInfoCard(words("无法解密恢复记录，原文件已保留。请检查设备密钥。","Recovery records cannot be decrypted. Originals are preserved. Check device keys."),icon=Icons.Rounded.WarningAmber,polygon=MaterialShapes.SoftBurst,tone=WearActionTone.Error) }
        if(record==null) {
            item { WearInfoCard(words("中断的激活／迁移会保留在此处。先恢复原流程，避免重复创建令牌。退出或取消页面不会删除记录。","Interrupted enrollment or transfer is retained here. Resume the original flow to avoid creating another authenticator. Leaving or cancelling a page keeps the record."),icon=Icons.Rounded.Security,polygon=MaterialShapes.Pentagon) }
            if(journal?.entries?.isEmpty()==true) item { EmptyMessage(words("没有待恢复记录","No recovery records"),"",icon=Icons.Rounded.Restore,polygon=MaterialShapes.Cookie4Sided,tone=WearActionTone.Tertiary) }
            items(journal?.entries.orEmpty().sortedByDescending { it.updatedAt },key={it.id}) { entry ->
                val isReady = entry.stage == SteamEnrollmentStage.Ready
                WearAction(
                    title = entry.userName.ifBlank { entry.steamId },
                    subtitle = status(entry),
                    icon = if(isReady) Icons.Rounded.CheckCircle else Icons.Rounded.Restore,
                    iconShape = if(isReady) MaterialShapes.Sunny else MaterialShapes.Cookie4Sided,
                    tone = WearActionTone.Tertiary,
                ) { selected=entry.id }
            }
        } else {
            item { WearInfoCard(record.userName+"\n"+record.steamId+"\n"+status(record),icon=Icons.Rounded.Restore,polygon=MaterialShapes.Cookie4Sided,tone=WearActionTone.Tertiary) }
            if(record.stage==SteamEnrollmentStage.Ready) {
                item { WearAction(words("保存到账户","Save account"),primary=true,icon=Icons.Rounded.Save,iconShape=MaterialShapes.Sunny,tone=WearActionTone.Tertiary) {
                    actions.ask(words("保存已完成的令牌？","Save completed authenticator?"),record.userName+"\n"+record.steamId) {
                        SteamLoginSaver.save(repository,record.readyResult(),expectedSession=session)
                        withContext(Dispatchers.IO) { store.remove(requireNotNull(journal).epoch,record.id) }
                        selected=null; revision++
                        actions.message=words("账号已加密保存。","Account saved encrypted.")
                    }
                } }
            } else {
                item { WearAction(words("继续原激活／迁移","Resume enrollment / transfer"),primary=true,icon=Icons.Rounded.PlayArrow,iconShape=MaterialShapes.Sunny,tone=WearActionTone.Tertiary) {
                    actions.ask(words("继续已保存的流程？","Resume the saved flow?"),record.userName+"\n"+words("将输入原短信／邮件代码，不重新创建验证器。","Enter the original SMS / email code. This does not create a new authenticator.")) { resume(record.id) }
                } }
                item { WearInfoCard(words("待继续不代表尚未生效：连接中断时 Steam 可能已完成。请先检查官方账号；如继续失败，请保留恢复文件。","Pending does not prove Steam has not completed it. A lost response may hide success. Check your Steam account first and keep the recovery file if resuming fails."),icon=Icons.Rounded.WarningAmber,polygon=MaterialShapes.SoftBurst) }
            }
            if(record.guardJson.isNotBlank()) item { WearAction(words("导出恢复 maFile","Export recovery maFile"),icon=Icons.Rounded.FileDownload,iconShape=MaterialShapes.Arch) {
                actions.ask(words("导出恢复密钥？","Export recovery secrets?"),words("含永久密钥、恢复码及会话。未确认生效的资料不能当作已激活验证器；请存到可信位置。","Contains permanent secrets, recovery code and session. Unconfirmed data is not proof of activation. Save securely.")) {
                    val payload=withContext(Dispatchers.Default) {
                        val parsed=SteamMaFileParser().parseSteamGuardJson(record.steamId,record.deviceId,record.guardJson,
                            record.importAccessToken ?: record.accessToken,record.refreshToken)
                        SteamMaFileBackupCodec.encode(AndroidVaultProjection.account(parsed,AndroidVaultProjection.stableSteamId(record.id)))
                    }
                    exportText=payload
                    try { app.beginDocumentInteraction(); export.launch("steam-recovery-${record.steamId}.maFile") }
                    catch(_: android.content.ActivityNotFoundException) { app.endDocumentInteraction(); exportText=null; actions.message=words("此手表没有文件保存器；恢复资料仍保留在本机。","No file provider. Recovery data remains saved on this watch.") }
                }
            } }
            item { WearAction(words("删除本机恢复记录","Delete recovery record"),icon=Icons.Rounded.DeleteOutline,tone=WearActionTone.Error) {
                actions.ask(words("确认已核对并备份？","Checked and backed up?"),record.userName+"\n"+words("这仅删除恢复资料，不撤销 Steam 激活或迁移。删除后可能无法恢复永久密钥。","This deletes recovery data and does not undo Steam enrollment or transfer. You may lose the permanent secrets.")) {
                    withContext(Dispatchers.IO) { store.remove(requireNotNull(journal).epoch,record.id) }
                    selected=null; revision++
                }
            } }
            item { WearAction(words("返回记录","Back to records"),icon=Icons.AutoMirrored.Rounded.ArrowBack,iconShape=MaterialShapes.Arch) { selected=null } }
        }
        item { WearAction(words("刷新恢复记录","Refresh recovery records"),icon=Icons.Rounded.Refresh,iconShape=MaterialShapes.Sunny) { revision++ } }
        }
    }
}
