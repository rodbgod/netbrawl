package netbrawl.proxy

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetSocketAddress
import java.net.SocketTimeoutException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class LossyProxyTest {
    private fun localSocket() = DatagramSocket(InetSocketAddress("127.0.0.1", 0)).apply { soTimeout = 1_000 }

    private fun DatagramSocket.receiveText(): Pair<String, InetSocketAddress> {
        val datagram = DatagramPacket(ByteArray(1_024), 1_024)
        receive(datagram)
        return String(datagram.data, 0, datagram.length) to InetSocketAddress(datagram.address, datagram.port)
    }

    private fun DatagramSocket.sendText(text: String, to: InetSocketAddress) =
        send(DatagramPacket(text.toByteArray(), text.length, to))

    @Test
    fun `relays both ways after the configured latency`() {
        localSocket().use { server ->
            localSocket().use { client ->
                val config = ProxyConfig(latencyMillis = 100, jitterMillis = 0, lossPercent = 0.0, seed = 1)
                LossyProxy(0, InetSocketAddress("127.0.0.1", server.localPort), config).start().use { proxy ->
                    val started = System.nanoTime()
                    client.sendText("ping", InetSocketAddress("127.0.0.1", proxy.port))
                    val (request, replyTo) = server.receiveText()
                    val elapsedMillis = (System.nanoTime() - started) / 1_000_000
                    assertEquals("ping", request)
                    assertTrue(elapsedMillis >= 100, "arrived after ${elapsedMillis}ms")

                    server.sendText("pong", replyTo)
                    assertEquals("pong", client.receiveText().first)
                }
            }
        }
    }

    @Test
    fun `drops everything at 100 percent loss`() {
        localSocket().use { server ->
            localSocket().use { client ->
                val config = ProxyConfig(latencyMillis = 0, jitterMillis = 0, lossPercent = 100.0, seed = 1)
                LossyProxy(0, InetSocketAddress("127.0.0.1", server.localPort), config).start().use { proxy ->
                    repeat(10) { client.sendText("lost", InetSocketAddress("127.0.0.1", proxy.port)) }
                    assertFailsWith<SocketTimeoutException> { server.receiveText() }
                    assertEquals(10, proxy.dropped.get())
                }
            }
        }
    }
}
