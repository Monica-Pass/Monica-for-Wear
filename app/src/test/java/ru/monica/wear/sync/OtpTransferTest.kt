package ru.monica.wear.sync

import java.io.ByteArrayOutputStream
import java.util.Base64
import org.junit.Assert.*
import org.junit.Test
import ru.monica.wear.crypto.OtpGenerator
import ru.monica.wear.model.*

class OtpTransferTest {
    private val entry=AuthenticatorEntry("remote:phone:id","Example","alice+watch@example.test","GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ",OtpType.HOTP,counter=42,notes="Note\n二行",folder="Work",favorite=true)
    @Test fun backupRoundTripKeepsAllFieldsWithFreshLocalIds() {
        val restored=OtpTransfer.parse(OtpTransfer.encode(listOf(entry))).single()
        assertNotEquals(entry.id,restored.id)
        assertEquals(entry.copy(id=restored.id),restored)
    }
    @Test fun uriRoundTripKeepsAlgorithmsTypesAndLabels() {
        for(type in OtpType.entries) {
            val original=entry.copy(type=type,secret=if(type==OtpType.MOTP) "0123456789abcdef" else entry.secret,
                pin=if(type==OtpType.MOTP) "1234" else "",period=if(type==OtpType.MOTP) 10 else 30,digits=if(type==OtpType.STEAM) 5 else 6)
            val decoded=OtpImport.parse(OtpTransfer.uri(original))
            assertEquals(type,decoded.type)
            assertEquals(original.account,decoded.account)
            assertEquals(OtpGenerator.code(original,1_700_000_000L),OtpGenerator.code(decoded,1_700_000_000L))
        }
    }
    @Test fun deduplicationNormalizesSecretsAndNeverRollsHotpBackward() {
        val incoming=entry.copy(id="new",secret=entry.secret.lowercase().chunked(4).joinToString(" "),counter=2)
        val low=OtpTransfer.merge(listOf(entry),listOf(incoming))
        assertEquals(0,low.added); assertEquals(1,low.duplicates); assertEquals(42L,low.entries.single().counter)
        val high=OtpTransfer.merge(low.entries,listOf(incoming.copy(counter=50)))
        assertEquals(1,high.advancedCounters); assertEquals(entry.id,high.entries.single().id); assertEquals(50L,high.entries.single().counter)
    }
    @Test fun oneBadLineRejectsWholeBatchAndBackupVersionIsChecked() {
        assertTrue(runCatching { OtpTransfer.parse(OtpTransfer.uri(entry)+"\notpauth://totp/bad?secret=JBSWY3DPEHPK3PXP&algorithm=MD5") }.isFailure)
        assertTrue(runCatching { OtpTransfer.parse(OtpTransfer.encode(listOf(entry)).replace("\"version\":1","\"version\":99")) }.isFailure)
    }
    @Test fun syntheticGoogleMigrationImportsAllAndPreservesHotpParameters() {
        val result=GoogleOtpMigration.parse(migration(otp("First",2,1),otp("Second",1,2,counter=42)))
        assertEquals(2,result.size)
        assertEquals("First",result[0].account)
        assertEquals(OtpType.HOTP,result[1].type)
        assertEquals("SHA256",result[1].algorithm)
        assertEquals(42L,result[1].counter)
    }
    @Test fun migrationRejectsPartialBatchUnsupportedAlgorithmAndTruncatedProtobuf() {
        assertTrue(runCatching { GoogleOtpMigration.parse(migration(otp("A",2,1),batch=2)) }.exceptionOrNull()?.message=="MULTI_QR_BATCH")
        assertTrue(runCatching { GoogleOtpMigration.parse(migration(otp("A",2,4))) }.isFailure)
        assertTrue(runCatching { GoogleOtpMigration.parse("otpauth-migration://offline?data=CoCAgIAI") }.isFailure)
    }
    @Test fun syncedFavoriteCanBeDisabledAndLocalFavoriteCanBeEnabled() {
        assertTrue(WearState().isFavorite(entry))
        assertFalse(WearState(favoriteOverrides=mapOf(entry.id to false)).isFavorite(entry))
        assertTrue(WearState(localFavorites=setOf(entry.id)).isFavorite(entry.copy(favorite=false)))
    }
    private fun otp(name: String,type: Int,algorithm: Int,counter: Long=0): ByteArray = ByteArrayOutputStream().apply {
        field(1,byteArrayOf(1,2,3,4,5)); field(2,name.toByteArray()); number(4,algorithm.toLong()); number(5,1); number(6,type.toLong()); number(7,counter)
    }.toByteArray()
    private fun migration(vararg items: ByteArray,batch: Int=1): String {
        val bytes=ByteArrayOutputStream().apply { items.forEach { field(1,it) }; number(2,2); number(3,batch.toLong()); number(4,0) }.toByteArray()
        return "otpauth-migration://offline?data="+java.net.URLEncoder.encode(Base64.getEncoder().encodeToString(bytes),"UTF-8")
    }
    private fun ByteArrayOutputStream.number(field: Int,value: Long) { variable((field shl 3).toLong()); variable(value) }
    private fun ByteArrayOutputStream.field(field: Int,bytes: ByteArray) { variable(((field shl 3) or 2).toLong()); variable(bytes.size.toLong()); write(bytes) }
    private fun ByteArrayOutputStream.variable(number: Long) { var value=number; while(value>127) { write(((value and 127) or 128).toInt()); value=value ushr 7 }; write(value.toInt()) }
}
