package ru.monica.wear.sync

import org.junit.Assert.*
import org.junit.Test
import ru.monica.wear.model.*

class OtpManagementTest {
    private val remote=AuthenticatorEntry("remote:phone:a","A","alice","JBSWY3DPEHPK3PXP",folder="Phone",link="https://example.test",associatedApp="org.example.app")
    private val local=remote.copy(id="local",issuer="B",folder="Other")
    private val state=WearState(vault=WearVault(authenticators=listOf(remote,local)))
    @Test fun folderOverrideSurvivesIncomingPhoneAndSupportsUnfiled() {
        val moved=OtpManagement.move(state,setOf(remote.id),"Watch")
        val merged=VaultMerge.apply(moved,"phone",listOf(remote),emptyList(),true,1)
        assertEquals("Watch",merged.vault.authenticators.first { it.id==remote.id }.folder)
        assertEquals(local,merged.vault.authenticators.first { it.id==local.id })
        val unfiled=OtpManagement.move(merged,setOf(remote.id),"")
        assertEquals("",VaultMerge.apply(unfiled,"phone",listOf(remote),emptyList(),true,2).vault.authenticators.first { it.id==remote.id }.folder)
    }
    @Test fun deleteStaysExcludedAndOnlyAffectsReviewedSelection() {
        val updated=OtpManagement.delete(OtpManagement.favorite(state,setOf(remote.id),true),setOf(remote.id))
        assertEquals(listOf(local),updated.vault.authenticators)
        assertFalse(updated.favoriteOverrides.containsKey(remote.id))
        assertEquals(listOf(local),VaultMerge.apply(updated,"phone",listOf(remote),emptyList(),true,1).vault.authenticators)
        assertTrue(runCatching { OtpManagement.delete(state,setOf("missing",local.id)) }.isFailure)
        assertEquals(2,state.vault.authenticators.size)
    }
    @Test fun associationMetadataSurvivesBackupWithFreshId() {
        val result=OtpTransfer.parse(OtpTransfer.encode(listOf(remote))).single()
        assertNotEquals(remote.id,result.id); assertEquals(remote.copy(id=result.id),result)
    }
}
