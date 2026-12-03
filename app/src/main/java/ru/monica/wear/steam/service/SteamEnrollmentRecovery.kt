package ru.monica.wear.steam.service

import kotlinx.serialization.Serializable

@Serializable enum class SteamEnrollmentKind { Activation, Transfer }
@Serializable enum class SteamEnrollmentStage { Pending, Ready }

/** Contains recovery secrets, never a password. Persist only in the encrypted recovery store. */
@Serializable data class SteamEnrollmentRecovery(
    val id: String = java.util.UUID.randomUUID().toString(),
    val steamId: String,
    val userName: String,
    val kind: SteamEnrollmentKind,
    val stage: SteamEnrollmentStage = SteamEnrollmentStage.Pending,
    val deviceId: String = "",
    val guardJson: String = "",
    val accessToken: String,
    val importAccessToken: String? = null,
    val refreshToken: String? = null,
    val validateSms: Boolean = true,
    val updatedAt: Long = System.currentTimeMillis(),
) {
    fun readyResult() = SteamLoginImportService.LoginResult.ReadyForImport(
        steamId, SteamLoginImportService.SteamGuardPayload(deviceId,guardJson),
        importAccessToken ?: accessToken, refreshToken, id,
    )
}
