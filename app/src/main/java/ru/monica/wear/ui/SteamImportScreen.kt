package ru.monica.wear.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Preview
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.wear.compose.foundation.lazy.items
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import ru.monica.wear.MonicaApplication
import ru.monica.wear.steam.importer.*
import ru.monica.wear.storage.WearRepository

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable fun SteamImportScreen(repository: WearRepository,done: ()->Unit) {
    val context=LocalContext.current
    val app=context.applicationContext as MonicaApplication
    val actions=LocalActions.current
    val input=rememberWatchInput()
    val session=remember { repository.sessionId }
    var files by remember { mutableStateOf<List<SteamImportFile>>(emptyList()) }
    var manifest by remember { mutableStateOf<String?>(null) }
    var password by remember { mutableStateOf("") }
    var steamId by remember { mutableStateOf("") }
    var previews by remember { mutableStateOf<List<SteamMaFilePayload>>(emptyList()) }
    var replace by remember { mutableStateOf(false) }
    fun invalidate() { previews=emptyList() }
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        app.endDocumentInteraction()
        if(uris.isNotEmpty()) actions.run {
            require(uris.distinct().size<=32)
            files=withContext(Dispatchers.IO) {
                var total=0
                uris.distinct().map { uri ->
                    val name=context.contentResolver.query(uri,arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),null,null,null)?.use { cursor ->
                        if(cursor.moveToFirst()) cursor.getString(0) else null
                    }?.substringAfterLast('/')?.substringAfterLast('\\')?.take(255) ?: "import.maFile"
                    val bytes=requireNotNull(context.contentResolver.openInputStream(uri)).use { readBounded(it,1024*1024) }
                    total+=bytes.size; require(total<=8*1024*1024)
                    SteamImportFile(name,bytes.toString(Charsets.UTF_8))
                }
            }
            invalidate()
        }
    }
    val manifestPicker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        app.endDocumentInteraction()
        if(uri!=null) actions.run {
            manifest=withContext(Dispatchers.IO) { requireNotNull(context.contentResolver.openInputStream(uri)).use { readBounded(it,1024*1024).toString(Charsets.UTF_8) } }
            invalidate()
        }
    }
    fun missingPicker() { app.endDocumentInteraction(); actions.message=words("此手表没有文件选择器，请粘贴 JSON／manifest 或使用 WiFi 同步。","No file picker. Paste JSON / manifest or use WiFi sync.") }
    WearPage(
        title = words("导入 Steam","Import Steam"),
        headerIcon = Icons.Rounded.FileOpen,
        headerShape = MaterialShapes.Arch,
        headerTone = WearActionTone.Tertiary,
    ) {
        item { WearPillNote(words("maFile · 最多 32 个／8 MiB","maFile · up to 32 files / 8 MiB"),icon=Icons.Rounded.Description) }
        item { WearAction(words("选择 maFile 文件","Choose maFiles"),files.joinToString(" · ") { it.name },icon=Icons.Rounded.FileOpen,iconShape=MaterialShapes.Arch,tone=WearActionTone.Tertiary) {
            try { app.beginDocumentInteraction(); picker.launch(arrayOf("*/*")) }
            catch(_: android.content.ActivityNotFoundException) { missingPicker() }
        } }
        item { WearAction(words("粘贴 maFile 内容","Paste maFile contents"),icon=Icons.Rounded.ContentPaste,iconShape=MaterialShapes.Cookie6Sided) { input("maFile JSON / Base64","",true) { value ->
            files=listOf(SteamImportFile("import.maFile",value)); invalidate()
        } } }
        item { WearAction(words("快速添加离线密钥","Add offline secret"),icon=Icons.Rounded.Key,iconShape=MaterialShapes.Cookie9Sided) { input(words("Steam 密钥 / steam:// URI","Steam secret / steam:// URI"),"",true) { value ->
            val raw=value.trim()
            val json=buildJsonObject {
                put("account_name","Steam")
                if(raw.startsWith("steam://",true) || raw.startsWith("otpauth://",true)) put("uri",raw) else put("shared_secret",raw)
            }.toString()
            files=listOf(SteamImportFile("offline.maFile",json)); invalidate()
        } } }
        item { WearAction(words("选择 manifest 文件","Choose manifest"),if(manifest==null) words("可选，仅加密文件需要","Optional; for encrypted files") else words("已载入","Loaded"),icon=Icons.Rounded.Description,iconShape=MaterialShapes.Pentagon) {
            try { app.beginDocumentInteraction(); manifestPicker.launch(arrayOf("*/*")) }
            catch(_: android.content.ActivityNotFoundException) { missingPicker() }
        } }
        item { WearAction(words("粘贴 manifest JSON","Paste manifest JSON"),icon=Icons.Rounded.ContentPaste,iconShape=MaterialShapes.Diamond) { input("manifest JSON","",true) { manifest=it.ifBlank { null }; invalidate() } } }
        item {
            WearFormField(
                label = words("解密密码", "Decryption password"),
                value = if (password.isBlank()) "" else "••••••",
                placeholder = words("仅加密文件需要", "For encrypted files"),
                icon = Icons.Rounded.Lock,
                iconShape = MaterialShapes.Cookie12Sided,
                tone = WearActionTone.Tertiary,
                secret = true,
            ) { input(words("解密密码", "Decryption password"), "", true) { password = it; invalidate() } }
        }
        if (files.size == 1) item {
            WearFormField(
                label = words("SteamID（可选补全）", "SteamID (optional override)"),
                value = steamId,
                placeholder = "SteamID64 / AccountID32",
                icon = Icons.Rounded.Badge,
                iconShape = MaterialShapes.Pentagon,
                tone = WearActionTone.Tertiary,
            ) { input("SteamID / AccountID32", steamId, false) { steamId = it.trim(); invalidate() } }
        }
        item { WearInfoCard(words("加密文件需要原 manifest 与密码；整批解析后核对保存。","Encrypted files need their original manifest and password. Review the parsed batch before saving."),icon=Icons.Rounded.Security,polygon=MaterialShapes.Pentagon) }
        item { WearAction(words("解析并预览","Parse & preview"),enabled=files.isNotEmpty(),primary=true,icon=Icons.Rounded.Preview,iconShape=MaterialShapes.Sunny,tone=WearActionTone.Tertiary) {
            val batch=files.toList(); val manifestText=manifest; val secret=password; val override=if(batch.size==1) steamId.ifBlank { null } else null
            password=""
            actions.run {
                try { previews=withContext(Dispatchers.Default) { SteamImportBatch.parse(batch,manifestText,secret,override) } }
                catch(cancel: kotlinx.coroutines.CancellationException) { throw cancel }
                catch(_: Exception) { previews=emptyList(); actions.message=words("整批解析失败，未保存。请检查文件、manifest、密码及 SteamID；同一 SteamID 的不同令牌需分开核对。","Batch parsing failed. Nothing saved. Check files, manifest, password and SteamID. Review different Guards for one SteamID separately.") }
            }
        } }
        if(previews.isNotEmpty()) {
            items(previews) { payload -> WearInfoCard(payload.displayName+"\n"+if(payload.hasRealSteamId) payload.steamId else words("未提供 SteamID，仅离线令牌","No SteamID; offline Guard"),icon=Icons.Rounded.SportsEsports,polygon=MaterialShapes.Clover4Leaf,tone=WearActionTone.Tertiary) }
            item { WearAction(words("覆盖已有账号","Replace existing accounts"),if(replace) words("已开启：会替换令牌和会话","On: replaces Guard and session") else words("关闭：跳过重复","Off: skip duplicates"),icon=Icons.Rounded.SwapHoriz,iconShape=MaterialShapes.Diamond,tone=if(replace) WearActionTone.Error else WearActionTone.Default) { replace=!replace } }
            item { WearAction(words("核对并导入","Review & import"),primary=true,icon=Icons.Rounded.CheckCircle,iconShape=MaterialShapes.Sunny,tone=WearActionTone.Tertiary) {
                val batch=previews.toList(); val replaceExisting=replace
                actions.ask(words("导入这些 Steam 账号？","Import these Steam accounts?"),batch.joinToString("\n") { it.displayName+" · "+if(it.hasRealSteamId) it.steamId else words("离线","Offline") }+"\n"+
                    if(replaceExisting) words("已有账号的令牌与会话将被替换，名称和分类保留；缺失 SteamID 的副本不降级完整账号。","Existing Guard and session will be replaced, keeping names and categories. Copies missing SteamID will not downgrade complete accounts.") else words("已有账号会跳过，不覆盖令牌和会话。","Existing accounts will be skipped, keeping Guard and session.")) {
                    var result: SteamImportBatch.Merge?=null
                    repository.update(session) { current ->
                        val merged=SteamImportBatch.merge(current.vault.steamAccounts,batch,replaceExisting)
                        result=merged
                        current.copy(vault=current.vault.copy(steamAccounts=merged.accounts))
                    }
                    previews=emptyList(); files=emptyList(); manifest=null; password=""
                    val merged=requireNotNull(result)
                    actions.message=words("新增 ${merged.added}，替换 ${merged.replaced}，跳过 ${merged.skipped}。","Added ${merged.added}; replaced ${merged.replaced}; skipped ${merged.skipped}.")
                    done()
                }
            } }
        }
    }
}
