package netbrawl.bot

import netbrawl.proxy.LossyProxy
import netbrawl.proxy.ProxyConfig
import netbrawl.server.GameServer
import java.net.InetSocketAddress
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class IntegrationTest {
    @Test
    fun `five bots through a 10 percent loss proxy all connect and receive snapshots`() {
        val config = ProxyConfig(latencyMillis = 30, jitterMillis = 10, lossPercent = 10.0, seed = 42)
        GameServer(port = 0).start().use { server ->
            LossyProxy(0, InetSocketAddress("127.0.0.1", server.port), config).start().use { proxy ->
                val bots = List(5) { Bot(InetSocketAddress("127.0.0.1", proxy.port), seed = it.toLong()) }
                runAtTickRate(until = System.nanoTime() + TimeUnit.SECONDS.toNanos(3)) { now ->
                    bots.forEach { it.tick(now) }
                }

                assertEquals(5, server.stats.connectedClients)
                for (bot in bots) {
                    assertTrue(bot.snapshotsReceived > 30, "bot got only ${bot.snapshotsReceived} snapshots")
                    val rtt = checkNotNull(bot.rttMillis) { "bot has no RTT estimate" }
                    assertTrue(rtt >= 2 * config.latencyMillis, "RTT $rtt ms is below twice the proxy latency")
                    assertTrue(bot.lastAckedSequence != null)
                }
                assertTrue(proxy.dropped.get() > 0, "proxy should have dropped some packets")
                bots.forEach(Bot::close)
            }
        }
    }
}
