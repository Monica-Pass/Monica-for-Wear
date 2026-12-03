package ru.monica.wear.crypto

import org.junit.Assert.*
import org.junit.Test
import ru.monica.wear.model.*
import ru.monica.wear.sync.OtpImport

class OtpGeneratorTest {
    private val secret="GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ"
    @Test fun rfc4226() {
        listOf("755224","287082","359152","969429","338314","254676","287922","162583","399871","520489").forEachIndexed { counter, expected -> assertEquals(expected,OtpGenerator.hotp(secret,counter.toLong())) }
    }
    @Test fun rfc6238AllAlgorithms() {
        val times=listOf(59L,1111111109L,1111111111L,1234567890L,2000000000L,20000000000L)
        val sha1=listOf("94287082","07081804","14050471","89005924","69279037","65353130")
        val sha256=listOf("46119246","68084774","67062674","91819424","90698825","77737706")
        val sha512=listOf("90693936","25091201","99943326","93441116","38618901","47863826")
        val k256="GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQGEZA"
        val k512="GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQGEZDGNA"
        times.forEachIndexed { index,t ->
            assertEquals(sha1[index],OtpGenerator.totp(secret,t,digits=8))
            assertEquals(sha256[index],OtpGenerator.totp(k256,t,digits=8,algorithm="SHA256"))
            assertEquals(sha512[index],OtpGenerator.totp(k512,t,digits=8,algorithm="SHA512"))
        }
    }
    @Test fun arbitrarySecretsMatchAndroidAndInvalidParametersFail() {
        // Matches Monica Android TotpGenerator: lenient Base32 decoding accepts arbitrary non-blank secrets.
        listOf("hello", "ABC", "ABCDEF", "123456", "my-secret-0189!").forEach { casual ->
            val generated = OtpGenerator.totp(casual, 1_700_000_000L)
            assertEquals(casual, 6, generated.length)
            assertTrue(casual, generated.all(Char::isDigit))
        }
        // Secrets with zero Base32 characters fall back to zeroCode / Steam fallback just like Android.
        assertEquals("000000", OtpGenerator.totp("!!!", 1_700_000_000L))
        assertEquals("2345B", OtpGenerator.code(AuthenticatorEntry("s", "Steam", "", "!!!", type = OtpType.STEAM, digits = 5), 1_700_000_000L))
        // Blank secrets and invalid parameters still fail.
        assertTrue(runCatching { OtpGenerator.hotp("   ", 0) }.isFailure)
        assertTrue(runCatching { OtpGenerator.hotp(secret,-1) }.isFailure)
        assertTrue(runCatching { OtpGenerator.hotp(secret,0,algorithm="MD5") }.isFailure)
        assertTrue(runCatching { OtpGenerator.totp(secret,0,period=0) }.isFailure)
    }
    @Test fun uriLabelPreservesAccountAndPlus() {
        val value=OtpImport.parse("otpauth://totp/alice%2Bwatch%40example.test?secret=$secret&issuer=Example")
        assertEquals("alice+watch@example.test",value.account); assertEquals("Example",value.issuer)
        val colon=OtpImport.parse("otpauth://hotp/Example%3Aalice?secret=$secret&counter=9")
        assertEquals("alice",colon.account); assertEquals(OtpType.HOTP,colon.type); assertEquals(9L,colon.counter)
    }
    @Test fun countdownHasNoZeroFrame() { assertEquals(30,OtpGenerator.remaining(30,60)); assertEquals(1,OtpGenerator.remaining(30,89)) }
    @Test fun androidSteamUriMatchesKnownGuardCode() {
        val imported=OtpImport.parse("steam://MTIzNDU2Nzg5MDEyMzQ1Njc4OTA=")
        assertEquals("R87JJ",OtpGenerator.code(imported,1_700_000_000L))
    }
    @Test fun motpAndYandexImportKeepsParameters() {
        val motp=OtpImport.parse("motp://Example:alice?secret=0123456789abcdef&pin=1234")
        assertEquals(OtpType.MOTP,motp.type); assertEquals("alice",motp.account); assertEquals(10,motp.period)
        assertEquals(6,OtpGenerator.code(motp,1_700_000_000L).length)
        assertTrue(runCatching { OtpImport.parse("motp://Example:alice?secret=0123456789abcdef&pin=bad") }.isFailure)
        val yandex=OtpImport.parse("otpauth://yaotp/alice?secret=$secret&period=60&digits=8&algorithm=SHA256")
        assertEquals(OtpType.YANDEX,yandex.type); assertEquals(60,yandex.period); assertEquals("SHA256",yandex.algorithm)
    }
}
