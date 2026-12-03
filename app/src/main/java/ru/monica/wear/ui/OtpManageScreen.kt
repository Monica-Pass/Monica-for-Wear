package ru.monica.wear.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.runtime.*
import androidx.wear.compose.foundation.lazy.items
import ru.monica.wear.model.*
import ru.monica.wear.storage.WearRepository

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable fun OtpManageScreen(state: WearState,repository: WearRepository) {
    val actions=LocalActions.current; val input=rememberWatchInput()
    val session=remember { repository.sessionId }
    var query by remember { mutableStateOf("") }; var folder by remember { mutableStateOf<String?>(null) }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    var destination by remember { mutableStateOf("") }
    val folders=state.vault.authenticators.map { it.folder }.distinct().sorted()
    val visible=state.vault.authenticators.filter { (folder==null || it.folder==folder) && "${it.issuer} ${it.account}".contains(query,true) }.sortedBy { it.issuer.lowercase() }
    LaunchedEffect(state.vault.authenticators) { selected=selected.intersect(state.vault.authenticators.map { it.id }.toSet()) }
    fun review(title: String,detail: String,change: (WearState,Set<String>)->WearState) {
        val ids=selected.toSet()
        val names=state.vault.authenticators.filter { it.id in ids }.joinToString("\n") { it.issuer+" · "+it.account }
        actions.ask(title,names+"\n\n"+detail) {
            repository.update(session) { change(it,ids) }; selected=emptySet()
            actions.message=words("已处理 ${ids.size} 个验证码。","Updated ${ids.size} codes.")
        }
    }
    WearPage(
        title = words("管理验证码","Manage codes"),
        headerIcon = Icons.Rounded.Checklist,
        headerShape = MaterialShapes.Cookie6Sided,
    ) {
        item { WearPillNote(words("已选 ${selected.size} · 仅更改手表副本","${selected.size} selected · changes this watch"),icon=Icons.Rounded.Checklist) }
        // Float batch actions right at the top as soon as anything is selected so users never scroll past long lists.
        if (selected.isNotEmpty()) {
            item(key = "__manage_top_dest__") {
                WearFormField(
                    label = words("目标文件夹", "Destination folder"),
                    value = destination,
                    placeholder = words("未分组", "Unfiled"),
                    icon = Icons.Rounded.FolderOpen,
                    iconShape = MaterialShapes.Arch,
                ) {
                    input(words("文件夹，留空移到未分组", "Folder; empty for unfiled"), destination, false) { value ->
                        if (value.trim().length <= 256) destination = value.trim() else actions.message = words("文件夹名称过长。", "Folder name is too long.")
                    }
                }
            }
            item(key = "__manage_top_move__") {
                WearAction(words("移动所选","Move selected"),words("已选 ${selected.size} 项","${selected.size} selected"),primary=true,icon=Icons.AutoMirrored.Rounded.DriveFileMove,iconShape=MaterialShapes.Arch) {
                    val target=destination
                    review(words("移动这些验证码？","Move these codes?"),words("目标：","Destination: ")+target.ifBlank { words("未分组","Unfiled") }) { current,ids -> OtpManagement.move(current,ids,target) }
                }
            }
            for(value in listOf(true,false)) item(key = "__manage_top_fav_$value") {
                WearAction(if(value) words("收藏所选","Favorite selected") else words("取消所选收藏","Unfavorite selected"),icon=if(value) Icons.Rounded.Star else Icons.Rounded.StarOutline,iconShape=MaterialShapes.Sunny) {
                    review(if(value)words("收藏所选？","Favorite selected?") else words("取消收藏？","Unfavorite selected?"),"") { current,ids -> OtpManagement.favorite(current,ids,value) }
                }
            }
            item(key = "__manage_top_delete__") {
                WearAction(words("删除所选本机副本","Delete selected local copies"),icon=Icons.Rounded.DeleteOutline,tone=WearActionTone.Error) {
                    review(words("删除所选验证码？","Delete selected codes?"),words("手机数据不受影响。同步项目将保持排除，直到在同步设置中恢复。","Phone data is unaffected. Synced items remain excluded until restored in sync settings.")) { current,ids -> OtpManagement.delete(current,ids) }
                }
            }
        }
        item { WearAction(words("全选本页 / 清空","Select results / clear"),icon=Icons.Rounded.SelectAll,iconShape=MaterialShapes.Cookie4Sided) { val ids=visible.map { it.id }.take(256).toSet(); selected=if(selected.containsAll(ids)) selected-ids else (selected+ids).take(256).toSet() } }
        item {
            WearSearchBar(
                label = words("搜索", "Search"),
                query = query,
                onClear = { query = "" },
            ) { input(words("名称或账号", "Name or account"), query, false) { query = it } }
        }
        item {
            WearFormField(
                label = words("文件夹筛选", "Filter folder"),
                value = folder?.ifBlank { words("未分组", "Unfiled") } ?: words("全部", "All"),
                icon = Icons.Rounded.Folder,
                iconShape = MaterialShapes.Arch,
                picker = true,
            ) {
                val all = listOf<String?>(null) + folders; folder = all[(all.indexOf(folder) + 1) % all.size]
            }
        }
        items(visible,key={it.id}) { entry ->
            val checked = entry.id in selected
            WearAction(
                title = (if(checked)"☑ " else "☐ ")+entry.issuer.ifBlank { entry.account },
                subtitle = entry.account,
                icon = if(checked) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank,
                iconShape = if(checked) MaterialShapes.Sunny else MaterialShapes.Pentagon,
                tone = if(checked) WearActionTone.Tertiary else WearActionTone.Default,
            ) {
                if(checked) selected=selected-entry.id else if(selected.size<256) selected=selected+entry.id
            }
        }
    }
}
