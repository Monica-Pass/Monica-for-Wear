package ru.monica.wear

import android.content.ContextWrapper
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import ru.monica.wear.crypto.OtpGenerator
import ru.monica.wear.model.*
import ru.monica.wear.storage.WearRepository
import ru.monica.wear.sync.WearLanSync
import java.io.File

/** Opt-in two-device test. Host relays control text only; payload uses emulator WiFi. */
class CrossDeviceWifiTest {
    @Test fun androidToWatchOverWifi() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("crossDeviceWifi")=="true")
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val root=File(context.cacheDir,"wear-wifi-interop").apply { mkdirs() }
        val store=File(root,"store").apply { mkdirs() }
        val isolated=object: ContextWrapper(context) { override fun getNoBackupFilesDir()=store }
        val repo=WearRepository(isolated); repo.load()
        repo.update(repo.sessionId) { it.copy(deviceId=InstrumentationRegistry.getArguments().getString("watchDeviceId") ?: "a-wear-wifi") }
        var controller=WearLanSync(context,repo)
        val checks=mutableListOf<String>()
        val phases=mutableListOf<String>()
        fun passed(value: String) { checks+=value; File(root,"checks").writeText(checks.joinToString("\n")) }
        fun command(value: String) { File(root,"command").writeText(value) }
        suspend fun until(label: String,predicate: () -> Boolean) = withTimeout(100_000) {
            while(!predicate()) {
                val state=controller.state.value
                val phase="$label:${state.phase}:${state.message}"
                if(phases.lastOrNull()!=phase) { phases+=phase; File(root,"phases").writeText(phases.joinToString("\n")) }
                check(state.phase!=SyncPhase.Failed) { "$label failed: ${state.message}" }
                delay(100)
            }
        }
        suspend fun sync(cmd: String,review: Boolean?=null) {
            command(cmd)
            delay(800)
            controller.synchronize(repo.state.value!!.phones.single())
            if(review!=null) {
                until(cmd) { controller.state.value.phase==SyncPhase.Reviewing }
                assertEquals(1,controller.state.value.deletions)
                controller.review(review)
            }
            until(cmd) { controller.state.value.phase==SyncPhase.Complete }
            delay(300)
        }
        try {
            controller.startPairing()
            until("invitation") { controller.state.value.invitation.isNotBlank() }
            command(controller.state.value.invitation)
            until("pair") { controller.state.value.phase==SyncPhase.Complete }
            assertTrue(repo.state.value!!.vault.authenticators.isEmpty())
            assertTrue(repo.state.value!!.vault.steamAccounts.isEmpty())
            val trust=repo.state.value!!.phones.single()
            assertEquals("10.0.2.16",trust.address)
            passed("First pairing exchanges trust only over direct WiFi")
            delay(500)
            sync("sync1")
            val vault=repo.state.value!!.vault
            assertEquals(4,vault.authenticators.size); assertEquals(1,vault.steamAccounts.size)
            val rfc=vault.authenticators.single { it.issuer=="WiFi RFC6238" }
            assertEquals("287082",OtpGenerator.code(rfc,59))
            assertEquals("WiFi interop",rfc.folder)
            assertTrue(rfc.favorite)
            assertEquals("Synthetic WiFi notes",rfc.notes)
            assertEquals("https://example.test/otp",rfc.link); assertEquals("org.example.wifi",rfc.associatedApp)
            val sha=vault.authenticators.single { it.issuer=="WiFi SHA256" }
            assertEquals(8,sha.digits); assertEquals(60,sha.period); assertEquals("SHA256",sha.algorithm)
            val hotp=vault.authenticators.single { it.type==OtpType.HOTP }
            assertEquals(7L,hotp.counter); assertEquals("162583",OtpGenerator.code(hotp,59))
            assertTrue(vault.authenticators.none { it.sourceRecord.contains("MUST-NOT-REACH-WATCH") })
            passed("TOTP RFC vector, SHA256/8digits/60s, HOTP counter, login OTP, folder, notes, association")
            val steam=vault.steamAccounts.single()
            assertEquals("wifi_full",steam.accountName); assertEquals("76561198000000000",steam.steamId)
            assertEquals("MTIzNDU2Nzg5MDEyMzQ1Njc4OTA=",steam.sharedSecret)
            assertEquals(steam.sharedSecret,steam.identitySecret)
            assertEquals("synthetic-access",steam.accessToken); assertEquals("synthetic-refresh",steam.refreshToken)
            assertEquals("R00000",steam.revocationCode); assertEquals("123456",steam.tokenGid)
            assertEquals("android:wifi-fixture",steam.deviceId)
            assertEquals("WiFi interop",steam.watchFolder)
            assertEquals("preserved",JSONObject(steam.rawSteamGuardJson).getString("future_field"))
            assertTrue(steam.canUseConfirmations && steam.canApproveLogins)
            passed("Steam identity, secrets, tokens, recovery metadata, unknown maFile fields and capabilities")
            controller.cancel(); delay(400); repo.clearMemory(); repo.load()
            assertEquals(trust,repo.state.value!!.phones.single())
            controller=WearLanSync(context,repo)
            sync("update")
            assertEquals(4,repo.state.value!!.vault.authenticators.size)
            assertEquals("Updated over WiFi",repo.state.value!!.vault.authenticators.single { it.id==rfc.id }.notes)
            assertEquals(trust.key,repo.state.value!!.phones.single().key)
            passed("Reload encrypted store and reconnect without pairing; update preserves stable IDs and trust")
            sync("delete",false)
            assertEquals(4,repo.state.value!!.vault.authenticators.size)
            passed("Remote deletion review: keep local copy")
            command("sync-review-lock"); delay(800)
            controller.synchronize(repo.state.value!!.phones.single())
            until("lock-during-review") { controller.state.value.phase==SyncPhase.Reviewing }
            controller.cancel(); repo.clearMemory(); delay(500); repo.load()
            assertEquals(4,repo.state.value!!.vault.authenticators.size)
            controller=WearLanSync(context,repo)
            passed("Lock/cancel during pending deletion review does not commit incoming snapshot")
            sync("sync-delete-apply",true)
            assertEquals(3,repo.state.value!!.vault.authenticators.size)
            assertFalse(repo.state.value!!.vault.authenticators.any { it.id==rfc.id })
            passed("Remote deletion review: accept deletion")
            sync("sync-repeat")
            assertEquals(3,repo.state.value!!.vault.authenticators.size)
            assertEquals(1,repo.state.value!!.vault.steamAccounts.size)
            passed("Repeated snapshot is idempotent")
            val beforeOffline=repo.state.value!!
            command("network-off")
            withTimeout(15_000) { while(File(root,"network-ready").let { !it.exists() || it.readText().trim()!="network-off" }) delay(100) }
            controller=WearLanSync(context,repo); controller.synchronize(beforeOffline.phones.single())
            delay(2500)
            assertNotEquals(SyncPhase.Complete,controller.state.value.phase)
            controller.cancel(); delay(400)
            assertEquals(beforeOffline,repo.state.value)
            passed("WiFi disconnected: no false success or data mutation; cancellation completes")
            command("network-on")
            withTimeout(20_000) { while(File(root,"network-ready").readText().trim()!="network-on") delay(100) }
            controller=WearLanSync(context,repo)
            sync("sync-network-restored")
            assertEquals(3,repo.state.value!!.vault.authenticators.size)
            passed("WiFi restored: trusted synchronization succeeds without pairing")
            val before=repo.state.value!!
            controller.cancel(); delay(300)
            controller=WearLanSync(context,repo); controller.startPairing()
            until("cancel") { controller.state.value.invitation.isNotBlank() }
            controller.cancel(); until("cancelled") { controller.state.value.phase==SyncPhase.Idle }
            assertEquals(before,repo.state.value)
            passed("Cancel unconnected pairing leaves vault and trusted peer unchanged")
            command("stop")
            File(root,"result").writeText(JSONObject().put("passed",checks.size).put("checks",org.json.JSONArray(checks)).toString(2))
        } finally { controller.cancel(); delay(400); store.deleteRecursively(); File(root,"command").delete() }
    }
}
