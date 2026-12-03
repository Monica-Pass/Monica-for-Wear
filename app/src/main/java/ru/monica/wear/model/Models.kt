package ru.monica.wear.model

import kotlinx.serialization.Serializable
import ru.monica.wear.steam.data.SteamAccount

@Serializable
data class AuthenticatorEntry(
    val id: String, val issuer: String, val account: String, val secret: String,
    val type: OtpType = OtpType.TOTP, val period: Int = 30, val digits: Int = 6,
    val algorithm: String = "SHA1", val counter: Long = 0, val pin: String = "",
    val notes: String = "", val folder: String = "", val favorite: Boolean = false,
    val sourceRecord: String = "", val link: String = "", val associatedApp: String = "",
)
@Serializable enum class OtpType { TOTP, HOTP, STEAM, YANDEX, MOTP }
@Serializable enum class DialShapePreset { Sunny, VerySunny, SoftBurst, Cookie12Sided, Cookie9Sided, Cookie7Sided, Flower, Clover8Leaf }
@Serializable
data class WearVault(
    val revision: Long = 0, val authenticators: List<AuthenticatorEntry> = emptyList(),
    val steamAccounts: List<SteamAccount> = emptyList(), val lastSyncedAt: Long? = null,
)
@Serializable
data class TrustedPhone(val deviceId: String, val name: String, val pairId: String, val key: String, val address: String = "")
@Serializable
data class WearState(
    val vault: WearVault = WearVault(), val deviceId: String = java.util.UUID.randomUUID().toString(),
    val replicaKey: String = randomKey(), val phones: List<TrustedPhone> = emptyList(),
    val hiddenCodes: Boolean = false, val timeOffset: Int = 0,
    val localFavorites: Set<String> = emptySet(), val excludedIds: Set<String> = emptySet(),
    val saleReceipts: List<ru.monica.wear.steam.market.SteamSaleReceipt> = emptyList(),
    val favoriteOverrides: Map<String,Boolean> = emptyMap(),
    val folderOverrides: Map<String,String> = emptyMap(),
    val allowScreenshots: Boolean = true,
    val autoLockSeconds: Int = 0,
    val lastViewedKey: String = "",
    val dialShape: DialShapePreset = DialShapePreset.Sunny,
    val countdownVibration: Boolean = true,
) {
    companion object {
        fun randomKey(): String = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32).also { java.security.SecureRandom().nextBytes(it) })
    }
}

fun WearState.isFavorite(entry: AuthenticatorEntry): Boolean = favoriteOverrides[entry.id] ?: (entry.favorite || entry.id in localFavorites)
fun WearState.isSteamFavorite(account: SteamAccount): Boolean = favoriteOverrides["steam:${account.id}"] ?: false
enum class SyncPhase { Idle, Discovering, Pairing, Connecting, Receiving, Reviewing, Applying, Complete, Failed }
data class SyncState(
    val phase: SyncPhase = SyncPhase.Idle,
    val invitation: String = "",
    val transferred: Long = 0,
    val total: Long = 0,
    val message: String = "",
    val deletions: Int = 0,
    val detail: String = "",
    val syncedOtp: Int = 0,
    val syncedSteam: Int = 0,
    val skipped: Int = 0,
)

