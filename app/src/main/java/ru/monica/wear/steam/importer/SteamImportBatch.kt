package ru.monica.wear.steam.importer

import ru.monica.wear.steam.data.SteamAccount
import ru.monica.wear.sync.AndroidVaultProjection

data class SteamImportFile(val name: String,val content: String)

object SteamImportBatch {
    data class Merge(val accounts: List<SteamAccount>,val added: Int,val replaced: Int,val skipped: Int)
    fun parse(files: List<SteamImportFile>,manifest: String?=null,password: String?=null,steamIdOverride: String?=null): List<SteamMaFilePayload> {
        require(files.size in 1..32)
        require(files.sumOf { it.content.toByteArray().size.toLong() }<=8*1024*1024)
        val parser=SteamMaFileParser()
        val entries=files.map { file ->
            require(file.content.toByteArray().size<=1024*1024 && file.name.length<=255)
            parser.parse(file.content,fileName=file.name,manifestContent=manifest,password=password,
                steamIdOverride=steamIdOverride,allowMissingSteamId=true)
        }
        // Two different Guards for one SteamID require the user to choose a source file.
        entries.filter { it.hasRealSteamId }.groupBy { it.steamId }.values.forEach { group ->
            require(group.map { it.sharedSecret }.distinct().size==1) { "conflicting_steam_authenticators" }
        }
        return entries.groupBy { it.sharedSecret }.values.map { copies ->
            require(copies.filter { it.hasRealSteamId }.map { it.steamId }.distinct().size<=1) { "conflicting_steam_identity" }
            // File ordering must not discard SteamID or online capabilities.
            copies.maxBy { (if(it.hasRealSteamId) 100 else 0)+(if(!it.identitySecret.isNullOrBlank()) 10 else 0)+
                (if(!it.accessToken.isNullOrBlank()) 1 else 0)+(if(!it.refreshToken.isNullOrBlank()) 1 else 0) }
        }
    }

    fun merge(existing: List<SteamAccount>,incoming: List<SteamMaFilePayload>,replaceExisting: Boolean): Merge {
        val result=existing.toMutableList()
        var added=0; var replaced=0; var skipped=0
        incoming.forEach { payload ->
            val index=result.indexOfFirst { it.sharedSecret==payload.sharedSecret || (payload.hasRealSteamId && it.steamId==payload.steamId) }
            if(index<0) {
                result+=AndroidVaultProjection.account(payload,AndroidVaultProjection.stableSteamId(java.util.UUID.randomUUID().toString()))
                added++
            } else {
                val prior=result[index]
                if(!replaceExisting || (!payload.hasRealSteamId && prior.hasRealSteamId)) skipped++
                else {
                    result[index]=AndroidVaultProjection.account(payload,prior.id,prior.displayName).copy(
                        syncOrigin=prior.syncOrigin,categoryId=prior.categoryId,storageFolderId=prior.storageFolderId,
                        sortOrder=prior.sortOrder,createdAt=prior.createdAt,watchFolder=prior.watchFolder)
                    replaced++
                }
            }
        }
        return Merge(result,added,replaced,skipped)
    }
}
