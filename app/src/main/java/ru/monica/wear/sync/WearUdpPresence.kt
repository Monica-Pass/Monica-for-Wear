package ru.monica.wear.sync

import android.content.Context
import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetSocketAddress
import java.net.SocketTimeoutException
import java.util.concurrent.ConcurrentHashMap

/**
 * Foreground-only UDP presence matching Android Monica's monica-presence/1 on UDP 53319.
 * Announces Wear availability so Android shows Wear online and learns live peer IP addresses.
 */
internal class WearUdpPresence(private val context: Context) {
    private val mutableOnline = MutableStateFlow<Set<String>>(emptySet())
    val online = mutableOnline.asStateFlow()
    @Volatile var peerAddresses: Map<String, String> = emptyMap()
        private set

    private var current: Session? = null
    private var attempted: Pair<String, Set<String>>? = null
    @Volatile private var remembered = emptySet<String>()
    @Volatile private var forceAnnounce = false

    fun updateTargets(addresses: Set<String>) {
        val next = addresses.filter { WearLocalNetwork.parseLocal(it) != null }.toSet()
        if (next != remembered) {
            remembered = next
            forceAnnounce = true
        }
    }

    fun pingNow() {
        forceAnnounce = true
    }

    @Synchronized fun start(deviceId: String, peers: Set<String>) {
        if (attempted == (deviceId to peers) && current != null) return
        stop()
        attempted = deviceId to peers
        if (peers.isEmpty()) return
        val socket = try { DatagramSocket(null) } catch (_: Exception) { return }
        val boundPort = try {
            socket.reuseAddress = true
            socket.broadcast = true
            socket.soTimeout = 400
            socket.bind(InetSocketAddress(PORT))
            true
        } catch (_: Exception) {
            // If UDP 53319 is already bound on the same host, fall back to an ephemeral port
            // so we can still announce hello and receive direct replies.
            try {
                socket.bind(InetSocketAddress(0))
                true
            } catch (_: Exception) {
                socket.close()
                false
            }
        }
        if (!boundPort) return
        val session = Session(deviceId, peers, socket)
        current = session
        Thread({ run(session) }, "monica-wear-presence").apply { isDaemon = true; start() }
    }

    @Synchronized fun stop() {
        val session = current
        current = null
        attempted = null
        session?.let {
            announce(it, "bye")
            runCatching { it.socket.close() }
            it.networkSockets.values.forEach { s -> runCatching { s.close() } }
        }
        mutableOnline.value = emptySet()
        peerAddresses = emptyMap()
    }

    private class Session(val id: String, val peers: Set<String>, val socket: DatagramSocket) {
        val seen = mutableMapOf<String, Long>()
        val replied = mutableMapOf<String, Long>()
        val endpoints = mutableMapOf<String, InetSocketAddress>()
        val networkSockets = ConcurrentHashMap<Long, DatagramSocket>()
        @Volatile var destinations = emptyList<InetSocketAddress>()
    }

    @Synchronized private fun send(session: Session, kind: String, target: InetSocketAddress) {
        if (session.socket.isClosed) return
        if (WearLocalNetwork.parseLocal(target.address?.hostAddress.orEmpty()) == null) return
        val bytes = "$PROTOCOL $kind ${session.id}".toByteArray(Charsets.US_ASCII)
        runCatching {
            val network = WearLocalNetwork.networkFor(context, target.address)
            val socket = if (network == null) session.socket else {
                session.networkSockets[network.networkHandle] ?: run {
                    if (session.networkSockets.size >= 8) return@runCatching
                    val created = DatagramSocket(0)
                    try {
                        created.broadcast = true
                        created.soTimeout = 1
                        network.bindSocket(created)
                    } catch (failure: Exception) {
                        created.close()
                        throw failure
                    }
                    session.networkSockets[network.networkHandle] = created
                    created
                }
            }
            socket.send(DatagramPacket(bytes, bytes.size, target))
        }
    }

    private fun announce(session: Session, kind: String) {
        session.destinations.forEach { send(session, kind, it) }
    }

    @Synchronized private fun publish(session: Session, now: Long): Boolean {
        if (current !== session) return false
        session.seen.entries.removeAll { now - it.value >= EXPIRY_MS }
        session.endpoints.keys.retainAll(session.seen.keys)
        mutableOnline.value = session.seen.keys.toSet()
        peerAddresses = session.endpoints.mapValuesNotNull { (_, ep) -> ep.address?.hostAddress }
        return true
    }

    private fun <K, V, R> Map<K, V>.mapValuesNotNull(transform: (Map.Entry<K, V>) -> R?): Map<K, R> {
        val out = LinkedHashMap<K, R>(size)
        for (entry in this) {
            val value = transform(entry)
            if (value != null) out[entry.key] = value
        }
        return out
    }

    private fun run(session: Session) {
        var nextAnnouncement = 0L
        val buffer = ByteArray(160)
        try {
            while (!session.socket.isClosed) {
                val now = SystemClock.elapsedRealtime()
                if (!publish(session, now)) break
                if (now >= nextAnnouncement || forceAnnounce) {
                    forceAnnounce = false
                    val discoveredTargets = runCatching {
                        WearLocalNetwork.targets(context, remembered).map { InetSocketAddress(it, PORT) }
                    }.getOrDefault(emptyList())
                    session.destinations = (session.endpoints.values + discoveredTargets).distinct().take(32)
                    val handles = session.destinations.mapNotNull { WearLocalNetwork.networkFor(context, it.address)?.networkHandle }.toSet()
                    session.networkSockets.entries.toList().forEach { (handle, sock) ->
                        if (handle !in handles) {
                            session.networkSockets.remove(handle)
                            runCatching { sock.close() }
                        }
                    }
                    announce(session, "hello")
                    nextAnnouncement = now + INTERVAL_MS
                }
                for (socket in listOf(session.socket) + session.networkSockets.values) {
                    val packet = DatagramPacket(buffer, buffer.size)
                    try {
                        socket.receive(packet)
                    } catch (_: SocketTimeoutException) {
                        continue
                    }
                    if (packet.length >= buffer.size || WearLocalNetwork.parseLocal(packet.address.hostAddress.orEmpty()) == null) continue
                    val parts = String(packet.data, packet.offset, packet.length, Charsets.US_ASCII).split(' ')
                    if (parts.size != 3 || parts[0] != PROTOCOL || parts[1] !in setOf("hello", "reply", "bye")) continue
                    val id = parts[2]
                    if (id == session.id || id !in session.peers) continue
                    val receivedAt = SystemClock.elapsedRealtime()
                    if (parts[1] == "bye") {
                        session.seen.remove(id)
                    } else {
                        session.seen[id] = receivedAt
                        session.endpoints[id] = InetSocketAddress(packet.address, packet.port)
                    }
                    if (!publish(session, receivedAt)) break
                    if (parts[1] == "hello" && receivedAt - (session.replied[id] ?: -1_000L) >= 1_000) {
                        session.replied[id] = receivedAt
                        send(session, "reply", InetSocketAddress(packet.address, packet.port))
                    }
                }
            }
        } catch (_: Exception) {
            // Direct sync remains available if presence socket closes.
        } finally {
            runCatching { session.socket.close() }
            session.networkSockets.values.forEach { runCatching { it.close() } }
            synchronized(this) {
                if (current === session) {
                    current = null
                    mutableOnline.value = emptySet()
                    peerAddresses = emptyMap()
                }
            }
        }
    }

    companion object {
        const val PORT = 53319
        private const val PROTOCOL = "monica-presence/1"
        private const val INTERVAL_MS = 10_000L
        private const val EXPIRY_MS = 45_000L
    }
}
