package com.kamnder.mycyber.ps4

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChiakiPs4BridgeTest {
    @Test
    fun parsesDiscoveredConsoleUsingStableHostId() {
        val result = parsePs4DiscoveryPayload(
            """{"ok":true,"consoles":[{"host":"192.168.1.50","name":"Living Room","state":"STANDBY","hostId":"console-1","target":1000}]}"""
        )
        assertEquals(Ps4OperationState.SUCCEEDED, result.state)
        val console = result.value!!.single()
        assertEquals("console-1", console.id)
        assertEquals("192.168.1.50", console.host)
        assertEquals("Living Room", console.name)
        assertTrue(console.isStandby)
        assertEquals(1000, console.target)
        assertNull(result.message)
    }

    @Test
    fun skipsConsolesWithoutStableIdentityInsteadOfUsingTheirIpAddress() {
        val result = parsePs4DiscoveryPayload(
            """{"ok":true,"consoles":[{"host":"192.168.1.50","name":"No stable id","hostId":""}]}"""
        )
        assertEquals(Ps4OperationState.SUCCEEDED, result.state)
        assertTrue(result.value!!.isEmpty())
    }

    @Test
    fun parsesChiakiNativeLowercaseStandbyState() {
        val result = parsePs4DiscoveryPayload(
            """{"ok":true,"consoles":[{"host":"192.168.1.51","name":"PS4","state":"standby","hostId":"console-1"}]}"""
        )
        assertEquals(Ps4OperationState.SUCCEEDED, result.state)
        assertTrue(result.value!!.single().isStandby)
    }

    @Test
    fun skipsMalformedEntriesAndEntriesWithoutHostOrIdentity() {
        val result = parsePs4DiscoveryPayload(
            """{"ok":true,"consoles":[null,{"host":"","name":"No host","hostId":"id"},{"host":"10.0.0.8","name":"","state":"READY"}]}"""
        )
        assertEquals(Ps4OperationState.SUCCEEDED, result.state)
        assertEquals(0, result.value!!.size)
    }

    @Test
    fun reportsNativeDiscoveryFailureWithoutPretendingItFoundNoConsoles() {
        val result = parsePs4DiscoveryPayload(
            """{"ok":false,"error":"discovery_socket_failed","consoles":[]}"""
        )
        assertEquals(Ps4OperationState.FAILED, result.state)
        assertNull(result.value)
        assertEquals("discovery_socket_failed", result.message)
    }

    @Test
    fun malformedJsonIsNotConvertedIntoSuccessfulEmptyDiscovery() {
        val error = runCatching { parsePs4DiscoveryPayload("not-json") }.exceptionOrNull()
        assertTrue(error is org.json.JSONException)
    }
}
