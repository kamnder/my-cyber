package com.kamnder.mycyber.ps4

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class Ps4RemoteCommandEnvelopeTest {
    private fun command(
        type: Ps4RemoteCommandType = Ps4RemoteCommandType.WAKE,
        key: Ps4RemoteKey? = null,
        issued: Long = 1_000L,
        expires: Long = 61_000L
    ) = Ps4RemoteCommandEnvelope(
        commandId = "cmd-1", shopId = "shop-1", deviceId = "ps4-1",
        agentUid = "agent-1", requestedBy = "owner-1", type = type,
        key = key, issuedAtMillis = issued, expiresAtMillis = expires
    )

    @Test fun acceptsShortLivedPowerCommand() {
        assertNull(command().validate(nowMillis = 2_000L))
    }

    @Test fun rejectsExpiredOrOverlongCommand() {
        assertEquals("Command has expired.", command().validate(nowMillis = 61_000L))
        assertEquals(
            "Command lifetime exceeds the allowed limit.",
            command(expires = 200_000L).validate(nowMillis = 2_000L)
        )
    }

    @Test fun keyCommandsRequireAKeyAndPowerCommandsRejectOne() {
        assertEquals(
            "Controller key does not match command type.",
            command(type = Ps4RemoteCommandType.KEY_DOWN).validate(nowMillis = 2_000L)
        )
        assertEquals(
            "Controller key does not match command type.",
            command(key = Ps4RemoteKey.ENTER).validate(nowMillis = 2_000L)
        )
        assertNull(
            command(type = Ps4RemoteCommandType.KEY_UP, key = Ps4RemoteKey.ENTER)
                .validate(nowMillis = 2_000L)
        )
        assertNull(
            command(type = Ps4RemoteCommandType.KEY_TAP, key = Ps4RemoteKey.ENTER)
                .validate(nowMillis = 2_000L)
        )
    }
}
