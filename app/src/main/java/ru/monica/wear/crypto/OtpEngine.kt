package ru.monica.wear.crypto

import ru.monica.wear.model.*
import ru.monica.wear.steam.core.SteamTotp
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.Base64
import java.util.Locale
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

object OtpGenerator {
    private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
    fun validate(item: AuthenticatorEntry) {
        require(item.secret.isNotBlank() && item.secret.length <= 8192 && item.counter >= 0 && item.period in 1..86400 && item.digits in 1..10)
        require(item.algorithm.uppercase(Locale.ROOT) in setOf("SHA1","SHA256","SHA512"))
        if(item.type==OtpType.MOTP) require(item.pin.length==4 && item.pin.all { it in '0'..'9' })
    }
    fun code(item: AuthenticatorEntry, nowSeconds: Long = System.currentTimeMillis()/1000): String {
        validate(item)
        return when(item.type) {
            OtpType.STEAM -> {
                val bytes = steamBytes(item.secret)
                if (bytes.isEmpty()) "2345B"
                else SteamTotp.generateAuthCode(Base64.getEncoder().encodeToString(bytes), nowSeconds)
            }
            OtpType.HOTP -> hotp(item.secret,item.counter,item.digits,item.algorithm)
            OtpType.MOTP -> MessageDigest.getInstance("MD5").digest("${nowSeconds/10}${item.secret}${item.pin}".toByteArray())
                .joinToString("") { "%02x".format(Locale.ROOT,it.toInt() and 255) }.filter(Char::isDigit).take(6).padEnd(6,'0')
            else -> hotp(item.secret,nowSeconds/item.period,item.digits,item.algorithm)
        }
    }
    fun period(item: AuthenticatorEntry): Int = when(item.type) { OtpType.MOTP -> 10; OtpType.STEAM -> 30; else -> item.period }
    fun remaining(period: Int = 30, nowSeconds: Long = System.currentTimeMillis()/1000): Int { require(period>0); return period - Math.floorMod(nowSeconds,period.toLong()).toInt() }
    fun steam(secret: String, nowSeconds: Long): String = SteamTotp.generateAuthCode(secret,nowSeconds)
    private fun steamBytes(secret: String): ByteArray = if(secret.startsWith("steam://",true)) runCatching { Base64.getDecoder().decode(secret.substringAfter("://")) }.getOrDefault(ByteArray(0)) else decodeBase32(secret)
    fun totp(secret: String, nowSeconds: Long, period: Int=30, digits: Int=6, algorithm: String="SHA1"): String { require(period>0); return hotp(secret,nowSeconds/period,digits,algorithm) }
    fun hotp(secret: String, counter: Long, digits: Int=6, algorithm: String="SHA1"): String {
        require(secret.isNotBlank() && counter>=0 && digits in 1..10)
        require(algorithm.uppercase(Locale.ROOT) in setOf("SHA1","SHA256","SHA512"))
        val key=decodeBase32(secret)
        if(key.isEmpty()) return "0".repeat(digits)
        val name="Hmac${algorithm.uppercase(Locale.ROOT)}"
        val digest=Mac.getInstance(name).run { init(SecretKeySpec(key,name)); doFinal(ByteBuffer.allocate(8).putLong(counter).array()) }
        val offset=digest.last().toInt() and 15
        val binary=ByteBuffer.wrap(digest,offset,4).int and 0x7fffffff
        var mod=1L; repeat(digits) { mod*=10 }
        key.fill(0)
        return (binary.toLong()%mod).toString().padStart(digits,'0')
    }
    /** Matches Monica Android TotpGenerator.decodeBase32: ignores whitespace, hyphens, and non-Base32 characters. */
    fun decodeBase32(input: String): ByteArray {
        val clean=input.replace(Regex("[\\s-]"),"").uppercase(Locale.ROOT)
        var buffer=0; var bits=0; val result=ArrayList<Byte>()
        for(c in clean) {
            val value = ALPHABET.indexOf(c)
            if (value == -1) continue
            buffer=(buffer shl 5) or value; bits+=5
            if(bits>=8) { result.add(((buffer shr (bits-8)) and 255).toByte()); bits-=8 }
        }
        return result.toByteArray()
    }
}
