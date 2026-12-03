package ru.monica.wear.sync

import org.junit.Assert.*
import org.junit.Test

class WearLocalNetworkTest {
    @Test fun parseLocalAcceptsPrivateLinkLocalAndLoopback() {
        assertEquals("192.168.1.42", WearLocalNetwork.parseLocal("192.168.1.42")?.hostAddress)
        assertEquals("10.0.0.5", WearLocalNetwork.parseLocal(" 10.0.0.5 ")?.hostAddress)
        assertEquals("172.16.8.1", WearLocalNetwork.parseLocal("172.16.8.1")?.hostAddress)
        assertEquals("169.254.10.20", WearLocalNetwork.parseLocal("169.254.10.20")?.hostAddress)
        assertEquals("127.0.0.1", WearLocalNetwork.parseLocal("127.0.0.1")?.hostAddress)
    }

    @Test fun parseLocalRejectsPublicAndMalformedAddresses() {
        assertNull(WearLocalNetwork.parseLocal("8.8.8.8"))
        assertNull(WearLocalNetwork.parseLocal("1.1.1.1"))
        assertNull(WearLocalNetwork.parseLocal("192.168.1.256"))
        assertNull(WearLocalNetwork.parseLocal("192.168.1.1:53318"))
        assertNull(WearLocalNetwork.parseLocal("localhost"))
        assertNull(WearLocalNetwork.parseLocal(""))
        assertNull(WearLocalNetwork.parseLocal("::1"))
    }
}
