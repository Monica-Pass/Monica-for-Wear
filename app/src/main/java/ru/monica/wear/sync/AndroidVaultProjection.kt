package ru.monica.wear.sync

import org.json.JSONArray
import org.json.JSONObject
import ru.monica.wear.model.*
import ru.monica.wear.steam.data.SteamAccount
import ru.monica.wear.steam.importer.SteamMaFileParser
import ru.monica.wear.steam.importer.SteamMaFilePayload

/** Only OTP and Steam records survive the authenticated Android snapshot projection. */
object AndroidVaultProjection {
    data class Snapshot(val otp: List<AuthenticatorEntry>, val steam: List<SteamAccount>, val skipped: Int = 0)
    fun parse(items: JSONArray, peer: String): Snapshot {
        val otp = mutableListOf<AuthenticatorEntry>()
        val steam = mutableListOf<SteamAccount>()
        var skipped = 0
        for (i in 0 until items.length()) {
            val item = items.getJSONObject(i)
            if (item.getBoolean("deleted")) continue
            val record = item.getJSONObject("data")
            val id = "remote:$peer:${item.getString("id")}"
            when (record.optString("entry_type")) {
                "totp" -> {
                    val parsed = runCatching {
                        val payload = record.getJSONObject("payload")
                        val raw = payload.get("item_data").let { if (it is JSONObject) it else JSONObject(it as String) }
                        fromJson(raw, id, record.optString("title"), record.optString("folder"), payload.optString("notes"), record.toString())
                            .copy(favorite = payload.optBoolean("is_favorite"))
                    }.getOrNull()
                    if (parsed != null) otp += parsed else skipped++
                }
                "login-otp" -> {
                    val parsed = runCatching {
                        OtpImport.parse(record.getString("authenticator_key"), id, record.optString("title"), record.optString("username"))
                            .copy(folder = record.optString("folder"))
                    }.getOrNull()
                    if (parsed != null) otp += parsed else skipped++
                }
                "steam-mafile" -> {
                    val parsed = runCatching {
                        val payload = SteamMaFileParser().parse(record.getJSONObject("payload").getString("mafile_json"), allowMissingSteamId = true)
                        account(payload, stableSteamId(id), record.optString("title").ifBlank { payload.displayName })
                            .copy(syncOrigin = peer, watchFolder = record.optString("folder"))
                    }.getOrNull()
                    if (parsed != null) steam += parsed else skipped++
                }
            }
        }
        return Snapshot(otp, steam, skipped)
    }
    fun stableSteamId(id: String): Long = java.nio.ByteBuffer.wrap(java.security.MessageDigest.getInstance("SHA-256").digest(id.toByteArray())).long and Long.MAX_VALUE
    fun account(p: SteamMaFilePayload, id: Long, title: String = p.displayName) = SteamAccount(
        id, p.steamId, p.accountName, title, p.deviceId, p.sharedSecret, p.identitySecret,
        p.revocationCode, p.tokenGid, p.accessToken, p.refreshToken, p.steamLoginSecure,
        p.rawJson, false, 0, System.currentTimeMillis(), System.currentTimeMillis())
    fun fromJson(raw: JSONObject, id: String, title: String = "", folder: String = "", notes: String = "", source: String = ""): AuthenticatorEntry {
        val type = OtpType.valueOf(raw.optString("otpType", "TOTP").uppercase(java.util.Locale.ROOT))
        return AuthenticatorEntry(id, raw.optString("issuer").ifBlank { title }, raw.optString("accountName"),
            if(type==OtpType.STEAM && raw.optString("steamSharedSecretBase64").isNotBlank()) "steam://${raw.getString("steamSharedSecretBase64")}" else raw.getString("secret"), type, when(type) { OtpType.STEAM -> 30; OtpType.MOTP -> 10; else -> raw.optInt("period",30) },
            if(type==OtpType.STEAM) 5 else raw.optInt("digits",6), raw.optString("algorithm","SHA1"), raw.optLong("counter"),
            raw.optString("pin"), notes, folder, sourceRecord=source,link=raw.optString("link"),associatedApp=raw.optString("associatedApp")).also { ru.monica.wear.crypto.OtpGenerator.validate(it) }
    }
}
