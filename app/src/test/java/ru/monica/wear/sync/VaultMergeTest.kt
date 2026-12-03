package ru.monica.wear.sync

import org.junit.Assert.*
import org.junit.Test
import ru.monica.wear.model.*
import ru.monica.wear.steam.data.SteamAccount

class VaultMergeTest {
    private fun otp(id: String)=AuthenticatorEntry(id,"Fixture","test","JBSWY3DPEHPK3PXP")
    private fun steam(id: Long,peer: String?)=SteamAccount(id,"76561198000000000","fixture","Fixture","android:test","MTIzNDU2Nzg5MDEyMzQ1Njc4OTA=",null,null,null,null,null,null,"{}",false,0,1,1,syncOrigin=peer)
    @Test fun deletionReviewIncludesSteamAndPreservesOtherOrigins() {
        val before=WearState(vault=WearVault(authenticators=listOf(otp("remote:phone:a"),otp("local")),steamAccounts=listOf(steam(1,"phone"),steam(2,"other"),steam(3,null))))
        assertEquals(2,VaultMerge.deletionCount(before,"phone",emptyList(),emptyList()))
        val keep=VaultMerge.apply(before,"phone",emptyList(),emptyList(),false,100)
        assertEquals(before.vault.authenticators,keep.vault.authenticators); assertEquals(before.vault.steamAccounts,keep.vault.steamAccounts)
        val accepted=VaultMerge.apply(before,"phone",emptyList(),emptyList(),true,100)
        assertEquals(listOf("local"),accepted.vault.authenticators.map { it.id }); assertEquals(listOf(2L,3L),accepted.vault.steamAccounts.map { it.id })
    }
    @Test fun excludedRecordsStayDeletedUntilRestored() {
        val before=WearState(excludedIds=setOf("remote:phone:a","steam:1"))
        val merged=VaultMerge.apply(before,"phone",listOf(otp("remote:phone:a")),listOf(steam(1,"phone")),true,100)
        assertTrue(merged.vault.authenticators.isEmpty()); assertTrue(merged.vault.steamAccounts.isEmpty())
        val restored=VaultMerge.apply(merged.copy(excludedIds=emptySet()),"phone",listOf(otp("remote:phone:a")),listOf(steam(1,"phone")),true,200)
        assertEquals(1,restored.vault.authenticators.size); assertEquals(1,restored.vault.steamAccounts.size)
    }
    @Test fun steamWatchFoldersSurvivePhoneSnapshot() {
        val account=steam(1,"phone")
        val state=WearState(vault=WearVault(steamAccounts=listOf(account.copy(watchFolder="Games"))))
        assertEquals("Games",VaultMerge.apply(state,"phone",emptyList(),listOf(account),true,100).vault.steamAccounts.single().watchFolder)
    }
    @Test fun syncCannotRollBackLocallyAdvancedHotpCounter() {
        val item=otp("remote:phone:a").copy(type=OtpType.HOTP,counter=9)
        val before=WearState(vault=WearVault(authenticators=listOf(item)))
        assertEquals(9L,VaultMerge.apply(before,"phone",listOf(item.copy(counter=2)),emptyList(),true,100).vault.authenticators.single().counter)
        assertEquals(9L,VaultMerge.apply(before,"phone",listOf(item.copy(counter=2,secret=item.secret.lowercase())),emptyList(),true,100).vault.authenticators.single().counter)
        assertEquals(12L,VaultMerge.apply(before,"phone",listOf(item.copy(counter=12)),emptyList(),true,100).vault.authenticators.single().counter)
    }
}
