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
import java.util.concurrent.atomic.AtomicLong

/** Explicit foreground sessions using the same Noise PSK and replica envelope as Android. */
class WearLanSync(context: Context, private val repository: WearRepository) {
    private val app = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var operation: Job? = null
    private var answer: CompletableDeferred<Boolean>? = null
    private val presence = WearUdpPresence(app)
    private val requestCounter = AtomicLong(0L)
    private val mutable = MutableStateFlow(SyncState())

    val state = mutable.asStateFlow()
    val onlinePeers: StateFlow<Set<String>> = presence.online

    fun review(acceptDeletions: Boolean) { answer?.complete(acceptDeletions) }
    fun cancel() { operation?.cancel(); answer?.cancel(); answer = null }
    fun startPairing() = start(phone = null, overrideAddress = null, manualInvitation = null)
    fun synchronize(phone: TrustedPhone, overrideAddress: String? = null) =
        start(phone = phone, overrideAddress = overrideAddress?.trim()?.ifBlank { null }, manualInvitation = null)
    fun connectWithInvitation(invitation: String) =
        start(phone = null, overrideAddress = null, manualInvitation = invitation.trim())

    fun startPresence(deviceId: String, phones: List<TrustedPhone>) {
        presence.updateTargets(phones.mapNotNull { it.address.takeIf(String::isNotBlank) }.toSet())
        presence.start(deviceId, phones.map { it.deviceId }.toSet())
    }

    fun stopPresence() {
        presence.stop()
    }

    private fun nextSyncRequest(): Long {
        val nowSeconds = System.currentTimeMillis() / 1000L
        return requestCounter.updateAndGet { prev -> maxOf(prev + 1L, nowSeconds) }
    }

    private fun start(phone: TrustedPhone?, overrideAddress: String?, manualInvitation: String?) {
        if (operation?.isActive == true) return
        val initialPhase = when {
            manualInvitation != null -> SyncPhase.Connecting
            phone == null -> SyncPhase.Pairing
            else -> SyncPhase.Connecting
        }
        mutable.value = SyncState(phase = initialPhase)
        operation = scope.launch {
            val session = repository.sessionId
            val root = File(app.cacheDir, "lan-${UUID.randomUUID()}").apply { mkdirs() }
            val incoming = File(root, "in")
            val wifi = app.getSystemService(WifiManager::class.java)
            val multicast = wifi?.createMulticastLock("monica-wear-sync")?.apply { setReferenceCounted(false) }
            var handle: Long? = null
            var replica: Long? = null
            var syncedOtp = 0
            var syncedSteam = 0
            var skippedCount = 0
            try {
                multicast?.acquire()
                val local = requireNotNull(repository.state.value)
                val validatedOverride = overrideAddress?.let {
                    WearLocalNetwork.parseLocal(it)?.hostAddress ?: throw SyncException("local_network_only")
                }
                val effectivePhone = if (phone != null && validatedOverride != null) {
                    phone.copy(address = validatedOverride)
                } else {
                    phone
                }
                if (effectivePhone != null) {
                    val targets = buildSet {
                        local.phones.mapNotNull { it.address.takeIf(String::isNotBlank) }.forEach(::add)
                        if (effectivePhone.address.isNotBlank()) add(effectivePhone.address)
                    }
                    presence.updateTargets(targets)
                    presence.start(local.deviceId, (local.phones.map { it.deviceId } + effectivePhone.deviceId).toSet())
                    presence.pingNow()
                }

                val isPairingOrManualInvite = effectivePhone == null
                val syncRequest = if (isPairingOrManualInvite) 0L else nextSyncRequest()
                val revisionBase = if (isPairingOrManualInvite) "pairing-only-v1" else "wear-receive-v1"
                val advertisementRevision = "$revisionBase:0:${local.deviceId}:$syncRequest"

                val device = JSONObject()
                    .put("device_id", local.deviceId)
                    .put("name", "Monica Wear")
                    .put("revision", revisionBase)
                    .put("content_type", "vault")
                    .put("vault_content_version", 2)
                    .put("pair_id", effectivePhone?.pairId.orEmpty())
                    .put("interval_seconds", 300)
                    .put("settings_version", 0)
                    .put("settings_writer", local.deviceId)
                    .put("sync_request", syncRequest)
                    .put("sync_mode", if (isPairingOrManualInvite) "bidirectional" else "receive_only")

                val request = WearLocalNetwork.withNetworks(
                    app,
                    JSONObject()
                        .put("operation", if (manualInvitation != null) "connect" else "start")
                        .put("protocol", 2)
                        .put("device", device)
                        .put("revision", advertisementRevision)
                        .put("name", "Monica Wear")
                        .put("vault_id", "monica-passwords-v1")
                        .put("incoming_directory", incoming.absolutePath),
                )

                if (isPairingOrManualInvite) {
                    val out = File(root, "out").apply { mkdirs() }
                    replica = NativeLan.call(
                        "replica_open",
                        "path" to File(root, "empty.replica").absolutePath,
                        "device_id" to local.deviceId,
                        "key" to local.replicaKey,
                    ).getLong("handle")
                    val exported = NativeLan.call(
                        "replica_export",
                        "handle" to replica,
                        "path" to File(out, "changes.mdbxsync").absolutePath,
                    )
                    request.put("outgoing_directory", out.absolutePath)
                        .put("content_key", exported.getString("content_key"))
                    if (manualInvitation != null) {
                        if (manualInvitation.isBlank()) throw SyncException("invalid_invitation")
                        request.put("invitation", manualInvitation)
                        mutable.value = mutable.value.copy(phase = SyncPhase.Connecting, detail = "")
                    }
                } else {
                    val targetPhone = effectivePhone!!
                    request.put("expected_device_id", targetPhone.deviceId)
                        .put("trusted_key", targetPhone.key)
                    // Match Android deterministic roles: greater device id listens.
                    // Keep discovering with Wi-Fi network handles, gateways, and broadcasts.
                    if (local.deviceId < targetPhone.deviceId) {
                        mutable.value = mutable.value.copy(
                            phase = SyncPhase.Discovering,
                            detail = targetPhone.name,
                        )
                        val match = withTimeout(180_000) {
                            var found: JSONObject? = null
                            var attempt = 0
                            while (found == null) {
                                ensureActive()
                                attempt++
                                val remembered = buildSet {
                                    validatedOverride?.let(::add)
                                    presence.peerAddresses[targetPhone.deviceId]?.let(::add)
                                    if (targetPhone.address.isNotBlank()) add(targetPhone.address)
                                }
                                val probeTargets = WearLocalNetwork.targets(app, remembered, includeLoopback = true)
                                val discoverReq = WearLocalNetwork.withNetworks(
                                    app,
                                    JSONObject()
                                        .put("operation", "discover")
                                        .put("targets", WearLocalNetwork.jsonArray(probeTargets))
                                        .put("multicast", true)
                                        .put("broadcast", true),
                                )
                                val devices = NativeLan.request(discoverReq).getJSONArray("devices")
                                found = (0 until devices.length()).map(devices::getJSONObject).firstOrNull {
                                    it.optString("device_id") == targetPhone.deviceId &&
                                        it.optString("session") == targetPhone.pairId &&
                                        it.optBoolean("trusted")
                                }
                                if (found == null) {
                                    mutable.value = mutable.value.copy(
                                        phase = SyncPhase.Discovering,
                                        detail = "${targetPhone.name} (#$attempt)",
                                    )
                                    delay(350)
                                }
                            }
                            found
                        }
                        val advertised = match.optJSONArray("addresses")
                        val addresses = (
                            listOfNotNull(validatedOverride) +
                                listOf(match.getString("address")) +
                                (0 until (advertised?.length() ?: 0)).map { advertised!!.getString(it) }
                            ).distinct().take(8)
                        request.put("operation", "connect")
                            .put("invitation", "monica-lan:2:${addresses.joinToString(",")}:${match.getInt("port")}:${targetPhone.key}")
                        mutable.value = mutable.value.copy(
                            phase = SyncPhase.Connecting,
                            detail = "${addresses.first()}:${match.getInt("port")}",
                        )
                    }
                }

                val started = NativeLan.request(request)
                handle = started.getLong("handle")
                val invitation = started.optJSONArray("invitations")?.optString(0).orEmpty()
                if (effectivePhone == null && manualInvitation == null && invitation.isBlank()) {
                    throw SyncException("no_wifi_address")
                }
                val localEndpoint = if (request.optString("operation") == "start") {
                    val host = started.optJSONArray("addresses")?.optString(0).orEmpty()
                        .ifBlank { WearLocalNetwork.localIpv4Addresses(app).firstOrNull().orEmpty() }
                    val port = started.optInt("port", 0)
                    if (host.isNotBlank() && port > 0) "$host:$port" else ""
                } else {
                    mutable.value.detail
                }
                mutable.value = mutable.value.copy(
                    invitation = if (effectivePhone == null && manualInvitation == null) invitation else "",
                    message = "",
                    detail = localEndpoint,
                )

                var applied = false
                withTimeout(180_000) {
                    while (true) {
                        ensureActive()
                        val progress = NativeLan.call("progress", "handle" to handle)
                        when (progress.getString("phase")) {
                            "received" -> if (!applied) {
                                applied = true
                                try {
                                    val peer = progress.getJSONObject("peer")
                                    require(peer.optString("content_type") == "vault" && peer.optInt("vault_content_version") == 2)
                                    require(peer.getString("device_id") != local.deviceId)
                                    if (effectivePhone != null) require(peer.getString("device_id") == effectivePhone.deviceId)
                                    val secrets = peer.getJSONObject("pairing")
                                    val remoteIp = progress.optString("remote_address").substringBefore(':')
                                        .takeIf { WearLocalNetwork.parseLocal(it) != null }
                                        ?: effectivePhone?.address.orEmpty()
                                    val trust = TrustedPhone(
                                        deviceId = peer.getString("device_id"),
                                        name = peer.getString("name"),
                                        pairId = secrets.optString("pair_id").ifBlank { effectivePhone?.pairId.orEmpty() },
                                        key = secrets.optString("trusted_key").ifBlank { effectivePhone?.key.orEmpty() },
                                        address = remoteIp,
                                    )
                                    require(trust.pairId.isNotBlank() && trust.key.isNotBlank())
                                    if (peer.optString("revision") != "pairing-only-v1") {
                                        mutable.value = mutable.value.copy(phase = SyncPhase.Applying, invitation = "")
                                        val items = NativeLan.call(
                                            "replica_wear_view",
                                            "path" to File(incoming, "changes.mdbxsync").absolutePath,
                                            "content_key" to secrets.getString("content_key"),
                                        ).getJSONArray("items")
                                        val snapshot = AndroidVaultProjection.parse(items, trust.deviceId)
                                        syncedOtp = snapshot.otp.size
                                        syncedSteam = snapshot.steam.size
                                        skippedCount = snapshot.skipped
                                        val previous = requireNotNull(repository.state.value)
                                        val removed = VaultMerge.deletionCount(previous, trust.deviceId, snapshot.otp, snapshot.steam)
                                        var delete = true
                                        if (removed > 0) {
                                            answer = CompletableDeferred()
                                            mutable.value = mutable.value.copy(phase = SyncPhase.Reviewing, deletions = removed)
                                            delete = answer!!.await()
                                            answer = null
                                        }
                                        repository.update(session) { current ->
                                            VaultMerge.apply(current, trust.deviceId, snapshot.otp, snapshot.steam, delete, System.currentTimeMillis())
                                        }
                                    }
                                    repository.update(session) {
                                        it.copy(phones = it.phones.filterNot { p -> p.deviceId == trust.deviceId } + trust)
                                    }
                                    NativeLan.call("acknowledge", "handle" to handle, "success" to true)
                                } catch (applyError: Exception) {
                                    if (applyError !is CancellationException) {
                                        runCatching { NativeLan.call("acknowledge", "handle" to handle, "success" to false) }
                                    }
                                    throw applyError
                                }
                            }
                            "completed" -> {
                                mutable.value = SyncState(
                                    phase = SyncPhase.Complete,
                                    message = if (effectivePhone == null && syncedOtp == 0 && syncedSteam == 0) "paired" else "synced",
                                    syncedOtp = syncedOtp,
                                    syncedSteam = syncedSteam,
                                    skipped = skippedCount,
                                )
                                break
                            }
                            "failed", "cancelled" -> throw SyncException(progress.optString("error", "sync_failed"))
                            "sending", "receiving", "transferring" -> mutable.value = mutable.value.copy(
                                phase = SyncPhase.Receiving,
                                invitation = "",
                                transferred = progress.optLong("transferred"),
                                total = progress.optLong("total"),
                            )
                        }
                        delay(150)
                    }
                }
            } catch (_: TimeoutCancellationException) {
                mutable.value = SyncState(SyncPhase.Failed, message = "sync_timeout")
            } catch (cancel: CancellationException) {
                mutable.value = SyncState()
                throw cancel
            } catch (failure: Exception) {
                mutable.value = SyncState(SyncPhase.Failed, message = (failure as? SyncException)?.code ?: "sync_failed")
            } finally {
                withContext(NonCancellable) {
                    var released = handle == null
                    handle?.let { h ->
                        runCatching { NativeLan.call("cancel", "handle" to h) }
                        for (attempt in 0 until 100) {
                            if (runCatching { NativeLan.call("release", "handle" to h) }.isSuccess) {
                                released = true
                                break
                            }
                            delay(100)
                        }
                    }
                    replica?.let { runCatching { NativeLan.call("replica_close", "handle" to it) } }
                    if (multicast?.isHeld == true) multicast.release()
                    if (released) root.deleteRecursively()
                }
            }
        }
    }
}
