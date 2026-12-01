package com.clipvault.app.features.privacy

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.ConnectException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketException
import java.net.SocketTimeoutException
import java.util.Locale

/**
 * Result classification of the network capability self-test.
 */
enum class NetworkSelfTestResult {
    /**
     * Android refused socket creation or connection at the kernel/OS layer (e.g. EACCES, permission denied).
     * This confirms that Android enforces socket blocking when android.permission.INTERNET is omitted.
     */
    BLOCKED_BY_OS,

    /**
     * A socket was successfully opened or reached the connect phase without OS permission rejection.
     * Note: If android.permission.INTERNET is omitted, this should not occur on standard Android builds.
     */
    CAN_OPEN_SOCKETS,

    /**
     * The test was inconclusive (e.g. timed out, network unreachable, or OEM-specific behavior).
     * Acceptable on some devices due to loopback routing differences.
     */
    INCONCLUSIVE,
}

/**
 * Executes a single, non-looping, explicit TCP connection probe to loopback discard port (127.0.0.1:9)
 * with a 1-second timeout to verify OS-level socket enforcement.
 */
object NetworkSelfTest {

    private const val LOOPBACK_IP_BYTE = 127.toByte()
    private const val DISCARD_PORT = 9
    private const val TIMEOUT_MILLIS = 1000

    /**
     * Pure classification function mapping an exception or lack thereof to a [NetworkSelfTestResult].
     * JVM-testable with simulated exceptions.
     */
    @Suppress("CyclomaticComplexMethod", "ComplexCondition")
    fun classifyNetworkException(exception: Throwable?): NetworkSelfTestResult {
        if (exception == null) {
            return NetworkSelfTestResult.CAN_OPEN_SOCKETS
        }

        val message = (exception.message ?: "").lowercase(Locale.ROOT)

        // OS kernel / permission denied errors
        if (exception is SecurityException ||
            message.contains("permission denied") ||
            message.contains("eacces") ||
            message.contains("eperm")
        ) {
            return NetworkSelfTestResult.BLOCKED_BY_OS
        }

        // Connection refused (socket was created and reached TCP handshake, but port 9 was closed)
        if (exception is ConnectException &&
            (message.contains("connection refused") || message.contains("econnrefused"))
        ) {
            return NetworkSelfTestResult.CAN_OPEN_SOCKETS
        }

        // Timeouts and unreachables are inconclusive for socket capability
        if (exception is SocketTimeoutException) {
            return NetworkSelfTestResult.INCONCLUSIVE
        }

        // Check nested causes
        val cause = exception.cause
        if (cause != null && cause !== exception) {
            val nested = classifyNetworkException(cause)
            if (nested != NetworkSelfTestResult.INCONCLUSIVE) {
                return nested
            }
        }

        return if (exception is SocketException && message.contains("refused")) {
            NetworkSelfTestResult.CAN_OPEN_SOCKETS
        } else {
            NetworkSelfTestResult.INCONCLUSIVE
        }
    }

    /**
     * Performs a single loopback connection attempt.
     *
     * Invariants:
     * 1. Touches ONLY 127.0.0.1 (raw bytes, zero DNS resolution).
     * 2. Timeout strictly bounded to 1 second.
     * 3. Never called automatically or in a loop.
     * 4. Zero secret or personal telemetry logged.
     */
    @Suppress("TooGenericExceptionCaught")
    suspend fun execute(
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    ): NetworkSelfTestResult = withContext(ioDispatcher) {
        try {
            Socket().use { socket ->
                val loopbackAddress = InetAddress.getByAddress(
                    byteArrayOf(LOOPBACK_IP_BYTE, 0, 0, 1),
                )
                socket.connect(InetSocketAddress(loopbackAddress, DISCARD_PORT), TIMEOUT_MILLIS)
            }
            NetworkSelfTestResult.CAN_OPEN_SOCKETS
        } catch (t: Throwable) {
            classifyNetworkException(t)
        }
    }
}

