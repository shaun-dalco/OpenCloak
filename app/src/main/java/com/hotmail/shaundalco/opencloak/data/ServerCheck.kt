package com.hotmail.shaundalco.opencloak.data

import java.io.DataInputStream
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.security.SecureRandom
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Where a server listens. */
data class Endpoint(val host: String, val port: Int, val udp: Boolean)

/**
 * Asks a server to begin an OpenVPN session and waits for its reply. An open port is not enough:
 * the reply has to be OpenVPN's own, so this finds servers that are up but not taking connections.
 */
object ServerCheck {
    private const val TIMEOUT_MS = 2_500
    private const val CLIENT_RESET = 7
    private const val SERVER_RESET = 8
    private const val SESSION_ID_BYTES = 8
    private const val MAX_REPLY_BYTES = 2_048

    private val random = SecureRandom()

    // Enough to check a few hundred servers in well under a minute without swamping a mobile link.
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO.limitedParallelism(32)

    /** Returns how long the server took to answer in milliseconds, or null when it did not. */
    suspend fun ping(server: VpnServer): Int? = withContext(dispatcher) {
        OvpnConfig.endpoint(server.config)?.let { ping(it, TIMEOUT_MS) }
    }

    /** Blocks, so call it off the main thread. */
    fun ping(endpoint: Endpoint, timeoutMs: Int): Int? = try {
        val address = InetSocketAddress(InetAddress.getByName(endpoint.host), endpoint.port)
        if (endpoint.udp) pingUdp(address, timeoutMs) else pingTcp(address, timeoutMs)
    } catch (_: IOException) {
        null
    } catch (_: SecurityException) {
        null
    }

    private fun pingTcp(address: InetSocketAddress, timeoutMs: Int): Int? = Socket().use { socket ->
        val session = newSession()
        val hello = hello(session)
        socket.connect(address, timeoutMs)
        // Timed after connecting, so that both protocols measure one round trip.
        val start = System.nanoTime()
        socket.soTimeout = timeoutMs
        socket.getOutputStream().write(byteArrayOf(0, hello.size.toByte()) + hello)
        val input = DataInputStream(socket.getInputStream())
        val length = input.readUnsignedShort()
        if (length > MAX_REPLY_BYTES) return null
        val reply = ByteArray(length).also(input::readFully)
        if (isAnswer(reply, session)) elapsedMs(start) else null
    }

    private fun pingUdp(address: InetSocketAddress, timeoutMs: Int): Int? = DatagramSocket().use { socket ->
        socket.connect(address)
        val session = newSession()
        val hello = hello(session)
        // A single lost packet should not rule a server out.
        repeat(2) {
            val start = System.nanoTime()
            socket.soTimeout = timeoutMs / 2
            socket.send(DatagramPacket(hello, hello.size))
            val reply = DatagramPacket(ByteArray(MAX_REPLY_BYTES), MAX_REPLY_BYTES)
            try {
                socket.receive(reply)
                return if (isAnswer(reply.data.copyOf(reply.length), session)) elapsedMs(start) else null
            } catch (_: SocketTimeoutException) {
                // Ask again.
            }
        }
        null
    }

    private fun newSession() = ByteArray(SESSION_ID_BYTES).also(random::nextBytes)

    /** Opcode and key id, our session id, no acknowledgements, and packet number 0. */
    private fun hello(session: ByteArray) =
        byteArrayOf((CLIENT_RESET shl 3).toByte()) + session + ByteArray(1 + 4)

    /** Opcode and key id, the server's session id, then the packets it acknowledges and our id. */
    private fun isAnswer(reply: ByteArray, session: ByteArray): Boolean {
        if (reply.isEmpty() || (reply[0].toInt() and 0xff) shr 3 != SERVER_RESET) return false
        val acknowledged = reply.getOrNull(1 + SESSION_ID_BYTES)?.toInt() ?: return false
        val ours = 1 + SESSION_ID_BYTES + 1 + 4 * acknowledged
        return acknowledged > 0 && reply.size >= ours + SESSION_ID_BYTES &&
            reply.copyOfRange(ours, ours + SESSION_ID_BYTES).contentEquals(session)
    }

    private fun elapsedMs(start: Long) = ((System.nanoTime() - start) / 1_000_000).toInt()
}
