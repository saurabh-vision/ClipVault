package com.clipvault.app.features.privacy

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.IOException
import java.net.ConnectException
import java.net.SocketException
import java.net.SocketTimeoutException

class NetworkSelfTestTest {

    @Test
    fun nullException_classifiesAsCanOpenSockets() {
        val result = NetworkSelfTest.classifyNetworkException(null)
        assertEquals(NetworkSelfTestResult.CAN_OPEN_SOCKETS, result)
    }

    @Test
    fun securityException_classifiesAsBlockedByOs() {
        val ex = SecurityException("Permission denied (missing INTERNET permission)")
        val result = NetworkSelfTest.classifyNetworkException(ex)
        assertEquals(NetworkSelfTestResult.BLOCKED_BY_OS, result)
    }

    @Test
    fun socketExceptionWithEacces_classifiesAsBlockedByOs() {
        val ex = SocketException("connect failed: EACCES (Permission denied)")
        val result = NetworkSelfTest.classifyNetworkException(ex)
        assertEquals(NetworkSelfTestResult.BLOCKED_BY_OS, result)
    }

    @Test
    fun nestedPermissionDenied_classifiesAsBlockedByOs() {
        val root = IOException("Failed to connect", SecurityException("eperm"))
        val result = NetworkSelfTest.classifyNetworkException(root)
        assertEquals(NetworkSelfTestResult.BLOCKED_BY_OS, result)
    }

    @Test
    fun connectExceptionRefused_classifiesAsCanOpenSockets() {
        val ex = ConnectException("failed to connect to /127.0.0.1 (port 9): connect failed: ECONNREFUSED")
        val result = NetworkSelfTest.classifyNetworkException(ex)
        assertEquals(NetworkSelfTestResult.CAN_OPEN_SOCKETS, result)
    }

    @Test
    fun timeoutException_classifiesAsInconclusive() {
        val ex = SocketTimeoutException("connect timed out")
        val result = NetworkSelfTest.classifyNetworkException(ex)
        assertEquals(NetworkSelfTestResult.INCONCLUSIVE, result)
    }

    @Test
    fun unknownGenericException_classifiesAsInconclusive() {
        val ex = IllegalStateException("Unexpected system state")
        val result = NetworkSelfTest.classifyNetworkException(ex)
        assertEquals(NetworkSelfTestResult.INCONCLUSIVE, result)
    }
}

