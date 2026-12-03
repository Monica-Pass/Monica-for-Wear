package ru.monica.wear.steam.data

import kotlinx.serialization.Serializable

@Serializable
data class SteamAccount(
    val id: Long,
    val steamId: String,
    val accountName: String,
    val displayName: String,
    val deviceId: String,
    val sharedSecret: String,
    val identitySecret: String?,
    val revocationCode: String?,
    val tokenGid: String?,
    val accessToken: String?,
    val refreshToken: String?,
    val steamLoginSecure: String?,
    val rawSteamGuardJson: String,
    val selected: Boolean,
    val sortOrder: Int,
    val createdAt: Long,
    val updatedAt: Long,
    val categoryId: Long? = null,
    val storageFolderId: String? = null,
    val syncOrigin: String? = null,
    val watchFolder: String = "",
) {
    val hasRealSteamId: Boolean
        get() = steamId.matches(Regex("""7656119\d{10}"""))

    val visibleSteamId: String
        get() = steamId.takeIf { hasRealSteamId }.orEmpty()

    val canUseConfirmations: Boolean
        get() = hasRealSteamId &&
            !identitySecret.isNullOrBlank() &&
            (!accessToken.isNullOrBlank() || !refreshToken.isNullOrBlank())

    val canApproveLogins: Boolean
        get() = hasRealSteamId &&
            sharedSecret.isNotBlank() &&
            (!accessToken.isNullOrBlank() || !refreshToken.isNullOrBlank())
}
