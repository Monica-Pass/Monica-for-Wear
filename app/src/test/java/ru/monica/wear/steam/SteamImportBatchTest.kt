package ru.monica.wear.steam

import org.junit.Assert.*
import org.junit.Test
import ru.monica.wear.steam.importer.*
import ru.monica.wear.sync.AndroidVaultProjection

class SteamImportBatchTest {
    private val secret="MTIzNDU2Nzg5MDEyMzQ1Njc4OTA="
    private fun plain(id: String="76561198000000000",key: String=secret)=
        """{"steamid":"$id","account_name":"fixture","shared_secret":"$key"}"""
    @Test fun encryptedFilesMatchManifestByProviderFilename() {
        val entries=(0..1).map { index ->
            val salt=SteamMaFileCrypto.randomSaltBase64(); val iv=SteamMaFileCrypto.randomIvBase64()
            val id="7656119800000000$index"
            val key=if(index==0)secret else "YWJjZGVmZ2hpamtsbW5vcHFyc3Q="
            Triple(SteamImportFile("$id.maFile",SteamMaFileCrypto.encryptForTests("synthetic",salt,iv,plain(id,key))),salt,iv)
        }
        val manifest="""{"encrypted":true,"entries":[${entries.joinToString(",") { (file,salt,iv) ->
            """{"filename":"${file.name}","steamid":"${file.name.substringBefore('.')}","encryption_salt":"$salt","encryption_iv":"$iv"}"""
        }}]}"""
        val result=SteamImportBatch.parse(entries.map { it.first }.reversed(),manifest,"synthetic")
        assertEquals(listOf("76561198000000001","76561198000000000"),result.map { it.steamId })
        assertTrue(runCatching { SteamImportBatch.parse(entries.map { it.first },manifest,"wrong") }.isFailure)
    }
    @Test fun invalidOrConflictingFileRejectsWholeBatch() {
        val good=SteamImportFile("a.maFile",plain())
        assertTrue(runCatching { SteamImportBatch.parse(listOf(good,SteamImportFile("bad.maFile","{}"))) }.isFailure)
        assertTrue(runCatching { SteamImportBatch.parse(listOf(good,SteamImportFile("b.maFile",plain(key="YWJjZGVmZ2hpamtsbW5vcHFyc3Q=")))) }.isFailure)
        assertEquals(1,SteamImportBatch.parse(listOf(good,good.copy(name="copy.maFile"))).size)
    }
    @Test fun replacingPreservesIdentityAndLocalOrganization() {
        val parser=SteamMaFileParser()
        val prior=AndroidVaultProjection.account(parser.parse(plain()),42).copy(displayName="Local name",syncOrigin="phone",categoryId=9,storageFolderId="games",sortOrder=8,createdAt=123,watchFolder="Watch")
        val incoming=listOf(parser.parse(plain(key="YWJjZGVmZ2hpamtsbW5vcHFyc3Q=")))
        val skipped=SteamImportBatch.merge(listOf(prior),incoming,false)
        assertEquals(listOf(prior),skipped.accounts); assertEquals(1,skipped.skipped)
        val replaced=SteamImportBatch.merge(listOf(prior),incoming,true)
        assertEquals(1,replaced.replaced)
        val actual=replaced.accounts.single()
        assertEquals(prior.id,actual.id); assertEquals(prior.displayName,actual.displayName)
        assertEquals(prior.syncOrigin,actual.syncOrigin); assertEquals(prior.categoryId,actual.categoryId)
        assertEquals(prior.storageFolderId,actual.storageFolderId); assertEquals(prior.sortOrder,actual.sortOrder)
        assertEquals(prior.watchFolder,actual.watchFolder); assertEquals(prior.createdAt,actual.createdAt); assertEquals(incoming.single().sharedSecret,actual.sharedSecret)
    }
    @Test fun incompleteCopyCannotDowngradeCompleteAccount() {
        val prior=AndroidVaultProjection.account(SteamMaFileParser().parse(plain()),42)
        val missing=SteamImportBatch.parse(listOf(SteamImportFile("offline.maFile","""{"shared_secret":"$secret"}""")))
        val result=SteamImportBatch.merge(listOf(prior),missing,true)
        assertEquals(listOf(prior),result.accounts); assertEquals(1,result.skipped)
    }
    @Test fun duplicateFileOrderPreservesCompleteIdentity() {
        val offline=SteamImportFile("offline.maFile","""{"shared_secret":"$secret"}""")
        val complete=SteamImportFile("account.maFile",plain())
        for(files in listOf(listOf(offline,complete),listOf(complete,offline))) {
            val result=SteamImportBatch.parse(files)
            assertEquals(1,result.size); assertTrue(result.single().hasRealSteamId)
        }
        assertTrue(runCatching { SteamImportBatch.parse(listOf(complete,SteamImportFile("other",plain("76561198000000001")))) }.isFailure)
    }
    @Test fun boundsRejectWithoutPartialResults() {
        assertTrue(runCatching { SteamImportBatch.parse(emptyList()) }.isFailure)
        assertTrue(runCatching { SteamImportBatch.parse(List(33) { SteamImportFile("a",plain()) }) }.isFailure)
        assertTrue(runCatching { SteamImportBatch.parse(listOf(SteamImportFile("a","x".repeat(1024*1024+1)))) }.isFailure)
    }
}
