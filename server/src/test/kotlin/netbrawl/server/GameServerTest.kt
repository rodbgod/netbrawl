package netbrawl.server

import netbrawl.protocol.Acks
import netbrawl.protocol.Connect
import netbrawl.protocol.Input
import netbrawl.protocol.Message
import netbrawl.protocol.Packet
import netbrawl.protocol.PacketCodec
import netbrawl.protocol.Snapshot
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetSocketAddress
import java.nio.ByteBuffer
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class GameServerTest {
    private class TestClient(port: Int) : AutoCloseable {
        private val server = InetSocketAddress("127.0.0.1", port)
        private val socket = DatagramSocket(InetSocketAddress("127.0.0.1", 0)).apply { soTimeout = 2_000 }
        private val acks = Acks()

        fun send(message: Message) {
            val bytes = PacketCodec.encode(Packet(acks.nextHeader(), message))
            socket.send(DatagramPacket(bytes.array(), bytes.limit(), server))
        }

        fun receiveSnapshot(): Snapshot {
            val datagram = DatagramPacket(ByteArray(PacketCodec.MAX_PACKET_SIZE), PacketCodec.MAX_PACKET_SIZE)
            socket.receive(datagram)
            val packet = checkNotNull(PacketCodec.decode(ByteBuffer.wrap(datagram.data, 0, datagram.length)))
            return assertIs<Snapshot>(packet.message)
        }

        override fun close() = socket.close()
    }

    private fun waitUntil(timeoutMillis: Long = 3_000, condition: () -> Boolean) {
        val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMillis)
        while (!condition()) {
            check(System.nanoTime() < deadline) { "condition not met within ${timeoutMillis}ms" }
            Thread.sleep(10)
        }
    }

    @Test
    fun `sends snapshots to a connected client and applies its input`() {
        GameServer(port = 0).start().use { server ->
            TestClient(server.port).use { client ->
                client.send(Connect)
                val first = client.receiveSnapshot()
                assertEquals(1, first.players.size)
                val startX = first.players.single().x

                client.send(Input(moveX = 1, moveY = 0))
                // Snapshots queue up in the socket; skip to one sent well after the input landed.
                val later = generateSequence { client.receiveSnapshot() }.first { it.tick > first.tick + 10 }
                assertTrue(later.players.single().x > startX, "player should have moved right")
            }
        }
    }

    @Test
    fun `drops a client after the timeout`() {
        GameServer(port = 0, clientTimeoutNanos = TimeUnit.MILLISECONDS.toNanos(200)).start().use { server ->
            TestClient(server.port).use { client ->
                client.send(Connect)
                client.receiveSnapshot()
                waitUntil { server.stats.connectedClients == 1 }
                waitUntil { server.stats.connectedClients == 0 }
            }
        }
    }

    @Test
    fun `ignores input from unknown addresses`() {
        GameServer(port = 0).start().use { server ->
            TestClient(server.port).use { client ->
                client.send(Input(1, 1))
                Thread.sleep(200)
                assertEquals(0, server.stats.connectedClients)
            }
        }
    }
}
