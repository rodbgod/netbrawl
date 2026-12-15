package netbrawl.server

import kotlinx.serialization.Serializable
import netbrawl.protocol.Acks
import netbrawl.protocol.Connect
import netbrawl.protocol.Input
import netbrawl.protocol.MAX_PLAYERS
import netbrawl.protocol.Packet
import netbrawl.protocol.PacketCodec
import netbrawl.protocol.PlayerState
import netbrawl.protocol.Snapshot
import netbrawl.protocol.TICK_RATE_HZ
import java.net.InetSocketAddress
import java.net.SocketAddress
import java.nio.ByteBuffer
import java.nio.channels.DatagramChannel
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.LockSupport

const val ARENA_SIZE = 1000f
const val PLAYER_SPEED_PER_SECOND = 200f
private const val TICK_SECONDS = 1f / TICK_RATE_HZ
private val TICK_NANOS = TimeUnit.SECONDS.toNanos(1) / TICK_RATE_HZ
private val STATS_WINDOW_NANOS = TimeUnit.SECONDS.toNanos(1)
private val DEFAULT_CLIENT_TIMEOUT_NANOS = TimeUnit.SECONDS.toNanos(5)

@Serializable
data class ServerStats(
    val connectedClients: Int,
    val tick: Long,
    val averageTickMicros: Long,
    val packetsInPerSecond: Long,
    val packetsOutPerSecond: Long,
)

private class Client(val playerId: Int, val address: SocketAddress, var lastHeardNanos: Long) {
    val acks = Acks()
    var x = ARENA_SIZE / 2
    var y = ARENA_SIZE / 2
    var input = Input(0, 0)
}

/**
 * Authoritative game loop on one thread: drain the socket, move players, drop silent
 * clients, and send every client a full snapshot, 30 times a second.
 */
class GameServer(
    port: Int,
    private val clientTimeoutNanos: Long = DEFAULT_CLIENT_TIMEOUT_NANOS,
) : AutoCloseable {
    private val channel: DatagramChannel = DatagramChannel.open().bind(InetSocketAddress(port)).apply {
        configureBlocking(false)
    }
    val port: Int = (channel.localAddress as InetSocketAddress).port

    // Touched only by the loop thread. LinkedHashMap keeps snapshot order stable.
    private val clients = LinkedHashMap<SocketAddress, Client>()
    private var nextPlayerId = 1
    private var tick = 0L
    private val receiveBuffer = ByteBuffer.allocate(PacketCodec.MAX_PACKET_SIZE)
    private val sendBuffer = ByteBuffer.allocate(PacketCodec.MAX_PACKET_SIZE)

    private var windowStartNanos = 0L
    private var windowTicks = 0L
    private var windowTickNanos = 0L
    private var windowPacketsIn = 0L
    private var windowPacketsOut = 0L

    @Volatile
    var stats = ServerStats(0, 0, 0, 0, 0)
        private set

    @Volatile
    private var running = false
    private var thread: Thread? = null

    fun start(): GameServer {
        running = true
        thread = Thread(::loop, "game-loop").apply { isDaemon = true; start() }
        return this
    }

    override fun close() {
        running = false
        thread?.join()
        channel.close()
    }

    private fun loop() {
        var nextTickNanos = System.nanoTime()
        windowStartNanos = nextTickNanos
        while (running) {
            val startedNanos = System.nanoTime()
            runTick(startedNanos)
            recordTick(startedNanos, System.nanoTime() - startedNanos)
            nextTickNanos += TICK_NANOS
            val sleepNanos = nextTickNanos - System.nanoTime()
            // Skip missed ticks instead of bursting to catch up after a stall.
            if (sleepNanos > 0) LockSupport.parkNanos(sleepNanos) else nextTickNanos = System.nanoTime()
        }
    }

    private fun runTick(nowNanos: Long) {
        receiveAll(nowNanos)
        clients.values.removeIf { nowNanos - it.lastHeardNanos > clientTimeoutNanos }
        for (client in clients.values) move(client)
        tick += 1
        broadcastSnapshot()
    }

    private fun receiveAll(nowNanos: Long) {
        while (true) {
            receiveBuffer.clear()
            val from = channel.receive(receiveBuffer) ?: return
            windowPacketsIn += 1
            val packet = PacketCodec.decode(receiveBuffer.flip()) ?: continue
            handle(packet, from, nowNanos)
        }
    }

    private fun handle(packet: Packet, from: SocketAddress, nowNanos: Long) {
        val known = clients[from]
        val client = when {
            known != null -> known
            packet.message == Connect && clients.size < MAX_PLAYERS ->
                Client(nextPlayerId++, from, nowNanos).also { clients[from] = it }
            else -> return
        }
        client.lastHeardNanos = nowNanos
        val newest = client.acks.received(packet.header.sequence)
        val message = packet.message
        if (message is Input && newest) client.input = message
    }

    private fun move(client: Client) {
        val step = PLAYER_SPEED_PER_SECOND * TICK_SECONDS
        client.x = (client.x + client.input.moveX * step).coerceIn(0f, ARENA_SIZE)
        client.y = (client.y + client.input.moveY * step).coerceIn(0f, ARENA_SIZE)
    }

    private fun broadcastSnapshot() {
        val snapshot = Snapshot(tick.toInt(), clients.values.map { PlayerState(it.playerId, it.x, it.y) })
        for (client in clients.values) {
            sendBuffer.clear()
            PacketCodec.encode(Packet(client.acks.nextHeader(), snapshot), sendBuffer)
            channel.send(sendBuffer.flip(), client.address)
            windowPacketsOut += 1
        }
    }

    private fun recordTick(startedNanos: Long, durationNanos: Long) {
        windowTicks += 1
        windowTickNanos += durationNanos
        val elapsed = startedNanos - windowStartNanos
        if (elapsed >= STATS_WINDOW_NANOS) {
            val perSecond = { count: Long -> count * STATS_WINDOW_NANOS / elapsed }
            stats = ServerStats(
                connectedClients = clients.size,
                tick = tick,
                averageTickMicros = windowTickNanos / windowTicks / 1_000,
                packetsInPerSecond = perSecond(windowPacketsIn),
                packetsOutPerSecond = perSecond(windowPacketsOut),
            )
            windowStartNanos = startedNanos
            windowTicks = 0
            windowTickNanos = 0
            windowPacketsIn = 0
            windowPacketsOut = 0
        } else {
            stats = stats.copy(connectedClients = clients.size, tick = tick)
        }
    }
}
