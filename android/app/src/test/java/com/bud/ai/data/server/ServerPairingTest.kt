package com.bud.ai.data.server

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerPairingTest {
    private val fp = "d69ec815a3301c1f03d173caa979c92ab2921ed942957a994e55ddb4f2e32381"

    @Test
    fun `valid code is parsed`() {
        val r = ServerPairing.parse("  bud1:https://192.168.1.20:8443#t=abcdefghijklmnopqrstuvwx&fp=${fp.uppercase()} ")
        assertEquals(ServerPairing.Parsed.Ok(ServerConfig("192.168.1.20", 8443, "abcdefghijklmnopqrstuvwx", fp)), r)
    }

    @Test
    fun `unencrypted, malformed and weak codes are refused`() {
        assertTrue(ServerPairing.parse("bud1:http://10.0.0.2:8443#t=abcdefghijklmnopqrstuvwx") is ServerPairing.Parsed.Bad)
        assertTrue(ServerPairing.parse("https://10.0.0.2:8443") is ServerPairing.Parsed.Bad)
        assertTrue(ServerPairing.parse("bud1:https://10.0.0.2:8443#t=short&fp=$fp") is ServerPairing.Parsed.Bad)
        assertTrue(ServerPairing.parse("bud1:https://10.0.0.2:8443#t=abcdefghijklmnopqrstuvwx&fp=1234") is ServerPairing.Parsed.Bad)
        assertTrue(ServerPairing.parse("bud1:https://10.0.0.2:99999#t=abcdefghijklmnopqrstuvwx&fp=$fp") is ServerPairing.Parsed.Bad)
    }
}
