package netbrawl.proxy

import java.net.InetSocketAddress
import java.net.SocketAddress
import java.nio.ByteBuffer
import java.nio.channels.DatagramChannel
import java.util.PriorityQueue
import java.util.Random
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.locks.LockSupport

private const val MAX_DATAGRAM_SIZE = 65_507
private val IDLE_PARK_NANOS = TimeUnit.MICROSECONDS.toNanos(500)

data class ProxyConfig(val latencyMillis: Int, val jitterMillis: Int, val lossPercent: Double, val seed: Long) {
    init {
        require(latencyMillis >= 0 && jitterMillis >= 0) { "latency and jitter must not be negative" }
        require(lossPercent in 0.0..100.0) { "loss must be between 0 and 100 percent" }
    }
}

private class Delayed(
    val deliverAtNanos: Long,
    val order: Long,
    val bytes: ByteArray,
    val via: DatagramChannel,
    val target: SocketAddress,
)

/**
 * UDP relay between clients and a server that drops packets uniformly at random and delays
 * the rest by a fixed latency plus random jitter, in both directions. Each client gets its own
 * upstream socket so the server still sees one address per client. Jitter can reorder packets,
 * as on a real network.
 */
class LossyProxy(listenPort: Int, private val server: InetSocketAddress, private val config: ProxyConfig) :
    AutoCloseable {
    private val downstream = DatagramChannel.open().bind(InetSocketAddress(listenPort)).apply {
        configureBlocking(false)
    }
    val port: Int = (downstream.localAddress as InetSocketAddress).port

    private val random = Random(config.seed)
    private val upstreams = LinkedHashMap<SocketAddress, DatagramChannel>()
    private val queue = PriorityQueue(compareBy<Delayed>({ it.deliverAtNanos }, { it.order }))
    private val buffer = ByteBuffer.allocate(MAX_DATAGRAM_SIZE)
    private var enqueued = 0L

    val forwarded = AtomicLong()
    val dropped = AtomicLong()

    @Volatile
    private var running = false
    private var thread: Thread? = null

    fun start(): LossyProxy {
        running = true
        thread = Thread(::loop, "lossy-proxy").apply { isDaemon = true; start() }
        return this
    }

    override fun close() {
        running = false
        thread?.join()
        upstreams.values.forEach(DatagramChannel::close)
        downstream.close()
    }

    // ponytail: busy poll with a 0.5 ms park, fine for local testing; switch to a Selector if CPU use matters.
    private fun loop() {
        while (running) {
            val now = System.nanoTime()
            drain(downstream) { client, bytes -> schedule(bytes, via = upstreamFor(client), target = server, now) }
            for ((client, upstream) in upstreams) {
                drain(upstream) { _, bytes -> schedule(bytes, via = downstream, target = client, now) }
            }
            deliverDue(System.nanoTime())
            LockSupport.parkNanos(IDLE_PARK_NANOS)
        }
    }

    private fun upstreamFor(client: SocketAddress): DatagramChannel = upstreams.getOrPut(client) {
        DatagramChannel.open().bind(InetSocketAddress(0)).apply { configureBlocking(false) }
    }

    private fun drain(channel: DatagramChannel, onPacket: (SocketAddress, ByteArray) -> Unit) {
        while (true) {
            buffer.clear()
            val from = channel.receive(buffer) ?: return
            buffer.flip()
            onPacket(from, ByteArray(buffer.remaining()).also(buffer::get))
        }
    }

    private fun schedule(bytes: ByteArray, via: DatagramChannel, target: SocketAddress, nowNanos: Long) {
        if (random.nextDouble() * 100 < config.lossPercent) {
            dropped.incrementAndGet()
            return
        }
        val delayMillis = config.latencyMillis + random.nextInt(config.jitterMillis + 1)
        queue.add(Delayed(nowNanos + TimeUnit.MILLISECONDS.toNanos(delayMillis.toLong()), enqueued++, bytes, via, target))
    }

    private fun deliverDue(nowNanos: Long) {
        while (queue.isNotEmpty() && queue.peek().deliverAtNanos <= nowNanos) {
            val packet = queue.poll()
            packet.via.send(ByteBuffer.wrap(packet.bytes), packet.target)
            forwarded.incrementAndGet()
        }
    }
}
