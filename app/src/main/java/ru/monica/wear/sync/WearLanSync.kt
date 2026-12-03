package ru.monica.wear.sync

import android.content.Context
import android.net.wifi.WifiManager
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.json.JSONObject
import ru.monica.wear.model.*
import ru.monica.wear.storage.WearRepository
import java.io.File
import java.util.UUID

/** Explicit foreground sessions using the same Noise PSK and replica envelope as Android. */
class WearLanSync(context: Context, private val repository: WearRepository) {
    private val app=context.applicationContext
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.IO)
    private var operation: Job?=null
    private var answer: CompletableDeferred<Boolean>?=null
    private val mutable=MutableStateFlow(SyncState())
    val state=mutable.asStateFlow()
    fun review(acceptDeletions: Boolean) { answer?.complete(acceptDeletions) }
    fun cancel() { operation?.cancel(); answer?.cancel(); answer=null }
    fun startPairing()=start(null)
    fun synchronize(phone: TrustedPhone)=start(phone)
    private fun start(phone: TrustedPhone?) {
        if(operation?.isActive==true) return
        mutable.value=SyncState(if(phone==null) SyncPhase.Pairing else SyncPhase.Connecting)
        operation=scope.launch {
            val session=repository.sessionId
            val root=File(app.cacheDir,"lan-${UUID.randomUUID()}").apply { mkdirs() }
            val incoming=File(root,"in")
            val wifi=app.getSystemService(WifiManager::class.java)
            val multicast=wifi?.createMulticastLock("monica-wear-sync")?.apply { setReferenceCounted(false) }
            var handle: Long?=null
            var replica: Long?=null
            try {
                multicast?.acquire()
                val local=requireNotNull(repository.state.value)
                val device=JSONObject().put("device_id",local.deviceId).put("name","Monica Wear")
                    .put("revision",if(phone==null) "pairing-only-v1" else "wear-receive-v1")
                    .put("content_type","vault").put("vault_content_version",2)
                    .put("pair_id",phone?.pairId.orEmpty()).put("interval_seconds",300)
                    .put("settings_version",0).put("settings_writer",local.deviceId)
                    .put("sync_mode",if(phone==null)"bidirectional" else "receive_only")
                val request=JSONObject().put("operation","start").put("protocol",2).put("device",device)
                    .put("name","Monica Wear").put("vault_id","monica-passwords-v1")
                    .put("incoming_directory",incoming.absolutePath)
                if(phone==null) {
                    val out=File(root,"out").apply { mkdirs() }
                    replica=NativeLan.call("replica_open","path" to File(root,"empty.replica").absolutePath,"device_id" to local.deviceId,"key" to local.replicaKey).getLong("handle")
                    val exported=NativeLan.call("replica_export","handle" to replica,"path" to File(out,"changes.mdbxsync").absolutePath)
                    request.put("outgoing_directory",out.absolutePath).put("content_key",exported.getString("content_key"))
                } else {
                    request.put("expected_device_id",phone.deviceId).put("trusted_key",phone.key)
                    // Match Android's deterministic roles: the greater device id listens.
                    // A phone can still be exporting on the first probe; keep discovering
                    // instead of starting a second listener and leaving both peers waiting.
                    if(local.deviceId < phone.deviceId) {
                        val match=withTimeout(180_000) {
                            val targets=org.json.JSONArray().apply { if(phone.address.isNotBlank())put(phone.address) }
                            var found: JSONObject?=null
                            while(found==null) {
                                ensureActive()
                                val devices=NativeLan.call("discover","targets" to targets).getJSONArray("devices")
                                found=(0 until devices.length()).map(devices::getJSONObject).firstOrNull {
                                    it.optString("device_id")==phone.deviceId && it.optString("session")==phone.pairId && it.optBoolean("trusted")
                                }
                                if(found==null) delay(350)
                            }
                            found
                        }
                        val advertised=match.optJSONArray("addresses")
                        val addresses=(listOf(match.getString("address"))+(0 until (advertised?.length() ?: 0)).map { advertised!!.getString(it) }).distinct().take(8)
                        request.put("operation","connect").put("invitation","monica-lan:2:${addresses.joinToString(",")}:${match.getInt("port")}:${phone.key}")
                    }
                }
                val started=NativeLan.request(request)
                handle=started.getLong("handle")
                mutable.value=mutable.value.copy(invitation=started.optJSONArray("invitations")?.optString(0).orEmpty(),message="")
                var applied=false
                withTimeout(180_000) {
                    while(true) {
                        ensureActive()
                        val progress=NativeLan.call("progress","handle" to handle)
                        when(progress.getString("phase")) {
                            "received" -> if(!applied) {
                                applied=true
                                val peer=progress.getJSONObject("peer")
                                require(peer.optString("content_type")=="vault" && peer.optInt("vault_content_version")==2)
                                require(peer.getString("device_id")!=local.deviceId)
                                if(phone!=null) require(peer.getString("device_id")==phone.deviceId)
                                val secrets=peer.getJSONObject("pairing")
                                val trust=TrustedPhone(peer.getString("device_id"),peer.getString("name"),secrets.optString("pair_id").ifBlank { phone?.pairId.orEmpty() },secrets.optString("trusted_key").ifBlank { phone?.key.orEmpty() },progress.optString("remote_address").substringBefore(':').ifBlank { phone?.address.orEmpty() })
                                require(trust.pairId.isNotBlank() && trust.key.isNotBlank())
                                if(peer.optString("revision")!="pairing-only-v1") {
                                    mutable.value=mutable.value.copy(phase=SyncPhase.Applying,invitation="")
                                    val items=NativeLan.call("replica_wear_view","path" to File(incoming,"changes.mdbxsync").absolutePath,"content_key" to secrets.getString("content_key")).getJSONArray("items")
                                    val snapshot=AndroidVaultProjection.parse(items,trust.deviceId)
                                    val previous=requireNotNull(repository.state.value)
                                    val removed=VaultMerge.deletionCount(previous,trust.deviceId,snapshot.otp,snapshot.steam)
                                    var delete=true
                                    if(removed>0) {
                                        answer=CompletableDeferred()
                                        mutable.value=mutable.value.copy(phase=SyncPhase.Reviewing,deletions=removed)
                                        delete=answer!!.await(); answer=null
                                    }
                                    repository.update(session) { current ->
                                        VaultMerge.apply(current,trust.deviceId,snapshot.otp,snapshot.steam,delete,System.currentTimeMillis())
                                    }
                                }
                                repository.update(session) { it.copy(phones=it.phones.filterNot { p -> p.deviceId==trust.deviceId }+trust) }
                                NativeLan.call("acknowledge","handle" to handle,"success" to true)
                            }
                            "completed" -> { mutable.value=SyncState(SyncPhase.Complete,message=if(phone==null)"paired" else "synced"); break }
                            "failed","cancelled" -> throw SyncException(progress.optString("error","sync_failed"))
                            "sending","receiving","transferring" -> mutable.value=mutable.value.copy(phase=SyncPhase.Receiving,invitation="",transferred=progress.optLong("transferred"),total=progress.optLong("total"))
                        }
                        delay(150)
                    }
                }
            } catch(timeout: TimeoutCancellationException) { mutable.value=SyncState(SyncPhase.Failed,message="sync_timeout") }
            catch(cancel: CancellationException) { mutable.value=SyncState(); throw cancel }
            catch(failure: Exception) { mutable.value=SyncState(SyncPhase.Failed,message=(failure as? SyncException)?.code ?: "sync_failed") }
            finally {
                withContext(NonCancellable) {
                    var released=handle==null
                    handle?.let { h -> runCatching { NativeLan.call("cancel","handle" to h) }; for(attempt in 0 until 100) { if(runCatching { NativeLan.call("release","handle" to h) }.isSuccess) { released=true; break }; delay(100) } }
                    replica?.let { runCatching { NativeLan.call("replica_close","handle" to it) } }
                    if(multicast?.isHeld==true) multicast.release()
                    if(released) root.deleteRecursively()
                }
            }
        }
    }
}
