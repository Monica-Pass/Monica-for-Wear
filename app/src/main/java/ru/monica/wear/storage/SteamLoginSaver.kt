package ru.monica.wear.storage

import ru.monica.wear.steam.importer.SteamMaFileParser
import ru.monica.wear.steam.service.SteamLoginImportService.LoginResult
import ru.monica.wear.sync.AndroidVaultProjection

/** Idempotent when a recovered Ready record was saved just before a process interruption. */
object SteamLoginSaver {
    suspend fun save(repository: WearRepository,result: LoginResult.ReadyForImport,
        existingId: Long?=null,expectedSession: Long=repository.sessionId) {
        repository.update(expectedSession) { current ->
            val existing=existingId?.let { id -> requireNotNull(current.vault.steamAccounts.firstOrNull { it.id==id }) }
            val updated=if(existing!=null) {
                require(existing.steamId==result.steamId) { "steam_account_mismatch" }
                existing.copy(accessToken=result.accessToken,refreshToken=result.refreshToken ?: existing.refreshToken,
                    steamLoginSecure="${result.steamId}||${result.accessToken}",updatedAt=System.currentTimeMillis())
            } else {
                require(!result.payload.sessionOnly) { "authenticator_payload_required" }
                val parsed=SteamMaFileParser().parseSteamGuardJson(result.steamId,result.payload.deviceId,
                    result.payload.steamGuardJson,result.accessToken,result.refreshToken)
                require(parsed.steamId==result.steamId)
                val prior=current.vault.steamAccounts.firstOrNull { it.steamId==parsed.steamId || it.sharedSecret==parsed.sharedSecret }
                AndroidVaultProjection.account(parsed,prior?.id ?: AndroidVaultProjection.stableSteamId(java.util.UUID.randomUUID().toString())).copy(
                    accessToken=result.accessToken,refreshToken=result.refreshToken,
                    steamLoginSecure="${result.steamId}||${result.accessToken}",displayName=prior?.displayName ?: parsed.displayName,
                    syncOrigin=prior?.syncOrigin,categoryId=prior?.categoryId,storageFolderId=prior?.storageFolderId,
                    sortOrder=prior?.sortOrder ?: 0,createdAt=prior?.createdAt ?: System.currentTimeMillis(),watchFolder=prior?.watchFolder.orEmpty())
            }
            current.copy(vault=current.vault.copy(steamAccounts=current.vault.steamAccounts.filterNot { it.id==updated.id }+updated))
        }
    }
}
