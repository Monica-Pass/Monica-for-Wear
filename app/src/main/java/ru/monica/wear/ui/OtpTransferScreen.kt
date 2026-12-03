package ru.monica.wear.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.ImportExport
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.wear.compose.foundation.lazy.items
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.monica.wear.MonicaApplication
import ru.monica.wear.model.*
import ru.monica.wear.storage.WearRepository
import ru.monica.wear.sync.OtpTransfer

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable fun OtpTransferScreen(state: WearState, repository: WearRepository) {
    val context=LocalContext.current
    val app=context.applicationContext as MonicaApplication
    val actions=LocalActions.current
    val input=rememberWatchInput()
    var pending by remember { mutableStateOf<List<AuthenticatorEntry>>(emptyList()) }
    var selected by remember { mutableStateOf(state.vault.authenticators.take(256).map { it.id }.toSet()) }
    var exportPayload by remember { mutableStateOf<String?>(null) }
    suspend fun parse(value: String) {
        try { pending=withContext(Dispatchers.Default) { OtpTransfer.parse(value) } }
        catch(cancel: kotlinx.coroutines.CancellationException) { throw cancel }
        catch(error: Exception) { actions.message=if(error.message=="MULTI_QR_BATCH") words("此迁移来自多张二维码，无法单独导入一部分。请在 Android 完整导入后同步至手表。", "This export spans multiple QR codes. Import the complete set on Android and sync to the watch.") else words("导入失败，整批未保存。请检查格式、密钥和参数。", "Import failed. No entries saved. Check the format, secrets and parameters.") }
    }
    val file=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        app.endDocumentInteraction()
        if(uri!=null) actions.run {
            val text=withContext(Dispatchers.IO) { requireNotNull(context.contentResolver.openInputStream(uri)).use { readBounded(it,1024*1024).toString(Charsets.UTF_8) } }
            parse(text)
        }
    }
    val export=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        app.endDocumentInteraction()
        val payload=exportPayload
        exportPayload=null
        if(uri!=null && payload!=null) actions.run {
            withContext(Dispatchers.IO) { requireNotNull(context.contentResolver.openOutputStream(uri,"wt")).use { it.write(payload.toByteArray()) } }
            actions.message=words("验证码备份已导出。", "Code backup exported.")
        }
    }
    WearPage(
        title = words("验证码导入与备份", "Import & backup codes"),
        headerIcon = Icons.Rounded.ImportExport,
        headerShape = MaterialShapes.Arch,
    ) {
        item {
            WearInfoCard(
                text = words("支持多行 OTP URI、单张 Google Authenticator 迁移链接、Monica 验证码 JSON 和 Wear JSON 备份。每批最多 256 条 / 1 MiB。", "Supports OTP URI lines, a single Google Authenticator migration link, Monica OTP JSON and Wear JSON backups. Limit 256 entries / 1 MiB per batch."),
                icon = Icons.Rounded.ImportExport,
                polygon = MaterialShapes.Arch,
            )
        }
        item { WearAction(words("导入文件", "Import file"),icon=Icons.Rounded.FileOpen,iconShape=MaterialShapes.Arch) {
            try { app.beginDocumentInteraction(); file.launch(arrayOf("*/*")) }
            catch(_: android.content.ActivityNotFoundException) { app.endDocumentInteraction(); actions.message=words("此手表没有文件选择器，请使用系统输入或 WiFi 同步。", "No file picker. Use system input or WiFi sync.") }
        } }
        item { WearAction(words("输入 URI / migration 链接", "Enter URI / migration link"),icon=Icons.Rounded.QrCode2,iconShape=MaterialShapes.Diamond) { input(words("OTP URI 或 JSON", "OTP URI or JSON"),"",true) { value -> actions.run { parse(value) } } } }
        if(pending.isNotEmpty()) {
            item { WearPillNote(words("待导入 ${pending.size} 条", "${pending.size} entries to import"),icon=Icons.Rounded.CheckCircle) }
            items(pending,key={"pending:${it.id}"}) { entry -> WearNote(entry.issuer+"\n"+entry.account+" · "+entry.type.name) }
            item { WearAction(words("核对并导入", "Review & import"),primary=true,icon=Icons.Rounded.CheckCircle,iconShape=MaterialShapes.Sunny) {
                val batch=pending.toList()
                actions.ask(words("导入这些验证码？", "Import these codes?"),batch.joinToString("\n") { it.issuer+" · "+it.account }+"\n"+words("重复记录不覆盖参数；HOTP 计数器仅向前推进。", "Duplicates keep their parameters. HOTP counters only move forward.")) {
                    var merged: OtpTransfer.Merge?=null
                    repository.update { current ->
                        val result=OtpTransfer.merge(current.vault.authenticators,batch)
                        merged=result
                        current.copy(vault=current.vault.copy(authenticators=result.entries))
                    }
                    pending=emptyList()
                    val result=requireNotNull(merged)
                    actions.message=words("已添加 ${result.added} 条，重复 ${result.duplicates} 条，推进 ${result.advancedCounters} 个 HOTP 计数器。", "Added ${result.added}; duplicates ${result.duplicates}; advanced ${result.advancedCounters} HOTP counters.")
                }
            } }
            item { WearAction(words("放弃本批导入", "Discard import"),icon=Icons.Rounded.Close,tone=WearActionTone.Error) { pending=emptyList() } }
        }
        if(state.vault.authenticators.isNotEmpty()) {
            item { WearPillNote(words("备份导出（已选 ${selected.size} / 最多 256）", "Export backup (${selected.size} selected / max 256)"),icon=Icons.Rounded.FileDownload) }
            item { WearAction(words("导出所选验证码", "Export selected codes"),selected.size.toString(),enabled=selected.isNotEmpty(),primary=true,icon=Icons.Rounded.FileDownload,iconShape=MaterialShapes.Clover4Leaf) {
                val entries=state.vault.authenticators.filter { it.id in selected }.map { it.copy(favorite=state.isFavorite(it)) }
                actions.ask(words("导出明文密钥？", "Export plaintext secrets?"),words("JSON 包含永久密钥、PIN 和备注，仅保存到可信位置。", "The JSON contains permanent secrets, PINs and notes. Save only to a trusted location.")) {
                    exportPayload=withContext(Dispatchers.Default) { OtpTransfer.encode(entries) }
                    try { app.beginDocumentInteraction(); export.launch("monica-wear-codes.json") }
                    catch(_: android.content.ActivityNotFoundException) { app.endDocumentInteraction(); exportPayload=null; actions.message=words("此手表没有文件保存器。可在验证码详情显示密钥二维码，或在 Android 端备份。", "No file provider. Use a code's transfer QR or back up on Android.") }
                }
            } }
            item { WearAction(words("全选 / 清空", "Select all / clear"),icon=Icons.Rounded.SelectAll,iconShape=MaterialShapes.Cookie4Sided) {
                val allIds=state.vault.authenticators.take(256).map { it.id }.toSet()
                selected=if(selected.size==allIds.size) emptySet() else allIds
            } }
            items(state.vault.authenticators,key={"export:${it.id}"}) { entry ->
                val checked = entry.id in selected
                WearAction(
                    title = (if(checked) "☑ " else "☐ ")+entry.issuer,
                    subtitle = entry.account,
                    icon = if(checked) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank,
                    iconShape = if(checked) MaterialShapes.Sunny else MaterialShapes.Pentagon,
                    tone = if(checked) WearActionTone.Tertiary else WearActionTone.Default,
                ) {
                    if(checked) selected=selected-entry.id
                    else if(selected.size<256) selected=selected+entry.id
                }
            }
        }
    }
}
