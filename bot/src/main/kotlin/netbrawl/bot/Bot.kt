package netbrawl.bot

import netbrawl.protocol.Acks
import netbrawl.protocol.Connect
import netbrawl.protocol.Input
import netbrawl.protocol.Message
import netbrawl.protocol.Packet
import netbrawl.protocol.PacketCodec
import netbrawl.protocol.Snapshot
import netbrawl.protocol.ackedSequences
import java.net.InetSocketAddress
import java.nio.ByteBuffer
import java.nio.channels.DatagramChannel
import java.util.Random

private const val SEQUENCE_SPACE = 65_536
private const val RTT_SMOOTHING = 0.1
private const val NANOS_PER_MILLI = 1_000_000.0

/**
 * Headless client. Call [tick] at the server tick rate: it reads any snapshots,
 * then sends Connect until the first snapshot arrives and a random Input after that.
 */
class Bot(private val server: InetSocketAddress, seed: Long) : AutoCloseable {
    private val channel = DatagramChannel.open().bind(InetSocketAddress(0)).apply { configureBlocking(false) }
    private val random = Random(seed)
    private val acks = Acks()
    private val sentAtNanos = LongArray(SEQUENCE_SPACE)
    private val receiveBuffer = ByteBuffer.allocate(PacketCodec.MAX_PACKET_SIZE)
    private val sendBuffer = ByteBuffer.allocate(PacketCodec.MAX_PACKET_SIZE)

    var snapshotsReceived = 0L
        private set
    var lastAckedSequence: Int? = null
        private set

    /** Smoothed round-trip time, null until a sent packet has been acked. */
    var rttMillis: Double? = null
        private set

    val connected: Boolean get() = snapshotsReceived > 0

    fun tick(nowNanos: Long = System.nanoTime()) {
        receiveAll(nowNanos)
        send(if (connected) Input(random.nextInt(3) - 1, random.nextInt(3) - 1) else Connect, nowNanos)
    }

    private fun receiveAll(nowNanos: Long) {
        while (true) {
            receiveBuffer.clear()
            val from = channel.receive(receiveBuffer) ?: return
            if (from != server) continue
            val packet = PacketCodec.decode(receiveBuffer.flip()) ?: continue
            if (packet.message !is Snapshot) continue
            snapshotsReceived += 1
            acks.received(packet.header.sequence)
            recordAcks(packet, nowNanos)
        }
    }

    private fun recordAcks(packet: Packet, nowNanos: Long) {
        lastAckedSequence = packet.header.ack
        for (sequence in packet.header.ackedSequences()) {
            val sentAt = sentAtNanos[sequence]
            if (sentAt == 0L) continue
            sentAtNanos[sequence] = 0L
            val sampleMillis = (nowNanos - sentAt) / NANOS_PER_MILLI
            rttMillis = rttMillis?.let { it + (sampleMillis - it) * RTT_SMOOTHING } ?: sampleMillis
        }
    }

    private fun send(message: Message, nowNanos: Long) {
        val header = acks.nextHeader()
        sentAtNanos[header.sequence] = nowNanos
        sendBuffer.clear()
        PacketCodec.encode(Packet(header, message), sendBuffer)
        channel.send(sendBuffer.flip(), server)
    }

    override fun close() = channel.close()
}
