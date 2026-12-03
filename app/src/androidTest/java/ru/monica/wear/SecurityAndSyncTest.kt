package ru.monica.wear

import android.content.Context
import android.content.ContextWrapper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import ru.monica.wear.crypto.OtpGenerator
import ru.monica.wear.model.*
import ru.monica.wear.storage.*
import ru.monica.wear.sync.*
import java.io.File

@RunWith(AndroidJUnit4::class)
class SecurityAndSyncTest {
    private val context get()=InstrumentationRegistry.getInstrumentation().targetContext
    private fun isolated(root: File)=object: ContextWrapper(context) { override fun getNoBackupFilesDir(): File=root.apply { mkdirs() } }
    @Test fun encryptedRoundTripAndCorruptionPreservesOriginal() {
        val root=File(context.cacheDir,"store-test-${java.util.UUID.randomUUID()}")
        try {
            val store=VaultStore(isolated(root))
            val state=WearState(vault=WearVault(authenticators=listOf(AuthenticatorEntry("otp","Synthetic","alice@example.test","JBSWY3DPEHPK3PXP"))))
            store.write(state); assertEquals(state,store.read())
            val file=File(root,"wear-vault.v1"); val bytes=file.readBytes()
            assertFalse(bytes.toString(Charsets.UTF_8).contains("JBSWY3DPEHPK3PXP"))
            bytes[bytes.lastIndex]=(bytes.last().toInt() xor 1).toByte(); file.writeBytes(bytes)
            assertTrue(runCatching { store.read() }.exceptionOrNull() is VaultUnavailableException)
            assertArrayEquals(bytes,file.readBytes())
        } finally { root.deleteRecursively() }
    }
    @Test fun lockedSessionCannotPublishOldUpdates()=runBlocking {
        val root=File(context.cacheDir,"session-test-${java.util.UUID.randomUUID()}")
        try {
            val repo=WearRepository(isolated(root)); repo.load(); val old=repo.sessionId
            repo.clearMemory(); repo.load()
            assertTrue(runCatching { repo.update(old) { it.copy(timeOffset=100) } }.isFailure)
            assertEquals(0,repo.state.value!!.timeOffset)
        } finally { root.deleteRecursively() }
    }
    @Test fun watchControllerPairsAndReceivesThroughTrustedDiscovery()=runBlocking {
        val root=File(context.cacheDir,"controller-test-${java.util.UUID.randomUUID()}").apply { mkdirs() }
        val repo=WearRepository(isolated(File(root,"store"))); repo.load()
        val controller=WearLanSync(context,repo); var replica: Long?=null; val jobs=mutableListOf<Long>()
        try {
            replica=NativeLan.call("replica_open","path" to File(root,"phone.replica").path,"key" to WearState.randomKey(),"device_id" to "phone-fixture").getLong("handle")
            NativeLan.call("replica_scan_begin","handle" to replica,"scopes" to JSONArray().put("vault"))
            val raw=JSONObject().put("secret","JBSWY3DPEHPK3PXP").put("issuer","Controller fixture").put("otpType","TOTP")
            val data=JSONObject().put("entry_type","totp").put("title","Controller fixture").put("folder","").put("payload",JSONObject().put("item_data",raw.toString()))
            val entry=JSONObject().put("local_id","otp").put("global_id","otp-controller").put("scope","vault").put("guard","v1").put("deleted",false).put("data",data)
            NativeLan.call("replica_scan_batch","handle" to replica,"entries" to JSONArray().put(entry)); NativeLan.call("replica_scan_end","handle" to replica)
            val out=File(root,"out").apply { mkdirs() }
            val exported=NativeLan.call("replica_export","handle" to replica,"path" to File(out,"changes.mdbxsync").path)
            fun device(mode: String,revision: String,pair: String="")=JSONObject().put("device_id","phone-fixture").put("name","Synthetic Android").put("content_type","vault").put("vault_content_version",2).put("sync_mode",mode).put("revision",revision).put("pair_id",pair)
            controller.startPairing()
            withTimeout(10_000) { while(controller.state.value.invitation.isBlank()) { check(controller.state.value.phase!=SyncPhase.Failed); delay(30) } }
            val parts=controller.state.value.invitation.split(':')
            val phone=NativeLan.call("connect","protocol" to 2,"vault_id" to "monica-passwords-v1","invitation" to "monica-lan:2:127.0.0.1:${parts[3]}:${parts[4]}","outgoing_directory" to out.path,"incoming_directory" to File(root,"pair-in").path,"content_key" to exported.getString("content_key"),"device" to device("bidirectional","pairing-only-v1")).getLong("handle")
            jobs+=phone
            suspend fun complete(handle: Long) {
                var ack=false
                withTimeout(20_000) { while(true) {
                    val phase=NativeLan.call("progress","handle" to handle).getString("phase")
                    if(phase=="received" && !ack) { NativeLan.call("acknowledge","handle" to handle,"success" to true); ack=true }
                    check(phase!="failed" && controller.state.value.phase!=SyncPhase.Failed) { "controller_phase_${controller.state.value}" }
                    if(phase=="completed" && controller.state.value.phase==SyncPhase.Complete)break
                    delay(30)
                } }
            }
            complete(phone); assertEquals(1,repo.state.value!!.phones.size); assertTrue(repo.state.value!!.vault.authenticators.isEmpty())
            NativeLan.call("release","handle" to phone); jobs.remove(phone)
            delay(300)
            val trust=repo.state.value!!.phones.single()
            // Android may still be exporting when the watch first probes discovery.
            controller.synchronize(trust.copy(address="127.0.0.1"))
            delay(2500)
            val sender=NativeLan.call("start","protocol" to 2,"listen_address" to "127.0.0.1","vault_id" to "monica-passwords-v1","expected_device_id" to repo.state.value!!.deviceId,"trusted_key" to trust.key,"outgoing_directory" to out.path,"incoming_directory" to File(root,"trusted-in").path,"content_key" to exported.getString("content_key"),"device" to device("send_only","fixture-revision",trust.pairId)).getLong("handle")
            jobs+=sender; complete(sender)
            assertEquals("Controller fixture",repo.state.value!!.vault.authenticators.single().issuer)
            assertEquals(trust.key,repo.state.value!!.phones.single().key)
        } finally {
            controller.cancel(); delay(300)
            jobs.forEach { NativeLan.call("cancel","handle" to it) }
            for(handle in jobs) { for(attempt in 0..100) { if(runCatching { NativeLan.call("release","handle" to handle) }.isSuccess)break; delay(20) } }
            replica?.let { NativeLan.call("replica_close","handle" to it) }; root.deleteRecursively()
        }
    }
    @Test fun androidReplicaCrossesNoiseTransportAndProjectsOnlyOtpAndSteam() {
        val root=File(context.cacheDir,"wire-test-${java.util.UUID.randomUUID()}").apply { mkdirs() }
        var replica: Long?=null; val handles=mutableListOf<Long>()
        try {
            replica=NativeLan.call("replica_open","path" to File(root,"android.replica").path,"key" to WearState.randomKey(),"device_id" to "android-fixture").getLong("handle")
            NativeLan.call("replica_scan_begin","handle" to replica,"scopes" to JSONArray().put("vault"))
            val entries=JSONArray()
            fun entry(id: String,data: JSONObject) { entries.put(JSONObject().put("local_id",id).put("global_id",id).put("scope","vault").put("guard","v1").put("deleted",false).put("data",data)) }
            val otp=JSONObject().put("secret","GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ").put("issuer","Synthetic").put("accountName","test@example.test").put("otpType","TOTP").put("link","https://example.test").put("associatedApp","org.example.app")
            entry("otp",JSONObject().put("entry_type","totp").put("title","Synthetic").put("folder","Tests").put("payload",JSONObject().put("item_data",otp.toString()).put("notes","Fixture")))
            entry("login",JSONObject().put("entry_type","login").put("title","Login OTP").put("folder","").put("username","alice").put("password","MUST-NOT-PERSIST").put("authenticator_key","JBSWY3DPEHPK3PXP"))
            entry("password",JSONObject().put("entry_type","login").put("title","Password only").put("password","MUST-NOT-PERSIST"))
            entry("steam",JSONObject().put("entry_type","steam-mafile").put("title","Synthetic Steam").put("payload",JSONObject().put("mafile_json","""{"shared_secret":"MTIzNDU2Nzg5MDEyMzQ1Njc4OTA=","steamid":"76561198000000000","account_name":"fixture","device_id":"android:fixture"}""")))
            NativeLan.call("replica_scan_batch","handle" to replica,"entries" to entries); NativeLan.call("replica_scan_end","handle" to replica)
            val outgoing=File(root,"out").apply { mkdirs() }
            val exported=NativeLan.call("replica_export","handle" to replica,"path" to File(outgoing,"changes.mdbxsync").path)
            fun device(id: String,mode: String)=JSONObject().put("device_id",id).put("name",id).put("content_type","vault").put("vault_content_version",2).put("sync_mode",mode)
            val receiver=NativeLan.call("start","protocol" to 2,"listen_address" to "127.0.0.1","vault_id" to "monica-passwords-v1","incoming_directory" to File(root,"watch-in").path,"device" to device("wear-fixture","receive_only"))
            handles+=receiver.getLong("handle")
            val sender=NativeLan.call("connect","protocol" to 2,"vault_id" to "monica-passwords-v1","invitation" to "monica-lan:2:127.0.0.1:${receiver.getInt("port")}:${receiver.getString("code")}","incoming_directory" to File(root,"phone-in").path,"outgoing_directory" to outgoing.path,"content_key" to exported.getString("content_key"),"device" to device("android-fixture","send_only"))
            handles+=sender.getLong("handle")
            val acknowledged=mutableSetOf<Long>(); var snapshot: AndroidVaultProjection.Snapshot?=null
            val deadline=System.currentTimeMillis()+20_000
            while(System.currentTimeMillis()<deadline) {
                val progress=handles.map { handle -> handle to NativeLan.call("progress","handle" to handle) }
                progress.forEach { (handle,value) ->
                    assertNotEquals(value.toString(),"failed",value.getString("phase"))
                    if(value.getString("phase")=="received" && acknowledged.add(handle)) {
                        if(handle==handles.first()) {
                            val contentKey=value.getJSONObject("peer").getJSONObject("pairing").getString("content_key")
                            val projection=NativeLan.call("replica_wear_view","path" to File(root,"watch-in/changes.mdbxsync").path,"content_key" to contentKey)
                            assertFalse(projection.toString().contains("MUST-NOT-PERSIST"))
                            snapshot=AndroidVaultProjection.parse(projection.getJSONArray("items"),"android-fixture")
                        }
                        NativeLan.call("acknowledge","handle" to handle,"success" to true)
                    }
                }
                if(progress.all { it.second.getString("phase")=="completed" })break
                Thread.sleep(30)
            }
            handles.forEach { assertEquals("completed",NativeLan.call("progress","handle" to it).getString("phase")) }
            val result=requireNotNull(snapshot); assertEquals(2,result.otp.size); assertEquals(1,result.steam.size)
            assertEquals("287082",OtpGenerator.code(result.otp.first { it.issuer=="Synthetic" },59))
            assertEquals("https://example.test",result.otp.first { it.issuer=="Synthetic" }.link)
            assertEquals("org.example.app",result.otp.first { it.issuer=="Synthetic" }.associatedApp)
            assertEquals("android-fixture",result.steam.single().syncOrigin)
        } finally {
            handles.forEach { NativeLan.call("cancel","handle" to it) }
            for(handle in handles) { for(attempt in 0..100) { if(runCatching { NativeLan.call("release","handle" to handle) }.isSuccess)break; Thread.sleep(20) } }
            replica?.let { NativeLan.call("replica_close","handle" to it) }; root.deleteRecursively()
        }
    }
    @Test fun projectionSkipsMalformedItemsWithoutAbortingValidRecords() {
        val items = JSONArray()
        val validOtp = JSONObject().put("secret", "JBSWY3DPEHPK3PXP").put("issuer", "ValidOtp").put("otpType", "TOTP")
        items.put(JSONObject().put("id", "good-1").put("deleted", false).put("data",
            JSONObject().put("entry_type", "totp").put("title", "ValidOtp").put("payload", JSONObject().put("item_data", validOtp.toString()))))
        // Corrupted JSON in item_data must be skipped instead of aborting the whole sync.
        items.put(JSONObject().put("id", "bad-1").put("deleted", false).put("data",
            JSONObject().put("entry_type", "totp").put("title", "BrokenOtp").put("payload", JSONObject().put("item_data", "{not-json"))))
        // Unsupported/corrupted Steam maFile must also be skipped cleanly.
        items.put(JSONObject().put("id", "bad-2").put("deleted", false).put("data",
            JSONObject().put("entry_type", "steam-mafile").put("title", "BrokenSteam").put("payload", JSONObject().put("mafile_json", "{}"))))
        items.put(JSONObject().put("id", "good-2").put("deleted", false).put("data",
            JSONObject().put("entry_type", "login-otp").put("title", "ValidLogin").put("username", "bob").put("authenticator_key", "JBSWY3DPEHPK3PXP")))
        val snapshot = AndroidVaultProjection.parse(items, "phone-1")
        assertEquals(2, snapshot.otp.size)
        assertEquals(0, snapshot.steam.size)
        assertEquals(2, snapshot.skipped)
    }
    @Test fun watchListenerAdvertisesSyncRequestAndConnectsViaManualInvitation()=runBlocking {
        val root=File(context.cacheDir,"listener-test-${java.util.UUID.randomUUID()}").apply { mkdirs() }
        val repo=WearRepository(isolated(File(root,"store"))); repo.load()
        // Make watch deviceId lexicographically greater than phone ("phone-a") so watch acts as listener.
        repo.update { it.copy(deviceId = "z-watch-listener") }
        val controller=WearLanSync(context,repo); var replica: Long?=null; val jobs=mutableListOf<Long>()
        try {
            replica=NativeLan.call("replica_open","path" to File(root,"phone.replica").path,"key" to WearState.randomKey(),"device_id" to "phone-a").getLong("handle")
            NativeLan.call("replica_scan_begin","handle" to replica,"scopes" to JSONArray().put("vault"))
            val raw=JSONObject().put("secret","JBSWY3DPEHPK3PXP").put("issuer","ListenerFixture").put("otpType","TOTP")
            val data=JSONObject().put("entry_type","totp").put("title","ListenerFixture").put("folder","").put("payload",JSONObject().put("item_data",raw.toString()))
            val entry=JSONObject().put("local_id","otp").put("global_id","otp-listener").put("scope","vault").put("guard","v1").put("deleted",false).put("data",data)
            NativeLan.call("replica_scan_batch","handle" to replica,"entries" to JSONArray().put(entry)); NativeLan.call("replica_scan_end","handle" to replica)
            val out=File(root,"out").apply { mkdirs() }
            val exported=NativeLan.call("replica_export","handle" to replica,"path" to File(out,"changes.mdbxsync").path)
            fun device(mode: String,revision: String,pair: String="")=JSONObject().put("device_id","phone-a").put("name","PhoneA").put("content_type","vault").put("vault_content_version",2).put("sync_mode",mode).put("revision",revision).put("pair_id",pair)

            // 1. Pair using watch's connectWithInvitation() against a phone-hosted pairing listener.
            val phonePair=NativeLan.call("start","protocol" to 2,"listen_address" to "127.0.0.1","vault_id" to "monica-passwords-v1","outgoing_directory" to out.path,"incoming_directory" to File(root,"pair-in").path,"content_key" to exported.getString("content_key"),"device" to device("bidirectional","pairing-only-v1"))
            val pairHandle=phonePair.getLong("handle"); jobs+=pairHandle
            controller.connectWithInvitation("monica-lan:2:127.0.0.1:${phonePair.getInt("port")}:${phonePair.getString("code")}")
            var ack=false
            withTimeout(20_000) { while(true) {
                val phase=NativeLan.call("progress","handle" to pairHandle).getString("phase")
                if(phase=="received" && !ack) { NativeLan.call("acknowledge","handle" to pairHandle,"success" to true); ack=true }
                check(phase!="failed" && controller.state.value.phase!=SyncPhase.Failed) { "pair_failed_${controller.state.value}" }
                if(phase=="completed" && controller.state.value.phase==SyncPhase.Complete) break
                delay(30)
            } }
            NativeLan.call("release","handle" to pairHandle); jobs.remove(pairHandle)
            val trust=repo.state.value!!.phones.single()
            assertEquals("phone-a", trust.deviceId)

            // 2. Non-local manual IP override must fail fast with local_network_only.
            controller.synchronize(trust, overrideAddress = "8.8.8.8")
            withTimeout(5_000) { while(controller.state.value.phase != SyncPhase.Failed) delay(20) }
            assertEquals("local_network_only", controller.state.value.message)

            // 3. Watch starts as listener (z-watch-listener > phone-a); phone discovers watch's revision with non-zero sync_request and connects.
            controller.synchronize(trust, overrideAddress = "127.0.0.1")
            val discovered=withTimeout(15_000) {
                var match: JSONObject?=null
                while(match==null) {
                    val found=NativeLan.call("discover","targets" to JSONArray().put("127.0.0.1"),"multicast" to false,"broadcast" to false).getJSONArray("devices")
                    match=(0 until found.length()).map(found::getJSONObject).firstOrNull {
                        it.optString("device_id")=="z-watch-listener" && it.optString("session")==trust.pairId && it.optBoolean("trusted")
                    }
                    if(match==null) delay(100)
                }
                match
            }
            val revParts = discovered.optString("revision").split(':')
            assertEquals(4, revParts.size)
            assertEquals("wear-receive-v1", revParts[0])
            assertTrue("sync_request must be positive", (revParts[3].toLongOrNull() ?: 0L) > 0L)

            val sender=NativeLan.call("connect","protocol" to 2,"vault_id" to "monica-passwords-v1","invitation" to "monica-lan:2:127.0.0.1:${discovered.getInt("port")}:${trust.key}","expected_device_id" to "z-watch-listener","outgoing_directory" to out.path,"incoming_directory" to File(root,"send-in").path,"content_key" to exported.getString("content_key"),"device" to device("send_only","rev-2",trust.pairId)).getLong("handle")
            jobs+=sender
            var ack2=false
            withTimeout(20_000) { while(true) {
                val phase=NativeLan.call("progress","handle" to sender).getString("phase")
                if(phase=="received" && !ack2) { NativeLan.call("acknowledge","handle" to sender,"success" to true); ack2=true }
                check(phase!="failed" && controller.state.value.phase!=SyncPhase.Failed) { "sync_failed_${controller.state.value}" }
                if(phase=="completed" && controller.state.value.phase==SyncPhase.Complete) break
                delay(30)
            } }
            assertEquals("ListenerFixture", repo.state.value!!.vault.authenticators.single().issuer)
            assertEquals(1, controller.state.value.syncedOtp)
        } finally {
            controller.cancel(); controller.stopPresence(); delay(300)
            jobs.forEach { NativeLan.call("cancel","handle" to it) }
            for(handle in jobs) { for(attempt in 0..100) { if(runCatching { NativeLan.call("release","handle" to handle) }.isSuccess)break; delay(20) } }
            replica?.let { NativeLan.call("replica_close","handle" to it) }; root.deleteRecursively()
        }
    }
}
