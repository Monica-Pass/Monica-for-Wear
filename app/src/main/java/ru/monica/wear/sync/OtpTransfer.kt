package ru.monica.wear.sync

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import ru.monica.wear.crypto.OtpGenerator
import ru.monica.wear.model.*
import java.net.URLEncoder
import java.util.Base64

object OtpTransfer {
    private val json=Json { ignoreUnknownKeys=true; encodeDefaults=true }
    @Serializable private data class Backup(val format: String="monica-wear-otp", val version: Int=1, val entries: List<AuthenticatorEntry>)
    data class Merge(val entries: List<AuthenticatorEntry>, val added: Int, val duplicates: Int, val advancedCounters: Int)

    fun encode(entries: List<AuthenticatorEntry>): String {
        require(entries.isNotEmpty() && entries.size<=256)
        entries.forEach(OtpGenerator::validate)
        return json.encodeToString(Backup(entries=entries)).also { require(it.toByteArray().size<=1024*1024) }
    }

    fun parse(text: String): List<AuthenticatorEntry> {
        require(text.toByteArray().size<=1024*1024)
        val value=text.trim()
        val entries=when {
            value.startsWith("otpauth-migration://",true) -> GoogleOtpMigration.parse(value)
            value.startsWith('{') && runCatching { json.parseToJsonElement(value).jsonObject["format"]?.jsonPrimitive?.content=="monica-wear-otp" }.getOrDefault(false) -> {
                val backup=json.decodeFromString<Backup>(value)
                require(backup.version==1)
                // Restore as local records. Do not borrow another installation's remote IDs.
                backup.entries.map { it.copy(id=java.util.UUID.randomUUID().toString()) }
            }
            value.startsWith('{') -> listOf(OtpImport.parse(value))
            else -> value.lineSequence().map(String::trim).filter(String::isNotEmpty).flatMap { line ->
                if(line.startsWith("otpauth-migration://",true)) GoogleOtpMigration.parse(line).asSequence()
                else sequenceOf(OtpImport.parse(line))
            }.take(257).toList()
        }
        require(entries.isNotEmpty() && entries.size<=256)
        entries.forEach(OtpGenerator::validate)
        return entries
    }

    /** Deduplicates decoded secrets; never rolls an existing HOTP counter backwards. */
    fun merge(existing: List<AuthenticatorEntry>, incoming: List<AuthenticatorEntry>): Merge {
        incoming.forEach(OtpGenerator::validate)
        val result=existing.toMutableList()
        var added=0; var duplicates=0; var advanced=0
        val identities=existing.map { runCatching { identity(it) }.getOrNull() }.toMutableList()
        incoming.forEach { entry ->
            val key=identity(entry)
            val index=identities.indexOf(key)
            if(index<0) { result+=entry; identities+=key; added++ }
            else {
                duplicates++
                if(entry.type==OtpType.HOTP && entry.counter>result[index].counter) {
                    result[index]=result[index].copy(counter=entry.counter); advanced++
                }
            }
        }
        return Merge(result,added,duplicates,advanced)
    }

    private fun identity(entry: AuthenticatorEntry): List<String> {
        val secret=when {
            entry.type==OtpType.MOTP -> entry.secret
            entry.type==OtpType.STEAM && entry.secret.startsWith("steam://",true) -> runCatching { Base64.getEncoder().encodeToString(Base64.getDecoder().decode(entry.secret.substringAfter("://"))) }.getOrDefault(entry.secret)
            else -> {
                val decoded = OtpGenerator.decodeBase32(entry.secret)
                if (decoded.isNotEmpty()) Base64.getEncoder().encodeToString(decoded) else entry.secret.trim()
            }
        }
        return listOf(entry.type.name,entry.issuer,entry.account,secret,entry.algorithm.uppercase(java.util.Locale.ROOT),entry.digits.toString(),entry.period.toString(),entry.pin)
    }

    fun uri(entry: AuthenticatorEntry): String {
        OtpGenerator.validate(entry)
        fun encode(v: String)=URLEncoder.encode(v,"UTF-8").replace("+","%20")
        if(entry.type==OtpType.MOTP) return "motp://${encode(entry.issuer)}:${encode(entry.account)}?secret=${encode(entry.secret)}&pin=${encode(entry.pin)}"
        // A steam:// secret is Base64 rather than the Base32 required by otpauth encoders.
        if(entry.type==OtpType.STEAM && entry.secret.startsWith("steam://",true)) return entry.secret
        val host=when(entry.type) { OtpType.HOTP -> "hotp"; OtpType.YANDEX -> "yaotp"; else -> "totp" }
        val label=listOf(entry.issuer,entry.account).filter(String::isNotBlank).joinToString(":")
        val params=linkedMapOf("secret" to entry.secret,"issuer" to entry.issuer,"algorithm" to entry.algorithm,"digits" to entry.digits.toString(),"period" to entry.period.toString())
        if(entry.type==OtpType.HOTP) params["counter"]=entry.counter.toString()
        if(entry.type==OtpType.STEAM) params["encoder"]="steam"
        if(entry.pin.isNotBlank()) params["pin"]=entry.pin
        return "otpauth://$host/${encode(label)}?"+params.entries.joinToString("&") { encode(it.key)+"="+encode(it.value) }
    }
}
