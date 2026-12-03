package ru.monica.wear.ui

import android.content.Context
import android.content.Intent
import android.net.Uri

fun openWebsite(context: Context,value: String,actions: UiActions) {
    val uri=Uri.parse(value)
    if(uri.scheme?.lowercase() !in setOf("https","http") || uri.host.isNullOrBlank()) {
        actions.message=words("仅支持 http / https 网页，可复制原链接。","Only http / https websites can be opened. You can copy the link."); return
    }
    try { context.startActivity(Intent(Intent.ACTION_VIEW,uri).addCategory(Intent.CATEGORY_BROWSABLE)) }
    catch(_: android.content.ActivityNotFoundException) { actions.message=words("手表没有可用浏览器，可复制链接。","No browser is available on the watch. You can copy the link.") }
}
