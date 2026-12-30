package com.hotmail.shaundalco.opencloak.data

import java.io.DataInputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ServerCheckTest {
    private val local = InetAddress.getLoopbackAddress()

    /** The reply SoftEther, the software behind VPN Gate, gives to [hello]. */
    private fun answer(hello: ByteArray) =
        byteArrayOf((8 shl 3).toByte()) + ByteArray(8) { 9 } + byteArrayOf(1, 0, 0, 0, 0) + hello.copyOfRange(1, 9) + ByteArray(4)

    private fun pingTcpServer(reply: (ByteArray) -> ByteArray?): Int? = ServerSocket(0, 1, local).use { server ->
        thread {
            server.accept().use { socket ->
                val input = DataInputStream(socket.getInputStream())
                val hello = ByteArray(input.readUnsignedShort()).also(input::readFully)
                reply(hello)?.let { socket.getOutputStream().write(it) }
            }
        }
        ServerCheck.ping(Endpoint(local.hostAddress!!, server.localPort, udp = false), 1_000)
    }

    @Test
    fun acceptsAnOpenVpnServerOverTcp() {
        assertNotNull(pingTcpServer { hello -> answer(hello).let { byteArrayOf(0, it.size.toByte()) + it } })
    }

    @Test
    fun rejectsPortsThatAreOpenButNotOpenVpn() {
        assertNull(pingTcpServer { "HTTP/1.1 400 Bad Request\r\n\r\n".toByteArray() })
        assertNull(pingTcpServer { null })
        // Someone else's session.
        assertNull(pingTcpServer { answer(ByteArray(14)).let { byteArrayOf(0, it.size.toByte()) + it } })
    }

    @Test
    fun rejectsClosedPorts() {
        val port = ServerSocket(0, 1, local).use { it.localPort }
        assertNull(ServerCheck.ping(Endpoint(local.hostAddress!!, port, udp = false), 500))
        assertNull(ServerCheck.ping(Endpoint(local.hostAddress!!, port, udp = true), 500))
    }

    @Test
    fun asksAgainWhenAUdpPacketIsLost() = DatagramSocket(0, local).use { server ->
        thread {
            val packet = DatagramPacket(ByteArray(100), 100)
            server.receive(packet)
            server.receive(packet)
            val reply = answer(packet.data)
            server.send(DatagramPacket(reply, reply.size, packet.socketAddress))
        }
        assertNotNull(ServerCheck.ping(Endpoint(local.hostAddress!!, server.localPort, udp = true), 1_000))
    }
}
